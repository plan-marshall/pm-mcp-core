envelope_version=1
sender_type=plan
sender_id=rb-v2-222-runtime-self-watch-heartbeats-and-thread-dump
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-01T18:29:55Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-222-runtime-self-watch-heartbeats-and-thread-dump
epic=pm-mcp-core-m2-m4-v2
pr=#700
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Deliverables

Standing rules: r7, R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20 (read in full at the start; R21 binds the orchestrator, not this plan).

**D1 — the specification says what the settled design is.** Met. Order `none` (documents). `timeouts/02` states `periodic-sweep-interval` as the sweep multiple times the heartbeat threshold, both included from `self-watch.properties` through tags, and `heartbeat-threshold` likewise, with "the periodic sweep stamps on every tick, a tick being half the threshold"; `runtime-lifecycle/01` names the period as derived and says the sweep stamps on every tick and runs its steps once the period has passed; the stall-clocks package text drops the drift and "No heartbeat stamp is built yet". Evidence: `git grep -n "3600. between two runs of the runtime's periodic sweep" -- doc/specification` found one line at `0a47c6ca` and none at the merged head. Commit `2e93e93c`. The PR body lists the documentation sentence owed outside the repository.

**D2 — the failing tests first.** Met. Order `test-first`. `RuntimeSelfWatchTest` cells (a)–(g) and `PeriodicSweepTest` cells (h)–(i) were written and seen failing against the unimplemented code at `d8610380` (types and constants only, no behaviour): run `f1378cb1b8a94c93901b26496453cc9a`, 18 tests, 7 failures — `RuntimeSelfWatchTest` 6 of 7 and `PeriodicSweepTest.shouldTickAndRunOncePerPeriod`. Two cells are green in that run and are stated as such: **(c)** is the matched control, which must not red, and **(h)** is a knowledge cell whose values the skeleton carried. Green at the merged head by the full `verify`. Commit `d8610380`; the spec's own parenthetical ("the new types do not exist; the lane adds minimal skeletons so the tests run red and records the failing run id") is the evidence form followed; the detached base tree could not be produced — see Residue.

**D3 — the heartbeats, the seam, the watchdog and the thread dump.** Met. `RuntimeSelfWatch`, `Heartbeat`, `HeartbeatName`, `self-watch.properties`, `PM_RUNTIME-156` with the dump from `Thread.getAllStackTraces()`, `PM_RUNTIME-157` for a failed check; `start()`/`stop()`/`late()`; the age read through the injected awake `Ticker`. Order `test-first` (same cells: red `d8610380`, green by the full `verify`). Tests: `RuntimeSelfWatchTest` (10 cells). Commits `75d99e02`, `b9e46815`, `8fc84747`.

**D4 — the sweep derives its period and stamps between runs.** Met. `PeriodicSweep.INTERVAL` removed; the period is `RuntimeSelfWatch.SWEEP_PERIOD` (threshold × multiple of the properties file); `start(executor)` schedules a tick at half the threshold, every tick stamps the heartbeat, the steps run once the awake time since the last run start has reached the period, the first run one period after the start; `stop()` unregisters the heartbeat; `runOnce(now)` stamps nothing; the four-argument constructor stays and a five-argument overload takes the registry; the ADR records that a scheduled run stamps at the tick alone (ADR `runtime-start/020`, with the read of one project's steps). Tests: `PeriodicSweepTest` cells (h)–(i) plus the unchanged step/skip/failure/stop cells. Order `test-first`. Commit `6ecdd7e9`.

**D5 — the developer guide, the decisions, the watch and the traceability.** Met. Order `none` (documents). `runtime-start.adoc` gains "The Self-Watch" and the updated `PeriodicSweep` rows and sample; ADRs `runtime-start/020`–`023` (the next free numbers against `origin/main`); `PM-WATCH-LIFE-3` rewritten to its remainder with the deletion condition; `doc/Traceability.adoc` PM-ARCH-7 moved the heartbeats and the thread dump into the implementation and kept "not responding" as not implemented; the changed files carry no tool-call markup. Commit `143b2fc4`.

Per-head test runs: `package` at `143b2fc4` (job `e6d6cc50e0bc4cffa267e0b13753f4d1`); `verify -Ppre-commit` at `9450d391` (13 427 tests, job `0a581e2515a344baa9e0b701ba8be7ce`), at `8fc84747` (job `a9a8393680304e45960b2623a2634271`), at the merged `a0317dbc` (job `59ac77ddae174c1fa2cdbb35a85f6695`) and at `a27862ae` (job `501b11da09884ef282eebc1ba1034809`), all green and without rewrite; `verify -pl pm-runtime -am` at `9450d391` (job `b9bddecd6be44ae8b8a04909ef0c600d`).

## Personas and skills

Per step: D1 and D5 `persona-documenter`, D2 `persona-module-tester`, D3 and D4 `persona-implementer`, every self-review round and every review triage `persona-code-reviewer`.
Skills read before the work (R20): `java-core`, `java-null-safety`, `javadoc`, `junit-core` (pm-dev-java), `cui-logging`, `cui-testing` (pm-dev-java-cui), `ref-asciidoc`, `ref-documentation` (pm-documents). Per deliverable: D1 `ref-asciidoc` + `ref-documentation`; D2 `junit-core` + `cui-testing` + `cui-logging`; D3 `java-core` + `java-null-safety` + `javadoc` + `cui-logging`; D4 `java-core` + `javadoc` + `java-null-safety`; D5 `ref-asciidoc` + `javadoc`. `skills added`: none — the surface stayed inside the declared files.

## Hypotheses

- PLAN-V2-220's awake clock: **confirmed**. `de.cuioss.tools.concurrent.Ticker` is the awake clock, used by `SleepSpanObserver` (`SleepSpanObserver.java:61,73`) and `StalledScopeDetector` (`StalledScopeDetector.java:81`); the registry takes it directly.
- `Thread.getAllStackTraces()` in the native image: **not verified here**. It needs the native build of `pm-mcpd` in `plan-marshall-mcp` against the deployed `SNAPSHOT`; owed outside this repository, and the JVM tests do not depend on it.
- The assembly builds the sweep with the four-argument constructor and owns the drive loop: **refuted** at the checkout read (`/home/oliver/git/plan-marshall-mcp` at `a4b5aaf` has neither a `PeriodicSweep` reference nor a drive loop), which is why the wiring is the named follow-up.
- `scheduleAtFixedRate` never runs one task concurrently with itself: **confirmed** at the JDK contract of `ScheduledExecutorService#scheduleAtFixedRate`.
- `03-retention-harness-config.adoc:73` stays true when "pass" means the sweep's run: **confirmed**, `doc/specification/timeouts/03-retention-harness-config.adoc:73`.

## Findings

Self-review round 1 (one sub-agent, `persona-code-reviewer`): 16 findings, 15 fixed and 1 reported not fixed — finding 10 (the stale clock-gap clause of PM-ARCH-7) is another plans' subject under R08, and is recorded under Residue. The fixes landed in `b9e46815` (contain a failed check, cover `late()` and the stop, guards on the two values, docs) and `9450d391` (containment through `exceptionally`, no generic catch after the pre-commit profile marked it).

CI, Sonar and review:
- Sonar at `9450d391`: 5 new-code issues (`java:S3077` on the volatile heartbeat field, three `java:S7467` unnamed-pattern, `java:S1068` on an unused test constant) and a failing quality gate on `new_reliability_rating` — fixed in `950e255b`; 0 issues afterwards.
- CodeRabbit review 1 at `9450d391` (qualifying, marker `kind=reviewed` naming `9450d391`): 8 inline findings, all handled in `8fc84747` and each thread replied to and resolved — a stopped watchdog silencing its replacement (ownership CAS), the `late()` claim in the guide, acknowledging the episode only after the report was written, the virtual-thread limit of the dump (documented, ADR 022), the capturing executor really scheduling, the readiness race in `holdUntil`, and the missing `finally`.
- CodeRabbit review 2 at `8fc84747`: 2 findings handled in `a27862ae` — the ADR's claim that the drain calls `stop()` (no code here does; wiring named as follow-up) and `watchdogAlive()` reading the reference `stop()` clears (now the last started thread).

## Reviewers

- `coderabbit` (required, `review_complete_after_handling`): triggered 2026-12-01T14:32Z; reviewed `9450d391` with a qualifying marker naming that commit; findings handled; a second review on `8fc84747` raised two findings, handled in `a27862ae`; no re-trigger posted for the later heads, per the exemption, and `review-gate` confirms a qualifying review exists.
- `sourcery` (optional): refused on its own quota ("250,000 diff characters for the last 7 days"); it later published an "Approved." assessment at `950e255b`; it gates nothing.
- `review-gate` at the merge head `a27862ae`: `merge_allowed: true`, `all_handled`, 0 unresolved threads, 0 body findings.

## Operator questions

1. "PLAN-V2-222 (settled L6: 60 s heartbeat threshold, sweep period = M × threshold). Which multiple M should the periodic sweep period be?" — options "M = 60 → 3600 s (Recommended)", "M = 30 → 1800 s", "M = 10 → 600 s"; selected "M = 60 → 3600 s".

No free-text operator messages beyond that selection.

## Rule check

- `guard: none on this harness (unenforced)` — the resolve result reports `guard: none`, so the enforcement count is not taken from a guard log. Counted from the run's own actions: every script call went through `python3 .plan/execute-script.py`; every build through the resolved `build` commands; every CI action through `ci`; no `gh`/`glab`, no `javac`, no direct test binary, no `python3 -c`, no `sleep`, no shell file read (a `grep` was used only inside the e.g. `ci`/maven verbs, never to read a repository file), one command per call, no `&&`, `;` or pipes.
- Every routed build: 21, all `daemon_longpoll`, no `in_process_fallback`, no launch-fault retry, no `killed` job. One early build (`99e461abe8ee433ba1806341e178d4ed`) was submitted without `--project-dir` and ran in the main checkout; it was re-run with the flag, and one `verify` (`e7c5d8269d2a4cdaadd3b51723fe69de`) ran against a tree I then changed, so it is recorded as superseded and is not cited.
- Operator messages: one question call, the multiple, answered; no model switch.
- No restart, no killed sub-agent, no re-dispatch.
- The spec was read from the ledger worktree (`spec_source: ledger_worktree`); no `spec_differ` marker was reported.
- `executor-skew`: `match` (executor 0.1.2216, lane 0.1.2216).
- Every Done-when was graded against the artifacts above; the two cells green in the red run are stated as such rather than counted as red.

## Build server

Setup preflight `ready` (registered). Every build of this run was submitted to the daemon and ran `daemon_longpoll`: 21 builds, no `in_process_fallback`, no `degraded`, no `executor_absent_from_worktree` (the worktree carried its executor from creation), no launch-fault retry, no `killed` job. `runtime_stamp_reason`: none reported.

## Residue

- The detached base tree for the `fails at 0a47c6ca` clause answered `executor_in_worktree: absent` ("generation exited 0 but wrote nothing new; copy-from-main is disabled for this caller"), so per the lane it was not used as evidence and was removed cleanly; nothing is owed for it. The red evidence follows the spec's own parenthetical instead.
- `doc/Traceability.adoc` PM-ARCH-7 still lists the clock gap as not implemented although `SleepSpanObserver` and `BootTimeTicker` are on `main`; that is a stale statement another plan owns under R08 (adding only what this plan implements), and it is reported rather than edited.
- Owed outside this repository, as the PR body states: the `plan-marshall-documentation` sentence "The period and the age are compiled constants, not configuration" (`doc/concepts/runtime-lifecycle.adoc:64`); the assembly wiring of the drive loop's stamp, the registry and the awake `Ticker` in `plan-marshall-mcp` (R16 item 2); and the native-image confirmation of `Thread.getAllStackTraces()` (ADR 022).
- The status report "not responding" that consumes `late()` belongs to the package `runtime-control` (PM-WATCH-LIFE-3's remainder).
