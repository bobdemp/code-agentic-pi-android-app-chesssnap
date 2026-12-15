# The pieces are one set of shapes, inked twice

The reference board (ADR-0014) draws White and Black as two different sets of pieces: its White rook is a
tall tower on a stepped plinth and its Black rook is a squat one, its White pawn is a ball on a body and
its Black pawn a helmet, and no two of the six kinds agree once the colours are put side by side. Laid out
on a Board the mismatch is small; in the Piece palette, where the twelve sit in two rows, it is plain.
Issue #51 is the owner seeing it: *the black and white pieces are slightly different — can you take the
white pieces and just switch the black parts to white and black to white.*

## The decision

**Black's six sprites are White's six sprites, with every colour channel inverted and the alpha channel
kept.** White's pieces are light bodies inside a dark outline, so inverting them is the same set of shapes
drawn the way the board inks its other side: a dark body inside a light outline. Nothing else about the
artwork changes — still twelve 82×82 drawables, one per piece, chosen by `pieceSprite` from the piece's
colour and kind.

- **The derivation is in the generator, not in the app.** `tools/board-art/generate_board_art.py` cuts
  White's sprites from the reference and writes Black's as `255 - channel` of the corresponding White
  sprite; the reference's own Black pieces are not used at all. The app still ships twelve PNGs and the
  runtime still only chooses one of them (ADR-0014's consequences stand: the binaries are the source of
  truth, the generator is how they are changed).
- **The inversion is done once, at generation time, not per frame.** A `ColorFilter` over White's sprite
  would have kept one file per kind, but it would have moved the ink into the drawing code, left six
  unreachable drawables in the APK, and made the thing the owner is complaining about invisible to a test
  that reads the artwork.
- **The shape is the guarantee, and the alpha channel is how it is kept.** Black's sprite is White's
  silhouette to the pixel — the tile's own 82×82 canvas, the same opacity at every coordinate — so no
  piece of either colour can drift into a different drawing. What the two colours differ in is ink: a
  light body in a dark outline against a dark body in a light outline, with a visible pixel's colour
  channels standing the other way round.
- **Without the reference, Black's can still be rewritten.** `--recolour` derives Black's six from the
  White sprites already committed and reads no source picture, so the step can be re-run on a checkout that
  does not have the issue #30 attachment.

## Consequences

- The owner's piece set is still the artwork from issue #30, and its record pins the new bytes
  (`tools/owner-fixtures/manifest.json`), so a hand-edited sprite is still caught.
- A Black piece carries a light outline where the reference's Black pieces did. On a light square that
  outline sits on a light tile and the piece reads as its body; on a dark one it separates the body from the
  tile. That is the trade the swap makes, and it is why both colours stay legible on both tile colours.
- Ghost pieces are the same sprites at half opacity (ADR-0009's amendment), so a Black ghost over a
  photograph is darker than the Black ghost the reference drew. Nothing about the overlay's placement or
  meaning changes.
- The drawn Digital board in the accuracy report is rendered from these sprites, so its row moves with the
  artwork: the starting position reads 32 of 64 squares and names none of its 32 pieces, where it read 34
  and named 2. It is a drawn board, which the classifiers never named reliably, and its floor is its own
  new row less a square, as ADR-0016 sets the convention; the photographs' rows do not move at all.
- Tests sit where the artwork already was: `BoardArtTest` now also reads the shipped PNGs and requires
  each of the twelve sprites to cover a tile's cell, and each Black one to be its White one's silhouette
  to the pixel — the same opacity at every coordinate — with every visible pixel's colour channels
  inverted. A fully transparent pixel is not part of the picture, so what colour it carries is not
  asserted. The sprite-choosing tests above it are unchanged, so a future piece set can still change the
  pictures without changing what the owner can do.
