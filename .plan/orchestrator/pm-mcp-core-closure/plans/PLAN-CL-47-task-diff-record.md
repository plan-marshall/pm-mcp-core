# PLAN-CL-47: The Task Diff Record: the snapshot, the boundary check, the independent re-run and the unplanned changes

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
package: task-diff-record (created by PLAN-CL-45)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: format versions stay 1, and `task-record.schema.json` gains the snapshot member in place (J5); R14: `core.store`, the change ledger and the plan-task record; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-task.adoc` or `workflow-envelope.adoc` (the home is decided at outline), `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-workflow/doc/adr/workflow-task/` (last `005`) and `pm-core/doc/adr/core-store/` (next free number of each at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A task's `submit` is accepted on the server's own observation of the worktree, never on the worker's word: the task's change is measured against the previous task's snapshot, an empty diff and a breach of the boundary are refused, the declared verification is run again by the server, and the accepted change is recorded as a Task Diff Record in the transaction that accepts the submit. At `820d9a5c` the ledger row `task_diff` is a record kind that nothing produces, and `ProtectedPaths` has no caller. This plan builds the snapshot, the checks, the re-run through `core.spi.JobStarter` (its `StartRequest` widened with an argument map by `PLAN-CL-52` D4), the record with the derived `change_attribution` and the unplanned changes, written into `PLAN-CL-87`'s references record. It builds no own-call check (`PLAN-CL-48`) and no unit text.

## Provenance

- `PLAN-V2-294 D2`, the five tasks of `task-diff-record` (the package file is written by `PLAN-CL-45`): task 1 is deliverable 1, task 2 deliverable 2, task 3 deliverable 3, task 4 deliverable 4, task 5 deliverable 5.
- The specification's open point the package file of `PLAN-CL-45` carries (the ordering inside the accepting transaction): a deliverable below builds only what the specification text fixes and reports the rest as waiting. The verification re-run's route and a read-only task's exemption are stated rules (Operator (2026-12-11, grilling pass 2, H17)), built by deliverables 2 and 3.
- Owed outside: the unit text of `submit:TASK-NNN` and the route: `plan-marshall-mcp`. The `references.json` record that receives the unplanned changes is `PLAN-CL-87` D4's. The `## Unplanned Changes` section of the pull-request body and the landing record are `PLAN-CL-50`'s and the finalize packages' (plans of this epic, not outside).

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The snapshot and the paths changed since the previous task (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/03-q-gate-and-execute.adoc` § Task Envelope Execution, item 2 (c); `store-schemas/04-epic-and-change-ledger.adoc` § Change Ledger Record, Per-Task Attribution), `GitOperations` (`readFile` is the one operation that reads the worktree at `:163`; no tree listing, status or merge base exists), `ChangeLedgerRecord` (`changedPaths`, `worktreeSha`) and the working-tree hash of the job runtime (`job-runtime/03-parsers-and-gates.adoc`); the snapshot is the sorted path-and-content digest set of the worktree's paths changed since the base (Operator decision (2026-12-11, grilling G5)); the plan writes that sentence into the specification with the code. (b) A task's snapshot is taken at its start and at its end; `changed_paths` are the paths whose digest differs between the previous task's end snapshot and this task's end (disjoint across tasks, never a shared range); a snapshot that cannot be taken is recorded `unavailable`, never as an empty set. The snapshot is persisted as a new member of the plan-task record (`task-record.schema.json`, `PLAN-CL-46`'s `PlanTaskRecord` and its codec, with the parity test and the Task Record section of `store-schemas/06-task-and-references.adoc` changed together in place, format version 1; Operator (2026-12-11, grilling pass 4, J5)), written in the transaction that ends the task, so the previous task's end snapshot survives a restart. The tree read goes through the one `pm-core` `core.spi` worktree-read port `PLAN-CL-87` D5 declares, to which this plan adds the content-digest read of the changed paths (Operator (2026-12-11, grilling pass 4, J4)); it declares no port of its own and tests against an EasyMock double; the one adapter is owed to `plan-marshall-mcp`. (c) The tests: two tasks with disjoint changes giving disjoint `changed_paths`; a task with no change giving an empty list, present; a snapshot failure recorded `unavailable` with its reason; the snapshot member round-tripped through the plan-task codec in schema order and refused when malformed; the previous task's snapshot read back from the persisted record after a restart — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The non-empty diff and the boundary check, `footprint_violation` (tests first, R10).** (a) Verify first: read the specification (item 2 (a); Unplanned Changes, Boundaries Stay Hard; Protected Paths), `ProtectedPaths` and `PLAN-CL-53`, which completes its families, builds `ProtectedDiffAcceptance` (the operator's acceptance of a protected diff) and puts the commit-boundary check on them; this plan's check is the task-level counterpart and reads the same matcher and the same acceptance, never a second one. (b) A `submit` of a task whose change is empty is refused, except for a task whose profile is read-only, which is exempt (Operator (2026-12-11, grilling pass 2, H17); the plan writes the sentence into `phase-workflows/03-q-gate-and-execute.adoc` item 2 (a)); a change outside the plan worktree, in the main checkout where the platform confines no job, or on a protected path the operator has not accepted raises `footprint_violation` with the breaching paths; a path beyond the declared intents is not a breach. (c) The tests: each of the three breaches raising `footprint_violation` with its paths; a path beyond the declared intents accepted; an empty diff refused with the reason of the closed list; an empty diff of a read-only task accepted; the matched control of a task inside its footprint — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The independent re-run of the declared verification (tests first, R10).** (a) Verify first: read the specification (item 2 (b)), the job-runtime sections on the build job path, slots and gate honesty, `TaskProtocol`, the engine port `core.spi.JobStarter` (`StartRequest`, `StartResult`, `JobKind.BUILD`) as `PLAN-CL-52` D4 widened it (an argument map on `StartRequest`, passed by `pm-runtime`'s `SubprocessJobRunner` to the primitive), and name in the progress note what the re-run's request maps to. `pm-workflow` reaches the build job through that `pm-core` port, widened and never a new one (Operator (2026-12-11, grilling pass 2, H15, amended by grilling pass 3, I3)). (b) On `submit`, the server starts the task's declared verification command again as a build job (`JobKind.BUILD`) through `JobStarter`, the verb taken from the task's declaration and passed as an argument of the widened `StartRequest`, the build-job path that slots, queueing and gate honesty govern (Operator (2026-12-11, grilling pass 2, H17)), never trusting a worker-reported result. `JobStarter.start` answers `StartResult.Started` (a job id) or `StartResult.Refused` (`JobStarter.java:114-151`), never the job's end: on `Started` the task is held, `in_progress`, in the entity's `envelope.task.active` with the job id recorded as the state's `active_job` binding (`JobStarter.java:20`; the holding state is named in the specification sentence this plan writes); on `Refused` the verification is indeterminate, never a pass. The accept or reject is a pure function over the job's end outcome, applied in deliverable 4's accepting transaction when the job ends: a passing end accepts; a failing end leaves the task `in_progress`, appends no row and answers `rejected` with the failing verb's result; an end that cannot be judged (cancelled, timed out, indeterminate) is indeterminate, never a pass. The plan writes the route and the holding state as the specification's sentence in item 2 (b). (c) The tests over an EasyMock double of `JobStarter` and the pure function over end outcomes: `Started` holding the task with its `active_job`; `Refused` giving an indeterminate result; a passing end accepting; a failing end leaving no row; an unjudgeable end not accepting; the captured `StartRequest` carrying, as its argument, the verb taken from the task's declaration and never from the submit's parameters (a submit naming another verb leaves the argument unchanged) — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The Task Diff Record in the accepting transaction and `change_attribution` (tests first, R10, R14).** (a) Verify first: read the specification (item 2 (c); `store-schemas/04-epic-and-change-ledger.adoc` Per-Task Attribution and Attribution State), `ChangeLedgerRecord` (`TASK_DIFF` at `:98`, refused without a `task_id` at `:424-428`), `ChangeLedger` and the change ledger codec. (b) The accepting transaction of a `submit`, run when the re-run job of deliverable 3 ends and its pure function accepts, appends the `task_diff` row (its task, deliverable, `changed_paths`, `worktree_sha`) together with the status change of the task, and the derived `change_attribution` per deliverable and per task: `measured` with the per-task path counts, or `unavailable` where a snapshot could not be taken, the per-task keys absent and never zero. A row is never appended for a refused submit; an interrupted transaction leaves neither or both. (c) The tests: the row and the status change in one transaction; no row for a refused submit; `unavailable` with absent keys; the attribution derived from the rows alone (no second store) — each fails at `820d9a5c` (no producer of the row exists).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The unplanned changes with provenance and the statements (tests first, R10).** (a) Verify first: read the specification (`#unplanned-changes`, `PM-WATCH-PHASE-14`), `references.schema.json` (`realized_files`, `declared_files`, the `unplanned` description at `:29`) and the references writer, which is `PLAN-CL-87` D4's `references.json` record and codec in `pm-core` `core.store` (declared, realized and unplanned members). (b) The server records every path of `realized - declared` (a modified `(read)` entry included) as an unplanned change with its provenance (the task id and deliverable from the Task Diff Records, or the loop-back round from the change ledger) in the unplanned member of `PLAN-CL-87`'s record, accepted and never blocking, never extending `declared_files`; this plan builds no references writer of its own; for an epic plan an overlap with a sibling's declared surface is noted for the landing record only. (c) The tests: a path beyond the declared intents recorded with its task; a modified read entry recorded; a loop-back round's path with its round; the declared files unchanged — each fails at `820d9a5c`. (d) The statements of the five deliverables, written with their code: the developer guides, one ADR per design decision (the snapshot's contents, the re-run as a build job through `JobStarter`, the transaction's order), `doc/Traceability.adoc` rows of `PM-WF-11` and `PM-IMPL-7`, the watch items `PM-WATCH-STORE-11`, `PM-WATCH-PHASE-14` and `PM-WATCH-PHASE-6` deleted where a named test covers their guard, and the removal of the five tasks from `doc/plans/task-diff-record.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a snapshot or a re-run proved only against a double is reported as such, with the adapter of the content-digest read (owed to `plan-marshall-mcp`, J4) and the wiring of `SubprocessJobRunner` into the submit named as not shown.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the own calls and the check of a shortcut's `site` (`PLAN-CL-48`), the envelope entity unit and the return evaluation (`PLAN-CL-46`), the pull-request section and landing record that list the unplanned changes (`PLAN-CL-50`, the finalize packages), the commit, the build, the sweep, the operator's act on a protected diff (`PLAN-CL-53`).
- Owed outside: see Provenance.
- Operator decisions still owed (R07): none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable, except `task-record.schema.json`, which deliverable 1 changes in place by the snapshot member (J5, R13, format version 1). No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Operator decision (2026-12-11, grilling G5): the task snapshot is the digest set of the paths changed in the worktree since the base (it revises the delegated decision of 2026-12-10, "the task's declared paths"). The plan writes this as the specification's sentence in `phase-workflows/03-q-gate-and-execute.adoc` § Task Envelope Execution, item 2 (c), with its code.
- `## Unplanned Changes` of the pull-request body is `PLAN-CL-50`'s; this plan records the unplanned changes it renders.
- Orchestrator (2026-12-11, grilling pass 2, narrowed by grilling pass 4, J4): this plan reads the tree through a `pm-core` port (`PLAN-PV-01` says the consumers own their ports), now `PLAN-CL-87`'s one worktree-read port extended here; it waits on no port declaration of `PLAN-PV-01`.
- Operator (2026-12-11, grilling pass 2, H15; amended by grilling pass 3, I3): deliverable 3's re-run uses `core.spi.JobStarter` with `JobKind.BUILD`, implemented in this repository by `pm-runtime` (`SubprocessJobRunner`); no new `VerificationRerunRequest` port is declared. The port is widened, not replaced: `PLAN-CL-52` D4 adds an argument map to `StartRequest` and makes `SubprocessJobRunner` pass it to the primitive; nothing of the re-run is owed to `pm-runtime`.
- Operator (2026-12-11, grilling pass 3, I3): deliverable 3 passes the verb from the task's declaration as an argument of the widened `JobStarter.StartRequest` (`PLAN-CL-52` D4); the test shows the verb taken from the declaration, never from the submit. This plan is ordered after `PLAN-CL-52`.
- Operator (2026-12-11, grilling pass 3, I6): deliverable 5's references writer is `PLAN-CL-87` D4's record (declared, realized, unplanned members); this plan writes the unplanned changes into it and builds no writer of its own. This plan is ordered after `PLAN-CL-87`.
- Orchestrator (2026-12-11, grilling pass 3, E-6, ~85 %): this plan is ordered after `PLAN-CL-46` (the plan-task record and the `submit` link it verifies); it no longer runs in parallel with it.
- Operator (2026-12-11, grilling pass 2, H16): `PLAN-CL-53` is a hard dependency: the task-level boundary check reads its completed protected families and `ProtectedDiffAcceptance`.
- Orchestrator (2026-12-11, grilling pass 4, E-14, ~80 %): deliverable 3's `JobStarter.start` returns `Started` or `Refused`, never the job's end: `Started` holds the task `in_progress` in `envelope.task.active` with the job as its `active_job`, `Refused` is indeterminate, and the accept or reject is a pure function over the job's end outcome applied in deliverable 4's accepting transaction.
- Operator (2026-12-11, grilling pass 4, J5): the task snapshot is persisted as a new member of the plan-task record (`task-record.schema.json`, `PlanTaskRecord`, its codec and parity test, the Task Record section of the specification): the one explicit exception to the byte-stability of the shipped schemas in this plan, changed in place at format version 1 (R13).
- Operator (2026-12-11, grilling pass 4, J4): the tree read is the content-digest read this plan adds to `PLAN-CL-87` D5's one `core.spi` worktree-read port; this plan declares no git-read port of its own (narrows pass 3, E-4); the one adapter is owed to `plan-marshall-mcp`.
- Operator (2026-12-11, grilling pass 2, H17): a task whose profile is read-only is exempt from the non-empty-diff refusal; the verification re-run goes the build-job path (slots, queueing, gate honesty). Both are written as specification sentences in `phase-workflows/03-q-gate-and-execute.adoc` item 2 with the code.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: `ChangeLedgerRecord.Kind.TASK_DIFF` exists (`ChangeLedgerRecord.java:98`) and is refused without a `task_id` (`:424-428`); no class appends a `task_diff` row and no `change_attribution` exists in `pm-*/src/main`.
- OBSERVED: `GitOperations` offers `readFile` (`:163`) and no tree listing, status or merge base; `ProtectedPaths` (`pm-core/.../core/store/ProtectedPaths.java`) has no caller.
- OBSERVED: the specification fixes the item list (`03-q-gate-and-execute.adoc:221-227`), the unplanned changes (`:145-156`) and the attribution (`store-schemas/04-epic-and-change-ledger.adoc:141-170`); it does not define the content of a task snapshot.
- OBSERVED: `references.schema.json:29` describes the unplanned paths and the boundary breaches the guards refuse.
- OBSERVED (2026-12-11 at `5e1cef34e`): `core.spi.JobStarter` declares `JobKind.BUILD` (prefix `b`) and `StartRequest(scopeId, stateId, primitiveId)`; `pm-runtime`'s `SubprocessJobRunner` implements it (`SubprocessJobRunner.java:181`).
- SETTLED (grilling pass 3, I3): `StartRequest(scopeId, stateId, primitiveId)` carries no argument, so the verb cannot reach the primitive through the port as it stands at `5e1cef34e`; `PLAN-CL-52` D4 widens it with an argument map, and the re-run passes the declared verb there.
- OBSERVED: no `references.json` record or codec exists in `pm-*/src/main` at `820d9a5c`; `PLAN-CL-87` D4 builds it in `pm-core` `core.store`.
- HYPOTHESIS: the accepting transaction can append the ledger row and the status change atomically through the existing scope-store lock; verify first (Deliverable 4(a)).
- OBSERVED (`5e1cef34e`): `JobStarter.start` returns the sealed `StartResult` with `Started(jobId)` and `Refused(reason)` (`JobStarter.java:114-151`), and the engine records the job id as the state's `active_job` binding (`:20`); no job end is returned by `start`.
- OBSERVED (`5e1cef34e`): `task-record.schema.json` has no snapshot member (required `status`, `skills`, `target_files`, `steps`; `status` at `:24`).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/TaskSnapshot.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/ChangeAttribution.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedger.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProtectedPaths.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/WorktreeGitRead.java` (`PLAN-CL-87` D5's one worktree-read port, name as its outline chose it; this plan adds the content-digest read, J4)
- `pm-core/src/main/resources/de/planmarshall/core/store/task-record.schema.json` (the snapshot member, J5)
- `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java` and its codec (`PLAN-CL-46`'s; the snapshot member, J5)
- `pm-core/src/test/java/de/planmarshall/core/store/PlanTaskRecordTest.java` (the snapshot member's round trip and schema parity)
- `doc/specification/store-schemas/06-task-and-references.adoc` (the Task Record section: the snapshot member, J5)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/TaskSubmitVerification.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/TaskBoundaryCheck.java` (new, name at outline)
- Read only: `pm-core/src/main/java/de/planmarshall/core/spi/JobStarter.java` (the re-run's port, H15, as widened by `PLAN-CL-52` D4), `pm-core/src/main/java/de/planmarshall/core/store/ProtectedDiffAcceptance.java` (`PLAN-CL-53`), `PLAN-CL-87`'s references record and codec (`pm-core` `core.store`, name at its outline; written through, not changed)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/UnplannedChanges.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ChangeAttributionTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/TaskSubmitVerificationTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/TaskBoundaryCheckTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/UnplannedChangesTest.java` (new)
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/developer/workflow-envelope.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-core/doc/adr/core-store/NNN-a-task-snapshot-is-a-digest-set-of-the-changed-paths.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-envelope/NNN-the-verification-rerun-is-a-build-job-through-the-job-starter.adoc` (new; number at outline, R11)
- `doc/implementation-watch/store-schemas.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/task-diff-record.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- `doc/specification/phase-workflows/03-q-gate-and-execute.adoc` (the task-snapshot sentence, G5; the read-only exemption and the re-run's build-job route, H17)
- Read only: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`, `doc/specification/job-runtime/03-parsers-and-gates.adoc`, `pm-core/src/main/resources/de/planmarshall/core/store/references.schema.json`.
- Not surface (R19): a git-read port of this plan's own (J4: it extends `PLAN-CL-87`'s).

## Dependencies and Sequencing

- Depends on: PLAN-CL-45, PLAN-CL-46, PLAN-CL-52, PLAN-CL-53, PLAN-CL-87
- Waits outside this epic: `PLAN-PV-01` for the git provider's operation behind the content-digest read; it does not hold the emit (H1): the read is part of `PLAN-CL-87`'s `pm-core` port, extended here and tested with EasyMock, its one adapter owed to `plan-marshall-mcp` (J4), and no code of this plan calls or compiles against `PLAN-PV-01`'s work.
- Gate for `PLAN-CL-48` (its own-call check reads the Task Diff Record), for `PLAN-CL-49` directly (the change map needs the measured footprint, H18), and through them for `PLAN-CL-50`. This plan is ordered after the envelope plan `PLAN-CL-46`, which offers the `submit` link and the plan-task record (E-6); after `PLAN-CL-52`, whose D4 widens `JobStarter.StartRequest` (I3); and after `PLAN-CL-87`, whose D4 record receives the unplanned changes (I6).
- Overlaps: `ProtectedPaths` with `PLAN-CL-53` (a dependency since H16: it completes the matcher's families and builds `ProtectedDiffAcceptance`; this plan reads both and adds no family); `ChangeLedgerRecord` and `ChangeLedger` with `PLAN-CL-49` (read); `TaskProtocol` with `PLAN-CL-46` and `PLAN-CL-48`; `PlanTaskRecord`, its codec and `task-record.schema.json` with `PLAN-CL-46` (its author) and `PLAN-CL-87` (the graph check); `PLAN-CL-87`'s worktree-read port with `PLAN-CL-49` (the tree at a revision) and `PLAN-CL-83` (the status read), each adding its read (J4); `doc/implementation-watch/phase-workflows.adoc` with several plans. The gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-47-task-diff-record.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
