# PLAN-V2-237: The closeout of PLAN-V2-220: the false stalled hold of the fallback path after a sleep, the sleep tests that cannot fail, and the statements, stamps and carried item the landing left open

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
origin: the three-layer analysis of the landing of PLAN-V2-220 (`landings/PLAN-V2-220.md`, #685 `c72d3435`, the orchestrator's analysis of 2026-11-30, a read-only leaf whose points the orchestrator re-read at their lines): one layer-3 defect of behaviour (L3-1), the layer-1 and layer-2 findings, and the carried item of 2026-11-29 that the landing gave no outcome. Staged by the orchestrator under the standing rule that the leftovers of an analyzed landing go into a staged plan. PLAN-V2-220 was delivered with the operator's mid-run extension; nothing here reopens its decisions (L2, L5, the progress-time baseline).
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-237-closeout-of-220-awake-time-stall-clocks.md` and is queued as one row file, `queue/PLAN-V2-237.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11 (ADR 019 is amended, never replaced), R12 (no log message is added), R13, R14 (the specification, the ADR, the Javadoc and the test of the changed rule agree in one commit), R16, R19, R20.

Plan parameters: R06 — developer documentation `pm-runtime/doc/developer/runtime-start.adoc`, `pm-core/doc/developer/core-service.adoc` and `pm-workflow/doc/developer/workflow-engine.adoc`; ADR `pm-runtime/doc/adr/runtime-start/019` (amended); layout WS-10. **Read the skills first (R20):** `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`, and `ref-asciidoc` of `pm-documents`. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-220 built the stall clocks on awake time and the operator extended it with a progress-time stamp. On the path that has no usable stamp — the two- and three-argument `StalledScopeDetector` constructors, which the assembly uses until it wires one shared `ProgressAwakeStamps` — a long sleep can open a false `plan_stalled` hold, the failure the plan was written to remove: the sleep span is placed at the START of its observation interval and the overlap with `[updatedAt, now]` misses the part of the sleep that lies after it. The tests the plan wrote sight the scope before the sleep and cannot show it. This plan reproduces the defect first, closes it as the operator chooses, makes the sleep and stamp tests able to fail, and says what the code does where the landing's statements disagree with it. It adds no feature.

**Ask at refine (R07), TWO questions, because the answers change the file set.**

1. **How is the fallback's false hold closed?** (A) *Conservative subtraction:* on the fallback path every kept span whose observation interval reaches into `[updatedAt, now]` is subtracted in full, bounded by the wall idle, so the fallback may mask a real stall that overlaps a sleep and never opens a false one; `SleepSpan` and ADR 019 item 5 say the span is placed at the start of the interval it was found in and that the fallback subtracts the whole span. (B) *Remove the unreachable path:* the two- and three-argument constructors go (pre-1.0, no shim), the detector takes the shared stamps always, and the assembly's wiring is the follow-up owed in `plan-marshall-mcp` (the build there is red against the new `SNAPSHOT` until it merges, as 197 already accepts). **Recommendation: (A), confidence 65.** It closes the defect in this repository without a companion pull request, and the wired path (the stamp) is unchanged; (B) is the cleaner end state but couples this plan to a change outside the repository. Below the run threshold: it is put to the operator at the refine and nowhere else.
2. **Where is the progress stamp taken relative to the write?** (A) *State it:* ADR 019 and the guide say the stamp is taken when the engine composes the progress, before the caller's transaction commits, and that a transaction that rolls back leaves a stamp for progress that was not stored. (B) *Take it after the commit:* a commit callback of the store's seam, if one exists. **Recommendation: (A), confidence 60** (whether the seam offers a commit hook is a HYPOTHESIS below, `store.write` only adds to the caller's transaction); put to the operator at the refine.

## Deliverables

All references are read at `c72d3435` (`origin/main`) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The false hold of the fallback path (tests first, R10; production by the answer to question 1).** (a) **The failing test first**, with its failing run id in the progress note: in `StalledScopeDetectorTest`, with the observer's previous reading at T=0, a scope that progressed at 15 minutes, a sleep of 8 hours starting at 16 minutes and the first read of the scope at 8 hours 16 minutes, the detector built WITHOUT a stamp (the three-argument constructor) answers no hold and writes no `plan_stalled` record; the same detector with the sleep left out and the same awake time holds; a matched control with the first sighting before the sleep still holds the way `shouldKeepAHoldOpenAcrossASleep` pins it. The idle the read yields is asserted by value (about 60 seconds), not only the absence of a hold. (b) **The fix by the answer:** under (A) the overlap on the fallback path subtracts a kept span in full when its observation interval reaches into `[updatedAt, now]`, bounded by the wall idle (never negative); under (B) the constructors go and the test builds the four-argument form. (c) **The wall step before the first sighting (L1-2, L3-2):** a test pins what the fallback does for a forward and for a backward wall step of an hour between the last progress and the first sighting, and the statement of D4(a) in ADR 019 and `runtime-start.adoc` says which cases the anchor closes (after the first sighting) and which only the stamp closes (before it). (d) **The read fault and the initializer (L3-6, L3-7):** `observe()` treats a `clock_gettime` failure after a successful probe as "no span kept this interval", never a thrown error; the static initializer of `BootTimeTicker.ClockBinding` is guarded so a linker refusal is an absent clock, not an `ExceptionInInitializerError`; one test each (a stub that throws), failing first.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The tests that can fail (tests only, no production change).** Each holds at `c72d3435` (coverage of existing behaviour) and is shown to fail on a scratch mutation, a log id each. (a) The overlap formula: the first sighting AFTER the wake over a span that lies inside `[updatedAt, sighting]` (deleting `overlapNanos` fails it). (b) The stamp guard: a stamp older than the observer's lifetime is ignored (`awakeLifetimeNanos`, `StalledScopeDetector.java:76`), and `SleepSpanObserver.awakeLifetimeNanos` itself. (c) `WorkflowEngineTest`: the stamp of `composeOperatorEvent` and of `advance` (`persisted`), the `Ports.project` supplier given a value and the stamp keyed by it, the `NONE` default; the existing `recordsTheProgressAwakeStamp` names the project instead of `anyString()` and counts the stamps `start()` writes. (d) `PauseSlicesTest`: two touching spans merge (`<=` against `<`), a sub-millisecond interval, the truncation; `SleepSpanObserverTest`: the bounded ledger drops the OLDEST span (`removeFirst`). (e) The public two- and three-argument constructors are constructed by one test each (under (B) the test is dropped with them).
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **The statements, the documents and the carried item.** (a) `SleepSpan` Javadoc (`:17-24`) says the span is placed at the END of the observation interval; the code and ADR 019 item 5 place it at the START (`SleepSpanObserver.java:30, 104`): the record says what the code does. (b) ADR 019 item 6 names the engine stamp sites `initialStatus`, `Run.flush`, `Run.finish`; the code stamps in `initialStatus` (`WorkflowEngine.java:381`), `composeOperatorEvent` (`:432`) and `persisted()` (`:709`); item 9's "so the assembly keeps compiling" says the two- and three-argument constructors build a private stamp nothing can reach. (c) The `detect` Javadoc (`:233-236`) says `now` is "the instant of the read"; say it is used only at the first sighting. (d) The developer documents of the packages the extension changed: `pm-core/doc/developer/core-service.adoc` (the `ProgressAwakeClock` seam and `NONE`) and `pm-workflow/doc/developer/workflow-engine.adoc` (`Ports.progress`, `Ports.project`, the three stamp sites); the surface the spec did not declare is named in the landing message. (e) `BootTimeTicker.ClockBinding` is a Lombok `@UtilityClass` and its lookup returns no `@Nullable` (an `Optional` or a holder). (f) **The carried item PM-WATCH-GEN-64 (a re-check only brings a deadline closer) gets its outcome:** either a test of the clock rule (a silent peer, repeatedly observed, reaches its bound on time; a matched control restarts once on a real change), or a line in `PM-WATCH-LIFE-4` and ADR 019 naming why the rule is not a test of this plan's clock, with the stamp-before-write order of question 2 in the same paragraph. (g) Under answer (A) of question 2 the stamp order is stated in ADR 019 and the guide; under (B) the callback is built and tested first.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:javadoc, pm-dev-java:java-core
   - Persona: documenter
4. **The residue the analysis marked info (small, may be cut by the outline if the budget needs it).** The `anchors` map and `ProgressAwakeStamps` are never pruned: say it in ADR 019's Residual paragraph, or prune an anchor when its scope ends (`StalledScopeDetector.java:74`, `ProgressAwakeStamps.java:30`); a stamp is cross-checked with `status.updatedAt()` so a status advanced by an engine not wired to the shared stamps does not inflate the idle (L3-4), or the case is stated in the guide with the wiring owed to the assembly; a null project key is refused or logged by a `LogRecord`-free refusal (`WorkflowEngine.java:304-305`, not re-read by the analysis).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when** (against `origin/main` `c72d3435`):
- Deliverables 1 to 4 hold at the head of `main` (4 may be cut by the outline with the reason in the landing message).
- The two answers are recorded in the landing message and the pull request; the statements of 3(a), (b) and (c) agree with the code at the head (read line by line in the landing message).
- The test of 1(a) FAILS at `c72d3435` (a log id) and holds after; the tests of 1(d) fail first (a log id each); the tests of deliverable 2 hold at `c72d3435` and each fails on its scratch mutation (a log id each).
- The existing cases of the stalled-scope detection test hold unchanged.
- `git grep -n "Run.flush"` finds no line of ADR 019; no link or anchor the diff adds is dead; no leftover tool-call markup in any changed file.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `test -pl pm-core,pm-runtime,pm-workflow -am`; per-module runs with log ids if a full run exceeds the host's bound.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** The two questions are asked at refine and nowhere else.
- **Not reopened:** L2 (`paused` stays one reason), L5 (no new library), the operator's progress-time baseline, the stamp path as the exact one, the 30 s threshold and the strict "more than" boundary.
- **Not this plan's:** the assembly's wiring of one shared `ProgressAwakeStamps` into the engine and the detector, the wiring of `PauseSlices` into the wait recorder, the native build of `pm-mcpd` against the deployed `SNAPSHOT` (owed outside; ADR 019 states it).
- **No new dependency or plugin, no log message, no more than 100 files per pull request.**
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.

## Claim Labels

All lines read at `origin/main` `c72d3435` on 2026-11-30 (the leaf's reading; the orchestrator re-read each point at its line unless a claim says otherwise).

- OBSERVED: a kept span is placed at the START of its observation interval, `new SleepSpan(last.wall(), divergence)` — `pm-runtime/src/main/java/de/planmarshall/runtime/start/SleepSpanObserver.java:30, 104`; the `SleepSpan` Javadoc says the opposite, "placed at the end of the observation interval" — `SleepSpan.java:17-24`
- OBSERVED: on the path without a usable stamp the idle is `wallIdleAtFirstSighting - overlap([updatedAt, now]) + awakeSinceSighting`, with the overlap fixed at the first sighting — `StalledScopeDetector.java:80-88, 92-102`; the wall idle at the sighting is `Duration.between(status.updatedAt(), now)` — `:84`
- OBSERVED (derived by reading, not run; the failing test of 1(a) settles it by running): a sleep of 8 h from minute 16, progress at minute 15, previous observation at minute 0 and the first read at 8 h 16 min gives a placed span `[0, 8 h]`, an overlap of 7 h 45 min, a wall idle of 28 860 s and an idle of 960 s, above the 600 s threshold — `StalledScopeDetector.java:80-102`, `SleepSpanObserver.java:104`
- OBSERVED: both sleep tests sight the scope before the sleep and keep the awake clock fixed, so the anchor decides — `StalledScopeDetectorTest.java:913-961`; the harness wraps the four-argument constructor and sets the awake clock to the read instant — `:166-189`
- OBSERVED: the engine stamps in `initialStatus` (`WorkflowEngine.java:381`), `composeOperatorEvent` (`:432`) and `persisted` (`:709`), each before `store.write`; ADR 019 item 6 names `Run.flush` and `Run.finish` — `019-the-stall-clocks-count-awake-time.adoc:53`
- OBSERVED: `recordsTheProgressAwakeStamp` covers `start()` only with `anyString()` and `atLeastOnce()` — `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WorkflowEngineTest.java:124-136`
- OBSERVED: the carried item PM-WATCH-GEN-64 is named nowhere in the merged tree and in no text of PR #685 — `git grep -n "GEN-64" c72d3435` over the plan's files and the PR body
- OBSERVED: `BootTimeTicker.ClockBinding` holds only static members with a private constructor and no `@UtilityClass`, its `lookup()` returns `@Nullable MethodHandle` and its initializer is unguarded — `BootTimeTicker.java:109-127`; `core-service.adoc` and `workflow-engine.adoc` exist and are not in the diff — `git ls-tree` at `c72d3435`
- HYPOTHESIS: the store's seam offers no commit callback, `store.write` only adding to the caller's transaction — confirm/refute at `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java` § `store.write` and its `ScopeTransaction` (verify-at-outline; decides whether answer (B) of question 2 exists)
- HYPOTHESIS: the assembly constructs the detector with the two-argument constructor (the lane's H6) — confirm/refute outside this checkout (verify-at-outline; decides how much the fallback matters in production until the wiring lands)
- HYPOTHESIS: a null `Ports.project` supplier value keys the stamp under the empty string and silently misses — confirm/refute at `WorkflowEngine.java:304-305` (verify-at-outline; the leaf read it, the orchestrator did not)
- Verify-first clause: the outline runs the test of 1(a) against the unchanged code before it writes any statement and records the idle it measures; a refutation of the derived arithmetic loops back to deliverable 1.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/start/SleepSpanObserver.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/start/SleepSpan.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/start/BootTimeTicker.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/start/ProgressAwakeStamps.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/start/SleepSpanObserverTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/start/PauseSlicesTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/start/BootTimeTickerTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WorkflowEngineTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-start/019-the-stall-clocks-count-awake-time.adoc`, `pm-runtime/doc/developer/runtime-start.adoc`, `pm-core/doc/developer/core-service.adoc`, `pm-workflow/doc/developer/workflow-engine.adoc`, `doc/implementation-watch/runtime-lifecycle.adoc`
- HYPOTHESIS (swept: each file exists on the main branch; edited only if the outline needs it): `pm-core/src/main/java/de/planmarshall/core/service/ProgressAwakeClock.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/engine/EngineFixtures.java`
- Read only, not surface: `pm-runtime/src/main/java/de/planmarshall/runtime/start/PauseSlices.java`, the specification files PLAN-V2-220 edited. Not surface (R19): `doc/plans/README.adoc`, `doc/Traceability.adoc`.

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-220 is merged, #685).
- Overlaps with: PLAN-V2-222 (the runtime self-watch consumes the observer and shares files of the package; sequence 237 first or after it by the gate, the later plan re-reads `SleepSpanObserver.java` and `StalledScopeDetector.java`), PLAN-V2-223 and PLAN-V2-230 (shared files of the package and `runtime-start.adoc`); the gate decides at emit.
- Adjacent to: the overdue hold (task 3 of the package), which excludes the spans from its clock through the observer and must not rely on the fallback before this plan lands.
- Owed outside this repository: the assembly's wiring of one shared `ProgressAwakeStamps`, the wiring of `PauseSlices`, the native build of `pm-mcpd`; under answer (B) of question 1 the follow-up in `plan-marshall-mcp` for the removed constructors.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-237-closeout-of-220-awake-time-stall-clocks.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
