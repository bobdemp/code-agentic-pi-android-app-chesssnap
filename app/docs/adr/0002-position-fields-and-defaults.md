# Recognised fields are few, declared fields default to empty, illegal positions warn but never block

A photograph shows piece placement and nothing else. Castling rights, the en passant target and the move counters cannot be read from it, and guessing them would produce a FEN that silently claims more than we know.

So the Recogniser reads placement only. Side to move, castling rights, en passant target, halfmove clock and fullmove number are **declared** by the owner, defaulting to `w - - 0 1` — a Position that is always valid FEN, and honest about what it does not know.

An Illegal Position (two kings of one colour, nine pawns, the side not to move in check) is **warned about and still exportable**: a Correction passes through illegal states constantly, so refusing to hold one would make the editor unusable. Validation is advisory text, never a gate on Export.

## Consequences

- Orientation cannot be read either, so it is proposed (White at the bottom of the picture, flipped silently when the placement is illegal in that orientation) and always changeable.
- The empty FEN values are what tools see by default, so the editor must make declaring them obvious rather than hidden.
