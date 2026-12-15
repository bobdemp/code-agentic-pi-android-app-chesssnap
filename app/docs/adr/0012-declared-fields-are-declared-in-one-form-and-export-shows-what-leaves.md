# Declared fields are declared in one form, and Export shows exactly what leaves

A photograph cannot show which colour moves next, whether a king has moved, whether a pawn has just crossed
a square, or which move the game is on (ADR-0002). Position details is the one place the owner states
those five fields, and Export is the one place the result leaves the phone. Both are small screens, and
the decisions that matter are about what they refuse to guess and what they guarantee about the bytes.

**Position details edits a Position, not a form of its own.** The editor holds the one Position a Scan
produced and every Correction edits (ADR-0011); Position details is handed that `Position` and hands a
changed one straight back, so a declaration is applied as it is made and there is nothing to cancel.
Done and the way back are therefore the same action, and both are always available. The editor's
brush, Confidences and Orientation are none of this screen's business, and the screen cannot lose them.

**The en passant target is offered as None or one of sixteen squares.** A pawn only ever crosses the
third or the sixth rank, so those are the only squares a target can stand on. A menu of all 64 would
invite the owner to state something no game can reach, which is the opposite of what the declared
fields exist for; the FEN codec still reads and writes any square, because a FEN that arrives from
another tool is not the app's to correct.

**The counters are typed, and text that is not a counter declares nothing.** The halfmove clock floors
at 0 and the fullmove number at 1, and a field spends most of its life holding something that is not a
number yet — empty while a digit is replaced, a stray letter, a leading zero. The field keeps the text
the owner is typing and the Position keeps the last counter it held; once the text is a counter it is
declared, and the field shows the number the Position now holds. So the number in the field, the number
in the Position and the number in the FEN are one number.

**An Illegal Position is advised about and changes nothing else.** The form says what could not have
arisen in a real game and leaves Done, Export, the clipboard and the share sheet exactly as usable as
for a legal Position. A Correction passes through illegal states constantly, and a deliberately
constructed position is still its owner's to export.

**Export shows both payloads whole, and what is shown is what leaves.** The screen scrolls rather than
truncating: a shortened FEN is worthless to check, and the point of the screen is that the owner can
check it. Each notation is one `ExportPayload`, and that same value is displayed, copied and put in the
share intent, so nothing can be reformatted between the screen and the phone's edge. FEN and PGN are
each offered on their own — Copy and Share per notation — so neither is a route to the other.

**Export writes no file.** The clipboard is the clipboard and the share sheet is an `ACTION_SEND` of
plain text through `Intent.createChooser`; there is no cache directory, no `FileProvider` and no
content URI anywhere on the path, and a device test asserts the app's file directories are the same
after copying and sharing both notations as before.

## Consequences

- **The share payload is `EXTRA_TEXT` and nothing else.** A receiving app that wants a filename gets
  none, deliberately: the app holds a Position, not a document, and creating a file to share would be
  the one write Export promises not to make. A tool that insists on a file is reached by pasting the
  clipboard instead.
- The share sheet is opened through an injected `(Intent) -> Unit`, so the payload can be asserted by
  intent in a device test without a chooser the test could not inspect. It is the same seam the
  gallery and the camera already have (ADR-0008): the platform call itself is not stubbed, only handed
  over.
- The Licence notice is reachable from Export as the wireframe has it, and stays reachable from
  Capture's top bar as well, because a legal record should not require taking a photograph first. Both
  open it over the screen the owner is on and return to it.
- Position details and Export are shown over the editor and come back to it, so the board is still
  there when a declaration or an export is finished. Back leaves the editor for Confirm, and the two
  ways on from the editor mean Back is no longer its only way out.
- A counter the owner typed but did not finish is not declared and not exported: the field is showing
  text, and the Position is showing a number, and the FEN carries the number. There is no error state
  on the field, because a half-typed number is not a mistake.
- The two screens hold no state of their own beyond the text of the counters, so turning the phone
  still returns to Capture, as it does everywhere else until a ViewModel claims the path.

## Amendment (2026-12-14): Position details is removed, and the side to move is declared on the board

Issue #32 removed the Position details screen and the button that opened it. The editor's **White to
move / Black to move** button now declares the one field the screen still offers (ADR-0011 amendment);
castling rights, the en passant target and both move counters are no longer editable anywhere and keep
the empty FEN values `-`, `-`, `0` and `1` that ADR-0002 gives them.

Everything this ADR says about **Export** is unchanged: it still shows exactly what leaves, copies and
shares the same payload, writes no file, and is the one place the Position leaves the phone. The
**illegal Position advisory** no longer has a form to sit on, but an Illegal Position is still held and
exported unchanged, because validation was never a gate. The Position details tests and the two editor
helpers that existed only for its controls (`EnPassantTargets` and `MoveCounters`) went with the screen;
the FEN codec still reads and writes any castling field, en passant square or counter that arrives from
another tool.

## Amendment (2026-12-15): the side to move is declared with Who's Turn

Issue #52 replaced the one **White to move / Black to move** button with the **Who's Turn** two-choice
control on the same state (ADR-0011 amendment). The declared field, and everything this ADR says about
it, is unchanged.
