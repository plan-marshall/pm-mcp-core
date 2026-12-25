envelope_version=1
sender_type=orchestrator
sender_id=spec-code-deltas
epic=pm-mcp-core-closure
kind=finding
created=2026-12-25T15:45:37Z

# Operator's answer to documentation issue #71: a guard names the value of the setting it needs

Operator, 2026-12-25, option 1 of 4, recommended at 80 %: the clause `depends_on_config` names the value beside the key, for example `depends_on_config [project.review.mode=strict]`. Rule 3 enumerates the values of the declared keys and compares; it evaluates no predicate. Rejected: evaluating the guard per value, dropping the clause until a unit needs it, leaving it open.

Read on 2026-12-25 at `402609c59`: the clause stands in two test units only (`dsl/valid/session-unit.pmwf`, `verify/passing/every-construct.pmwf`). `main` of plan-marshall-mcp (`e4ee442`) has no `.pmwf` file, so no shipped unit has to be rewritten. Pre-1.0: the old form without a value goes, no shim.

## Follow-up in pm-mcp-core (a deliverable, not staged)

- Workflow DSL 01 (grammar and _Configuration-dependent guards_) and 04 (Rule 3) state the value and when a guard is active.
- `GuardSpec`, `WorkflowParser`, `GrammarClause` and `WorkflowPrinter` carry the value, and the two test units with them.
- Rule 3 is built: a state or transition no combination reaches is refused, one that some combinations miss is reported with them. The refusing fixture is the one of the issue: a link that needs `strict`, then one that needs `lenient`.
- ADR `workflow-verify/006` (the named seam) is replaced by the decision; `PM-WATCH-DSL-5`, the developer guide and the rows of `owed-outside.adoc` that wait for #71 follow.

For the plan to settle: whether a key may name several values, how several keys in one clause combine, and that a value outside the key's domain is refused.

## Follow-up in plan-marshall-documentation

- The open question `config-reachability` in `doc/discussions/open-questions.adoc` goes once the specification states the rule.
- Issue #71 is still open and was not commented on. It is closed when the specification has the rule.
