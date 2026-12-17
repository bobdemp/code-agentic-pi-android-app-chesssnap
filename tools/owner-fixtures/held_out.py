"""The twenty held-out photographs issue #65 adds, held to what a draft can promise.

Issue #65 asks for twenty photographs of the owner's own boards in the corpus as a held-out
measurement split, annotated across the twelve piece classes, with the owner's written permission
recorded beside them. Two of those facts only the owner can supply - the written permission, and
the approval of each expected FEN - so the twenty are staged here, as a draft, before they become
fixtures in `manifest.json`.

The draft is deliberately not a manifest: `manifest.json` is what the corpus builder reads to keep
measurement boards out of training and what the accuracy report scores, so a board without
permission or a FEN must not reach it. Nothing here may carry `provenance`, `fen`, `label` or
`outline`; the check refuses it, so a draft cannot stand for a permission nobody wrote down.

The twelve-class boxes are the one fact that does not belong in the manifest at all: the fixture set
records the board and the Position the report scores, while the boxes are the annotation in the
format a detector is trained and measured in. The draft's `annotation` block records what they are,
where they will go, and that nobody has drawn them yet.

What this module holds the draft to is everything a machine can:

- the twenty by name - `ids` - so a board promoted out of the draft is still one of the twenty
  wherever its photograph ends up, and a different board cannot be promoted in its place;
- each draft board a photograph inside the draft's folder, the bytes its SHA-256 pins, the size it
  records, and one of the piece sets the draft names;
- no board twice, whether as a board, as a reserve, or as a fixture the manifest already measures;
- each promoted fixture the manifest holds under the board's own name, and measurement-only: a
  board the draft holds out as the measurement cannot be training data;
- every photograph in the folder accounted for - held out, held back with the reason written, or
  promoted - so a photograph cannot be silently nobody's;
- the owner's permission, when it is recorded, quoting the file it was written to word for word, and
  no board still awaiting what that permission supplies;
- every board awaiting exactly the facts promotion still needs, and an annotation that says nobody has
  drawn the boxes, or names the file that holds them.

Run it as a script for the state of the draft; exit 1 is a draft that no longer holds.
"""
from __future__ import annotations

import hashlib
import json
import struct
import sys
from pathlib import Path

HELD_OUT = "held-out.json"
MANIFEST = "manifest.json"

#: Issue #65's number: twenty photographs, held out, never trained on.
BOARD_COUNT = 20

#: The facts a draft cannot state, and the promotion into the manifest that supplies them.
PENDING = ("provenance.permission", "fen", "label")

#: What a draft may not state: these belong to a fixture, under a permission someone wrote down.
NOT_IN_A_DRAFT = ("provenance", "fen", "label", "outline")

#: The twelve classes, in the order the corpus's COCO categories use them.
CLASSES = ("white-pawn", "white-knight", "white-bishop", "white-rook", "white-queen", "white-king",
           "black-pawn", "black-knight", "black-bishop", "black-rook", "black-queen", "black-king")

KINDS = ("photograph", "screenshot")
ANNOTATION_STATES = ("not started", "in progress", "done")
PHOTOGRAPHS = (".jpg", ".jpeg", ".png")

BOARD_FIELDS = ("id", "kind", "file", "sha256", "pixels", "piece_set", "shows", "pending")
RESERVE_FIELDS = ("kind", "file", "sha256", "pixels", "held_back_because")


class DraftError(Exception):
    """The draft no longer holds: a fact it pins is not what the repository says."""


def load(tools: Path, repo_root: Path) -> dict:
    """Read and check `tools/held-out.json`, with `repo_root` as the base its paths are named from."""
    path = tools / HELD_OUT
    try:
        draft = json.loads(path.read_text())
    except OSError as error:
        raise DraftError(f"{path}: cannot read the draft: {error}") from error
    except json.JSONDecodeError as error:
        raise DraftError(f"{path}: the draft is not JSON: {error}") from error
    check(draft, tools, repo_root)
    return draft


def check(draft: dict, tools: Path, repo_root: Path) -> None:
    """Hold the draft to every promise a machine can check. Raises [DraftError] on the first that fails."""
    require(isinstance(draft, dict), "the draft is not an object")
    for key in ("description", "issue", "state", "photographs_in", "ids", "piece_sets",
                "annotation", "coverage", "still_awaited", "boards", "reserve"):
        require(key in draft, f"the draft does not say {key}")

    require(draft["issue"] == 65, f"the draft is for issue {draft['issue']}, not #65")
    require(str(draft["state"]).startswith("draft"),
            "the draft claims to be something other than a draft")
    folder = draft["photographs_in"]
    require(isinstance(folder, str) and folder.strip(),
            "the draft does not say which folder its photographs are in")
    require(folder.rstrip("/") == folder and ".." not in folder,
            f"the draft's folder {folder!r} is not a plain path from the repository root")

    ids = draft["ids"]
    require(isinstance(ids, list) and len(ids) == BOARD_COUNT,
            f"issue #65 asks for {BOARD_COUNT} held-out photographs: the draft names "
            f"{len(ids) if isinstance(ids, list) else 'no'} ids")
    for name in ids:
        require(isinstance(name, str) and _is_board_id(name),
                f"the draft names {name!r}, which is not the owner-board-NN the set numbers")
    require(len(set(ids)) == BOARD_COUNT, "the draft names the same board twice among its twenty")

    # The facts only the owner can supply are named, in words, as still awaited: a draft that says
    # nothing is waiting on the owner is a draft pretending to be a fixture set.
    awaited = draft["still_awaited"]
    require(isinstance(awaited, list) and awaited, "the draft does not say what it still awaits")
    for fact in awaited:
        require(isinstance(fact, str) and fact.strip(), "the draft records a blank as awaited")

    piece_sets = draft["piece_sets"]
    require(isinstance(piece_sets, dict) and piece_sets, "the draft records no piece set")
    for key, piece_set in piece_sets.items():
        require(isinstance(piece_set, dict), f"piece set {key} is not an object")
        for field in ("name", "supplied_by", "supplied_via", "recorded_in", "note"):
            require(str(piece_set.get(field, "")).strip(), f"piece set {key} does not record {field}")
        require(isinstance(piece_set.get("confirmed_by_owner"), bool),
                f"piece set {key} does not record whether the owner has confirmed it")
        _check_confirmation(key, piece_set.get("confirmation"), piece_set["confirmed_by_owner"])
        _check_reference(key, piece_set.get("reference"), repo_root)

    _check_annotation(draft["annotation"], repo_root)
    _check_coverage(draft["coverage"])
    permission = draft.get("permission")
    if permission is not None:
        _check_permission(permission, repo_root)
    awaiting = [fact for fact in PENDING
                if fact != "provenance.permission" or permission is None]

    manifest = _manifest(tools)
    promoted = _promoted_fixtures(manifest, ids)

    boards = draft["boards"]
    reserve = draft["reserve"]
    require(isinstance(boards, list), "the draft's boards are not a list")
    require(isinstance(reserve, list), "the draft's reserve is not a list")

    # A board in both records is a board promoted twice, which the count would report as a total
    # that is one too many: say what happened instead of counting it.
    in_both = sorted({board.get("id") for board in boards if isinstance(board, dict)}
                     & set(promoted))
    require(not in_both,
            f"{', '.join(in_both)}: promoted into {MANIFEST} and still in the draft; "
            "promotion is one edit, not two")
    _check_nothing_of_the_drafts_is_a_fixture(boards, reserve, manifest, tools)
    _check_promoted_are_measurement_only(promoted, tools)

    require(len(boards) + len(promoted) == BOARD_COUNT,
            f"issue #65 asks for {BOARD_COUNT} held-out photographs: the draft has {len(boards)} "
            f"and the manifest has promoted {len(promoted)} of the twenty it names")

    seen_ids: dict[str, str] = {}
    seen_bytes: dict[str, str] = {}
    accounted: set[str] = set()
    for index, board in enumerate(boards):
        where = f"board {index + 1}"
        require(isinstance(board, dict), f"{where}: not an object")
        where = _check_board(board, where, folder, piece_sets, awaiting, repo_root)
        name = board["id"]

        require(name in ids, f"{where}: is not one of the twenty the draft names")
        require(name not in seen_ids, f"{where}: two boards share the id {name}")
        seen_ids[name] = name

        digest = board["sha256"]
        other = seen_bytes.get(digest)
        require(other is None, f"{where}: the same bytes as {other}; one board cannot be two boards")
        seen_bytes[digest] = name
        accounted.add(Path(board["file"]).name)

    for index, board in enumerate(reserve):
        where = f"reserve {index + 1}"
        require(isinstance(board, dict), f"{where}: not an object")
        for field in RESERVE_FIELDS:
            require(field in board, f"{where}: does not record {field}")
        for field in NOT_IN_A_DRAFT:
            require(field not in board,
                    f"{where} ({board.get('file')}): a draft cannot record {field}; that fact "
                    f"belongs to a fixture in {MANIFEST}, under the owner's permission")
        require(board["kind"] in KINDS, f"{where}: {board['kind']} is not a kind of board")
        require(str(board["held_back_because"]).strip(),
                f"{where} ({board.get('file')}): does not say why it is not being measured on")
        file = _path(board, folder, repo_root, where)
        digest = _digest(board, file, where)
        other = seen_bytes.get(digest)
        require(other is None,
                f"{where}: the same bytes as {other}; it is neither held back nor held out")
        seen_bytes[digest] = str(board["file"])
        accounted.add(Path(board["file"]).name)

    # A promoted board's photograph may have moved out of the folder; only the names still in it
    # are the folder's to account for.
    accounted |= {Path(fixture["file"]).name for fixture in promoted.values()}
    _check_the_folder_is_accounted_for(folder, repo_root, accounted)
    _check_the_awaited_facts_agree(draft, manifest, tools)


def _check_board(board: dict, where: str, folder: str, piece_sets: dict, awaiting: list[str],
                 repo_root: Path) -> str:
    """One held-out board, and the name the rest of the check calls it by. Returns its `where`."""
    for field in BOARD_FIELDS:
        require(field in board, f"{where}: does not record {field}")
    for field in NOT_IN_A_DRAFT:
        require(field not in board,
                f"{where} ({board.get('id')}): a draft cannot record {field}; that fact belongs "
                f"to a fixture in {MANIFEST}, under the owner's permission")

    name = board.get("id")
    where = f"{where} ({name})"
    require(isinstance(name, str) and _is_board_id(name),
            f"{where}: the id is not the owner-board-NN the fixture set numbers")

    require(board["kind"] in KINDS, f"{where}: {board['kind']} is not a kind of board")
    require(str(board["shows"]).strip(), f"{where}: does not say what the board shows")
    require(isinstance(board["piece_set"], str) and board["piece_set"] in piece_sets,
            f"{where}: names the piece set {board['piece_set']}, which the draft does not record")

    pending = board["pending"]
    require(list(pending) == awaiting,
            f"{where}: awaits {pending}; a board awaits all of {awaiting} until promotion")

    file = _path(board, folder, repo_root, where)
    require(file.is_file(), f"{where}: {file} is not a file")
    _digest(board, file, where)
    return where


def _check_annotation(annotation: dict, repo_root: Path) -> None:
    """Issue #65's boxes: what they are, where they will go, and whether anyone has drawn them."""
    require(isinstance(annotation, dict), "the draft records no annotation")
    for field in ("classes", "per_board", "state", "by", "goes_to", "why_not_the_manifest"):
        require(field in annotation, f"the annotation does not record {field}")
    require(tuple(annotation["classes"]) == CLASSES,
            f"the annotation's classes are not the corpus's twelve, in its order: {CLASSES}")
    require(str(annotation["per_board"]).strip(), "the annotation does not say what one box is")
    require(str(annotation["by"]).strip(), "the annotation does not say whose work it is")
    require(str(annotation["goes_to"]).strip(), "the annotation does not say where the boxes go")
    require(str(annotation["why_not_the_manifest"]).strip(),
            "the annotation does not say why it is not a field of the manifest")
    require(annotation["state"] in ANNOTATION_STATES,
            f"the annotation is {annotation['state']!r}, which is not a state of the work")

    # Starting the boxes and finishing them are different claims: work in progress says so, and a
    # finished annotation has to point at the file that holds it.
    if annotation["state"] == "done":
        evidence = annotation.get("evidence", "")
        require(str(evidence).strip(),
                "the annotation is done but names no file holding the boxes")
        require((repo_root / str(evidence)).is_file(),
                f"the annotation's evidence {evidence} is not a file")


def _check_confirmation(key: str, confirmation: object, confirmed: bool) -> None:
    """A piece set the owner has confirmed says who confirmed it, when, and in what words.

    The rule the permission is held to: a confirmation nobody can quote is a confirmation nobody
    gave. Unconfirmed is a state of its own — it is what `still_awaited` is for — so this says
    nothing about a set the owner has not confirmed.
    """
    if not confirmed:
        return
    require(isinstance(confirmation, dict),
            f"piece set {key} is confirmed and records no confirmation")
    for field in ("by", "on", "via", "words", "covers"):
        require(str(confirmation.get(field, "")).strip(),
                f"piece set {key}'s confirmation does not record {field}")


def _check_reference(key: str, reference: object, repo_root: Path) -> None:
    """The photographs that fix which shape is which: recorded with the set, pinned by their bytes."""
    if reference is None:
        return
    require(isinstance(reference, list) and reference,
            f"piece set {key}: the reference photographs are not a list")
    for index, photograph in enumerate(reference):
        where = f"piece set {key}, reference {index + 1}"
        require(isinstance(photograph, dict), f"{where}: not an object")
        for field in ("what", "file", "sha256"):
            require(str(photograph.get(field, "")).strip(), f"{where}: does not record {field}")
        file = repo_root / photograph["file"]
        require(file.is_file(), f"{where}: {photograph['file']} is not a file")
        digest = hashlib.sha256(_read(file, where)).hexdigest()
        require(digest == photograph["sha256"],
                f"{where}: {photograph['file']} is not the bytes the draft pinned")


def _check_permission(permission: dict, repo_root: Path) -> None:
    """The owner's written permission: what it allows, and the file it was written to."""
    require(isinstance(permission, dict), "the draft's permission is not an object")
    for field in ("granted_by", "supplied_via", "on", "covers", "training", "statement",
                  "recorded_in"):
        require(str(permission.get(field, "")).strip(), f"the permission does not record {field}")
    require(permission["training"] == "measurement-only",
            "the permission is not measurement-only: issue #65 holds the twenty out of training")
    path = repo_root / permission["recorded_in"]
    require(path.is_file(), f"the permission's file {permission['recorded_in']} is not there")
    try:
        recorded = path.read_text()
    except OSError as error:
        raise DraftError(f"{path}: cannot read the permission: {error}") from error
    require(_words(permission["statement"]) in _words(recorded),
            f"{path}: the statement the draft quotes is not in the file that records it, word for word")


def _words(text: str) -> str:
    """A passage's words, with the quoting and the wrapping taken out."""
    lines = [line.lstrip("> ").strip() for line in text.splitlines()]
    return " ".join(" ".join(lines).split())


def _check_coverage(coverage: dict) -> None:
    """What the twenty cover, recorded as what it is: an observation, and the gaps beside it."""
    require(isinstance(coverage, dict), "the draft records no coverage")
    require(str(coverage.get("observed", "")).strip(), "the coverage records no observation")
    gaps = coverage.get("gaps")
    require(isinstance(gaps, list) and gaps, "the coverage records no gaps in what the twenty cover")
    for gap in gaps:
        require(isinstance(gap, str) and gap.strip(), "the coverage records a blank as a gap")


def _is_board_id(name: str) -> bool:
    """`owner-board-NN`, the numbering the manifest already uses for the owner's boards."""
    prefix, _, number = name.rpartition("-")
    return (prefix == "owner-board" and number.isascii() and number.isdigit()
            and len(number) == 2)


def _path(board: dict, folder: str, repo_root: Path, where: str) -> Path:
    """The board's file, which is one of the folder's photographs, named from the repository root."""
    relative = board.get("file")
    require(isinstance(relative, str) and relative.strip(), f"{where}: does not name its file")
    file = repo_root / relative
    require(file.parent.resolve() == (repo_root / folder).resolve(),
            f"{where}: {relative} is not a photograph of {folder}")
    return file


def _read(file: Path, where: str) -> bytes:
    try:
        return file.read_bytes()
    except OSError as error:
        raise DraftError(f"{where}: cannot read {file}: {error}") from error


def _digest(board: dict, file: Path, where: str) -> str:
    """The board's bytes, which the draft pins, and the size it records, which the file is."""
    require(isinstance(board.get("sha256"), str) and len(board["sha256"]) == 64,
            f"{where}: does not pin the bytes with a SHA-256")
    data = _read(file, where)
    actual = hashlib.sha256(data).hexdigest()
    require(actual == board["sha256"],
            f"{where}: {file} is not the bytes the draft pinned "
            f"({actual[:12]}..., the draft says {board['sha256'][:12]}...)")

    pixels = board.get("pixels")
    require(isinstance(pixels, dict) and isinstance(pixels.get("width"), int)
            and isinstance(pixels.get("height"), int),
            f"{where}: does not record the picture's size in pixels")
    width, height = image_size(file, data)
    require((width, height) == (pixels["width"], pixels["height"]),
            f"{where}: {file} is {width}x{height}, the draft says "
            f"{pixels['width']}x{pixels['height']}")
    return actual


def _photographs_of(folder: str, repo_root: Path) -> list[Path]:
    """Every photograph in the folder, and a refusal for anything there that is not one."""
    directory = repo_root / folder
    if not directory.is_dir():
        raise DraftError(f"{directory}: the folder the draft's photographs are in is not there")
    photographs: list[Path] = []
    for file in sorted(directory.iterdir()):
        require(not file.is_dir(),
                f"{file}: a folder in {folder}; the photographs are held out one by one")
        require(file.suffix.lower() in PHOTOGRAPHS,
                f"{file}: not a photograph this check can read ({', '.join(PHOTOGRAPHS)}); "
                f"a file in {folder} is either a photograph accounted for or a mistake")
        photographs.append(file)
    return photographs


def _check_the_folder_is_accounted_for(folder: str, repo_root: Path,
                                       accounted: set[str]) -> None:
    """No photograph in the folder is silently nobody's: held out, held back, or promoted."""
    there = {file.name for file in _photographs_of(folder, repo_root)}
    unaccounted = sorted(there - accounted)
    require(not unaccounted,
            "these photographs are neither held out, held back with a reason, nor promoted: "
            + ", ".join(f"{folder}/{name}" for name in unaccounted))


def _manifest(tools: Path) -> dict:
    """The manifest beside the draft: the fixture set the twenty are promoted into."""
    path = tools / MANIFEST
    try:
        manifest = json.loads(path.read_text())
    except OSError as error:
        raise DraftError(f"{path}: cannot read the fixture set: {error}") from error
    except json.JSONDecodeError as error:
        raise DraftError(f"{path}: the fixture set is not JSON: {error}") from error
    require(isinstance(manifest, dict), f"{path}: the fixture set is not an object")
    require(isinstance(manifest.get("fixtures", []), list), f"{path}: fixtures is not a list")
    return manifest


def _fixtures(manifest: dict) -> list[dict]:
    return [fixture for fixture in manifest.get("fixtures", []) if isinstance(fixture, dict)]


def _promoted_fixtures(manifest: dict, ids: list[str]) -> dict[str, dict]:
    """The twenty the manifest holds by name: a board promoted out of the draft is these."""
    return {fixture["id"]: fixture for fixture in _fixtures(manifest)
            if fixture.get("id") in set(ids)}


def _check_promoted_are_measurement_only(promoted: dict[str, dict], tools: Path) -> None:
    """The twenty are the measurement: a promoted board that may train is not held out at all."""
    for name, fixture in promoted.items():
        provenance = fixture.get("provenance") or {}
        permitted = (provenance.get("training") == "permitted"
                     and provenance.get("written_permission"))
        require(not permitted,
                f"{name}: promoted with permission to train in {tools / MANIFEST}; #65 holds the "
                "twenty out as the measurement, so a training board is not one of them")


def _check_nothing_of_the_drafts_is_a_fixture(boards: list, reserve: list, manifest: dict,
                                             tools: Path) -> None:
    """A held-out board cannot be a fixture: the set would measure the same board twice."""
    fixtures = {fixture.get("sha256"): fixture.get("id", fixture.get("file"))
                for fixture in _fixtures(manifest)}
    for board in boards + reserve:
        if not isinstance(board, dict):
            continue
        digest = board.get("sha256")
        if digest in fixtures:
            raise DraftError(
                f"{board.get('id', board.get('file', 'a board'))}: the same bytes as the fixture "
                f"{fixtures[digest]} in {tools / MANIFEST}; a held-out board is a board the set "
                "does not already measure")


def _check_the_awaited_facts_agree(draft: dict, manifest: dict, tools: Path) -> None:
    """The draft awaits the same facts as the set: one list of what the owner still owes, not two."""
    awaited = manifest.get("still_awaited")
    require(awaited == draft["still_awaited"],
            f"{tools / MANIFEST} awaits {awaited}, and the draft awaits {draft['still_awaited']}; "
            "the owner owes one list of facts, not two that disagree")


def image_size(file: Path, data: bytes) -> tuple[int, int]:
    """The picture's size, read from its header: the bytes are never decoded."""
    try:
        if data[:8] == b"\x89PNG\r\n\x1a\n":
            return struct.unpack(">II", data[16:24])
        index = 2
        while index < len(data) - 9:
            if data[index] != 0xFF:
                index += 1
                continue
            marker = data[index + 1]
            if marker in (0xC0, 0xC1, 0xC2, 0xC3):
                height, width = struct.unpack(">HH", data[index + 5:index + 9])
                return width, height
            if marker in (0xD8, 0xD9) or 0xD0 <= marker <= 0xD7:
                index += 2
                continue
            index += 2 + struct.unpack(">H", data[index + 2:index + 4])[0]
    except struct.error as error:
        raise DraftError(f"{file}: the picture's header is truncated: {error}") from error
    raise DraftError(f"{file}: no frame header, so not a picture of a known kind")


def require(condition: bool, message: str) -> None:
    """One promise of the draft: the message is what fails, in the draft's own words."""
    if not condition:
        raise DraftError(message)


def main() -> int:
    tools = Path(__file__).resolve().parent
    repo_root = tools.parents[1]
    try:
        draft = load(tools, repo_root)
        promoted = _promoted_fixtures(_manifest(tools), draft["ids"])
    except DraftError as error:
        print(f"the draft does not hold: {error}")
        return 1

    print(f"{tools / HELD_OUT}: {len(draft['boards'])} boards held out, {len(promoted)} promoted, "
          f"{len(draft['reserve'])} held back, all of {draft['photographs_in']} accounted for")
    print(f"  annotation: {draft['annotation']['state']}")
    if draft.get("permission") is not None:
        print(f"  permission: {draft['permission']['recorded_in']}, "
              f"{draft['permission']['training']}")
    for fact in draft["still_awaited"]:
        print(f"  awaited: {fact}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
