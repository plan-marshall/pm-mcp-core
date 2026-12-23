<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-architecture`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-architecture`, and `git add` the result. -->

# Queue view: pm-mcp-core architecture, domains and build chain

## START HERE

**Resume anchor**: 2026-12-23 (after staging PLAN-AR-29): shipped and archived: AR-01 to AR-28 (landings/, merge SHAs in landings/merge-sha-map.md where the history was rewritten). RUNNING: none. STAGED: PLAN-AR-29 (WS-06, runner land-spec on Fable, three deliverables), meant to be the last plan of the epic. EMITTED: PLAN-AR-29 at b8ee2c904 (2026-12-23, ledger landed with #1190), not yet confirmed as started. NEXT: (a) the operator starts it with /land-spec on Fable and says so, then the row goes to running; (b) analyze its landing; (c) after its landing prepare the close: disposition the minors still kept in the 28 landing records in closing-register.md (its Open section), cleanup and condense (epic.md is over the size warning), then close on the operator's word. The package domain-extensions-and-architecture is still open in doc/plans/README.adoc on work owed to plan-marshall-mcp alone, which the vision admits as blocked on a named outside dependency; build-parsers-and-gate-honesty is done.

OPERATOR DECISIONS: none open. Settled 2026-12-23: of the 13 open layer-3 minors three go into PLAN-AR-29 and ten are accepted in closing-register.md. Settled 2026-12-22: every next plan runs with /land-spec on Fable until further notice. Settled 2026-12-21: total_tokens, model, effort and plugin_version of a landing are of no concern for this epic.
**Phase**: orchestrating
**Archived**: 28 rows in queue/archive/, 28 files in plans/archive/ and 5 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-AR-29 (WS-06-recorded-red-leftovers)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-AR-29 | WS-06-recorded-red-leftovers | staged | doc/Traceability.adoc; doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc; doc/specification/job-runtime/03-parsers-and-gates.adoc; pm-core/doc/adr/core-build/024-the-fail-closed-verdict-reports-no-debt-and-the-red-needs-a-measured-cause.adoc; pm-core/doc/developer/core-build.adoc; pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java; pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java; pm-runtime/doc/adr/runtime-job/033-the-change-ledger-rows-are-read-inside-the-append-transaction.adoc; pm-runtime/doc/developer/runtime-job.adoc; pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/SubprocessJobRunnerTest.java | runbook |
