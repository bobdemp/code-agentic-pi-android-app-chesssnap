"""The four tools run with only the standard library installed until they touch a heavy dependency.

Nothing in this tooling trains the detector (#66): the probe builds models and runs synthetic probe
steps only, and the tests import and drive the scripts' refusals without torch, onnxruntime or a GPU.
A script that needs torch at import time would break the stdlib-only test lane, and a refusal that
escapes as a traceback would break the runbook's promise that a refusal names what it cannot accept.
"""
from __future__ import annotations

import contextlib
import io
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import support

SCRIPTS = ("run_probe", "train_detector", "export_detector", "evaluate_detector")


def run_cli(script: str, argv: list[str]) -> tuple[int, str]:
    """Run one tool's `main(argv)` in this process, capturing its stderr refusals."""
    module = __import__(script)
    stderr = io.StringIO()
    with contextlib.redirect_stderr(stderr), contextlib.redirect_stdout(io.StringIO()):
        code = module.main(argv)
    return code, stderr.getvalue()


class TheToolsImportWithoutTheHeavyDependencies(unittest.TestCase):
    def test_each_script_imports_with_the_standard_library_alone(self) -> None:
        code = (
            f"import sys; sys.path.insert(0, {str(support.TOOL)!r}); "
            f"import {', '.join(SCRIPTS)}; "
            "assert not any(name in sys.modules for name in ('torch', 'rfdetr', 'onnxruntime')), "
            "sorted(sys.modules)"
        )

        result = subprocess.run([sys.executable, "-c", code], capture_output=True, text=True,
                                check=False)

        self.assertEqual(0, result.returncode, result.stderr)


class TheRefusalsAreNamedNotTracebacks(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.tmp = Path(self.directory.name)

    def test_the_probe_refuses_a_bad_recipe_by_name(self) -> None:
        config = support.raw_config()
        config["model"]["licence"] = "AGPL-3.0"
        recipe = support.write_config(self.tmp, config)

        code, stderr = run_cli("run_probe", ["--recipe", str(recipe)])

        self.assertEqual(1, code)
        self.assertIn("refused:", stderr)
        self.assertIn("Apache-2.0", stderr)

    def test_the_training_recipe_refuses_a_probe_record_that_refused_both_sizes(self) -> None:
        recipe = support.recipe()
        decision = {
            "refused": True, "size": None, "resolution": None, "batch_size": None,
            "reason": "batch 1 did not fit at either size; the answer is a larger or cloud GPU",
        }
        record = {
            "issue": 66, "ran_at": "now", "gpu": "a GPU", "vram_bytes": 1, "torch": "t",
            "rfdetr": "r", "gradient_checkpointing": True,
            "attempts": [{"size": "small", "resolution": 512, "batch_size": 1, "fit": False,
                          "peak_bytes": None, "peak_reserved_bytes": None,
                          "search_peak_bytes": None, "settled_batch": None, "note": "no"}],
            "decision": decision,
        }
        probe = support.write_json(self.tmp / "probe-record.json", record)

        code, stderr = run_cli("train_detector", [
            "--recipe", str(support.CONFIG), "--probe-record", str(probe),
            "--repo-root", str(support.REPO),
        ])

        self.assertEqual(1, code)
        self.assertIn("larger or cloud GPU", stderr)
        self.assertEqual(recipe.classes, tuple(support.raw_config()["classes"]))

    def test_the_evaluation_refuses_an_export_record_for_another_graph(self) -> None:
        record = _export_record()
        export = support.write_json(self.tmp / "export.json", record)
        wrong_name = self.tmp / "another.onnx"
        wrong_name.write_bytes(b"not the graph")

        code, stderr = run_cli("evaluate_detector", [
            "--onnx", str(wrong_name), "--export-record", str(export),
            "--repo-root", str(self.tmp),
        ])

        self.assertEqual(1, code)
        self.assertIn("refused:", stderr)
        self.assertIn("not this file", stderr)

    def test_the_evaluation_refuses_a_graph_that_is_not_the_pinned_bytes(self) -> None:
        record = _export_record()
        export = support.write_json(self.tmp / "export.json", record)
        tampered = self.tmp / record["int8"]["file"]
        tampered.write_bytes(b"a stand-in, not the exported graph")

        code, stderr = run_cli("evaluate_detector", [
            "--onnx", str(tampered), "--export-record", str(export),
            "--repo-root", str(self.tmp),
        ])

        self.assertEqual(1, code)
        self.assertIn("pinned", stderr)


def _export_record() -> dict:
    recipe = support.recipe()
    return {
        "model": {"name": "small", "resolution": 512},
        "classes": list(recipe.classes),
        "background_slot": 12,
        "fp32": {"file": "detector-small.onnx", "sha256": "a" * 64, "bytes": 100},
        "int8": {"file": "detector-small_int8.onnx", "sha256": "b" * 64, "bytes": 30_000_000},
        "quantization": "int8",
        "opset": 17,
        "score_floor": 0.35,
        "calibrated_on": [
            {"board": f"owner-board-{index + 1:02d}", "sha256": "c" * 64} for index in range(20)
        ],
        "input": {"name": "input", "shape": [1, 3, 512, 512]},
        "outputs": {"dets": "dets", "labels": "labels"},
    }


if __name__ == "__main__":
    unittest.main()
