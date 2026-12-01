# Landing Analysis: PLAN-V2-222 — The runtime self-watch: heartbeats, the watchdog and the thread dump

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #700 (squash-merged as `4139905a`, runbook lane, plan `rb-v2-222-runtime-self-watch-heartbeats-and-thread-dump`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-12-01 (sixty-second run) after the claims of the inbox message `rb-v2-222-runtime-self-watch-heartbeats-and-thread-dump-001.md` were checked against git, the pull request and the code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. The specification says what the settled design is | shipped-as-specified | `timeouts/02` rows `periodic-sweep-interval` (derived, sweep multiple times the heartbeat threshold, both included from `self-watch.properties`) and `heartbeat-threshold` (the sweep stamps on every tick, a tick being half the threshold); `runtime-lifecycle/01` Periodic Sweep and Runtime Self-Watch; the stall-clocks package text drops the drift and "No heartbeat stamp is built yet". `git grep "3600. between two runs of the runtime's periodic sweep"` finds nothing at `4139905a` |
| 2. The failing tests first (cells a to i) | shipped as test content; the red run is the lane's statement (unchecked); cells (c) and (h) were green in it and the lane says so | `RuntimeSelfWatchTest` (9 `@Test`, the landing says 10), `PeriodicSweepTest.shouldDeriveThePeriodFromTheSelfWatchProperties`, `shouldTickAndRunOncePerPeriod`; two of those cells cannot fail for the clause they name (layer 2) |
| 3. The heartbeats, the seam, the watchdog and the thread dump | shipped-as-specified | `Heartbeat.java`, `HeartbeatName.java`, `RuntimeSelfWatch.java` (daemon platform thread `pm-runtime-self-watch`, one WARN `PM_RUNTIME-156` per late episode, `PM_RUNTIME-157` for a failed check, `late()`), age read through the injected awake `Ticker` |
| 4. The sweep derives its period and stamps between runs | shipped-as-specified | `PeriodicSweep.INTERVAL` removed, period `RuntimeSelfWatch.SWEEP_PERIOD`, tick at half the threshold, first run one period after the start, `runOnce` stamps nothing, the four-argument constructor stays |
| 5. The guide, the decisions, the watch and the traceability | shipped with two small gaps | `runtime-start.adoc` "The Self-Watch", ADRs `runtime-start/020` to `023`, PM-WATCH-LIFE-3 rewritten to its remainder, PM-ARCH-7 in `Traceability.adoc`; ADR 021 is linked from neither the guide nor the README |
| Done-when (no behaviour change outside the spec, gates, Sonar) | the lane's statement; Sonar re-read by this analysis (below) | |

The 20 changed files of the squash commit lie inside the spec's Expected Surface.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the landing against the merged code (`git show 4139905a:…`, `git diff a1cbf882 4139905a`), no build, no test, no write. The orchestrator re-read at their lines the decisive points recorded here as `checked`: `RuntimeSelfWatch.java:196-204` (the `running` guard and the containment), `:279-285` (the arguments of the WARN), `PeriodicSweep.java:126,136-147` (the anchor, the tick), `RuntimeLogMessages.java:1321-1322` (the template), `RuntimeSelfWatchTest.java:204-221` (the stopped-watchdog assertion) and `PeriodicSweepTest.java:353-391` (cell i).

**Layer 3 defects: none.** The watchdog lifecycle (synchronized `start`/`stop`, the ownership `compareAndSet` that a replacement survives), the stamp/check/report races (all state under the handle's lock, the dump rendered outside it), the age arithmetic, the one-dump-per-episode rule with acknowledgement after the write, the tick arithmetic and the three ADRs hold against the code.

**Layer 2 (two majors, a test that cannot fail for the clause it names):**
- **L2-1:** the assertion "a stopped watchdog must write nothing" (`RuntimeSelfWatchTest.java:204-221`) is vacuous: the first `check()` already dumped and acknowledged the episode, so deleting `if (!running.get()) return;` (`RuntimeSelfWatch.java:196-198`) leaves it green.
- **L2-2:** cell (i) pins "no run before the period" but not "since the last run": deleting `lastRunNanos = now;` (`PeriodicSweep.java:145`) makes the sweep run on every 30 s tick after the first period and every cell stays green.
- Minor: the injected clock starts at 0 so the start-time anchor (`:126`) is unpinned (L2-3); no unit test of the registry-less four-argument sweep, the `current != null` guard (`:139`) is unpinned (L2-4); no test lets the watchdog thread itself call `check()`, and the daemon flag, the thread name, the ownership CAS and the restart are unpinned (L2-5); the threshold boundary `age == threshold` (`Heartbeat.java:130`) is unpinned (L2-6); the retry of an unacknowledged episode after a failed dump is unpinned and `survivesAFailedCheck` never asserts the cause (L2-7); the log records are asserted by identifier count and text literal, not by constant through `LogAsserts`, and `<never stamped>` is unasserted (L2-8).

**Layer 3 (minor, wording and hardening):**
- **L3-1:** `PM_RUNTIME-156` says "late by %s ms" and is fed the age of the last stamp (`RuntimeSelfWatch.java:281`), not the lateness: a heartbeat stamped 61 s ago reads "late by 61000 ms".
- **L3-2:** "over %s stamp(s)" prints the gap sample count (`:283-285`), stamps minus one and capped at 64.
- **L3-3:** the `CompletableFuture.runAsync(...).exceptionally(...)` containment (`:200-204`, the same idiom in `PeriodicSweep.java:156-160`, `:210-213`) also swallows `Error`s: the repository's "never catch `Throwable`" rule reached by indirection after the pre-commit profile flagged the plain form.
- **L3-4:** `start()` tests the thread reference, not its liveness (`:149-162`); the Javadoc "or whose thread ended" is false after an abnormal death.
- **L3-5:** the `-1` / `>= 0` "never stamped" sentinel (`Heartbeat.java:48,74,160`) assumes a non-negative `Ticker`.
- **L3-6:** "the stacks of every thread" (`RuntimeSelfWatch.java:38`, `RuntimeLogMessages.java:1311-1313`) holds for platform threads only; the runtime uses virtual threads (ADR 022 says so).
- **L3-10:** ADR `runtime-start/020` rejects a stamp at the project boundary on a weak argument: a boundary stamp loses no hang detection (a project blocked on its lock stops the stamps and is dumped), and tick-alone gives a false "late" (a dump and, once `runtime-control` reads `late()`, "not responding") for a healthy run over many projects, while the spec's Periodic Sweep section already lists more steps than the one built.
- Info: the properties comment says "non-negative" where `0` is refused (L3-7); the period quantises to 3600–3630 s (L3-8); the `stamp()` in `tick()` is outside the containment of `scheduledRun` (L3-9); an interrupt during an in-flight dump write (L3-11); two concurrent checks can double-dump (L3-12); fixed-rate catch-up bursts add 0 ms gaps (L3-13); the class Javadoc of `PeriodicSweep` and ADR 021's consequence are unconditional or incomplete (L3-14); nothing in this repository calls `start()`/`stop()` or stamps `DRIVE_LOOP`, so the feature is inert until the assembly follow-up and two wiring rules (register `DRIVE_LOOP` at its first pass, stop the sweep on the drain) belong in the guide (L3-15).

**Layer 1 notes:** more of `PeriodicSweepTest` changed than "the two cells" (the `CapturingExecutor` helper, two contained-failure cells, one text literal), necessary and acceptable (L1-2); the landing says 10 cells, the file has 9 (L1-3); only the package-private constructor takes a `Ticker` (L1-4); ADR 021 is linked from nowhere (L1-5); the stale clock-gap clause of PM-ARCH-7 is still in `Traceability.adoc`, as the landing reported (L1-7).

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27). `plugin_version` is `unknown` too.
- Harness and model: `opencode`, `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2216` (executor skew `match`). `deliverables_done=5` of 5.
- Builds: 21 routed builds, all `daemon_longpoll`, no fallback, no killed job; one build ran without `--project-dir` in the main checkout and was rerun, one `verify` ran against a tree changed afterwards and is not cited (the lane's statement).
- Anomalies: (1) two cells were green in the lane's red run, (c) the matched control and (h) a knowledge cell; the lane says so. (2) The detached base tree for the "fails at `0a47c6ca`" clause could not be produced (`executor_in_worktree: absent`); the red evidence follows the spec's own parenthetical (skeleton commit `d8610380`). (3) Sonar flagged five issues and a failing quality gate on `9450d391`, fixed in `950e255b`. (4) One operator question (the sweep multiple), answered M = 60, the recommendation.

## Routing and Merge Behavior

- Review (the landing's numbers, `unresolved_review_threads=0`, `review_body_findings_total=0`): CodeRabbit (required) reviewed `9450d391` with 8 findings and `8fc84747` with 2, all handled and resolved; Sourcery refused on its quota and later approved `950e255b`; `review-gate` at the merge head `a27862ae` answered `merge_allowed: true`, `all_handled`.
- CI/merge: PR #700 `state: merged`, `merge_commit_sha 4139905a628a6c686da9a1c4a6af0d55b06a1197`, head branch `feature/v2-222-runtime-self-watch-heartbeats-and-thread-dump`, base `main`; on `origin/main` after the ledger land #699.
- Sonar (re-read by plain HTTP, `pullRequest=700`): `0` open issues, quality gate `OK`; the landing's `sonar_open_new_issues=0` agrees.
- Completeness: `landing-check` is `complete: false` with `missing_keys: total_tokens, plugin_version` (the recurring E27 pair), recorded in `epic.md` as an Open Defect; the landing is reconciled in full.

## Reconciliation Actions

- [x] row `status` → `shipped` (the row was `running`, recorded on the operator's word)
- [x] row `pr` stamped `#700`
- [x] row `landing` stamped `landings/PLAN-V2-222.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-222-runtime-self-watch-heartbeats-and-thread-dump` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and the findings, queue annotation for PLAN-V2-242, the Decisions line
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-222-runtime-self-watch-heartbeats-and-thread-dump-001.md` archived, then the pair of PLAN-V2-222 archived

## Follow-Ups

- L2-1 to L2-8, L3-1 to L3-10, L3-14, L3-15, L1-5 and the notes of L3-7 to L3-9: staged as **PLAN-V2-242** (WS-10, closeout of 222, four deliverables, two ask-at-refine questions: whether the generic containment is confined (A) or recorded as deliberate (B); whether the sweep stamps at the project boundary (A) or stays tick-alone with an honest ADR (B)). No staged plan owns the runtime self-watch, so the leftovers went into one regular closeout plan.
- Owed outside this repository (the landing's own list, verified against the code and the ADRs): the sentence "The period and the age are compiled constants, not configuration" in `plan-marshall-documentation` `doc/concepts/runtime-lifecycle.adoc:64`; the assembly wiring in `plan-marshall-mcp` (the drive loop's stamp of `DRIVE_LOOP`, the registry with the awake `Ticker`, `start()`/`stop()`, `PeriodicSweep` built with the registry; owner-register E34); the native-image confirmation of `Thread.getAllStackTraces()` (ADR 022). The status report "not responding" belongs to the package `runtime-control` (PM-WATCH-LIFE-3's remainder).
- Reported to the operator at once: none (no layer-3 defect a caller can reach; the feature is inert until the assembly wires it).
