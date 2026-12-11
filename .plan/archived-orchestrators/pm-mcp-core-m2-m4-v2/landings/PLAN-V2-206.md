# Landing Analysis: PLAN-V2-206 — The test infrastructure follows the project's rules, the artifact documents are true, the runtime limit constant can fail and the evidence is complete

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #710 (merge commit `9f26cdea6540b8c2c1ef60353a84e5ced856f0b7`, 2026-12-03)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-206-test-infrastructure-rules-and-evidence-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the stalled threshold can fail: a package-private seam `threshold(String)` and an isolated-loader test | shipped-as-specified | `StalledScopeDetector.java:60,65-75`; `StalledScopeDetectorTest.java:915-933` (`theSeamReadsTheResourceItIsGiven`, `theThresholdConstantFollowsTheLoadedResource`); `AlternateLimitsLoader` at `:1247-1300`. The only production file of the merge. |
| D2 — the three helpers `HostToolCalls`, `ProcessLiveness`, `JsonDocuments` follow the utility-class rule | shipped-as-specified | the three files carry `@UtilityClass`, the private constructor is gone, every signature kept; the leaf's scan finds 24 private-constructor classes at the head and 27 at the base |
| D3 — the LSP bound recorded (`LspClientTest`, ADR `runtime-lsp/002`) | shipped-as-specified (a record, not a change) | the `LspClientTest` diff is Javadoc only; the decision is the new ADR on top of PLAN-V2-219's 5 s bound |
| D4 — the artifact documents are true (README, generators `package-info`, ADR 012, `CLAUDE.md`) | shipped-as-specified | `RuntimeGenerators` has eleven public factories and README `:60-65` and `package-info.java:12-21` say eleven; `CLAUDE.md`, ADR 012 and the README carry the consumer's `cui-test-generator` sentence |
| D5 — evidence: coverage, integration, Sonar | not shown by reading (the runs); the Sonar number re-read | the run logs are claims; `sonar` pull-request read for #710: 0 open issues, 0 hotspots |

Files outside the spec's Expected Surface: five of the 15 (`doc/Traceability.adoc`, `doc/adr/README.adoc`, the two new ADRs, `runtime-start.adoc`) are explained by `CLAUDE.md`'s rule that a plan writes its ADRs, developer documentation and traceability.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, config-resolved on `orchestrator.analyze`), and the orchestrator re-read every point recorded below at its `file:line`. By reading: no build, no test run, no write.

- **Dispatch:** one read-only leaf per landing — reason: reading the merged code against the spec is the depth the dispatch rule exists for, and one landing's read does not share context with another's.
- **Verdict:** layer 1 findings (3 minor, 1 info); layer 2 findings (3 minor); layer 3 findings (minor only, no defect); run evidence not shown by reading.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The spec's hypothesis "the seam plus an alternate class loader makes a hard-coded `THRESHOLD` fail" is half right: the loader makes it fail, the seam is optional (ADR 025 says so) | checked | refutes | ADR `runtime-start/025`:40-44; `StalledScopeDetectorTest.java:923-933` (the loader test does not call `threshold(String)`) |
| L1-2 | The Standing Constraint "test counts per class as at 3ba79c4f" contradicts D1's "add a test" | checked | confirms | spec `:54` against `:23`; the diff adds two `@Test` methods to `StalledScopeDetectorTest` |
| L1-3 | D2 says the scan finds 26 private-constructor classes; the measured population is 27 at the base and 24 at the head | checked | confirms | spec `:29`; the leaf's scan of `pm-runtime/src/test` |
| L1-4 | `CLAUDE.md`'s Lombok allowance names `pm-workflow` and `pm-provider-sonar`, yet `pm-core` and `pm-runtime` use it | checked | confirms | `LimitProperties.java:17,30`; `StalledScopeDetector.java:22` |
| L1-5 | The Done-when conditions that are runs (mutation log id, ten `LspClientTest` runs, coverage, integration) cannot be settled by reading | not_shown_by_reading | none | spec `:42-50` |

**Layer 1 verdict:** findings — 4 (and one not shown by reading)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `StalledScopeDetector.java:60,73-75` | `theThresholdConstantFollowsTheLoadedResource` fails for a constant of 600 (`expected PT42S, was PT10M`) because the alternate loader defines both classes and answers the limits path with the alternate file | none | checked |
| D1 (seam Javadoc) | `StalledScopeDetector.java:66` calls the seam "the one production seam the threshold test needs" | the loader test never calls it; the seam is exercised only by `theSeamReadsTheResourceItIsGiven` | an unborne sentence | checked (refutes) |
| D2 | `HostToolCalls.java:22`, `ProcessLiveness`, `JsonDocuments` | none needed (a shape rule) | the lane accounts for ten of the 24 remaining private-constructor classes; fourteen (`LaunchFixtures`, `QuestionFixtures`, `PngFixtures`, `FixtureHarness`, `ProviderLeaseStores`, …) are not accounted for | checked; the fourteen not shown by reading |
| D3 | `LspClientTest.java:51` (Javadoc) | none (a record) | the lane says `close()` has two waits; it has three (`LspClient.java:242,248,252`) | checked (refutes the narrative) |
| D4 | README, `package-info`, ADR 012, `CLAUDE.md` | none | none | checked |
| Lane narrative | — | — | "the one declared exception to the no-production-change clause: `WorkflowValidator.java`" — the file is not in the merge's 15 files (`git show --stat 9f26cdea`) | checked (refutes) |

**Layer 2 verdict:** findings — 3

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `StalledScopeDetectorTest.java:1249` | a later static initializer in `StalledScopeDetector` that touches another package-private type of its package | `IllegalAccessError` across the two loaders; the test fails loudly (never falsely green) with an unreadable message; the hard-coded class names also fail to a silent "600 instead of 42" when a class is renamed | minor |
| L3-2 | `StalledScopeDetectorTest.java:917,926,877` | the contract literals `42` and the alternate resource path | no note says they are the contract of `alternate-limits.properties` (`CLAUDE.md` test-data rule) | minor |
| L3-3 | `StalledScopeDetectorTest.java` (1301 lines; 1218 at the parent) | the `junit-core` 400-line budget | the plan added 83 lines, 59 of them the nested loader that could be its own file | minor |
| L3-4 | `runtime-lsp/002` (the ADR) against `LspClient.java:242-252` | `close()` | the ADR states two waits; the third (after `destroy`) is unstated; the `die` half of `startFailures` cannot be told from a timeout by the test (`LspClient.java:135-138`) | minor |

**Layer 3 not shown by reading:** the ten consecutive green `LspClientTest` runs and the flake cause (a run); whether the pre-commit gate leaves the four files the lane names untouched at the head (a run).

**Layer 3 verdict:** findings — 4 (all minor, no defect that changes behaviour)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | a class that holds only static methods is a `@UtilityClass` | conforms for the three helpers; 14 others unread | the three files |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | `StalledScopeDetectorTest.java:920,932` (46 and 43) |
| CLAUDE.md § Code Standards | a literal stays only where it is the contract and the test says so | deviates | `StalledScopeDetectorTest.java:917,926` |
| junit-core | split a test class by behaviour cluster above 400 lines | deviates | 1301 lines |
| CLAUDE.md § Code Standards | no generic `Exception` in production code; `@NullMarked`; Javadoc on public types | conforms | the production diff is one static method |
| CLAUDE.md § Dependencies | no dependency or plugin added | conforms | no pom in the diff |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; recorded as unobserved, not zero).
- Duration: the lane's run began 2026-12-02 and merged 2026-12-03 (full builds 1000 to 1700 s on this host, queued waits of minutes).
- Anomalies: CodeRabbit refused twice on rate limit and reviewed after an escalation (`@coderabbitai full review`); the lane ran its builds before the `build-routing` check (an ordering slip it records, no effect); the lane's commit message `22840ea6` calls a line split an import-order rewrite (imprecise, the diff is not).

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `46c119d3`, one minor finding fixed in `b467c4db` with its thread resolved; `sourcery` optional, no finding. Re-read at 2026-12-03: `runbook_lane review-gate --pr-number 710` answers `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, equal to the landing's three numbers; `review_body_findings_handled` (0) is not re-verified (the progress file was not read).
- CI/merge: merged through the merge queue as `9f26cdea`; `pr view` reports `state: merged`.
- Sonar: the landing's `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=710` (issues 0, hotspots 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-V2-206 --status shipped`
- [x] row `pr` stamped (`710`), row `landing` stamped (`landings/PLAN-V2-206.md`), row `plan_marshall_plan_id` stamped (`v2-206-test-infrastructure-rules-and-evidence`)
- [x] epic.md narrative reconciled (queue annotation, Open Defects entry, decision)
- [x] the lane's incomplete facts (`total_tokens`, `plugin_version`) recorded against the standing recurrence
- [x] the minor findings staged as PLAN-V2-249 (the leftovers' standing rule)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- The layer-3 and layer-2 minors and the CLAUDE.md Lombok sentence: PLAN-V2-249 (one ask at refine: the Lombok sentence).
- The lane's counts the diff does not bear out (two waits, the `WorkflowValidator` exception, 26 classes, 1297 lines): stated in PLAN-V2-249's landing-message clause.
