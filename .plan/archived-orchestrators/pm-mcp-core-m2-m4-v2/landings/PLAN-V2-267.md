# Landing Analysis: PLAN-V2-267 — the closeout of PLAN-V2-150 (D1, D2 and D4 shipped; D3 shipped without its evidence clause; residue staged in PLAN-V2-148 D7)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #761 (merge commit `ffc5eacde`, 2026-12-05T21:31:42Z)

> Landing record, written by the `analyze` verb on 2026-12-05 (twenty-fifth pass) from the lane's landing message
> `rb-v2-267-...-001` (a lead, not a fact), the merged diff read at `ffc5eacde` (31 files, +2023 -244), the PR's review
> numbers re-read through `runbook_lane review-gate --pr-number 761`, and one read-only three-layer leaf
> (`execution-context-level-3`, `orchestrator.analyze`). The decisive points were re-read by the orchestrator at their
> lines. The harness is `opencode` with `guard: none`, so no guard log is evidence; the message's build job ids were not
> re-run. The message is incomplete: `total_tokens` and `plugin_version` are `unknown`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the attempt start and the counting (a) to (e) | shipped-as-specified | all sixteen tests the message cites exist in the diff and assert what it says; baseline at the hand-over `SupervisorCalls.java` (offer path) → `WorkerSupervisor.taskOffered` → `SupervisionPass.begin` → `WorkerActivityPump.begin`; the operator's answer to question 1 (A) is documented as ADR `runtime-worker/029` |
| D2 — the trust boundary (a) to (f) | shipped-as-specified | bounded inventory read (`readBounded` shared by both git reads), the `=` driver, the `extensions.worktreeConfig` key and its bare spelling refused, `--ignore-submodules=all`, the environment as an allowlist, `digest` answers unreadable for an unmappable path, a take capped at 4096 paths and 2000 ms with a 30 s back-off, one hooks directory per daemon; ADR 028 and `01-profile-schema.adoc:315` state what is neutralised and what is refused |
| D3 — the claims no test pinned (a) to (f) | **shipped, evidence clause not met** (the lane says so itself) | the tests of (a), (b), (c), (e) and (f) exist and are green; the Done-when's "fails on the scratch mutation, a log id each" was reasoned by reading except where a failing run is named (`retryAfterTheReportThrewAppendsOnce`, `cappedTakeObservesAPathThatAppears`). Gaps in the tests themselves are under Layer 1 |
| D4 — the statements | shipped-as-specified, with named residue | `PM-WATCH-DISP-68` rewritten as (file, test) pairs, `PM-WATCH-JOB-48` links back, `worker-activity.adoc` Remaining, the `package-info`, the `Optional` collection elements gone, `PM_RUNTIME-160` (next free WARN id) documented and asserted in four tests; the once-only claim holds only for the `dead()` sites (Layer 3) |

The diff is 31 files, far under the valve's 90. Files outside the spec's Expected Surface: the landing names `WorkTreeDigest.java`, `ChangeLedgerRecord.java`, `SupervisionPassTest`, `ActivityEventMapperTest`, `ProfileValidatorTest` and `EndpointProfileValidatorTest`; it does **not** name `ActivityEventMapper.java` (a production change: the malformed-escape `resolve`, which makes the code match `core-profile/017`, D3(f)) nor the supervisor files `SupervisionPass`, `SupervisorCalls`, `WorkerSupervisor` and ADR 029, which the spec's HYPOTHESIS line covers. Declared and unchanged: `WorkTreeStatus.java`, `OffTrackScenarioTest`, `ActivityRecorderTest`, `MetricsStoreTest`, `core-profile/017`.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf — reason: reading merged code is the depth the Dispatch Decision Rule exists for.
- **Verdict:** layer 1 findings (5 minor); layer 2 findings (2 major, 6 minor); layer 3 findings (1 major, 1 major lead, 9 minor).
- **Orchestrator re-reads** (at `ffc5eacde`; the main checkout's `HEAD` equals it): `ActivityRecorder.java:128-196` and its diff; ADR `runtime-worker/026` lines 26-27, 40-46 and 60-70; `WorkerActivityPump.java:120-150`; `SupervisorCalls.java:100-185` (`waitOpened` is `synchronized`, the baseline is taken inside the answer); ADR 029 lines 31-68; the guide `runtime-worker.adoc:931-951`; `01-profile-schema.adoc:315`; the review numbers.

### Layer 1 — Specified

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L1-1 | D1(d): the `./`-prefixed spelling of the harness pointer, which the spec names, has no test; only an absolute path and a `nested/../x` path are tested. A symlinked working directory against a real-path pointer is not normalised | checked, minor | `FileChangeObserver.normalise`, `absoluteHarnessPathIsNormalised`, `parentSegmentsAreNormalised` |
| L1-2 | D2: no test for the 2000 ms time cap, the 64-driver refusal, `digest` of an unmappable path answering unreadable, the hooks directory creation or the back-off expiry | checked, minor | the test-method list of the diff names none |
| L1-3 | D3(d): the "A, B, A" case of `failingAgain` is by failure signature, not by `worktree_sha`; the failed-test identities are literals (`src/A.java#testA`), not generator values | checked, minor | `OffTrackDetectorTest.failingAgainTreatsUnavailableDigestsAsDistinct` |
| L1-4 | D3(c): the `Source.RUNTIME` refusal asserts only `IllegalArgumentException`, not the reason, against the spec's R20 line | checked, minor | `ActivityEntryValidationTest.source` |
| L1-5 | D3(e): the L9 comparison is tested for the finish path only (`retryWithAnotherEndAppendsItsOwn`); `closeTracked` answers a kept end of any reason and has no test | checked, minor | `WorkerActivityPump.closeTracked` |

**Layer 1 verdict:** findings — 5 minors. All sixteen cited tests exist. D3's "fails on a scratch mutation, a log id each" is shown for the two tests that name a failing run and for `failingAgainTreatsUnavailableDigestsAsDistinct` (three unavailable rows give 1 instead of 3 when the line is reverted, by the leaf's reading); for the rest it is not shown by reading. The gaps are staged (PLAN-V2-148 D7 (c)).

### Layer 2 — Implemented

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L2-1 | **ADR `runtime-worker/026` is stronger than the code and was not amended.** Decision (`:42-44`) says the recorder reads the journal for an `attempt_end` of the attempt and "answers it when it exists"; Consequences (`:66`) says "an attempt carries one `attempt_end` however often its completion is retried". `ActivityRecorder.committedEnd` now answers only an end of the retry's own reason (`end.equals(entry.end())`, `:185-190`), and `retryWithAnotherEndAppendsItsOwn` asserts two ends. The ADR is not among the 31 changed files: R14 (the ADR of a changed rule agrees in the same commit) is broken. The ADR's own amendment line (`:26-27`) says "compares it with its own", so the file contradicts itself | checked, **major** | `ActivityRecorder.java:185-190` and the diff of that file; ADR 026 `:26-27`, `:42-44`, `:66` |
| L2-2 | **The coupling "no baseline, no log read" is stated nowhere** (`WorkerActivityPump.pump` `:141-144` returns 0 while `observer.hasBaseline()` is false). The guide (`:940`), the sentence at `01-profile-schema.adoc:315` and the `FileChangeObserver` Javadoc say "a take that fails does not disable the attempt: the next take that succeeds is the baseline"; ADR 029 says only that `pump` keeps its own baseline. The one place that says it is a code comment | checked, **major** (a statement that omits the consequence; the consequence itself is in Layer 3) | the five places named |
| L2-3 | `ActivityRecorder.appendEnd` Javadoc says "the journal's last end of the attempt", while `committedEnd` says "any recorded row of that end ... not only the last one" and the code matches any row | checked, minor | `ActivityRecorder.java:135` against `:178-184` |
| L2-4 | `WorkerActivityPump`'s class text says "a retry that names another end appends that one"; `closeTracked` answers a kept end of any reason and appends no `CLOSED` end | checked, minor | the class Javadoc, `closeTracked` |
| L2-5 | `FileChangeObserver`'s class Javadoc says "Nothing is retried"; the same Javadoc, `begin()` and the pump's per-pass `beginAttempt` retry the baseline | checked, minor | `FileChangeObserver` Javadoc |
| L2-6 | `GitWorkTreeStatus`'s class Javadoc says "nothing the worker wrote into the git directory can run"; ADR 028 weakened this to "through the surfaces the observation neutralises or refuses" and names a replaced git binary | checked, minor | class Javadoc against ADR 028 |
| L2-7 | ADR 029 says the hand-over costs "a bounded delay ... by the bound". The code takes two git reads, each with a read bound and a wait bound, plus the digest budget and the previous attempt's tail close: roughly 40 s in the worst case, not one bound | checked as to the code's bounds, **the figure is the leaf's sum**, minor | ADR 029 `:38-39`, `:60-68` |
| L2-8 | `PM_RUNTIME-160` is the next free WARN id (159 existed), documented and asserted by `LogAsserts` in four tests; the metadata-refusal and recheck reasons are not log-asserted | checked, info | `RuntimeLogMessages`, `doc/log-messages/pm-runtime.adoc` |

### Layer 3 — Correct

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L3-1 | **A persistently failing baseline blinds the supervision of the attempt.** `WorkerActivityPump.pump` returns 0 before `log.readLines` while `observer.hasBaseline()` is false (`:141-144`), so no activity entry, no `repeating`/`no_progress`/`edit_churn` signal and no `model_differs` is produced until the close pass reads the tail (`closeTracked` has no such gate). The causes are a refused metadata check (a worker that edits `.git/config` makes it permanent, by the leaf's reading), git exiting 128 on "dubious ownership", or a dead git. The spec's D1(b) offered "state it and log it once" as the alternative to the retry; the code chose the retry and coupled the journal to git's health. `noLineIsReadWithoutABaseline` pins the behaviour, not its consequence | gate **checked**; permanence of the metadata refusal and its reachability by a worker **a lead** (not re-read), major, leaf confidence 65 | `WorkerActivityPump.java:141-144` |
| L3-2 | The hand-over baseline is taken inside `SupervisorCalls.waitOpened`, a `synchronized` method, so every call of every generation waits for it (ADR 029 admits the monitor and states the wrong bound, L2-7). A new lock edge `SupervisorCalls` monitor → pump monitor against the pass thread's pump → recorder → `offTrack` order: an ABBA deadlock if the assembly's `offTrack` path reaches a synchronized `SupervisorCalls` method; not verifiable in this repository | the monitor **checked**; the deadlock **a lead**, confidence 30 | `SupervisorCalls.java:100-185` |
| L3-3 | `GitWorkTreeStatus.readBounded`'s `ExecutionException` path calls neither `backOff()` nor `dead()`; `porcelainLines` and `configuredFilterDrivers` on a `builder.start` `IOException` log `OBSERVATION_GIT_FAILED` with a stack trace on every take and no back-off; a missing git at construction (`resolveProgram` null) is silent. D4's "once" holds for the `dead()` sites only; `dead()` uses a never-reset flag, so a second death of the tree is silent | checked, minor | `GitWorkTreeStatus` |
| L3-4 | `resolveProgram` tests `Files.isRegularFile(base.resolve("git"))`: on Windows `git.exe` never matches, so the observation is silently off there while the allowlist copies `SYSTEMROOT` and `WINDIR` | checked, minor | `GitWorkTreeStatus.resolveProgram` |
| L3-5 | `destroyForcibly()` kills the direct child only; a descendant holding the pipe keeps the reader thread alive (the test's `sleep 30` shows it); stdin is never closed explicitly and the `FutureTask` is not cancelled on timeout | checked, minor | `GitWorkTreeStatus.readBounded` |
| L3-6 | `digest` reads `Files.isRegularFile` then `newInputStream`: a worker that swaps a regular file for a FIFO between the two calls hangs the pump thread on open (the class of D2(a)) | lead, minor, confidence 30 | `GitWorkTreeStatus.digest` |
| L3-7 | `OffTrackDetector.failingAgain`: three unavailable-digest builds count as three different digests and raise `failing_again`; the class Javadoc says "a signal that cannot be measured is not evaluated, never reported as holding". The ledger sentence ("never equals another") is honoured | checked, minor | `OffTrackDetector` Javadoc against the code |
| L3-8 | `SupervisorCalls`: `detection.offered(...)` now takes a fresh instant while `waitClosed(at)` keeps the earlier `at`; the acknowledgement deadline starts later. A behaviour change outside the spec's items, with no test | checked, minor | `SupervisorCalls.java:166-176` |
| L3-9 | `SupervisionPass.begin` catches four exception types and claims "nothing may escape"; the catch block, the once-per-generation WARN and `WORKER_ADVANCE_FAILED` have no test, so the round-1 major fix "an uncaught throw into the transport" cannot be shown to fail on revert | checked, minor | `SupervisionPass.begin` |
| L3-10 | Test quality: `environmentIsAnAllowlist` asserts the removals and three set variables but not `GIT_CONFIG_SYSTEM` or the `PATH` copy; some literals (`"zzz.java"`, `"beyond"`) are partly ordering fixtures; every assertion message read is 20-60 characters | checked, minor | `FileChangeObserverTest` |
| L3-11 | `appendLines` re-registers the harness paths of committed lines of a retried batch (may suppress one later runtime entry for the same path), and takes run per `tool_result` line; both inherent to the approach | lead, minor | `WorkerActivityPump.appendLines` |

## Minors kept here (no deliverable)

L1-1 to L1-5 except as folded into D7 (c); L2-3 to L2-6 are folded into D7 (a) and (b); L3-3 to L3-11 stay here under rule R22 (a minor leaves the record only when it is a blocker, major, false claim or a test that cannot fail). Of them, L3-10 and L3-9 are the nearest to "a test that cannot fail" and are the first to promote if a later landing repeats them.

## Layer-3 defect reported to the operator (profile `default`)

L3-1 is a defect of the merged code, reported at once and **not** staged: a plan is made from it only on the operator's word. The recommendation is in the analysis reply (stop gating the log on the baseline: read the lines, treat the attempt as unobserved by git for the file-change signals only, and log once). L3-2's deadlock is a lead that needs a read of the assembly `plan-marshall-mcp`; it is not staged.

## Conformance to the Project's Own Rules

- **R14** broken once: ADR 026 (L2-1). **R19** the undeclared surface is incomplete (`ActivityEventMapper.java` is not named). "No behaviour changes outside the items" is contradicted twice: the `SupervisorCalls` acknowledgement instant (L3-8) and the `ActivityEventMapper` escape rule (declared by the spec as D3(f)'s subject, so the latter is an explained change). **R10** is met only where a failing run is named. No other rule break was found; the lane's own report lists shell file reads (`tail`, `grep`, `sed -n`, `ls`), which it should have done through the file tools; nothing was written through the shell.

## Metrics and Anomalies

- Review numbers re-read at the merge: 0 unresolved threads, 0 review-body findings, `merge_allowed: true`, equal to the landing's. Sonar `0` as the message says (not re-read from Sonar).
- The lane asked the spec's question 1 itself ("the spec's refine answer was unrecorded"): the spec's staged text held the question and the ledger held no answer; the lane's answer is A. Three further operator questions were asked in the lane (the self-review rounds); the operator authorised four rounds and a short confirmation.
- Build: `verify` 14012 tests, coverage and the `pm-runtime` integration tests green at the merge head `062e0a95e`; one `pm-core` job hit the daemon's 300 s floor and one the learned bound; both were repeated in-process. A `quarkus-alignment` job failed on an external HTTP 429 and passed on the rerun.
- The message's `deliverables_done=3` counts D3 as unmet by its evidence clause.

## Routing and Merge Behavior

The lane merged through the queue after `merge_allowed`; CodeRabbit (required) reviewed `6f8c782bb` and every thread was resolved; Sourcery (optional) two reviews, all replied to.

## Reconciliation Actions

- [x] Landing record written; review numbers re-read.
- [x] The residue staged as PLAN-V2-148 D7 (the ADR 026 amendment, the stated coupling and the corrected delay bound, the tests with their scratch-mutation evidence).
- [x] The row set to `shipped`, the message archived and the pair moved to `queue/archive/`, `plans/archive/`.
- [ ] Operator: decide L3-1 (stop gating the log on the baseline?) and whether the hand-over lock order is read against the assembly.
- [ ] Re-ground PLAN-V2-148 at its outline: its premise on `startWorker` is already marked contradicted.

## Follow-Ups

- PLAN-V2-148 D7 (staged, not emitted).
- A live observation against a real harness stays owed on an operator machine (the watch item).
- PLAN-V2-141 and PLAN-V2-203 are unaffected (they wait on 268).
