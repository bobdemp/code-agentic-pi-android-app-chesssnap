"""Reading the JSON records this tooling keeps and reads, with a refusal that names the file.

Every record — the recipe, the corpus config, the probe record, the export record, the fixture
boards — is a JSON object. A missing file, malformed JSON, or a record of another shape is refused
by name rather than raising a `TypeError` or `KeyError` somewhere downstream.
"""
from __future__ import annotations

import json
from pathlib import Path
from typing import Any

from .errors import RecipeError


def read_json_object(path: Path, what: str) -> dict[str, Any]:
    """The JSON object [path] holds, or a [RecipeError] naming the file and the [what] it is."""
    path = Path(path)
    try:
        raw = json.loads(path.read_text())
    except OSError as error:
        raise RecipeError(f"{path}: cannot read the {what}: {error}") from error
    except json.JSONDecodeError as error:
        raise RecipeError(f"{path}: the {what} is not JSON: {error}") from error
    if not isinstance(raw, dict):
        raise RecipeError(f"{path}: the {what} must be a JSON object")
    return raw
