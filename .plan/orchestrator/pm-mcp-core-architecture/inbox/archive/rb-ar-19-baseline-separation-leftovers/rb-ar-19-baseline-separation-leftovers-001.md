envelope_version=1
sender_type=plan
sender_id=rb-ar-19-baseline-separation-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-19T02:33:05Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-19-baseline-separation-leftovers
epic=pm-mcp-core-architecture
pr=#1080
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing: PLAN-AR-19 (rb-ar-19-baseline-separation-leftovers)

PR #1080 merged through the merge queue at `f3d600dccf532652c9240008149d0c73230e76ae` (merge head `9bcbca1b4243413e21ed28ec09f16b139af4a0fc`). The worktree `.plan/local/worktrees/ar-19-baseline-separation-leftovers` was clean and removed, local and remote refs `fix/ar-19-baseline-separation-leftovers` were pruned, and `main` was switched and pulled to `f3d600dcc`.

Standing rules read: revision **s5 (2026-12-18)**; rules **R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R19, R20, R23, R24**.

## 1. Deliverables

All 25 Done-when clauses are met; the full per-clause test evidence is in the PR body's Test evidence section and the progress file. Per-head targeted `module-tests` runs were executed on every pushed head (`73a7a3914`, `307770634`, `e61695612` etc. as recorded in the progress file); test compilation ran inside those `module-tests`/`verify` invocations. Final head `9bcbca1b4` passed full `verify` locally (20,473 tests, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-19-020043.log`) and CI run `50426062521` (build on JDK 25 and 27, integration tests, SonarCloud).

- **D1** — met, all four clauses:
  - D1(a): `BaselineWorktreePlanTest` (unreadable merge base through the port and matched control); order `test-first`; failing run `994f55b7e`, `maven-2026-12-18-173839.log`; commit `73a7a3914`.
  - D1(b): `BaselineWorktreePlanTest` (`removeRemoves`, `oldTreeUnderAnotherPath`, `observeAbsent`); order `test-first`; failing run `994f55b7e`, `maven-2026-12-18-173839.log`; commit `73a7a3914`.
  - D1(c): `BaselineWorktreePlanTest` (`dirtyingBaseIsReported`, `dirtyingRunWithFallback`, `foreignResultIsNotProof`); order `test-first`; failing run `994f55b7e`, `maven-2026-12-18-173839.log`; commit `73a7a3914`.
  - D1(d): `BaselineWorktreePlanTest` (`treeBelongsToExactPlanId`); order `test-first`; failing run `994f55b7e`, `maven-2026-12-18-173839.log`; commit `73a7a3914`.
- **D2** — met, all four clauses:
  - D2(a): `ChangeLedgerRowStepTest.warningsOnlyBaselineWritesFailedRow`, `BaselineRedRowTest.warningsOnlyBaselineWritesNoRow`; order `test-first`; failing run `73a7a3914`, `pm-runtime/maven-2026-12-18-175754.log`; commit `307770634`.
  - D2(b): `FreshnessGateTest.missingFootprintEntryRequiresWholeTree`, `newerModuleScopedSuccessDoesNotFallBackToOlderWholeTree`; order `test-first`; failing run `73a7a3914`, `pm-core/maven-2026-12-18-175705.log`; commit `307770634`.
  - D2(c): `BaselineVerdictEngineTest.failClosedKeepsUnchangedCoverageAsDebt`, `ChangeLedgerRowStepTest.debtOnlyRedStampsBaselineRedRow`, `BaselineRedRowTest.coverageDebtOnlyRedWritesScopedRow`, and review follow-up `BaselineRedRowTest.failClosedDebtOnlyRedStampsRow`; order `test-first`; failing run `73a7a3914`, `pm-core/maven-2026-12-18-175705.log`; commit `307770634` (review follow-up `7df43542e`).
  - D2(d): `ChangeLedgerRowStepTest.debtOnlyRedStampsBaselineRedRow`, `baselineRedAlreadyStampedIsSuppressed`, `moduleScopedRedAlreadyStampedIsSuppressed`; order `test-first`; failing run `73a7a3914`, `pm-core/maven-2026-12-18-175705.log`; commit `307770634`.
- **D3** — met, all five clauses:
  - D3(a): `DiagnosticPathsTest.filelessMessageRootsRelativise`, `rootPrefixSiblingInMessageKept`; order `test-first`; failing run `307770634`, `pm-core/maven-2026-12-18-181643.log`; commit `e61695612`.
  - D3(b): `ChangeLedgerRowStepTest.outsideRootDiagnosticIsCountedInGateFacts`, `insideRootDiagnosticCountsZero`; order `test-first`; failing run `307770634`, `pm-runtime/maven-2026-12-18-181723.log`; commit `e61695612`.
  - D3(c): `DiagnosticPathsTest.pathWithNulIsKeptVerbatim`, `ChangeLedgerRowStepTest.nulPathDiagnosticStillRecordsFailedRow`; order `test-first`; failing run `307770634`, `pm-runtime/maven-2026-12-18-181723.log`; commit `e61695612`.
  - D3(d): documentation only in `pm-core/doc/developer/core-build.adoc`; order `none`; commit `e61695612`.
  - D3(e): `FootprintLabelsTest.discoveryKeepsModuleDirectoryAsModulePath`, `ChangeLedgerRowStepTest.sideStateDropsBuildOutputPerModuleFamily` (Maven, Gradle, Jest, pytest), `moduleOutsideFootprintBuildOutputIsSideState`; order `test-first`; failing run `307770634`, `pm-runtime/maven-2026-12-18-181723.log`; commit `e61695612`.
- **D4** — met, all five clauses:
  - D4(a): documentation in `doc/plans/owed-outside.adoc` and `pm-runtime/doc/developer/runtime-job.adoc`; order `none`; commit `89da99f9d`.
  - D4(b): existing seam tests `ChangeLedgerRowStepTest` through `JobSettlement.of(store, lock, Map.of(CHANGE_LEDGER_ROW, step))` red and green; order `none` (test existed at head); commit `89da99f9d`.
  - D4(c): `ChangeLedgerRowStepTest.concurrentSettlementsStampOnce`, `unreadableLedgerTailIsReported`, `redRunWithUnreadableLedgerTailRecordsFailedRow`; order `test-first`; failing run `e61695612`, `pm-runtime/maven-2026-12-18-182442.log`; commit `89da99f9d`.
  - D4(d): `ChangeLedgerRowStepTest.adapterFaultIsReported`, `internalFaultRecordsFailedRow`, `lockManagerFaultOnAppendRecordsFailedRow`; order `test-first`; failing run `e61695612`, `pm-runtime/maven-2026-12-18-182442.log`; commit `89da99f9d`.
  - D4(e): `JobSettlementTest.earlierFailureReportsSkippedSteps`; order `test-first`; failing run `e61695612`, `pm-runtime/maven-2026-12-18-182442.log`; commit `89da99f9d`.
- **D5** — met, all seven clauses:
  - D5(a): `AdrLinkTargetsTest.everyAdrLinkResolves`; order `test-first`; failing run `89da99f9d`, `pm-core/maven-2026-12-18-184755.log`; commit `87661f181`.
  - D5(b): documentation in `doc/plans/README.adoc` and `doc/implementation-watch/job-runtime.adoc` pointing at `doc/plans/owed-outside.adoc` rows; order `none`; commit `87661f181`.
  - D5(c): `ChangeLedgerTest.modulesRefusedOnOtherKinds`, `blankAndDuplicateModulesRefused`, `ChangeLedgerSchemaParityTest.modulesScopeMatchesSchema`, `headAndDiffDigestPatternsMatchTheContract`; order `test-first`; failing run `89da99f9d`, `pm-core/maven-2026-12-18-183616.log`; commit `87661f181`.
  - D5(d): `GradleOutputParserTest.skippedTestInNestedProjectKeepsFullPath`, fixture `TestScopeDivergenceTest` updated; order `test-first`; failing run `89da99f9d`, `pm-core/maven-2026-12-18-183616.log`; commit `87661f181`.
  - D5(e): `UncoveredChangesTest.readmeAndDocsReadmeStayAmbiguous`, `ChangeLedgerRowStepTest.unclaimedChangedFileIsDegraded`, and review follow-up `unclaimedDocumentationNeedsNoCoverage`; order `test-first`; failing run `89da99f9d`, `pm-core/maven-2026-12-18-183616.log`; commit `87661f181` (review follow-up `7df43542e`).
  - D5(f): `BuildLogParsersTest.parserRecognisesTestCountSummary` (Maven, Gradle, npm, pytest; review follow-up `TestCountSummariesTest`), `ChangeLedgerRowStepTest.lintOnlyLogDoesNotSatisfyModuleTestsGate`; order `test-first`; failing run `89da99f9d`, `pm-runtime/maven-2026-12-18-182442.log`; commit `87661f181` (review follow-up `7df43542e`, `d7fffdb56`, `ec628a595`, `9ee20b286`).
  - D5(g): documentation in `pm-runtime/doc/developer/runtime-job.adoc`; order `none`; commit `87661f181`.

## 2. Personas and skills

- **Deliverable 1** — persona `implementer`; skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- **Deliverable 2** — persona `implementer`; skills: the six above plus `pm-documents:ref-asciidoc`.
- **Deliverable 3** — persona `implementer`; skills: `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc`.
- **Deliverable 4** — persona `implementer`; skills: six Java/CUI skills plus `pm-documents:ref-asciidoc`.
- **Deliverable 5** — persona `implementer`; skills: six Java/CUI skills plus `pm-documents:ref-asciidoc`.
- Skills loaded at setup: `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc`. Skills added beyond the spec: none.

## 3. Hypotheses

- OBSERVED at base `79a69ce83`: `BaselineWorktrees.observe` passes `port.mergeBaseAt(path)` to an `Observation` constructor that throws for a present tree with a null/blank merge base (`BaselineWorktreePlan.java:99-103`, `BaselineWorktrees.java:101-108`) — **corroborated**.
- OBSERVED at base `79a69ce83`: `FreshnessGate.covers` returns `true` when `explicitScope` is false (`FreshnessGate.java:278-281`) — **corroborated**.
- OBSERVED at base `79a69ce83`: `ChangeLedgerRowStep` has no production caller and its `baseline_red` branch requires no error-severity explanation (`ChangeLedgerRowStep.java:356-377`) — **corroborated**.
- HYPOTHESIS: a parser can yield `FAILED` with warnings-only diagnostics while the real error is unparsed — **confirmed** by `ChangeLedgerRowStepTest.warningsOnlyBaselineWritesFailedRow` failing at `73a7a3914` (it stamped a `baseline_red` row for a warnings-only baseline); base code was `ChangeLedgerRowStep.java:356-377`.
- HYPOTHESIS: the real `ModuleInput.modulePath` of Gradle discovery is a coordinate (`:a:b`) — **refuted** at `FootprintLabels.fromDiscovery`: `module.path()` is the repository-relative directory and the coordinate is the label source; `FootprintLabelsTest.discoveryKeepsModuleDirectoryAsModulePath` pins it.

## 4. Findings

- **Self-review** — no open self-review findings remained before the PR; the review rounds below handled all review and CI findings.
- **CodeRabbit review 1 on `71debb432`** — 9 inline findings handled in `871a2f21f`, all 9 threads replied and resolved: debt-only proof qualification (`PRRT_kwDOVBd2NM7GWGVD`), shared test-count summary contract (`...GWGVI`), unreadable old tree identity via `Port.existingTree` (`...GWGVK`), root-only message dot (`...GWGVR`), path token boundary (`...GWGVS`), baseline_red missing-scope reason `MISSING_MODULE_BUILD` (`...GWGVX`), recovery-promise qualification in ADR 030/033 (`...GWGVa`), interrupted outcome on refused-ledger path (`...GWGVc`), duplicate suppression with refused ledger tail (`...GWGVg`).
- **Sonar on `871a2f21f`** — new issues (S2637 `BaselineWorktreePlan`, S1192 x2 and unused import `ChangeLedgerRowStep`, S5778 `ChangeLedgerTest` pre-existing) handled; new ones fixed in `ab66a9fad`; read at `ab66a9fad` confirmed 0.
- **CodeRabbit review 2 on `cb499c2b1`** — 7 inline findings handled in `7df43542e` and resolved: `baseline_debt_only` provenance in `ChangeLedgerRecord`/schema/tests/docs (`PRRT_kwDOVBd2NM7GXWwo`), complete root token including exact root and closing delimiter (`...XWws`), dot segments escaping root stay absolute (`...XWwx`), strict pytest summary classification (`...XWw3`), lock-release fault after `baseline_red` commit leaves proof authoritative (`...XWw6`), unclaimed non-source needs no coverage entry (`...XWxH`), recovery reports refused ledger line (`...XWxM`).
- **CI run `50413081744` on `7df43542e`** — `ConfigFileKindPinTest` failed because the change-ledger schema pin was not updated; pin digest and ADR 022 note fixed in `06e6a2309`.
- **CI run `50414243062` on `06e6a2309`** — `pm-runtime` `AssertionMessageScanTest` found one too-short assertion message; fixed in `8cbe3428b`.
- **Sonar on `8cbe3428b`** — new issue S8786 (backtracking pytest regex) fixed in `d7fffdb56` by a deterministic parser.
- **CodeRabbit review 3 on `d7fffdb56`** — 6 inline findings handled in `ec628a595` and `9ee20b286`, all replied and resolved: unclaimed non-source exceptions documented (`PRRT_kwDOVBd2NM7GY9Kq`), Gradle skipped-test full-path description corrected (`...GY9Kw`), proof-backed row claim separated from unchanged-module debt (`...GY9K1`), quoted paths with spaces normalised as one token (`...GY9K9`), `file:` URI local paths relativised (`...GY9LA`), parenthesized pytest duration accepted (`...GY9LD`).
- **Sonar on `d7fffdb56`** — new S3776 on `TestCountSummaries` fixed by the refactor in `ec628a595`.
- **CI run `50421900660` on `ec628a595`** — Sonar quality gate failed only because new-code coverage was 79.3% (< 80) with 0 open issues; `TestCountSummariesTest` and `DiagnosticPathsTest` branch tests added in `9ee20b286`, then CI run `50423975426` and merge-head CI run `50426062521` passed.
- **Flaky/timeout events** — CI run `50405493142` had host-induced test timeouts and passed on rerun; local `verify` timeouts on earlier heads were retried (`71debb432`); final verify on merge head passed with 2400s timeout (`maven-2026-12-19-020043.log`, 20,473 tests). No CodeRabbit/Sonar finding left open; all 22 inline threads replied to with a fix commit and resolved; final review-gate body findings: 0 total / 0 handled / 0 unresolved.
- **Sourcery (optional)** — triggered 20:36:31Z, refused the 150,000-character diff limit; not required and not blocking.

## 5. Reviewers

- **CodeRabbit (required; `quota_limited=true`, `review_complete_after_handling=true`)** — first trigger 20:35:47Z on `74557805c` refused on quota (next allowed trigger 22:05:17Z); waited 90 minutes, re-triggered 22:08:19Z on `71debb432`; reviewed `71debb432` (9 findings), `cb499c2b1` (7), `d7fffdb56` (6); every finding fixed and every thread resolved. A qualifying review is on record and the reviewer is marked `review_complete_after_handling`, so no re-trigger was required for later heads. Current/merge head was `9bcbca1b4`; final `review-gate --required-reviewer coderabbit` on that head returned `merge_allowed: true`, `all_handled`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`.
- **Sourcery (optional)** — refused 20:36:31Z (150k diff characters); no qualifying review, optional and not blocking.

## 6. Operator questions

- None asked. No free-text operator messages.

## 7. Rule check

- guard: none on this harness (unenforced); no guard refusal exists to record.
- Standing rules: revision s5 (2026-12-18); R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R19, R20, R23, R24 kept.
- Spec read: `spec_source: ledger_worktree`, `spec_differ: absent`. Executor skew: `match` (executor `0.1.2266`, lane `0.1.2266`).
- No rule deviation observed. Shell was used for git/maven/ci orchestration and log/Sonar inspection (`tail`, `grep`, `shasum`, `curl`); source edits used Edit/Write in the worktree. All temporary artifacts stayed under `.plan/temp/` or `.plan/local/`. Local verify processes on superseded heads were terminated when the head moved or a fix was pushed; the final verify on `9bcbca1b4` succeeded.

## 8. Build server

- Setup preflight: **disabled** — project not registered, build server disabled (no daemon probe).
- Mechanism: every build in this run used `in_process_fallback`; `daemon_longpoll` builds: 0. Fallback reason: `disabled` at preflight; serialization `directory-only`.
- Retries/killed/timeout events: `verify` on `9bcbca1b4` hit the explicit 1565s timeout at 18,869 passing tests with 0 failures (process exit 143 from timeout, not a test failure), then passed with `--timeout 2400` in 1208s (20,473 tests, log `maven-2026-12-19-020043.log`). Earlier `verify` timeouts on `81028bc10` / `71debb432` were retried per the progress file. Background builds on superseded heads were terminated and superseded. Resolve reported `runtime_stamp_reason` none; `plugin_version: unknown`.
- Runtime stamp at landing resolve: harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, plugin_version `unknown`, executor_version `0.1.2266`.

## 9. Residue

- No residue and `cleanup_owed=false`: worktree removed, local and remote branch refs pruned, main switched and pulled to `f3d600dccf532652c9240008149d0c73230e76ae`.
- Owed outside items remain recorded in `doc/plans/owed-outside.adoc` (GateInputs adapter, ChangeLedgerRowStep registration, failure-gathering wiring, changed_lines capture, port implementations), with owners `plan-marshall-mcp`, PLAN-PV-01, PLAN-PV-04.
