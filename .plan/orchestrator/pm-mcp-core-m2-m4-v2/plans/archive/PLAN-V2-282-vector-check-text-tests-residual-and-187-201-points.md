# PLAN-V2-282: The composed-vector check says what it does and tests the branches it names: the text and tests of PLAN-V2-200, the residual of the slot, and the points of PLAN-V2-187 and PLAN-V2-201

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: PLAN-V2-259 Deliverables 7 to 11, not built when 259 shipped Deliverables 1 to 6 (#804); the operator's decision of 2026-12-08 to land the tested half and leave the rest to a follow-up, staged in two plans of at most five deliverables (standing rules r9); the three-layer analyses of PLAN-V2-200, 187 and 201 and the operator's decision of 2026-11-28 (FIX the residual)
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-282-vector-check-text-tests-residual-and-187-201-points.md` and is queued as one row file, `queue/PLAN-V2-282.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below. Say in the first progress note that you read them.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20. (R07: deliverable 9 was the ask-at-refine decision; the operator decided FIX on 2026-11-28 and it is not reopened.)

Plan parameters: R06 developer documentation `pm-runtime/doc/developer/runtime-launch.adoc`, `pm-core/doc/developer/core-profile.adoc` and the runtime guides the deliverables name; ADR directories `pm-runtime/doc/adr/runtime-launch/` (014 and 010 amended with a stamp) and `pm-runtime/doc/adr/runtime-start/`; layout WS-12. R12 — none.

**Read the skills first (R20).** `java-core`, `javadoc`, `junit-core`, `cui-testing`, `java-null-safety` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read. R20 applies to every test line this plan touches.

## Objective

**Residue of PLAN-V2-259 (cut from it on 2026-12-08, standing rules r9: at most five deliverables; 259 shipped Deliverables 1 to 6 as #804).** Three landings left small defects in the composed-vector check and its neighbours and no plan owns them: the text and the tests of the check that PLAN-V2-200 shipped (it says one thing in the specification and does another in the code for the executable slot, and tests that do not reach the branches they name), the one residual of the check that the operator decided on 2026-11-28 to FIX (an unknown slot followed by a literal and another unknown slot), and the wording and two points left by PLAN-V2-187 and PLAN-V2-201. The deliverables are the numbers 7 to 11 of PLAN-V2-259, renumbered 1 to 5 only in the ledger's own words below: the text of each deliverable keeps its original number, which the claims, the re-ground records and the landings cite.

## Deliverables

All references are read at `fa361838` or the head named in the claim and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

7. **The vector check's text says what the code does (PLAN-V2-200, L3-1, L3-2, L3-3, L3-7, L3-10, L3-11).** (a) Rule (d) exempts element 0, the enrolled executable (`WorkerVectorCheck.java:180-190`, the loop starts at 1, the comment says "the specification's standing constraint"), and the text that states the rule leaves it out: `doc/specification/model-work/04-worker-launch.adoc:49-50`, `pm-runtime/doc/developer/runtime-launch.adoc:151,236`, `doc/Traceability.adoc:1249,2354`, ADR `010-the-composed-vector-is-parsed-back.adoc:43`: add "element 0 is the enrolled executable and is not checked" where the rule is stated, and say where the standing constraint is written. (b) ADR `014` `:23-24` and `:82-83` say an empty `{{tools}}` member was accepted before; the parent already refused it (`git show 11ec6b72^:` the check, `tool.isEmpty()`): only the duplicate is new; say that, with an amendment stamp, not a rewrite. (c) The guide example at `runtime-launch.adoc:132-134` uses `{{tools}}_{{session_id}}` (`read_bad_abc` reads as `read` and `bad_abc`) where the sentence is about a path-typed slot, and shows no fault; use `{{prompt_file}}-{{result_schema}}` as the Javadoc (`WorkerVectorCheck.java:51`), ADR 010 and ADR 014 do. (d) The adjacency refusal reaches more lists than the text lists: `zero_tool.args` (`ProfileValidator.java:844`), `weights_probe.argv` (`:772`) and `version_probe` (`:1356`) beside `argv`, class `args`, `resume.argv`, the probe and login lists; `ProfileValidator.java:1403-1406` says "only an argument list enters the composed vector" while probe and login lists never do: make the sentence and the lists in `01-profile-schema.adoc:87-92`, ADR 014 and `core-profile.adoc` agree with the code, or narrow the code to the lists that enter the vector (R07, the operator decides if the narrowing is wanted: a shipped profile with a touching pair in a probe list is now refused with no composition reason). (e) The specification sentence that the `{{tools}}` list "names each tool of the set once" (`04-worker-launch.adoc:162`, `Traceability.adoc:1250`) reads as completeness; the check accepts any subset without a duplicate, by design (ADR 014): say "names no tool twice and no tool outside the set". (f) `01-profile-schema.adoc:87` holds the new rule and carries no `_Implementation watch_` line for PM-WATCH-DISP-85, which `04-worker-launch.adoc:42` links: add it.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: documenter

8. **The tests reach the branches the text claims they pin (PLAN-V2-200, L3-4, L3-5, L3-6, L3-9; tests first, R10).** Each new case fails when its branch is removed, with the failing run id recorded in the progress note. (a) A known slot followed by a literal inside an element of two slots, for example `{{model}}-{{effort}}` with a model `a-b` (the branch `knownValue` of `carried()`, `WorkerVectorCheck.java:325-331`, is reached today only through a last slot): the case is red when the `knownValue(...)` branch is replaced by the old `indexOf`. (b) The adjacent-slot guard inside `carried()` (`:338-340`) has no test of the check's own refusal; the ADR and the guide claim "fails closed". (c) The presence tests (`WorkerVectorCheckTest` `Presence`) hand-write the vector and the absent set, so a change of `LaunchComposer.fill` alone fails none of them although the Javadoc, ADR 010, ADR 014 and the guide say they "bind the two"; run the composer's `fill` for the template and the absent set and compare its vector with the check's kept indices; `keptIndices` (`:226`) tests `isFlag` on the template element and `fill` (`LaunchComposer.java:447`) on the rendered element: the template element `{{model}}` rendering to `--x` before an absent slot is kept by one and removed by the other: decide which is the specification's reading (`02-placeholders.adoc`) and pin it. (d) Tests for the adjacency refusal of the other lists of 7(d): `resume.argv`, `zero_tool.args` and a probe list (`ProfileValidatorTest` covers `argv` and class `args` only). (e) The wrong-accept case of the residual (below) has no test: a value `/tmp/job/prompt-/tmp/job/schema-/tmp/job/result` is accepted as two values in `/tmp/job`; pin the present behaviour with a display name that says it is the documented limit. (f) `LaunchComposerTest` is not changed unless 8(c) needs it.
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

9. **The residual of the check, said truthfully and decided (PLAN-V2-200, L3-8; R07: ask at refine).** An element with an unknown-value slot followed by a literal (`{{prompt_file}}-{{result_schema}}`) ends the slot at the EARLIEST occurrence of the literal (`WorkerVectorCheck.java:341-350`, `indexOf`). That can WRONGLY ACCEPT a split of a launch that is not conforming, and it also FALSELY REFUSES conforming launches: with the job-private directory `/opt/pm/run/jobs/gen-1` the rendered element `/opt/pm/run/jobs/gen-1/prompt.md-/opt/pm/run/jobs/gen-1/result-schema.json` is cut at the `-` of `gen-1` and refused by rule (c); with the template `{{result_schema}}-{{prompt_file}}` the `-` of `result-schema.json` cuts it, refused even in a clean directory. The ADR says the launch parses back "unless that directory or the file name contains the literal", the commit message `0960237f` says "fail-closed" (the docs do not; the commit cannot be changed). State both directions in ADR 014, the guide and the watch entry PM-WATCH-DISP-85, then put ONE question to the operator at refine: remove the false refusal by anchoring a slot from the right end when the next slot is a known value (and refuse an unknown slot followed by a literal and another unknown slot at validation), or keep the limit documented because no shipped profile has the shape. The code change, if chosen, is a deliverable of this plan with its red test first; if not chosen, the limit stays in the text and the watch entry. `plan-marshall-mcp`'s shipped profiles cannot be read from here: say so.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java-cui:cui-testing
   - Persona: implementer

10. **The wording left by PLAN-V2-187 (its landing `history.md#PLAN-V2-187`; statements only, no behaviour).** (a) L2-1: the two display names `PendingEntryRecordsSweepTest.java:745,787` quote the literal (`IllegalStateException` with no message) and do not say it is the report contract: say it. (b) L3-1: "every parser passes its counts to `TestCounts#from`" (`BuildOutputParser.java:115-125`) holds for the measured path only, and the colon list at `:121-123` omits Maven's `cut` arm (it sits at `:109`): say what is true. (c) L3-2: "a negative block count" (`:118`) names the branch, not its cause: name the cause. (d) L3-3, not shown by reading: the universal "no input reaches that catch with a message-less fault" rests on `entryIds()` (`PendingEntryRecordsSweep`, text unchanged since PLAN-V2-186): read `entryIds()` and either keep the sentence or narrow it.
   - Skills: pm-dev-java:javadoc, pm-dev-java:java-core
   - Persona: documenter

11. **The two points of PLAN-V2-201 carried here (its layer-3 table).** (a) L3-6: a throwing `register()` after `startWorker` returned `Started` (`WorkerSupervisor.java:327-336`) leaves the worker running unregistered with its model slot unreleased, and the `finally` releases the spacing turn of a LIVE worker, so the next start is unspaced (the slot leak is older, the spacing release is new): decide the right release for a started worker whose registration failed (the turn stays with the worker until it ends, or the worker is stopped), write the test first (red at the head: a throwing registration and a second start observed unspaced), then the fix. (b) L3-9: `StartSpacingInterleavingTest` (`:94, 137-139, 158-160, 204-257`) asserts wall-clock thresholds (`>= 200 ms`, `< 150 ms`, `>= 150 ms`, `< 200 ms`, `< 500 ms`) against a real 300 ms bound, because `HarnessStartSpacing` has no injectable clock; the specification said "the bound is made long": make the bound long in the test (or inject the clock if the outline finds a seam that is not an invented one) so no upper bound can flake on a loaded host. The assertions that order events by latches stay.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Not in this plan:** the eight findings of PLAN-V2-208 (the fix plan of the same landing: it owns L3-1 to L3-5 of PLAN-V2-201 in `WorkerSupervisor`; this plan shares `WorkerSupervisor.java` and `StartSpacingInterleavingTest.java` with it, the gate decides whichever merges second re-reads them); the shipped profiles of `plan-marshall-mcp`; the `02-placeholders.adoc` sheet (the rule is in `01-profile-schema.adoc`, accepted); coverage, integration and Sonar results of #641 (not shown by reading).

**Done when:**
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `test -pl pm-core,pm-runtime -am`; per-module runs with log ids if a full run exceeds the host's bound.
- *Done when* (against `origin/main` `11ec6b72`): the three places that state rule (d) name element 0 — `git grep -n "enrolled executable" -- doc/specification/model-work/04-worker-launch.adoc pm-runtime/doc/developer/runtime-launch.adoc doc/Traceability.adoc` finds none of them at `11ec6b72` and all three after; ADR 014 no longer says an empty member was accepted before — fails at `11ec6b72`; the two-slot known-value case and the adjacent-slot guard case of the check fail when their branch is removed — fail at the pre-fix tree of the plan (the failing run id recorded); the presence tests compare the check's kept indices with the composer's `fill` — a deliberate change of `fill` fails one; the throwing `register()` test fails at `11ec6b72` (the spacing turn of a live worker released) and holds after; no wall-clock upper bound of `StartSpacingInterleavingTest` is shorter than the bound it is measured against; the residual is stated in both directions in ADR 014, the guide and the watch entry, and the operator's answer is recorded; `verify -Ppre-commit` (its rewrites reviewed, those of any file that is not this plan's not shipped), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` are green, targeted `-Dtest` where a full verify exceeds the host's budget; the open Sonar issues of the pull request are fixed or dismissed on the operator's selection.

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled. The lines are those the orchestrator's analysis read at `11ec6b72` (deliverables 7 to 9), at `88680dd` and `03fdfe5` (deliverables 10 and 11), and the re-ground records below.
- **Tests first** for 8 and for 11(a): the failing run id of each is in the progress note.
- **Work to the Done-when.** Do not stop to ask the operator which part to continue with; the one R07 question (deliverable 9) is answered: FIX, operator 2026-11-28.
- **Every carried item gets an outcome** in the landing message and the pull request: adopted into a deliverable, split off to a NAMED existing plan, or dropped, each with its reason.
- **Documents say what the code does.** Where a statement and the code disagree and the statement is the specification's, the code is the defect and the question goes to the operator; where the code is right, the statement is corrected.
- **No dependency or plugin is added.** No more than 100 files per pull request.

### Re-ground records carried from PLAN-V2-259 (BINDING over any contradicting older text)

## Part B (from PLAN-V2-214) — Re-Ground Record of 2026-11-28 (cleanup, forty-seventh run, at `0a47c6ca`, BINDING over any contradicting older text of this spec)

*Numbering note: the deliverable numbers in this record are those of PLAN-V2-214; in this plan the numbers are those of PLAN-V2-259, 6 higher (214's deliverable 3 is deliverable 9 here).*

## Part B (from PLAN-V2-214) — Re-Ground Record of 2026-12-02 (cleanup, sixty-third run, at `515630b4`, BINDING over any contradicting older text of this spec)

*Numbering note: the deliverable numbers in this record are those of PLAN-V2-214; in this plan the numbers are those of PLAN-V2-259, 6 higher (214's deliverable 3 is deliverable 9 here).*

## Claim Labels

**Part B (from PLAN-V2-214).**



- OBSERVED: the rule (d) loop starts at position 1 and the comment names element 0 as the enrolled executable — read at `WorkerVectorCheck.java:180-190`
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: WorkerVectorCheck.java:181-193 rule (d) loop starts at position 1; comment :184-186
- OBSERVED: the parent of #641 already refused an empty tool member — `git show 11ec6b72^:pm-runtime/src/main/java/de/planmarshall/runtime/launch/WorkerVectorCheck.java` line 339 `tool.isEmpty() || !tools.contains(tool)`
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: WorkerVectorCheck.java HEAD :403 adds !named.add(tool); only the duplicate is new
- OBSERVED: `carried()` ends an unknown slot at `rendered.indexOf(next literal, cursor)` — read at `WorkerVectorCheck.java:341-350`
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: WorkerVectorCheck.java:335-351 carried(): unknown slot ends at the next literal cursor :349-350
- OBSERVED: the false-refusal scenario of deliverable 9 follows from that code (the earliest `-` of `gen-1` ends the first value, the rest fails the path grammar of rule (c)) — derived by the leaf and re-read by the orchestrator; not run
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Derived from carried() :349 and conforms() :366; earliest dash in gen-1 cuts the first value so rule (c) refuses; derived by reading, not run
- OBSERVED: The sweep-test and BuildOutputParser lines hold as quoted, but WorkerSupervisor.java:327-336 moved (register :427, spacing().ended in the !started finally :432-436; re-scoped at 69595c5c5 after #761) and StartSpacingInterleavingTest has no wall-clock thresholds (HarnessStartSpacing(Duration,LongSupplier) :82, LONG_BOUND :64), so deliverable 11(b) is settled. (re-scoped at 4e0ee0cfb)
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Now matches main: WorkerSupervisor.java register :427 and spacing().ended in the !started finally :433-434; HarnessStartSpacing :82; StartSpacingInterleavingTest injected clock so 11(b) is settled
- HYPOTHESIS: the specification's reading of the flag test in the composer is on the rendered element — confirm/refute at `doc/specification/harness-profiles/02-placeholders.adoc` and `LaunchComposer.java:447` (verify-at-outline)
  - verdict: unverifiable | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Code differs: LaunchComposer.java:447 tests isFlag on the rendered element, WorkerVectorCheck.java:226 on the template element; no flag statement in 02-placeholders.adoc
- HYPOTHESIS: a deliberate release of the spacing turn at the end of the worker is possible without an invented seam — confirm/refute at `HarnessStartSpacing.java` and `WorkerSupervisor.java:327-336` (verify-at-outline)
  - verdict: unverifiable | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Design question: HarnessStartSpacing.ended() exists but a started worker whose register() threw has no WorkerEnding hook; a test with a throwing register would settle it
- Verify-first clause: if a statement of deliverable 7 was corrected by a merge since `11ec6b72`, the deliverable shrinks to what is left; say so in the landing message.
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Condition not met: ADR 014 unchanged since #641; 04-worker-launch.adoc:162 and Traceability.adoc:1301 still say names each tool once

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/launch/WorkerVectorCheck.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/launch/WorkerVectorCheckTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/launch/LaunchFixtures.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/launch/LaunchComposerTest.java`, `pm-core/src/main/java/de/planmarshall/core/profile/ProfileValidator.java`, `pm-core/src/test/java/de/planmarshall/core/profile/ProfileValidatorTest.java`
- OBSERVED: `doc/specification/model-work/04-worker-launch.adoc`, `doc/specification/harness-profiles/01-profile-schema.adoc`, `doc/Traceability.adoc`, `doc/implementation-watch/model-work.adoc`, `pm-runtime/doc/developer/runtime-launch.adoc`, `pm-core/doc/developer/core-profile.adoc`, `pm-runtime/doc/adr/runtime-launch/010-the-composed-vector-is-parsed-back.adoc`, `pm-runtime/doc/adr/runtime-launch/014-the-vector-check-bounds-a-slot-by-known-values-and-both-ends.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildOutputParser.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/start/PendingEntryRecordsSweep.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/start/PendingEntryRecordsSweepTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/worker/HarnessStartSpacing.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/worker/StartSpacingInterleavingTest.java`

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`

## Dependencies and Sequencing

- No dependency: PLAN-V2-200, 187 and 201 are merged (#641, #620, #567).
- Overlaps with (class level): PLAN-V2-208 (shares `WorkerSupervisor.java` and `StartSpacingInterleavingTest.java`; a multi-file overlap is the operator's decision: run 208 first or rebase), PLAN-V2-193 (`WorkerSupervisor.java`), PLAN-V2-148 (`runtime-launch.adoc`), PLAN-V2-146, 147 and 168 (`ProfileValidator.java`), PLAN-V2-192, 194, 211 and 213 (`doc/Traceability.adoc`; a single shared file is no block). The gate decides at emit.
- Adjacent to: PLAN-V2-168 and PLAN-V2-203 (they name `LaunchComposer`), PLAN-V2-283 (the other half of the cut of PLAN-V2-259; no shared file but `doc/implementation-watch/model-work.adoc` if 283 edits the watch).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-282-vector-check-text-tests-residual-and-187-201-points.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
