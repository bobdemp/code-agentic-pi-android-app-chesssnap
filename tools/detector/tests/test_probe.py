"""The memory probe: the ladder it walks, the decision it makes, and the record it leaves.

The ladder is fixed by the recipe — RF-DETR Small at 512 first (auto-batch, then batch 1), then Nano
at 384 — and the answer to "neither fits" is a larger or cloud GPU, not a change of approach. A
probe that fits at batch 1 nowhere is refused, and the committed probe record is held to what
actually happened on the owner's 4 GB GPU.
"""
from __future__ import annotations

import unittest

import support
from detector.errors import RecipeError
from detector.probe import (
    AUTO,
    Attempt,
    AttemptResult,
    decide,
    ladder,
    load_probe_record,
    probe_record,
    validate_probe_record,
)


def result(size: str, resolution: int, batch: int | str, fit: bool,
           peak: int | None = 1_000_000, settled: int | None = None,
           search_peak: int | None = None) -> AttemptResult:
    attempt = Attempt(size=size, resolution=resolution, batch_size=batch)
    if fit and settled is None:
        settled = 1 if batch == 1 else 5
    return AttemptResult(
        attempt=attempt, fit=fit, peak_bytes=peak, peak_reserved_bytes=peak,
        search_peak_bytes=search_peak, settled_batch=settled if fit else None,
        note="scripted",
    )


class TheLadder(unittest.TestCase):
    def test_small_is_probed_first_and_nano_second_each_auto_then_batch_one(self) -> None:
        attempts = ladder(support.recipe())

        self.assertEqual(
            [
                ("small", 512, AUTO), ("small", 512, 1),
                ("nano", 384, AUTO), ("nano", 384, 1),
            ],
            [(a.size, a.resolution, a.batch_size) for a in attempts],
        )

    def test_the_first_size_that_fits_is_chosen(self) -> None:
        recipe = support.recipe()

        decision = decide(recipe, [
            result("small", 512, AUTO, True, settled=4),
            result("small", 512, 1, True),
            result("nano", 384, AUTO, True, settled=6),
            result("nano", 384, 1, True),
        ])

        self.assertFalse(decision.refused)
        self.assertEqual(("small", 512, 4), (decision.size, decision.resolution, decision.batch_size))
        self.assertIn("auto-batch settled on 4", decision.reason)

    def test_small_auto_failing_still_tries_small_at_batch_one_before_the_fallback(self) -> None:
        decision = decide(support.recipe(), [
            result("small", 512, AUTO, False, peak=None),
            result("small", 512, 1, True, settled=1),
            result("nano", 384, AUTO, True, settled=6),
        ])

        self.assertEqual(("small", 512, 1),
                         (decision.size, decision.resolution, decision.batch_size))
        self.assertIn("batch 1", decision.reason)

    def test_nano_is_the_fallback_when_small_fits_at_neither_batch(self) -> None:
        decision = decide(support.recipe(), [
            result("small", 512, AUTO, False, peak=None),
            result("small", 512, 1, False, peak=None),
            result("nano", 384, AUTO, True, settled=6),
            result("nano", 384, 1, True),
        ])

        self.assertEqual(("nano", 384, 6),
                         (decision.size, decision.resolution, decision.batch_size))

    def test_attempts_are_read_in_ladder_order_whatever_order_they_were_given(self) -> None:
        decision = decide(support.recipe(), [
            result("nano", 384, AUTO, True, settled=6),
            result("small", 512, 1, True, settled=1),
        ])

        self.assertEqual("small", decision.size)

    def test_when_neither_size_fits_the_answer_is_a_larger_or_cloud_gpu(self) -> None:
        decision = decide(support.recipe(), [
            result("small", 512, AUTO, False, peak=None),
            result("small", 512, 1, False, peak=None),
            result("nano", 384, AUTO, False, peak=None),
            result("nano", 384, 1, False, peak=None),
        ])

        self.assertTrue(decision.refused)
        self.assertIsNone(decision.size)
        self.assertIn("larger or cloud GPU", decision.reason)


class TheProbeRecord(unittest.TestCase):
    def test_a_record_states_the_gpu_the_measures_and_the_decision(self) -> None:
        recipe = support.recipe()
        record = probe_record(
            recipe,
            gpu="NVIDIA GeForce GTX 1650 Ti",
            vram_bytes=4 * 1024 ** 3,
            torch_version="2.14.1+cu126",
            rfdetr_version="1.13.2",
            ran_at="2026-12-17T00:00:00Z",
            results=[result("small", 512, AUTO, True, settled=4)],
        )

        self.assertEqual("NVIDIA GeForce GTX 1650 Ti", record["gpu"])
        self.assertEqual(4, record["decision"]["batch_size"])
        self.assertEqual("small", record["decision"]["size"])
        validate_probe_record(recipe, record)

    def test_a_record_without_its_gpu_or_decision_is_refused(self) -> None:
        recipe = support.recipe()
        record = probe_record(
            recipe, gpu="a GPU", vram_bytes=1, torch_version="t", rfdetr_version="r",
            ran_at="now", results=[result("small", 512, 1, True, settled=1)],
        )
        record["gpu"] = ""
        with self.assertRaises(RecipeError):
            validate_probe_record(recipe, record)

        record = probe_record(
            recipe, gpu="a GPU", vram_bytes=1, torch_version="t", rfdetr_version="r",
            ran_at="now", results=[result("small", 512, 1, True, settled=1)],
        )
        record["decision"] = {"refused": True, "reason": ""}
        with self.assertRaises(RecipeError) as raised:
            validate_probe_record(recipe, record)
        self.assertIn("fallback", str(raised.exception))

    def test_a_record_whose_decision_contradicts_its_attempts_is_refused(self) -> None:
        recipe = support.recipe()
        record = probe_record(
            recipe, gpu="a GPU", vram_bytes=1, torch_version="t", rfdetr_version="r",
            ran_at="now", results=[
                result("small", 512, AUTO, True, settled=4),
                result("nano", 384, AUTO, True, settled=6),
            ],
        )
        record["decision"].update({"size": "nano", "resolution": 384, "batch_size": 6})

        with self.assertRaises(RecipeError) as raised:
            validate_probe_record(recipe, record)

        self.assertIn("contradicts itself", str(raised.exception))

    def test_the_committed_probe_record_is_what_actually_happened_on_the_owners_gpu(self) -> None:
        recipe = support.recipe()
        record = load_probe_record(recipe, support.PROBE_RECORD)

        self.assertLessEqual(record["vram_bytes"], 4 * 1024 ** 3)
        self.assertGreater(record["vram_bytes"], 3 * 1024 ** 3, "a 4 GB GPU's usable VRAM")
        for attempt in record["attempts"]:
            if attempt["peak_bytes"] is not None:
                self.assertLessEqual(attempt["peak_bytes"], record["vram_bytes"])
            if attempt["search_peak_bytes"] is not None:
                self.assertGreaterEqual(attempt["search_peak_bytes"], attempt["peak_bytes"])
        if not record["decision"]["refused"]:
            self.assertIn(record["decision"]["size"], {size.name for size in recipe.sizes})
            self.assertGreaterEqual(record["decision"]["batch_size"], 1)


if __name__ == "__main__":
    unittest.main()
