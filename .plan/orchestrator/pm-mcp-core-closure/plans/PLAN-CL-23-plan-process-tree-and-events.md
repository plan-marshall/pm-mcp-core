# PLAN-CL-23: The plan's process as a tree, its events, its timeline and its counters

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: process-and-overview (tasks 1, 2, 4 (counters and elapsed time), 7 (the tokens event) and 9)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-23-plan-process-tree-and-events.md` and is queued as one row file, `queue/PLAN-CL-23.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20. (R10: every claim is proved by a test that fails first; R14: deliverable 5's wait rows are appended inside the scope transaction that closes the wait; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-plan.adoc` (a section per deliverable of 1 to 4), `pm-workflow/doc/developer/workflow-engine.adoc` (deliverable 5) and ADR directory `pm-workflow/doc/adr/workflow-plan/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Give the operator the plan's process as data. The process of a plan is a tree (the plan, its phases, every workflow's states in order, every call expanded to the leaves) whose nodes carry a stable `node_id`, their kind and the state derived from the plan's history; beside it the position, the context, and the instance version. Each change of a node is an event with its `node_id`. The timeline merges what happened in the plan into one paged list, derived on read from its stores. The plan's counters are shown with their caps and a running job with its elapsed time against its budget. All of it is derived from the stores, nothing new is stored for it, and the same data results after a restart. One thing is written: the wait-slice writer seam of the `pm-workflow` waits records wait slices as metrics `wait` rows through PLAN-CL-26's typed row, wired here for the operator wait (`operator_wait`), the operator's pause (`paused`) and the server-retry backoff (`server_retry`), each sliced by a machine sleep span into `paused`, so the timeline and the completion report have them to read; the `ci`, `merge_queue`, `merge_mutex`, `provider_rate_limit`, `prerequisite` and `review_bot_window` waits call the same seam from their owners. Routes, streams on the web listener and the `pm-api` types are the assembly's.

## Provenance

- PLAN-V2-26 D1 ("Implements ..."): dropped, a statement.
- PLAN-V2-26 D2 (the process; package task 1): deliverable 1; the `needs_operator` member of its context is supplied by PLAN-CL-24 (this plan leaves the slot).
- PLAN-V2-26 D3 (the events of the process; package task 2) and the `tokens.changed` event of package task 7: deliverable 2. The tokens figures themselves exist (`PlanTokens`, `EpicTokens`).
- Package task 9 (the plan's timeline, no old deliverable carried it): deliverable 3.
- Package task 4's counters with their caps and the elapsed time of a running job against its budget (no old deliverable carried them): deliverable 4. The open CI wait's elapsed time against its expected duration reads the CI-wait record of PLAN-CL-18, which this plan builds on; deliverable 4 reads it (PLAN-CL-18 builds it).
- The wait slices of the `pm-workflow` waits as metrics `wait` rows (no old deliverable carried them; Operator (2026-12-11, grilling pass 3, I7)): deliverable 5, narrowed by grilling pass 4 (D-6, D-7) to the writer seam with its `operator_wait` and operator-pause callers; grilling pass 5 adds the `server_retry` caller (D-6/H-2) and the slicing by sleep spans (M7). The `wait` row's type, the reason enum, the owner table of the 13 reasons and the waits owned in `pm-runtime` are PLAN-CL-26's deliverable 3.
- PLAN-V2-26 D4 to D8: PLAN-CL-24. D9: PLAN-CL-22.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The process tree (tests first, R10).** `PlanProcessTree` builds, from the plan instance in force, the plan's history and the plan's records, the tree: each node with its `node_id` (the path of state ids from the plan unit, unique in the tree, one function `nodeId` that PLAN-CL-25's caller also uses), its kind (`phase`, `sub_workflow`, `state` with the state's kind), its state from `PlanProcessStates.derive`, how often it ran and the run it is in, its first and last entry and exit times, and for a leaf its job or its tasks each with a link to their activity (a link function the assembly hands in; `ActivityLinks` is `pm-runtime`'s). The answer carries the path of `node_id` values to the current position, the context (project with its `display_name`, epic with its title, the activity derived from PLAN-CL-14's `pause` record, the tokens so far with split and coverage from `PlanTokens`) and the `instance_version`. It never carries DSL text. Developer guide section and one ADR for the `node_id` form go with it. Done when: a fixture plan yields every state (`done`, `running`, `planned`, `waiting_for_operator`, `failed`, `not_taken`, `not_in_plan` with its reason), its path and context; the tree built from reloaded stores equals the tree built before; every `node_id` is unique; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The events of the process (tests first, R10).** From the history lines after a cursor and the change of the plan's status: `state.entered`, `state.left` (with its outcome), `subworkflow.called`, `subworkflow.returned` (with its outcome), `step.opened`, `step.closed`, `instance.changed`, `activity.changed` (the change of PLAN-CL-14's activity, derived from the change of the status, so the engine's pausing → paused step, which is no act, is covered; this plan is the single producer of `activity.changed`, PLAN-CL-14 announces none), each with the node's `node_id` and new state, and `tokens.changed` at most once per metrics event interval per scope (one second, the compiled constant `MetricsEventInterval` that PLAN-CL-26 owns and this plan reads). The closed list of names is a type of its own; a name outside it is refused. Done when: a fixture history yields the events in order with their `node_id`; each change of the activity, the engine's pausing → paused step included, yields exactly one `activity.changed`; a burst of token changes inside one interval yields one `tokens.changed` carrying the latest figures; a name outside the closed list is refused; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The plan's timeline (tests first, R10).** `PlanTimeline` merges, in the order it happened and a page at a time by cursor, the entries of the plan's history with their duration, the firings of its steps (read through a port this plan declares, EasyMock in the tests, the caller wiring PLAN-CL-54's step records; edge policy G4, no edge to PLAN-CL-54), its job records with outcome, elapsed time and budget, the attempts of its queue tasks with their end and re-offer count, its wait slices with their reason, and its conditions and holds opened and closed (read through a hold-interval port in `pm-core` `core.spi` that this plan declares and the assembly wires from `pm-runtime`'s hold records, because `pm-workflow` may not read `pm-runtime`); each entry carries its instant, its kind, the `node_id` where it has one and its correlation ids (`transaction_id`, `job_id`, `queue_task_id`, `generation_id`). It keeps no store and never reads the audit log. Done when: a fixture plan with entries from each source yields one ordered list; pages are stable and complete; the list is the same after a restart; a test asserts that no file is written and the audit log is never opened; a hold appears when the hold-interval port answers it and the step firings when the step port answers them (EasyMock-filled ports; the hold records are PLAN-CL-17's and PLAN-CL-19's, the step records PLAN-CL-54's; sources not yet wired are listed as not built).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The counters with their caps and the running job against its budget (tests first, R10).** `PlanCounters` lists every counter of the plan with its cap and its source: the retry counters, the counters of the remediation policies, the watch restarts, the re-offers of a running task, the outline loop-backs and the re-planning budget; `JobProgress` gives a running job's elapsed time against `budget_seconds`, and an open CI wait's elapsed time against its expected duration from PLAN-CL-18's CI-wait record. Done when: each counter of the closed list shows its value and its cap; a counter with no cap in the store shows the compiled cap its owner declares or is reported `uncapped` with its reason, never `0`; a running job shows elapsed against budget and an ended job its final elapsed time; an open CI wait shows elapsed against its expected duration; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The wait-slice writer seam, the operator wait, the operator's pause and the server-retry backoff as metrics `wait` rows (tests first, R10, R14).** (a) Verify first: read `metrics.schema.json` (`waitRow`: `kind`, `phase`, `wait_reason`, `deliberate`, `duration_ms`, `started_at`), PLAN-CL-26's typed `wait` row and reason enum in `pm-core` `core.store`, `MetricsStore.append`, the Wait Attribution mapping of `job-runtime.adoc` (`job-runtime/01-pipeline-and-subprocesses.adoc:171-177`, a sleep span inside any wait is `paused`), where `WorkflowEngine` enters and leaves an operator wait and a server-retry backoff (`EngineEvent.TimeElapsed`, "such as a retry backoff", `EngineEvent.java:177`), `PauseSlices` as PLAN-CL-26 moves it to `pm-core`, and PLAN-CL-14's pause and resume; say in the progress note what each site is. (b) `WaitSlices` is the writer seam of the `pm-workflow` waits: a wait slice opens when the scope enters the wait and closes when the scope leaves it, and the transaction that leaves the wait appends the `wait` rows of its span with the phase, the reason, `deliberate` as the attribution mapping states, `started_at` the instant the wait was entered and `duration_ms` the span to its leaving, through `MetricsStore.append` inside that scope transaction. The open instant is taken from the plan's own records, so a wait open over a restart is closed with its true beginning. The span is sliced by `PauseSlices.derive` over the machine's sleep spans, read through a `pm-core` `core.spi` sleep-span port this plan declares (name at outline; EasyMock in the tests), which the assembly wires from `pm-runtime`'s `SleepSpanObserver`: a sleep span inside the wait becomes a `paused` slice and the rest keeps the wait's own reason (M7). (c) This plan wires three callers: an operator wait of the plan (a decision or a waiver request among them) as `operator_wait`, the operator's pause of PLAN-CL-14 as a `paused` row (the operator-pause row, D-7), and the engine's server-retry backoff (the composite state that waits for `TimeElapsed`) as `server_retry` (D-6/H-2). (d) The other `pm-workflow` waits are not built here: the CI wait (`ci`), the merge-queue wait (`merge_queue`), the merge-mutex admission wait (`merge_mutex`, PLAN-CL-55 deliverable 1) and the provider rate-limit wait (`provider_rate_limit`) are PLAN-CL-55's, the prerequisite wait (`prerequisite`) PLAN-CL-43's and the review-bot window (`review_bot_window`) PLAN-CL-51 deliverable 5's, each calling this seam through a port it declares (no edge to this plan); the owner of each of the 13 reasons is PLAN-CL-26 deliverable 3's table. Developer guide section with it. Done when: an operator wait, an operator's pause and a server-retry backoff, each entered and left in a fixture plan, append exactly one `wait` row with its reason, phase, `started_at` and duration; a wait still open appends none; a wait open over a restart appends one row with the instant it was entered; a wait that contains a sleep span answered by the EasyMock-filled sleep-span port appends contiguous rows, the span as `paused` and the rest with the wait's reason, summing to the wait; the seam called for `ci`, `merge_queue`, `merge_mutex`, `provider_rate_limit`, `prerequisite` and `review_bot_window` by a fixture caller appends one row of that reason (the seam is ready for its callers); the matched control of a transition that is no wait appends no row; a crash before the transaction commits leaves no row; each fails at `820d9a5c`, where no `wait` row is written. The callers of those six reasons are listed as not built here.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green where `pm-core` changes (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a source the timeline could not read is listed as not built.

## Standing Constraints

- **Out of scope:** the `needs_operator` summary and the overview (PLAN-CL-24); the event streams, their envelope and transport (assembly and `pm-api`); the layout of a unit (PLAN-CL-25, over the positioned layout PLAN-V2-44 landed in #852); the CI-wait record itself (PLAN-CL-18; this plan reads it); the status members (PLAN-CL-22); the `wait` rows of `ci`, `merge_queue`, `merge_mutex` and `provider_rate_limit` (PLAN-CL-55), of `prerequisite` (PLAN-CL-43) and of `review_bot_window` (PLAN-CL-51 deliverable 5), which call deliverable 5's seam; the move of `PauseSlices` and `SleepSpan` to `pm-core` (PLAN-CL-26); the hold records (PLAN-CL-17, PLAN-CL-19) and the step records (PLAN-CL-54), read through ports.
- **Owed outside:** the routes `GET /api/v1/plans/{plan_id}/process`, `/timeline`, `/events` and the plan resource (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`); the event types and the envelope (`pm-api` of `plan-marshall/pm-mcp-clients`), whose names the assembly checks against this plan's closed list; the activity link function (`ActivityLinks`, `pm-runtime`); the wiring of the hold-interval port to `pm-runtime`'s hold records, of the step port to PLAN-CL-54's step records and of the sleep-span port of deliverable 5 to `pm-runtime`'s `SleepSpanObserver` (the assembly, `plan-marshall/plan-marshall-mcp`).
- **Derived on read, never stored:** deliverables 1 to 4 write no file; the only write of this plan is deliverable 5's `wait` rows, appended to the plan's metrics store.
- **Operator decisions still owed (R07):** none.
- Operator (2026-12-11, grilling pass 3, I7): deliverable 5 (new) records the wait slices of the `pm-workflow` waits (`operator_wait`, `ci`, `prerequisite`, `merge_queue`) as metrics `wait` rows through PLAN-CL-26's typed row; the waits owned in `pm-runtime` are PLAN-CL-26's. PLAN-CL-26 becomes a hard edge.
- Orchestrator (2026-12-11, grilling pass 3, D-9, ~70 %): PLAN-CL-14 becomes a hard edge: the context reads its activity and deliverable 2 emits `activity.changed`.
- Operator (2026-12-11, grilling pass 3, I18): `MetricsEventInterval` is PLAN-CL-26's (new there); this plan reads it and does not create it.
- Orchestrator (2026-12-11, grilling pass 4, D-5, ~75 %): deliverable 3 reads holds through a hold-interval port in `pm-core` `core.spi` that the assembly wires from `pm-runtime`; PLAN-CL-14 is no hold owner (the hold records are PLAN-CL-17's and PLAN-CL-19's).
- Orchestrator (2026-12-11, grilling pass 4, D-6, ~75 %): deliverable 5 is the wait-slice writer seam and wires `operator_wait`; `ci`, `merge_queue` (PLAN-CL-55) and `prerequisite` (PLAN-CL-43) are not built here, their owners call the seam through a port (no edge).
- Orchestrator (2026-12-11, grilling pass 4, D-7, ~70 %): the operator-pause row (`paused` for PLAN-CL-14's pause) is deliverable 5's; the owners of the 13 reasons are PLAN-CL-26 deliverable 3's table, `PauseSlices` moving to `pm-core` there.
- Orchestrator (2026-12-11, grilling pass 4, F-10, ~75 %): deliverable 3 reads the step firings through a port declared here (edge policy G4, EasyMock in the tests); no edge to PLAN-CL-54, which names this plan as a consumer.
- Orchestrator (2026-12-11, grilling pass 5, D-6/H-2, ~75 %): `server_retry` is deliverable 5's third wired caller (the engine's retry backoff); `merge_mutex` is PLAN-CL-55 deliverable 1's through its wait-slice port, and deliverable 5 (d) lists `merge_mutex` and `provider_rate_limit` under PLAN-CL-55.
- Orchestrator (2026-12-11, grilling pass 5, D-7, ~75 %): the `review_bot_window` wait row is PLAN-CL-51 deliverable 5's, through a port onto deliverable 5's seam (no edge).
- Operator (2026-12-11, grilling pass 5, M7): deliverable 5 slices its wait rows by `PauseSlices` over sleep spans read through a `core.spi` port that the assembly wires from `SleepSpanObserver` (adapter owed to the assembly); PLAN-CL-26 keeps the move of `PauseSlices` to `pm-core`.
- Orchestrator (2026-12-11, grilling pass 5, C-7, ~70 %): deliverable 2 is the single producer of `activity.changed`, derived from the status change; PLAN-CL-14 drops its announcement port.
- **ADR rule (R11):** the next free number in `pm-workflow/doc/adr/workflow-plan/` at outline time, renumbered against `origin/main` before finalize and after every rebase.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. Shipped `.properties` and `.schema.json` files stay byte-stable.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `PlanProcessStates.java:52-85` derives a flat list of node states keyed by state id; there is no tree, no run count, no entry and exit time, no `node_id` in `pm-core`, `pm-workflow` or `pm-runtime` main (searched for `node_id`, `nodeId`; the only hit is an unrelated test id in `PyprojectOutputParser`).
- OBSERVED: `PlanHistoryLine.java:47` carries `seq`, `event`, `node`, `callPath`, `phase`, `outcome`, `reason`, `instanceVersion`, `at`; the five event kinds (`PlanHistoryLine.java:176-190`) are entered, left, called, returned and an instance line.
- OBSERVED: `metrics.schema.json:118-123` holds the wait rows with their 13 reasons; `JobRecord.java:62` carries `budgetSeconds`.
- OBSERVED: no timeline, event-derivation or counters-with-caps type exists in `pm-workflow` main at `820d9a5c` (listing of `workflow/plan`).
- OBSERVED: `doc/specification/timeouts/02-runtime-leases-operator-web.adoc:122-123` fixes the metrics event interval at one second and one `tokens.changed` per scope per second.
- HYPOTHESIS: the step firings and the caps of the counters are readable from the status members and the limit sources of their owners (`RetryCounters`, `PolicyCounter`, `watch_restarts`, the re-offer count of `QueueTaskRecord`, `outline_loop_backs`, the re-planning budget) — verify-first by reading each owner; a counter with no readable cap is reported `uncapped` with its reason.
- HYPOTHESIS: the project's `display_name` and the epic's title are read through `core.store` readers (`EnrolmentStore`, `EpicHeaderStore`) — verify-at-outline.
- Verify-first clause: the outline reads the history, the status, the job and metrics records at the head of `main` before it scopes; a refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessTree.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ProcessNode.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ProcessContext.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ProcessEvents.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanTimeline.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanCounters.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/JobProgress.java` (new)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessStates.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/HoldIntervals.java` (new, name at outline; the hold-interval port of deliverable 3, D-5)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/StepFirings.java` (new, name at outline; the step port of deliverable 3, F-10)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java` (deliverable 5: the sites that enter and leave an operator wait, the operator's pause and a server-retry backoff)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WaitSlices.java` (new; deliverable 5's writer seam, name at outline)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/SleepSpans.java` (new, name at outline; the sleep-span port of deliverable 5, M7)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WaitSlicesTest.java` (new)
- OBSERVED: `pm-workflow/doc/developer/workflow-engine.adoc` (deliverable 5)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanProcessTreeTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ProcessEventsTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanTimelineTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanCountersTest.java` (new)
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java` [append]
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-plan/NNN-the-node-id-is-the-path-of-state-ids.adoc` (new; NNN the next free number at outline)
- OBSERVED: `doc/specification/store-schemas/02-workflow-state-store.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `PlanHistoryLine.java`, `PlanTokens.java`, `JobRecord.java`, `MetricsStore.java`, `MetricsCodec.java`, `MetricsRow.java`, `MetricsEventInterval.java` and `PauseSlices.java`/`SleepSpan.java` in `pm-core` (PLAN-CL-26's; read only), `SleepSpanObserver.java` (`pm-runtime`; wired by the assembly), `doc/plans/process-and-overview.adoc` and `doc/plans/README.adoc` (PLAN-CL-24 closes the package), the `pm-runtime` web package.

## Dependencies and Sequencing

- Depends on: PLAN-CL-22, PLAN-CL-18, PLAN-CL-14, PLAN-CL-26
- Waits outside this epic: none.
- PLAN-CL-14 supplies the activity whose change deliverable 2 announces as `activity.changed` (deliverables 1 and 2) and the pause whose row deliverable 5 writes; PLAN-CL-26 supplies the typed `wait` row and its reason enum, `PauseSlices` in `pm-core` (deliverable 5) and `MetricsEventInterval` (deliverable 2). PLAN-CL-21 reads the `wait` rows deliverable 5 writes, when present. PLAN-CL-55 (`ci`, `merge_queue`, `merge_mutex`, `provider_rate_limit`), PLAN-CL-43 (`prerequisite`) and PLAN-CL-51 (`review_bot_window`) call deliverable 5's seam through their own ports; PLAN-CL-54's step records reach deliverable 3 through its step port; none of the four is an edge (G4).
- PLAN-CL-24 builds on the tree's context slot and the events; it follows this plan. PLAN-CL-25 takes the `nodeId` function of deliverable 1 as its caller; it has no edge to this plan and its tests use a stand-in function.
- Overlaps with PLAN-CL-22 in `PlanProcessStates.java`; run PLAN-CL-22 first. `MetricsEventInterval.java` is PLAN-CL-26's and only read here. Holds in the timeline arrive through the hold-interval port from PLAN-CL-17's and PLAN-CL-19's records, neither of which this plan waits for; PLAN-CL-14's pause record lands first. Overlaps with PLAN-CL-14 and PLAN-CL-22 in `WorkflowEngine.java` (deliverable 5); the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-23-plan-process-tree-and-events.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
