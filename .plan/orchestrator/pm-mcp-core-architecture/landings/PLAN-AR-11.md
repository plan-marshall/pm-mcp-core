# Landing Analysis: PLAN-AR-11 — Baseline separation and the gate honesty fixes

epic: pm-mcp-core-architecture
workstream: WS-03
pr: #1026 (merge `79a69ce8396900ba1ab429777e940031b6b0611f`, on `main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-17 from the inbox message `rb-ar-11-baseline-separation-002.md` (a runbook-lane landing, no plan directory; its predecessor `-001` was a mid-flight stop, recorded as a watch), after verifying the claims against git, the read-side CI abstraction and the merged code. The facts block is complete except `total_tokens` and `plugin_version`, both `unknown`; the operator's word of 2026-12-13 ("ignore all the token numbers") applies and they are not recorded as a defect. The landing states `deliverables_done=0`: see Deliverable Fidelity.

## Deliverable Fidelity vs Spec

PR #1026 is `merged` at `79a69ce83`, an ancestor of `origin/main`; the squash diff is 69 files, +4197/-401, in `pm-core` (`core.build`, `core.store`), `pm-runtime` (`runtime.job`), the specification, the watch, ADRs, the developer guides and the deleted package file `doc/plans/build-parsers-and-gate-honesty.adoc`. The review gate re-read (`runbook_lane review-gate --pr-number 1026 --required-reviewer coderabbit`) returns `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `merge_allowed: true`, `reason: all_handled`: it agrees with the landing.

**`deliverables_done=0` is the lane's own finding about its evidence, not about the code**: no Done-when carries the "fails at the base with a failing run id" evidence (no detached base worktree was created), so every clause is reported not met as written with `order: none`. The code of all eight deliverables is in the merge; the leaf found them met or partly met by reading.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Build-only record members, schema/codec parity | shipped-as-specified | `ChangeLedgerRecord.java:432-458`, `ChangeLedgerTest.nonBuildRowsRefuseBuildOnlyMembers`; `modules` has no test of its own |
| 2. Proof sources and baseline worktree lifecycle | shipped-modified | `BaselineWorktreePlan.decide` `:176-197`, `BaselineWorktrees`; `apply(REMOVE)`, the old-tree branch and `observe` for an unreadable tree are untested; `classifyRun` has no caller |
| 3. `baseline_red` row and freshness acceptance | shipped-as-specified | `BaselineRedRow`, `FreshnessGate.evaluateBaselineRed` `:216-231` |
| 4. `CHANGE_LEDGER_ROW` settlement step | shipped-modified | `ChangeLedgerRowStep.java:209-394`; reads a pre-parsed build, not a re-parse (L1-5); no production caller, no `GateInputs` adapter (L1-6) |
| 5. Failed timing step releases the slot lease | shipped-as-specified | `JobSettlement.settle` `:213-233`, `JobSettlementTest.earlierStepFailureStillReleasesTheSlot`; the `clearEscalation` test already existed at the base (L1-2) |
| 6. Artifact pattern table, side-state filter | shipped-as-specified | `ArtifactPatternTable.java:115-141`, `SideStateFilter.filter` `:47-64` |
| 7. Diagnostic paths relativised | shipped-modified | `DiagnosticPaths.relativize` `:47-80`; file-less diagnostics and message roots unchanged (L3-4) |
| 8. Gradle label, uncovered defaults, join input, module scope, population evidence, restored text | shipped-modified | `FootprintLabels.java:279-296`, `UncoveredChanges.join`, `FreshnessGate.covers :278`; the module scope is open by default (L3-2) |

Surface delta: the leaf counts 25 files in the diff the Expected Surface does not declare (the lane's report names 9) and 6 declared files untouched (`GradleOutputParser`, `BuildTimingsStore` and its test, `BaselineVerdictEngineTest`, `GateFactsSchemaParityTest`, `GradleOutputParserTest`, `MavenOutputParserTest`). Undeclared production code the lane did not name: `BuildRowMembers` (the new `modules`), `JobRecordStore.writeGateFacts`, `JobRecoveryStep.java:335-340`, `SubprocessJobRunner.java:2366-2370`, `TimingObservationStep` and `job-record.schema.json`; `JobRecoveryStep` and `SubprocessJobRunner` changed behaviour without a test change in the diff. Not a defect by itself (the schema and the settlement forced them); recorded.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The orchestrator re-read at the merge commit: `BaselineWorktrees.observe` and the `Observation` constructor (`BaselineWorktrees.java:101-108`, `BaselineWorktreePlan.java:96-103`), `FreshnessGate.covers` (`:274-283`), the `baseline_red` branch of the step (`ChangeLedgerRowStep.java:354-378`), the absence of a production caller of `ChangeLedgerRowStep`, and the nine dead links (a `git grep` of the deleted file name finds 13 files, nine of them links). The rest of the leaf's `checked` points are recorded on the leaf's word.

- **Dispatch:** one read-only leaf — reason: 69 files and a squash of four review rounds read against a five-origin spec, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 findings (10, none blocking); layer 2 findings (D2, D4, D7, D8 partly met); layer 3 findings (no blocker; four majors, three confirmed by the orchestrator; no path-aliasing escape found).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | D7 cites `MavenOutputParser.java:456-466` and `GradleOutputParser.java:246-248` as where the absolute path is printed; at the base those lines are `reactorPrefix`/`firstDotRun` and a Javadoc | checked | refutes | `git show B:...` |
| L1-2 | D5(b): `clearEscalation` has no test and "a test is added"; `BuildTimingsStoreTest.java:134,146` already tests a present and an absent key | checked | refutes | the surface lists two files the diff does not touch |
| L1-3 | D1(b) asks the schema to bound two `test_files` rows for one path with different digests; JSON Schema `uniqueItems` cannot express it | checked | refutes | the lane documents that only record and codec carry it |
| L1-4 | D8(d) calls the `modules` scope a build-only member and D1(a) refuses build-only members on other kinds; D3 needs the scope on `baseline_red` | checked | confirms a contradiction | the lane silently allowed `modules` on `baseline_red` (`ChangeLedgerRecord.java:446`), written as `modules: []` on every row |
| L1-5 | The grilling settled that the step re-parses stored output through `BuildOutputParser.parse`; the step imports no parser and reads a pre-parsed `ParsedBuild` from `GateInputs.forJob` | checked | refutes | `ChangeLedgerRowStep.java:99-153,211` |
| L1-6 | "Owed outside" lists the step registration and the ports, not the `GateInputs` adapter (parsed build, footprint, coverage records, changed lines, ignored paths, base diagnostics, `baseCommit`); nothing implements or owns it | checked | confirms a gap | `git grep ChangeLedgerRowStep` at `79a69ce83` finds no production caller (re-read) |
| L1-7 | D8 bundles seven concerns from five origins | checked | confirms | spec D8 |
| L1-8 | D8(g): the condensed rules "appear nowhere else"; `guard_indeterminate` already appears in eight spec files at the base | checked | refutes in part | `git grep -c` |
| L1-9 | Every Done-when "fails at 820d9a5c" or "at the head": the bases are inconsistent and some clauses cannot fail at the base (D2 fail-closed is the unchanged engine; the D5(b) test pre-exists) | checked | refutes | spec D2, D5(b) |
| L1-10 | The package close is conditional on PLAN-CL-26, which landed (#892, `08ffaca61`), so closing was permitted; the package's own tasks 1, 4, 5 still name AR-11 as owner of the `changed_lines` capture, the failure-gathering wiring and the runtime wiring | checked | confirms | deleted file at the base, `implementation-watch/job-runtime.adoc` |

Decisions the lane settled silently: `modules` on `baseline_red` (L1-4); a failed or interrupted fate stamps a non-fresh `build` row (`ChangeLedgerRowStep.java:229-234,348-421`); the `GateInputs` seam (L1-5, L1-6). The spec of PLAN-AR-11 is archived with this landing, so no verdict is persisted on its claims; the points that still matter are placed in PLAN-AR-19.

**Layer 1 verdict:** findings — 10, none blocking.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Gap | Verdict |
|-------------|------------|--------------------|-----|---------|
| 1 | `ChangeLedgerRecord.java:432-458`, schema allOf | `nonBuildRowsRefuseBuildOnlyMembers`, `blankAndDuplicatePathsRefused`, `fileNestedMembersMatchSchema` | `modules` has no test (refusal on other kinds, bounds, the schema else-branch); `headAndDiffDigestPatternsMatchTheContract` compares the schema to hard-coded literals and reads only the top-level `head` (`schema:137`), not the `allOf` copies (`:31,60`) | met, 2 gaps |
| 2 | `BaselineWorktreePlan.decide :176-197`, `BaselineWorktrees.evaluate :176-194` | `DecisionTable.*` | `apply(REMOVE)` untested although titled "remove removes"; the old-tree branch (`:122-130`) and `observe` with an unreadable merge base untested (the latter throws); `classifyRun :216` has no caller; lambda doubles for `BaseResultSource` | partly |
| 3 | `BaselineRedRow`, `FreshnessGate.evaluateBaselineRed :216-231` | `BaselineRedRowTest`, `FreshnessGateTest.moduleScopeIsAFactOfTheRow` | "gate step completes done with degraded" is a report string only; the gate step is outside this repository | met |
| 4 | `ChangeLedgerRowStep.java:209-394` | about 14 behaviours in `ChangeLedgerRowStepTest` | no re-parse (L1-5); no test registers the real step through `JobSettlement.of(...)`; no step-level baseline-debt-only red; no "already stamped" test for a `baseline_red` or module-scoped row | partly |
| 5 | `JobSettlement.settle :213-233` | `crashInjection`, `earlierStepFailureStillReleasesTheSlot` | `JOB_PRIVATE_DIRECTORY` is still `notImplemented`, so "removal runs" is vacuous; skipped steps are not reported as skipped (L3-11) | met |
| 6 | `ArtifactPatternTable.java:115-141`, `SideStateFilter :47-64` | `buildAndDistAreAnchored`, `refusedNamesDoNotMatch`, `listingIsBoundedAndSorted` | the "every entry names the directory" check derives from `entries()` (self-referential, offset by the negative pin) | met |
| 7 | `DiagnosticPaths.relativize :47-80`, step `:423-437` | `DiagnosticPathsTest` (two roots, one fingerprint, matched controls, root-prefix sibling) | the declared `MavenOutputParserTest`, `GradleOutputParserTest`, `BaselineVerdictEngineTest` are unchanged; see L3-4 | partly |
| 8 | `FootprintLabels :279-296`, `GateFacts :125`, `UncoveredChanges.join :256`, `FreshnessGate.covers :278` | `nestedGradleLogMatchesFullProjectPath`, `lintOnlyLogDoesNotSatisfyModuleTestsGate`, `specificationCategoryTableMatchesKindOf` | L3-2, L3-7, L3-8; the last test breaks on any header edit of the spec table | partly |

The lane's D4 test list names `SubprocessJobRunnerTest`, which is not in the diff (its pass is not evidenced here). The lane's report calls the surface drift 9 files; it is 25.

**Layer 2 verdict:** findings — D2, D4, D7 and D8 partly met; no deliverable absent.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ChangeLedgerRowStep.java:356-377`, `BaselineRedRow.fromVerdict :149-152` | a `FAILED` gate whose parsed diagnostics are all baseline matches (deprecation or javadoc warnings) while the real failing error is not parsed as a diagnostic | a `baseline_red` row is stamped and the gate reads fresh, degraded; only measured test failures are guarded (`:372`); the predicate is repeated in two places. Whether a parser yields `FAILED` with warnings only is `not_shown_by_reading` | major |
| L3-2 | `FreshnessGate.java:278-281` (`!explicitScope -> true`), `Input.requiredModules` nullable | a caller leaves `requiredModules` unset or omits a notation | a `-pl` run satisfies the whole footprint; D8(d) is closed only for callers that opt in. The reverse (a newer module-scoped success hiding an older whole-tree success) answers `MISSING_MODULE_BUILD`, fail-closed (confirmed by the orchestrator) | major |
| L3-5 | `BaselineWorktrees.java:101-108` into `BaselineWorktreePlan.java:96-103` | `Port.exists(path)` true and `mergeBaseAt` null (documented as unreadable) | `Observation` throws `IllegalArgumentException`: a half-created or corrupt baseline worktree can never be decided as replace or remove; untested (confirmed by the orchestrator) | major |
| L3-4 | `DiagnosticPaths.java:60-62,89`; `ChangeLedgerRowStep.java:425,430` | a file-less diagnostic whose message carries the worktree root; a path outside the root | file-less diagnostics are returned unchanged so root-bearing messages never match across worktrees (a base failure reads plan-caused: the safe direction); `pathOutsideRoot` is dropped (`.diagnostic()` only), so the spec's "kept absolute and says so" never reaches the gate facts | major (conformance; safe direction) |
| L1-6 as defect | `ChangeLedgerRowStep.java:109-153` | the step in production | no class implements `GateInputs`, nothing registers the step: the settlement the plan certifies cannot run in production until the assembly delivers both, and nothing owns the adapter (confirmed by the orchestrator) | major (process) |
| L3-3 | `ChangeLedgerRowStep.java:459-476` | two concurrent settlements for one gate, tree and head; an unreadable ledger tail | `ledgerRows()` reads outside the ledger lock and skips `Rejected` entries silently: two rows can be stamped, and dedup works on a partial view | minor |
| L3-4b | `DiagnosticPaths.java:72` | a NUL character in `file` | `InvalidPathException` becomes `Failed` with no failed row for a red gate; no aliasing found: the root-prefix guard `:74-77` holds, `..` is normalised, backslashes are folded | minor |
| L3-6 | `BaselineWorktrees.java:176-194`, `BaselineWorktreePlan.java:216` | a dirty-base job's diagnostics passed as `fallbackDiagnostics` | accepted: `evaluate` takes no `RunVerdict`; `classifyRun(false, true)` is `accepted=true`; a killed clean run is also accepted (under-attribution only) | minor |
| L3-7 | `GradleOutputParser.java:264` | a skipped test in a nested Gradle project | the label is still the last segment while ADR core-build/019 says it reads the failure-label rule | minor |
| L3-8 | `ChangeLedgerRowStep.java:270-275`, `UncoveredChanges.java:342-347` | a source file with no build-map claim; `docs/README.md` beside `README.md` | an unclaimed source never degrades `uncovered_changes`, inconsistent with `FreshnessGate`; the competing-path scan is quadratic and turns a non-required `README.md` into `file_not_reported` | minor |
| L3-9 | `ChangeLedgerRowStep.java:276-277` | a Gradle module whose `modulePath` is a coordinate | its build output is recorded as side state (fails open to a record) | minor |
| L3-10 | `ChangeLedgerRowStep.java:292` | a gate other than the literal `"module-tests"` that runs no tests | the test-evidence check is skipped; the notation is hard-coded | minor |
| L3-11 | `JobSettlement.java:219-231` | an earlier step fails | later non-cleanup steps (including `CHANGE_LEDGER_ROW`) are skipped without being reported | minor |
| L3-12 | `ChangeLedgerRowStep.java:209-225` | an exception outside the three named types | it escapes; no failed `build` row for a red run | minor |
| L3-13 | `ChangeLedgerRowStep.java:451` | a Jest, pytest or Gradle summary diagnostic | `isTestCountSummary` keys on `"Tests run:"` (Maven only), so they can count as proven baseline test failures (`not_shown_by_reading`) | minor |
| L3-14 | `BaselineVerdictEngine` (unchanged) via `ChangeLedgerRowStep.java:358-360` | a coverage failure in a module the plan did not change | debt accepted without base evidence; a debt-only red now stamps `baseline_red` with merge base and proof source | minor |

No-defect reads: `JobRecordStore.writeGateFacts` (read, lock, re-read, write under the scope lock); the `PLAN_ID` pattern (`not_shown_by_reading` whether real ids conform). Nit: `BaselineRedRow.java:120` uses `java.util.TreeSet` fully qualified though imported.

**Layer 3 not shown by reading:** the parser behaviour behind L3-1 and L3-13, the real format of `ModuleInput.modulePath` (L3-9), whether `owed-outside.adoc` carries each item the package still named (its eight existing rows name the closed package by text), and every build, test, Sonar and CI result.

**Layer 3 verdict:** findings — 15 (no blocker; five majors, L3-5, L3-2, L1-6 and the `baseline_red` predicate re-read by the orchestrator)

### Package close, assessed

The close is permitted (the condition on PLAN-CL-26 is met, L1-10) and PLAN-AR-11 is the named closer. It is only partly borne out by the diff: no Done-when has failing-at-base evidence, and the README row is `done` while the old package tasks and `implementation-watch/job-runtime.adoc` still name work as owed (runtime failure gathering, the `changed_lines` capture at job start, the adapter, the registration, `git.status`). Nine ADR records still link to the deleted file (`core-build/004:54`, `006:82`, `014:64`, `015:77`, `016:71`, `018:84`, `core-store/117:53`, `runtime-job/015:94`, `016:68`); the backtick mentions in `core-build/001,002,003,005`, `finalize-pipeline-and-merge.adoc:39` and `owed-outside.adoc` are plain text and harmless. All of it is placed in PLAN-AR-19 deliverable 5.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | `Optional` only as a return type, `@Nullable` for the absent | deviates | `populationProblem` and `latestGateRow` return `@Nullable` values (`ChangeLedgerRowStep.java:289,301`); `Port.mergeBaseAt`/`existingMergeBase` return `@Nullable String` (`BaselineWorktrees.java:56-61`) |
| CLAUDE.md § Code Standards | no generic `Exception` catch; Javadoc on public types; `@UtilityClass`; records of four or more carry `@Builder` | conforms | the step catches `StoreRefusal | UncheckedIOException | IllegalArgumentException` (`:221,235,249`) |
| CLAUDE.md § Code Standards | EasyMock only, no new hand-written fake | partly deviates | `createMock(Port.class)` is right; lambda doubles for `BaseResultSource` |
| junit-core | no hard-coded set mirroring another definition | deviates (minor) | `headAndDiffDigestPatternsMatchTheContract`, the literal `"module-tests"`; the refused-name pin is accepted |
| R10 | tests first with failing-at-base evidence | deviates | none captured, `deliverables_done=0` |
| CLAUDE.md § Code Standards | test data from generators | deviates (minor) | module names in `FreshnessGateTest` are literals |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | not_shown_by_reading | about 40 spot-checked clean; the scanner result was not seen |

## Minors kept here (no deliverable)

The profile (`default`) keeps minors and infos in the landing record. R22 point 3 (revision s3) places a major, a false claim and a test that cannot fail in a staged plan: every major above and most minors are in PLAN-AR-19. What nothing plans: the spec contradictions L1-1, L1-7 and L1-9 and the 25-file surface drift (the spec is archived), the lambda doubles for `BaseResultSource` unless the outline finds the conversion free, the `FreshnessGateTest` module-name literals, `BuildRowMembers`/`JobRecoveryStep`/`SubprocessJobRunner` changes without a test in the diff (a test is added only where PLAN-AR-19 touches them), `SubprocessJobRunnerTest` not evidenced, the `TreeSet` nit, and the lane report's unverifiable counts.

## Metrics and Anomalies

- Tokens: `unknown` (not recorded; the operator's word of 2026-12-13).
- Duration: the run spans 2026-12-17 about 05:00Z to 16:10Z, with two server restarts and a stop at 05:52Z (message `-001`) that the lane resumed.
- Anomalies: the lane's first landing message (`-001`) reported the PR open with 20 unresolved threads; the run then fixed all of them across four CodeRabbit rounds; Sonar was `undecidable` at `aae833abd` and at `d8052b6cd` held 24 code smells; the operator was asked three times and chose "Merge with explicit Sonar exception" twice, then "Fix all 24 Sonar findings first", and the lane fixed all 24 (final count 0, quality gate `ok`); the lane dequeued an armed merge-queue entry through `gh api graphql` (no `ci` dequeue verb exists) and used shell diagnostic reads and `pkill`/`kill` (its guard is unenforced); `ConfigFileKindPinTest` was recomputed three times; merge conflicts with `main` in `doc/plans/README.adoc` and the pin were resolved by keeping the package deletion.

## Routing and Merge Behavior

- Review: CodeRabbit (required), four review rounds on `aae833abd`, `7d4dd1489`, `4de79d130`, `533a29454` plus a final one; all findings handled, one with a stated reason (the schema reason list is a static contract guarded by `GateFactsSchemaParityTest`). The re-read gate returns 0 threads, 0 findings, `merge_allowed: true`. Sourcery was refused on its size quota and is non-gating.
- CI/merge: enqueued at `056a04480` at position 1; the first wait timed out while merge-group run 50094451121 was in progress, the second settle returned `merged` at `79a69ce83`. Surface collisions with sibling plans: README and the pin file conflicted with `main` and were resolved by the lane.
- Sonar: the landing says 0 open issues and quality gate `ok` on `056a04480` after fixing 25 findings; this analysis did not re-read Sonar (not re-verified).

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-11 --status shipped`
- [x] row `pr` stamped — `1026`
- [x] row `landing` stamped — `landings/PLAN-AR-11.md`
- [x] row `plan_marshall_plan_id` stamped — `ar-11-baseline-separation` (the lane name of the sender `rb-ar-11-baseline-separation`)
- [x] epic.md narrative reconciled: the PLAN-AR-11 mid-flight watch closed, the AR-11-placed open items closed, the AR-11 leftover entry added, the AR-15 mid-flight observation added
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated

## Follow-Ups

Routing applied under the `default` profile and standing rule R22 point 3 (revision s3, 2026-12-13), none asked. No staged plan holds `core.build` or `runtime.job` (PLAN-AR-11 was the one and has landed), so ONE new specialised leftover plan was staged: **PLAN-AR-19** (WS-03, runbook, five deliverables, no dependency): d1 the unreadable baseline worktree and the run verdict (L3-5, L3-6, D2 gaps); d2 the `baseline_red` explanation, the fail-closed module scope and the debt-only proof (L3-1, L3-2, L3-14); d3 the diagnostic paths (L3-4, L3-4b, L3-9); d4 the settlement seam, the adapter's owner and the failure paths (L1-5, L1-6, L3-3, L3-11, L3-12); d5 the closed package, the nine dead links and the pins (L1-2, L1-3, L1-4, L1-8, L3-7, L3-8, L3-10, L3-13, the package close). Every Done-when asks for the failing-at-base run the lane never captured. No design question is owed to the operator. The closure epic's PLAN-CL-04, -27, -51 and -55 d5 also rewrite `JobSettlement.java`: the overlap prompt at emit decides the order.
