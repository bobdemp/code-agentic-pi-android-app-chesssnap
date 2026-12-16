"""The refusals this tooling makes, and what each one promises.

`CorpusError` is a refusal that says what is missing or wrong, and nothing was written. `ConfigError`
is the narrower refusal of the config itself — a source class with no home among the twelve, a
missing augmentation — raised before a photograph is read. `HandoffNeeded` is the one the owner sees
when a source archive has to be supplied by hand: it names both ways to supply it.
"""
from __future__ import annotations


class CorpusError(Exception):
    """The corpus cannot be built as asked, and nothing was written."""


class ConfigError(CorpusError):
    """The config asks for something this tooling will not do."""


class HandoffNeeded(CorpusError):
    """A source archive the owner has to supply is not in the staging directory."""
