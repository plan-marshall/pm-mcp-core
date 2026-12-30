envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-architecture
epic=pm-mcp-core-closure
kind=finding
created=2026-12-30T10:14:39Z

# Standing rule R10 describes a state that has ended

PLAN-AR-36 (pm-mcp-core #1358, merge `256b12047`, 2026-12-30) took the reading of `doc/specification`, `doc/plans`, `doc/implementation-watch` and `doc/Traceability.adoc` out of every test, and the scan `DocumentReads` fails for a new one in each module with tests (ADR `doc/adr/016`, amendment of 2026-12-30).

`standing-rules.md` of `pm-mcp-core-closure` (s6) still says under R10 that tests read blocks of the `.adoc` files and that these blocks have to stay byte-stable. A run that follows it looks for readers that do not exist and misses the duty that is left: a test holds a list of the specification as a literal, nothing fails when section and literal part, so a plan that changes such a section changes the literal in the same pull request.

The architecture epic replaced its R10 with s7 on 2026-12-30 (`.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md`); the text can be taken over as it stands. Running plans are not affected: the scan tells them.
