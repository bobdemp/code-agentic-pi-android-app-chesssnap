"""Build the detector's training corpus from the two licence-clean public sources.

The public interface is `build_corpus`: a config, a staging directory that git ignores, and the
archives of the two sources — one of which the owner supplies by API key or by hand. It writes one
twelve-class COCO corpus, split by board, and nothing else. The README records the sources, their
licences and the hand-off.

`CorpusError` is a refusal that says what is missing or wrong; `HandoffNeeded` is the one the owner
sees when a source archive is not in the staging directory. A refusal writes no corpus at all.
"""
from __future__ import annotations

from .config import AUGMENTATIONS, CLASSES, Config, ConfigError, load_config
from .corpus import build_corpus
from .errors import CorpusError, HandoffNeeded

__all__ = ["AUGMENTATIONS", "CLASSES", "Config", "ConfigError", "CorpusError", "HandoffNeeded",
           "build_corpus", "load_config"]
