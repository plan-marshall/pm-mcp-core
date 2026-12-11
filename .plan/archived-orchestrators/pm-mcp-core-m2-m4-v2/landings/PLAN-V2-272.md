# Landing Analysis: PLAN-V2-272 — the launch row, one settings timeout per key and the 267 closeout (shipped partly: D1, D2, D5, D6 built with gaps; D3 and D4 not built; one layer-2 doc contradiction, one untested adapter wiring, one layer-3 major)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #791 (merge commit `233f924eb`, 2026-12-07)

> Landing record, written by the `analyze` verb on 2026-12-07 (thirty-first pass) from the lane's landing message
> `rb-v2-272-profile-verification-launch-and-decoys-001` (a lead, not a fact; `total_tokens` and `plugin_version` unknown,
> so `landing-check` reports it incomplete: the recorded runbook-lane defect, no new line), the merged change `233f924eb`
> (32 files), the review numbers re-read through `runbook_lane review-gate --pr-number 791` (0 unresolved threads, 0 body
> findings, `merge_allowed: true`: equal to the landing) and one read-only three-layer leaf (`execution-context-level-3`).
> The orchestrator re-read the ADR 032 and `runtime-worker.adoc` sentence, the held-wait mapping (`StageWorkerJobs.java:305-318`),
> `cancel()` (`:355-367`), `SubprocessJobRunner.awaitSettled` (`:1240-1252`) and the two `RuntimeException` catches
> (`:380-406`). The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`. No build, test or mutation run was
> repeated here; the lane's failing-run log ids are its own and are not re-verified. Sonar: the lane's `0` issues, `0`
> hotspots and gate OK at `a761a6a8d` are not re-verified at the merged head.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 launch mapping, graceful-exit grace, one timeout per key, statements, settings code list | **partly** | (a) the 270 blocker is fixed in production code: `await` maps `CANCELLED` plus the runtime's own SIGTERM to the distinct `StageJobOutcome.ENDED_AT_HELD_WAIT` (`StageWorkerJobs.java:310-311`, `StageJobOutcome.java:33`) and `StandardStages.report()` reads the block for it (`:203`); `launchEvaluatorPassesOnTheAdapterEnd` runs the real `WorkerJob.await` and the real launch evaluator together. (b) a measured timeout per key (`SettingsStage.java:98-108`, `StageFacts.java:209-223`); zero, negative and over-budget are no measure. (d) the sentence "can only lower this verdict" is gone from code, ADRs and guides and `SettingsCodesSpecificationParityTest` pins the closed code list; **but ADR 032 and `runtime-worker.adoc` still contradict the code on the graceful-exit fate (L2-1)**. The hold is a prompt sentence (`StandardStages.java:62`), not a mechanism the runtime enforces |
| D2 slow-stream, WARN-once and `repeating` pins, `SupportedVersions`, stale sentences, adapter hazards | **partly** | (b) `FileChangeObserverTest.aMissingBaselineLeavesTheLogRead` and `WorkerActivityPumpTest.repeatingSignalIsEvaluatedWithoutABaseline` pin both; (c) `SupportedVersionsTest` (in pm-core, where the class lives); (d) the three stale sentences, the dead branch and the ignored probe pass are gone; (e) the stream guard, `PendingJob`, the `environmentMeasured` and usage bounds are done. **(a) the slow-stream test still guards its own fixture** (its read bound is `setReadTimeout` inside the test; this repository ships no read bound, ADR 033); **`start()`'s success path and the relay guard are untested (L2-2, L2-3)**; the interrupt path skips the settle wait (L3-1) |
| D3 decoys and the stages `isolation`, `egress`, `paths`, `classes`, `limits` | **not built** | verified: the 32-file diff holds no decoy, no stage class, no `ClassesEvaluation` or `ResumabilityEvaluation` change |
| D4 `faults`, `resumability` and the documents | **not built** | verified: no stage, no ADR 034, Traceability, `doc/plans/profile-verification-stages.adoc` or README change |
| D5 the rest of the 267 closeout | **met** | `SupervisionPassTest.aFailingBeginLogsOncePerGeneration` (a single WARN by constant) and `FileChangeObserverTest.unmappablePathIsMarked` (the NUL path, the JVM-unmappable case) |
| D6 the lock-order read at the head of `plan-marshall-mcp` | **met as "not readable (implementation absent)"** | PM-WATCH-JOB-51 names `5ec68083b`, the remote head the leaf confirmed by `ls-remote`; no `offTrack` or `WorkerProtocol` exists in the code modules or docs at that commit; "none" is refused. **The lock-order question itself stays open: no implementation exists to read** |

The lane's "four of six built, D3 and D4 not built" is **true**. Its "D1(d) statements agree" is **overstated** (L2-1), and
"D2(a) met" holds only for its own fixture (the lane says so in the PR).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`) — reason: the landing repairs
  the 270 blocker and the leaf was the read that settles whether the launch row now works in production code.
- **Orchestrator re-reads:** L2-1 (ADR 032 and `runtime-worker.adoc` text against `StageWorkerJobs.java:305-318`), L3-1
  (`:305-318`, `:355-367`, `SubprocessJobRunner.java:1240-1252`), L3-4 (`:380-406`) and the existence of two `start()` calls
  in `StageWorkerJobsTest` (`:60`, `:138`; that both are refusal tests is the leaf's reading). The other points are the leaf's
  own and are recorded as leads, not re-read.
- **Verdict:** layer 1 findings (minors and infos); layer 2 findings (two majors, minors); layer 3 findings (one major, minors).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (info) | D1(b) leaves open how a compiled task holds; the lane chose a prompt sentence ("keep running until you are stopped"), which cannot enforce a hold and sits beside "End your answer with a line MARKER" | checked | confirms | `StandardStages.java:62` |
| L1-2 (minor) | D2(a) asks a test that fails when "the read bound is not enforced"; the bound belongs to the assembly's `StreamFacts` seam (ADR 033), so the Done-when cannot be met by production code in this repository | checked | confirms | `SettingsStubProviderTest.java:114` |
| L1-3 (info) | the spec's Expected Surface lists `SupportedVersions` under pm-runtime; it lives in pm-core | checked | confirms | `SupportedVersions.java:36` |
| L1-4 (info) | D6 premise "the `offTrack` implementation lives in the assembly" is refuted at `5ec68083b`; the spec's three verdict states have none for "readable, implementation absent" | checked | refutes | `doc/implementation-watch/job-runtime.adoc:771` |
| L1-5 (minor, not shown by reading) | D3 was cut as well as D4 (the spec named D4 as its cut line); the PR says only "not implemented" and the reason is in the lane's progress record, which was not opened | not_shown_by_reading | none | — |

**Layer 1 verdict:** findings — 5 (two minors, three infos).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `StageWorkerJobs.java:310-311`, `StageJobOutcome.java:33`, `StandardStages.java:203`, `SettingsStage.java:98-108`, `StageFacts.java:209-223`, `SettingsEvaluation.java:78-80` | `launchEvaluatorPassesOnTheAdapterEnd` (real `WorkerJob.await`; its `settled()` fixture pairs `outcomeRow(7)` with `CANCELLED`, the real row is 2), `oneMeasuredTimeoutDoesNotSettleASecondKey`, `timeoutThatIsNoMeasureFails`, `invalidSettingsTimeoutsAreNoMeasure`, `SettingsCodesSpecificationParityTest`; **the pm-core `measuredTimeout() > 0` rule has no pm-core test** (L2-4) | **ADR 032 `:51-52` and `runtime-worker.adoc:565-569` say a graceful SIGTERM exit "keeps the settled fate `SUCCEEDED` ... not in a second outcome"; the code settles `CANCELLED`, maps it to `ENDED_AT_HELD_WAIT` and `aGracefulExitAfterTheSigtermCounts` asserts exactly that** (L2-1) | checked |
| D2 | `SettingsStubProviderTest`, `FileChangeObserverTest`, `WorkerActivityPumpTest`, `SupportedVersionsTest`, `StageRunnerTest`, `StageWorkerJobsTest` | slow-stream: the reported mutation removed the fixture's own `setReadTimeout`, so no production defect can fail it (L2-5); the WARN-once, `repeating`, `SupportedVersions`, throwing-cancel and cancel-settle tests can fail; **`StageWorkerJobs.start()`'s success path is never exercised** (L2-2); the relay guard has no test (L2-3) | `SupportedVersions` and its test in pm-core (spec surface drift, explained by D1) | checked |
| D3, D4 | none | none | none: nothing leaked into the diff | checked |
| D5 | `SupervisionPass.java:118-124`, `FileChangeObserver` | both tests can fail (constant-asserted single WARN; NUL-path marker) | none | checked |
| D6 | PM-WATCH-JOB-51 (`job-runtime.adoc:773-790`) | none | none | checked |

- L2-1 (**major**, re-verified) ADR `runtime-worker/032` `:51-52` and `runtime-worker.adoc:565-569` state the graceful-exit fate as `SUCCEEDED` in the same paragraph that says an end the runtime asked for is `ENDED_AT_HELD_WAIT`; the code does the second (`StageWorkerJobs.java:310-311`). ADR 033, the adapter Javadoc and the PR say `CANCELLED`. D1(d)'s Done-when ("ADR 032, ADR 033, `runtime-worker.adoc` and the Javadoc agree with the code in one commit") is **not met**.
- L2-2 (**major**) `StageWorkerJobs.start()`'s success path is never exercised: the only `start()` calls are at `StageWorkerJobsTest.java:60` and `:138`, both refusal tests (the leaf's reading). The launch-only hold (`StageWorkerJobs.java:132-133`), the `heldWait(holdWait, budget minus startup)` and the default settle are untested; dropping the `LAUNCH.equals` condition at `:132` leaves every test green, so the CodeRabbit major ("non-launch stages got the hold task") is pinned for the task text only (`StandardStagesTest.java:74-76`).
- L2-3 (minor) the PR says "a throwing `streamFacts.read` / relay observer fails its stage"; only the stream reader has a test (`aThrowingStreamReaderFailsTheStage`); the relay guard (`StageWorkerJobs.java:398-405`) has none.
- L2-4 (minor) the pm-core half of D1(c) (`measuredTimeout() > 0`, `SettingsEvaluation.java:78`) has no pm-core test: `StageEvaluationsTest:143-185` has no zero or negative case, and reverting to `timeoutMillis != null` passes every test.
- L2-5 (minor) `SettingsStubProviderTest.slowProviderStreamsPastTheReadBound` (`:114-197`) can fail only for its own fixture; its "without measure fails" arm duplicates `SettingsStageTest`. The lane's PR admits the seam is the assembly's.
- L2-6 (info) claims (b), (c), (d) parity, (f), (g), (h) runner part, (i) and D3/D4 "not built" hold; every changed file is explained by D1, D2, D5 or D6.

**Layer 2 verdict:** findings — 6 (two majors, three minors, one info).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `StageWorkerJobs.java:313-316` (`await`), `:357-365` (`cancel`), `SubprocessJobRunner.java:1243-1249` (`awaitSettled`) — re-verified | a thread interrupt during a held wait or a settle | `await` re-sets the interrupt flag and calls `cancel()`; `cancel()` calls `awaitSettled(CANCEL_SETTLE)`, whose `Future.get` throws `InterruptedException` at once on an interrupted thread and returns empty, so **no settle wait happens** and `StageRunner` deletes the probe workspace (`StageRunner.java:65`) while the worker may still be in its SIGTERM grace. `anInterruptedWaitCancelsTheWorker` (`StageWorkerJobsTest.java:95-117`) mocks `awaitSettled` and cannot see it. Reachability in the assembly depends on the unwired caller | **major** |
| L3-2 | `StageWorkerJobs.java:357` | `awaitSettled(CANCEL_SETTLE)` times out with no settlement | `cancel()` returns `true` and the workspace is still deleted under a worker the supervisor has not confirmed ended (a stuck process beyond grace plus 10 s) | minor |
| L3-3 | `StageWorkerJobs.java:199` | exit 0 with no signal after `sigtermSent`; exit 143 | `heldWaitEnd` credits exit 0 without checking that the record's fate is the cancel (a worker that exited 0 on its own in the narrow window is credited as "exited on SIGTERM"); a graceful non-zero exit reads as did-not-exit. Only 0 counts, narrower than the spec's "an exit within the grace" | minor |
| L3-4 | `StageWorkerJobs.java:380-406` (`streamFacts`, `relayLeft`) — re-verified | a throwing seam | production code **catches `RuntimeException`** in two places; CLAUDE.md bans it unless a specification names the handler, with a reasoned `@SuppressWarnings`: the suppression used is `java:S112`, a rule about throwing, plus a `cui-rewrite:disable` comment; the failure is swallowed with no log, so the operator sees a failed stage with no cause. Behaviour meets D2(e) (the stage fails, not the run) | minor |
| L3-5 | `StandardStages.java:62` | a real headless harness | `HELD_TASK` is a new compiled task text no ADR or guide records; a headless model ends its answer at once, the cancel is refused, `sigtermExitedInHeldWait` stays null and `launch` fails on the missing measure: a conservative failure, not a false pass. Whether any real harness holds on this sentence needs a live run | minor (not shown by reading) |
| L3-6 | `StageFacts.java:195` | none | `settingsTimeoutMeasured()` has no production caller, says "measured" for any positive value and ignores the budget, so it can disagree with `settingsTimeoutMillis(key)` | minor |
| L3-7 | `StageFacts.java:92, 218-221` | a facts producer other than the adapter | the settings map is only `Map.copyOf`'d: keys are not bounded in length or count (unlike environment names and figures), a null value throws an NPE in the seam's builder which the adapter's catch hides; the over-budget rule applies only when `settingsBudgetMillis` is set (the adapter sets it) | minor |

**Layer 3 not shown by reading:** L3-5 (a real harness), whether a real harness exits 0 or 143 after SIGTERM within the
grace, and whether the interrupt-path skip (L3-1) is reachable in the assembly (the adapter has no production caller here).
The 270 blocker itself is **fixed by reading**: no false pass of the launch row was found.

**Layer 3 verdict:** findings — 7 (one major, six minors). **Reported to the operator at once; none is fixed inline.**

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | never catch generic `Exception`/`RuntimeException`/`Throwable`; a named last-resort handler carries a reasoned `@SuppressWarnings` | deviates | `StageWorkerJobs.java:383-390, 397-404` (L3-4) |
| CLAUDE.md § Code Standards | absence is `Optional`, never a `@Nullable` return | deviates | private `@Nullable Boolean` helpers (`:199, 398`); the public `WorkerJob.exitCode()` / `signal()` follow the existing `StageJob` interface (`StageJob.java:43, 47`) and D2(d) |
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | conforms | `StageFacts` (11) has it; `JobLimits` (3) keeps its constructor |
| CLAUDE.md § Code Standards | a class of only static methods is a `@UtilityClass` | conforms | `StageJobSupport` now is |
| CLAUDE.md § Code Standards | every logged `LogRecord` asserted by its constant with `LogAsserts` | conforms | `FileChangeObserverTest.java:938`, `SupervisionPassTest.java:446`; no new record |
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms (sampled) | not scanned mechanically |
| CLAUDE.md § Code Standards | no new hand-written double; EasyMock only | conforms | inline lambdas for the single-method `Relays` seam only |
| CLAUDE.md § Code Standards | test data from generators; a literal only where it is the contract | conforms | contract literals only |
| java-core | a resource is opened in try-with-resources | deviates (test only) | `SettingsStubProviderTest.java:158-163, 180-190` disconnect on the success path only |
| java-core | a catch that logs and continues with a default hides the failure | deviates | L3-4 |
| junit-core | a constant mirroring production state goes stale | deviates (low risk) | `SupportedVersionsTest.java:31` `MAX_RANGE=64` mirrors the private constant; pinned by behaviour |
| junit-core | a test that cannot fail for a production defect is vacuous | deviates | L2-2, L2-5 |
| Plan spec D1(d) | ADR 032, ADR 033, `runtime-worker.adoc` and the Javadoc agree with the code | deviates | L2-1 |

## Minors kept here (no deliverable)

Per the default profile, only majors become deliverables; the minors and the infos stay in this record unless a plan that
carries the majors takes them as residue.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L2-3, L2-4, L2-5 | minor | `StageWorkerJobs.java:398-405`, `SettingsEvaluation.java:78`, `SettingsStubProviderTest.java:114-197` |
| L3-2, L3-3, L3-4, L3-5, L3-6, L3-7 | minor | see Layer 3 |
| L1-1 to L1-5 | minor / info | see Layer 1 |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none).
- Duration: not measured by the lane.
- Anomalies: CodeRabbit refused on quota at 09:02Z and 10:43Z; the operator chose to wait and CodeRabbit reviewed `39b0fdc28` at 14:54Z after the 90-minute floor; the lane records that it used shell file reads, `grep`, `ls`/`wc`/`date`, `git show`/`git ls-tree` and four `git grep` calls where the lane forbids them ("recorded as rule breaks of this run"); the early builds fell back in-process (8) then ran routed (4).

## Routing and Merge Behavior

- Review: `coderabbit` (required, `quota_limited`): one major (non-launch stages got the hold task) and seven minors, seven fixed in `e792c53bb`, the eighth answered as D1(d)'s requirement, all threads resolved; `sourcery` quota-limited, not gating. Re-read with `runbook_lane review-gate --pr-number 791`: 0 unresolved threads, 0 body findings, `merge_allowed: true` — equal to the landing. `review_body_findings_handled` (0 of 0) is not re-verified from the progress file.
- CI/merge: merged through the merge queue as `233f924eb`; the lane merged `origin/main` `928b4f6a6` and then `48b0297aa` into the branch; build and integration tests green at `a761a6a8d` per the lane.
- Sonar: `sonar_open_new_issues=0` is the lane's; not re-verified at the merged head.
- Collisions: none recorded with 273 or 203 at merge; the gate predicted four shared files with PLAN-V2-273 (`SubprocessJobRunner`, `RuntimeLogMessages`, `Traceability`, the watch), which the lane did not need to resolve.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-V2-272 --status shipped`
- [x] row `pr` stamped — `#791`
- [x] row `landing` stamped — `landings/PLAN-V2-272.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-v2-272-profile-verification-launch-and-decoys`
- [x] epic.md reconciled: the 272 landing entry, the 270 Open Defect closed as delivered, the new 272 Open Defect
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated; the message and the pair archived

## Follow-Ups

- **D3 and D4 (not built) and the two majors (L2-1, L2-2) and the layer-3 major (L3-1)** are the remainder of the verification-profile work and carry one more plan: a successor that takes D3 and D4 verbatim from this spec and adds the majors and the minors as residue. The default profile reports a layer-3 defect at once and stages it only on the operator's word; no staged plan fits (259 is a held parity-pin closeout, 141 and 78 are unrelated, 273 is the git-metadata advance).
- The 270 blocker is **resolved by reading** (the launch row now passes through the adapter).
- Owed in `plan-marshall-mcp`: the production caller of `StageWorkerJobs`, the `StreamFacts` and `Relays` seams, and the lock-order question, for which no implementation exists at `5ec68083b`.
