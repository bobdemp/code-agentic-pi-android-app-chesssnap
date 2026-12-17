"""The refusals the detector's tooling raises, each naming what it could not accept."""


class RecipeError(Exception):
    """A config, record or run this tooling will not proceed with, saying why."""
