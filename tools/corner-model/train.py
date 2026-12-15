#!/usr/bin/env python3
"""Train the Recogniser's corner model on perspective warps of the fixture photographs.

The data is generated from the six spike fixtures only: no third-party chess artwork, no
Ultralytics, no weights. Each sample is a random perspective warp of a fixture photograph,
labelled with where the board's four corners went. Negatives are crops of the same photographs
that do not contain the board, labelled not-a-board. The model regresses four corners and a
confidence; training uses PyTorch/torchvision only, and the export is ONNX for the phone.

This is a tool, not a build step. Run it deliberately, then update the pin in model-pins.tsv and
the Licence notice with tools/corner-model/README.md's record.
"""
from __future__ import annotations

import argparse
import json
import random
from pathlib import Path

import cv2
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F
from PIL import Image
from torch.utils.data import DataLoader, Dataset

ROOT = Path(__file__).resolve().parents[2]
SPIKE = ROOT / "tools" / "recogniser-spike"
FIXTURES = SPIKE / "fixtures"
PREDICTIONS = SPIKE / "predictions.json"
INPUT = 128
PHOTO_SOURCE = 512
CORNER_COUNT = 4
COORDS = CORNER_COUNT * 2


def fixture_quads() -> list[tuple[Path, np.ndarray]]:
    """The fixture photographs, with the board's own corners as the spike recorded them."""
    recorded = json.loads(PREDICTIONS.read_text())["fixtures"]
    out = []
    for entry in recorded:
        quad = np.asarray(entry["detected_quad"], dtype=np.float32)
        out.append((SPIKE / entry["file"], quad))
    return out


def order_quad(points: np.ndarray) -> np.ndarray:
    """Order four points top-left, top-right, bottom-right, bottom-left."""
    points = np.asarray(points, dtype=np.float32).reshape(4, 2)
    total = points.sum(axis=1)
    diff = np.diff(points, axis=1).ravel()
    return np.array(
        [
            points[np.argmin(total)],
            points[np.argmin(diff)],
            points[np.argmax(total)],
            points[np.argmax(diff)],
        ],
        dtype=np.float32,
    )


def random_target(source_quad: np.ndarray, rng: random.Random) -> np.ndarray:
    """A plausible board outline in a 128-square photo, reached by a perspective warp."""
    if rng.random() < 0.12:
        # The un-warped photo, with a small jitter: the fixture as the owner would take it.
        return np.clip(source_quad + np.array([[rng.uniform(-0.01, 0.01), rng.uniform(-0.01, 0.01)] for _ in range(4)], np.float32), 0.02, 0.98)

    # A rectangle in the target photo, then its corners pulled by a perspective: the far side can
    # be narrower than the near one, and the whole board can lean and turn a little.
    cx = rng.uniform(0.42, 0.58)
    cy = rng.uniform(0.42, 0.58)
    width = rng.uniform(0.42, 0.82)
    height = rng.uniform(0.42, 0.82)
    skew_x = rng.uniform(-0.16, 0.16) * width
    skew_y = rng.uniform(-0.16, 0.16) * height
    lean = rng.uniform(-0.08, 0.08)
    far_scale = rng.uniform(0.78, 1.0)
    left = cx - width / 2
    right = cx + width / 2
    top = cy - height / 2
    bottom = cy + height / 2
    target = np.array(
        [
            [left + skew_x, top + lean + skew_y],
            [right - skew_x * far_scale, top - lean + skew_y],
            [right + skew_x * 0.4, bottom + skew_y * 0.4],
            [left - skew_x * 0.4, bottom + skew_y * 0.4],
        ],
        dtype=np.float32,
    )
    target[:, 0] = np.clip(target[:, 0], 0.02, 0.98)
    target[:, 1] = np.clip(target[:, 1], 0.02, 0.98)
    return order_quad(target)


def warp_for(source_quad: np.ndarray, target_quad: np.ndarray, shape: tuple[int, int]) -> np.ndarray:
    height, width = shape
    src = order_quad(source_quad) * np.array([width, height], np.float32)
    dst = order_quad(target_quad) * np.array([INPUT, INPUT], np.float32)
    return cv2.getPerspectiveTransform(src, dst)


def perturb(image: np.ndarray, rng: random.Random) -> np.ndarray:
    """Colour, light and compression variation a phone's camera introduces."""
    if rng.random() < 0.7:
        gain = rng.uniform(0.65, 1.35)
        bias = rng.uniform(-25, 25)
        image = np.clip(image.astype(np.float32) * gain + bias, 0, 255).astype(np.uint8)
    if rng.random() < 0.35:
        k = rng.choice([3, 5])
        image = cv2.GaussianBlur(image, (k, k), rng.uniform(0.1, 1.2))
    if rng.random() < 0.35:
        noise = np.random.normal(0, rng.uniform(1.0, 7.0), image.shape)
        image = np.clip(image.astype(np.float32) + noise, 0, 255).astype(np.uint8)
    if rng.random() < 0.25:
        quality = rng.randint(35, 90)
        ok, encoded = cv2.imencode(".jpg", image, [cv2.IMWRITE_JPEG_QUALITY, quality])
        if ok:
            image = cv2.imdecode(encoded, cv2.IMREAD_COLOR)
    return image


def prepare(image: np.ndarray) -> torch.Tensor:
    """The exact input path the phone uses: BGR source, area-resized to 512, RGB, PIL bilinear to 128."""
    height, width = image.shape[:2]
    scale = PHOTO_SOURCE / max(height, width)
    if scale < 1.0:
        image = cv2.resize(
            image,
            (int(width * scale), int(height * scale)),
            interpolation=cv2.INTER_AREA,
        )
    rgb = cv2.cvtColor(image, cv2.COLOR_BGR2RGB)
    resized = np.asarray(Image.fromarray(rgb).resize((INPUT, INPUT), Image.BILINEAR), dtype=np.float32) / 255.0
    return torch.from_numpy(resized.transpose(2, 0, 1)).contiguous()


class Warps(Dataset):
    def __init__(self, fixtures, samples: int, seed: int):
        self.fixtures = fixtures
        self.samples = samples
        self.seed = seed
        # Six photographs, read once: an epoch is then warps and arithmetic rather than disk reads.
        self.photos = [cv2.imread(str(path), cv2.IMREAD_COLOR) for path, _ in fixtures]
        if any(photo is None for photo in self.photos):
            raise FileNotFoundError(fixtures)

    def __len__(self) -> int:
        return self.samples

    def __getitem__(self, index: int):
        rng = random.Random(self.seed + index * 7919)
        photo_index = index % len(self.fixtures)
        photo_path, source_quad = self.fixtures[photo_index]
        photo = self.photos[photo_index]

        negative = rng.random() < 0.16
        if negative:
            # A crop of the photograph away from the board: a table, a wall, a background.
            h, w = photo.shape[:2]
            bx0 = int(min(source_quad[:, 0]) * w)
            bx1 = int(max(source_quad[:, 0]) * w)
            by0 = int(min(source_quad[:, 1]) * h)
            by1 = int(max(source_quad[:, 1]) * h)
            side = rng.randint(int(min(h, w) * 0.18), int(min(h, w) * 0.5))
            for _ in range(20):
                x = rng.randint(0, max(1, w - side))
                y = rng.randint(0, max(1, h - side))
                if x + side < bx0 or x > bx1 or y + side < by0 or y > by1:
                    break
            image = photo[y : y + side, x : x + side]
            image = cv2.resize(image, (INPUT, INPUT), interpolation=cv2.INTER_AREA)
            label = np.full(COORDS, 0.5, np.float32)
            confidence = 0.0
        else:
            target = random_target(source_quad, rng)
            matrix = warp_for(source_quad, target, photo.shape[:2])
            image = cv2.warpPerspective(photo, matrix, (INPUT, INPUT), flags=cv2.INTER_LINEAR)
            label = order_quad(target).reshape(8).astype(np.float32)
            confidence = 1.0

        image = perturb(image, rng)
        tensor = prepare(image)
        return tensor, torch.from_numpy(label), torch.tensor([confidence], dtype=torch.float32)


class CornerNet(nn.Module):
    def __init__(self):
        super().__init__()
        def block(cin, cout, stride=2):
            return nn.Sequential(
                nn.Conv2d(cin, cout, 3, stride=stride, padding=1, bias=False),
                nn.BatchNorm2d(cout),
                nn.ReLU(inplace=True),
            )
        self.features = nn.Sequential(
            block(3, 16), block(16, 32), block(32, 64), block(64, 112), block(112, 160),
        )
        self.head = nn.Sequential(
            nn.Flatten(),
            nn.Linear(160 * 4 * 4, 128), nn.ReLU(inplace=True), nn.Dropout(0.15),
            nn.Linear(128, COORDS + 1),
        )

    def forward(self, x):
        raw = self.head(self.features(x))
        coords = torch.sigmoid(raw[:, :COORDS])
        confidence = torch.sigmoid(raw[:, COORDS:])
        return torch.cat([coords, confidence], dim=1)


def corner_error(pred: torch.Tensor, target: torch.Tensor) -> torch.Tensor:
    return torch.linalg.vector_norm(pred.reshape(-1, 4, 2) - target.reshape(-1, 4, 2), dim=2).mean(dim=1)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--samples", type=int, default=4000)
    parser.add_argument("--epochs", type=int, default=12)
    parser.add_argument("--out", type=Path, default=ROOT / "tools" / "recogniser-spike" / "models" / "corner-model.onnx")
    parser.add_argument("--checkpoint", type=Path, default=ROOT / "tools" / "corner-model" / "corner-model.pt")
    args = parser.parse_args()

    torch.manual_seed(43)
    np.random.seed(43)
    random.seed(43)
    torch.set_num_threads(max(1, torch.get_num_threads()))

    fixtures = fixture_quads()
    train = Warps(fixtures, args.samples, seed=43)
    loader = DataLoader(train, batch_size=32, shuffle=True, num_workers=0, drop_last=True)
    model = CornerNet()
    optimiser = torch.optim.AdamW(model.parameters(), lr=3e-4, weight_decay=1e-4)
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(optimiser, T_max=args.epochs)
    print(f"{len(fixtures)} fixture photographs, {len(train)} perspective warps, {sum(p.numel() for p in model.parameters())} parameters")

    for epoch in range(args.epochs):
        model.train()
        total_coord = total_conf = total = 0.0
        for images, targets, confidences in loader:
            predicted = model(images)
            coords, confidence = predicted[:, :COORDS], predicted[:, COORDS:]
            # Smooth L1 is robust to the occasional extreme warp; the confidence head learns whether
            # a corner prediction is inside a quarter of one square of the truth.
            coord_loss = F.smooth_l1_loss(coords, targets, beta=0.02)
            with torch.no_grad():
                err = corner_error(coords, targets)
                confidence_target = torch.exp(-err / 0.035).clamp(0.0, 1.0)
                confidence_target = torch.where(confidences[:, 0] > 0.5, confidence_target, torch.zeros_like(confidence_target))
            conf_loss = F.binary_cross_entropy(confidence[:, 0], confidence_target)
            loss = coord_loss * 8.0 + conf_loss
            optimiser.zero_grad()
            loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(), 5.0)
            optimiser.step()
            total_coord += float(coord_loss.detach())
            total_conf += float(conf_loss.detach())
            total += float(loss.detach())
        scheduler.step()
        print(f"epoch {epoch + 1:02d}: coord {total_coord / len(loader):.4f} conf {total_conf / len(loader):.4f} total {total / len(loader):.4f}")

    model.eval()
    args.checkpoint.parent.mkdir(parents=True, exist_ok=True)
    torch.save(model.state_dict(), args.checkpoint)

    dummy = torch.zeros(1, 3, INPUT, INPUT)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    torch.onnx.export(
        model,
        dummy,
        str(args.out),
        input_names=["photo"],
        output_names=["prediction"],
        opset_version=17,
        do_constant_folding=True,
        dynamo=False,
    )
    print(f"wrote {args.out}")

    # Report the model on the un-warped fixtures: what the report will read. The classical path is
    # measured separately by the Kotlin test; this is the model's own corner error on each photo.
    for path, source_quad in fixtures:
        photo = cv2.imread(str(path), cv2.IMREAD_COLOR)
        tensor = prepare(photo).unsqueeze(0)
        with torch.no_grad():
            predicted = model(tensor)[0].numpy()
        corners = predicted[:COORDS].reshape(4, 2)
        error = float(np.linalg.norm(corners - order_quad(source_quad), axis=1).mean())
        print(f"{path.name}: mean corner error {error:.4f} of the photo, confidence {predicted[COORDS]:.3f}")


if __name__ == "__main__":
    main()
