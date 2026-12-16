"""Build one twelve-class COCO corpus from the two sources, split by board.

The build is a refusal-first pipeline: resolve both archives (one of which the owner may have to
supply), read and remap every photograph, decide each board's split, then write into a sibling
directory that only becomes the corpus when the whole build has succeeded. A refusal at any point
leaves an earlier corpus exactly as it was and writes nothing new.

What is written is a Roboflow-shaped COCO directory — `train/` and `valid/`, each with its images
beside one `_annotations.coco.json` — plus `corpus.json`, the record of what was built from what.
The images are the sources', copied byte for byte; nothing is re-encoded, because both label formats
are relative to the stored pixels.
"""
from __future__ import annotations

import json
import os
import shutil
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Mapping

from .archives import ResolvedArchive, resolve_archives, sha256_of
from .classes import MappedImage, map_classes
from .config import Config, Source, load_config
from .errors import CorpusError
from .sources import RoboflowCocoArchive, YoloTarArchive
from .splitting import group_key, split_for

SPLIT_NAMES = ("train", "valid")


@dataclass
class _Planned:
    """One photograph on its way into the corpus, before the bytes decide whether it lands."""

    image: MappedImage
    split: str
    output_name: str
    digest: str = ""


@dataclass
class ResolvedArchive:
    path: Path
    sha256: str


def build_corpus(config_path: Path, staging: Path, *, out: Path | None = None,
                 repo_root: Path | None = None,
                 archives: Mapping[str, Path] | None = None,
                 roboflow_api_key: str | None = None) -> dict:
    """Build the corpus, or refuse and write nothing.

    `staging` is where the sources' archives live and where the corpus is written; `archives` names
    a source archive explicitly, for an owner who has downloaded it themselves. `repo_root` is where
    the measurement records are read from, and defaults to this repository.
    """
    staging = Path(staging)
    out = Path(out) if out is not None else staging / "corpus"
    repo_root = Path(repo_root) if repo_root is not None else _repository_root()
    config = load_config(Path(config_path))

    resolved = resolve_archives(config, staging, archives or {}, roboflow_api_key)
    measurement = _measurement_boards(config, repo_root)

    planned, sources_record = _plan(config, resolved)
    excluded_colour = [name for source in sources_record
                       for name in source["excluded_for_colour"]]
    partial = out.with_name(f".{out.name}.partial")
    if partial.exists():
        shutil.rmtree(partial)
    try:
        partial.mkdir(parents=True)
        _copy_images(planned, resolved, partial)
        kept, excluded = _decide(planned, partial, measurement)
        excluded["ambiguous_colour"] = excluded_colour
        _require_both_splits(kept, config, out)
        summary = _write(partial, config, kept, sources_record, excluded)
        _remove(out)
        os.replace(partial, out)
    except BaseException:
        shutil.rmtree(partial, ignore_errors=True)
        raise
    return summary


def _repository_root() -> Path:
    return Path(__file__).resolve().parents[3]


def _measurement_boards(config: Config, repo_root: Path) -> dict[str, str]:
    """The boards the repository records as measured and never trained on, by their bytes.

    ADR-0018's rule is the whole of it: a fixture may train only when `provenance.training` is
    `permitted` and the written permission is recorded. The spike's six have no provenance at all,
    so they are measurement-only, as they have always been.
    """
    boards: dict[str, str] = {}
    for record in config.measurement_manifests:
        path = repo_root / record.path
        try:
            manifest = json.loads(path.read_text())
        except OSError as error:
            raise CorpusError(
                f"{path}: cannot read the measurement record: {error}") from error
        except json.JSONDecodeError as error:
            raise CorpusError(f"{path}: the measurement record is not JSON: {error}") from error
        fixtures = manifest.get("fixtures")
        if not isinstance(fixtures, list):
            raise CorpusError(f"{path}: the measurement record has no fixtures list")
        for fixture in fixtures:
            provenance = fixture.get("provenance") or {}
            if provenance.get("training") == "permitted" \
                    and provenance.get("written_permission"):
                continue
            digest = fixture.get("sha256")
            if not digest:
                file = repo_root / record.base / fixture.get("file", "")
                try:
                    digest = sha256_of(file)
                except OSError as error:
                    raise CorpusError(
                        f"{path}: cannot read the board {file}: {error}") from error
            boards[digest] = str(fixture.get("id") or fixture.get("file"))
    return boards


def _plan(config: Config, resolved: Mapping[str, ResolvedArchive]) -> tuple[list[_Planned], list[dict]]:
    planned: list[_Planned] = []
    record: list[dict] = []
    used: set[str] = set()
    for source in config.sources:
        archive = _archive_for(source, resolved[source.id].path)
        mapping = map_classes(source, archive.scan())
        for image in mapping.images:
            group = group_key(source, image.scanned.name)
            planned.append(_Planned(
                image=image, split=split_for(config, group),
                output_name=_unique_name(f"{source.id}-{image.scanned.name}", used)))
        record.append({
            "id": source.id,
            "name": source.name,
            "licence": source.licence,
            "licence_url": source.licence_url,
            "role": source.role,
            "archive": str(resolved[source.id].path),
            "archive_sha256": resolved[source.id].sha256,
            "dropped": mapping.dropped,
            "excluded_for_colour": [f"{source.id}-{image.name}" for image in mapping.ambiguous],
        })
    return planned, record


def _archive_for(source: Source, path: Path) -> YoloTarArchive | RoboflowCocoArchive:
    if source.format == "yolo-tar-gz":
        return YoloTarArchive(path)
    if source.format == "roboflow-coco-zip":
        return RoboflowCocoArchive(path)
    raise AssertionError(f"unknown format {source.format!r}")


def _remove(path: Path) -> None:
    if path.is_dir():
        shutil.rmtree(path)
    elif path.exists():
        path.unlink()


def _unique_name(name: str, used: set[str]) -> str:
    name = name.replace("/", "-")
    candidate = name
    suffix = 2
    while candidate in used:
        stem, dot, extension = name.rpartition(".")
        candidate = f"{stem or name}-{suffix}{dot}{extension}" if dot else f"{name}-{suffix}"
        suffix += 1
    used.add(candidate)
    return candidate


def _copy_images(planned: list[_Planned], resolved: Mapping[str, ResolvedArchive],
                 partial: Path) -> None:
    for source_id in dict.fromkeys(image.image.source.id for image in planned):
        batch = [image for image in planned if image.image.source.id == source_id]
        source = batch[0].image.source
        destinations = {image.image.scanned.member: partial / image.split / image.output_name
                        for image in batch}
        archive = _archive_for(source, resolved[source.id].path)
        digests = archive.copy_images(destinations)
        for image in batch:
            image.digest = digests[image.image.scanned.member]


def _decide(planned: list[_Planned], partial: Path,
            measurement: Mapping[str, str]) -> tuple[list[_Planned], dict[str, object]]:
    """Which images land: the measurement boards and a repeated photograph are copied, then dropped."""
    kept: list[_Planned] = []
    seen: dict[str, str] = {}
    measurement_hits: list[str] = []
    duplicates: list[str] = []
    for image in planned:
        if image.digest in measurement:
            (partial / image.split / image.output_name).unlink(missing_ok=True)
            measurement_hits.append(image.output_name)
            continue
        if image.digest in seen:
            (partial / image.split / image.output_name).unlink(missing_ok=True)
            duplicates.append(image.output_name)
            continue
        seen[image.digest] = image.output_name
        kept.append(image)
    kept.sort(key=lambda image: (image.split, image.output_name))
    return kept, {"measurement_boards": measurement_hits, "duplicates": duplicates}


def _require_both_splits(kept: list[_Planned], config: Config, out: Path) -> None:
    """A corpus without both sides cannot train and cannot tune the threshold."""
    if not any(image.split == "train" for image in kept):
        raise CorpusError(
            f"{out}: no photograph was left for the training split; every board either hashed "
            f"into validation at splits.valid_fraction {config.valid_fraction}, or was kept "
            f"out as a measurement board or a duplicate")
    if not any(image.split == "valid" for image in kept):
        raise CorpusError(
            f"{out}: no photograph was left for the validation split; every board hashed into "
            f"training, so the validation fraction cannot tune the threshold")


def _write(partial: Path, config: Config, kept: list[_Planned],
           sources: list[dict], excluded: dict[str, object]) -> dict:
    licence_ids = {source["id"]: index + 1 for index, source in enumerate(sources)}
    licences = [{"id": licence_ids[source["id"]], "name": source["licence"],
                 "url": source["licence_url"]} for source in sources]
    categories = [{"id": index, "name": name, "supercategory": "chess-piece"}
                  for index, name in enumerate(config.classes)]
    degenerate = 0
    splits: dict[str, dict] = {}
    for split in SPLIT_NAMES:
        entries = [image for image in kept if image.split == split]
        catalogue = {
            "info": {"description": "The ChessSnap detector's training corpus, built by "
                                    "tools/detector-corpus",
                     "date_created": datetime.now(timezone.utc).isoformat()},
            "licenses": licences,
            "categories": categories,
            "images": [],
            "annotations": [],
        }
        per_class = {name: 0 for name in config.classes}
        for image_id, image in enumerate(entries, start=1):
            catalogue["images"].append({
                "id": image_id,
                "file_name": image.output_name,
                "width": image.image.scanned.width,
                "height": image.image.scanned.height,
                "license": licence_ids[image.image.source.id],
            })
            for box in image.image.boxes:
                clipped = _coco_box(box.bbox, image.image.scanned.width,
                                    image.image.scanned.height)
                if clipped is None:
                    degenerate += 1
                    continue
                catalogue["annotations"].append({
                    "id": len(catalogue["annotations"]) + 1,
                    "image_id": image_id,
                    "category_id": config.classes.index(box.category),
                    "bbox": clipped,
                    "area": round(clipped[2] * clipped[3], 2),
                    "iscrowd": 0,
                    "segmentation": [],
                })
                per_class[box.category] += 1
        splits[split] = {
            "images": len(catalogue["images"]),
            "boxes": len(catalogue["annotations"]),
            "boxes_per_class": per_class,
        }
        (partial / split).mkdir(parents=True, exist_ok=True)
        (partial / split / "_annotations.coco.json").write_text(json.dumps(catalogue, indent=1))

    sources = [{**source,
                "images": sum(1 for image in kept
                              if image.image.source.id == source["id"])}
               for source in sources]

    excluded["degenerate_boxes"] = degenerate
    summary = {
        "description": "The ChessSnap detector's training corpus: twelve piece classes from "
                       "licence-clean public photographs, split by board.",
        "classes": list(config.classes),
        "augmentation": config.augmentation,
        "splits_rule": {"valid_fraction": config.valid_fraction, "seed": config.seed},
        "splits": splits,
        "sources": sources,
        "excluded": excluded,
    }
    (partial / "corpus.json").write_text(json.dumps(summary, indent=1))
    return summary


def _coco_box(bbox: tuple[float, float, float, float], width: int,
              height: int) -> list[float] | None:
    """A box in pixels, clipped to the photograph it belongs to."""
    x, y, box_width, box_height = bbox
    left = max(0.0, min(float(width), x))
    top = max(0.0, min(float(height), y))
    right = max(0.0, min(float(width), x + box_width))
    bottom = max(0.0, min(float(height), y + box_height))
    if right <= left or bottom <= top:
        return None
    return [round(left, 2), round(top, 2), round(right - left, 2), round(bottom - top, 2)]
