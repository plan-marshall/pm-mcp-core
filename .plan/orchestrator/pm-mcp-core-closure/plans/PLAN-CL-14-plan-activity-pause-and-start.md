# PLAN-CL-14: A plan's activity: pause, start and the points where a plan holds

epic: pm-mcp-core-closure
workstream: WS-04-plan-control-and-holds
lane: runbook
package: plan-and-epic-control (Task 1); decision-log-renames (the refusal `integrity_held` its Task 3 names)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20. (R10: every claim is proved by a test that fails first; R12: the audit and log records only where a deliverable needs one; R13: the schema is not changed, the member `pause` already exists; R14: the pause is written durably and survives a crash between write and rename; R15: the acts, the pause points and the refusal `integrity_held` in `pm-workflow`; R16: the port's implementation and `StalledScopeDetector` in `pm-runtime`.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc`, `pm-core/doc/developer/core-spi.adoc` (the pause port), `pm-workflow/doc/developer/workflow-engine.adoc`, `pm-workflow/doc/developer/workflow-task.adoc`; ADR directories `pm-core/doc/adr/core-store/` and `pm-workflow/doc/adr/workflow-engine/` (next free number of each at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

An operator can pause a plan at a chosen point and start it again, and the plan keeps that state across a restart. The specification (`runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc#plan-pause`) derives a plan's activity (`running`, `pausing`, `paused`) on read from a persisted `pause` record. Today the schema has that member, but the status record does not type it, no act writes it, no engine point holds at it, and no refusal `act_not_available` or `plan_ended` exists. This plan builds the pause record, the two acts with their refusals and their audit, the three pause points in the engine, and what a paused plan keeps and gives up. Beside the pause points it builds the engine's refusal of a scope under an integrity breach: every `pm_do` is refused `integrity_held` and no task of the scope is offered (`state-catalogue/01-conventions-generic-conditions.adoc:227`), which no plan owned. It builds no HTTP route and no client rendering.

## Provenance

- `PLAN-V2-21 D1` (an "Implements ..." statement): dropped, it carries no work.
- `PLAN-V2-21 D2` (a plan's activity, pause and start): deliverables 1 to 4.
- `PLAN-V2-21 D6` (a restart: a paused plan stays paused, a pausing one holds at its point): merged into deliverables 1 and 4.
- `PLAN-V2-21 D3` (the ends of a plan): `PLAN-CL-16`. `PLAN-V2-21 D4` (settings): `PLAN-CL-16`. `PLAN-V2-21 D5` (the epic told, the queue row following the plan): `PLAN-CL-08`. `PLAN-V2-21 D7` (holds): `PLAN-CL-17` and `PLAN-CL-19`.
- Package task 1 of `plan-and-epic-control` (the whole task is this plan's; the package file loses it). Task 6 (operator acts over the local API, never workflow states) and the close of the package go to the later of `PLAN-CL-08` and `PLAN-CL-19` (grilling pass 5, C-9: this plan always lands before both), not to this plan.
- New work (grilling pass 4, C-6): the engine refusal `integrity_held` of a scope under `integrity_breach` (`state-catalogue/01-conventions-generic-conditions.adoc:227`), unowned until now; the name is the one Task 3 of `decision-log-renames` requires of "the package that builds the hold": deliverable 5.
- Owed outside: the routes `POST /api/v1/plans/{plan_id}/actions/pause` and `/actions/start`, the verbs `pm-operator pause|start plan`, the rendering of `activity.changed` and of the activity in both clients: `plan-marshall-mcp` (routes) and `pm-mcp-clients` (clients).

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The pause record and the activity derived from it (tests first, R10).** (a) Verify first: read `WorkflowStatus`, `WorkflowStatusCodec` (`MEMBERS`, the retained set), `status.schema.json` (`pause`), `WorkflowStatusSchemaParityTest` and the specification paragraph. (b) `pause` joins `MEMBERS` at its schema position (this plan adds this one member; of the other six members, five (`title`, `created_at`, `phase_entered_at`, `terminal_reason`, `setup_aspect`) and the `@Disabled` parity test are `PLAN-CL-22`'s and `outline_review_revisions` is `PLAN-CL-42`'s). If `PLAN-CL-22` has landed (the parity test is enabled with `pause` excluded), this plan removes `pause` from the parity test's exclusion; otherwise `PLAN-CL-22` enables the test without excluding `pause`. `pause` is a typed member of `WorkflowStatus` (`point` of `now`, `after_task`, `after_phase`; `requested_at`; `reached_at`, null while pausing; `channel`; `device_id`, web only), read strictly and written in schema order; the activity (`running`, `pausing`, `paused`) is one pure function of the record and the plan's phase, never stored. The schema file stays byte-stable. (c) Tests that fail at the head: a status with a `pause` is read and round-trips through the typed member (at the head the codec refuses the field); an unknown `point`, a `reached_at` before `requested_at` and a `device_id` on a `cli` channel are refused with the member named; the activity of each combination of record and phase is the one the specification says (a terminal plan is none of the three).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The acts pause and start (tests first, R10, R14).** (a) Verify first: read `TaskProtocol.pausePlan`, the `PlanPause` port, `AuditEvent` and the audit categories. The act lives in `pm-workflow`; the runtime operations it needs (for the `now` point: ending and fencing a worker, cancelling a job) are the one `core.spi` port `WorkerEndPort`, declared here with a request kind, `pause_at_once` (the existing `EndCause.PAUSE_AT_ONCE`, `EndCause.java:39`), and the job cancel; `pm-runtime` implements it in `runtime.worker` by mapping each request kind onto its `EndCause`, the pattern of `QueueTaskCreator`, so `pm-workflow` and `pm-runtime` stay independent, and the assembly wires the implementation. `PLAN-CL-09` adds the kind `cancel` to this port and follows the same implementation pattern (C-6); the `pm-runtime` implementation refuses a request kind it maps onto no `EndCause` with a named refusal, never by an exhaustive switch, so a kind added to the port before its mapping compiles and is refused (grilling pass 5, C-6 follow-up); the act's tests drive the port with EasyMock. (b) `pause(point)` writes the `pause` record in one scope transaction; `start` clears it, and on a pausing plan withdraws it. An act the activity does not offer is refused `act_not_available`, on an ended plan `plan_ended`; both name the current activity. Every act is audited with its channel and device; this plan announces nothing: `activity.changed` is derived from the status change by `PLAN-CL-23` deliverable 2, its single producer (C-7), and the route and the rendering stay outside. (c) Tests that fail at the head: each act per activity with its refusal, an act on an ended plan, the audit record, the `WorkerEndPort` request of kind `pause_at_once` for the `now` point, and a crash between the write and the rename leaving the old record readable.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The three pause points in the engine (tests first, R10).** (a) Verify first: read `WorkflowEngine` and its tests. (b) `after_task`: what runs finishes, no new task or job starts, no transition beyond the state reached; `after_phase`: the phase sub-workflow on the call stack runs to its return and the plan holds before the plan unit's next call, a loop-back or re-entry included; `now`: running tasks withdrawn uncounted through `TaskProtocol.pausePlan`, their workers ended and fenced, running jobs cancelled by the engine, a retry's backoff clock stopped, and a plan inside the rebase-to-merge section holds when it leaves it. `reached_at` is set by the transition that reaches the point. (c) Tests that fail at the head: each point holds where it says, also at an operator wait, at a loop-back and on leaving the rebase-to-merge section, with the matched control of an unpaused plan taking the same transition.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **What a paused plan keeps, and the restart (tests first, R10) and the statements.** This plan builds the lock-free `PlanPause` implementation over the stored `pause` record (module and name at outline): `isPaused` reads a snapshot of the typed record without taking a second lock (the scope lock is never taken inside the queue transaction, `PlanPause.java` Javadoc), with its test; only the assembly's wiring of it replaces `PlanPause.NEVER`. A paused plan is offered no task and holds no build or model slot, keeps its operator waits, holds and leases, is never `stalled` (`StalledScopeDetector.View.paused` is derived from the record, not handed in by the caller), and after a restart a paused plan stays paused and a pausing plan holds at its point. A paused plan adds no `needs_operator` kind ("A paused plan is no kind", `runtime-model/01-processes-and-transport.adoc:388`), so this plan makes no call of `NeedsOperatorSource`. The developer guides, one ADR per design decision (where the act lives, the ports), the `doc/Traceability.adoc` lines of `PM-WF-23` and the removal of Task 1 from `doc/plans/plan-and-epic-control.adoc` are written with their code; Task 6 and the close of the package are not this plan's (the later of `PLAN-CL-08` and `PLAN-CL-19`, C-9). Tests that fail at the head: the `PlanPause` implementation answers `true` for a stored `pause` and `false` without one (matched control), a paused plan's task is not offered, a paused plan is never reported stalled, and a restart over a status with a `pause` keeps the activity.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: implementer
5. **The refusal `integrity_held` of a scope under an integrity breach (tests first, R10, R15).** (a) Verify first: read the `integrity_breach` row of `state-catalogue/01-conventions-generic-conditions.adoc` (`:227`: "every `pm_do` is rejected with `integrity_held`, and no task of the scope is offered"), `WorkflowStatus.PendingCondition` (`INTEGRITY_BREACH`, `WorkflowStatus.java:125`), `TaskRefusal`, the refusal order of `TaskProtocol` (the generation fence first) and its offer filter for a paused plan (`TaskProtocol.java:239`, `:284`); say in the progress note who raises the condition at the head. (b) `TaskRefusal` gains `integrity_held`; while the scope's stored `pending_condition` is an `integrity_breach`, every task call of that scope is refused `integrity_held` (after the generation fence, before every other check) and no task of the scope is offered, read lock-free like deliverable 4's `PlanPause` implementation (a port beside it, name at outline; the assembly wires it, owed). The condition is not raised, cleared or changed here (its raisers are `PLAN-CL-17` deliverable 5's, M2; the hold's acts are `PLAN-CL-17` deliverable 3's). (c) Tests that fail at the head: a call of each link on a scope with an `integrity_breach` refused `integrity_held` and changing nothing, a task of that scope not offered, the fence still answered first, and the matched control of a scope with another condition (or none) answered as before.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the typed `pause` round-trips and the refusals name their member, each shown by a test that fails at `d9f4aa11` with a failing run id; the parity test's exclusion of `pause` is removed if `PLAN-CL-22` has landed, else reported as left to `PLAN-CL-22`.
- D2: each act per activity with its refusal and audit record, and the `WorkerEndPort` request of kind `pause_at_once`, each shown by a test that fails at `d9f4aa11`; no `activity.changed` is emitted by this plan (`PLAN-CL-23` deliverable 2's).
- D3: each point holds where it says, shown by a test that fails at `d9f4aa11`, with the matched control.
- D4: the lock-free `PlanPause` implementation reads the stored `pause` record, shown by its test; a paused plan is offered no task, is never stalled, and survives a restart as paused. The offer exclusion holds at `d9f4aa11` already (`TaskProtocolOfferTest`) and is kept; the activity-derived stall exclusion and the restart are new.
- D5: the refusal `integrity_held` and the withheld offer under an `integrity_breach`, with the fence first and the matched control, each shown by a test that fails at `d9f4aa11` (no `integrity_held` exists there).
- **No claim that outruns the evidence:** a Done-when met by form (a fixture the code cannot fail) and not by a failing run is reported as met by form; the routes, the clients' rendering and the assembly's wiring of the `PlanPause` implementation and of the integrity port are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the routes and verbs, the clients, the epic's inbox record and queue row of an act (`PLAN-CL-08`), cancel and abandon (`PLAN-CL-16`), the holds and their acts, the raising and clearing of `integrity_breach` included (`PLAN-CL-17`: the raisers are its deliverable 5, the clearing acts its deliverable 3), the announcement `activity.changed` (`PLAN-CL-23` deliverable 2), the metrics `wait` row of the reason `paused` (`PLAN-CL-23` deliverable 5), the chat's own reply path.
- Owed outside: routes `actions/pause` and `actions/start` and the event `activity.changed` rendering: `plan-marshall-mcp` (assembly) and `pm-mcp-clients`. The assembly's wiring of this plan's `PlanPause` implementation in place of `PlanPause.NEVER` and of deliverable 5's integrity port: `plan-marshall-mcp` (the implementations themselves are this plan's deliverables 4 and 5), and its wiring of `WorkerEndPort`'s `pm-runtime` implementation: `plan-marshall-mcp`.
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 3, I9): if `PLAN-CL-22` has landed, deliverable 1 removes `pause` from the parity test's exclusion; otherwise `PLAN-CL-22` enables the test without excluding `pause`. No edge between the two plans.
- Orchestrator (2026-12-11, grilling pass 3, C-8, ~75 %): this plan builds the lock-free `PlanPause` implementation over the stored `pause` record (module and name at outline) with its test; only the assembly's wiring is owed.
- Orchestrator (2026-12-11, grilling pass 2): the pause and start acts live in `pm-workflow`; the runtime operations they need are a port in `pm-core` `core.spi` that `pm-runtime` implements (`PLAN-CL-15`'s pattern). The conditional R07 question on the module of the port is answered and is not asked at the outline.
- Orchestrator (2026-12-11, grilling pass 2): a paused plan adds no `needs_operator` kind ("A paused plan is no kind", `runtime-model/01-processes-and-transport.adoc:388`; `PLAN-CL-17` deliverable 1 tests no hold for it). This plan makes no call of `NeedsOperatorSource` for the pause; it replaces the grilling-pass entry of 2026-12-11 that named one.
- Orchestrator (2026-12-11, grilling pass 4, C-1, ~95 %): of the six status members besides `pause` that `MEMBERS` lacks, five are `PLAN-CL-22`'s and `outline_review_revisions` is `PLAN-CL-42`'s; the followers of this plan are `PLAN-CL-16`, `PLAN-CL-17`, `PLAN-CL-08` and `PLAN-CL-23`.
- Orchestrator (2026-12-11, grilling pass 4, C-5, ~70 %): Task 6 of `plan-and-epic-control` (a test that no act is a workflow state; routes owed) and the close of the package belong to whichever of `PLAN-CL-08`, `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-17` and `PLAN-CL-19` lands last; deliverable 4 carries the clause. Superseded by the grilling-pass-5 C-9 entry below.
- Orchestrator (2026-12-11, grilling pass 4, C-6, ~70 %): the engine refusal `integrity_held` (every `pm_do` refused and no task offered under `integrity_breach`, `state-catalogue/01-conventions-generic-conditions.adoc:227`) is this plan's new deliverable 5, beside the pause points; `PLAN-CL-32` deliverable 4 names this plan as its owner when it closes Task 3 of `decision-log-renames`.
- Orchestrator (2026-12-11, grilling pass 4, C-17, ~85 %): R15 and R16 apply (`pm-workflow` acts, pause points and refusal; `pm-runtime` port implementation and `StalledScopeDetector`).
- Orchestrator (2026-12-11, grilling pass 4, D-7, ~70 %): the metrics `wait` row of the reason `paused` is `PLAN-CL-23` deliverable 5's, not this plan's; this plan writes the `pause` record only.
- Orchestrator (2026-12-11, grilling pass 5, C-9, ~85 %): this plan always lands before `PLAN-CL-08` and `PLAN-CL-19`, so Task 6 of `plan-and-epic-control` and the close of the package are the later of those two; this plan removes only its own Task 1 and carries no conditional close.
- Orchestrator (2026-12-11, grilling pass 5, C-6 follow-up, ~75 %): the `WorkerEndPort` implementation refuses an unmapped request kind with a named refusal (tested), so `PLAN-CL-09`'s kind `cancel` needs no `pm-runtime` edit before `PLAN-CL-13` maps it.
- Orchestrator (2026-12-11, grilling pass 5, C-6, ~75 %): this plan declares the one `core.spi` `WorkerEndPort` with a request kind (`pause_at_once`) and the job cancel, implemented in `pm-runtime` `runtime.worker` by mapping each kind onto its `EndCause`; `PLAN-CL-09` adds the kind `cancel` with the same implementation pattern.
- Orchestrator (2026-12-11, grilling pass 5, C-7, ~70 %): this plan builds no announcement port; `PLAN-CL-23` deliverable 2 is the single producer of `activity.changed`, derived from the status change (the engine's `pausing` → `paused` step included).
- Operator (2026-12-11, grilling pass 5, M2): the raisers of `integrity_breach` (`store_tampered`, `enrolment_tampered`, `git_metadata_changed`) and the list of causes in `status.schema.json` are `PLAN-CL-17` deliverable 5's; deliverable 5 here only refuses under the stored condition.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. The shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `status.schema.json:31` declares `pause` with `point`, `requested_at`, `reached_at`, `channel` and `device_id`.
- OBSERVED: `WorkflowStatusCodec.MEMBERS` (`:166`) does not name `pause`, nor `title`, `created_at`, `phase_entered_at`, `terminal_reason`, `setup_aspect` or `outline_review_revisions`; a field outside `MEMBERS` and `RETAINED_MEMBERS` is refused (`:560`), so a status with a `pause` is not readable at the head. `WorkflowStatusSchemaParityTest.membersEqualSchema` is `@Disabled` for exactly these seven members (`WorkflowStatusSchemaParityTest.java:84-89`) and is `PLAN-CL-22`'s to enable.
- OBSERVED: `WorkflowStatus` has no pause component.
- OBSERVED: `TaskProtocol.pausePlan` (`:817`) ends open attempts `paused` uncounted and queues the task again; `TaskProtocol` skips a paused plan's tasks through the port (`:239`, `:284`); `PlanPause.NEVER` is the default (`PlanPause.java:26`).
- OBSERVED (`origin/main` `5e1cef34`): `EndCause.PAUSE_AT_ONCE` exists in `pm-runtime` `runtime.worker` (`EndCause.java:39`) and maps to the job cancel cause `PLAN_PAUSED_NOW` (`:85`); no `core.spi` port names it.
- OBSERVED: `StalledScopeDetector.View` takes `paused` as a flag (`:134`) and returns not-stalled for it (`:262`).
- OBSERVED: no symbol `act_not_available`, `plan_ended` or `activity.changed` exists in `pm-*/src`; `WorkflowEngine` has no pause handling.
- OBSERVED: ports of this kind live in `core.spi` and are implemented one module away (`QueueTaskCreator`: `pm-runtime` implements it, no class of `pm-core` does); the act's port follows it (Standing Constraints).
- OBSERVED: the specification gives a paused plan no `needs_operator` kind (`runtime-model/01-processes-and-transport.adoc:388`).
- OBSERVED (`origin/main` `5e1cef34`): `state-catalogue/01-conventions-generic-conditions.adoc:227` rejects every `pm_do` with `integrity_held` and offers no task of a scope under `integrity_breach`; `TaskRefusal` has no such value (`job_ended`, `generation_fenced`, `stale_entity`, `job_scope_mismatch`, `link_not_available`, `invalid_link_args`, `skills_not_loaded`) and no source under `pm-*/src` names `integrity_held`; `WorkflowStatus` types `pending_condition` with the kind `integrity_breach` (`WorkflowStatus.java:125`).
- HYPOTHESIS: the integrity port of deliverable 5 reads the stored `pending_condition` the same way deliverable 4's `PlanPause` implementation reads `pause`, so one lock-free status read serves both; verify at the outline.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PlanPauseRecord.java` (new, name at outline)
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanPauseRecordTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/spi/WorkerEndPort.java` (new; the port of the runtime operations of the `now` point, request kind `pause_at_once`, C-6)
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/` — the implementation of that port over `EndCause` (new class; the package exists, the name at outline)
- `pm-core/doc/developer/core-spi.adoc`
- `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanActivityActs.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanPause.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskRefusal.java` (`integrity_held`, deliverable 5)
- The lock-free `PlanPause` implementation over the stored `pause` record and its test (new; module and name at outline)
- The integrity port of deliverable 5 beside `PlanPause` and its lock-free implementation over the stored `pending_condition`, with its test (new; module and name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolIntegrityHeldTest.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanActivityActsTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolOfferTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WorkflowEngineTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorTest.java`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-core/doc/adr/core-store/NNN-the-pause-is-a-typed-member-of-the-status.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-engine/NNN-the-pause-points-hold-in-the-engine.adoc` (new; number at outline, R11)
- `doc/plans/plan-and-epic-control.adoc` (Task 1 removed)
- `doc/Traceability.adoc` [append]
- Read only: `doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc`, `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`, `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. The routes, verbs and rendering are owed to other repositories and are not a prerequisite.
- Overlaps: `WorkflowStatusCodec.MEMBERS` is edited by this plan (`pause`), by `PLAN-CL-22` (five members: `title`, `created_at`, `phase_entered_at`, `terminal_reason`, `setup_aspect`) and by `PLAN-CL-42` (`outline_review_revisions`), which must stay in schema order, so whichever lands later merges `main` first and re-reads the list; the parity test's exclusion of `pause` is removed by this plan if `PLAN-CL-22` landed first (soft order, no edge). `TaskProtocol` and `TaskRefusal` (deliverable 5) are touched by no sibling of this workstream. `doc/plans/README.adoc` and the deletion of `doc/plans/plan-and-epic-control.adoc` belong to the later of `PLAN-CL-08` and `PLAN-CL-19` (C-9). `WorkflowStatus`, `WorkflowStatusCodec` and `AuditEvent` are shared with `PLAN-CL-16` (outcome and end), `PLAN-CL-17` (hold records, the `integrity` causes), `PLAN-CL-18` (CI-wait member) and `PLAN-CL-15`, and `AuditEvent` also with `PLAN-CL-73` (its two network constants); the gate decides at emit, and the later plan merges `main` first. `WorkerEndPort` is extended by `PLAN-CL-09` (the kind `cancel`), which lands after this plan. `StalledScopeDetector` is shared with `PLAN-CL-17` and `PLAN-CL-19`. `doc/plans/plan-and-epic-control.adoc` is shared with `PLAN-CL-16`, `PLAN-CL-17` and `PLAN-CL-19`; each deletes only its own task.
- Followers that depend on this plan: `PLAN-CL-16` (its end is classified by the activity and the `pause` record), `PLAN-CL-17` (a hold's cancel reads the activity), `PLAN-CL-08` (its deliverable 4 wires `EpicPlanFollow` into the acts' transactions) and `PLAN-CL-23` (its context reads the activity, and its deliverable 2 is the single producer of `activity.changed`, derived from the status change, C-7); `PLAN-CL-24` reads the activity through them. This plan has no call of `PLAN-CL-24`'s `NeedsOperatorSource` (a paused plan is no `needs_operator` kind).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-14-plan-activity-pause-and-start.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
