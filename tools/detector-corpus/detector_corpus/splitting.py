"""Where a board goes: training or validation, decided by a stable hash of the seed and the board.

The unit is the group, never the photograph on its own, so no board can appear in both a training
and a measurement split. The hash makes the decision reproducible: a rebuild puts the same board in
the same split, and a new board does not move the boards already assigned.
"""
from __future__ import annotations

import hashlib

from .config import Config, Source


def group_key(source: Source, file_name: str) -> str:
    """The board a photograph belongs to, qualified by its source so two sources cannot collide."""
    stem = file_name.rsplit(".", 1)[0]
    if source.group == "source":
        token = source.id
    elif source.group == "prefix":
        token = stem.split("-", 1)[0].split("_", 1)[0]
    elif source.group == "photo":
        token = stem
    else:  # the config admits no other rule
        raise AssertionError(f"unknown grouping {source.group!r}")
    return f"{source.id}/{token}"


def split_for(config: Config, group: str) -> str:
    """The split a group goes to, by a stable hash of the seed and the group."""
    digest = hashlib.sha256(f"{config.seed}\0{group}".encode()).digest()
    return "valid" if int.from_bytes(digest[:8], "big") < config.valid_fraction * (1 << 64) \
        else "train"
