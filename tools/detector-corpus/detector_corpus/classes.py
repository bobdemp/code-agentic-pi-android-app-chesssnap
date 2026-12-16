"""Which of the twelve a source's class becomes.

The config says the mapping; this module applies it photograph by photograph, because one of the
decisions is about the photograph rather than the class. A source's plain "bishop" names a piece
without its colour, so its colour is taken from the other pieces that source labelled in the same
photograph. If they are all one colour, the bishop is that colour. If both colours stand on the
photograph, or nothing else does, the colour is not unambiguous: the photograph is excluded rather
than the box, because an unlabelled piece left in a training image teaches the detector a false
negative.

A class the source annotates that the config does not map is refused, not dropped. The only classes
dropped are the ones the config deliberately maps to nothing.
"""
from __future__ import annotations

from dataclasses import dataclass

from .config import GenericClass, Source
from .errors import CorpusError
from .sources import ScannedImage

_MISSING = object()


@dataclass(frozen=True)
class MappedBox:
    category: str
    bbox: tuple[float, float, float, float]


@dataclass(frozen=True)
class MappedImage:
    source: Source
    scanned: ScannedImage
    boxes: tuple[MappedBox, ...]


@dataclass(frozen=True)
class MappingResult:
    images: list[MappedImage]
    dropped: dict[str, int]
    ambiguous: list[ScannedImage]


def map_classes(source: Source, scanned: list[ScannedImage]) -> MappingResult:
    images: list[MappedImage] = []
    dropped: dict[str, int] = {}
    ambiguous: list[ScannedImage] = []
    for picture in scanned:
        mapped = _map_image(source, picture, dropped)
        if mapped is None:
            ambiguous.append(picture)
        else:
            images.append(mapped)
    return MappingResult(images=images, dropped=dropped, ambiguous=ambiguous)


def _map_image(source: Source, picture: ScannedImage,
               dropped: dict[str, int]) -> MappedImage | None:
    entries = source.classes.entries
    colours: set[str] = set()
    generic: list[tuple[int, str, tuple[float, float, float, float]]] = []
    mapped: list[tuple[int, MappedBox]] = []
    for index, box in enumerate(picture.boxes):
        target = entries.get(box.source_class, _MISSING)
        if target is _MISSING:
            raise CorpusError(
                f"source {source.id} annotates class {box.source_class!r} in {picture.name}, and "
                f"{source.id}'s classes map in the config does not name it; add it to the map, or "
                f"map it to null to drop it")
        if target is None:
            dropped[box.source_class] = dropped.get(box.source_class, 0) + 1
        elif isinstance(target, GenericClass):
            generic.append((index, target.piece, box.bbox))
        else:
            colours.add(target.split("-", 1)[0])
            mapped.append((index, MappedBox(category=target, bbox=box.bbox)))

    if generic:
        if len(colours) != 1:
            return None
        colour = next(iter(colours))
        for index, piece, bbox in generic:
            mapped.append((index, MappedBox(category=f"{colour}-{piece}", bbox=bbox)))
    return MappedImage(source=source, scanned=picture,
                       boxes=tuple(box for _, box in sorted(mapped, key=lambda entry: entry[0])))
