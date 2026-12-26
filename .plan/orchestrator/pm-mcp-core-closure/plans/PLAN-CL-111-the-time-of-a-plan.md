# PLAN-CL-111: Where the time of a plan went

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
runner: land-spec
package: none (a requirement of 2026-12-25; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is no leftover plan: later leftovers go to PLAN-CL-113.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: deliverable 1 changes `metrics.schema.json`, version 1 replaced in place with its pin and an ADR; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `workflow-plan.adoc`, `workflow-report.adoc` and `workflow-epic.adoc` of `pm-workflow/doc/developer/`, and `core-store.adoc` of `pm-core/doc/developer/`. One ADR for the figure (deliverable 2) and one for the wait reason, which replaces the statements of ADR `core-store/107` and `/108` on sleep.
- R12 log message holder: none expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The operator wants to read where a plan's time goes, live and in the report: how long it runs, how long it is blocked, and how long it waited for them, for builds and for systems outside. The requirement PM-WF-14 has asked for it since 2026-12-25. The waits are recorded with a reason each, but nothing puts them together: the completion report reads one reason of thirteen, a wait that is still open has no figure, the rows overlap and cannot be added, and no summary says since when something waits.

## Provenance

- The message `ui-improvements-orchestrator-009` of 2026-12-25, with the operator's words; the requirement `PM-WF-14` (plan-marshall-documentation #289, `8c65949`) and the open question on the wire there, `doc/input_from_clients.adoc` entry T-1.
- This epic re-read the points at `8fe36a314` on 2026-12-26. Its answers to the eight questions stand in _Standing Constraints_.

## Deliverables

Five deliverables, one pull request, one commit per deliverable, in this order. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The sleep of the machine is a wait reason of its own (tests first, R10, R13).** (a) Verify first: re-read `WaitReason` (`deliberate`), `PauseSlices.derive`, every reader and writer of `WaitReason.PAUSED`, `metrics.schema.json` (`waitRow`) with its pin and `WaitReasonSchemaParityTest`, `MetricCatalogue`, the ADRs `core-store/107` and `/108`, Job Runtime 01 § Wait Attribution, Runtime Lifecycle 02 § Clock Gap, Store Schemas 02 (the writer of the wait rows) and the watch items that name a sleep span, at the head of `main`. (b) A fourteenth reason, `asleep`, stands for a sleep span the runtime observed; it is deliberate like today, because no poll was missed. `paused` is the operator's pause alone. `PauseSlices` writes the new reason; a pause that contains a sleep span is sliced like any other wait. (c) The figure `work.waits` follows the enum. The schema's list and description, its pin and the new ADR go together. A row written before the change keeps `paused`; nothing is rewritten. (d) The specifications (in Job Runtime 01 the list of the deliberate waits as well, since #1267), the two ADRs and the guide say so; none of them says any more that a sleep span is a pause.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **One function computes where the time went (tests first, R10, R14).** (a) Verify first: re-read `PlanTimeline`, `PlanProcessTree` (`lastEnteredAt`), `WaitSlices`, `WorkflowEngine` (`waitReasonOf` and the place that closes a wait), `PlanEndActs.endedStatus` (a wait that is open at a cancel gets no row), `PlanActivityActs` (a pause row is written by the start alone), `WorkflowStatus` (`pause`, `pending_condition`, `ci_waits`), `ReplanRecord.Prerequisite`, `SleepSpans`, `HoldIntervals`, Job Runtime 01 § Wait Attribution and Store Schemas 05 at the head of `main`, and say which reasons have a writer. (b) `PlanTime` in `workflow.plan` is a pure function over handed-in values: the plan's status and history, its wait rows, its queue tasks, the sleep spans, the open holds and the instant of the answer. It answers for a running and for an ended plan: the span (`started_at`, `ended_at`, `as_of`, the seconds between them), the split into groups, the seconds and the count per reason, the split per phase with how often the phase ran, and for a running plan its state with the instant it was entered and its open waits. An open wait names its group, its reason, since when, where they are known the expected duration and the last change, and what it waits for. (c) Each instant counts once, in the first group of this order that covers it: `asleep`, `operator`, `paused`, `external`, `build`, `other_work`, `models`, `runtime`; so the groups and the part that was not measured add up to the span exactly. The groups and their reasons are one table in the code, and a new reason without a group fails the build's tests. The seconds per reason may overlap and are never added. (d) A wait that is open, and one the end of the plan cut off, is taken from the state it stands in and counts up to `as_of` or the end. (e) Time in a state that waits for something no writer recorded is `unmeasured` and never `runtime`, and the answer names the reasons without a writer. `runtime` is the rest that is left when every wait has its record. (f) The time a model task stood in the queue without an attempt is a figure inside `models`, taken from the attempts of its queue record; without those records it is `unmeasured`. (g) The figure is computed on read and stored nowhere.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The completion report says where the time went (tests first, R10).** (a) Verify first: re-read `PlanCompletionReport` (`pause`), `CompletionSections` as PLAN-CL-85 left it, and Runtime Model § Completion Report in plan-marshall-documentation. (b) The report carries the answer of deliverable 2, without its open waits, and the pause it shows is that answer's group, so no second sum is left. Today a sleep span inside two overlapping waits is counted twice. (c) A plan without a wait row says what was not measured, as it does today, and never `0`. (d) The report of a deleted plan stays its tombstone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A summary says since when something waits (tests first, R10, R15).** (a) Verify first: re-read `RunningWork.PlanEntry`, `NeedsOperatorSource.Entry` with the places that build one (`NeedsOperator`, `PlanNeedsOperator`, `EpicRegisters`, `HoldNeedsOperator`, `OverdueNeedsOperator`, `CleanupCheck`), `NeedsOperator.announceChange`, and Runtime Model § the list of everything that waits. (b) A row of running work carries the instant its state was entered and its first open wait with group, reason and since when. (c) An entry of `needs_operator` carries the instant of the oldest item it counts, each source from its own record; a source that cannot tell says so. (d) A changed instant alone announces no change: the event still follows the kinds, the counts and the addresses.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **An epic has its own figure, and the documents state all of it (tests first, R10).** (a) Verify first: re-read `EpicTokens`, `EpicHeader` (`createdAt`, `archivedAt`), Store Schemas 05 § What the Operator Sees, Job Runtime 01 (what `record-metrics` sums) and `owed-outside.adoc` (the rows on the wait writers). (b) An epic's figure is its own span, the time in which at least one of its plans waited for the operator, and the split of each plan. The plans' times are never added up. A plan that was deleted leaves no intervals, so the union is then a floor and says so. (c) Store Schemas 05 states the figure beside the tokens: the groups with their reasons, the order, what `unmeasured` means, and that the sum per reason of `record-metrics` is another name over the same rows. Job Runtime 01 points to it. (d) A new watch item holds the property that every group has a writer in the assembly; the wire form, for which the row names Runtime Model § _Where the Time Went_ and the event `plan.wait_changed`, and the wiring are rows of `owed-outside.adoc`; the line `PM-WF-14` of `Traceability.adoc` follows.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A wait with a sleep span inside gives one slice `asleep` and the rest with its own reason; a pause with a sleep span inside gives `paused` and `asleep`; the schema, the enum and the catalogue name the same fourteen reasons; control: a wait without a sleep span is one row as before. (2) For a plan with overlapping rows (`provider_rate_limit` inside `ci`, a pause over an operator wait, a sleep span over both) the groups add up to the span to the millisecond and each reason keeps its own sum; an open decision counts as `operator` up to `as_of`; a plan cancelled while a decision was open counts that wait up to its end; time in a CI wait without a row is `unmeasured` and named; `integrity_hold` counts as `operator` and an overdue hold does not change the group of the wait under it; a model task that stood in the queue shows that time inside `models`; the split per phase adds up per phase. A test over generated intervals proves the sum for any set of rows. (3) The report of an ended plan carries the split, and a sleep span inside two overlapping waits counts once; control: a plan without a wait row says so. (4) A running plan's row names the instant of its state and its first open wait; each of the source classes gives the instant of its oldest item; two summaries that differ in an instant alone announce nothing. (5) Two plans of an epic that wait for the operator at overlapping times give their union and not their sum; an epic with a deleted plan says that its figure is a floor; the specification states the groups, and a test compares its table with the code.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Operator (2026-12-26, option 1 of 2, recommended at 80 %):** the sleep of the machine gets a reason of its own, `asleep`. This replaces the decision L2 of 2026-11-28, which had widened `paused`.
- **Settled (Orchestrator, 2026-12-26), the clients' eight questions:** the figure has one owner in the code and its place in Store Schemas 05 (~93 %). The order puts `asleep` first, because the rows already record a sleep span in place of the wait it interrupts, and then the operator, because that is the time the operator can shorten (~75 %); a plan the operator paused while it also waited for an answer therefore shows as waiting for them. `integrity_hold` counts as `operator`, `overdue` does not. A condition or a stalled hold that is open now stands under the open waits; a past one leaves no record and is no group of its own (~74 %). The time in the queue is a figure inside `models` (~72 %). The instants go into both summaries (~88 %). An epic gets its span, the union and the split per plan (~82 %). Nothing more survives a cleanup than today's tombstone (~80 %).
- **Settled (operator, 2026-12-26, answer T-1 to the clients):** the wire carries the groups and the separate unmeasured part of this plan. The figures of deliverables 2, 4 and 5 hold every value _Where the Time Went_ names; the run compares them once and reports a value it cannot give. The orchestrator compared them on 2026-12-26: only the number of runs per phase was missing, and deliverable 2 (b) has it now.
- Known limit, to be stated in the specification: a build that a worker runs inside a model state has no row of its own and counts as `models`.
- Out of scope: the writers of the reasons `ci`, `merge_queue`, `merge_mutex`, `provider_rate_limit`, `prerequisite` and `review_bot_window`, and every route and event (plan-marshall-mcp, `owed-outside.adoc`); the wire form, which plan-marshall-documentation has decided (T-1, #294 there: Runtime Model § _Where the Time Went_); the display (pm-mcp-clients). No new measurement and no new store; no member of `status.json` changes.
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `WaitReason` has thirteen values, and `PauseSlices` writes a sleep span as `paused` (`8fe36a314`).
  - verdict: corroborated | checked_at: d662d87ad | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WaitReason:30-57; PauseSlices:87
- OBSERVED: `PlanCompletionReport.pause` sums the slices of the reason `paused` over all rows and reads no other reason (`8fe36a314`).
  - verdict: corroborated | checked_at: d662d87ad | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanCompletionReport:226-241
- OBSERVED: a wait that is still open appends no row, and the end of a plan clears its state and its pause without writing one (`8fe36a314`).
  - verdict: corroborated | checked_at: d662d87ad | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WaitSlices:32; PlanEndActs:383-405
- OBSERVED: the engine writes the reasons `operator_wait`, `model_job`, `server_retry`, `build` and `git` from the state it leaves, and none for a CI or merge wait (`8fe36a314`).
  - verdict: corroborated | checked_at: d662d87ad | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WorkflowEngine:1481-1506
- OBSERVED: `RunningWork.PlanEntry` carries `createdAt` and `phaseEnteredAt` and no instant of the state; `NeedsOperatorSource.Entry` carries kind, count and address (`8fe36a314`).
  - verdict: corroborated | checked_at: d662d87ad | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: RunningWork:145-147; NeedsOperatorSource:102
- OBSERVED: `ProcessNode.lastEnteredAt` tells when a state was entered (`8fe36a314`).
  - verdict: corroborated | checked_at: d662d87ad | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanProcessTree:337
- HYPOTHESIS: the queue records of an ended plan are still readable from its archive; confirm at the archive's layout, else the queue time of an ended plan is `unmeasured`.
- HYPOTHESIS: `updated_at` of an ended plan's status does not move after its end; else the end is the instant of its last phase; confirm at the writers of the status.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/WaitReason.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PauseSlices.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/metrics.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/store/PauseSlicesTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WaitReasonSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/metrics/MetricCatalogueTest.java`
- `pm-core/doc/adr/core-store/107-the-wait-reasons-are-one-closed-enum-of-the-store.adoc`
- `pm-core/doc/adr/core-store/108-the-wait-row-is-typed-and-the-pause-slices-derive-it.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanTime.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanTimeTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WaitSlicesTest.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/PlanCompletionReport.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/PlanCompletionReportTest.java`
- `pm-workflow/doc/developer/workflow-report.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/RunningWork.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/RunningWorkTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ProjectDetail.java`
- `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperator.java`
- `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperatorSource.java`
- `pm-core/src/test/java/de/planmarshall/core/service/NeedsOperatorTest.java`
- `pm-core/src/test/java/de/planmarshall/core/service/NeedsOperatorSourceTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanNeedsOperator.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanNeedsOperatorTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicRegisters.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicRegistersTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldNeedsOperator.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldNeedsOperatorTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/OverdueNeedsOperator.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/CleanupCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/CleanupCheckTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicTime.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicTimeTest.java`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc`
- `doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc`
- `doc/specification/store-schemas/02-workflow-state-store.adoc`
- `doc/specification/store-schemas/05-metrics-and-quality-report.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/implementation-watch/runtime-lifecycle.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-85
- Waits outside this epic: none.
- Overlaps: `PlanCompletionReport` with its test and guide with `PLAN-CL-85`, which lands first; `workflow-plan.adoc` with `PLAN-CL-110`; the pin test and `core-store.adoc` with `PLAN-CL-13` and `PLAN-CL-108`; `workflow-epic.adoc` with `PLAN-CL-110`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-111-the-time-of-a-plan.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
