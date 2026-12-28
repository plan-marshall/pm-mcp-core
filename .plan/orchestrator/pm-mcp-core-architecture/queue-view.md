<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-architecture`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-architecture`, and `git add` the result. -->

# Queue view: pm-mcp-core architecture, domains and build chain

## START HERE

**Resume anchor**: PLAN-AR-35 is running since 2026-12-28 (operator's word), on /land-spec. NEXT ACTION: on its landing, analyze it. That run also makes a pull request of its own that puts the verb `prepare` into the code, because main fails a test since #1328 (Open Defects); the wider cause, tests that read the specification while the docs-only skip is on, waits to be staged. The second slot is free and nothing else is staged.
UNREAD ON MAIN: #1329 put the message t3-code-ingestion-2026-12-28-001.md into the inbox of this epic; the ledger worktree does not have it until the next land and resync, so the derived inbox count is one short. It reports a defect (no Python project can be built with the shipped pyproject templates; package worktree-build-and-wait-gaps, first task) and asks for a plan. Drain it with analyze and stage that plan; it does not conflict with PLAN-AR-35, which leaves build-systems.json alone.
OPERATOR DECISIONS: (1) accept the points under Open in closing-register.md (recommended). (2) A plan that touches two build systems gets no passing gate (Open Defects): a plan of its own before the adapter of plan-marshall-mcp is built (recommended), or accept it as a limit.
RUNNER: every next plan is handed over as /land-spec on Fable until further notice (operator, 2026-12-22); the ledger is landed before the hand-off.
BEFORE THE CLOSE: PLAN-AR-35 landed, the message above drained and its plan decided, both decisions; then close on the operator's word.
**Phase**: orchestrating
**Archived**: 34 rows in queue/archive/, 34 files in plans/archive/ and 5 charters in workstreams/archive/
**Running**:
- PLAN-AR-35 (WS-06-recorded-red-leftovers)
**Queue** (staged, in order):
- (empty)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-AR-35 | WS-06-recorded-red-leftovers | running | doc/Traceability.adoc; doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc; doc/plans/owed-outside.adoc; doc/specification/job-runtime/03-parsers-and-gates.adoc; pm-core/doc/adr/core-build/003-the-six-remaining-parsers-and-their-deliberate-changes.adoc; pm-core/doc/adr/core-build/019-the-examined-population-and-the-artifact-pattern-table.adoc; pm-core/doc/adr/core-discovery/014-a-file-rule-is-answered-by-the-crawl-and-stays-out-of-the-record.adoc; pm-core/doc/developer/core-build.adoc; pm-core/doc/developer/core-buildsystem.adoc; pm-core/doc/developer/core-domain.adoc; pm-core/src/main/java/de/planmarshall/core/build/EslintOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java; pm-core/src/main/java/de/planmarshall/core/build/JestFailureEvidence.java; pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/NpmScriptFailure.java; pm-core/src/main/java/de/planmarshall/core/build/NpmTool.java; pm-core/src/main/java/de/planmarshall/core/build/TypeScriptOutputParser.java; pm-core/src/test/java/de/planmarshall/core/build/EslintOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/FootprintLabelsTest.java; pm-core/src/test/java/de/planmarshall/core/build/JestFailureEvidenceTest.java; pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/TypeScriptOutputParserTest.java; pm-runtime/doc/developer/runtime-job.adoc; pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildOutputParser.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildOutputParserTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java | runbook |
