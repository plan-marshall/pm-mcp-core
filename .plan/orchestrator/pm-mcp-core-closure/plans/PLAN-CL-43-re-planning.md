# PLAN-CL-43: Re-planning a running plan: record, triggers, unit, actions and guards, budget and fallback

epic: pm-mcp-core-closure
workstream: WS-07-planning-phases-lanes-replanning
lane: runbook
package: re-planning (Tasks 1 to 4 and 6)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: the record's format version stays 1; R14: `core.store` is changed; R15: `pm-workflow` code, the `replan` unit is a fixture copy.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc`, `pm-workflow/doc/developer/workflow-plan.adoc`, `workflow-engine.adoc` and `workflow-unit.adoc`; ADR directories `pm-core/doc/adr/core-store/`, `pm-workflow/doc/adr/workflow-plan/` and `workflow-engine/` (next free number of each at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A running plan can be re-planned: the server raises one of three triggers (`infeasible`, `merge_conflict`, `ceiling`) at fixed checkpoints, the project-owned unit `replan` judges it, the server applies a validated revision and the plan re-enters its phase, or takes a conservative fallback. The record in the status store has a schema and a list of member names and nothing that reads or writes it; the triggers, the unit's outcomes, the guards (among them the refusal of a prerequisite wait that closes a cycle) and the budget with its fallback are specified and not built. This plan builds them. It builds no chat revision, no default unit text and no finalize re-entry path.

## Provenance

- `re-planning` Task 1 (the record `replan_pending`, `replans[]`, `follow_ups[]`): deliverable 1.
- Task 2 (the triggers and their detection, the declared thresholds): deliverable 2.
- Task 3 (the unit `replan` with its task and outcomes): deliverable 3.
- Task 4 (the actions and their guards, apply and re-entry, `prerequisite_cycle`, follow-up plans): deliverable 4, without the staging of a follow-up as an epic row, which is `PLAN-CL-12`'s (Orchestrator (2026-12-11, grilling pass)). The report kind `plan.revised` (a source `PLAN-CL-20` owes to the re-planning plan) is written by deliverable 4.
- Task 6 (the budget and the conservative fallback): deliverable 5.
- Task 5 (the apply path of a revision from a chat): `PLAN-CL-77`.
- Owed outside: the default `replan.pmwf` and its drift test: `plan-marshall-mcp` / `default-units-and-drift-tests`; the rejection reason `prerequisite_cycle` is already in the closed list of the documentation repository; the chat and its read-back: `PLAN-CL-75`, `PLAN-CL-77`; the finalize re-entry and merge path: `PLAN-CL-54`, `PLAN-CL-55`; running `PLAN-PV-09`'s trial merge at the re-plan checkpoint and handing its result to deliverable 2 as a value: `plan-marshall-mcp` (listed in `PLAN-CL-01`'s owed-outside register).

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The re-planning record, typed (tests first, R10, R14).** (a) Verify first: read `replan-record.schema.json` (its `$defs`), `WorkflowStatusCodec` (the names `replan_pending`, `replans`, `follow_ups` are in `MEMBERS` and retained as opaque members), `WorkflowStatus` (`Renewal` carries `replan_id`), `RemovedSchemaMembersTest` and the specification (`store-schemas/17-re-planning.adoc#replan-record`). (b) The three members are typed values of `WorkflowStatus`, read strictly and written in schema order: a trigger (`infeasible`, `merge_conflict` or `ceiling` with its evidence key), the record per judged trigger with `decided_by` (the task, the server fallback with its reason, the operator's chat), and the follow-up record with its kind (`split`, `deferred` or `prerequisite`). A record of a newer format version is refused. (c) The tests: the record per `decided_by` against its schema; a newer format refused; an unknown trigger kind refused with the member named — each fails at `820d9a5c` (the members are retained opaque).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The triggers and their detection at the fixed checkpoints (tests first, R10).** (a) Verify first: read the specification's Triggers & Detection and Declared Thresholds (`phase-workflows/08-dynamic-re-planning.adoc#replan-triggers`, `#replan-constants`), `LoopBackBudget` and `CompositionRules`; the triggers `base_advanced` and `downstream_limit`, the declaration `base_overlap_min_files` and the checkpoint `finalize.review-cap-check` are removed from the specification, and `execute.replan-check` fetches nothing. (b) The pure detection of each trigger from recorded or freshly observed facts: `infeasible` (no runnable plan task and a deliverable with an `infeasible` plan task, evidence the set of task ids), `merge_conflict` (a trial merge conflicting in at least `conflict_min_files` files, evidence the base commit and `HEAD`), `ceiling` (the `exhausted` outcome of a remediation call); `infeasible` is taken from `PLAN-CL-46` D4's return outcome `infeasible_pending` (no runnable task left and a deliverable with a task of status `infeasible`), handed in as a value with its task ids read from `PLAN-CL-46`'s plan-task statuses, never re-derived here (grilling pass 4, E-17); once per evidence (no second record of the same kind and key), at most one trigger per checkpoint in the order `infeasible`, `ceiling`, `merge_conflict`; a plan of the `land` or `adopt` lane takes its fallback without a task; every evaluation of `merge_conflict` that measured a value appends a `replan.trigger` decision-log record through the writer of `PLAN-CL-32`. The trial merge itself is an operation of the git contract (`PLAN-PV-09`); its result (the conflicting files, the base commit and `HEAD`) enters here as a value the caller hands in, and this plan neither calls the operation nor compiles against its types. (c) The tests: each trigger raised at its checkpoint from fixture evidence (`infeasible` from a handed-in `infeasible_pending` outcome, none without it), written to `replan_pending` and never raised twice for recorded evidence; the order at one checkpoint; the fallback of a lane without an outline; the threshold bounds `1` to `50` — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The unit `replan`, its task and its outcomes (tests first, R10).** (a) Verify first: read the specification (`state-catalogue/12-re-planning.adoc`, `phase-workflows/08-dynamic-re-planning.adoc#replan-task`), the fixture `pm-workflow/src/test/resources/unit-fixtures/defaults/replan.pmwf`, `ProjectUnitLoader` and the unit declarations (`replan_budget`, `conflict_min_files`, `prerequisite_wait_seconds`). (b) The unit's closed outcomes and the engine's reading of them: `reentered`, the wait, the hand-back, the follow-up and the fallback; the task's facts carry the trigger, its evidence and the server-computed transitive dependents of an infeasible task; the declarations are read from the unit the plan instance binds, bounded as the specification fixes (team-owned, no operator key). (c) The tests over the fixture copy: each outcome with its re-entry and the cleared `replan_pending`; a declaration beyond its bound refused with the unit named; the thresholds read from the bound unit's digest — each fails at `820d9a5c` or is reported as held by the loader.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The actions and their guards, apply and re-entry (tests first, R10).** (a) Verify first: read the specification's Actions & Guards, Apply, Re-Entry & Instance Version and Follow-Up Plans & Split Pull Requests, `PlanInstanceComposer` (the instance version of event `replan`), `OutlineValidator` with `PLAN-CL-87`'s task derivation and dry-run, `PLAN-CL-87`'s `TaskGraphValidator`, `PLAN-CL-46`'s plan-task record and its statuses, and `PM-WATCH-PHASE-133`. (b) The six actions (`reintegrate_in_plan`, `split_change`, `defer_to_follow_up_plan`, `wait_for_prerequisite`, `rebase_and_reverify_only`, `hand_back`) each with `rationale`, `confidence` and the optional `corrects`; the guards of a first plan before anything is applied (the outline rules for every amended and new deliverable, the derivation dry-run of `PLAN-CL-87`, the plan-task graph through `PLAN-CL-87`'s `TaskGraphValidator` with its refusals `task_dependency_cycle` and `task_dependency_unresolved`, removing the last deliverable refused); this plan builds none of those guards, it calls them; `replan.apply` in one transaction (the outline written, the moved deliverables' plan tasks set to the status `removed` of `PLAN-CL-46`'s record, the gap per moved deliverable, the `amendments[]` entry appended through `PLAN-CL-32`'s amendment appender via a port this plan declares (EasyMock in the tests; the caller wires the appender; no edge), the instance version composed at event `replan`); the re-entry (`reentered` with new plan tasks, a revision without new tasks continuing where the plan stood); one report `plan.revised` per applied revision, written after the apply transaction committed through `PLAN-CL-20`'s port `ReportSink` (a port, EasyMock in tests; no hard edge; if `PLAN-CL-20` has not landed it when this plan runs, this plan declares it with `PLAN-CL-20`'s name and shape, `core.service.ReportSink`, and the later plan merges `main` first); the follow-up record per kind, with a recorded proposal for a plan without an epic. A `wait_for_prerequisite` whose prerequisite waits on the submitting plan, directly, through a third plan's prerequisites or as a `pull_request:<number>` that is the recorded pull request of a running plan, is answered `rejected` with the reason `prerequisite_cycle` and the plans of the cycle in `detail`, nothing applied, the task continuing. The staging of a follow-up as a row of the plan's epic (under the epic lock, through the epic store's staging seam) is `PLAN-CL-12`'s and not built here; this plan writes the follow-up record that `PLAN-CL-12` stages. (c) The tests: each action with its guard refusal; a two-plan, a three-plan and a pull-request cycle each refused with the plans named, with the matched control of a chain without a cycle accepted and each plan resuming when its prerequisite lands; the apply transaction atomic, with the moved tasks `removed` and one amendment appended through the port; a revision whose derived plan-task graph has a cycle refused by `PLAN-CL-87`'s `task_dependency_cycle` before anything is applied; one `plan.revised` report per applied revision and none for a refused one; a re-integration through the guards of a first plan at the next task boundary; a revision removing the last deliverable refused — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The budget, the conservative fallback and the statements (tests first, R10).** (a) Verify first: read the specification (`timeouts/01-job-budgets-and-waits.adoc#replan-budget`, `phase-workflows/08-dynamic-re-planning.adoc#replan-fallback`), `LoopBackBudget` and `WorkflowStatus.Renewal`. (b) `replan_budget` bounds the re-planning tasks per plan (`0` sends every trigger to its fallback), a `reentered` re-planning renews the retry and fix budgets of every remediation policy once (`policy_counters.<policy>.renewed_from`), the renewals are bounded by the budget, a spent budget or an unqualified `replan` role takes the conservative fallback with its reason (`handed_back` when Phase 5 committed work, else `returned`) and appends `replan.budget` and `replan.conservative` records' content, and the prerequisite wait is bounded by `prerequisite_wait_seconds` from its persisted start. (c) The tests: a spent budget with its fallback reason; `0` sending every trigger to the fallback; the renewal once per re-entry; a prerequisite wait expiring from its persisted start across a restart — each fails at `820d9a5c` or is reported as held by `Renewal`. (d) The statements of the five deliverables, written with their code: the developer guides, one ADR per design decision, `doc/Traceability.adoc` rows of `PM-WF-17`, `PM-WF-24` and `PM-WF-7`, watch item `PM-WATCH-PHASE-133` deleted where the cycle tests cover its guard, and the removal of Tasks 1 to 4 and 6 from `doc/plans/re-planning.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id; a part the code already holds (`Renewal`, the unit loader) is reported as held, not as new.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the default unit text, the trial-merge operation (`PLAN-PV-09`) and the run of it at the checkpoint (owed to `plan-marshall-mcp`), the epic-row staging (`PLAN-CL-12`), the guards of deliverable 4 (`PLAN-CL-87`) and the chat revision are listed as not built here.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the apply path of a revision from a chat (`PLAN-CL-77`), the chat (`PLAN-CL-75`), the finalize re-entry and merge path (`PLAN-CL-54`, `PLAN-CL-55`), the Q-Gate's loop-back to the outline (`PLAN-CL-44`), the git trial-merge operation (`PLAN-PV-09`), the staging of a follow-up as an epic row (`PLAN-CL-12`).
- Owed outside: see Provenance. The routes and the operator's client rendering of a re-planning: `plan-marshall-mcp`, `pm-mcp-clients`.
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 2, H1): deliverable 2's trial merge enters as a value; the emit no longer waits on `PLAN-PV-09`. Running `PLAN-PV-09`'s trial merge at the re-plan checkpoint and handing its result in is owed to `plan-marshall-mcp` (listed in `PLAN-CL-01`'s owed-outside register).
- Orchestrator (2026-12-11, grilling pass 3, E-1, ~85 %): deliverable 4's guards (the derivation dry-run, the plan-task graph, `TaskGraphValidator`) are built by `PLAN-CL-87` (Phase 4 remainder and the footprint record); this plan calls them and builds none.
- Orchestrator (2026-12-11, grilling pass 3, E-6, ~85 %): deliverable 2's `infeasible` is read from `PLAN-CL-46`'s plan-task statuses, and deliverable 4 sets the moved deliverables' plan tasks to `removed` in that record; this plan is ordered after `PLAN-CL-46` and `PLAN-CL-87`.
- Orchestrator (2026-12-11, grilling pass 3, C-2/E-3, ~85 %): the `amendments[]` entry of `replan.apply` is appended through `PLAN-CL-32`'s amendment appender via a port this plan declares (EasyMock in the tests; no edge to `PLAN-CL-32`); this plan builds no amendment writer.
- Orchestrator (2026-12-11, grilling pass 4, D-1/E-18, ~85 %): `ReportSink` (for `plan.revised`) is consumed as `PLAN-CL-20`'s port and declared here only if `PLAN-CL-20` has not landed it, with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`).
- Orchestrator (2026-12-11, grilling pass 4, E-17, ~70 %): deliverable 2's `infeasible` trigger takes `PLAN-CL-46` D4's return outcome `infeasible_pending` as a value; this plan does not re-derive it from the plan-task statuses.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: no `TaskGraphValidator` and no plan-task graph validation exists in `pm-*/src/main` at `820d9a5c`; `PLAN-CL-87` builds it with the derivation dry-run in `OutlineValidator`; `PLAN-CL-46` builds the plan-task record with its statuses.

- OBSERVED: `replan-record.schema.json` exists under `pm-core/src/main/resources/de/planmarshall/core/store/`, `status.schema.json:307-308` declares `replan_pending` and `replans`, and `WorkflowStatusCodec.MEMBERS` names `replan_pending`, `replans` and `follow_ups` (`:170`) as retained members; no Java type models them (`git grep` of `ReplanRecord` and `follow_ups` finds only the codec, the schema and `RemovedSchemaMembersTest`).
- OBSERVED: `WorkflowStatus.Renewal` carries the re-planning id (`WorkflowStatus.java:519-531`); no trigger detection, no `prerequisite_cycle` and no `replan.apply` exists in `pm-*/src/main`.
- OBSERVED: the fixture `replan.pmwf` is the only copy of the unit (`pm-workflow/src/test/resources/unit-fixtures/defaults/replan.pmwf`); `PlanInstanceComposer` knows `replan` as a content-addressed sub-unit (`PlanInstanceComposer.java:290-300`).
- OBSERVED: the specification names three trigger kinds and the order `infeasible`, `ceiling`, `merge_conflict` (`08-dynamic-re-planning.adoc:38-70`); `PM-WATCH-PHASE-133` is at `implementation-watch/phase-workflows.adoc:539`.
- HYPOTHESIS: no operation of `GitOperations` at `820d9a5c` offers a trial merge; `PLAN-PV-09` builds it, and deliverable 2 takes its result as a value of its own (no `pm-provider-git` type); verify first (Deliverable 2(a)).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/ReplanRecord.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/ReplanTrigger.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/FollowUpRecord.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReplanRecordTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/RemovedSchemaMembersTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanTriggers.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanActions.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanApply.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/PrerequisiteCycle.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/AmendmentPort.java` (new, name and home at outline; the port through which `replan.apply` appends its amendment to `PLAN-CL-32`'s appender)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/LoopBackBudget.java`
- `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (new only if `PLAN-CL-20` has not landed it, with its name and shape)
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProjectUnitLoader.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/ReplanTriggersTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/ReplanActionsTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/PrerequisiteCycleTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/unit/ProjectUnitLoaderTest.java`
- `pm-workflow/src/test/resources/unit-fixtures/defaults/replan.pmwf`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/doc/developer/workflow-unit.adoc`
- `pm-core/doc/adr/core-store/NNN-the-replan-record-is-a-typed-member-of-the-status.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-engine/NNN-a-prerequisite-wait-never-closes-a-cycle.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/re-planning.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/08-dynamic-re-planning.adoc`, `doc/specification/store-schemas/17-re-planning.adoc`, `doc/specification/state-catalogue/12-re-planning.adoc`, `pm-core/src/main/resources/de/planmarshall/core/store/replan-record.schema.json`, `PLAN-CL-87`'s `TaskGraphValidator` and the derivation dry-run of `OutlineValidator`, `PLAN-CL-46`'s plan-task record, the amendment appender of `PLAN-CL-32` (reached through this plan's port).

## Dependencies and Sequencing

- Depends on: PLAN-CL-40, PLAN-CL-46, PLAN-CL-87
- Waits outside this epic: none. The trial merge of `PLAN-PV-09` enters deliverable 2 as a value; this plan neither calls it nor compiles against its types, so it does not hold the emit (H1). Its run at the checkpoint is owed to `plan-marshall-mcp`.
- `PLAN-CL-32` supplies the decision-log writer of the `replan.*` records through a port this plan declares (EasyMock in the tests; the caller wires CL-32's writer), with no hard edge (edge policy, Operator decision (2026-12-11, grilling G4): the plan only appends records through the writer's seam); the `amendments[]` entry of `replan.apply` reaches `PLAN-CL-32`'s amendment appender through a port this plan declares, also with no edge; `PLAN-CL-20`'s `ReportSink` is called through its port (no hard edge). The guards of deliverable 4 are `PLAN-CL-87`'s and the plan-task statuses `PLAN-CL-46`'s, so this plan is ordered after both (the line above).
- Gate for `PLAN-CL-12` (the epic's reactions need re-planning; it also stages a follow-up as an epic row from the record built here), `PLAN-CL-77` (the chat's plan revision) and `PLAN-CL-80`.
- Overlaps: `WorkflowStatus` and `WorkflowStatusCodec` are shared with `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-17`, `PLAN-CL-18`, `PLAN-CL-22` and `PLAN-CL-42` (members in schema order; the later plan merges `main` first); `LoopBackBudget` with `PLAN-CL-41` and `PLAN-CL-42`; `PlanInstanceComposer` with `PLAN-CL-40`. The gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-43-re-planning.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
