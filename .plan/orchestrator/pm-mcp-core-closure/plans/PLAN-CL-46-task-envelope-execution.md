# PLAN-CL-46: Task envelope execution: the plan-task record, the entity unit, the early ends and the return evaluation

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
package: task-envelope-execution (created by PLAN-CL-45)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: format versions stay 1; R14: `core.store`, the plan-task record and its codec; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-envelope.adoc`, `workflow-task.adoc` and `workflow-engine.adoc`, `pm-core/doc/developer/core-store.adoc` (the plan-task record and its codec); ADR directories `pm-workflow/doc/adr/workflow-envelope/` (last `003`), `workflow-task/` (last `005`) and `pm-core/doc/adr/core-store/` (the plan-task record's ADR; next free number of each at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` (the envelope), `CoreLogMessages` (the plan-task record and codec, if they log), next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The serial execution of a plan's tasks inside an envelope is the core of Phase 5, and nothing of it is built: the plan-task record has a schema and no Java reader, the entity unit's states and links exist only in the state catalogue, and the return evaluation that decides what follows an envelope is specified as six outcomes in a fixed precedence with no code. This plan builds the record, the entity unit's states and links, the early ends with their closed `yield_reason`, the return evaluation and the allocation of the next envelope from `EnvelopePacker`. The verification of a submit and the Task Diff Record are `PLAN-CL-47`; the own calls are `PLAN-CL-48`. The text of the units and the routes are the assembly's.

## Provenance

- `PLAN-V2-294 D1`, the five tasks of `task-envelope-execution` (the package file is written by `PLAN-CL-45`): task 1 is deliverable 1, task 2 deliverable 2, task 3 deliverable 3, task 4 deliverable 4, task 5 deliverable 5. The package's own tasks are removed from its file by deliverable 5.
- Owed outside: the unit text of `phase-5-execute.pmwf` and its entity unit, and the routes for `submit`, `ask`, `infeasible` and `yield`: `plan-marshall-mcp` / `default-units-and-drift-tests`; the `implement` worker's protocol text: `plan-marshall-mcp`; the clients' rendering of a task: `pm-mcp-clients`; the deliverable build, the chain-tail commit and the verification sweep: other packages.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The plan-task record and its statuses (tests first, R10, R14).** (a) Verify first: read `task-record.schema.json` (`status`: pending, in_progress, completed, infeasible, removed; the dependency and the verification fields), the specification (`store-schemas/06-task-and-references.adoc`, `phase-workflows/03-q-gate-and-execute.adoc` § Task Envelope Execution, item 4), and `core.queue.QueueTaskRecord`, which is a different record (the queue entry of the task protocol, not the plan's task); the new type takes a name that cannot be confused with it (for example `PlanTaskRecord`) and says so in its Javadoc. (b) A typed, strictly read and schema-ordered writer for the plan-task record, record and codec in `pm-core` `core.store` beside `task-record.schema.json` (Operator (2026-12-11, grilling pass 2, H14)), the transitions of its status (`pending` to `in_progress` to `completed`; `infeasible` and `removed` terminal for dependents' ordering), and the dependency-ordered selection of the next runnable task (the `TaskGraphValidator` cycle guard, with `task_dependency_cycle` and `task_dependency_unresolved`, belongs to `PLAN-CL-87`, which builds on this plan's record; this plan reads the graph acyclic and refuses a cycle it meets as a corrupt record, with no call into `PLAN-CL-87`). (c) The tests: each record round-tripped against its schema; each status transition and each refused one; the next runnable task by dependency order; an `infeasible` task stopping only its transitive dependents — each fails at `820d9a5c` (no Java reads the schema).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The envelope entity unit's states and links (tests first, R10).** (a) Verify first: read the specification (`state-catalogue/10-entity-units.adoc:76-98`, `model-work/06-envelopes-questions-deadlines.adoc` § Sequential Task Yield, `hypermedia-format/02-link-grammar.adoc`), `EntityAddress`, `WorkflowEngine`, `TaskProtocol` (the generic `submit`, `:397`, and its refusal of a consultation task, `:61-62`) and the fixture units. (b) The states `envelope.task.active`, `envelope.task.awaiting_answer` and `envelope.completed` with the links of each: `submit:TASK-NNN`, `ask:TASK-NNN`, `infeasible:TASK-NNN` and `yield:envelope-M` offered only where the state offers them (the next plan task enters `envelope.task.active`; `ask` where the task continues enters `awaiting_answer`; the last plan task, a chain tail, `ask` without continuation or `yield` enters `completed`), `facts.task_id` naming the current plan task, and the refusal of a link the state does not offer with the reason of the closed list. The `own_calls` parameter of `submit` is declared and ignored until `PLAN-CL-48` (a non-empty list is refused as unknown). (c) The tests over a fixture entity unit: each transition; a link not offered refused; a `submit` of a task that is not the current one refused; a `facts.task_id` that follows the entity — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The early ends and the closed `yield_reason` (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/03-q-gate-and-execute.adoc:226` item 3, `model-work/06` item 4), `MetricsRow.YieldReason` (`pm-core` `core.store`, `MetricsRow.java:341`: the four values `chain_tail`, `question`, `context`, `off_track`) and `metrics.schema.json` (`yield_reason`, `:61`). (b) On every early end (a chain tail, an `ask` without continuation, a `yield`, the continuation falling back, an off-track end) the remaining plan tasks, an asking task included, move to `envelope-(M+1)`, whose task carries a question's answer in `facts`; `yield_reason` is recorded with the entity's end into the `yield_reason` of the task's `MetricsRow`, the existing closed `MetricsRow.YieldReason` (no second enumeration), an unknown value refused; the allocation of the moved tasks is recorded in the same transaction as the entity's end. An off-track end (the action `yield` or `restart` on an activity signal) is reported to the operator as the report kind `task.off_track` with the task's activity as its detail (`phase-workflows/03-q-gate-and-execute.adoc:226`, `model-work/03-supervision-and-recycling.adoc:108`), written through `PLAN-CL-20`'s `ReportSink`, which this plan consumes as a port (EasyMock in the tests, no hard edge; Orchestrator (2026-12-11, grilling pass)); if `PLAN-CL-20` has not landed it when this plan runs, this plan declares it with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`). (c) The tests: each of the four reasons moving exactly the unfinished tasks; an asking task moving with its answer; an unknown reason refused; the moved tasks not lost on a crash between the end and the allocation (one transaction); a `task.off_track` report written once for each of `yield` and `restart` and none for the other reasons — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The return evaluation `execute.evaluate-envelope-return` (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/03-q-gate-and-execute.adoc` § Task Envelope Execution, item 1; `model-work/09-completion-usage-and-spend.adoc` § Return Evaluation, `:11,38`) and the work-state machinery of `TaskProtocol` (the re-offer budget, ADR `workflow-task/002`). (b) A pure function over the envelope's recorded end, the plan-task statuses and the open questions that returns one outcome in the precedence `question_pending`, `infeasible_pending`, `chain_tail`, `remediation_chain_tail`, `continue`, `all_complete`; a task that ended without its submits is re-offered to the budget and then ends `lost`, and the exit `hand_back` follows when no task can run; `infeasible_pending` raises the `infeasible` trigger as a value for `PLAN-CL-43`. (c) The tests: each outcome alone and the precedence for each pair of outcomes that can hold together; the re-offer, then `lost`, then `hand_back`; the matched control of an envelope that completed all its tasks — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The allocation of the next envelope and the statements (tests first, R10).** (a) Verify first: read the specification (`state-catalogue/03-plan-phases-4-5-land.adoc`, `execute.envelope-ready`), `EnvelopePacker` and `EnvelopeBudget` (the packing exists and is pure) and the ADRs `workflow-envelope/001` to `003`. (b) At `execute.envelope-ready` the next envelope is allocated from the packer over the runnable tasks in dependency order, each plan task in exactly one envelope, a remediation task allocated into a new envelope after the chain tail; `PLAN-CL-47`'s verification and `PLAN-CL-48`'s own calls enter at the `submit` link through ports declared here and implemented there. (c) The tests: the allocation across a chain tail, a yield and a remediation task; a plan task never in two envelopes; an empty runnable set ending the phase's loop — each fails at `820d9a5c` or is reported as held by the packer. (d) The statements of the five deliverables, written with their code: the developer guides, one ADR per design decision (the plan-task record's name against the queue record, the closed `yield_reason`, the return evaluation's precedence), `doc/Traceability.adoc` rows of `PM-WF-14` and `PM-WF-5`, the watch items `PM-WATCH-DISP-1` and `PM-WATCH-PHASE-6` (here) and `PM-WATCH-GEN-47` (documentation repository: listed, not edited) deleted where a named test covers their guard, and the removal of the five tasks from `doc/plans/task-envelope-execution.adoc`, the row's status set as the index states.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id; what `EnvelopePacker` already holds is reported as held, not as new.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the unit text, the routes and the worker's protocol are listed as owed; a link tested only over a fixture unit is reported as such.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the verification of a submit, the diff and the boundary check (`PLAN-CL-47`), the own calls (`PLAN-CL-48`), the continuation of a task after its question (`PLAN-CL-72`), the chain-tail commit, the deliverable build, the verification sweep, re-planning (`PLAN-CL-43`), remediation (`PLAN-CL-41`), the wiring of `EnvelopePacker` into `plan.describe-tasks` (`PLAN-CL-44` Deliverable 3), the plan-task graph validation `TaskGraphValidator`, the task derivation and the logic of `plan.describe-tasks` (`PLAN-CL-87`).
- Owed outside: see Provenance.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 4, E-16, ~75 %): deliverable 3 records `yield_reason` in the existing `MetricsRow.YieldReason` of `pm-core` (`MetricsRow.java:341`, four values, `metrics.schema.json:61`); no new `YieldReason` type is added; the clause on the three-versus-four disagreement of `state-catalogue/10-entity-units.adoc:80` is dropped (that line lists the exits a worker takes, `off_track` is the server's).
- Orchestrator (2026-12-11, grilling pass 4, E-17, ~70 %): `PLAN-CL-43` D2 takes deliverable 4's `infeasible_pending` outcome as the value of its `infeasible` trigger and re-derives nothing.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable (the plan-task schema is read, not changed). No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Orchestrator (2026-12-11, grilling pass 3, E-1, ~85 %): the `TaskGraphValidator` cycle guard belongs to `PLAN-CL-87`, not `PLAN-CL-43`; this plan reads the graph acyclic and refuses a cycle as a corrupt record. No edge to `PLAN-CL-87`: `PLAN-CL-87` builds on this plan's record.
- Orchestrator (2026-12-11, grilling pass 3, C-9, ~85 %): `ReportSink` (for `task.off_track`) is declared here only if `PLAN-CL-20` has not landed it, with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`).
- Operator (2026-12-11, grilling pass 2, H14): the plan-task record (`PlanTaskRecord`) and its codec live in `pm-core` `core.store`, beside `task-record.schema.json`, not in `pm-workflow` `envelope`; `pm-workflow` reads them (it builds on `pm-core`). The ADR on the record's name against the queue record goes to `pm-core/doc/adr/core-store/`.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: `pm-workflow/.../workflow/envelope/` holds `EnvelopePacker`, `EnvelopeBudget`, `CostSize`, `SizeTokenTable` and `TaskCostEstimator`, and no entity unit, no return evaluation and no plan-task type; `pm-workflow/.../workflow/task/` holds the task protocol (`TaskProtocol`, `TaskCall`, `WaitRequest`, `WaitAnswer`).
- OBSERVED: `task-record.schema.json` exists and no Java reads it; `core.queue.QueueTaskRecord` is the queue entry of the protocol, a different record.
- OBSERVED: `TaskProtocol.submit` is the generic submit (`TaskProtocol.java:397`), and its Javadoc fixes that a consultation task is closed through `answer` only (`:61-62`).
- OBSERVED: `execute.evaluate-envelope-return` and `infeasible_pending` appear in no `pm-*/src/main` file; `yield_reason` exists only as the metrics member (`MetricsRow.YieldReason`, `MetricsRow.java:341`, four values; `MetricsCodec`; `metrics.schema.json:61`), which nothing in the envelope writes.
- OBSERVED: the specification fixes the states, links and returns (`state-catalogue/10-entity-units.adoc:76-98`, `phase-workflows/03-q-gate-and-execute.adoc:221-227`); `yield_reason` has four values at `03:226` and in `MetricsRow`; `10:80` lists the three exits a worker takes.
- HYPOTHESIS: the engine offers a seam to declare the entity unit's links as data (`LinkSchema`, `LinkParameter` live in `pm-runtime`, not here); verify first (Deliverable 2(a)) and, if the links can only be declared in the runtime, build the pure state machine here and list the declaration as owed.
- HYPOTHESIS: the `PLAN-CL-45` package file exists when this plan runs; verify first, else the five tasks above are the package.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java` (new, name at outline; H14)
- `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskCodec.java` (new, name at outline; H14)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeEntity.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeLinks.java` (new, name at outline)
- Read only: `pm-core/src/main/java/de/planmarshall/core/store/MetricsRow.java` (`YieldReason`, E-16; written through the metrics store, not changed)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeReturn.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeAllocator.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopePacker.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanTaskRecordTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopeEntityTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopeReturnTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopeAllocatorTest.java` (new)
- `pm-workflow/src/test/resources/unit-fixtures/defaults/execute.pmwf`
- `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (new only if `PLAN-CL-20` has not landed it, with its name and shape)
- `pm-workflow/doc/developer/workflow-envelope.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/adr/core-store/NNN-the-plan-task-record-is-distinct-from-the-queue-record.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-envelope/NNN-the-return-evaluation-is-a-pure-precedence.adoc` (new; number at outline, R11)
- `doc/implementation-watch/model-work.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/task-envelope-execution.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/state-catalogue/10-entity-units.adoc`, `doc/specification/model-work/06-envelopes-questions-deadlines.adoc`, `doc/specification/model-work/09-completion-usage-and-spend.adoc`, `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `pm-core/src/main/resources/de/planmarshall/core/store/task-record.schema.json`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-45
- The `task.off_track` report goes through `PLAN-CL-20`'s `ReportSink` as a port (edge policy G4: no hard dependency edge; the real sink is wired once both have landed); if `PLAN-CL-20` has not landed it, this plan declares it with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`) and the later plan merges `main` first.
- Waits outside this epic: none to build. The unit text and the routes (`plan-marshall-mcp`) are needed for the envelope to run end to end; the plan builds the state machine and the evaluation against fixture units.
- Gate for `PLAN-CL-47` (the `submit` link it verifies), `PLAN-CL-48` and, through them, `PLAN-CL-49`, `PLAN-CL-50`; for `PLAN-CL-87` (the task-graph guard and the task derivation build on this plan's record) and `PLAN-CL-43` (its `infeasible` trigger takes deliverable 4's `infeasible_pending` as a value, E-17, and `replan.apply` sets moved tasks `removed`).
- Overlaps: `TaskProtocol` is shared with `PLAN-CL-48` (read the Wa52 carry there) and `PLAN-CL-72` (the continuation after a question); `doc/plans/README.adoc` and `doc/Traceability.adoc` with every plan that edits the index. The gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-46-task-envelope-execution.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
