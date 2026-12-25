<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-architecture`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-architecture`, and `git add` the result. -->

# Queue view: pm-mcp-core architecture, domains and build chain

## START HERE

**Resume anchor**: PLAN-AR-31 landed as #1230 (merge fba056c53, landings/PLAN-AR-31.md). NEXT ACTION: PLAN-AR-32 (WS-06, four deliverables: proof that every failure of a log is filed, for several failing Maven modules, npm and Python) is staged and handed to the operator with /land-spec on Fable; when the operator says it runs, transition its row to running; when it has landed, analyze it. No other plan is staged or running in this epic.
OPERATOR DECISIONS: open, asked twice before: accept the older minors in the sections Open and Recommended for acceptance of closing-register.md, without the five unchecked ones? Recommendation yes; it blocks only the close.
BEFORE THE CLOSE, on the operator's word: the five unchecked minors need a run or a search; then close.
**Phase**: orchestrating
**Archived**: 31 rows in queue/archive/, 31 files in plans/archive/ and 5 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-AR-32 (WS-06-recorded-red-leftovers)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-AR-32 | WS-06-recorded-red-leftovers | staged | doc/Traceability.adoc; doc/specification/job-runtime/03-parsers-and-gates.adoc; pm-core/doc/adr/core-build/017-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc; pm-core/doc/adr/core-discovery/006-the-discovery-job-output-is-parsed-once-and-recorded-with-its-outcome.adoc; pm-core/doc/developer/core-build.adoc; pm-core/doc/developer/core-discovery.adoc; pm-core/src/main/java/de/planmarshall/core/build/BuildToolLines.java; pm-core/src/main/java/de/planmarshall/core/build/DiagnosticCollector.java; pm-core/src/main/java/de/planmarshall/core/build/EslintOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/MavenOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/ParsedBuild.java; pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java; pm-core/src/main/java/de/planmarshall/core/build/TypeScriptOutputParser.java; pm-core/src/main/java/de/planmarshall/core/discovery/MavenDiscoveryOutputParser.java; pm-core/src/test/java/de/planmarshall/core/build/EslintOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/MavenOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/build/TypeScriptOutputParserTest.java; pm-core/src/test/java/de/planmarshall/core/discovery/MavenDiscoveryOutputParserTest.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildLogParsersTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java | runbook |
