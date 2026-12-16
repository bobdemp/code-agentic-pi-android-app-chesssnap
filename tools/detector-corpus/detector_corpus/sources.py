"""The two source archives, read as images with boxes.

Each archive is read twice and never unpacked: `scan` states every image and its boxes, and
`copy_images` copies the chosen images out, hashing each in the same pass. A tar.gz is streamed
twice; a zip is seekable, so its second pass is cheap. No image is decoded: a photograph states its
own size in its header, which is all YOLO's normalised boxes need.

Foreign-data handling is deliberately strict: a label without its image, a malformed label, a zip
without a COCO export, an image whose bytes disagree with its own record, and a file that is neither
JPEG nor PNG are all refused with the archive and the file named. A source that is quietly read
short is a corpus that is quietly wrong.
"""
from __future__ import annotations

import hashlib
import json
import re
import struct
import tarfile
import zipfile
from dataclasses import dataclass
from pathlib import Path
from typing import BinaryIO, Mapping

from .errors import CorpusError

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
_CHUNK = 1 << 20
_JPEG_START_OF_FRAME = (0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7,
                        0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF)
_YOLO_MEMBER = re.compile(r"(?:^|/)(images|labels)/([^/]+)/([^/]+)$")


@dataclass(frozen=True)
class Box:
    """One annotated piece: the source's own class key, and x, y, width, height in pixels."""

    source_class: str
    bbox: tuple[float, float, float, float]


@dataclass(frozen=True)
class _Picture:
    name: str
    member: str
    width: int
    height: int


@dataclass(frozen=True)
class ScannedImage:
    """One photograph of a source, with every box the source labelled it with."""

    name: str
    member: str
    width: int
    height: int
    boxes: tuple[Box, ...]


class YoloTarArchive:
    """The acapitani export: `images/<split>/<stem>.<ext>` and `labels/<split>/<stem>.txt`."""

    def __init__(self, path: Path) -> None:
        self.path = Path(path)

    def scan(self) -> list[ScannedImage]:
        pictures: dict[tuple[str, str], _Picture] = {}
        labels: dict[tuple[str, str], tuple[str, str]] = {}
        with tarfile.open(self.path, "r:*") as tar:
            for member in tar:
                if not member.isfile():
                    continue
                matched = _YOLO_MEMBER.search(member.name)
                if not matched:
                    continue
                kind, split, name = matched.groups()
                key = (split, Path(name).stem)
                if kind == "labels":
                    if name.endswith(".txt"):
                        labels[key] = (member.name, self._text(tar, member, member.name))
                else:
                    width, height = self._size(tar, member)
                    pictures[key] = _Picture(name=name, member=member.name,
                                             width=width, height=height)

        orphaned = sorted(member_name for key, (member_name, _) in labels.items()
                          if key not in pictures)
        if orphaned:
            raise CorpusError(
                f"{self.path}: {len(orphaned)} label files have no image, e.g. {orphaned[0]}")

        scanned = []
        for key, picture in pictures.items():
            label = labels.get(key)
            boxes = () if label is None else tuple(
                self._boxes(label[1], label[0], picture.width, picture.height))
            scanned.append(ScannedImage(name=picture.name, member=picture.member,
                                        width=picture.width, height=picture.height,
                                        boxes=boxes))
        scanned.sort(key=lambda image: image.member)
        return scanned

    def copy_images(self, destinations: Mapping[str, Path]) -> dict[str, str]:
        digests: dict[str, str] = {}
        with tarfile.open(self.path, "r:*") as tar:
            for member in tar:
                destination = destinations.get(member.name)
                if destination is None or not member.isfile():
                    continue
                with tar.extractfile(member) as source:
                    if source is None:
                        raise CorpusError(f"{self.path}: cannot read {member.name}")
                    digests[member.name] = _copy(source, destination)
        missing = sorted(set(destinations) - set(digests))
        if missing:
            raise CorpusError(
                f"{self.path}: {len(missing)} images could not be copied, e.g. {missing[0]}")
        return digests

    def _text(self, tar: tarfile.TarFile, member: tarfile.TarInfo, name: str) -> str:
        with tar.extractfile(member) as stream:
            if stream is None:
                raise CorpusError(f"{self.path}: cannot read {name}")
            return stream.read().decode("utf-8", "replace")

    def _size(self, tar: tarfile.TarFile, member: tarfile.TarInfo) -> tuple[int, int]:
        with tar.extractfile(member) as stream:
            if stream is None:
                raise CorpusError(f"{self.path}: cannot read {member.name}")
            try:
                return image_size(stream)
            except CorpusError as error:
                raise CorpusError(f"{self.path}: {member.name}: {error}") from error

    def _boxes(self, text: str, label_name: str, width: int,
               height: int) -> list[Box]:
        boxes = []
        for line_number, line in enumerate(text.splitlines(), start=1):
            fields = line.split()
            if not fields:
                continue
            if len(fields) != 5:
                raise CorpusError(
                    f"{self.path}: {label_name} line {line_number} is not "
                    f"'class x-centre y-centre width height'")
            try:
                source_class = str(int(fields[0]))
                centre_x, centre_y, box_width, box_height = (float(value)
                                                            for value in fields[1:])
            except ValueError as error:
                raise CorpusError(
                    f"{self.path}: {label_name} line {line_number} is not 'class x y w h': {error}"
                ) from error
            boxes.append(Box(source_class=source_class,
                             bbox=((centre_x - box_width / 2) * width,
                                   (centre_y - box_height / 2) * height,
                                   box_width * width,
                                   box_height * height)))
        return boxes


class RoboflowCocoArchive:
    """A Roboflow COCO export: `<split>/_annotations.coco.json` beside the split's images."""

    def __init__(self, path: Path) -> None:
        self.path = Path(path)

    def scan(self) -> list[ScannedImage]:
        scanned = []
        with zipfile.ZipFile(self.path) as archive:
            known = set(archive.namelist())
            annotations = sorted(name for name in known
                                 if Path(name).name == "_annotations.coco.json")
            if not annotations:
                raise CorpusError(
                    f"{self.path}: no _annotations.coco.json; a Roboflow COCO export has one per "
                    f"split")
            for annotation in annotations:
                split = Path(annotation).parent
                catalogue = json.loads(archive.read(annotation))
                categories = {entry["id"]: entry["name"]
                              for entry in catalogue.get("categories", [])}
                images = {entry["id"]: entry for entry in catalogue.get("images", [])}
                boxes: dict[int, list[Box]] = {}
                for entry in catalogue.get("annotations", []):
                    if entry.get("image_id") not in images:
                        raise CorpusError(
                            f"{self.path}: {annotation} annotates image {entry.get('image_id')}, "
                            f"which it does not list")
                    category = categories.get(entry.get("category_id"))
                    if category is None:
                        raise CorpusError(
                            f"{self.path}: {annotation} annotates category "
                            f"{entry.get('category_id')}, which it does not name")
                    boxes.setdefault(entry["image_id"], []).append(
                        Box(source_class=category,
                            bbox=tuple(float(value) for value in entry["bbox"])))
                for image_id, entry in images.items():
                    member = str(split / entry["file_name"])
                    if member not in known:
                        raise CorpusError(
                            f"{self.path}: {annotation} names {entry['file_name']}, which is not in "
                            f"the archive")
                    with archive.open(member) as stream:
                        width, height = image_size(stream)
                    if (entry.get("width"), entry.get("height")) != (width, height):
                        raise CorpusError(
                            f"{self.path}: {member} is {width}x{height}, but {annotation} records "
                            f"{entry.get('width')}x{entry.get('height')}")
                    scanned.append(ScannedImage(
                        name=Path(entry["file_name"]).name, member=member,
                        width=width, height=height, boxes=tuple(boxes.get(image_id, ()))))
        scanned.sort(key=lambda image: image.member)
        return scanned

    def copy_images(self, destinations: Mapping[str, Path]) -> dict[str, str]:
        digests: dict[str, str] = {}
        with zipfile.ZipFile(self.path) as archive:
            known = set(archive.namelist())
            for member, destination in destinations.items():
                if member not in known:
                    raise CorpusError(f"{self.path}: {member} is not in the archive")
                with archive.open(member) as source:
                    digests[member] = _copy(source, destination)
        return digests


def image_size(stream: BinaryIO) -> tuple[int, int]:
    """The pixel size a JPEG or PNG states in its own header.

    An image is never decoded: the corpus copies bytes, and both label formats are relative to the
    stored pixels, so the header is the whole truth the builder needs.
    """
    head = stream.read(24)
    if head[:8] == PNG_SIGNATURE:
        if head[12:16] != b"IHDR":
            raise CorpusError("PNG without an IHDR chunk")
        return struct.unpack(">II", head[16:24])
    if head[:2] == b"\xff\xd8":
        return _jpeg_size(stream, head)
    raise CorpusError("not a JPEG or PNG; the corpus tooling reads JPEG and PNG photographs")


def _jpeg_size(stream: BinaryIO, head: bytes) -> tuple[int, int]:
    buffer = head
    index = 2
    while True:
        while len(buffer) < index + 9:
            more = stream.read(1 << 16)
            if not more:
                raise CorpusError("truncated JPEG: no frame header")
            buffer += more
        if buffer[index] != 0xFF:
            raise CorpusError("malformed JPEG: no marker where one was expected")
        marker = buffer[index + 1]
        if marker == 0xFF:
            index += 1
            continue
        if marker in (0xD8, 0x01) or 0xD0 <= marker <= 0xD7:
            index += 2
            continue
        if marker == 0xDA:
            raise CorpusError("malformed JPEG: the scan starts before the frame header")
        length = int.from_bytes(buffer[index + 2:index + 4], "big")
        if marker in _JPEG_START_OF_FRAME:
            height = int.from_bytes(buffer[index + 5:index + 7], "big")
            width = int.from_bytes(buffer[index + 7:index + 9], "big")
            return width, height
        index += 2 + length


def _copy(source: BinaryIO, destination: Path) -> str:
    destination.parent.mkdir(parents=True, exist_ok=True)
    digest = hashlib.sha256()
    with destination.open("wb") as target:
        for block in iter(lambda: source.read(_CHUNK), b""):
            digest.update(block)
            target.write(block)
    return digest.hexdigest()
