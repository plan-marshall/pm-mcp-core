envelope_version=1
sender_type=plan
sender_id=rb-cl-77-chat-plan-revision
epic=pm-mcp-core-closure
kind=landing
created=2026-12-23T16:34:10Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-77-chat-plan-revision
epic=pm-mcp-core-closure
pr=#1198
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

# Landing of PLAN-CL-77 (the chat on a plan)

Pull request #1198, merged through the merge queue as `aa7550861` on 2026-12-23. Head of the branch at the merge:
`1e3601f66`. Merge base of the work: `f8fabe0de`.

## Standing rules

Revision s6 (2026-12-22). Rules of the spec: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.
Executor 0.1.2311, lane 0.1.2313: the last number differs by 2, continued as the owner's decision of 2026-12-22 allows.

## Deliverables

All seven in #1198, none left out.

1. The proposal window: `workflow.chat.ProposalWindow` (one window per plan, a second queued revision refused with
   `conflict`, the chosen pause carried through `ProposalWindow.PausePort`). ADR workflow-chat/004.
2. The apply of an accepted revision: `workflow.chat.PlanChatApply` (`accept` asks `ReplanApply.precheck` and writes
   the status member `queued_revision`; `boundary` applies it, or clears it as lapsed or refused), `core.store`
   `QueuedRevision`, `WorkflowStatus.queuedRevision`. ADRs workflow-chat/005 and core-store/153 (in-place schema
   change, named in the digest pin of `ConfigFileKindPinTest`; format version stays 1).
3. Chat inside a decision of a plan: the decision's chat goes through the same window; a revision that removes the
   asking task withdraws the decision (`PlanChatApply.DecisionWaitPort`).
4. The change of the plan's intent: `workflow.chat.IntentRevision` (a revision carrying the revised intent, or a
   follow-up for paths outside). ADR workflow-chat/006.
5. An infeasible task can be re-integrated and the plan finishes: `NewTask.replaces`, repointing of dependents in
   `RevisionGuards`, `WorkflowStatus.answeredInfeasibleTasks()`, `EnvelopeReturn.evaluate` with the answered set.
   ADR workflow-engine/038.
6. The submit refuses what the apply would refuse: `ReplanApply.precheck` is the one list of refusals; the revised
   intent survives the return to authoring (`outline_gate_passed` latch). ADR workflow-engine/039.
7. (a) A cycle through the submitting plan's own pull request is found (`PrerequisiteCycle.find` with the submitting
   plan), before observability is asked. (b) `ReferencesStore` refuses a changed `declared_files` of a deep plan after
   a review revision; the hole statement of ADR core-store/142 is removed.

Specification, watch and traceability changed in the same pull request (`phase-workflows/08-dynamic-re-planning.adoc`,
`03-q-gate-and-execute.adoc`, `store-schemas/02-workflow-state-store.adoc`, `doc/Traceability.adoc`,
`implementation-watch/phase-workflows.adoc`); developer documentation `workflow-chat.adoc`, `workflow-engine.adoc`,
`core-store.adoc`; package file `doc/plans/chat-plan-revision.adoc`.

Failing-run evidence at the head with the fixes disabled, then restored: pm-workflow 5 failed of 119
(`PrerequisiteCycleTest.cycleThroughOwnPullRequestOfAnUnlistedPlan`, `ReplanApplyTest.deferredInfeasibleDeliverableEnds`,
`.planFinishes`, `.unwiredValidatorRefuses`, `EnvelopeReturnTest.answeredTaskLetsThePlanComplete`); pm-core 2 failed of
48 (`ReferencesStoreTest.refusesDeclaredChangeOfDeepPlanAfterReviewRevision`,
`QueuedRevisionTest.keptAfterTheReturnToAuthoring`). The classes of deliverables 1 to 4 did not exist at the merge base.
Held, with new tests: `reviewed_criterion_changed` on a deferred criterion.

Builds at `1e3601f66`, through the build server, no `--timeout`: `verify -Ppre-commit` green with no rewrite,
`verify -Pcoverage` green, `verify -Pintegration-tests -pl pm-core -am` green. A plain `verify` ran green at
`7e44c964a`.

## Hypotheses

- A pause port in `core.spi`: refuted, there is none. The window declares its own `ProposalWindow.PausePort`; the
  adapter is the assembly's.
- PLAN-CL-76's `DecisionChat`: not landed, no such class. Deliverable 3 is built on the window and
  `PlanChatApply.DecisionWaitPort`.
- "A revision removes the asking state": the specification has no form for it; implemented as the withdrawal of the
  decision whose asking task the revision removed.
- `TaskGraphValidator` of the expected surface: untouched, the graph check stayed in `RevisionGuards`.
- The classifier and profile rule of a new task: owned by the domain build extensions, not the engine; row in
  `owed-outside.adoc` and an implementation note in the specification.

## Findings

- `sonar_open_issues`: 0 at `1e3601f66` (count confirmed, analysis at the head); quality gate `OK`, new coverage
  96.5 %. The first analysis listed two `java:S3776` (constructor of `WorkflowStatus`, `EnvelopeReturn.evaluate`);
  both split in `bfc180b7e`.
- CodeRabbit (required) reviewed `7e44c964a`: 6 threads, 7 findings in the review body (own count; `review-gate`
  reports 0 body findings). Fixed: a replacement of an infeasible task only in the re-planning of its own trigger and
  never in a chat's revision; a task's re-entry at the outline keeps a queued chat revision; a new task that depends
  on a replaced task is repointed; the own pull request is a cycle before observability; the window's callbacks name
  the proposal; an owed release of the pause is retried by every closing call; a pausing plan applies after its
  running task. Answered without a change: no amendment and no report at an outline re-entry (ADR workflow-engine/036,
  the reviewer withdrew it), and the two "derive from the schema" findings. Two follow-ups of the reviewer in the
  threads were both right and fixed (`2aa20bece`, `1e3601f66`).
- Sourcery (optional) refused the pull request for its size (3,952 changed lines over its limit of 2,500).
- The specification has no `applies` value for a boundary without a plan task; the accept requires a boundary task
  unless the plan is paused (ADR workflow-chat/005).
- `PlanFollow.onRevision` takes no transaction, and `queued_revision` names the turn, not the content: both recorded
  as consequences in ADR workflow-chat/005.

## Decisions taken without asking

- `ProposalWindow.PausePort` instead of a port in `core.spi`, pause form `after_task`.
- `queued_revision` and `outline_gate_passed` as in-place members of `status.schema.json` under ADR core-store/153.
- A chat's revision may not use `replaces` (`replaced_task_invalid`).
- Merged on CodeRabbit's one full review (`review_complete_after_handling`). Commits no full review saw: `f41f7fbd3`,
  `409fc37dc` (merge of `main`), `2aa20bece`, `35133ac00` (merge of `main`), `1e3601f66`. The reviewer did answer in
  the threads up to `f41f7fbd3`.
- `main` was merged twice (PLAN-KIT-07 with a conflict in `doc/plans/owed-outside.adoc`, both sets of rows kept;
  PLAN-CL-49 without conflict); the gates were repeated each time.

## Questions asked

None.

## Residue

- Owed outside, rows in `doc/plans/owed-outside.adoc`: to `plan-marshall-mcp` the adapters and callers of a plan's
  chat revision (among them the adapter of `PausePort`, which must release only the pause it set), the routes, events
  and unit text, the profile rule of a new task, the answered infeasible tasks handed to the envelope return; to
  `pm-mcp-clients` one row.
- The runbook: `main` moved twice during the review gate, each move cost a full round of builds (about 40 minutes
  with the build server shared by other sessions). The local prune reported `partial` because GitHub had already
  deleted the remote branch at the merge; local and remote refs are gone.
