envelope_version=1
sender_type=orchestrator
sender_id=arch-standing-rules-sync-2026-12-16
epic=pm-mcp-core-closure
kind=finding
created=2026-12-16T16:22:12Z

# The closure copy of `standing-rules.md` is at revision s2; the rules of the architecture epic are at s4

## Where it comes from

Found while reading the epic `pm-mcp-core-architecture` on 2026-12-16 (its resume anchor carries it as open). The header of `standing-rules.md` says the three copies, one in each epic tree, are identical and are changed together. They are not:

- `pm-mcp-core-architecture/standing-rules.md`: revision **s4** (2026-12-14).
- `pm-mcp-core-providers/standing-rules.md`: revision **s3** (2026-12-13); lacks the s4 wording of point 3e.
- `pm-mcp-core-closure/standing-rules.md` (this epic): revision **s2** (2026-12-11); lacks both amendments.

## What differs in this epic's copy

Measured by `diff` against the architecture copy (12 differing lines):

1. The header line (revision).
2. R22 point 3: this copy still says a plan holds at most five deliverables and that residue is appended to an open staged plan; the s3 text (operator, 2026-12-13) says a leftover goes to an existing STAGED plan on a similar location, which may then hold eight deliverables, otherwise to ONE specialised leftover plan that keeps filling, never one plan per finding, added with `corpus append-deliverable` and re-checked with `corpus cross-check`; only a staged plan is extended. Sub-points 3a to 3d and the reason (the review bot's limit is plans per hour) are missing.
3. R22 point 3e (s4, 2026-12-14, operator: "use handle-open as mechanism for the design questions"): a design question is carried in the `OPERATOR DECISIONS` block of the resume anchor and walked by `handle-open` before the plan is emitted, not asked at the plan's outline.
4. The revision log lacks the lines s3 and s4.

## Recommended actions

1. Bring this epic's copy to the architecture copy's content (it is the one at s4). Take the architecture copy as the source, not a hand merge. The three copies stay identical afterwards.
2. This is a small process-wording sync of one ledger file. It needs no plan of its own: do it in a direct ledger change by this epic's orchestrator, or, if you prefer a plan, add it to a staged plan of this epic that already works on the process documents. It is not code and no plan of the product may write below `.plan/orchestrator/`.
3. A plan of this epic already running keeps the revision it read; the analysis names any rule that changed since (the file's own rule).
4. The same message goes to `pm-mcp-core-providers` (s3 to s4).
