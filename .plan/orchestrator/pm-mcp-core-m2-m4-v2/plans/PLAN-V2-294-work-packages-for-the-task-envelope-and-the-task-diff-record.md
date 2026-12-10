# PLAN-V2-294: Work packages for the task envelope with its submit link and for the Task Diff Record (document-only)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-03
origin: the operator's word of 2026-12-10 ("4: Stage / plan it, or how does it get work-packages?"): PLAN-V2-77 (`own-calls`) waits on "the task envelope with its `submit` link and the Task Diff Record (no work package)" (`doc/plans/README.adoc:222-226`). In this repository a work package is written by a plan in its own pull request (CLAUDE.md, Work Packages); this is that plan. Staged; Milestone 9 is outside the epic's staging window, so the emit is the operator's word.
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-294-work-packages-for-the-task-envelope-and-the-task-diff-record.md` and is queued as one row file, `queue/PLAN-V2-294.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (DOCUMENT-ONLY: no Java, no schema and no build of production code changes. The Java skills line of the plan parameters below does not apply; R10 and R12 to R16 apply only where a file they govern changes, and none does. R05 (the index and the package files) and R17 (the links check) are the rules that matter.)

Plan parameters:

- R06 developer documentation: no module documentation changes; the work package files and the index row are the deliverable; layout: workstream WS-03.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Write the missing work packages for the task envelope and the Task Diff Record, so that the index row `own-calls` can depend on named packages and PLAN-V2-77 can leave its wait. A package file holds tasks only: each task names the specification sections that are its single statement, with a Trace and a Done When; the status, the milestone and the dependencies live in the index row alone (`doc/plans/README.adoc#packages`; Project Setup § Planning the Work). This plan builds no code. It writes two package files, their index rows and the dependency change of `own-calls`; the code plans that implement them come later and are staged by the orchestrator from the packages.

The survey (a read-only leaf at `2ee7d70c`, 2026-12-10) found: Task Envelope Execution is specified in `doc/specification/phase-workflows/03-q-gate-and-execute.adoc` ("Task Envelope Execution & Independent Server Verification", items 1 to 4, `:221-227`, diagram `:186-218`), `model-work/06-envelopes-questions-deadlines.adoc` ("Sequential Task Yield Within an Envelope"), `state-catalogue/10-entity-units.adoc:76-98` (the entity states), `state-catalogue/03-plan-phases-4-5-land.adoc:84-97`, `hypermedia-format/02-link-grammar.adoc:78,159`, `store-schemas/04-epic-and-change-ledger.adoc:141-158` (the Change Ledger Record, "Per-Task Attribution", "Attribution State"), `store-schemas/06-task-and-references.adoc:23-31` and `model-work/09-completion-usage-and-spend.adoc` (Return Evaluation). In code only pure pieces exist: `workflow/envelope` (packing, `envelope-packing` is `done`), `TaskProtocol.submit` (the generic queue-task submit, not the plan-task `submit:TASK-NNN`), `ChangeLedgerRecord.Kind.TASK_DIFF` (storage only; no producer anywhere) and `task-record.schema.json` (no Java reads `tasks/TASK-*.json`). No package covers any of it.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **The package `task-envelope-execution`** (`doc/plans/task-envelope-execution.adoc`, new, in the shape of the other package files: title, link back to the index, a `[horizontal]` block with _Roadmap item_ (Milestone 9, "Implement Phase 5 (`phase-5-execute`): serial envelope tasks of the writer role `implement`, the entity unit for single-submit tasks, the envelope return evaluation, task questions"), _Where_ (`pm-workflow`: the envelope entity unit, the return evaluation, the plan-task store; `pm-core`: the plan-task record) and _Status, milestone and dependencies_ pointing to the index). **Tasks (five, each naming its section):** (1) the plan-task record and its statuses (Store Schemas § Task Record; Task Envelope Execution item 4, the dependency-ordered yield); (2) the envelope entity unit: the states `envelope.task.active`, `envelope.task.awaiting_answer`, `envelope.completed` and the links `submit:TASK-NNN`, `ask:TASK-NNN`, `infeasible:TASK-NNN`, `yield:envelope-M` (State Catalogue § Entity Units; Model Work § Sequential Task Yield within an Envelope; Hypermedia Format § Link Grammar); (3) the early ends and the closed `yield_reason`, the remaining plan tasks to `envelope-(M+1)` (items 1 and 3; Model Work item 4); (4) the return evaluation `execute.evaluate-envelope-return` with its six outcomes (`question_pending`, `infeasible_pending`, `chain_tail`, `remediation_chain_tail`, `continue`, `all_complete`, in that precedence) and the re-offer of a task ended without its submits, then `lost` and the exit `hand_back` (item 1; Model Work § Task Completion & Return Evaluation); (5) the allocation of the next envelope at `execute.envelope-ready` from the packed envelopes of `envelope-packing` (State Catalogue, Phase 5: `execute`). _Left out:_ the verification of a submit and the Task Diff Record (`task-diff-record`), the own calls (`own-calls`), the wiring of the packing into `plan.describe-tasks`, the chain-tail commit, the deliverable build, the verification sweep, re-planning and remediation, the continuation of a task after its question (`question-continuation`), the rendering in the clients. _Trace:_ requirements `PM-WF-14`, `PM-WF-5`; watch `PM-WATCH-DISP-1`, `PM-WATCH-PHASE-6`, `PM-WATCH-GEN-47` (documentation repository). _Done When:_ the watch items; tests: a two-task envelope submitted in order, a chain tail ending the entity with the rest in `envelope-(M+1)`, a yield, an infeasible task stopping only its transitive dependents, each return outcome in its precedence, a task ended without submit re-offered and then `lost`, a link not offered refused. The index row: `open`, depends on `phase-sub-workflows` (the execute unit) and `decision-engine` (the question record of `ask:TASK-NNN`), Milestone 9. Verify-first: read each section before writing a task; a task whose section does not say what it builds is reported, not guessed.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
2. **The package `task-diff-record`** (`doc/plans/task-diff-record.adoc`, new, same shape; _Roadmap item_: Milestone 9, "Implement the task `submit:TASK-*` contribution check, raising `footprint_violation` only for a boundary breach and recording the rest as unplanned changes"; _Where_: `pm-workflow` (the verification on `submit:TASK-NNN`), `pm-core` (the `task_diff` row, `change_attribution`)). **Tasks (five):** (1) the snapshot of a task and the paths changed since the previous task's (Task Envelope Execution item 2 (c); Store Schemas § Change Ledger Record, _Per-Task Attribution_); (2) the non-empty diff and the boundary check, `footprint_violation` for a breach only (item 2 (a); Workflow DSL § Independent Server-Side Transition & Parameter Validation); (3) the independent re-run of the declared verification command (item 2 (b)); (4) the Task Diff Record appended with the accepting transaction and the derived `change_attribution` (item 2 (c); _Attribution State_); (5) the unplanned changes with their provenance (Phase Workflows § Unplanned Changes). _Left out:_ the own calls and the check of a shortcut's `site` (`own-calls`), the pull-request section and the landing record that list the unplanned changes (finalize packages), the commit, the build and the sweep. _Trace:_ `PM-WF-11`, `PM-IMPL-7`; Job Runtime § Working-Tree Hash; watch `PM-WATCH-STORE-11`, `PM-WATCH-PHASE-14`, `PM-WATCH-PHASE-6`. _Done When:_ tests: two tasks with disjoint changes (disjoint `changed_paths`, never a shared range); a task with no change (an empty list present); a write outside the worktree (`footprint_violation`); a path beyond the declared intents (accepted, recorded unplanned, a modified `(read)` entry included); a failed re-run (no row); `change_attribution` `unavailable` when a snapshot could not be taken (per-task keys absent, not zero). The index row: `open`, depends on `task-envelope-execution` (the `submit:TASK-NNN` link), Milestone 9. **Open specification points the package file must not paper over (Carried Open Items below):** where the specification does not say what a task snapshot holds, the Task names the gap and says the code plan waits for the specification text; this plan does not invent it.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
3. **The index and the dependent rows.** Add the two rows to `doc/plans/README.adoc` before the row `own-calls` (`:222`); change the _waits on_ cell of `own-calls` to `decision-engine` (the decision-log records), `phase-sub-workflows` (the Q-Gate and execute parts), `task-envelope-execution` and `task-diff-record` (its status stays `blocked`: its dependencies are not `done`); read the package files of `change-map`, `remediation-units`, `re-planning`, `finalize-prune-and-land-files`, `question-continuation` and `worker-activity` and add `task-envelope-execution` or `task-diff-record` to a row's _waits on_ only where its text names the envelope, a `yield_reason`, `infeasible_pending` or the unplanned changes (the survey suspects these, unread: say in the pull request body which rows changed and why); `doc/Traceability.adoc` (`PM-WF-14` says "Not implemented yet: the wiring into `plan.describe-tasks`..., the sequential task yield within an envelope") names the two packages in its "Remaining" text. **Done when:** both package files and their rows exist, the row of `own-calls` names the two packages, every link resolves (R17: run the links check from the main checkout against the documentation checkout at its `origin/main`), and the pull request body lists the dependent rows it changed and the ones it left.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the leaf read `2ee7d70c` on 2026-12-10); drop what a merge since settled and name the commit.
- D1 and D2: each package file exists in the shape of the others, every task names the specification section that is its single statement, and the tasks add no behaviour the sections do not state.
- D3: the index rows, the `own-calls` dependency change and the dependent rows are as above; the links check reports no new broken link.
- The Carried Open Items below are each either answered by a specification statement the plan found, or named in a task or in the pull request body as an open specification point.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl no module (documentation only) -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Carried Open Items (found by the survey; NOT decided here; the orchestrator puts them to the operator one at a time)

1. **Extent.** The roadmap item for Phase 5 (`roadmap.adoc:617`) is larger than these two packages: the chain-tail commit, the deliverable build, the sweep, the exit barrier, `execute.worktree-init`, `execute.task-question`. No package covers that remainder; `phase-sub-workflows` task 7 lists only the bypass predicate, the `realized` composition, whole-tree widening and the per-deliverable build scope.
2. **"The previous task's recorded snapshot" is undefined:** `worktree_sha` is a digest and cannot yield a path delta; what is stored per snapshot, the first task's baseline, what a chain-tail commit does to it, and when "a task snapshot could not be taken" (`store-schemas/04:157`) are not stated. Task 1 of `task-diff-record` cannot be written without it.
3. **Ordering inside one transaction:** the own-call check "site is a path of the task's Task Diff Record" (`03:164`) but the record is appended only after the verification passes (`:225`) and own calls are recorded "in the transaction that accepts the submit" (`:165`); `site` is "a path with a line" and the record holds paths only.
4. **`yield_reason`** has four values in `03:226` and `model-work/06` item 4 (`chain_tail`, `question`, `context`, `off_track`); `state-catalogue/10-entity-units.adoc:80` lists three (stale?).
5. **The verification re-run (2b):** whether it goes through the build job path that slots, queueing and gate honesty govern; what the "passing verdict artifact" is; where a read-only task's "non-empty diff" exemption is stated.
6. **`change_attribution`** has no named consumer; the consumers are named only loosely (`03:151`).
7. **Chains:** the plan-task store and the decision log have no code; `own-calls` waits transitively on `decision-engine` (itself cut into PLAN-V2-23 and PLAN-V2-295 this pass) and `phase-sub-workflows`; the envelope entity unit and the execute unit are not in main resources (only a test fixture): whether the entity unit needs the plan unit composed first is unverified.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **Documentation only.** No Java, no schema, no POM. The Java skills line of the plan parameters above does not apply.
- **No invented behaviour.** A task states what its specification section states; a gap is named, not filled (the Carried Open Items).
- **Package files hold tasks only**; status, milestone and dependencies live in the index row (R05).
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the findings of the survey of the task envelope and the Task Diff Record at `2ee7d70c` (2026-12-10, a read-only leaf); the outline re-reads each.

- OBSERVED: the index row `own-calls` (`README.adoc:222-226`) is `blocked`, Milestone 9, and its _waits on_ cell names "the task envelope with its `submit` link and the Task Diff Record (no work package)"; `own-calls.adoc:33` and `PM-WATCH-PHASE-113` (`phase-workflows.adoc:1647-1665`) use the Task Diff Record as a test oracle.
- OBSERVED: `doc/Traceability.adoc:630-640` (`PM-WF-14`) says the wiring into `plan.describe-tasks` and the sequential task yield within an envelope are not implemented; `workflow-envelope.adoc:59-60` repeats it; the row `envelope-packing` is `done`.
- OBSERVED: `ChangeLedgerRecord` has `Kind.TASK_DIFF("task_diff")`, `taskId`, `deliverableId` and refuses a `task_diff` row without `task_id` (`:424-428`); no producer of a `task_diff` row, no `change_attribution` in code, no `own-call` schema, no envelope entity states, no `execute.evaluate-envelope-return`, no plan-task store (only `task-record.schema.json`).
- OBSERVED: the dependency statuses in the index at `2ee7d70c`: `phase-sub-workflows`, `decision-engine`, `question-continuation`, `worker-activity` open; `envelope-packing`, `slots-usage-and-budgets`, `workflow-engine`, `plan-instance` done.
- OBSERVED: the anchors of the sections have no explicit `[#...]` id; the package links use the auto-id form (`_task_envelope_execution_independent_server_verification`), as `PM-WATCH-STORE-11` does; `PM-WATCH-GEN-47` of the documentation repository points at that auto-id.
- OBSERVED: `process-and-overview` names "the envelope" in its _Left out_ with another meaning (the clients' contract in `pm-api`); the package name `task-envelope-execution` must not be confused with it.
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts.

## Expected Surface

Declared by file.

- HYPOTHESIS: `doc/plans/task-envelope-execution.adoc` (new), `doc/plans/task-diff-record.adoc` (new).
- OBSERVED: `doc/plans/README.adoc` (two rows, the `own-calls` row, the dependent rows the reading finds), `doc/Traceability.adoc` (`PM-WF-14` Remaining text).
- OBSERVED (read, not edited): `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `model-work/06-envelopes-questions-deadlines.adoc`, `model-work/09-completion-usage-and-spend.adoc`, `state-catalogue/10-entity-units.adoc`, `state-catalogue/03-plan-phases-4-5-land.adoc`, `hypermedia-format/02-link-grammar.adoc`, `store-schemas/04-epic-and-change-ledger.adoc`, `store-schemas/06-task-and-references.adoc`.

Not surface (R19): `doc/plans/README.adoc` is the index every package plan edits; the pull request touches it for these rows only.

## Dependencies and Sequencing

- Depends on: PLAN-V2-83
- PLAN-V2-83 is shipped. PLAN-V2-77 (`own-calls`, staged but blocked) waits on this plan for the two packages (not for their code: the code plans come later). Milestone 9 is outside the epic's staging window; this plan is staged on the operator's word of 2026-12-10 and the emit is the operator's.
- Overlaps with: `doc/plans/README.adoc` and `doc/Traceability.adoc` are shared with every plan that edits the index; the gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-294-work-packages-for-the-task-envelope-and-the-task-diff-record.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
