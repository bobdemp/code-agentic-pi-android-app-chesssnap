"""The runbook and the README are held to what the tooling and the probe actually did.

A runbook that drifts from the committed probe record would quote numbers nobody measured. These
tests read the record and the documents as they are and check that the runbook names the probe, the
memory measures, the fallback and the metrics, and that what it says happened is what the record
says happened.
"""
from __future__ import annotations

import json
import unittest

import support
from detector.config import CLASSES, FIXTURE_COLUMNS
from detector.evaluate import BAR_LINE, TABLE_HEADER
from detector.export import verify_graph
from detector.recipe import validate_run_record

RUNBOOK = support.TOOL / "RUNBOOK.md"
README = support.TOOL / "README.md"


def text_of(path) -> str:
    return path.read_text()


class TheRunbook(unittest.TestCase):
    def setUp(self) -> None:
        self.runbook = text_of(RUNBOOK)
        self.record = json.loads(support.PROBE_RECORD.read_text())

    def test_it_names_the_probe_gradient_checkpointing_and_the_memory_measures(self) -> None:
        for phrase in (
            "run_probe.py",
            "gradient checkpointing",
            "max_memory_allocated",
            "max_memory_reserved",
            "total_memory",
            "auto-batch",
            "batch 1",
        ):
            self.assertIn(phrase, self.runbook, f"the runbook does not name {phrase!r}")

    def test_it_names_both_sizes_and_the_fallback_when_neither_fits(self) -> None:
        for phrase in ("RF-DETR Small", "512", "RF-DETR Nano", "384", "larger or cloud GPU"):
            self.assertIn(phrase, self.runbook)
        self.assertIn("not a change of approach", self.runbook)

    def test_it_records_what_actually_happened_as_the_probe_record_states_it(self) -> None:
        self.assertIn(self.record["gpu"], self.runbook)
        for attempt in self.record["attempts"]:
            size = attempt["size"].capitalize()
            resolution = attempt["resolution"]
            self.assertIn(f"{size} {resolution}", self.runbook)
            for field in ("peak_bytes", "search_peak_bytes"):
                if attempt[field] is not None:
                    mib = round(attempt[field] / 1024 / 1024)
                    self.assertIn(f"{mib:,} MiB", self.runbook,
                                  f"the runbook does not quote {mib:,} MiB for {size} {resolution}")
        decision = self.record["decision"]
        if not decision["refused"]:
            self.assertIn(
                f"{decision['size'].capitalize()} at {decision['resolution']}×{decision['resolution']}",
                self.runbook,
            )
            self.assertIn(f"micro-batch {decision['batch_size']}", self.runbook)

    def test_it_specifies_the_metrics_a_run_records(self) -> None:
        for metric in ("VRAM", "Training time", "mAP", *FIXTURE_COLUMNS):
            self.assertIn(metric, self.runbook, f"the runbook does not specify the metric {metric!r}")

    def test_it_records_the_run_issue_67_made_with_its_metrics(self) -> None:
        self.assertIn("#67", self.runbook)
        run = json.loads((support.TOOL / "run.json").read_text())
        self.assertIn(f"{run['train_seconds']:,.1f} s", self.runbook,
                      "the runbook does not quote the run's training time")
        self.assertIn(f"{round(run['vram_bytes'] / 1024 / 1024):,} MiB", self.runbook,
                      "the runbook does not quote the run's peak VRAM")
        self.assertIn(f"{run['validation']['mAP_50_95']:.4f}", self.runbook,
                      "the runbook does not quote the run's validation mAP")
        for phrase in ("int8", "score floor"):
            self.assertIn(phrase, self.runbook)

    def test_it_states_the_export_and_the_evaluation_columns(self) -> None:
        for phrase in ("int8", "FP32", "calibrated on", "held-out", "score floor"):
            self.assertIn(phrase, self.runbook)
        for column in ("Board", "Kind", "Squares", "Pieces", "Empty", "Unclear", "Wrong squares",
                       "Exactly right", "Read"):
            self.assertIn(column, self.runbook,
                          f"the runbook does not name the report column {column!r}")
        self.assertEqual(
            [column for column in TABLE_HEADER.strip("|").split(" | ") if column not in self.runbook],
            [], "the runbook's columns and the app's table header must be the same nine")
        self.assertIn(BAR_LINE, self.runbook)


class TheDocumentsAreWellFormed(unittest.TestCase):
    def test_every_markdown_table_has_a_delimiter_row(self) -> None:
        for path in (RUNBOOK, README):
            lines = text_of(path).splitlines()
            for index, line in enumerate(lines):
                if not line.startswith("|"):
                    continue
                if index > 0 and lines[index - 1].startswith("|"):
                    continue
                following = lines[index + 1] if index + 1 < len(lines) else ""
                self.assertRegex(
                    following,
                    r"^\|(---\|)+$",
                    f"{path.name}:{index + 1}: a table header has no delimiter row: {line!r}",
                )


class TheRunAndItsGraphAreKept(unittest.TestCase):
    """The records, the report and the graph the app ships are kept and agree with each other."""

    def setUp(self) -> None:
        self.recipe = support.recipe()
        self.run = json.loads((support.TOOL / "run.json").read_text())
        self.export = json.loads((support.TOOL / "export.json").read_text())
        # The graph ships from the app's own weights directory, beside the corner model.
        self.graph = support.REPO / "tools" / "recogniser-spike" / "models" / "detector-small_int8.onnx"
        self.report = text_of(support.TOOL / "fixtures.md")

    def test_the_run_record_is_the_one_the_recipe_requires(self) -> None:
        validate_run_record(self.recipe, self.run)

        self.assertGreater(self.run["vram_bytes"], 0)
        self.assertGreater(self.run["train_seconds"], 0)
        self.assertTrue(0 <= self.run["validation"]["mAP_50_95"] <= 1)
        self.assertIn("GTX 1650 Ti", self.run["on_device"])

    def test_the_committed_graph_is_the_one_the_export_record_pins(self) -> None:
        verify_graph(self.graph, self.export)

        self.assertEqual(self.graph.stat().st_size, self.export["int8"]["bytes"])
        self.assertLessEqual(self.graph.stat().st_size, self.recipe.export.max_bytes)
        self.assertIsNotNone(self.export["fp32"]["sha256"])

    def test_the_run_record_keeps_the_export_it_measured(self) -> None:
        self.assertEqual(self.export, self.run["export"])

    def test_the_fixture_report_rows_are_the_run_records_rows(self) -> None:
        rows = self.run["fixture_report"]["rows"]
        self.assertEqual(27, len(rows))
        for row in rows:
            self.assertIn(f"| {row['board']} |", self.report,
                          f"the fixture report has no row for {row['board']}")
        self.assertIn(self.export["int8"]["sha256"], self.report)
        self.assertIn(str(self.export["score_floor"]), self.report)


class TheReadme(unittest.TestCase):
    def setUp(self) -> None:
        self.readme = text_of(README)

    def test_it_names_the_detector_its_licence_and_what_is_ruled_out(self) -> None:
        self.assertIn("RF-DETR", self.readme)
        self.assertIn("Apache-2.0", self.readme)
        self.assertIn("No Ultralytics", self.readme)

    def test_it_names_the_twelve_classes_and_the_seven_augmentations(self) -> None:
        for piece in CLASSES:
            self.assertIn(piece, self.readme)
        for augmentation in ("light", "contrast", "shadow", "blur", "jpeg", "perspective", "scale"):
            self.assertIn(augmentation, self.readme)

    def test_it_says_the_run_is_issue_67_and_the_read_is_issue_68(self) -> None:
        self.assertIn("#67", self.readme)
        self.assertIn("#68", self.readme)

    def test_the_corpus_readme_points_at_this_tooling(self) -> None:
        corpus_readme = text_of(support.REPO / "tools/detector-corpus/README.md")

        self.assertIn("[`tools/detector`](../detector/README.md)", corpus_readme)


if __name__ == "__main__":
    unittest.main()
