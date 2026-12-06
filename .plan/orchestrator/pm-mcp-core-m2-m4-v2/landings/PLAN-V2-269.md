# Landing Analysis: PLAN-V2-269 — the profile verification remainder (shipped partly: D1 met, D2 partly, D3 to D6 not implemented; one layer-3 major still open, two layer-2 majors)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #782 (merge commit `1b297a0bd`; the first pull request #778 was closed unmerged after the reviewer quota blocked it and was recreated as #782; 24 files, +968 -188)

> Landing record, written by the `analyze` verb on 2026-12-06 (twenty-ninth pass, third act) from the lane's landing message
> `rb-v2-269-profile-verification-remainder-002` (a lead, not a fact; it supersedes `-001`, which reported #778 open), the
> merged diff `1b297a0bd^1..1b297a0bd`, the review numbers re-read through `runbook_lane review-gate --pr-number 782`
> (0 unresolved threads, 0 body findings, `merge_allowed: true`, `all_handled`: equal to the landing) and one read-only
> three-layer leaf. The orchestrator re-read the settings gap, its test, the probe adapter and the dead branch at the merge
> commit (below). The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`; no build, test or mutation run was
> repeated here. The message is incomplete: `total_tokens` and `plugin_version` are `unknown`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 a malformed report fails its stage and never ends the run | shipped; the report sets and the cancel and workspace pins are pinned by tests that can fail; the run-level test cannot fail on the crash it names (L2-3) | `ProbeReport.java:170-188`, `StageRunner.java:143-167`, `StageRunnerTest.java:304-380`, `ProbeReportTest.invalidValuesDoNotEnterTheSets` |
| D2 the worker adapter and the measured facts | **partly**: no verdict of `launch`, `detection`, `events`, `usage` reads `met` from the block alone, each with a matched control; the adapter (held-wait `SIGTERM`, relay measure, settings timeout) was built and removed again inside the pull request (`a950e7748`, `e551f4ff1`), so ADR 030's Decision is made true by narrowing, not by building; **the settings row still reads met from the block alone (L3-1)** | `StandardStages.java:123-182`, `SubprocessProbes.java:88-89,242-247`, ADR `runtime-worker/030:24-32` |
| D3 the decoys, D4 `faults` / `resumability` / documentation, D5 the 267 closeout, D6 the failing baseline and the lock-order read | **not implemented** (`order none`); nothing of them leaked into the diff (no file touches decoys, faults, resumability, `WorkerActivityPump`) | the diff, 24 files, all D1 or D2 except two no-clause `StageRunner` behaviours (L2-5) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`), one landing per leaf.
- **Orchestrator re-reads** at `1b297a0bd`: `SettingsStage.java:68-96`, `SettingsEvaluation.java:52-70`, `SettingsStageTest.java:76-95`,
  `SubprocessProbes.java:86-90,105-110,240-248`. Not re-read: the other `StageRunner` and `StandardStages` points, the slow-stream
  test (the leaf read it unchanged), ADR 031/032 wording, the conformance rows and the `VerificationStages` code list.
- **Verdict:** layer 1 findings (minors); layer 2 findings (**two majors**, minors); layer 3 **one major** (latent today), two relocated crash
  classes (minor, latent), minors. No blocker.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity |
|---------|-------|---------|----------|
| L1-1 | D2 as worded cannot be met without the worker adapter (a held-wait `SIGTERM`, a timeout measured from the provider stream); the lane built it and removed it because nothing in this repository calls it; the spec and the lane both say the assembly's composition owns the call | checked (`SubprocessProbes.java:88-89`) | refutes (the clause is unmet; disclosed by the lane) |
| L1-2 | The spec's Sonar paragraph says the dead `instanceof Started` branch is deleted; it is still at `SubprocessProbes.java:107` (re-read; `JobRunner.StartResult` is sealed to `Started` and `Refused`) | checked | refutes (minor) |
| L1-3 | The OBSERVED claims of the spec (the sets at `ProbeReport :173-182`, `StageRunner :112-126` without a catch, the block-read verdicts, `worker_adapter_absent`, ADR 030 `:28-31`) held on the base side of the diff | checked | confirms |

### Layer 2 — Implemented

| Finding | Claim | Verdict | Polarity |
|---------|-------|---------|----------|
| **L2-1 (major)** | `SettingsStageTest.keyWithoutTimeoutPasses` (`:76-95`, re-read) asserts `PASSED` for a block with no facts and no timeout line: it pins the block-only pass that the D2 Done-when ("no verdict of `settings` reads met from the block alone") forbids. ADR 032 ("the settings stage passes only when the runtime measured the timeout") and `runtime-worker.adoc` ("a stage without one fails with `timeout_not_measured`") are false for this case, and ADR 031's own sentence ("a key that bounds no timeout passes on its effect and its control") contradicts ADR 032 | checked (test re-read; the ADR sentences are the leaf's reading) | refutes |
| **L2-2 (major)** | The slow-stream test (`SettingsStubProviderTest.java:108-137`; L2-2 of the 148 landing) is unchanged and still cannot fail on a production defect: `call()` opens the connection itself and no production class is touched; the spec's clause "drives the production stage against the slow stub and fails when the read bound is not enforced" is not met, and the landing message does not name it; the timeout in its first test is the test's own `System.nanoTime` figure | checked (the leaf's read) | refutes |
| L2-3 | `StageRunnerTest.malformedReportFailsItsStageAndTheRunCompletes` (`:229-262`) selects only `IDENTITY` and `LAUNCH`; the old crash was in `detection` and `events`, so the test cannot fail on the crash it names; the crash path is pinned by `StandardStagesTest.malformedValueFailsItsStage` (`:298-327`) and `ProbeReportTest.invalidValuesDoNotEnterTheSets`, which can fail. The "8 failures" at the base `27a85233e` are probably compile errors from the missing `StageFacts` (the log was not read) | checked | refutes (minor) |
| L2-4 | The lane's "Met: ... the settings timeout is a runtime-measured value that reaches the evaluation" is stronger than the code: `ProbeJob.facts()` fills only `exitCode` and `signal` (`SubprocessProbes.java:242-247`, re-read); no production code sets `sigtermExitedInHeldWait`, `relayLeft`, `resultParsed`, `environmentNames`, `eventKinds`, `usageFigures`, `pointerResolved` or `settingsTimeoutMillis`; `SettingsEvaluation.timeoutMillis` is only null-checked by tests; in production `launch`, `detection`, `events` and `usage` can never pass | checked | refutes |
| L2-5 | Two behaviours with no clause and no test: a missing evaluator now returns `not_run` (`StageRunner.java:110-113`, the Javadoc `:55` and ADR 030 `:60` still say it is an error); `bound()` rebinds every worker task's working directory to the probe workspace (removing the call passes every test) and `harness.workingDirectory()` is now ignored for workers | checked | refutes (minor) |
| L2-6 | Javadoc stale after D2: `ProbeReport.java:29,43-44` ("the only part of the output an evaluator reads"), the `StandardStages` class Javadoc (`:34-37`) and `BASE_TASK` (`:43`); nine `ProbeReport` members are read by no main class; `BASE_TASK` still tells the model to print values nothing reads | checked | refutes (minor) |
| L2-7 | Matched controls are all-or-nothing: dropping `facts.relayLeft() != null` (`StandardStages.java:130`) survives; the usage `pointerResolved` fix is asserted only on `FAILED`; `ProbeJob.facts()` has no test; `StageFacts.signal` is read nowhere | checked | refutes (minor) |
| L2-8 | The D1 cancel and workspace pins can fail (`throwingWaitCancelsTheJob`, the read and observe variants, `failedStartLeavesNoWorkspace`): landing M-1 and L3-5 of the 148 record are closed at `StageRunner.java:143-167` | checked (mutation log ids not read) | confirms |

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| **L3-1 (major, latent)** the settings row reads met from the block alone | `SettingsStage.java:72-93` and `SettingsEvaluation.java:60` (re-read) | a succeeded settings job whose block prints only `effect=observed` and `control=default` for the key, with no `timeout_ms` line | `timeoutDeclared` is taken from the block (`:80,:87,:93`), so it is `false`, `status()` is `PASSED` with `timeoutMillis == null` and no runtime fact: the block's omission raises the verdict, the 148 major L3-2 left open for settings; it is the lane's own CodeRabbit-1 fix ("a key without a runtime timeout always failed"); latent because the settings task is a worker task and `SubprocessProbes.java:88-89` answers `worker_adapter_absent` | **major** (latent) |
| L3-2 the crash class is moved, not removed | `StandardStages.java:159-168`, `StageFacts.java:316-326`, `Observations.java:39-48`, `EventsEvaluation.java:47-49`, `StageRunner.java:120` | a facts producer (the owed adapter) supplying an env name of 65 characters, a blank or control-character name, or an event kind outside `EVENT_KINDS` | the evaluator constructor throws `IllegalArgumentException`, `StageRunner.run` has no catch and the whole run is lost; no test covers it (`malformedValueFailsItsStage` uses valid facts); latent, no producer exists | minor |
| L3-3 the profile closure is partial | `StageHarness.java:69-82`, `SupportedVersions.parse`, `harness-profile-v1.schema.json:188-191`, `IdentityEvaluation.java:40`, `SettingsEvaluation.java:50` | a supported-versions range with a tab or newline between comparators or over 64 characters; a settings key over 64 characters | `IllegalArgumentException` from `Observations.token` in the middle of the run; whether an upstream loader caps these was not verified; `StageHarness` has no production caller | minor |
| L3-4 a throwing `job.cancel()` inside the `finally` would mask the original exception | `StageRunner.java:164-166` | `SubprocessJobRunner.cancel` throws | not verified (`cancel` not read) | not shown by reading |
| L3-5 the 148 majors, checked on main | `ProbeReport.java:170-188`, `StandardStages.java:123-182` | — | **L3-1 of 148 is closed** (sets enter only when valid, detection no longer builds from the report, the vacuous usage pass is gone); **L3-2 of 148 is closed for `launch`, `detection`, `events` and `usage`** (block-only gives an unmeasured fact and `FAILED`, each with a block-only matched control at `StandardStagesTest.java:141,209,229,260`) **but not for `settings`** (L3-1 above) | confirms |

**Layer 3 verdict:** findings — 1 major (latent), 2 minors relocating the crash class, 1 not shown; the defect is reported to the operator in the same turn it is recorded and is staged only on the operator's word.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | a record of four or more components carries `@Builder` | conforms | `StageFacts` (11), `SettingsEvaluation` (5), `StageObservation` (7) |
| CLAUDE.md Code Standards | absence is `Optional` on returns, `@Nullable` on components and fields | deviates (minor) | `SettingsReport.java:193` `Long timeoutMillis` field without `@Nullable`; `StageObservation.facts` is a `@Nullable` component normalised non-null |
| CLAUDE.md Code Standards | a class of only static methods is a Lombok `@UtilityClass` | deviates (minor, pre-existing) | `StageRunner:45`, `StandardStages:51`, `SettingsStage:43` hand-write private constructors; the landing edited all three |
| CLAUDE.md Code Standards | no generic catch or throw | conforms | no new catch; `StageFacts.java:314` documents a `NullPointerException` that cannot arise as described |
| CLAUDE.md Code Standards | every `LogRecord` logged is asserted | conforms | the new code logs nothing; a cancel failure is not logged (the gap the 148 record named) |
| CLAUDE.md Code Standards | assertion messages 20 to 60 characters; no AAA comments; EasyMock; no hand-written fake | conforms | measured in the new tests; the scanner was not run by the leaf |
| CLAUDE.md Code Standards | test data from generators, literals only where the contract | deviates (minor) | numeric and name literals in `StageFactsTest`, `StandardStagesTest`, `SettingsStageTest`; the timing-based 150 ms read bound of `SettingsStubProviderTest` is kept |
| CLAUDE.md Dependency Rules | no new dependency | conforms | no POM change; `OutboundCallsArchTest` not run here |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| the new settings code `timeout_not_measured` was added to `VerificationStages.java:145` only; whether the specification's closed settings code list or a parity test names it was not read | minor | `VerificationStages.java:142-146` |
| the `@Nullable` and `@UtilityClass` deviations, the literals as test data | minor | see conformance |
| the 150 ms read bound of the slow-stream test (the flakiness the 148 record noted) | minor | `SettingsStubProviderTest.java` |

## Metrics and Anomalies

- Tokens: `unknown`. The first pull request #778 failed only on Sonar (3 reliability bugs, new-code coverage 59.2 %, duplication 5.0 %, 11 issues), then the assertion-message scanner; the operator was asked once after two quota waits of 90+ minutes (CodeRabbit refused on quota, twice) and answered "REcreate pr and check": the lane closed #778 and recreated #782.
- Anomalies: the lane merged at one of six deliverables; the report is honest about it (D3 to D6 "not implemented", D2's held-wait "not met"). The daemon was never reachable (`in_process_fallback`); shell file operations and one `git add -A` against the lane's own rules (the lane's Rule check names them).

## Routing and Merge Behavior

- Review: CodeRabbit reviewed #782 at `3ec6a623f` (5 findings, all fixed in `3c2a4d5f9`, every thread replied to and resolved); Sourcery (optional) quota-blocked until 2026-12-21. Re-read at 2026-12-06 through `review-gate --pr-number 782`: 0 unresolved threads, 0 body findings, `merge_allowed: true`, `all_handled` (equal to the landing).
- CI/merge: merged through the queue; the merge head is `95bfa887e`.
- Sonar: the landing says `sonar_open_new_issues=0`, rules `none`, gate OK, 90.2 % new coverage, 0.0 % duplication. Re-read here: `read_open_issues --pr 782` returns `undecidable` (`head_revision_unavailable` after the merge), with `analysis_revision` `95bfa887e50625f0597fcda881a54f7e44bc951c` equal to the lane's merge head; the count itself is not re-verified.

## Reconciliation Actions

- [ ] row `status` → `shipped`; `pr` `782`; `landing` `landings/PLAN-V2-269.md`; `plan_marshall_plan_id` `rb-v2-269-profile-verification-remainder`
- [ ] epic.md narrative; both messages (`-001` superseded, `-002`) archived; the pair archived; resume anchor and `queue-view.md`

## Follow-Ups

Not staged: the operator's word is owed (default profile). Open: the **settings row** (L3-1) with its test and the ADR 031/032 and guide sentences (L2-1), the slow-stream test (L2-2), the stale Javadocs (L2-6), the two relocated crash classes (L3-2, L3-3), and the deliverables the lane did not build — the worker adapter (D2 remainder, owed in the assembly's wiring as well), D3, D4, D5 and D6 of the spec. The spec of PLAN-V2-269 carries D3 to D6 verbatim.
