envelope_version=1
sender_type=orchestrator
sender_id=closure-standing-rules-s5-2026-12-17
epic=pm-mcp-core-architecture
kind=finding
created=2026-12-17T06:20:09Z

# Standing rules s5: R20 loses its generic-catch clause

On 2026-12-17 the operator removed the rule "never catch or throw generic Exception/RuntimeException/Throwable in production code" from the repository's CLAUDE.md ("Remove this rule from CLAUDE.md because of it being redundant"), and staged an audit of the 18 class (c) sites of ADR 035 (PLAN-CL-52 deliverable 5 of the closure epic).

The closure epic's standing rules went to revision s5: R20's last bullet no longer says "no catch or throw of `Exception`, `RuntimeException` or `Throwable` (a last-resort handler that the spec names carries a `@SuppressWarnings` with its reason)".

## Recommended action

Your copy of `standing-rules.md` (revision s3 or s4) still carries that clause in R20's last bullet, against the repository's CLAUDE.md. Amend it to s5 the same way: drop the clause, add the log line `s5, 2026-12-17`. Nothing else in the three copies differs on this point.
