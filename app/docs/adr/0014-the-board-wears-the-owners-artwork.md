# The board wears the owner's artwork, and the app wears Chesspector's interface in its blue

Issue #30 supplied a board: a glossy blue-and-silver 8×8 board inside a deep blue bevelled frame, with
cyan file and rank labels and twelve perspective pieces in the initial position. It also asked for the
app's interface to look like Chesspector's, with the reference's blue in place of Chesspector's green.

So the board is that artwork, and the app is that interface.

**The board is images, not coloured rectangles and Unicode glyphs.** The app ships two square images —
one light square, one dark — and twelve piece sprites, all cut from the reference. The sprites are
82×82, the same cell the reference uses, so a piece drawn over a tile lands where the reference placed
it and the board reproduces the picture the owner chose rather than approximating it. The editor draws
the same sprites over the same tiles and adds the frame, the cyan coordinates and the marks a read
puts on a square; the preview of a read whose photo cannot be decoded draws the same board, so the two
never disagree about what a board looks like. The reference's own baked coordinates and frame are not
shipped as one picture: a board that is drawn can be turned, and a picture with `a`–`h` written on it
cannot.

**The pieces stay decorative.** A square is announced by the words it already had — `e4, white
knight` — and a piece image contributes no content description of its own. Changing how a piece is
painted changes nothing a screen reader hears.

**The interface is Chesspector's, in the board's blue.** The warm charcoal surfaces, the cream text and
the soft red warning colour are Chesspector's; the colour that was green there is the board's blue here,
and the coordinates keep the reference's bright cyan. It is one look, with no light scheme: the Board
the owner chose is a dark object, and every screen is built around it. The board's blue carries dark
text on a filled button and is still readable as an outline or a top-bar action; the brighter cyan is
for selection, the coordinates and the things that point. A selected square picks the blue or the cyan
depending on whether its tile is light or dark, because one border colour cannot be seen on both.

**The artwork is derived, and traceable.** The reference is not in the repository or the APK.
`tools/board-art/generate_board_art.py` cuts the tiles and sprites out of the image attached to the
Issue, and [the tool's README](../../tools/board-art/README.md) says where the image comes from and how
to run it. The script refuses a source that is not the size the grid was measured for, so a different
image cannot quietly produce a board cut in the wrong places.

## Consequences

- The board and pieces are bitmaps at the reference's resolution. They are sharp at a phone's board
  size and soft if the board is made much larger; a vector chess set would be a different artwork, not
  this one.
- The binary drawables are the source of truth at runtime; the generator and its README are how they
  are changed. Editing a PNG by hand is possible but leaves that edit out of the record.
- The theme no longer follows the system's light/dark setting. The platform theme in both `values`
  and `values-night` is dark, `MainActivity` asks for light system-bar icons, the launcher wears the
  board's deep blue and the pre-Compose window the app's charcoal, so a light-mode phone does not
  flash white before the first Compose frame.
- Tests sit at the seam the artwork introduced: `BoardArtTest` requires twelve distinct sprites whose
  colour and kind match their piece and two distinct square tiles. The existing screen tests still name
  squares by their content descriptions and still assert that no glyph is text on the board, so a
  future piece set can change the pictures without changing what the owner can do.

## Amendment (2026-12-15): only White's six sprites are cut from the reference

The reference's Black pieces are a different set of shapes from its White ones, and the owner asked for
one set drawn two ways (Issue #51). [ADR-0020](./0020-the-pieces-are-one-set-of-shapes-inked-twice.md)
makes Black's six sprites White's six with every colour channel inverted, so the generator writes twelve
sprites from six cells of the reference plus that swap. The reference is still the source of the tiles and
of White's pieces; the decision above, that the app ships the artwork as images rather than drawing it, is
unchanged.
