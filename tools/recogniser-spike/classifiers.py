"""The two candidate classifiers, loaded as published and run on RGB crops.

* ``ZochessClassifier`` -- the ONNX classifier that accompanies the MIT
  ``3v3r51nc3/zochess-piece-models`` weights (DINOv2-small backbone).
* ``ChesscogClassifier`` -- the MIT ``georg-wolflein/chesscog`` release: an InceptionV3 piece
  classifier and a ResNet occupancy classifier trained on synthetic Blender renders.

Both take a batch of RGB crops and return ``(labels, probabilities)``.  Preprocessing follows
the published pipelines: PIL resize with bilinear interpolation, scale to [0, 1], then
ImageNet mean/std.  The chesscog crop and occupancy crop are ports of
``chesscog/piece_classifier/create_dataset.py`` and
``chesscog/occupancy_classifier/create_dataset.py``.
"""

from __future__ import annotations

import sys
import types

import cv2
import numpy as np
import onnxruntime as ort
from PIL import Image

from geometry import CANVAS, MARGIN_SQUARES, SQUARE_PX

IMAGENET_MEAN = np.array([0.485, 0.456, 0.406], np.float32)
IMAGENET_STD = np.array([0.229, 0.224, 0.225], np.float32)

ZOCHESS_PIECES = [
    "white-pawn",
    "white-knight",
    "white-bishop",
    "white-rook",
    "white-queen",
    "white-king",
    "black-pawn",
    "black-knight",
    "black-bishop",
    "black-rook",
    "black-queen",
    "black-king",
]

# ImageFolder sorts the directory names alphabetically; the release yaml records the same order.
CHESSCOG_PIECES = [
    "black-bishop",
    "black-king",
    "black-knight",
    "black-pawn",
    "black-queen",
    "black-rook",
    "white-bishop",
    "white-king",
    "white-knight",
    "white-pawn",
    "white-queen",
    "white-rook",
]

CHESSCOG_OCCUPANCY = ["empty", "occupied"]


def _batch(crops: list[np.ndarray], size: int) -> np.ndarray:
    resized = [
        np.asarray(Image.fromarray(crop).resize((size, size), Image.BILINEAR), np.float32) / 255.0
        for crop in crops
    ]
    array = np.stack(resized)
    return ((array - IMAGENET_MEAN) / IMAGENET_STD).transpose(0, 3, 1, 2)


def _softmax(logits: np.ndarray) -> np.ndarray:
    shifted = logits - logits.max(axis=1, keepdims=True)
    exponentiated = np.exp(shifted)
    return exponentiated / exponentiated.sum(axis=1, keepdims=True)


class ZochessClassifier:
    """The MIT DINOv2-S piece classifier, as a 25 MB int8 ONNX file."""

    def __init__(self, model_path: str) -> None:
        self.session = ort.InferenceSession(model_path, providers=["CPUExecutionProvider"])
        self.input_name = self.session.get_inputs()[0].name

    def predict(self, crops: list[np.ndarray]) -> tuple[list[str], np.ndarray]:
        if not crops:
            return [], np.zeros((0, len(ZOCHESS_PIECES)), np.float32)
        probabilities = _softmax(
            self.session.run(None, {self.input_name: _batch(crops, 224)})[0]
        )
        return [ZOCHESS_PIECES[index] for index in probabilities.argmax(axis=1)], probabilities


def _shim_chesscog_modules() -> None:
    """The release checkpoints are pickled classifier objects, not state dictionaries.

    torch.load needs the module paths that existed when they were saved.  The modules are
    only containers around the state; the executable model is ``._modules["model"]``.
    """

    class _Placeholder:
        pass

    def shim(module_name: str, class_name: str) -> None:
        parts = module_name.split(".")
        for end in range(1, len(parts) + 1):
            name = ".".join(parts[:end])
            module = sys.modules.get(name) or types.ModuleType(name)
            module.__path__ = []  # type: ignore[attr-defined]
            sys.modules[name] = module
        setattr(sys.modules[module_name], class_name, _Placeholder)

    shim("chesscog.piece_classifier.models", "InceptionV3")
    shim("chesscog.occupancy_classifier.models", "ResNet")


class ChesscogClassifier:
    """chesscog's piece classifier and its occupancy classifier (both used for the comparison)."""

    def __init__(self, piece_path: str, occupancy_path: str) -> None:
        import torch

        _shim_chesscog_modules()
        self._torch = torch
        self.piece = (
            torch.load(piece_path, map_location="cpu", weights_only=False)
            ._modules["model"]
            .eval()
        )
        self.occupancy = (
            torch.load(occupancy_path, map_location="cpu", weights_only=False)
            ._modules["model"]
            .eval()
        )

    def predict(self, crops: list[np.ndarray]) -> tuple[list[str], np.ndarray]:
        if not crops:
            return [], np.zeros((0, len(CHESSCOG_PIECES)), np.float32)
        with self._torch.no_grad():
            probabilities = _softmax(self.piece(self._torch.from_numpy(_batch(crops, 299))).numpy())
        return [CHESSCOG_PIECES[index] for index in probabilities.argmax(axis=1)], probabilities

    def predict_occupancy(self, crops: list[np.ndarray]) -> tuple[list[str], np.ndarray]:
        with self._torch.no_grad():
            probabilities = _softmax(
                self.occupancy(self._torch.from_numpy(_batch(crops, 100))).numpy()
            )
        return [CHESSCOG_OCCUPANCY[index] for index in probabilities.argmax(axis=1)], probabilities


def chesscog_piece_crop(warp: np.ndarray, row: int, col: int) -> np.ndarray:
    """Port of chesscog's ``crop_square`` for the piece classifier.

    The crop extends further above the square for far ranks (pieces are taller there in the
    photo), extends sideways on the outer files, and is flipped for the left half so the
    classifier sees a consistent corner.  It is placed at the bottom of a 2 x 4 square canvas.
    """
    square = SQUARE_PX
    margin = MARGIN_SQUARES * SQUARE_PX
    canvas_width = int(2 * square)
    canvas_height = int(4 * square)

    height_increase = 1.0 + (3.0 - 1.0) * ((7 - row) / 7)
    left_increase = 0.0 if col >= 4 else 0.25 + (1.0 - 0.25) * ((3 - col) / 3)
    right_increase = 0.0 if col < 4 else 0.25 + (1.0 - 0.25) * ((col - 4) / 3)

    x1 = int(margin + square * (col - left_increase))
    x2 = int(margin + square * (col + 1 + right_increase))
    y1 = int(margin + square * (row - height_increase))
    y2 = int(margin + square * (row + 1))

    crop = warp[max(0, y1) : min(CANVAS, y2), max(0, x1) : min(CANVAS, x2)].copy()
    if col < 4:
        crop = cv2.flip(crop, 1)
    out = np.zeros((canvas_height, canvas_width, 3), np.uint8)
    out[canvas_height - crop.shape[0] :, : crop.shape[1]] = crop
    return out
