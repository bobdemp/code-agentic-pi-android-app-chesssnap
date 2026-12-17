"""The evaluation's arithmetic is held to the app's own, by reading the app's own constants.

The evaluation exists to measure the detector the app ships, so its decode, placement and report
columns must be the app's — not a second opinion. Each constant the Python side mirrors is read out
of the Kotlin file that states it and compared, so a change to one that is not made to the other
fails here rather than showing up as an unexplained accuracy difference in #68.
"""
from __future__ import annotations

import re
import unittest

import support
from detector.config import BACKGROUND_SLOT, CLASSES, SLOT_COUNT
from detector.evaluate import (
    BAR_LINE,
    BAR_SQUARE_PERCENT,
    BAR_WRONG_SQUARES,
    BOXES_OUTPUT,
    CONTESTED_SHARE,
    EMPTY_CONFIDENCE,
    LOGITS_OUTPUT,
    TABLE_DIVIDER,
    TABLE_HEADER,
    UNCLEAR_BELOW,
)

RECOGNITION = support.REPO / "app/src/main/java/com/chesssnap/recognition"
REPORT = support.REPO / "app/src/test/java/com/chesssnap/recognition/AccuracyReport.kt"


def kotlin(path) -> str:
    return path.read_text()


def kotlin_number(text: str, name: str) -> float:
    match = re.search(rf"const val {name}\s*=\s*([0-9.]+)f?", text)
    if match is None:
        raise AssertionError(f"the app states no constant {name}")
    return float(match.group(1))


def kotlin_string(text: str, name: str) -> str:
    """The value of a Kotlin `const val NAME = "..."` possibly concatenated across lines."""
    block = text.split(f"const val {name}", 1)[1]
    block = block.split("const val ", 1)[0]
    literals = re.findall(r'"([^"]*)"', block)
    return "".join(literals)


class TheDecodeIsTheApps(unittest.TestCase):
    def setUp(self) -> None:
        self.piece_detector = kotlin(RECOGNITION / "PieceDetector.kt")

    def test_the_two_output_names_are_the_apps(self) -> None:
        self.assertEqual(BOXES_OUTPUT, kotlin_string(self.piece_detector, "BOXES_OUTPUT"))
        self.assertEqual(LOGITS_OUTPUT, kotlin_string(self.piece_detector, "LOGITS_OUTPUT"))

    def test_the_background_slot_and_the_slot_count_are_the_apps(self) -> None:
        background = re.search(r"const val BACKGROUND: Int = (\d+)", self.piece_detector)

        self.assertIsNotNone(background)
        self.assertEqual(BACKGROUND_SLOT, int(background.group(1)))
        self.assertEqual(SLOT_COUNT, BACKGROUND_SLOT + 1)
        self.assertEqual(len(CLASSES), BACKGROUND_SLOT)


class ThePlacementIsTheApps(unittest.TestCase):
    def setUp(self) -> None:
        placement = kotlin(RECOGNITION / "DetectionPlacement.kt")
        unclear = kotlin(RECOGNITION / "UnclearSquares.kt")

        self.assertEqual(CONTESTED_SHARE, kotlin_number(placement, "CONTESTED_SHARE"))
        match = re.search(r"val EMPTY_CONFIDENCE: Confidence = Confidence\(([0-9.]+)f\)", placement)
        self.assertIsNotNone(match)
        self.assertEqual(EMPTY_CONFIDENCE, float(match.group(1)))
        self.assertEqual(UNCLEAR_BELOW, kotlin_number(unclear, "UNCLEAR_BELOW"))


class TheReportColumnsAreTheApps(unittest.TestCase):
    def setUp(self) -> None:
        report = kotlin(REPORT)

        self.assertEqual(TABLE_HEADER, kotlin_string(report, "TABLE_HEADER"))
        self.assertEqual(TABLE_DIVIDER, kotlin_string(report, "TABLE_DIVIDER"))
        self.assertEqual(BAR_SQUARE_PERCENT, int(kotlin_number(report, "BAR_SQUARE_PERCENT")))
        self.assertEqual(BAR_WRONG_SQUARES, int(kotlin_number(report, "BAR_WRONG_SQUARES")))
        self.assertEqual(BAR_LINE, self.bar_line(report))

    @staticmethod
    def bar_line(report: str) -> str:
        text = kotlin_string(report, "BAR_LINE")
        return text.replace("$BAR_SQUARE_PERCENT", str(BAR_SQUARE_PERCENT))


if __name__ == "__main__":
    unittest.main()
