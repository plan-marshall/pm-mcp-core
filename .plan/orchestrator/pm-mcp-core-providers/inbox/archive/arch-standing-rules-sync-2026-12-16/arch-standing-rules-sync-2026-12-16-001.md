envelope_version=1
sender_type=orchestrator
sender_id=arch-standing-rules-sync-2026-12-16
epic=pm-mcp-core-providers
kind=finding
created=2026-12-16T16:22:13Z

# The providers copy of `standing-rules.md` is at revision s3; the rules of the architecture epic are at s4

## Where it comes from

Found while reading the epic `pm-mcp-core-architecture` on 2026-12-16 (its resume anchor carries it as open). The header of `standing-rules.md` says the three copies, one in each epic tree, are identical and are changed together. They are not:

- `pm-mcp-core-architecture/standing-rules.md`: revision **s4** (2026-12-14).
- `pm-mcp-core-providers/standing-rules.md` (this epic): revision **s3** (2026-12-13).
- `pm-mcp-core-closure/standing-rules.md`: revision **s2** (2026-12-11); the same finding goes to that epic.

## What differs in this epic's copy

Measured by `diff` against the architecture copy (7 differing lines):

1. The header line (revision).
2. R22 point 3e: this copy says a design decision is asked at the plan's outline, with the item already placed in the plan. The s4 text (2026-12-14, operator: "use handle-open as mechanism for the design questions") says it is carried in the `OPERATOR DECISIONS` block of the resume anchor and walked by `handle-open` before the plan is emitted.
3. The revision log: the s3 line here is dated 2026-12-14 and says the point was amended "in the providers tree to match the architecture tree"; the architecture copy dates s3 2026-12-13 and has the s4 line.

## Recommended actions

1. Bring this epic's copy to the architecture copy's content (the one at s4). Take it as the source, not a hand merge, so the three copies are identical again. Keep a line in the log saying the providers tree took s4.
2. This is a small process-wording sync of one ledger file and needs no plan of its own: do it in a direct ledger change by this epic's orchestrator. No plan of the product may write below `.plan/orchestrator/`.
3. A plan of this epic already running keeps the revision it read; the analysis names any rule that changed since.
