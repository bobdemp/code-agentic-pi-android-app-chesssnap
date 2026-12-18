"""Export chesscog's MIT occupancy classifier to ONNX, for the on-device runtime.

The spike's record, and no longer part of what ships: the app reads pieces with the whole-board
detector since #62/#68, so the occupancy classifier and the graph this script writes are neither
pinned nor loaded. What it produced is kept here as the spike's measurement.

The spike measured occupancy with chesscog's `ResNet.pt`, which is a PyTorch checkpoint: nothing on
a phone can load it. ONNX Runtime can, so this one-off step rewrites the published checkpoint as an
ONNX graph (and an int8 copy of it) that behaves the same on the spikes' crops. It trains nothing and
changes no weight: the graph and the two files' SHA-256s are what `fetch_models.sh` and the Licence
notice record, and `tools/recogniser-spike/README.md` documents the pinned procedure.

    uv run --python 3.12 --with torch --with torchvision --with onnx --with onnxscript \
        --with onnxruntime --with numpy --with pillow python export_occupancy_onnx.py

Reads `models/chesscog/occupancy/ResNet.pt`; writes `models/occupancy-classifier.onnx` (fp32, whose
weights live in the sibling `.onnx.data`) and `models/occupancy-classifier-int8.onnx` (dynamic int8,
the file the app loaded while it read squares in two stages). Prints the agreement on
two sets of inputs — random tensors, which are the harshest case, and crops of the fixture photographs,
which are the pixels the classifier is actually asked about — so a quantisation that changed the
answers cannot pass unnoticed.
"""

from __future__ import annotations

import argparse
import sys
import types
from pathlib import Path

import numpy as np
import onnxruntime as ort
import torch

IMAGENET_MEAN = np.array([0.485, 0.456, 0.406], np.float32)
IMAGENET_DEVIATION = np.array([0.229, 0.224, 0.225], np.float32)

INPUT = "input"
OUTPUT = "logits"
SIZE = 100

def shim_chesscog_modules() -> None:
    """torch.load needs the module paths that existed when the checkpoint was saved.

    The modules are only containers around the state; the executable model is `._modules["model"]`.
    This is the same shim `classifiers.py` uses, and it is why the checkpoint loads at all.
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

    shim("chesscog.occupancy_classifier.models", "ResNet")

def load_checkpoint(path: Path) -> torch.nn.Module:
    shim_chesscog_modules()
    return torch.load(path, map_location="cpu", weights_only=False)._modules["model"].eval()

def export(model: torch.nn.Module, destination: Path) -> None:
    torch.onnx.export(
        model,
        torch.zeros(1, 3, SIZE, SIZE),
        str(destination),
        input_names=[INPUT],
        output_names=[OUTPUT],
        dynamic_axes={INPUT: {0: "n"}, OUTPUT: {0: "n"}},
        opset_version=17,
        do_constant_folding=True,
    )

def quantise(source: Path, destination: Path) -> None:
    from onnxruntime.quantization import QuantType, quantize_dynamic

    quantize_dynamic(str(source), str(destination), weight_type=QuantType.QInt8)

def session(path: Path) -> ort.InferenceSession:
    return ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])

def noise(count: int, seed: int) -> np.ndarray:
    """Random tensors at the classifier's size: the harshest input for a quantised graph.

    Noise is not a photograph, but it puts a value in every bucket rather than in the few a real crop
    uses, so agreement on it is a floor rather than a likeness.
    """
    generator = np.random.default_rng(seed)
    return generator.random((count, 3, SIZE, SIZE), dtype=np.float32)


def photographic_crops(root: Path) -> np.ndarray:
    """Tiles of the fixture photographs, preprocessed exactly as the spike preprocesses them.

    This is what the classifier is asked about in the app: wood, glare, grain and pieces. The tiles are
    quarters of each fixture, resized with PIL and ImageNet-normalised, so the numbers here are about
    the model rather than about a synthetic input.
    """
    from PIL import Image

    tiles = []
    for path in sorted((root / "fixtures").glob("*.jpg")):
        image = Image.open(path).convert("RGB")
        side = min(*image.size) // 4
        for row in range(2):
            for col in range(2):
                tile = image.crop((col * side, row * side, (col + 1) * side, (row + 1) * side))
                tiles.append(np.asarray(tile.resize((SIZE, SIZE), Image.BILINEAR), np.float32) / 255.0)
    batch = np.stack(tiles)
    return ((batch - IMAGENET_MEAN) / IMAGENET_DEVIATION).transpose(0, 3, 1, 2)

def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent)
    parser.add_argument("--checkpoint", type=Path, default=None)
    parser.add_argument("--repeats", type=int, default=32)
    args = parser.parse_args()

    models = args.root / "models"
    checkpoint = args.checkpoint or models / "chesscog/occupancy/ResNet.pt"
    fp32 = models / "occupancy-classifier.onnx"
    int8 = models / "occupancy-classifier-int8.onnx"

    if not checkpoint.is_file():
        raise SystemExit(f"missing {checkpoint}; run ./fetch_models.sh first")

    print(f"loading {checkpoint} ...")
    model = load_checkpoint(checkpoint)
    export(model, fp32)
    print(f"wrote {fp32} ({fp32.stat().st_size // 1024 // 1024} MB)")
    quantise(fp32, int8)
    print(f"wrote {int8} ({int8.stat().st_size // 1024 // 1024} MB)")

    for label, data in (("random tensors", noise(args.repeats, seed=7)), ("fixture crops", photographic_crops(args.root))):
        with torch.no_grad():
            reference = model(torch.from_numpy(data)).numpy()
        for path in (fp32, int8):
            logits = session(path).run(None, {INPUT: data})[0]
            agreement = float((logits.argmax(axis=1) == reference.argmax(axis=1)).mean())
            drift = float(np.abs(logits - reference).max())
            print(f"{path.name}, {label}: {agreement * 100:.1f}% of labels agree, max logit drift {drift:.4f}")

if __name__ == "__main__":
    main()
