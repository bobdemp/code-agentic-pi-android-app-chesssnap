"""The draft of the twenty held-out photographs, held to every promise it makes.

The photographs are real and the sizes are real, so these tests build the draft again at a size the
test can carry: twenty tiny JPEG headers, a manifest, and a reserve. What the check does with that
draft is what it does with the committed one - the committed draft is the first test, read as the
repository keeps it.
"""
from __future__ import annotations

import hashlib
import json
import struct
import sys
import tempfile
import unittest
from pathlib import Path

TOOL = Path(__file__).resolve().parents[1]
if str(TOOL) not in sys.path:
    sys.path.insert(0, str(TOOL))

import held_out
from held_out import BOARD_COUNT, CLASSES, PENDING, DraftError


def jpeg_bytes(width: int, height: int, marker: str = "photo") -> bytes:
    """A JPEG with a frame header of the stated size: the header is all the size reader wants."""
    comment = b"\xff\xfe" + struct.pack(">H", 2 + len(marker)) + marker.encode()
    frame = (b"\xff\xc0" + struct.pack(">HBHHB", 11, 8, height, width, 1)
             + b"\x01\x11\x00")
    return b"\xff\xd8" + comment + frame + b"\xff\xd9"


class Draft:
    """A draft of twenty tiny photographs, a reserve, and the manifest the check reads beside it."""

    def __init__(self, directory: Path) -> None:
        self.directory = directory
        self.tools = directory / "tools" / "owner-fixtures"
        self.tools.mkdir(parents=True)
        self.photographs = directory / "pics"
        self.photographs.mkdir()

        self.awaited = ["the owner's written permission"]
        self.fixtures: list[dict] = []
        self.write_manifest()

        self.draft = {
            "description": "a draft of twenty",
            "issue": 65,
            "state": "draft: awaiting the owner",
            "photographs_in": "pics",
            "ids": [f"owner-board-{n:02d}" for n in range(1, BOARD_COUNT + 1)],
            "piece_sets": {
                "pics-set": {
                    "name": "the set the photographs show",
                    "supplied_by": "the owner",
                    "supplied_via": "a test",
                    "recorded_in": "the photographs themselves",
                    "confirmed_by_owner": False,
                    "note": "the test's set",
                },
            },
            "annotation": {
                "classes": list(CLASSES),
                "per_board": "a box around every piece",
                "state": "not started",
                "by": "us",
                "goes_to": "the corpus's held-out measurement split",
                "why_not_the_manifest": "the boxes are the detector's annotation, not the report's FEN",
            },
            "coverage": {"observed": "all of it", "gaps": ["the knight"]},
            "still_awaited": self.awaited,
            "boards": [self.board(n) for n in range(1, BOARD_COUNT + 1)],
            "reserve": [self.reserve("reserve")],
        }

    def board(self, n: int) -> dict:
        return {
            "id": f"owner-board-{n:02d}",
            "kind": "photograph",
            "file": self.photograph(f"photo{n}", 8 * n, 6 * n),
            "sha256": hashlib.sha256((self.photographs / f"photo{n}.jpg").read_bytes()).hexdigest(),
            "pixels": {"width": 8 * n, "height": 6 * n},
            "piece_set": "pics-set",
            "shows": f"photograph {n}",
            "pending": list(PENDING),
        }

    def reserve(self, name: str) -> dict:
        data = jpeg_bytes(64, 48, marker=name)
        (self.photographs / f"{name}.jpg").write_bytes(data)
        return {
            "kind": "photograph",
            "file": f"pics/{name}.jpg",
            "sha256": hashlib.sha256(data).hexdigest(),
            "pixels": {"width": 64, "height": 48},
            "held_back_because": "the same position as another board",
        }

    def photograph(self, name: str, width: int, height: int) -> str:
        (self.photographs / f"{name}.jpg").write_bytes(jpeg_bytes(width, height, marker=name))
        return f"pics/{name}.jpg"

    def give_permission(self, statement: str = "the owner took the twenty-eight photographs",
                        training: str = "measurement-only",
                        recorded_in: str = "permission.md") -> None:
        """Record the owner's permission, as the committed draft records it."""
        self.directory.joinpath(recorded_in).write_text(f"# Permission\n\n> {statement}\n")
        self.draft["permission"] = {
            "granted_by": "the owner",
            "supplied_via": "a test",
            "on": "2026-12-16",
            "covers": "the photographs",
            "training": training,
            "statement": statement,
            "recorded_in": recorded_in,
        }
        for board in self.draft["boards"]:
            board["pending"] = ["fen", "label"]

    def promote(self, board: dict, fixture_id: str | None = None,
                file: str | None = None, provenance: dict | None = None) -> None:
        """Move a board into the manifest, as promotion does once the owner's facts arrive."""
        fixture = {
            "id": fixture_id or board["id"],
            "file": file or board["file"],
            "sha256": board["sha256"],
        }
        if provenance is not None:
            fixture["provenance"] = provenance
        self.fixtures.append(fixture)
        self.write_manifest()

    def write(self) -> None:
        (self.tools / held_out.HELD_OUT).write_text(json.dumps(self.draft))

    def write_manifest(self) -> None:
        (self.tools / held_out.MANIFEST).write_text(json.dumps({
            "still_awaited": self.awaited,
            "fixtures": self.fixtures,
        }))

    def check(self) -> None:
        self.write()
        held_out.load(self.tools, self.directory)


class TheCommittedDraft(unittest.TestCase):
    def test_the_committed_draft_holds(self) -> None:
        repo_root = TOOL.parents[1]
        draft = held_out.load(TOOL, repo_root)

        self.assertEqual(65, draft["issue"])
        self.assertEqual(BOARD_COUNT, len(draft["boards"]))

        # Issue #65's twenty are held out and never trained on, so nothing in the draft may stand for
        # a permission or a label: those arrive with the fixture, in the manifest.
        for board in draft["boards"] + draft["reserve"]:
            for fact in held_out.NOT_IN_A_DRAFT:
                self.assertNotIn(fact, board, f"{board['file']} records {fact} in a draft")

        # The permission is on file, so no board still awaits it: the FEN and its label do.
        self.assertIsNotNone(draft.get("permission"))
        self.assertEqual("measurement-only", draft["permission"]["training"])
        for board in draft["boards"]:
            self.assertEqual(["fen", "label"], board["pending"], board["id"])

    def test_the_committed_draft_awaits_the_facts_it_cannot_state(self) -> None:
        draft = held_out.load(TOOL, TOOL.parents[1])
        awaited = " ".join(draft["still_awaited"]).lower()

        # The piece set's confirmation and the set's awaited facts are one fact, not two: whichever
        # way the owner answers, both records say so together.
        unconfirmed = [key for key, piece_set in draft["piece_sets"].items()
                       if not piece_set["confirmed_by_owner"]]
        self.assertEqual(bool(unconfirmed), "confirm" in awaited,
                         "the draft's piece sets and its awaited facts disagree about the owner")

        # The owner has said in words that the pieces and the board are wooden, so the piece set is
        # confirmed and its confirmation is the one thing the set no longer awaits; the FENs and the
        # lichess screenshots still are.
        self.assertEqual([], unconfirmed)
        self.assertNotIn("piece set", awaited.replace("the piece set the owner uses on lichess", ""),
                         "the draft still awaits a piece set the owner has confirmed")
        self.assertIn("approval", awaited)
        self.assertIn("lichess", awaited)

    def test_the_committed_permission_is_the_file_it_quotes(self) -> None:
        repo_root = TOOL.parents[1]
        draft = held_out.load(TOOL, repo_root)
        permission = draft["permission"]

        recorded = (repo_root / permission["recorded_in"]).read_text()
        self.assertIn(held_out._words(permission["statement"]), held_out._words(recorded))
        self.assertEqual("measurement-only", permission["training"],
                         "the permission claims the twenty may train, which #65 does not")
        self.assertEqual("the owner", permission["granted_by"])

    def test_the_committed_draft_records_the_boxes_as_the_work_they_are(self) -> None:
        draft = held_out.load(TOOL, TOOL.parents[1])
        annotation = draft["annotation"]

        self.assertEqual(list(CLASSES), annotation["classes"])
        self.assertNotIn("manifest", annotation["goes_to"].lower(),
                         "the draft says the boxes go in the manifest, which has no field for them")
        self.assertTrue(annotation["state"] in held_out.ANNOTATION_STATES)


class Refusals(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.draft = Draft(Path(self.directory.name))

    def test_a_draft_that_holds_is_read(self) -> None:
        self.draft.check()

    def test_a_draft_of_nineteen_is_refused(self) -> None:
        self.draft.draft["boards"].pop()
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn(f"{BOARD_COUNT} held-out photographs", str(raised.exception))

    def test_a_board_promoted_out_of_the_draft_still_counts(self) -> None:
        board = self.draft.draft["boards"].pop()
        self.draft.promote(board)

        self.draft.check()

    def test_a_promoted_board_counts_wherever_its_photograph_ends_up(self) -> None:
        board = self.draft.draft["boards"].pop()
        self.draft.promote(board, file="example_pics/owner-board-01.jpeg")
        (self.draft.photographs / Path(board["file"]).name).unlink()

        self.draft.check()

    def test_a_permitted_promotion_is_refused(self) -> None:
        board = self.draft.draft["boards"].pop()
        self.draft.promote(board, provenance={
            "training": "permitted",
            "written_permission": "the owner said so",
        })
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("#65 holds the twenty out as the measurement", str(raised.exception))

    def test_a_board_promoted_but_still_in_the_draft_is_refused(self) -> None:
        self.draft.promote(self.draft.draft["boards"][0])
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("promoted into manifest.json and still in the draft",
                      str(raised.exception))

    def test_a_photograph_promoted_in_place_of_one_of_the_twenty_is_refused(self) -> None:
        self.draft.draft["boards"].pop()
        self.draft.fixtures.append({"id": "owner-board-30", "file": "example_pics/other.jpg",
                                    "sha256": "f" * 64})
        self.draft.write_manifest()
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("the manifest has promoted 0 of the twenty it names",
                      str(raised.exception))

    def test_the_twenty_are_named_and_no_board_joins_them_later(self) -> None:
        self.draft.draft["boards"][0]["id"] = "owner-board-99"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("is not one of the twenty the draft names", str(raised.exception))

    def test_a_draft_that_names_nineteen_ids_is_refused(self) -> None:
        self.draft.draft["ids"].pop()
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("the draft names 19 ids", str(raised.exception))

    def test_a_board_outside_the_drafts_folder_is_refused(self) -> None:
        self.draft.draft["boards"][0]["file"] = "example_pics/photo1.jpg"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("is not a photograph of pics", str(raised.exception))

    def test_a_board_awaiting_fewer_than_its_facts_is_refused(self) -> None:
        self.draft.draft["boards"][0]["pending"] = ["fen"]
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("a board awaits all of", str(raised.exception))

    def test_a_recorded_permission_leaves_the_fen_and_its_label(self) -> None:
        self.draft.give_permission()

        self.draft.check()

    def test_a_board_that_still_awaits_a_permission_on_file_is_refused(self) -> None:
        self.draft.give_permission()
        self.draft.draft["boards"][0]["pending"] = list(PENDING)
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("awaits ['provenance.permission', 'fen', 'label']", str(raised.exception))

    def test_a_confirmed_piece_set_must_record_who_confirmed_it_and_in_what_words(self) -> None:
        self.draft.draft["piece_sets"]["pics-set"]["confirmed_by_owner"] = True

        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("records no confirmation", str(raised.exception))

        self.draft.draft["piece_sets"]["pics-set"]["confirmation"] = {
            "by": "the owner", "on": "2026-12-17", "via": "a test",
            "words": "yes, that is the set", "covers": "every board here",
        }
        self.draft.awaited[:] = ["the owner's approval of the FENs"]
        self.draft.write_manifest()
        self.draft.check()

        del self.draft.draft["piece_sets"]["pics-set"]["confirmation"]["words"]
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("does not record words", str(raised.exception))

    def test_a_piece_sets_reference_photographs_are_pinned(self) -> None:
        photograph = self.draft.directory / "shapes.jpg"
        photograph.write_bytes(jpeg_bytes(64, 48, marker="shapes"))
        self.draft.draft["piece_sets"]["pics-set"]["reference"] = [{
            "what": "one of each shape, from above",
            "file": "shapes.jpg",
            "sha256": hashlib.sha256(photograph.read_bytes()).hexdigest(),
        }]

        self.draft.check()

        self.draft.draft["piece_sets"]["pics-set"]["reference"][0]["sha256"] = "0" * 64
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("is not the bytes the draft pinned", str(raised.exception))

    def test_a_permission_quoting_words_the_file_does_not_hold_is_refused(self) -> None:
        self.draft.give_permission()
        self.draft.draft["permission"]["statement"] = "words nobody wrote"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("not in the file that records it", str(raised.exception))

    def test_a_permission_to_train_the_twenty_is_refused(self) -> None:
        self.draft.give_permission(training="permitted")
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("issue #65 holds the twenty out of training", str(raised.exception))

    def test_a_finished_annotation_must_name_the_file_that_holds_it(self) -> None:
        self.draft.draft["annotation"]["state"] = "done"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("names no file holding the boxes", str(raised.exception))

        (self.draft.directory / "boxes.json").write_text("{}")
        self.draft.draft["annotation"]["evidence"] = "boxes.json"
        self.draft.check()

    def test_a_board_held_back_that_is_promoted_is_refused(self) -> None:
        self.draft.promote(self.draft.draft["reserve"][0], fixture_id="owner-board-80")
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("a held-out board is a board the set does not already measure",
                      str(raised.exception))

    def test_a_board_that_is_not_the_bytes_it_pins_is_refused(self) -> None:
        self.draft.draft["boards"][0]["sha256"] = "0" * 64
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("is not the bytes the draft pinned", str(raised.exception))

    def test_a_board_whose_picture_is_another_size_is_refused(self) -> None:
        self.draft.draft["boards"][0]["pixels"] = {"width": 800, "height": 600}
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("the draft says 800x600", str(raised.exception))

    def test_a_board_that_carries_written_permission_is_refused(self) -> None:
        self.draft.draft["boards"][0]["provenance"] = {
            "training": "permitted",
            "written_permission": "the owner said so",
        }
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("a draft cannot record provenance", str(raised.exception))

    def test_a_board_that_carries_an_expected_position_is_refused(self) -> None:
        self.draft.draft["boards"][0]["fen"] = "8/8/8/8/8/8/8/K6k w - - 0 1"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("a draft cannot record fen", str(raised.exception))

    def test_a_reserve_board_that_carries_a_expected_position_is_refused(self) -> None:
        self.draft.draft["reserve"][0]["fen"] = "8/8/8/8/8/8/8/K6k w - - 0 1"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("a draft cannot record fen", str(raised.exception))

    def test_one_board_in_two_places_is_refused(self) -> None:
        first = self.draft.draft["boards"][0]
        self.draft.draft["boards"][1] = dict(self.draft.draft["boards"][1],
                                            file=first["file"], sha256=first["sha256"],
                                            pixels=first["pixels"])
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("one board cannot be two boards", str(raised.exception))

    def test_a_reserve_board_that_is_also_held_out_is_refused(self) -> None:
        board = self.draft.draft["boards"][0]
        self.draft.draft["reserve"].append({
            "kind": "photograph",
            "file": board["file"],
            "sha256": board["sha256"],
            "pixels": board["pixels"],
            "held_back_because": "a second angle",
        })
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("it is neither held back nor held out", str(raised.exception))

    def test_a_board_naming_a_piece_set_the_draft_does_not_record_is_refused(self) -> None:
        self.draft.draft["boards"][0]["piece_set"] = "the set nobody wrote down"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("which the draft does not record", str(raised.exception))

    def test_a_board_id_that_is_not_the_owner_boards_numbering_is_refused(self) -> None:
        self.draft.draft["boards"][0]["id"] = "board-1"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("the id is not the owner-board-NN", str(raised.exception))

    def test_a_board_with_nothing_pending_is_refused(self) -> None:
        self.draft.draft["boards"][0]["pending"] = []
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("a board awaits all of", str(raised.exception))

    def test_a_photograph_nobody_held_out_or_held_back_is_refused(self) -> None:
        self.draft.photograph("stray", 40, 30)
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("neither held out, held back with a reason, nor promoted",
                      str(raised.exception))
        self.assertIn("pics/stray.jpg", str(raised.exception))

    def test_a_file_that_is_not_a_photograph_is_refused(self) -> None:
        (self.draft.photographs / "photo29.heic").write_bytes(b"\x00\x00\x00\x18ftypheic")
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("not a photograph this check can read", str(raised.exception))

    def test_a_reserve_board_with_no_reason_is_refused(self) -> None:
        self.draft.draft["reserve"][0]["held_back_because"] = " "
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("does not say why it is not being measured on", str(raised.exception))

    def test_a_draft_awaiting_other_facts_than_the_set_is_refused(self) -> None:
        self.draft.awaited = ["2-3 screenshots from the lichess app"]
        self.draft.write_manifest()
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("the owner owes one list of facts, not two that disagree",
                      str(raised.exception))

    def test_boxes_outside_the_twelve_classes_are_refused(self) -> None:
        self.draft.draft["annotation"]["classes"].pop()
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("not the corpus's twelve", str(raised.exception))

    def test_an_annotation_state_nobody_uses_is_refused(self) -> None:
        self.draft.draft["annotation"]["state"] = "mostly done"
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("which is not a state of the work", str(raised.exception))

    def test_a_board_the_manifest_already_measures_cannot_be_held_out(self) -> None:
        fixture = self.draft.draft["boards"][0]
        self.draft.fixtures.append({"id": "owner-board-30", "file": "elsewhere/board.jpg",
                                    "sha256": fixture["sha256"]})
        self.draft.write_manifest()
        with self.assertRaises(DraftError) as raised:
            self.draft.check()
        self.assertIn("a held-out board is a board the set does not already measure",
                      str(raised.exception))


class TheTwelveClasses(unittest.TestCase):
    def test_the_classes_are_the_corpus_s_own_list(self) -> None:
        config = json.loads((TOOL.parents[1] / "tools" / "detector-corpus" / "config.json")
                            .read_text())

        self.assertEqual(config["classes"], list(CLASSES),
                         "the draft's twelve classes are not the corpus's, in its order")


class Pictures(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)

    def test_a_png_is_read_from_its_header(self) -> None:
        file = Path(self.directory.name) / "a.png"
        png = (b"\x89PNG\r\n\x1a\n" + b"\x00\x00\x00\rIHDR"
               + struct.pack(">II", 640, 480) + b"\x08\x02\x00\x00\x00")
        file.write_bytes(png)

        self.assertEqual((640, 480), held_out.image_size(file, png))

    def test_a_file_with_no_frame_header_is_refused(self) -> None:
        file = Path(self.directory.name) / "notes.jpg"
        file.write_bytes(b"not a photograph at all")

        with self.assertRaises(DraftError) as raised:
            held_out.image_size(file, file.read_bytes())
        self.assertIn("no frame header", str(raised.exception))


if __name__ == "__main__":
    unittest.main()
