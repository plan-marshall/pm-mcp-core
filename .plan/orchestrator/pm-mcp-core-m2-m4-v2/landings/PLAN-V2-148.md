# Landing Analysis: PLAN-V2-148 — the profile verification stage runner, Deliverables 1-4 (shipped partly, by the operator's scope; two layer-3 majors; remainder staged in PLAN-V2-269)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #772 (merge commit `27a85233e`, 2026-12-06T12:42:15Z; 38 files, +4190 -0)

> Landing record, written by the `analyze` verb on 2026-12-06 (twenty-eighth pass) from the lane's landing message
> `rb-v2-148-profile-verification-stage-runner-001` (a lead, not a fact), the merged diff `fef8085a2..27a85233e` and one
> read-only three-layer leaf. The message was written at 09:53Z, **before** the merge: it says "stopped before the merge",
> 18 CodeRabbit threads were open at 10:2x, and 16 Sonar issues were open. The lane continued after the operator's word
> and the squash merge landed at 12:42Z, so the message describes an earlier head (`e616db0e2`) than the one that merged;
> the leaf read the merged code. The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`. The message is
> incomplete: `total_tokens` and `plugin_version` are `unknown`. No build, test or mutation run was repeated here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the runner and its port | shipped as specified; one test gap (M-1) | `StageRunner.java`, `StageWorkers`, `StageConsent`, `StageCancellation`; `StageRunnerTest` pins order (`:61-79`), a left-out prerequisite (`:104-117`), a failed prerequisite (`:81-102`), cancel of the running job (`:119-148`), no workspace left after a cancel (`:150-181`), a refused consent starting nothing (`:183-195`) |
| D2 the scan and the probes | shipped as specified; the production adapter is `SubprocessProbes` in `runtime.job` (surface drift, R19) | `HarnessScanner`, `SubprocessProbes`; consents `scan_harnesses`, `probe_harness_login`, `probe_harness_models`; budgets 15/30/120 s (`ProbeBudget.java:35-41`) |
| D3 the five process stages | **partly met** (the lane says so): the stages evaluate the model's self-report; the worker adapter, the `launch` auth/models probes and the held-wait SIGTERM are absent | `StandardStages.java:105-185`; the worker task on the only production adapter answers `worker_adapter_absent` (`SubprocessProbes.java:87-89`) and its stage `FAILED` |
| D4 the settings stage | **partly met**: the per-key task, matched control and required timeout exist; the timeout reaches no record | `SettingsReport.java:147-155,201-203`; `timeoutMillis` read nowhere in main |
| D5 decoys | not built (blocked on PLAN-V2-149 D1 at the time; the operator's answer: stop after D1-D4) | — |
| D6 faults, resumability, documentation | not built (the operator cut it into a plan of its own); the D3/D4 guides and ADRs 030 and 031 were written | — |
| D7 the PLAN-V2-267 closeout | not reached | — |

Added unplanned, with the operator's approval: the three evaluators `IdentityEvaluation`, `EventsEvaluation`,
`UsageEvaluation` in `pm-core` (PLAN-V2-147 had delivered none for them; ADR `runtime-worker/031`). The diff has no
deletion, so "no pre-existing assertion was removed or relaxed" holds. `OutboundCallsArchTest` is unchanged and no new
main class opens a client socket (grep by the leaf).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`), one landing per leaf; it read
  the merged code at `main`, the tests, ADRs 030 and 031 and the developer guide, ran no build and wrote nothing.
- **Orchestrator re-reads** (at `27a85233e`): `ProbeReport.java:170-190` (the `env` case adds the value to the set, then
  yields `isToken(value)`), `StandardStages.java:118-186` (launch, detection, events, usage), `DetectionEvaluation.java:36-44`
  and `Observations.java:55-65` (the constructor throws `IllegalArgumentException` for a value that is no bounded token),
  `StageRunner.java:112-160` (no catch around the evaluator), `SubprocessProbes.java:84-110` and `:183-206`,
  `SettingsStage.java:66-86`, ADR 030 `:24-32` and `:60-67`. Points not re-read: the `IdentityEvaluation` and
  `EventsEvaluation` constructor throws, the `ProbeReport` parser's duplicate-key handling, `JobLog` bounds, the
  `JobEnvironmentComposer` lines, the test line numbers other than those named, and every conformance row.
- **Verdict:** layer 1 findings (two minors); layer 2 findings (two minors); layer 3 **two majors** (L3-1, L3-2) and
  four minors. No blocker.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The premises of D1-D4 hold on main: `startProbe` `:758`, budgets 15/30/120 s, the three rememberable consents, `verify_harness_profile` never remembered, the `verify` package free | checked | confirms | `SubprocessJobRunner.java:758`, `ProbeBudget.java:35-41`, `ConsentKind.java:33-41` |
| L1-2 | D3's text "each stage's observation is handed to the PLAN-V2-147 evaluator" is contradicted: 147 delivered none for `identity`, `events` and `usage` (added here with approval) | checked | refutes (minor) | `IdentityEvaluation.java:32` |
| L1-3 | The design the spec fixed for D3 (a text observable the model prints) cannot meet the spec's own standing constraint "nothing of a model's output enters a record": the stage table's `launch`, `detection`, `events` and `usage` rows need runtime-measured facts, and no deliverable owned the worker adapter | checked | refutes (minor in the spec, the root of L3-2) | `StandardStages.java:44` |
| L1-4 | The D1-D4 Done-when parts are satisfiable as written and the diff meets them against the scripted fixture harness | checked | confirms | `StageRunner.java:58` |

**Layer 1 verdict:** findings — 2 minors. No layer-1 claim of the corpus is persisted: the claim bullets of the spec are
already settled at `4e0ee0cfb`, and the spec is archived by this landing.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|-----------|--------------------|---------------------------------|---------|
| D1 | `StageRunner`, `StageWorkers` | order, consent, cancel and the no-start mocks fail on an unguarded runner | the `finally` path when a job or the start **throws** is untested (replacing the try-with-resources by a close after the loop passes every test); "no retry" is structural (M-1) | checked |
| D2 | `HarnessScanner`, `SubprocessProbes` | the consent and timeout tests fail unguarded | `SubprocessProbes` + test in `runtime.job` (surface drift, justified in ADR 030) | checked |
| D3 | `StandardStages` | `StandardStagesTest.launchReadsTheReport` pins that a bare `exit=0 sigterm=exited relay=none` passes | the claim "the process stages read the self-report" is borne out; a malformed `env=` is **not** pinned (L3-1) | checked |
| D4 | `SettingsStage`, `SettingsReport` | `SettingsStubProviderTest` writes the block string itself and feeds the parser, so `slowProviderStreamsPastTheReadBound` (`:108-122`) touches no production class and cannot fail on a production defect (L2-2) | the timeout is required and parsed, then read nowhere | checked |

Claims of the lane's message borne out by the diff: the self-report reading, the absent `launch` probes and SIGTERM, the
unpersisted settings timeout, the lost consent reason (`StageConsent.java:31` is a boolean), the login/model probes
built as `StageTask(IDENTITY, …)` (`HarnessScanner.java:141`), `ProbeReport.version()` unused (`ProbeReport.java:61`),
no removed assertion, and "No real harness was verified" in the PR body and the ADRs.

| Finding | Claim | Verdict | Polarity |
|---------|-------|---------|----------|
| L2-1 | ADR 030's Decision says the production adapter "starts a worker through the supervisor" (`:28-31`); its Consequences (`:60-67`) and the `StageWorkers` Javadoc say the worker adapter is owed and a worker task starts nothing — the Decision sentence is false for this landing | checked (re-read) | refutes (a false claim; routed as a deliverable) |
| L2-2 | `SettingsStubProviderTest.slowProviderStreamsPastTheReadBound` cannot fail on a production defect (a test that cannot fail; routed as a deliverable) | checked | refutes |

**Layer 2 verdict:** findings — 2 (a false sentence and a test that cannot fail, both routed), plus the M-1 minor.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| **L3-1** a model-chosen `env=` value crashes the run | `ProbeReport.java:179-182`, `StandardStages.java:161`, `DetectionEvaluation.java:41-44`, `Observations.java:58-65`, `StageRunner.java:119` | the probe output of a *succeeded* job ends in `env=` (blank), or an `env` value longer than 64 characters or with a control character | `interpret` adds the value to the set **before** `isToken` is checked, `detection` hands the set to `new DetectionEvaluation` even for an unreadable report, the constructor throws an unchecked `IllegalArgumentException`, and `StageRunner.run` has no catch, so the **whole verification run is lost** instead of the stage failing. The Javadoc (`ProbeReport.java:43-45`, `StandardStages.java:36-38`), ADR 031 `:70-72` ("a value outside those bounds makes the report malformed instead of entering the observation") and the PR body ("a malformed report fails its stage") are false for `detection`. No test covers it. The same escape exists for a profile whose declared event kind is outside the vocabulary or whose `requiredVersion` is no range (`EventsEvaluation.java:36-42`, `IdentityEvaluation.java:39-45`; not re-read) | **major** |
| **L3-2** five stage rows can read `met` from the model's own block | `StandardStages.java:118-186`, `SettingsStage.java:66-86` | any job that exits normally and prints the keys: `launch` takes `exitsOnSigterm`, `relayLeft`, `resultParses` and `everyLineDeclaredFormat` from the block whenever the runtime saw no signal (every normally exiting worker, since nothing sends SIGTERM) and `exit` when the runtime measured none; `detection` passes iff the model prints `env=<declared signal>`; `events` iff it prints `event=<each declared kind>`; `usage` iff `pointer=resolved` and any figure other than `missing`/`differs` (a label the model chooses; no harness record is compared); `settings` iff `effect=observed`, `control=default` and any digits as the timeout | a record written from these evaluations would say `output_parsed`, `added_for_commands_only`, `activity_reported`, `usage_reported` and `settings passed` for a harness that never exited on SIGTERM, added no variable or reported no figure; the detection `observedNames` are model-chosen names that enter the record, against "nothing of a model's output enters a record". Only `identity` is runtime-derived (the digest-checked executable's own probe). The lane disclosed it as its open round-2 blocker and the PR merged with it; **no writer consumes the evaluations yet, so the effect is latent** | **major** |
| L3-3 usage passes vacuously when the profile declares no usage figures (empty `allMatch`/`noneMatch`) given only `pointer=resolved`; an unreadable report is mapped to `UsageEvaluation(false,false,true)` (code `usage_differs`, `pointerResolved` true for a report that said nothing; status stays `FAILED`) | `StandardStages.java:173-184` | an empty `usageFigures` | a vacuous pass | minor |
| L3-4 a drained probe busy-spins: a probe admitted during the drain is queued and absent from `running`, `awaitSettled` returns empty at once and the loop has no sleep, so a thread re-reads the record file until the budget plus 30 s (150 s for a login probe), then answers `FAILED`; three returns in the loop (the S135 shape) | `SubprocessProbes.java:189-204`, `SubprocessJobRunner.java:955-961,1016-1019` | a probe started while the runner drains | bounded CPU and disk spin | minor |
| L3-5 a started job is not cancelled when `await`, `output` or `workspace.observe` throws; the workspace is deleted and the process runs on to its own budget | `StageRunner.java:136-156` | an exception between start and the cancel branch | a leaked probe process until its budget | minor |
| L3-6 consent is a convention on the public adapter: `SubprocessProbes` passes `consented=true` unconditionally (`:102`), so any caller bypasses `startProbe`'s own check; the digest is taken at adapter time and re-checked a moment later, so "verifies the probe against its candidate record" overstates it | `SubprocessProbes.java:102,90-93` | a caller that builds a `StageTask` without consent | the runner trusts the kind the task names | minor |

**Layer 3 not shown by reading:** Sonar S1068, S1130 (x6) and S8786 could not be pinned without the Sonar report; the lane's
S2583 (graded Bug/Major) is, as far as reading shows, the dead branch `if (!(result instanceof Started(var jobId)))`
(`SubprocessProbes.java:106`) — `JobRunner.StartResult` is sealed to `Started` and `Refused` (`JobRunner.java:179`) and
`Refused` is handled just before — so harmless dead code, not a bug; a green `OutboundCallsArchTest` on the new classes
needs a run.

**Layer 3 verdict:** findings — 2 majors (L3-1, L3-2), 4 minors.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | a class that holds only static methods is a Lombok `@UtilityClass` | deviates (minor) | `StageRunner` (`:45`), `StandardStages` (`:51`) and `SettingsStage` (`:43`) hand-write a private constructor; `Versions` uses `@UtilityClass` |
| CLAUDE.md Code Standards | absence is `Optional`, never a `@Nullable` return | deviates (minor) | `StageJob.exitCode()` and `signal()` are `@Nullable` returns (`StageJob.java:43-47`) |
| CLAUDE.md Code Standards | a record of four or more components carries `@Builder`; `@NullMarked`; no generic catch; Javadoc | conforms | `verify/package-info.java:30` |
| CLAUDE.md Code Standards | logging through the holder | conforms | the new code logs nothing; a refused consent loses its reason rather than logging it |
| CLAUDE.md Code Standards | JUnit 5, EasyMock only, no hand-written fake, no AAA comments, generators | conforms | `StageRunnerTest`, `HarnessScannerTest`; literals named as contract vocabulary |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | conforms | about 40 spot-read; the scan was reported green, not run here |
| spec Done-when | a test fails on the unguarded input | deviates | the `finally`-on-throw path, the evaluator-throws path (L3-1) and the stub-provider slow-stream test |
| CLAUDE.md Dependency Rules | `pm-runtime` depends on `pm-core` and `pm-api` only; no connection of its own | conforms | new imports are `pm-core`, `runtime.job` and `runtime.worker` types |
| CLAUDE.md Module Documentation | developer documentation and one ADR per decision in the PR | conforms | ADR 030, 031, `runtime-worker.adoc` "The Stage Runner"; ADR 030's Decision sentence is false (L2-1) |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 the `finally` path and "no retry" are not pinned by a failing test (the throw case is routed with L3-1) | minor | `StageRunnerTest.java:150` |
| L3-3 usage passes vacuously with no declared figures | minor | `StandardStages.java:173` |
| L3-4 a drained probe busy-spins | minor | `SubprocessProbes.java:189` |
| L3-5 a started job is not cancelled when `await` throws | minor | `StageRunner.java:136` |
| L3-6 consent a convention on the public adapter; the digest overstated | minor | `SubprocessProbes.java:102` |
| a refused consent loses its reason; the login/model probes are dressed as the `identity` stage; `ProbeReport.version()` unused | minor | `StageConsent.java:31`, `HarnessScanner.java:141`, `ProbeReport.java:61` |
| the report block runs to the end of the output, so a harness trailer makes every process stage fail or read absent (fail-closed, a false negative on a real harness) | info | `ProbeReport.java:106` |
| two hand-written private constructors and two `@Nullable` returns (conformance) | minor | `StageRunner.java:45`, `StageJob.java:43-47` |
| the Sonar rules S1068, S1130, S135, S2583 (dead branch), S3776, S5778, S6878, S8786 on the run's files | minor | see L3 not-shown above |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none).
- Duration: the message at 09:53Z; the merge at 12:42Z (a continuation after the operator's word).
- Anomalies: the landing message is stale against the merged head (it predates the merge by about three hours); the lane
  ran on `opencode` with `guard: none`; six read-class shell operations by the lane; one flaky 150 ms stub assertion widened.

## Routing and Merge Behavior

- Review: CodeRabbit (required) was `IN_PROGRESS` at the message's end; 18 threads were open at 10:2x. Re-read at
  2026-12-06T14:03:53Z through `runbook_lane review-gate --pr-number 772`: 0 unresolved threads, 0 body findings,
  `merge_allowed: true`, `all_handled`. The landing says 0 and 0 and the re-read agrees. The 18 earlier threads were
  therefore resolved by the continuation after the message; the difference to the 10:2x read is a change after the message,
  not a false claim. `review_body_findings_handled` is not re-verified (the progress file is not read here).
- CI/merge: `build (25)` failed only at the SonarCloud quality gate at the message's head; the PR merged at 12:42Z through
  the merge queue with the head of the continuation. Whether the quality gate was green at the merged head is not re-read.
- Sonar: the landing's `sonar_open_new_issues=16` (rules S1068, S1130, S135, S2583, S3776, S5778, S6878, S8786) is the
  figure at the earlier head; **not re-read at the merged head** (the Sonar read was not run this pass). An anomaly to
  carry: the message reports a red gate beside the merge.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-V2-148 --status shipped`
- [x] row `pr` stamped `772`
- [x] row `landing` stamped `landings/PLAN-V2-148.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-148-profile-verification-stage-runner`
- [x] epic.md: the mid-flight observation retired into this landing; two layer-3 majors recorded; the 267 defect and the 148 D6 plan retargeted at PLAN-V2-269
- [x] PLAN-V2-269 staged (below); the message archived; the pair PLAN-V2-148 archived
- [x] resume anchor and `queue-view.md`

## Follow-Ups

Routed by the default plan profile (Handling leftovers, Creating plans) and the operator's word of 2026-12-06
(**"One plan with both majors first"**): the two majors, the false ADR sentence, the test that cannot fail, the remainder
of D3/D4, D5, D6 and D7 with the 267 baseline defect are staged as **PLAN-V2-269** (WS-04, seven deliverables, a
recorded rationale). The minors above stay in this record.
