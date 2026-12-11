# PLAN-CL-45: Work packages for the task envelope and the Task Diff Record (document-only)

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
package: none (creates `task-envelope-execution` and `task-diff-record`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. DOCUMENT-ONLY: no Java, no schema, no build of production code changes.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R05, R07, R08, R19. (R05: the index and the package files are the deliverable; R19: the surface is declared per file. The Java rules R02, R10 to R15, R18 and R20 do not apply: no code, no schema and no test changes. The `plan-marshall` documents skills `ref-asciidoc` and `ref-documentation` apply.)

Plan parameters:

- R06 developer documentation: none; no module documentation changes. The package files and the index rows are the deliverable.
- **Read the skills first.** `ref-asciidoc` and `ref-documentation` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-documents/skills/`, and the other package files of `doc/plans/` for their shape; say in the first progress note which you read.

## Objective

`own-calls` waits on "the task envelope with its `submit` link and the Task Diff Record (no work package)" (`doc/plans/README.adoc:231`), and nothing else in the repository names them as packages. This plan writes the two missing package files, `task-envelope-execution` and `task-diff-record`, each as tasks that name the specification sections that are their single statement, with a Trace and a Done When; adds their index rows; changes the waits of `own-calls`; and reads the sibling packages for rows that must now wait on them. The code plans that implement the packages are `PLAN-CL-46` and `PLAN-CL-47`. This plan builds no code and invents no behaviour: a task states what its section states, and a gap is named.

## Provenance

- `PLAN-V2-294 D1` (the package `task-envelope-execution`): deliverable 1.
- `PLAN-V2-294 D2` (the package `task-diff-record`): deliverable 2.
- `PLAN-V2-294 D3` (the index, the `own-calls` row and the dependent rows): deliverable 3.
- The seven Carried Open Items of `PLAN-V2-294` (extent, the undefined task snapshot, the ordering inside one transaction, the `yield_reason` list, the verification re-run, `change_attribution`'s consumer, the chains): each is answered by a specification statement the plan finds, by an operator answer (the task snapshot: G5; the verification re-run's route: H17), or named as an open specification point in a task or in the pull request, deliverables 1 and 2.
- Owed outside: none. The code plans `PLAN-CL-46` and `PLAN-CL-47` are the successors, not an outside recipient.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The package `task-envelope-execution`.** `doc/plans/task-envelope-execution.adoc` (new), in the shape of the other package files: title, a link back to the index, a `[horizontal]` block with _Roadmap item_ (Milestone 9: "Implement Phase 5 (`phase-5-execute`): serial envelope tasks of the writer role `implement`, the entity unit for single-submit tasks, the envelope return evaluation, task questions", read from the roadmap in the documentation repository at its `origin/main`), _Where_ (`pm-workflow`: the envelope entity unit, the return evaluation; `pm-core` `core.store`, beside `task-record.schema.json`: the plan-task record and its codec) and _Status, milestone and dependencies_ pointing to the index, then Tasks, Trace and Done When. Five tasks, each naming its section: (1) the plan-task record and its statuses (`store-schemas/06-task-and-references.adoc` § Task Record; `phase-workflows/03-q-gate-and-execute.adoc` § Task Envelope Execution, item 4, the dependency-ordered yield); (2) the envelope entity unit, the states `envelope.task.active`, `envelope.task.awaiting_answer`, `envelope.completed` and the links `submit:TASK-NNN`, `ask:TASK-NNN`, `infeasible:TASK-NNN`, `yield:envelope-M` (`state-catalogue/10-entity-units.adoc`; `model-work/06-envelopes-questions-deadlines.adoc` § Sequential Task Yield; `hypermedia-format/02-link-grammar.adoc`); (3) the early ends and the closed `yield_reason`, the remaining plan tasks to `envelope-(M+1)` (item 3; `model-work/06` item 4); (4) the return evaluation `execute.evaluate-envelope-return` with its outcomes in precedence (`question_pending`, `infeasible_pending`, `chain_tail`, `remediation_chain_tail`, `continue`, `all_complete`), the re-offer of a task ended without its submits, then `lost` and the exit `hand_back` (item 1; `model-work/09-completion-usage-and-spend.adoc` § Return Evaluation); (5) the allocation of the next envelope at `execute.envelope-ready` from the packed envelopes of `envelope-packing` (`state-catalogue/03-plan-phases-4-5-land.adoc`, `execute`). _Left out:_ the verification of a submit and the Task Diff Record (`task-diff-record`), the own calls (`own-calls`), the wiring of the packing into `plan.describe-tasks` (built by `PLAN-CL-44` Deliverable 3), the chain-tail commit, the deliverable build, the verification sweep, re-planning and remediation, the continuation of a task after its question (`question-continuation`), the rendering in the clients. _Trace:_ `PM-WF-14`, `PM-WF-5`; the watch items `PM-WATCH-DISP-1`, `PM-WATCH-PHASE-6` and `PM-WATCH-GEN-47`. _Done When:_ the watch items and the tests the tasks name (a two-task envelope submitted in order, a chain tail ending the entity with the rest in `envelope-(M+1)`, a yield, an infeasible task stopping only its transitive dependents, each return outcome in its precedence, a task ended without submit re-offered and then `lost`, a link not offered refused). Verify first: read each section before writing its task; a task whose section does not say what it builds is reported, not guessed. Task (3) names `MetricsRow.YieldReason` (`pm-core` `core.store`, four values, `metrics.schema.json:61`) as the closed set the early end records (grilling pass 4, E-16).
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
2. **The package `task-diff-record`.** `doc/plans/task-diff-record.adoc` (new), same shape; _Roadmap item_: Milestone 9, "Implement the task `submit:TASK-*` contribution check, raising `footprint_violation` only for a boundary breach and recording the rest as unplanned changes"; _Where_: `pm-workflow` (the verification on `submit:TASK-NNN`), `pm-core` (the `task_diff` row, `change_attribution`). Five tasks: (1) the snapshot of a task and the paths changed since the previous task's (`phase-workflows/03-q-gate-and-execute.adoc` § Task Envelope Execution, item 2 (c); `store-schemas/04-epic-and-change-ledger.adoc` § Change Ledger Record, _Per-Task Attribution_); (2) the non-empty diff and the boundary check, `footprint_violation` for a breach only, a task whose profile is read-only exempt from the non-empty-diff refusal (item 2 (a); the protected paths; Workflow DSL § Independent Server-Side Transition & Parameter Validation); (3) the independent re-run of the declared verification command, which goes the build-job path that slots, queueing and gate honesty govern (item 2 (b); Job Runtime); (4) the Task Diff Record appended with the accepting transaction and the derived `change_attribution` (item 2 (c); _Attribution State_); (5) the unplanned changes with their provenance (`phase-workflows/03-q-gate-and-execute.adoc#unplanned-changes`). _Left out:_ the own calls and the check of a shortcut's `site` (`own-calls`), the pull-request section and the landing record that list the unplanned changes (the finalize packages), the commit, the build, the sweep. _Trace:_ `PM-WF-11`, `PM-IMPL-7`; Job Runtime § Working-Tree Hash; the watch items `PM-WATCH-STORE-11`, `PM-WATCH-PHASE-14` and `PM-WATCH-PHASE-6`. _Done When:_ two tasks with disjoint changes (disjoint `changed_paths`, never a shared range), a task with no change (an empty list present), a write outside the worktree (`footprint_violation`), a path beyond the declared intents (accepted, recorded unplanned, a modified `(read)` entry included), a failed re-run (no row), `change_attribution` `unavailable` when a snapshot could not be taken (the per-task keys absent, not zero). **Stated rules the tasks carry with their source:** the task snapshot is the digest set of the paths changed in the worktree since the base, so the first task's baseline is the base and a chain-tail commit does not reset the snapshot (Operator decision (2026-12-11, grilling G5)); a task whose profile is read-only is exempt from the non-empty-diff refusal, and the verification re-run goes the build-job path that slots, queueing and gate honesty govern (Operator (2026-12-11, grilling pass 2, H17)). Tasks (1) to (3) state them with these sources, and the specification sentences are written by `PLAN-CL-47`. **Open specification points the package file must not paper over:** when a snapshot "could not be taken"; the own-call check reads the task's Task Diff Record while the record is appended only after the verification passes; what the "passing verdict artifact" is. Where a point is unstated, the task names the gap and says the code plan waits for the specification text; this plan does not invent it, and it lists each point in the pull request body for the operator.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
3. **The index and the dependent rows.** Add the two rows to `doc/plans/README.adoc` before the row `own-calls` (`:228`), each `open`, Milestone 9, depending on: `task-envelope-execution` on `phase-sub-workflows` (the execute unit) and `decision-engine` (the question record of `ask:TASK-NNN`); `task-diff-record` on `task-envelope-execution` (the `submit:TASK-NNN` link). Change the waits cell of `own-calls` (`:231`) to `decision-engine` (the decision-log records), `phase-sub-workflows` (the Q-Gate and execute parts), `task-envelope-execution` and `task-diff-record` (its status stays `blocked`: its dependencies are not `done`). Read the package files of `change-map`, `remediation-units`, `re-planning`, `finalize-prune-and-land-files`, `question-continuation` and `worker-activity`, and add one of the two packages to a row's waits only where its text names the envelope, a `yield_reason`, `infeasible_pending` or the unplanned changes (`question-continuation.adoc` names the envelope and `re-planning.adoc` raises its `infeasible` trigger at `execute.evaluate-envelope-return`; the rest is unread at drafting: say in the pull request body which rows changed and why, and which were read and left). `doc/Traceability.adoc` (`PM-WF-14`, `:625`, its "Not implemented yet: ... the sequential task yield within an envelope" at `:662-664`) names the two packages in its remaining text.

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 and D2: each package file exists in the shape of the others; every task names the specification section that is its single statement; the tasks add no behaviour the sections do not state.
- D3: both rows and the changed `own-calls` cell exist; the dependent rows are as read; every relative link of the new files and of the changed cells resolves (checked against the documentation repository at its `origin/main`, read with `git show`, and against this checkout).
- The seven carried open items are each either answered by a specification statement the plan found, or named in a task or in the pull request body as an open specification point.
- Build: the pre-commit gate `verify -Ppre-commit` runs green over the unchanged code (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone). No coverage or integration-test run is needed: no production or test file changes.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: any Java, schema or POM change; the code of both packages (`PLAN-CL-46`, `PLAN-CL-47`); the remainder of the Phase 5 roadmap item that no package covers (the chain-tail commit, the deliverable build, the sweep, the exit barrier, `execute.worktree-init`, `execute.task-question`): it is `PLAN-CL-83`'s (see the delegated decision below); this plan cuts no package for it.
- Owed outside: none.
- Operator decisions still owed (R07): none.
- ADR rule: no ADR is written; the next free number of an ADR directory plays no part.
- Package files hold tasks only: status, milestone and dependencies live in the index row (R05). No assertion, test or double changes.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the Phase 5 remainder is PLAN-CL-83 (staged 2026-12-10); no further package question.
- Operator (2026-12-11, grilling pass 2, H14): the plan-task record and its codec live in `pm-core` `core.store`, beside `task-record.schema.json`; the _Where_ of `task-envelope-execution` says so.
- Operator (2026-12-11, grilling pass 2, H17): two points are stated rules, not gaps: (a) a task whose profile is read-only is exempt from the non-empty-diff refusal; (b) the verification re-run goes the build-job path (slots, queueing, gate honesty). The package `task-diff-record` writes them as rules in tasks (2) and (3).
- Orchestrator (2026-12-11, grilling pass 4, E-16, ~75 %): deliverable 1 drops the clause on the three-versus-four `yield_reason` disagreement; task (3) of `task-envelope-execution` records the early end's reason in the existing `MetricsRow.YieldReason` (`pm-core`).
- Orchestrator (2026-12-11, grilling pass 2): the open points G5 settled (the first task's baseline, a chain-tail commit's effect on the snapshot, the snapshot's content) are struck from deliverable 2's open points: the snapshot is the paths changed since the base, so the baseline is the base and a commit does not reset it.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: the row `own-calls` is `blocked`, Milestone 9, and its waits cell names "the task envelope with its `submit` link and the Task Diff Record (no work package)" (`README.adoc:228-232`); `doc/plans/` holds neither `task-envelope-execution.adoc` nor `task-diff-record.adoc`; `own-calls.adoc:33` uses the Task Diff Record as a test oracle.
- OBSERVED: the specification states the tasks: Task Envelope Execution items 1 to 5 (`phase-workflows/03-q-gate-and-execute.adoc:221-227`), `model-work/06-envelopes-questions-deadlines.adoc:85-95`, `state-catalogue/10-entity-units.adoc:76-98`, `store-schemas/04-epic-and-change-ledger.adoc:141-170` (Per-Task Attribution, Attribution State), `store-schemas/06-task-and-references.adoc:11-31`.
- OBSERVED: `yield_reason` has four values in `03-q-gate-and-execute.adoc:226`, `model-work/06:91` and `MetricsRow.YieldReason` (`MetricsRow.java:341`); `state-catalogue/10-entity-units.adoc:80` lists the three exits a worker takes (`off_track` is the server's), which is no disagreement to carry (grilling pass 4, E-16).
- OBSERVED: in code only pure pieces exist: `workflow/envelope` (`EnvelopePacker`), `TaskProtocol.submit` (the generic queue-task submit, `TaskProtocol.java:397`), `ChangeLedgerRecord.Kind.TASK_DIFF` (`:98`, refused without a `task_id` at `:424`) and `task-record.schema.json` with no Java reader; no producer of a `task_diff` row and no `change_attribution` exist in `pm-*/src`.
- OBSERVED: the row `envelope-packing` is `done` (`README.adoc:446`); `Traceability.adoc:625` (`PM-WF-14`; the text at `:662-664`) says the wiring into `plan.describe-tasks` and the sequential task yield are not implemented.
- HYPOTHESIS: no other package row needs the new packages beyond the ones the reading names; verify first by reading the six package files (Deliverable 3).
- HYPOTHESIS: the roadmap line for Milestone 9 in the documentation repository reads as quoted; verify first with `git -C /home/oliver/git/plan-marshall-documentation show origin/main:doc/roadmap.adoc` before quoting it.

## Expected Surface

- `doc/plans/task-envelope-execution.adoc` (new)
- `doc/plans/task-diff-record.adoc` (new)
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/plans/own-calls.adoc` (only if the outline finds a stale statement of its own wait; otherwise untouched)
- `doc/plans/question-continuation.adoc` (only if the reading adds a wait; otherwise untouched)
- `doc/plans/re-planning.adoc` (only if the reading adds a wait; otherwise untouched)
- Read only: `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `doc/specification/model-work/06-envelopes-questions-deadlines.adoc`, `doc/specification/model-work/09-completion-usage-and-spend.adoc`, `doc/specification/state-catalogue/10-entity-units.adoc`, `doc/specification/state-catalogue/03-plan-phases-4-5-land.adoc`, `doc/specification/hypermedia-format/02-link-grammar.adoc`, `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`, `doc/specification/store-schemas/06-task-and-references.adoc`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- `PLAN-CL-46` and `PLAN-CL-47` wait on this plan (their tasks are the package files' tasks). `PLAN-CL-48` waits on both of them.
- Overlaps: `doc/plans/README.adoc` and `doc/Traceability.adoc` are shared with every plan that edits the index; this plan touches only its own rows and `PM-WF-14`. `PLAN-CL-01` corrects other rows of the same table; the later plan merges `main` first. `doc/plans/question-continuation.adoc` and `doc/plans/re-planning.adoc` are shared with `PLAN-CL-72` and `PLAN-CL-43` respectively.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-45-task-envelope-and-diff-packages.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
