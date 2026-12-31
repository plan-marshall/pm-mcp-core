# History: pm-workflow on the shared workflow engine (PM-1) — verbatim record of `epic.md`, append-only, cited as `history.md:START-END`
<!-- condense-generation: 1 -->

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

- The order is one chain with two arms: SE-01, then the engine (SE-02, SE-03) and the verifier (SE-04, SE-05), then SE-06, SE-07, SE-08. SE-02 and SE-04 need neither the core nor SE-01.
- PLAN-SE-01 — the only plan that needed a word of the operator: the new dependency, approved 2026-12-28. Its code is additive; until PLAN-SE-06 the product runs on pm's own engine.
- PLAN-SE-02, PLAN-SE-04 — neutral splits of the two largest classes. They are worth having even if the move ends.
- PLAN-SE-03 — the plan that can end the move: it shows P1, P3 and P4. It waits for the answer of `cui-workflow` to the pruned outcome. If the core would have to know a job, the decision "one core" goes back to the operator.
- PLAN-SE-06 — broad; no other plan of any epic runs in `pm-workflow` beside it. PLAN-KIT-16 lands before it or starts after it.
- PLAN-SE-08 — mechanical, several pull requests because of the 100-file limit; last.

## Decisions

- 2026-12-27 — The epic is created and split on the operator's word ("yes, create the epic for PM-1 and split it"). `parallelization_scope` 1 is the default of the project and the profile `default` that of the skill; neither was asked, and the operator can change both. The chain has two arms, so a scope of 2 would let the engine and the verifier run side by side.
- 2026-12-27 — Eight plans in four workstreams. A smaller number was looked at: the switch (SE-06) with the deletion (SE-07) in one plan would take away the way back by one revert (WFP-12), and the rename (SE-08) inside another plan would hide its review in 200 moved files.
- 2026-12-27 — The first evidence comes early: the dialect (SE-01) and the run on the core (SE-03) stand before the switch and change nothing in the product, so a dead end costs the smallest part.
- 2026-12-27 — A bridge from the core's model to today's `WorkflowDefinition` stands from SE-01 to SE-06 (~85 %). Alternative: every reader moves at once; rejected, because parser, verifier, engine and 49 readers would change in one plan.
- 2026-12-27 — The adapter goes one state at a time (~80 %). `pm-design.adoc` names the hold for the pause alone. The core gives no trace of a chain, runs on fixed units and shows the hold the subject of the start of the step, while pm writes a line of history for each state, can compose a new version in the middle of a chain and reads a status its primitives have changed. A hold at every state with `resume` in between needs nothing new of the core.
- 2026-12-27 — The rename also changes one constant, two comments and one schema description of `pm-core`, against the wording of WFP-5 (~85 %): WFP-2 cannot hold otherwise. No plan stored under the old names is carried over, because the assembly does not depend on `pm-workflow` yet (R13; ~95 %).
- 2026-12-28 — **Operator: the dependency is approved**, `de.cuioss:workflow-core` (compile) with its test JAR (test) for `pm-workflow`. PLAN-SE-01 records it.
- 2026-12-28 — **Operator: up to three plans run in parallel** (`parallelization_scope` 3, before 1). SE-01, SE-02 and SE-04 share only the two append-only documents, so they can run side by side once their outside waits have landed.
- 2026-12-28 — **Operator: the plans run with the project skill `land-spec`.** The specs name it as their runner already. The emit is `/land-spec <spec>` as in each spec's Hand-Off Command; the row's lane stays `runbook`, because the ledger has no value of its own for `land-spec`.

## Open Defects

- **The core cannot verify a composed plan with a pruned target, and only verified units run.** pm admits an outcome without a route where a prune record settles it (`InstancePruner.settledOutcomes`, `WorkflowValidator.verify(definition, settledByPrune)`); the rule `verify.outcomes` of the core refuses it, and a rule of a client can add a finding and take none away. The page of the move does not name it, and its measure (18 templates and the fixtures) cannot show it. Source: the reading at this decomposition, 2026-12-27. It blocks PLAN-SE-03, SE-05 and SE-06, not SE-01, SE-02 and SE-04. Owner: `cui-workflow`, reported as cuioss/cui-workflow#70 (point 1).

## Watches

- **cuioss/cui-workflow#70** (opened 2026-12-27 on the operator's word): the pruned outcome (blocks SE-03, SE-05, SE-06); whether a hold at every state is a supported use; WFP-2 against WFP-5, with the clients' texts. Trigger: an answer there; every emit of this epic.
- The version of the core is a snapshot until `cui-workflow` releases 0.1.0, which waits for this epic. Trigger: the landing of PLAN-SE-07; then one change of the property.
- The core moves: its pages are cited at `915b681`. Trigger: every emit; re-read what changed since.
- Waits outside: cuioss/cui-workflow#70 (SE-03, SE-05, SE-06) and PLAN-KIT-16 (SE-06). PLAN-CL-108, -110 and -116 landed on 2026-12-28; the specs were read again at `0a4367daf`, and what they changed is written into SE-01 to SE-05 and SE-08. PLAN-CL-117 (#1332) and the wait reasons of #1337 landed on 2026-12-29; SE-02 and SE-04 were read again at `42d35319c`. SE-03 and SE-05 are read again before their emit, also for what the clause of a guard does at run time (#1332).
- PLAN-CL-121 and PLAN-CL-122 of `pm-mcp-core-closure` (staged) change files that SE-02 and SE-04 split: they come after these two. Trigger: the landing of SE-02 and of SE-04.
  [keep: owed_outside — `pm-mcp-core-closure`, `pm-mcp-core-kit` and cuioss/cui-workflow]
<!-- end-condense-generation: 1 -->

## Settled on 2026-12-30: the landing of PLAN-SE-02

Moved from `epic.md`. Closed by the merge of #1361 (`25aecabc7`), analyzed in `landings/PLAN-SE-02.md`.

- PLAN-SE-02 — part 1 landed on 2026-12-30 (#1354, `0bb583327`): the split of the engine, the golden files and `EngineImportsTest`. Part 2, which turns the imports around, is pull request 1361; the row stays `running` until it lands.
- PLAN-CL-121 of `pm-mcp-core-closure` comes after part 2 of PLAN-SE-02 (history.md:65-65). Trigger: the landing of PLAN-SE-02.
  [keep: owed_outside — `pm-mcp-core-closure` owns the plan]
- **Part 2 of PLAN-SE-02 turns less around than its spec asks.** By the text of #1361 the engine may name `ast`, `dsl`, `input`, `finalize` and `verify`, each held to name none above it, and the baseline is empty; no cycle is left, which deliverable 1 wants. The operator was asked before #1353 and not since. Trigger: its landing; read `EngineImportsTest` and ADR workflow-engine/044 then.

## Settled on 2026-12-30: the landing of cui-workflow#70

Moved from `epic.md`. Closed by the merge of pull request 76 there (`7f4df28`, ADR-0020 there); the watch on #73 goes on in `epic.md`.

- **The core refuses a unit whose act declares a parameter `text?`** (F1). `BindingCheck.act` compares the optional flag, pm compares name, type and bounds. A unit pm admits does not run then (PLAN-SE-03, PLAN-SE-05). No declaration of the dialect fits both forms, so it is a matter of `cui-workflow`: asked at #70 on the operator's word (issuecomment-8224005552), not answered yet.
  Answered: an act may require what its action leaves optional. PLAN-SE-09, deliverable 4, declares the parameters of an action optional.
- **cuioss/cui-workflow#70 and #73** land. Trigger: their merge and the snapshot behind it; then compare the merged form with PLAN-SE-03 and -05 (_Waits outside_), and only then `next`.

## Settled on 2026-12-31: the landing of cui-workflow#73 and #74

Answered by the pull requests 77 and 79 of `cuioss/cui-workflow` (`60b736b`), and for the red build by PLAN-CL-122 (#1379). The entries as they stood in `epic.md`:

- **The new snapshot of #73 turns a test of `main` red.** `version.cui-workflow` is a `SNAPSHOT` that each build fetches anew (`.mvn/settings.xml`, `updatePolicy` `always`), and `Mutations.GAPS` pins nine lines the core refuses; #73 admits six of them without a change here (`entry state`, `link next state`, `detour:state`, three lists as a default). From its publication `PlanUnitReaderTest` fails in every pull request of the repository. PLAN-SE-09 takes it as the first plan after the wait.
- **The core cannot bind an input with a default or a slot, and refuses `plan.aborted`** (they block PLAN-SE-11 and PLAN-SE-12, and through them PLAN-SE-03 and PLAN-SE-13; read on 2026-12-30, not run). `CallsCheck.isOwed` and `Passage.call` ask the resolver only for a type of the dialect; `GraphCheck` refuses a state that no route reaches. Asked as cuioss/cui-workflow#74, points 1 and 2.
- **cuioss/cui-workflow#74** is answered and lands. Trigger: an answer there, or its merge; then PLAN-SE-11, -12, -03 and -13 are compared with it, PLAN-SE-10 for point 5, PLAN-SE-15 for point 6 and PLAN-SE-17 for the diagram.
- **cuioss/cui-workflow#73** lands. Trigger: its merge and the snapshot behind it; then compare the merged form with PLAN-SE-09, and with -10, -11, -12, -03, -05 and -13 (_Waits outside_), and only then `next`.
