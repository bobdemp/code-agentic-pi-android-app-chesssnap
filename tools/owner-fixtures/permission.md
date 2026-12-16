# The owner's permission for the twenty-eight photographs (#65)

The owner's own boards, photographed by the owner and supplied to this repository in issue #65. The
copyright in the photographs is the owner's: this is not a third party's licence, and there is no one
else's consent to obtain. What this file records is the owner's word on what the photographs may be used
for, because the fixture set is only worth measuring against if a reader can say — years later, in a
rebuild of the corpus, at the point a weight ships (#68) — what each board was supplied under.

## What the owner allows

> The owner took these twenty-eight photographs of their own board, and supplied them to this repository
> in issue #65. They may be kept here and measured as the bar. The twenty held out are never trained on;
> and only if the bar is missed, training on the further forty photographs the owner supplies for that
> purpose.

## How it reached the record

- **Supplied by:** the owner, who took the photographs.
- **Supplied via:** issue #65, committed in `my_example_pics/`.
- **Given:** 2026-12-16, in the Session that staged the twenty
  ([`held-out.json`](held-out.json)). The owner's instruction was that the line be written in their name
  and cited to issue #65, rather than a document they typed separately; this file is the record it was
  written to, and the sentence above is the permission the fixture entries quote.
- **Recorded by:** us, at the owner's instruction, and nothing here goes beyond it.

## What it means in the code

- The twenty held out are `measurement-only`: measured as the bar, never trained on. The corpus builder
  drops every board that is not `permitted` with its written permission recorded, by its bytes, so a
  measurement-only board cannot become training data by accident
  ([ADR-0018](../../app/docs/adr/0018-the-owners-own-boards-are-a-traceable-fixture-set.md)).
- Training is permitted for one set only: the further forty photographs supplied if the bar is missed
  (issue #65's last criterion). Those are trained on, and these twenty are not.
- Nothing else may be trained on under this file, and no photograph outside `my_example_pics/` is covered
  by it.
