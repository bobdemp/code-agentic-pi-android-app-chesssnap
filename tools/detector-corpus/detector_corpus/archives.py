"""The two source archives: where they come from, and the hand-off when one has to be supplied.

The acapitani archive is public, so this module downloads it and checks the SHA-256 the config pins.
The Roboflow archive is behind the owner's API key and the Roboflow site refuses this environment,
so there are two ways to supply it: an API key, which this module uses to ask the API for the
version's export link and fetch it, or an archive put where the refusal says to put it. Every
hand-off is decided before anything is downloaded, so a run that cannot finish costs no bandwidth,
and a run that refuses writes nothing.
"""
from __future__ import annotations

import hashlib
import json
import os
import shutil
import sys
import urllib.request
from dataclasses import dataclass
from pathlib import Path
from typing import Mapping

from .config import Config, Source
from .errors import CorpusError, HandoffNeeded

# The CLI's flags for the two sources, and the only place their names are spelled out.
ARCHIVE_FLAGS = {"acapitani": "--acapitani-archive",
                 "roboflow-chess-pieces": "--roboflow-archive"}
_CHUNK = 1 << 20


@dataclass(frozen=True)
class ResolvedArchive:
    path: Path
    sha256: str


def resolve_archives(config: Config, staging: Path, archives: Mapping[str, Path],
                     roboflow_api_key: str | None) -> dict[str, ResolvedArchive]:
    """Both archives, or a `HandoffNeeded` naming the ways — before anything is downloaded.

    A hand-off is checked for every source first, so a run that cannot finish does not spend ten
    minutes downloading the archive it could have fetched. Only then are the rest downloaded, and
    each archive is pinned where the config pins it.
    """
    downloads = staging / "downloads"
    resolved: dict[str, ResolvedArchive] = {}
    for source in config.sources:
        found = _staged(source, downloads, archives)
        if found is not None:
            resolved[source.id] = _archive_record(source, found)
    unavailable = [source for source in config.sources
                   if source.id not in resolved and not _can_download(source, roboflow_api_key)]
    if unavailable:
        raise HandoffNeeded(_handoff_message(unavailable, downloads))
    for source in config.sources:
        if source.id in resolved:
            continue
        destination = downloads / source.archive
        destination.parent.mkdir(parents=True, exist_ok=True)
        _download_source(source, destination, roboflow_api_key)
        resolved[source.id] = _archive_record(source, destination)
    return resolved


def _staged(source: Source, downloads: Path, archives: Mapping[str, Path]) -> Path | None:
    given = archives.get(source.id)
    if given is not None:
        if not Path(given).is_file():
            raise CorpusError(f"{given}: the archive given for source {source.id} is not a file")
        return Path(given)
    staged = downloads / source.archive
    return staged if staged.is_file() else None


def _can_download(source: Source, roboflow_api_key: str | None) -> bool:
    return source.format == "yolo-tar-gz" or bool(roboflow_api_key)


def _download_source(source: Source, destination: Path,
                     roboflow_api_key: str | None) -> None:
    also = f"or pass {ARCHIVE_FLAGS[source.id]} <file>" if source.id in ARCHIVE_FLAGS \
        else "or download it there yourself"
    if source.format == "yolo-tar-gz":
        _download(source.url, destination, source, secret=None, also=also)
    else:
        link = _roboflow_export_link(source, roboflow_api_key or "")
        _download(link, destination, source, secret=roboflow_api_key, also=also)


def _archive_record(source: Source, path: Path) -> ResolvedArchive:
    digest = sha256_of(path)
    if source.sha256 and digest != source.sha256:
        raise CorpusError(
            f"{path}: this is not the archive the config pins for {source.id} "
            f"(sha256 {digest}, expected {source.sha256}); delete it and build again")
    return ResolvedArchive(path=path, sha256=digest)


def _handoff_message(missing: list[Source], downloads: Path) -> str:
    lines = ["The corpus is missing a source archive. Nothing was written.", ""]
    for source in missing:
        path = downloads / source.archive
        lines.append(f"  {source.id} ({source.name}, {source.licence})")
        lines.append(f"    no archive at {path}")
        if source.format == "roboflow-coco-zip":
            lines.append(
                "    Set ROBOFLOW_API_KEY (or pass --roboflow-api-key) and this run exports the "
                f"{source.export} dataset from Roboflow and downloads it, or save the export "
                "yourself at that path (or pass --roboflow-archive <file>).")
        else:
            flag = f" (or pass {ARCHIVE_FLAGS[source.id]} <file>)" \
                if source.id in ARCHIVE_FLAGS else ""
            lines.append(
                f"    Download it from {source.url} to that path{flag}, or run this with a working "
                f"network.")
        lines.append("")
    return "\n".join(lines)


def _roboflow_export_link(source: Source, api_key: str) -> str:
    """Roboflow's signed link to the version's export, asked for rather than scraped from the site."""
    url = (f"{source.api.rstrip('/')}/{source.workspace}/{source.project}/{source.version}"
           f"/{source.export}?api_key={api_key}&nocache=true")
    try:
        with urllib.request.urlopen(url, timeout=120) as response:
            payload = json.load(response)
    except Exception as error:  # urllib's errors carry the URL, and the URL carries the key
        raise CorpusError(
            f"Roboflow {source.workspace}/{source.project} version {source.version}: could not ask "
            f"for the {source.export} export: {_redact(str(error), api_key)}") from error
    if payload.get("ready") is False:
        raise CorpusError(
            f"Roboflow is still preparing the {source.export} export "
            f"({payload.get('progress', 0)}); run again in a minute")
    link = (payload.get("export") or {}).get("link")
    if not isinstance(link, str) or not link:
        raise CorpusError(
            f"Roboflow {source.workspace}/{source.project} version {source.version} answered "
            f"without an export link; the project must offer a {source.export} export")
    return link


def _download(url: str, destination: Path, source: Source, secret: str | None,
              also: str) -> None:
    partial = destination.with_name(f"{destination.name}.part")
    print(f"Downloading {source.name} ({source.licence}) to {destination}", file=sys.stderr)
    try:
        with urllib.request.urlopen(url, timeout=120) as response, partial.open("wb") as target:
            shutil.copyfileobj(response, target, _CHUNK)
    except Exception as error:
        partial.unlink(missing_ok=True)
        # The link carries a key of its own, and the API key can appear in a redirect's URL.
        detail = _redact(str(error).replace(url, "<the download link>"), secret)
        raise CorpusError(
            f"{destination}: could not download {source.name}: {detail}; "
            f"put the archive there yourself, {also}") from error
    os.replace(partial, destination)


def _redact(text: str, secret: str | None) -> str:
    return text.replace(secret, "<redacted>") if secret else text


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(_CHUNK), b""):
            digest.update(block)
    return digest.hexdigest()


