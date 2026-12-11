# Landing Analysis: PLAN-V2-220 — The stall clocks count awake time only

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #685 (squash-merged as `c72d3435`, runbook lane, plan `rb-v2-220-clock-gap-and-awake-time-stall-clocks`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-11-30 (fifty-eighth run) after the claims of the inbox message `rb-v2-220-clock-gap-and-awake-time-stall-clocks-001.md` were checked against git, the pull request and the code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. The specification says what the operator decided (documents, one schema description) | shipped-as-specified | `git diff 18497c9e c72d3435`: `job-runtime/01`, `02-plan-pause-and-stalled-plans.adoc`, `timeouts/02` (6 lines, the threshold row reads `clock-gap.properties[tag=clock-gap-threshold]`), `metrics.schema.json:123`, both watch files, both `doc/plans/` files; the "Open: whether paused is widened" sentence is gone from both plan files |
| 2. The failing tests first | shipped-modified | the five test classes exist and (by reading) can fail on a mutated implementation, but no failing run exists: the operator selected "Accept static evidence" because the base tree had no executor; the failures at the base are compile failures, which the Done-when's "fails at `0a47c6ca`" and D2's "fails by an assertion, not a compile error" cannot both ask for (L1-1) |
| 3. The two clocks, the kept spans, the native registration | shipped-as-specified | `BootTimeTicker.java` (Linux 7, macOS 6, one `clock_gettime(jint, void*)` downcall in a static holder), `SleepSpanObserver.java`, `SleepSpan.java`, `clock-gap.properties`, `reachability-metadata.json:19` (descriptor matches `FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS)` at `BootTimeTicker.java:125`) |
| 4. The stalled hold on awake time and the sleep span as a `paused` slice | shipped-modified | `StalledScopeDetector.idleSeconds` (`:71-88`) and `PauseSlices.java`; the plan was extended by the operator mid-run with a progress-time baseline (`ProgressAwakeClock`, `ProgressAwakeStamps`, the engine stamps), which the spec does not declare; `PauseSlices` is wired to no recorder, as the spec says |
| 5. The developer guide, the ADR, the watch remainder | shipped-modified | ADR 019, `runtime-start.adoc`, `PM-WATCH-LIFE-4` rewritten; ADR 019 misnames two of the three engine stamp sites (L2-6); the carried item PM-WATCH-GEN-64 has no outcome (L2-7) |

**Surface drift.** Seven files changed that the spec's Expected Surface does not declare, all explained by the operator's mid-run "Extend the plan with the baseline": `pm-core` `ProgressAwakeClock.java` and the `service` `package-info.java`, `pm-runtime` `ProgressAwakeStamps.java` and its test, `pm-workflow` `WorkflowEngine.java`, `EngineFixtures.java`, `WorkflowEngineRecordsTest.java`, `WorkflowEngineTest.java`; `SleepSpan.java` is implied by deliverable 3(b). The spec's own statement that the only `pm-core` change is a schema description no longer holds. 31 files in all, 1646 insertions.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only: no build, no test run, no write. The orchestrator re-read at their lines the points recorded here as `checked`: `StalledScopeDetector.java:71-102, 228-300`; `SleepSpanObserver.java:20-135`; `SleepSpan.java:10-44`; `BootTimeTicker.java:60-70, 104-157`; `WorkflowEngine.java:300-306, 376-384, 428-436, 704-712`; ADR 019 `:46-68, :91`; `StalledScopeDetectorTest.java:160-190, 905-962`; `WorkflowEngineTest.java:118-136`; the PR body and `git grep` for the carried item. Not re-read, so leads only: `ProgressAwakeStampsTest`, `PauseSlicesTest.java:99`, `SleepSpanObserverTest.java:152-167`, `StalledScopeDetector.java:80-91` constructor use, the null project key at `WorkflowEngine.java:304-305`, H5 and H6, the arithmetic of `BootTimeTicker.java:156`.

- **Dispatch:** one read-only leaf per landing — reason: 31 files in three modules, a clock-arithmetic and concurrency reading, and one landing's read does not share context with another's.
- **Verdict:** layer 1 findings (two major, one minor); layer 2 findings (one major, six minor); layer 3 findings (one major, six minor, three info). The layer-3 major is a defect of behaviour on the path the two- and three-argument constructors use.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The D2 text asks each new test to fail "by an assertion and not by a compile error" against a stub; the Done-when asks every new test to fail at `0a47c6ca`, where the classes are absent. Absent classes fail only by compile error, so the two cannot both hold; the lane's order `none` follows from it | checked | refutes | spec `:38` and `:51` (the leaf; the base tree shows the classes absent, the landing says `git ls-tree 0a47c6ca` agrees) |
| L1-2 | D4(a) says the per-scope awake anchor makes "a wall-clock jump alone changes no stall clock" hold. The anchor's baseline is the wall idle at the FIRST sighting (`Duration.between(updatedAt, now)`), so a wall step before the first sighting inflates the stall clock (forward) or makes it negative (backward); H4 is half-refuted. The progress stamp the landing added closes it for the wired path only | checked | refutes | `StalledScopeDetector.java:80-85` (re-read) |
| L1-3 | The span's placement inside its observation interval is left to the outline (D5) and no Done-when constrains it; with "no scheduled tick" the interval is as long as the read cadence, which is what L3-1 turns on | checked | confirms | spec `:41, :47`; `SleepSpanObserver.java:30, 104` (re-read) |
| L1-4 | H7 holds by reading: `BootTimeTicker` carries only the `int clockId` field and the handle sits in the static nested `ClockBinding`; the pull request's Sonar gate passed with 0 new issues | checked | confirms | `BootTimeTicker.java:109-116` (re-read) |
| L1-5 | H1, H2, H5 and H6 are facts of the JDK, the system headers, the schema test and the assembly: not shown by reading | not_shown_by_reading | none | — |

**Layer 1 verdict:** findings — 3 (two major, one minor); not shown by reading — 1.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | the three specification parts, the schema description, the watch and plan files | n/a (the schema reader is the parity test; H5 not shown) | none | checked |
| 2 / 3 | `BootTimeTicker`, `SleepSpanObserver`, `SleepSpan` | `SleepSpanObserverTest`: 31 s, 29 s and exactly 30 s pin `compareTo(gap) > 0` (`:103`), the matched controls pin the wall-clock rule; `BootTimeTickerTest`, `PauseSlicesTest` inside, clipped, merged and whole cases can fail (leaf) | none | checked |
| 4 | `StalledScopeDetector.idleSeconds`, `PauseSlices` | `shouldNotHoldASleep` and `shouldKeepAHoldOpenAcrossASleep` sight the scope BEFORE the sleep: the anchor (wall idle 0 or 3600) and the unchanged awake clock decide, so deleting `overlapNanos` or the observer leaves both green; the first sighting after the wake, the case the spec formula is for, is untested | seven files not declared (surface drift above) | checked |
| 5 | ADR 019, `runtime-start.adoc`, `PM-WATCH-LIFE-4` | n/a | the GEN-64 outcome (L2-7) | checked |

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L2-1 | No detector test exercises "wall idle at first sighting LESS the overlapping spans" (above) | checked | refutes | `StalledScopeDetectorTest.java:913-961` (re-read) |
| L2-2 | `shouldIgnoreAStaleStamp` uses `Long.MAX_VALUE - 1`, which trips only `awakeNow >= awakeStamp` (`:76`); the `<= awakeLifetimeNanos()` guard, `awakeLifetimeNanos` itself (`SleepSpanObserver.java:123`) and the lifetime bound stay green if removed | checked | refutes | `StalledScopeDetector.java:76` (re-read; the test, leaf) |
| L2-3 | `recordsTheProgressAwakeStamp` covers `start()` only, with `anyString()` for the project and `atLeastOnce()`; `start()` stamps at `:381` and again through `persisted` (`:709`), so removing either survives; the stamps in `composeOperatorEvent` (`:432`) and for `advance` are untested, the `Ports.project` supplier is never given a value, the `NONE` default is untested | checked | refutes | `WorkflowEngineTest.java:124-136`, `WorkflowEngine.java:381, 432, 709` (re-read) |
| L2-4 | The public two- and three-argument `StalledScopeDetector` constructors are constructed by no test: every case goes through the `Detector` wrapper (four-argument constructor, awake clock set to the read instant), so "the existing cases hold" rests on a changed harness | checked | refutes | `StalledScopeDetectorTest.java:166-189` (re-read; the constructors, leaf) |
| L2-5 | `PauseSlices` merge boundary `<=` (`:117`), sub-millisecond truncation and the ledger's `removeFirst` are untested (a mutation passes) | checked | refutes | leaf; not re-read |
| L2-6 | ADR 019 item 6 names the engine stamp sites `initialStatus`, `Run.flush`, `Run.finish`; the code stamps in `initialStatus` (`:381`), `composeOperatorEvent` (`:432`) and `persisted()` (`:709`); item 9 says the two-argument constructor stays "so the assembly keeps compiling", and it builds a private `ProgressAwakeStamps` nothing can reach | checked | refutes | ADR 019 `:53, :67-68`, `WorkflowEngine.java:381, 432, 709` (re-read) |
| L2-7 | The carried item of 2026-11-29 (PM-WATCH-GEN-64: a re-check only brings a deadline closer; the guard is a silent-peer test with a matched control) has no outcome: not in the landing message, the pull request body, ADR 019, `runtime-start.adoc` or `PM-WATCH-LIFE-4`; `git grep GEN-64` over the merged tree finds nothing in this plan's files. The spec required the outline to adopt it or name why not | checked | refutes | spec `:113-117`; PR #685 body; `git grep` at `c72d3435` |
| L2-8 | The developer documents of the two packages the extension changed, `pm-core/doc/developer/core-service.adoc` and `pm-workflow/doc/developer/workflow-engine.adoc`, exist and are not in the diff | checked | refutes | `git ls-tree` and `git diff --stat` at `c72d3435` (re-read) |

**Layer 2 verdict:** findings — 8 (one major in spirit, L2-1; seven minor).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `StalledScopeDetector.java:80-85, 92-102`, `SleepSpanObserver.java:104` | the fallback path (no usable progress stamp: the two- and three-argument constructors, an engine not wired to the shared stamps). The observer's previous reading is at T=0; the scope progresses at 15 min; the machine sleeps 8 h from 16 min; the first read is at 8 h 16 min. The span is placed at the START of the interval, `[0, 8 h]`, so the overlap with `[15 min, 8 h 16 min]` is 7 h 45 min; the wall idle is 28 860 s, the idle is 960 s, at or above the 600 s threshold. The true awake idle is about 60 s (if progress comes after the span's placed end, the overlap is 0 and the idle is the full 8 h) | a false `plan_stalled` audit record and an operator announcement after a sleep: the failure the plan exists to remove, on the only path the assembly can use until it wires one shared `ProgressAwakeStamps` (the lane's H6: the assembly constructs the two-argument detector). The frequency follows the read cadence, which is the interval the placement error spans | major |
| L3-2 | `StalledScopeDetector.java:80-85` | a wall step (forward 1 h, or backward) between the scope's last progress and its first sighting, fallback path | forward: the hold opens at once; backward: a negative baseline delays the hold by the step and is clamped at 0 (`:86`); ADR 019 lists it as residual | minor |
| L3-3 | `WorkflowEngine.java:381, 432-433, 709-711` | the stamp is taken BEFORE `store.write`; `store.write` only adds to the caller's transaction (leaf) | the stall clock restarts for progress that was never committed when the transaction fails or the creation is refused, so a scope whose commits keep failing is never reported stalled (the leaf ties it to the GEN-64 principle); whether callers retry that way is not shown by reading | minor |
| L3-4 | `StalledScopeDetector.java:73-78` | the stamp is never cross-checked with `status.updatedAt()`: a status advanced by an engine not wired to the shared stamps leaves the older stamp, which inflates the idle (false hold); a null project key stamps under `""` and silently misses (`WorkflowEngine.java:304-305`, not re-read) | false hold with partial wiring only | minor |
| L3-5 | `SleepSpan.java:17-24` | n/a (Javadoc) | the record says the span is "placed at the end of the observation interval" and "ends where the observation found it"; the code and ADR 019 item 5 place it at the START (`SleepSpanObserver.java:30, 104`) and `SleepSpanObserverTest` asserts start equals the previous observation | minor |
| L3-6 | `SleepSpanObserver.java:99`, `BootTimeTicker.java:151-152` | `clock_gettime` fails after a successful probe (for example a seccomp refusal) | `read()` throws `IllegalStateException` out of `observe()`, which `detect` calls first (`StalledScopeDetector.java:242`); every `detect` then throws, against D3(a) "never a thrown error"; improbable | minor |
| L3-7 | `BootTimeTicker.java:114, 121-127` | the static initializer of `ClockBinding` throws (`IllegalArgumentException` or `UnsupportedOperationException` from the linker) | an `ExceptionInInitializerError` out of `BootTimeTicker.create()`, and then out of the two-argument `StalledScopeDetector` constructor; other platforms are safe (`clockIdFor` is empty, `||` short-circuits, `:67-69`) | minor |
| L3-8 | `StalledScopeDetector.java:233-236` | n/a (Javadoc) | `detect` says `now` is "the instant of the read"; it is now used only at the first sighting, later idle comes from the awake clock | info |
| L3-9 | `StalledScopeDetector.java:74`, `ProgressAwakeStamps.java:30` | a long-lived daemon | the `anchors` map drops an entry only when the scope is read again as non-stallable and the stamp map is never pruned: slow growth | info |

**Layer 3 not shown by reading:** (a) real suspend and wake moving the two real clocks apart (the spec says so); (b) whether the symbol `clock_gettime` links in a native `pm-mcpd` (owed outside, stated in ADR 019); (c) the effect of L3-3 under a real retry; (d) coverage and the compiler/Sonar profiles (the landing and CI report green).

**Layer 3 verdict:** findings — 9 (one major, six minor, two info); not shown by reading — 4.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no catch or throw of generic `Throwable` in production code unless a specification names it | conforms | one `catch (Throwable)` at `BootTimeTicker.java:145` with `@SuppressWarnings("java:S1181")` and a reason, as `KillBinding` carries it (spec R16 item 4); `Error` is rethrown (`:146-148`) |
| CLAUDE.md § Code Standards | a class that holds only static methods is a Lombok `@UtilityClass` | deviates | `BootTimeTicker.ClockBinding` (`:109, :118`) holds only static members with a private constructor and no `@UtilityClass` (leaf; the class re-read) |
| CLAUDE.md § Code Standards | absence is `Optional`, never a `@Nullable` return | deviates | `ClockBinding.lookup()` returns `@Nullable MethodHandle` (`BootTimeTicker.java:121`); `create()` returns `Optional` (re-read) |
| CLAUDE.md § Module Documentation | the developer documentation of the packages a plan changes | deviates | `core-service.adoc` and `workflow-engine.adoc` not in the diff (L2-8) |
| CLAUDE.md § Code Standards | JUnit 5, EasyMock only, no AAA comments, message lengths, `Generators`, `@NullMarked`, documented public types, no logging added, no new dependency | conforms | the leaf read the new classes; no `pom.xml` in the diff |
| CLAUDE.md § Build Rules | native-image metadata travels with its module | conforms | `reachability-metadata.json:19` and both comments; the native build is owed outside and stated |
| CLAUDE.md § Build Commands | `failOnWarning`, 80 percent coverage | not_shown_by_reading | no build run; the landing and CI report green, Sonar reports 86.9 percent coverage on new code |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27).
- Duration: the lane's triggers ran 12:08 to 19:00 on 2026-11-30; no further wall time is recorded.
- Anomalies: (1) four operator questions in one run (executor skew, base-sha evidence accepted statically, the review-gate blocker answered by extending the plan, the stale thread merged as a named gap); each is the operator's own selection. (2) The plan grew from three modules' worth to three modules plus a seam (`ProgressAwakeClock`) on the operator's word; no spec amendment names it. (3) Both reviewers were rate-limited for hours; CodeRabbit reviewed at `a87aadea`, `3461b987` and `977a85ff`. (4) The base-sha run could not be taken (the base tree had no executor, twice).

## Routing and Merge Behavior

- Review: re-read by `runbook_lane review-gate --pr-number 685`: `unresolved_review_threads: 0` (landing 0) and `review_body_findings_total: 8` (landing 8), the same. All seven review threads read as resolved now (the first comment of each carries `resolved: true`); the landing text says the stale thread `PRRT_kwDOVBd2NM69kCUY` was open at merge and merged as the operator's named gap, which its own `unresolved_review_threads=0` does not say. A resolution carries no timestamp, so the difference is **undecidable** (landing-payload-spec § re-reading a landing's review numbers), not a false claim. `review_body_findings_handled`: the gate reads 0 (it sees no disposition); the progress file still carries five `finding:` lines (`inline-1` to `inline-5`, commit `7ae71095`, `inline-3` marked accepted residual), so 5 of the landing's 8 are re-verified and 3 (`inline-6`, `inline-7`, `outside-diff-1`) are **not re-verified**, never a difference.
- CI/merge: PR #685 `state: merged`, `merge_commit_sha c72d34351eefacd3bb4347daac3c1f52ff091d32`, head branch `feature/v2-220-clock-gap-and-awake-time-stall-clocks`; it is on `origin/main` after the ledger land #689.
- Sonar: the landing's `sonar_open_new_issues=0` agrees with the SonarQube Cloud comment: Quality Gate passed, 0 new issues, 0 security hotspots, 86.9 percent coverage on new code. The `open_issue_rules` the landing names is `none`.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `#685`
- [x] row `landing` stamped `landings/PLAN-V2-220.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-220-clock-gap-and-awake-time-stall-clocks` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and the layer-3 defect, queue annotation for PLAN-V2-237, the Decisions line
- [x] hypothesis 16 (H7) of PLAN-V2-220 persisted `corroborated` at `c72d3435`
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message archived, then the pair of PLAN-V2-220 archived

## Follow-Ups

- Layer 1 L1-1 to L1-3, layer 2 L2-1 to L2-8 and layer 3 L3-1 to L3-9, with the carried item GEN-64 and the stamp-order question: staged as **PLAN-V2-237** (WS-10, runbook, four deliverables, two ask-at-refine questions).
- Owed outside this repository: the assembly wires one shared `ProgressAwakeStamps` into the engine and the detector (`Ports.project`/`Ports.progress`), the metrics registry wires `PauseSlices` into the wait recorder, the native build of `pm-mcpd` against the deployed `SNAPSHOT`; the plans that consume the observer (222, the overdue hold) re-read L3-1 before they rely on the fallback.
- Reported to the operator at once: the layer-3 major (L3-1) and the layer-1 defects of the spec.
