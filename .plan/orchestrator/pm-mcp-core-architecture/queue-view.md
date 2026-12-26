<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-architecture`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-architecture`, and `git add` the result. -->

# Queue view: pm-mcp-core architecture, domains and build chain

## START HERE

**Resume anchor**: PLAN-AR-33 is staged and is the next plan (WS-06, four deliverables: a run that broke off gives no evidence, and the shipped npm and Python gates give it). NEXT ACTION: the operator starts /land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-33-failure-evidence-of-the-shipped-npm-and-python-gates.md once this ledger is on main; when its landing message is in the inbox, analyze it, reconcile and land the ledger. With the running plans of the other epics it shares only doc/Traceability.adoc and doc/plans/owed-outside.adoc (main, 2026-12-26). PLAN-AR-32 is reconciled (#1247, landings/PLAN-AR-32.md).
OPERATOR DECISIONS: (1) open since 2026-12-26: what shows which modules a gate without tests examined (ESLint, TypeScript, ruff, mypy)? Options: the scope of the command, or leave it as it is, so their red is the plan's and a clean run is never stamped fresh. Lean: the scope of the command (60). It does not hold PLAN-AR-33; on a yes it is a deliverable of that plan before its start, or of the next one. (2) open, asked four times: accept the older minors in the sections Open and Recommended for acceptance of closing-register.md, without the five unchecked ones? Recommendation yes; it blocks only the close.
RUNNER: every next plan is handed over as /land-spec on Fable until further notice (operator, 2026-12-22); the ledger is landed before the hand-off.
BEFORE THE CLOSE, on the operator's word: the five unchecked minors need a run or a search; then close.
**Phase**: orchestrating
**Archived**: 32 rows in queue/archive/, 32 files in plans/archive/ and 5 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-AR-33 (WS-06-recorded-red-leftovers)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-AR-33 | WS-06-recorded-red-leftovers | staged | doc/Traceability.adoc; doc/plans/owed-outside.adoc; doc/specification/job-runtime/03-parsers-and-gates.adoc; pm-core/doc/adr/core-build/003-the-six-remaining-parsers-and-their-deliberate-changes.adoc; pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc; pm-core/doc/developer/core-build.adoc; pm-core/doc/developer/core-buildsystem.adoc; pm-core/src/main/java/de/planmarshall/core/build/JestFailureEvidence.java; pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/NpmTool.java; pm-core/src/main/java/de/planmarshall/core/build/PythonFailureEvidence.java; pm-core/src/main/resources/catalogues/build-systems.json; pm-core/src/test/java/de/planmarshall/core/build/JestFailureEvidenceTest.java; pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/PythonFailureEvidenceTest.java; pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordsParityTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java | runbook |
