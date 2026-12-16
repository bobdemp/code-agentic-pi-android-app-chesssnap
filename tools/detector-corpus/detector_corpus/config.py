"""The corpus config: what the two sources are, how their classes map, and how the corpus is split.

Everything this tool commits is here, in `config.json`, beside the code that reads it: the twelve
classes in order, the seven augmentations, the two sources with their published licences, and the
records that say which boards are measurement-only. Anything the tool cannot act on — a source class
that has no home among the twelve, a missing augmentation, a fraction that is not a fraction — is
refused here, with the config path and the field named, before any photograph is read.
"""
from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Mapping

from .errors import ConfigError

PIECES = ("pawn", "knight", "bishop", "rook", "queen", "king")
CLASSES = tuple(f"{colour}-{piece}"
                for colour in ("white", "black")
                for piece in PIECES)

# The seven the detector's training recipe must cover, by the names the config and the README use.
AUGMENTATIONS = ("light", "contrast", "shadow", "blur", "jpeg", "perspective", "scale")

FORMATS = ("yolo-tar-gz", "roboflow-coco-zip")
GROUPINGS = ("prefix", "photo", "source")


@dataclass(frozen=True)
class GenericClass:
    """A source class for a piece of a colour the source does not record, e.g. "bishop"."""

    piece: str


@dataclass(frozen=True)
class ClassMap:
    """Which of the twelve a source's class becomes, by the source's own key: index or name."""

    by: str
    entries: Mapping[str, str | GenericClass | None]


@dataclass(frozen=True)
class Source:
    id: str
    name: str
    licence: str
    licence_url: str
    role: str
    format: str
    archive: str
    group: str
    classes: ClassMap
    url: str | None = None
    sha256: str | None = None
    api: str | None = None
    workspace: str | None = None
    project: str | None = None
    version: int | None = None
    export: str | None = None


@dataclass(frozen=True)
class MeasurementManifests:
    """A fixture manifest whose boards are measured and never trained on (ADR-0018)."""

    path: str
    base: str


@dataclass(frozen=True)
class HeldOut:
    """The owner's held-out photographs and their twelve-class annotation (issue #65)."""

    record: str
    annotation: str

@dataclass(frozen=True)
class Config:
    classes: tuple[str, ...]
    valid_fraction: float
    seed: str
    augmentation: Mapping[str, Mapping[str, Any]]
    measurement_manifests: tuple[MeasurementManifests, ...]
    held_out: HeldOut
    sources: tuple[Source, ...]


def load_config(path: Path) -> Config:
    path = Path(path)
    try:
        raw = json.loads(path.read_text())
    except OSError as error:
        raise ConfigError(f"{path}: cannot read the config: {error}") from error
    except json.JSONDecodeError as error:
        raise ConfigError(f"{path}: the config is not JSON: {error}") from error
    if not isinstance(raw, dict):
        raise ConfigError(f"{path}: the config must be a JSON object")

    where = str(path)
    classes = _classes(raw, where)
    splits = _object(raw, "splits", where)
    valid_fraction = splits.get("valid_fraction")
    if not isinstance(valid_fraction, (int, float)) or isinstance(valid_fraction, bool) \
            or not 0 < valid_fraction < 1:
        raise ConfigError(f"{where}: splits.valid_fraction must be a fraction between 0 and 1")
    seed = splits.get("seed")
    if not isinstance(seed, str) or not seed:
        raise ConfigError(f"{where}: splits.seed must be a non-empty string")
    augmentation = _augmentation(raw, where)
    manifests = _manifests(raw, where)
    held_out = _held_out(raw, where)
    sources = _sources(raw, classes, where)
    return Config(classes=classes, valid_fraction=float(valid_fraction), seed=seed,
                  augmentation=augmentation, measurement_manifests=manifests,
                  held_out=held_out, sources=sources)


def _classes(raw: Mapping[str, Any], where: str) -> tuple[str, ...]:
    classes = raw.get("classes")
    if not isinstance(classes, list) or not all(isinstance(name, str) for name in classes):
        raise ConfigError(f"{where}: classes must be a list of the twelve piece names")
    if len(set(classes)) != len(classes):
        duplicates = sorted({name for name in classes if classes.count(name) > 1})
        raise ConfigError(f"{where}: classes names {duplicates} more than once")
    if set(classes) != set(CLASSES):
        unknown = sorted(set(classes) - set(CLASSES))
        missing = sorted(set(CLASSES) - set(classes))
        raise ConfigError(
            f"{where}: classes must be exactly the twelve pieces; unknown {unknown}, missing {missing}")
    return tuple(classes)


def _augmentation(raw: Mapping[str, Any], where: str) -> Mapping[str, Mapping[str, Any]]:
    augmentation = raw.get("augmentation")
    if not isinstance(augmentation, dict):
        raise ConfigError(f"{where}: augmentation must be an object")
    missing = [name for name in AUGMENTATIONS if name not in augmentation]
    if missing:
        raise ConfigError(
            f"{where}: augmentation is missing {missing}; the corpus records all seven of "
            f"{list(AUGMENTATIONS)}")
    for name in AUGMENTATIONS:
        entry = augmentation[name]
        if not isinstance(entry, dict) or not isinstance(entry.get("transform"), str) \
                or not entry["transform"]:
            raise ConfigError(f"{where}: augmentation.{name} must name a transform")
        params = entry.get("params")
        if not isinstance(params, dict):
            raise ConfigError(f"{where}: augmentation.{name}.params must be an object")
        probability = params.get("p")
        if not isinstance(probability, (int, float)) or isinstance(probability, bool) \
                or not 0 < probability <= 1:
            raise ConfigError(f"{where}: augmentation.{name}.params.p must be a probability")
    return {name: augmentation[name] for name in AUGMENTATIONS}


def _manifests(raw: Mapping[str, Any], where: str) -> tuple[MeasurementManifests, ...]:
    measurement = raw.get("measurement_only")
    if not isinstance(measurement, dict) or not isinstance(measurement.get("manifests"), list):
        raise ConfigError(f"{where}: measurement_only.manifests must be a list")
    manifests = []
    for entry in measurement["manifests"]:
        if not isinstance(entry, dict) or not isinstance(entry.get("path"), str) \
                or not isinstance(entry.get("base"), str):
            raise ConfigError(
                f"{where}: each measurement_only manifest needs a path and a base")
        manifests.append(MeasurementManifests(path=entry["path"], base=entry["base"]))
    if not manifests:
        raise ConfigError(
            f"{where}: measurement_only.manifests is empty; the measurement boards must stay out")
    return tuple(manifests)


def _held_out(raw: Mapping[str, Any], where: str) -> HeldOut:
    """The twenty and their boxes: a corpus without them cannot say how good the detector is."""
    held_out = raw.get("held_out")
    if not isinstance(held_out, dict):
        raise ConfigError(
            f"{where}: held_out must be an object naming the record and the annotation of the "
            f"boards that are measured and never trained on (issue #65)")
    for key in ("record", "annotation"):
        if not isinstance(held_out.get(key), str) or not held_out[key]:
            raise ConfigError(f"{where}: held_out.{key} must be a path")
    return HeldOut(record=held_out["record"], annotation=held_out["annotation"])


def _sources(raw: Mapping[str, Any], classes: tuple[str, ...], where: str) -> tuple[Source, ...]:
    entries = raw.get("sources")
    if not isinstance(entries, list) or not entries:
        raise ConfigError(f"{where}: sources must be a non-empty list")
    sources = []
    seen: set[str] = set()
    for entry in entries:
        source = _source(entry, classes, where)
        if source.id in seen:
            raise ConfigError(f"{where}: two sources are named {source.id}")
        seen.add(source.id)
        sources.append(source)
    return tuple(sources)


def _source(raw: Any, classes: tuple[str, ...], where: str) -> Source:
    if not isinstance(raw, dict):
        raise ConfigError(f"{where}: each source must be an object")
    for key in ("id", "name", "licence", "licence_url", "role", "format", "archive"):
        if not isinstance(raw.get(key), str) or not raw[key]:
            raise ConfigError(f"{where}: a source is missing {key}")
    name = raw["id"]
    if raw["format"] not in FORMATS:
        raise ConfigError(
            f"{where}: source {name} has format {raw['format']!r}; this tooling reads {list(FORMATS)}")
    group = raw.get("group")
    if not isinstance(group, dict) or group.get("by") not in GROUPINGS:
        raise ConfigError(
            f"{where}: source {name} needs group.by, one of {list(GROUPINGS)}")

    if raw["role"] != "training":
        raise ConfigError(
            f"{where}: source {name} has role {raw['role']!r}; this corpus is built from training "
            f"sources")

    archive = raw["archive"]
    if Path(archive).name != archive:
        raise ConfigError(f"{where}: source {name}'s archive must be a file name, not a path")

    known = _class_map(raw.get("classes"), classes, name, where)
    common = dict(id=name, name=raw["name"], licence=raw["licence"],
                  licence_url=raw["licence_url"], role=raw["role"], format=raw["format"],
                  archive=archive, group=group["by"], classes=known,
                  url=_optional(raw, "url"), sha256=_optional(raw, "sha256"),
                  api=_optional(raw, "api"), workspace=_optional(raw, "workspace"),
                  project=_optional(raw, "project"), version=raw.get("version"),
                  export=_optional(raw, "export"))
    if raw["format"] == "yolo-tar-gz" and not common["url"]:
        raise ConfigError(f"{where}: source {name} needs url to download its archive")
    if raw["format"] == "roboflow-coco-zip":
        for key in ("api", "workspace", "project", "export"):
            if not common[key]:
                raise ConfigError(f"{where}: source {name} needs {key} to export from Roboflow")
        if not isinstance(common["version"], int) or isinstance(common["version"], bool):
            raise ConfigError(f"{where}: source {name} needs an integer version")
    return Source(**common)


def _class_map(raw: Any, classes: tuple[str, ...], name: str,
               where: str) -> ClassMap:
    if not isinstance(raw, dict):
        raise ConfigError(f"{where}: source {name} needs a classes map")
    by = raw.get("by")
    if by not in ("index", "name"):
        raise ConfigError(f"{where}: source {name}'s classes.by must be index or name")
    entries = raw.get("map")
    if not isinstance(entries, dict) or not entries:
        raise ConfigError(f"{where}: source {name}'s classes.map is empty")
    if by == "index":
        keys = sorted(entries, key=lambda key: int(key) if str(key).isdigit() else -1)
        if [str(index) for index in range(len(keys))] != keys:
            raise ConfigError(
                f"{where}: source {name}'s class indices must run 0..{len(keys) - 1}, "
                f"and they are {keys}")
    mapped: dict[str, str | GenericClass | None] = {}
    for key, target in entries.items():
        if target is None:
            mapped[key] = None
        elif isinstance(target, str):
            if target not in classes:
                raise ConfigError(
                    f"{where}: source {name} maps {key!r} to {target!r}, which is not one of the "
                    f"twelve")
            mapped[key] = target
        elif isinstance(target, dict) and set(target) == {"infer_colour_of"}:
            piece = target["infer_colour_of"]
            if piece not in PIECES or f"white-{piece}" not in classes:
                raise ConfigError(
                    f"{where}: source {name} infers the colour of {piece!r}, which has no white and "
                    f"black class among the twelve")
            mapped[key] = GenericClass(piece=piece)
        else:
            raise ConfigError(
                f"{where}: source {name} maps {key!r} to {target!r}; a class map value is one of "
                f"the twelve, null, or {{'infer_colour_of': <piece>}}")
    return ClassMap(by=by, entries=mapped)


def _object(raw: Mapping[str, Any], key: str, where: str) -> Mapping[str, Any]:
    value = raw.get(key)
    if not isinstance(value, dict):
        raise ConfigError(f"{where}: {key} must be an object")
    return value


def _optional(raw: Mapping[str, Any], key: str) -> str | None:
    value = raw.get(key)
    return value if isinstance(value, str) and value else None
