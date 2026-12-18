"""The evaluation's arithmetic is held to the app's own, by reading the app's own constants.

The evaluation exists to measure the detector the app ships, so its decode, placement and report
columns must be the app's — not a second opinion. Each constant the Python side mirrors is read out
of the Kotlin file that states it and compared, so a change to one that is not made to the other
fails here rather than showing up as an unexplained accuracy difference between the two.
"""
from __future__ import annotations

import json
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
EXPORT_RECORD = support.TOOL / "export.json"
PINS = support.REPO / "tools/recogniser-spike/model-pins.tsv"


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


def pins() -> dict[str, str]:
    """The app's weight pins, as `model-pins.tsv` states them: file name to SHA-256."""
    rows = [line.strip() for line in PINS.read_text().splitlines()]
    return {
        row.split("\t")[0]: row.split("\t")[1]
        for row in rows
        if row and not row.startswith("#")
    }


class TheDetectorRecordIsTheApps(unittest.TestCase):
    """What the app loads, with which floor, is what the run exported and pinned.

    The export record is the run's own record of the graph it produced; the app's constants are the
    copy it reads photos with. A floor tuned in the run and a floor hard-coded in the app that do not
    agree is a detector measured at one threshold and shipped at another.
    """

    def setUp(self) -> None:
        self.recogniser = kotlin(RECOGNITION / "RealBoardRecogniser.kt")
        self.export = json.loads(EXPORT_RECORD.read_text())

    def test_the_score_floor_the_app_applies_is_the_one_the_run_tuned(self) -> None:
        self.assertEqual(
            self.export["score_floor"],
            kotlin_number(self.recogniser, "DETECTOR_SCORE_FLOOR"),
        )

    def test_the_graph_the_app_loads_is_the_one_the_export_record_pins(self) -> None:
        self.assertEqual(self.export["int8"]["file"], kotlin_string(self.recogniser, "DETECTOR_FILE"))

    def test_the_app_pins_are_the_export_pins_and_the_corner_model(self) -> None:
        pinned = pins()

        self.assertEqual({self.export["int8"]["file"], "corner-model.onnx"}, set(pinned))
        self.assertEqual(self.export["int8"]["sha256"], pinned[self.export["int8"]["file"]])
        self.assertEqual(self.export["int8"]["bytes"], (support.REPO / "tools/recogniser-spike/models" / self.export["int8"]["file"]).stat().st_size)


if __name__ == "__main__":
    unittest.main()
