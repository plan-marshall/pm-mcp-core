envelope_version=1
sender_type=plan
sender_id=rb-v2-220-clock-gap-and-awake-time-stall-clocks
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-30T21:20:48Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-220-clock-gap-and-awake-time-stall-clocks
epic=pm-mcp-core-m2-m4-v2
pr=#685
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
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

## Deliverables

1. **Specification and schema (D1)** — met; order `none`; grep of `doc/plans` finds no "Open: whether paused is widened"; "sleep" is in `job-runtime/01:171`, `metrics.schema.json:123` and `implementation-watch/job-runtime.adoc:170`; the clock-gap threshold row includes `clock-gap.properties[tag=clock-gap-threshold]`; R10 readers listed (`MetricsSchemaParityTest`, `IdentifierSpecificationParityTest`); commit `dc3718f1`.
2. **Tests (D2)** — met by the operator's explicit "Accept static evidence" selection (2026-11-30): the base tree at `0a47c6ca` could not be created with an executor (twice absent), and `git ls-tree 0a47c6ca` shows the new production and test classes absent, so the new tests cannot pass at the base; they pass at the head (`BootTimeTickerTest` 3, `SleepSpanObserverTest` 11, `PauseSlicesTest` 8, `StalledScopeDetectorTest` 60). Order `none`: no failing run was captured; the failures at base are compile failures, disclosed rather than claimed as assertion failures. Commit `e9916806` and the later test fixes.
3. **The clocks (D3)** — met; order `none`; `BootTimeTickerTest` (present, real reading, monotonic, clock-id map), `SleepSpanObserverTest` (divergence >, < and = the 30 s threshold, bounded ledger, wall step); the `clock_gettime(jint, void*)` descriptor is in `reachability-metadata.json`; commit `a645cac9`.
4. **The hold and the attribution (D4)** — met; order `none`; `StalledScopeDetectorTest` (sleep idle, awake idle, hold open across a sleep, wall jump, progress stamp, stale stamp), `PauseSlicesTest` (sum, paused/deliberate, clipping, merging, empty); the existing stalled-scope cases hold (no assertion changed; the constructor gained the observer and stamp overloads); `ProgressAwakeStampsTest`; commit `b3ff91a4` plus the extension commits `3fb4d57a`, `3461b987`, `977a85ff`, `3b061414`.
5. **Documentation (D5)** — met; order `none`; ADR 019, the developer guide, and the `PM-WATCH-LIFE-4` remainder; commits `ac88dc98`, `d8e0e71a`, `3fb4d57a`.

Build runs (all green): `verify -Ppre-commit` at `3fb4d57a` and `977a85ff` (non-plan rewrites reverted, tree clean; plan rewrites committed as `3461b987`); `verify` at `e8ff3840`, `9672eceb`, `3461b987`, `977a85ff`, `3b061414`, `3a305ab3`; `verify -pl pm-runtime -am` and `verify -pl pm-core -am` at `e8ff3840`; `verify -Pcoverage` at `e8ff3840`, `3461b987`, `977a85ff`. Per-head module tests at `a87aadea` (13191), `3461b987` (targeted), `977a85ff`, `3b061414`; per-head test runs at `e8ff3840` (13191), `977a85ff` (verify), `3b061414` (verify).

## Personas and skills

- D1 and D5: `persona-documenter`; skills `pm-documents:ref-asciidoc`, `pm-documents:ref-documentation`, and `pm-dev-java:javadoc` for D5.
- D2: `persona-module-tester`; skills `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:java-core`.
- D3 and D4: `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`.
- Surface drift: the operator's "Extend the plan with the baseline" added `pm-core` (`ProgressAwakeClock`) and `pm-workflow` (`WorkflowEngine`); no domain skills were configured for those modules beyond the loaded `java-core` standard, and the change follows `pm-core`/`pm-workflow` conventions. Recorded as `skills added: none (the extension's modules carry no configured domain skill), reason: the operator's progress-time baseline extension`.

## Hypotheses

- H1 confirmed: `Ticker.read()` is `System.nanoTime()` (compile against the resolved jar; spec OBSERVED).
- H2 confirmed: Linux `CLOCK_BOOTTIME` 7 / macOS `CLOCK_MONOTONIC` 6, `timespec` two 64-bit members (spec OBSERVED; the real-reading test on Linux and the clock-id map test).
- H3 confirmed: the resolved `cui-java-tools` carries `Ticker` (compile; the observer and the real tests).
- H4 confirmed: the control test was written against the simple formula and the per-scope awake anchor adopted; the exact progress stamp closes its residual.
- H5 confirmed: `MetricsSchemaParityTest` reads members and enumerations, not the `wait_reason` description; the parity tests stayed green.
- H6 confirmed as a repository fact: the assembly constructs the two-argument detector; the overloads stay, and the shared `ProgressAwakeStamps` wiring is owed outside.
- H7 confirmed: the static holder of the method handle compiles and the tests pass.

## Findings

Self-review rounds 1 and 2: M2 (placement tautology) fixed with the injectable wall clock; M3 (package file) fixed; M4 (`idleSeconds` javadoc) fixed; M5 (nullable FFM handle) fixed; L1 (anchor pruning), L2 (bounded-ledger un-subtraction), L3 (wall read order), L4 (clock-id map test), L7 (deterministic wall), L8 (`@Builder`) fixed; L5 `doc/Traceability.adoc` not edited (the spec declares it read-only); L6 (read-fault fallback) a note. H1 (base-sha run) disclosed and covered by the operator's decision.

CodeRabbit: 5 findings at `a87aadea` (watch wording, constructor reading, wall step before first sighting, post-progress awake time, wall-jump test) all disposed of; 2 at `3461b987` (project key, condition raises) fixed/withdrawn; 1 at `977a85ff` (operator composition stamp) fixed in `3b061414`. All 8 body findings carry dispositions; the stale thread `PRRT_kwDOVBd2NM69kCUY` is the operator's explicitly selected named gap for the merge.

## Reviewers

- CodeRabbit (required, quota-limited, `review_complete_after_handling`): reviewed `a87aadea` (5 findings), `3461b987` (2 findings), `977a85ff` (1 outside-diff finding; condition-raise finding withdrawn); its final summary rates the change Low risk and "mergeable". Triggered 12:08, 14:31, 14:57 (rate-limited), 17:49, 19:00. The stale thread 3 comment predates the progress-stamp fix; the operator selected "Merge with the stale thread as the named gap" at `3b061414`.
- Sourcery (optional): triggered at 12:08, rate-limited (5h10m); not gating.

## Operator questions

- Executor skew: executor 0.1.2183 vs lane 0.1.2209; options "Regenerate the executor now (Recommended)", "Stop the run"; selected "Regenerate the executor now".
- Base-sha evidence: the base tree's executor was absent twice; options "Accept static evidence (Recommended)", "Stop the run"; selected "Accept static evidence".
- Review-gate blocker: CodeRabbit refused to mark findings 3 and 4 addressed without a progress-time baseline; options "Stop and report the blocker (Recommended)", "Extend the plan with the baseline"; selected "Extend the plan with the baseline".
- Stale thread: options "Merge with the stale thread as the named gap", "Stop and report the blocker"; selected "Merge with the stale thread as the named gap".

No free-text operator messages.

## Rule check

- Guard: `none` on this harness (unenforced). The run's own shell operations were script calls, git and the build client; no file operation bypassed the tools.
- Spec read: `spec_source=ledger_worktree` (no `spec_differ`).
- Executor skew: `match` after the operator-selected regeneration (0.1.2209 at start; resolve at landing reads 0.1.2216).
- Rule bends, both on the operator's explicit selection: the base-sha evidence (static instead of a recorded run) and the review-gate stale thread (named-gap merge).
- The `-Ppre-commit` profile rewrote non-plan files on each run; every such rewrite was reverted and none was shipped.

## Build server

Setup preflight: `ready` (registered). Builds: all via `daemon_longpoll` (routed); no `in_process_fallback` and no launch-fault retries. `killed` jobs: none. Build counts were per gate as listed under Deliverables.

## Residue

- The native build of `pm-mcpd` in `plan-marshall-mcp` against the deployed `SNAPSHOT` is owed outside this repository; the ADR, the guide and this landing state it, and no test claims it.
- The assembly must wire one shared `ProgressAwakeStamps` into the engine (`Ports.project`/`Ports.progress`) and the detector; without it the detector keeps the wall-clock fallback (ADR 019, Consequences).
- The metrics registry must wire `PauseSlices` into the wait recorder; no `wait` row is written by this plan.
- The `PM-WATCH-LIFE-4` remainder keeps `plan_overdue`, the thread dump, the attribution wiring and the prerequisite-in-gap rule open with their reasons.
- `doc/Traceability.adoc` was not edited (the spec declares it read-only).
