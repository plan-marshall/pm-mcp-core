# Epic: pm-workflow on the shared workflow engine (PM-1)

slug: pm-mcp-core-shared-engine

> Hand-written narrative for one epic under `.plan/orchestrator/pm-mcp-core-shared-engine/`. The layout and
> authority contract live in the central standard — see
> `persona-plan-orchestrator/standards/orchestration-model.md`. The ledger JSON files
> (`status.json`, the `queue/{PLAN-ID}.json` rows) and `resume_anchor.md` are the machine
> authority; any statement here that conflicts with them is stale prose.
>
> START HERE and the Ordered Queue are not in this file. They live in the generated,
> git-tracked `queue-view.md` next to it. `queue-view.md` is never hand-edited. A merge conflict in
> it is never merged by hand: merge the source files, run
> `python3 .plan/execute-script.py plan-marshall:plan-orchestrator:orchestrator regenerate-view --slug pm-mcp-core-shared-engine`
> on the merged tree, and `git add` the result.

## Vision

`pm-workflow` stops carrying a workflow engine of its own. The general half (the model of a workflow, its text format, the
general checks, the interpreter, the plain diagrams) comes from `de.cuioss:workflow-core` of `cuioss/cui-workflow`; pm keeps
what makes a workflow a plan, as a dialect of that core. This is the task `PM-1` of cui-workflow's implementation plan. It is
an epic of its own because it reaches through the five largest packages of `pm-workflow` and nobody may notice it: every
unit reads, verifies, prints and runs the same, and `status.json` is byte-identical. The epic is done when the moved code is
deleted, every test is green on the core, the specification points to the core for what is no longer pm's, and
`cui-workflow` has the answers to its points P1 to P4.

Sources: `cuioss/cui-workflow` at `915b681`, `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to
WFP-14), `doc/development/open-points.adoc`; the message `workflow-implementation-001`, archived in the inbox of
`pm-mcp-core-closure`; `pm-mcp-core` at `8e6ef3ce8`.

The standing rules are those of `pm-mcp-core-closure` (`standing-rules.md` there); each spec names the ones that bind it.

## Queue annotations

- **The order.** SE-10; then two arms: the engine (SE-11 and SE-12 in any order, then SE-03) and the verifier (SE-05, then SE-13, which also needs SE-12); then the switch (SE-06, SE-14, SE-15, SE-16), the deletion (SE-17, SE-07, SE-18) and the rename (SE-08, SE-19, SE-20), strictly one after the other.
- **One plan, one pull request, at most six deliverables** (operator, 2026-12-30, a soft cap; it holds for `land-spec` too). The one exception is SE-08: three pull requests of the same mechanical step.
- **The outside wait is over.** cuioss/cui-workflow#70, #73 and #74 have landed (`60b736b`, snapshot `0.1.0-20261231.071036-35`); no staged plan waits for another repository. PLAN-SE-01 (#1352), PLAN-SE-04 (#1353), PLAN-SE-02 (#1354, #1361) and PLAN-SE-09 (#1385) have landed, records in `landings/`. Until PLAN-SE-16 the product runs on pm's own engine (history.md:37-38).
- PLAN-SE-10 — running since 2027-01-01 in the runbook lane; pull request #1395. On 2027-01-02 it is green and waits for the required review; it conflicts with `main` in `Traceability.adoc` and `owed-outside.adoc` (rows of other plans), which its lane merges. PLAN-KIT-18 and PLAN-KIT-16 (staged) share files with it: not beside it without the operator's word.
- PLAN-SE-11, -12 and -05 — the next three, each waiting for PLAN-SE-10 alone. All three change the package `dialect` and its guide, so two of them side by side are the operator's choice. PLAN-SE-12 also shares two files with PLAN-CL-127 (running).
- Deliverables since 2026-12-31: SE-03 five (the clause of a guard went to SE-11), SE-12 four (the states of `finalize.pmwf` keep their names).
- PLAN-SE-03 — the plan that can end the move: it shows P1, P3 and P4, and SE-13 shows P2. If the core would have to know a job, the decision "one core" goes back to the operator (history.md:39-39).
- PLAN-SE-06, -14, -15, -16, -17, -07 and -18 — broad; no other plan of any epic runs in `pm-workflow` beside them. PLAN-KIT-16 lands before SE-06 or starts after SE-16 (history.md:40-40).
- PLAN-SE-08, -19, -20 — mechanical; last (history.md:41-41).

## Decisions

- 2026-12-27 — The epic is created and split on the operator's word ("yes, create the epic for PM-1 and split it"). `parallelization_scope` 1 is the default of the project and the profile `default` that of the skill; neither was asked, and the operator can change both. The chain has two arms, so a scope of 2 would let the engine and the verifier run side by side.
- 2026-12-27 — Eight plans in four workstreams. A smaller number was looked at: the switch (SE-06) with the deletion (SE-07) in one plan would take away the way back by one revert (WFP-12), and the rename (SE-08) inside another plan would hide its review in 200 moved files.
- 2026-12-27 — The first evidence comes early: the dialect (SE-01) and the run on the core (SE-03) stand before the switch and change nothing in the product, so a dead end costs the smallest part.
- 2026-12-27 — A bridge from the core's model to today's `WorkflowDefinition` stands from SE-01 to SE-06 (~85 %). Alternative: every reader moves at once; rejected, because parser, verifier, engine and 49 readers would change in one plan.
- 2026-12-27 — The adapter goes one state at a time (~80 %). `pm-design.adoc` names the hold for the pause alone. The core gives no trace of a chain, runs on fixed units and shows the hold the subject of the start of the step, while pm writes a line of history for each state, can compose a new version in the middle of a chain and reads a status its primitives have changed. A hold at every state with `resume` in between needs nothing new of the core.
- 2026-12-27 — The rename also changes one constant, two comments and one schema description of `pm-core`, against the wording of WFP-5 (~85 %): WFP-2 cannot hold otherwise. No plan stored under the old names is carried over, because the assembly does not depend on `pm-workflow` yet (R13; ~95 %).
- 2026-12-28 — **Operator: the dependency is approved**, `de.cuioss:workflow-core` (compile) with its test JAR (test) for `pm-workflow`. PLAN-SE-01 records it.
- 2026-12-28 — **Operator: up to three plans run in parallel** (`parallelization_scope` 3, before 1). SE-01, SE-02 and SE-04 share only the two append-only documents, so they can run side by side once their outside waits have landed.
- 2026-12-30 — **Operator: the runbook lane is the runner again** ("from now on, emit runbook-lanes again"); it ends the use of `land-spec`, with which PLAN-SE-01, -02 and -04 ran. The emit is `/plan-marshall-runbook-lane plan=<spec>` as in each spec's Hand-Off Command. The six staged specs are adapted: header, runner, split, build and hand-off. The lane reads a spec from the ledger worktree first, so an emit needs a commit there and no land. It stops when the local executor is older than the lane (`runbook_lane executor-skew`): check that before an emit.
- 2026-12-30 — **The five staged specs follow `main` at `256b12047`** (cleanup). SE-03 names the seam `StateWalk` and gets a fourth check before a call of the core, because the core never reads the clause `depends_on_config` (#1332). SE-05 gets the wait for cuioss/cui-workflow#70, which its header denied, the names of the check classes, and Rules 13 and 14 stay with the composition. SE-07 no longer looks for tests that read the specification (#1358). SE-08 has a "Done when" that can be met: the ledger, four comments in unit files and the names in seven golden files stood against it.
- 2026-12-30 — **The new order of findings within one state and one rule stays** (handle-open 8, 90 %, threshold 70). PLAN-SE-04 writes general findings before plan findings; the verdicts are the same, only the first finding a refusal names can be another one, and PLAN-SE-05 allows a different wording and number anyway. The wrong sentence in ADR workflow-verify/057 stays in the landing record.
- 2026-12-30 — **The defect of `SecretRedactor.redactGrowing` belongs to `pm-mcp-core-closure`** (handle-open 7, 95 %, threshold 70). Sent there with the full text and the seed (`shared-engine-landing-2026-12-30`); this epic stages nothing for it.
- 2026-12-30 — **Two outside waits are over** (handle-open 5 and 6, 95 %, threshold 70): those on PLAN-CL-108, -110, -116 and -117, all landed, and the wait of PLAN-CL-122 for PLAN-SE-04 (#1353). What still waits stands under Watches.
- 2026-12-30 — **Operator: no further plan until the two open issues of `cui-workflow` have landed.** #70 and #73 are in implementation. This answers the question who carries #70 out.
- 2026-12-30 — **The staged specs follow PLAN-SE-01** (cleanup, `f6eb2576a`). What the reading found in the dialect is folded where the surface is: the way to `VerifiedUnits`, the settled outcomes of each composed file and the wider coverage of compositions in SE-03; the three findings of the generic rules in SE-05; the differences in reading and printing and the one definition of the orders in SE-06. SE-05 puts the choice between the rule `land-lane` and the type of the Q-Gate input to the operator when it has shown what the unit does.
- 2026-12-30 — **The fixture `finalize.pmwf` gets the state names of the product** (`finalize.<name>`), in a commit of its own in PLAN-SE-03 (handle-open 4, 75 %, threshold 70). The core refuses an exit with the name of a state; the units of the product do not have one, by their specification.
- 2026-12-30 — **The hold at every state is settled** (handle-open 3, 95 %): `cui-workflow` answered that it is a supported use, with a test there. Point 3 of #70 is a deliverable there.
- 2026-12-30 — **The unstable `BuildLogBoundsTest` belongs to `pm-mcp-core-closure`** (handle-open 5, 95 %): a flaw of the test's data in `pm-core`, sent as `shared-engine-se-01-2026-12-30`.
- 2026-12-30 — **Operator: the case of the call is written to cuioss/cui-workflow#70** (handle-open 1). Posted as a comment while #70 is being built, before a pull request exists there.
- 2026-12-30 — **Operator: PLAN-SE-09 is staged before PLAN-SE-03** (handle-open 2, "1"). It adapts the dialect to #70 and #73 and closes F2, F4 and F6 of `landings/PLAN-SE-01.md`; it starts after both issues have landed. F1, a parameter written `text?`, it only pins: pm admits `text` and `text?` for one action, an action has one declaration, so the core has to give way (~90 %, by reading). Not taken: a pinned snapshot before #73 merges.
- 2026-12-30 — **`cui-workflow` agreed: settled outcomes hold for a call too** (#70, issuecomment-8223682503). Keyed by the unit and the state that make the call; planned there, not built. The open defect on it is closed; the merged form is checked with the watch on #70.
- 2026-12-30 — **The gap in pm's own rule for calls goes into PLAN-SE-09 as deliverable 5** (~80 %, threshold 70). It is the first plan to start, its deliverable 4 composes the versions that show it, and PLAN-SE-05 compares pm's verdict with the core's. Not taken: PLAN-SE-05, which measures that verdicts stay the same.
- 2026-12-30 — **Operator: the plans are searched for more that `cui-workflow` should cover.** Result: one new issue, cuioss/cui-workflow#74 (two points that block, four that cost a workaround, three small ones), and a line at #70 for the conformance kit (issuecomment-8224158080). Not asked: the rows its page `open-points.adoc` holds, a trace of a step, a value in `Frame`.
- 2026-12-30 — **PLAN-SE-03 and PLAN-SE-05 wait for #74, points 1 and 2; PLAN-SE-09 does not** (~90 %). The operator's rule, no plan before #70 and #73, stays as it is.
- 2026-12-30 — **Operator: pm takes the core's stricter rule on characters** (no-break space, private use, unassigned, half a surrogate pair). PLAN-SE-09, deliverable 3, stays as written; nothing is asked of `cui-workflow`.
- 2026-12-30 — **`VerificationContext` moves from `unit` to `verify` in PLAN-SE-03** (~90 %). The adapter stands in `engine` and needs `dialect`, which reads that class; without the move the engine would stand in a cycle with `unit` again. Not taken: a port of the engine for the dialect, because it would only hide the same class.

- 2026-12-30 — **cuioss/cui-workflow#70 has landed as agreed** (`7f4df28`, pull request 76) and the staged specs follow it. Compared by a read-only sub-agent and read again; nothing was run. By reading, its snapshot (published 2026-12-30, 18:24 UTC) turns no test of this repository red.
- 2026-12-30 — **The parameter written `text?` is answered in the dialect** (~90 %, threshold 70). The core now lets an act require what its action leaves optional, so `PrimitiveAction` declares every parameter optional and both forms bind. PLAN-SE-09, deliverable 4; F1 of `landings/PLAN-SE-01.md` is closed as a question to `cui-workflow`.
- 2026-12-30 — **An outcome of a link stays unsettled** (~80 %, threshold 70). The core would lift it, pm refuses it today, and the specification reads wider than the guide. The dialect does not hand it over, and PLAN-SE-09 makes the specification say what the guide says. Not taken: that pm admits it, because no unit needs it.
- 2026-12-30 — **The adapter knows by itself whether an event was taken** (~95 %, by reading `Passage` and `design.adoc`). PLAN-SE-03 said that an event is sent again after every stop; with a hold at every state that would run an act twice. Corrected in deliverable 4.

- 2026-12-30 — **Operator: the plans are cut smaller for the runbook lane** ("consider decomposing the plans again, saying at most 6 deliverables (soft cap). If necessary create additional plan"). Six staged plans became seventeen. The count was never above five; the size was: deliverable 4 of SE-03, 1 and 2 of SE-05 and 3 to 5 of SE-06 were plans of their own, 142 production and 122 test classes read the old model, and SE-08 and SE-09 needed several pull requests, while the lane carries one. New: SE-10 (from SE-09), SE-11 and SE-12 (from SE-03), SE-13 (from SE-05), SE-14 to SE-16 (from SE-06), SE-17 and SE-18 (from SE-07), SE-19 and SE-20 (from SE-08). No fact of the old specs is left out: compared sentence by sentence.
- 2026-12-30 — **The switch is four plans** (~80 %); this replaces "one plan and not two" of 2026-12-27. A class is switched as a whole, the projection stands where a switched class hands a unit to one that is not, and each plan is taken back by one revert, the last first. Not taken: two plans with the cut behind the composition, because the second would still hold about 130 classes.
- 2026-12-30 — **The choice on `[retry]` in the lane LAND is asked in PLAN-SE-12**, not in the verifier's plan (~85 %): without it no version of that lane gives a `Runtime`, which SE-12 has to show.

- 2026-12-31 — **cuioss/cui-workflow#73 and #74 have landed, every point of them built** (pull requests 77 and 79, `60b736b`). Compared in code with the seventeen staged specs and with `main` at `9799d9192`: read, not run. The operator's rule, no plan before these issues, is fulfilled.
- 2026-12-31 — **The clause `depends_on_config` goes to the dialect, in PLAN-SE-11** (~90 %, threshold 70). The core asks a `GuardClause` as one more term of the condition, with the same result as pm's `GuardEvaluator`. The check before the call in PLAN-SE-03 falls away.
- 2026-12-31 — **The resolver says yes for every input, and pm keeps its rules for the arguments of a call** (~85 %, by reading). The core asks `InputResolver.binds` for the input and not for the call, and any input can be bound to a slot; so it no longer refuses a required input that a call leaves out. PLAN-SE-13, deliverable 2, keeps that part of `CallContractCheck`.
- 2026-12-31 — **The fixture `finalize.pmwf` keeps its state names** (~95 %); this replaces the decision of 2026-12-30. The core now admits an exit with the name of a state when the state is a terminal with that outcome, and the three findings are gone on `main`.
- 2026-12-31 — **`plan.aborted` is named by the dialect in PLAN-SE-09** (~90 %), with `enteredByClient`. It is one line of the dialect and no matter of the composition, so it left PLAN-SE-12.
- 2027-01-01 — **PLAN-SE-09 has landed** (#1385, `4d3f4aab5`; `landings/PLAN-SE-09.md`): five of five deliverables, no major. Its one finding in the code goes into PLAN-SE-10, deliverable 2: pm refuses a reserved word as the name of an exit, as the core does (~90 %, threshold 70; the specification refuses it for the name of an outcome, and no unit has one). Not taken: a second pinned difference.
- 2027-01-02 — **Operator: the next plans are emitted as `/land-spec`** ("emit next plans as land-specs"); it replaces the runbook lane of 2026-12-30. The 15 staged specs are adapted: header, runner, split, build, Sonar and hand-off; PLAN-SE-10 keeps the lane it runs in. A plan over 100 files is split by the run itself, and PLAN-SE-20 opens its documentation pull request itself. `land-spec` reads the spec in the main checkout first, so an adapted spec is landed before its emit.

## Open Defects

- **pm's own rule for calls does not read the settled outcomes** (major; pointed out by `cui-workflow` at #70, confirmed by reading on 2026-12-30, not run). `CallContractCheck` refuses an exit whose routes were all pruned with a record. By the specified plan unit no version after `START` composes in the lanes LAND and ADOPT: `phases.finalize` routes `loop_back_outline` into a pruned call. The fixture `defaults/plan.pmwf` cannot show it, because Rule 3 refuses it there already (`phases.execute`, or `phases.finalize`, is reached from pruned states alone); the test needs the specified router. No test has the case, and `plan-marshall-mcp` ships no unit yet, so no plan is hit today. PLAN-SE-10, deliverable 4.
  [keep: open_item — PLAN-SE-10 closes it]

## Watches

- The version of the core is a snapshot until `cui-workflow` releases 0.1.0, which waits for this epic (history.md:62-62). Trigger: the landing of PLAN-SE-07; then one change of the property.
- The core moves: the specs cite `60b736b`, compared on 2026-12-31; nothing newer on 2027-01-02. Trigger: every emit; re-read what changed since.
- **Collected for one later issue at `cui-workflow`** (operator, 2026-12-31); none of it blocks a staged plan. (a) `InputResolver.binds` is asked for the input, not for the call: a dialect that admits a slot for every input loses the finding on a required input a call leaves out. (b) `open-points.adoc` does not name the arguments of a call as a difference to pm's validator: a left-out required input, a slot that is not declared or does not fit, a literal for a typed input, an empty list. (c) `Step.Held` does not tell the hold of a primitive from that of the state. (d) Only if a plan shows the need: an opaque value in `Frame` (PLAN-SE-11, deliverable 1), an exit with the name of a state that is no such terminal (PLAN-SE-13, deliverable 3). Trigger: the landing of PLAN-SE-03 and PLAN-SE-13, whose answers on P1 to P4 go there anyway; a point that blocks a plan is asked at once.
  [keep: open_item — collected until the landing of PLAN-SE-03 and PLAN-SE-13]
- **A merge in `cui-workflow` can break the build here without a change here**: `version.cui-workflow` is a `SNAPSHOT` with `updatePolicy` `always`. On 2026-12-31 #1374, #1375 and #1377 turned red that way until #1379. Trigger: a change of the public types there; then the dialect follows before other pull requests are judged red.
- PLAN-KIT-16 of `pm-mcp-core-kit` is staged and must not run beside PLAN-SE-06 to PLAN-SE-16 (history.md:64-64).
  [keep: owed_outside — `pm-mcp-core-kit` owns PLAN-KIT-16]

> ↪ Archived to history.md § "Settled on 2026-12-30: the landing of PLAN-SE-02" — two watches and one annotation, answered by the landing

> ↪ Archived to history.md § "Settled on 2026-12-30: the landing of cui-workflow#70" — one defect and one watch, answered by the merge

> ↪ Archived to history.md § "Settled on 2026-12-31: the landing of cui-workflow#73 and #74" — two defects and two watches, answered by the merges

<!-- condensed: history.md -->
