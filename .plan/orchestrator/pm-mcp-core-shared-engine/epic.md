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

- The order is one chain with two arms: SE-01, then the engine (SE-02, SE-03) and the verifier (SE-04, SE-05), then SE-06, SE-07, SE-08 (history.md:36-36).
- PLAN-SE-01 — runs; pull request 1352. Its code is additive; until PLAN-SE-06 the product runs on pm's own engine (history.md:37-37).
- PLAN-SE-02 — part 1 landed on 2026-12-30 (#1354, `0bb583327`): the split of the engine, the golden files and `EngineImportsTest` with a baseline. Part 2, which turns the imports around, runs; the row stays `running` until it lands. PLAN-SE-04 has landed (#1353, `landings/PLAN-SE-04.md`; before: history.md:38-38).
- PLAN-SE-03 — the plan that can end the move: it shows P1, P3 and P4. If the core would have to know a job, the decision "one core" goes back to the operator. It and PLAN-SE-05 also wait for cuioss/cui-workflow#70 (history.md:39-39).
- PLAN-SE-06 — broad; no other plan of any epic runs in `pm-workflow` beside it. PLAN-KIT-16 lands before it or starts after it (history.md:40-40).
- PLAN-SE-08 — mechanical, several pull requests because of the 100-file limit, the documents in one of their own; last (history.md:41-41).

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
- 2026-12-30 — **The five staged specs follow `main` at `256b12047`** (cleanup). SE-03 names the seam `StateWalk` and gets a fourth check before a call of the core, because the core never reads the clause `depends_on_config` (#1332). SE-05 gets the wait for cuioss/cui-workflow#70, which its header denied, the names of the check classes, and Rules 13 and 14 stay with the composition. SE-07 no longer looks for tests that read the specification (#1358). SE-08 has a "Done when" that can be met: the ledger, four comments in unit files and the names in seven golden files stood against it.
- 2026-12-30 — **The new order of findings within one state and one rule stays** (handle-open 8, 90 %, threshold 70). PLAN-SE-04 writes general findings before plan findings; the verdicts are the same, only the first finding a refusal names can be another one, and PLAN-SE-05 allows a different wording and number anyway. The wrong sentence in ADR workflow-verify/057 stays in the landing record.
- 2026-12-30 — **The defect of `SecretRedactor.redactGrowing` belongs to `pm-mcp-core-closure`** (handle-open 7, 95 %, threshold 70). Sent there with the full text and the seed (`shared-engine-landing-2026-12-30`); this epic stages nothing for it.
- 2026-12-30 — **Two outside waits are over** (handle-open 5 and 6, 95 %, threshold 70): those on PLAN-CL-108, -110, -116 and -117, all landed, and the wait of PLAN-CL-122 for PLAN-SE-04 (#1353). What still waits stands under Watches.

## Open Defects

- **The core cannot verify a composed plan with a pruned target, and only verified units run** (history.md:57-57). `verify.outcomes` of the core refuses an outcome that a prune record of pm settles, and a rule of a client can take no finding away. Read again on 2026-12-30: `OutcomesCheck` is unchanged at `280eeb8`, cuioss/cui-workflow#70 has no answer, and the ledger of `cui-workflow` does not name it: its epic `workflow-implementation` says that no plan runs and none can be emitted. So nobody works on it. It blocks PLAN-SE-03, PLAN-SE-05 and PLAN-SE-06 and will stop this epic as soon as SE-01 and SE-02 have landed. Owner: `cui-workflow`; who starts it there is the operator's word (handle-open 1).
  [keep: open_item — blocks three staged plans]

## Watches

- **cuioss/cui-workflow#70**, point 2: is a hold at every state a supported use? Point 3, WFP-2 against WFP-5, is documentation there and blocks nothing (history.md:61-61). Trigger: an answer there; every emit of this epic.
- The version of the core is a snapshot until `cui-workflow` releases 0.1.0, which waits for this epic (history.md:62-62). Trigger: the landing of PLAN-SE-07; then one change of the property.
- The core moves: its pages are cited at `915b681`. Up to `280eeb8` (2026-12-30) neither `workflow-core` nor a page of `doc/` changed (history.md:63-63). Trigger: every emit; re-read what changed since.
- PLAN-SE-03 and PLAN-SE-05 are read once more before their emit, when PLAN-SE-01 and part 2 of PLAN-SE-02 are on `main`. PLAN-KIT-16 of `pm-mcp-core-kit` is staged and must not run beside PLAN-SE-02, nor beside PLAN-SE-06 (history.md:64-64).
  [keep: owed_outside — `pm-mcp-core-kit` owns PLAN-KIT-16]
- PLAN-CL-121 of `pm-mcp-core-closure` comes after part 2 of PLAN-SE-02; PLAN-CL-122 no longer waits for this epic since #1353 (history.md:65-65). Trigger: the landing of PLAN-SE-02.
  [keep: owed_outside — `pm-mcp-core-closure` owns both plans]
- **Part 2 of PLAN-SE-02 turns less around than its spec asks.** Its session asked the operator and got the answer for the turn of `plan` and the façade of `verify`. After #1353 it decided to leave the engine's imports of `verify`, because `verify` stands below the engine now, and it says that it owes the operator this. By its progress notes the baseline of imports is empty and no cycle is left, which deliverable 1 wants; not read here, because the branch is not merged. Trigger: the landing of PLAN-SE-02; read `EngineImportsTest` and ADR workflow-engine/044 then.

<!-- condensed: history.md -->
