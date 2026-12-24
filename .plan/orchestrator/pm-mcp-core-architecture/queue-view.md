<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-architecture`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-architecture`, and `git add` the result. -->

# Queue view: pm-mcp-core architecture, domains and build chain

## START HERE

**Resume anchor**: 2026-12-24 (PLAN-AR-30 running): shipped and archived: AR-01 to AR-29 (landings/, merge SHAs in landings/merge-sha-map.md where the history was rewritten). RUNNING: PLAN-AR-30 on the operator's word of 2026-12-24 (WS-06, runner land-spec on Fable, four deliverables): a failure that is already on the base is recognised although the run time and the test counts differ. Emitted at c72d04929. STAGED: none. NEXT: (a) analyze its landing; (b) then prepare the close: disposition the Open section of closing-register.md and the minors still kept in the landing records, then close on the operator's word. The package domain-extensions-and-architecture is still open in doc/plans/README.adoc on work owed to plan-marshall-mcp alone, which the vision admits as blocked on a named outside dependency; build-parsers-and-gate-honesty is done.

OPERATOR DECISIONS: none open. Decided by the orchestrator 2026-12-24 (confidence 80): the design of PLAN-AR-30, see epic.md Decisions. Settled 2026-12-23: of the 13 open layer-3 minors three went into PLAN-AR-29 and ten are accepted in closing-register.md. Settled 2026-12-22: every next plan runs with /land-spec on Fable until further notice. Settled 2026-12-21: total_tokens, model, effort and plugin_version of a landing are of no concern for this epic.
**Phase**: orchestrating
**Archived**: 29 rows in queue/archive/, 29 files in plans/archive/ and 5 charters in workstreams/archive/
**Running**:
- PLAN-AR-30 (WS-06-recorded-red-leftovers)
**Queue** (staged, in order):
- (empty)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-AR-30 | WS-06-recorded-red-leftovers | running | doc/Traceability.adoc; doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc; doc/specification/job-runtime/03-parsers-and-gates.adoc; pm-core/doc/adr/core-build/016-the-failure-fingerprint-normalises-the-message-once.adoc; pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc; pm-core/doc/adr/core-build/024-the-fail-closed-verdict-reports-no-debt-and-the-red-needs-a-measured-cause.adoc; pm-core/doc/developer/core-build.adoc; pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java; pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdictEngine.java; pm-core/src/main/java/de/planmarshall/core/build/FailureFingerprint.java; pm-core/src/main/java/de/planmarshall/core/build/TestCountSummaries.java; pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json; pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java; pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictEngineTest.java; pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictMatchTest.java; pm-core/src/test/java/de/planmarshall/core/build/FailureEnvelopeFingerprintParityTest.java; pm-core/src/test/java/de/planmarshall/core/build/FailureFingerprintTest.java; pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java; pm-runtime/doc/developer/runtime-job.adoc; pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java; pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java | runbook |
