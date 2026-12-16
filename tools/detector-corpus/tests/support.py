"""Synthetic sources for the corpus tooling's tests.

The real sources are gigabytes of third-party photographs, so the tests build archives that are the
same shape and a few hundred bytes each: a source archive is a source archive, and what the tooling
does with one is what these tests observe. The images are headers with the stated dimensions — the
tooling reads a size and copies bytes, and never decodes a photo.

Nothing here is committed as an image; the two exceptions are the manifests the repo already keeps,
which the measurement-board tests read as they are.
"""
from __future__ import annotations

import hashlib
import json
import struct
import sys
import tarfile
import zipfile
import zlib
from pathlib import Path

TOOL = Path(__file__).resolve().parents[1]
if str(TOOL) not in sys.path:
    sys.path.insert(0, str(TOOL))

PACKAGES = ["white-pawn", "white-knight", "white-bishop", "white-rook", "white-queen", "white-king",
            "black-pawn", "black-knight", "black-bishop", "black-rook", "black-queen", "black-king"]

AUGMENTATIONS = ["light", "contrast", "shadow", "blur", "jpeg", "perspective", "scale"]


def png_bytes(width: int, height: int, marker: str = "image") -> bytes:
    """A real, decodable PNG of the given size: one RGB row per scanline, all black.

    `marker` rides in a tEXt chunk, so two images of one size are two different files — as two
    photographs are — without changing what the size reader sees.
    """
    def chunk(tag: bytes, data: bytes) -> bytes:
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    raw = b"".join(b"\x00" + b"\x00\x00\x00" * width for _ in range(height))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
            + chunk(b"tEXt", b"Comment\x00" + marker.encode())
            + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def jpeg_bytes(width: int, height: int, marker: str = "image") -> bytes:
    """A JPEG with a frame header of the given size.

    It is a header, not a photograph: the tooling reads the frame size and copies the bytes, and
    never decodes an image, so this is the whole of what a JPEG has to be for it. The real-photograph
    case is covered by the repository's own fixture photographs, which one test reads.

    `marker` rides in a comment segment, so two images of one size are two different files, as two
    photographs are. The same widths, height and marker is the same bytes, which is what the
    duplicate test wants.
    """
    app0 = (b"\xff\xe0" + struct.pack(">H", 16) + b"JFIF\x00" + b"\x01\x01\x00"
            + struct.pack(">HH", 1, 1) + b"\x00\x00")
    sof = (b"\xff\xc0" + struct.pack(">H", 17) + struct.pack(">BHHB", 8, height, width, 3)
           + b"\x01\x11\x00\x02\x11\x01\x03\x11\x01")
    payload = marker.encode()
    comment = b"\xff\xfe" + struct.pack(">H", len(payload) + 2) + payload
    return b"\xff\xd8" + app0 + comment + sof + b"\xff\xd9"


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def acapitani_archive(path: Path, images: dict[str, bytes],
                      labels: dict[str, list[tuple[int, float, float, float, float]]],
                      split_of: dict[str, str] | None = None) -> Path:
    """A tar.gz laid out like the acapitani export: labels and images under a `dataset/` root.

    `labels` is keyed by the image's stem, and each box is (class id, x centre, y centre, w, h) in
    fractions of the image, as YOLO writes them.
    """
    split_of = split_of or {}
    with tarfile.open(path, "w:gz") as tar:
        for name, data in images.items():
            add_bytes(tar, f"dataset/images/{split_of.get(name, 'train')}/{name}", data)
        stem_split = {Path(name).stem: split_of.get(name, "train") for name in images}
        for stem, boxes in labels.items():
            split = stem_split.get(stem, "train")
            lines = "\n".join(" ".join(str(part) for part in box) for box in boxes)
            add_bytes(tar, f"dataset/labels/{split}/{stem}.txt", (lines + "\n").encode())
    return path


def roboflow_archive(path: Path, splits: dict[str, dict[str, tuple[bytes, list[list[float]]]]],
                     categories: list[str],
                     boxes: dict[str, list[tuple[str, list[float]]]] | None = None) -> Path:
    """A zip laid out like a Roboflow COCO export.

    `splits` maps a split name (`train`, `valid`, `test`) to {file name: (image bytes, [coco box])},
    where a box is [x, y, w, h] in pixels and belongs to category 0. `boxes` maps a file name to
    (category name, box) pairs when a test needs another class; it takes precedence.
    """
    named = list(categories)
    for entries in (boxes or {}).values():
        for category, _ in entries:
            if category not in named:
                named.append(category)
    categories = named
    with zipfile.ZipFile(path, "w") as zf:
        for split, images in splits.items():
            catalogue = {"info": {}, "licenses": [], "categories": [
                {"id": index, "name": name, "supercategory": "none"}
                for index, name in enumerate(categories)
            ], "images": [], "annotations": []}
            for index, (name, (data, _)) in enumerate(sorted(images.items())):
                zf.writestr(f"{split}/{name}", data)
                width, height = _read_size(data)
                catalogue["images"].append(
                    {"id": index, "file_name": name, "width": width, "height": height})
                annotation_id = len(catalogue["annotations"])
                entries = (boxes or {}).get(name)
                if entries is None:
                    entries = [(categories[0], box) for box in images[name][1]]
                for category, box in entries:
                    catalogue["annotations"].append({
                        "id": annotation_id,
                        "image_id": index,
                        "category_id": categories.index(category),
                        "bbox": list(box),
                        "area": box[2] * box[3],
                        "iscrowd": 0,
                    })
                    annotation_id += 1
            zf.writestr(f"{split}/_annotations.coco.json", json.dumps(catalogue))
    return path


def _read_size(data: bytes) -> tuple[int, int]:
    """The size a test image states, read here rather than by the code under test.

    An expected value has to come from somewhere other than the implementation, so this is the test
    suite's own small reader, not an import of the tooling's.
    """
    if data[:8] == b"\x89PNG\r\n\x1a\n":
        return struct.unpack(">II", data[16:24])
    index = 2
    while index < len(data):
        marker = data[index + 1]
        length = struct.unpack(">H", data[index + 2:index + 4])[0]
        if marker in (0xC0, 0xC1, 0xC2):
            height, width = struct.unpack(">HH", data[index + 5:index + 9])
            return width, height
        index += 2 + length
    raise ValueError("not a PNG or JPEG")


def add_bytes(tar: tarfile.TarFile, name: str, data: bytes) -> None:
    import io
    info = tarfile.TarInfo(name)
    info.size = len(data)
    tar.addfile(info, io.BytesIO(data))


def write_held_out(repo: Path, boards: dict[str, bytes],
                   boxes: int = 1, categories: list[str] | None = None) -> None:
    """The twenty's record and their twelve-class annotation, scaled down to a board or two."""
    directory = repo / "held-out"
    (directory / "boards").mkdir(parents=True, exist_ok=True)
    categories = categories or list(PACKAGES)
    record_boards = []
    images = []
    annotations = []
    for index, (name, data) in enumerate(sorted(boards.items()), start=1):
        (directory / "boards" / name).write_bytes(data)
        width, height = _read_size(data)
        file_name = f"held-out/boards/{name}"
        record_boards.append({
            "id": f"owner-board-{index + 1:02d}",
            "file": file_name,
            "sha256": sha256(data),
            "pixels": {"width": width, "height": height},
        })
        images.append({"id": index, "file_name": file_name, "width": width, "height": height})
        for _ in range(boxes):
            annotations.append({
                "id": len(annotations) + 1,
                "image_id": index,
                "category_id": 0,
                "bbox": [1.0, 1.0, width / 4, height / 4],
                "area": (width / 4) * (height / 4),
                "iscrowd": 0,
            })
    write_json(directory / "record.json", {
        "boards": record_boards,
        "reserve": [],
        "permission": {"recorded_in": "held-out/permission.md",
                       "training": "measurement-only"},
    })
    (directory / "permission.md").write_text("the owner's written permission\n")
    write_json(directory / "annotations.json", {
        "categories": [{"id": index, "name": name, "supercategory": "chess-piece"}
                       for index, name in enumerate(categories)],
        "images": images,
        "annotations": annotations,
    })


def write_json(path: Path, value: object) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=1))
    return path


def write_manifest_boards(repo: Path, boards: dict[str, bytes],
                          owner_permitted: dict[str, bytes] | None = None) -> None:
    """The measurement records the corpus tooling reads: the spike's six and the owner's set."""
    (repo / "spike").mkdir(parents=True, exist_ok=True)
    (repo / "owner").mkdir(parents=True, exist_ok=True)
    spike = {"description": "the six fixture photographs", "fixtures": [
        {"id": f"fixture-{index}", "file": f"fixtures/{name}",
         "sha256": sha256(data)}
        for index, (name, data) in enumerate(sorted(boards.items()))
    ]}
    for name, data in boards.items():
        (repo / "spike" / "fixtures").mkdir(parents=True, exist_ok=True)
        (repo / "spike" / "fixtures" / name).write_bytes(data)
    write_json(repo / "spike" / "manifest.json", spike)

    fixtures = []
    for index, (name, data) in enumerate(sorted((owner_permitted or {}).items())):
        fixtures.append({"id": f"permitted-{index}", "file": f"boards/{name}",
                         "sha256": sha256(data),
                         "provenance": {"training": "permitted",
                                        "written_permission": "a letter"}})
        (repo / "owner" / "boards").mkdir(parents=True, exist_ok=True)
        (repo / "owner" / "boards" / name).write_bytes(data)
    owner = {"description": "the owner's boards", "fixtures": [
        {"id": "owner-board-01", "file": "boards/measurement-board.jpg",
         "sha256": sha256(b"a board that is measured only"),
         "provenance": {"training": "measurement-only"}},
    ] + fixtures}
    (repo / "owner" / "boards").mkdir(parents=True, exist_ok=True)
    (repo / "owner" / "boards" / "measurement-board.jpg").write_bytes(
        b"a board that is measured only")
    write_json(repo / "owner" / "manifest.json", owner)


def corpus_config(sources: list[dict] | None = None,
                  manifests: list[dict] | None = None) -> dict:
    """A config of the committed shape, scaled down to two local sources."""
    return {
        "classes": list(PACKAGES),
        "splits": {"valid_fraction": 0.5, "seed": "tests"},
        "augmentation": {name: {"transform": f"Transform-{name}", "params": {"p": 0.3}}
                         for name in AUGMENTATIONS},
        "measurement_only": {
            "manifests": manifests or [
                {"path": "spike/manifest.json", "base": "spike"},
                {"path": "owner/manifest.json", "base": "owner"},
            ],
        },
        "held_out": {
            "record": "held-out/record.json",
            "annotation": "held-out/annotations.json",
        },
        "sources": sources or [acapitani_source(), roboflow_source()],
    }


def acapitani_source(**overrides) -> dict:
    source = {
        "id": "acapitani",
        "name": "acapitani/chesspiece-detection-yolo",
        "licence": "MIT",
        "licence_url": "https://huggingface.co/datasets/acapitani/chesspiece-detection-yolo",
        "role": "training",
        "format": "yolo-tar-gz",
        "url": "https://example.invalid/acapitani.tar.gz",
        "archive": "acapitani.tar.gz",
        "group": {"by": "prefix"},
        "classes": {"by": "index", "map": {
            "0": "white-pawn", "1": "white-rook", "2": "white-knight", "3": "white-bishop",
            "4": "white-queen", "5": "white-king", "6": "black-pawn", "7": "black-rook",
            "8": "black-knight", "9": "black-bishop", "10": "black-queen", "11": "black-king",
            "12": None,
        }},
    }
    source.update(overrides)
    return source


def roboflow_source(**overrides) -> dict:
    source = {
        "id": "roboflow-chess-pieces",
        "name": "Roboflow 100: chess-pieces-mjzgj",
        "licence": "CC BY 4.0",
        "licence_url": "https://creativecommons.org/licenses/by/4.0/",
        "role": "training",
        "format": "roboflow-coco-zip",
        "workspace": "roboflow-100",
        "project": "chess-pieces-mjzgj",
        "version": 2,
        "export": "coco",
        "api": "https://api.roboflow.com",
        "archive": "roboflow.zip",
        "group": {"by": "source"},
        "classes": {"by": "name", "map": {
            "chess-pieces": None,
            "bishop": {"infer_colour_of": "bishop"},
            "black-bishop": "black-bishop", "black-king": "black-king",
            "black-knight": "black-knight", "black-pawn": "black-pawn",
            "black-queen": "black-queen", "black-rook": "black-rook",
            "white-bishop": "white-bishop", "white-king": "white-king",
            "white-knight": "white-knight", "white-pawn": "white-pawn",
            "white-queen": "white-queen", "white-rook": "white-rook",
        }},
    }
    source.update(overrides)
    return source
