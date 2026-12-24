# PLAN-CL-104: Engine leftovers: the infeasible task, the calling step in the history, the lesson key, the secret parameter

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
runner: land-spec
package: none (leftovers of landed packages; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the epic's shared leftover plan (R22 item 3 b): a later leftover without a similar staged plan is added here while it is staged.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: format versions stay 1; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `workflow-engine.adoc`, `workflow-plan.adoc` and `workflow-dsl.adoc` of `pm-workflow/doc/developer/`, `pm-core/doc/developer/core-store.adoc`; one ADR per decision in the directory of its package.
- R12 log message holder: `WorkflowLogMessages`, only if a record is needed.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Four behaviours of the engine and its stores are wrong or missing after the landings of this epic, and no staged plan works near them. A plan can end as complete although nothing was done about a part it found infeasible. The plan's history does not say which step called a shared unit. Two lessons about different components are counted as one. A client cannot tell that a parameter is a secret.

## Provenance

- Deliverable 1: `landings/PLAN-CL-77.md` F3, F4 and F5 (the re-planning built by `PLAN-CL-43` and `PLAN-CL-77`).
- Deliverable 2: operator decision of 2026-12-23 (handle-open question 3 of 6), from the landing of `PLAN-CL-23`.
- Deliverable 3: operator decision of 2026-12-23 (handle-open question 4 of 6), from the landing of `PLAN-CL-68`.
- Deliverable 4: inbox message `ui-improvements-orchestrator-007` (2026-12-23).

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order.

1. **A re-planning settles an infeasible task only by doing something about it (tests first, R10, R14).** (a) Verify first: re-read `WorkflowStatus.answeredInfeasibleTasks`, `RevisionGuards`, `ReplanApply` (the branch of the re-entry `outline`), `ReplanTriggers`, `EnvelopeReturn`, Phase Workflows 08 § Actions & Guards, Phase Workflows 03 § Infeasible Deliverables and ADR `workflow-engine/038` at the head of `main`. Today every task of a trigger `infeasible` counts as answered once its re-planning ended `done` or `reentered`, whatever the revision holds; no test covers the method. (b) A revision under the trigger `infeasible` is taken only when it does something about each infeasible task the trigger names: a new task replaces it, or its deliverable is amended, deferred or removed. Any other revision is refused `invalid_link_args`, and the refusal names the tasks left out. (c) `wait_for_prerequisite` answers nothing. When the prerequisite has landed and the base is integrated, the trigger is judged once more for the tasks that are still infeasible, charged to the re-planning budget like any other; ADR 038 and the developer guide already say that a wait answers nothing, the specification and the code do not. (d) The re-entry `outline` is followed to its end: show by a test whether the plan can finish once the re-authored tasks are done. The reading says it cannot, because the exit `reauthor` never answers the task and its trigger was judged already. The task is settled when the re-authored plan tasks are written, and a pending task that waited for it is pointed at its successor or removed. (e) The specification, the ADR and the guide state the one rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The plan's history names the calling step (tests first, R10, R13).** (a) Verify first: re-read `PlanHistoryLine`, `PlanHistoryCodec`, `history-line.schema.json`, the writer in `WorkflowEngine`, the readers named in the surface, Store Schemas 02 § The Plan's History and ADR `workflow-plan/036` at the head of `main`; read `HoldActs`, `StalledScopeDetector`, `PlanEndActs` and `PlanCompletionReport` for a use of the line. (b) A history line written while a unit runs in a call carries the path of the calling states, as the call stack holds it at that moment. The member is optional: a line written before it exists stays readable and is shown as today. (c) The process tree, the events, the timeline, the layout and the states place an event under the step that made the call. Two steps that call the same unit no longer share its events. ADR 036, which records the limit, is amended.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The recurrence of an arch-constraint lesson matches by component and rule (tests first, R10).** (a) Verify first: re-read `ArchConstraintRecurrence` (`matches`, `reinforceMatching`), the duplicate check of the lesson store, Store Schemas 10 § arch-constraint Recurrence and the ADRs `core-store/134` and `core-store/136` at the head of `main`. (b) A finding reinforces a lesson only when the component and the normalised rule are both equal, as the duplicate check compares them; the comparison is one function that both use. (c) The specification and the two ADRs say so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A free parameter can be marked as a secret (tests first, R10; security).** (a) Verify first: re-read `ParamType`, `WorkflowParser.scalarType`, `WorkflowPrinter`, `WorkflowValidator`, `AsciiDocTableRenderer`, whatever renders the `free` column and checks a value against it, the two grammars (Hypermedia Format 02 § Free Parameter Descriptor Grammar, Workflow DSL 01) and the operator's credential acts in State Catalogue 14 and 15 at the head of `main`. (b) The scalar type `secret`, with the optional length range of `text`, is added to both grammars, the parser, the printer, the validator and the renderer. It is a text for the value check. `list<secret>` is refused. (c) The server never repeats the value: a refusal names the parameter and the rule it broke, and no log line, history line, record or link carries it. A `secret` parameter on a link that a model is offered is refused by the validator, because secrets are entered by the operator only. (d) The specification says what a client does with such a parameter: no echo, no input history, no log, no draft on disk. (e) The specification lists the operator acts that carry the type. Where a credential is entered through a form of the local API and not through a link, the list says so with its place, and the row for `pm-mcp-clients` and `plan-marshall-mcp` in `owed-outside.adoc` names what they take over. The landing message states the grammar form and the list, because the clients' epic waits for both as an answer.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base. (1) Under the trigger `infeasible`, a submit that only defers an unrelated deliverable and one that only adds an unrelated task are refused with the infeasible task named; a replacement, an amended, a deferred and a removed deliverable are each accepted and the plan can end; a plan whose prerequisite landed is judged again and does not reach `all_complete` before that; a plan re-authored through the outline ends once its new tasks are done; a second infeasible task found later raises its own trigger. (2) In a plan in which `finalize.remediate-ci` and `finalize.remediate-barrier-ci` both call `remediation.ci-failure`, the events of the second call stand under the second step in the tree, the events and the timeline; a history without the member is read and shown as before. (3) The same rule for a second component creates a second lesson and leaves the count of the first alone, for an `active` and for an `upstream_pending` lesson; the same component and rule raise the count. (4) A unit with a `secret` parameter is parsed, printed back identically and rendered; `list<secret>` and a `secret` on a model's link are refused; a refused value appears in no answer, log line, history line or record, shown with a generated value.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit (`820d9a5c`, `5e1cef34e` or a landing's merge), the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the exit barrier and its use of the rule of deliverable 1 (`PLAN-CL-83` deliverable 5), the chat's revisions (`PLAN-CL-80`), the clients' prompt and the assembly's routes.
- **Settled (Orchestrator, 2026-12-23):** a re-planning that leaves an infeasible part untouched is refused, because Phase Workflows 03 lists only actions that deal with that part (~92 %); a landed prerequisite is judged again, because the task is terminal and nothing else would do its work (~91 %); the marker is a scalar type and not a flag, because a flag can be overlooked by an old reader while an unknown type is refused (~92 %).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `aa7550861` (2026-12-23); the plan re-grounds each claim at its start.

- OBSERVED: `WorkflowStatus.answeredInfeasibleTasks` takes the exits `done` and `reentered` and reads neither the action nor the deliverables of the record; no test under `pm-*/src/test` names the method.
- OBSERVED: `ReplanApply.apply` answers the re-entry `outline` with the exit `REAUTHOR`, which that method does not count.
- OBSERVED: `scalar_type` is `text`, `int`, an enum or a schema reference in both grammars, and `WorkflowParser.scalarType` reads those four.
- HYPOTHESIS: the guards accept a revision that leaves the infeasible task untouched; show it by the failing test first.
- HYPOTHESIS: a plan re-authored through the outline cannot end; show it by the failing test first, and report it as held if it can.
- HYPOTHESIS: no operator act takes a credential as a free parameter of a link today; confirm at outline.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusReplanAnswerTest.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RevisionGuards.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanApply.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanTriggers.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeReturn.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RevisionGuardsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/ReplanApplyTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/ReplanTriggersTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopeReturnTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PlanHistoryLine.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PlanHistoryCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PlanHistory.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/history-line.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanHistoryTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanHistorySchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanHistoryLineBuilderContractTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessTree.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ProcessEvents.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanTimeline.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessLayout.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessStates.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/PlanHistoryEngineTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanProcessTreeTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ProcessEventsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanTimelineTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanProcessLayoutTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanProcessStatesTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ArchConstraintRecurrence.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ArchConstraintRecurrenceTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/ast/ParamType.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowParser.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowPrinter.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/AsciiDocTableRenderer.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/WorkflowParserTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/WorkflowParserRefusalTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/WorkflowPrinterTest.java`
- `pm-workflow/doc/adr/workflow-engine/038-an-answered-infeasible-task-is-settled-by-its-re-planning-record.adoc`
- `pm-workflow/doc/adr/workflow-plan/036-the-node-id-is-the-path-of-state-ids.adoc`
- `pm-core/doc/adr/core-store/134-the-duplicate-key-is-component-and-normalised-rule-or-title.adoc`
- `pm-core/doc/adr/core-store/136-upstream-pending-recurrence-and-duplicate-release.adoc`
- `pm-workflow/doc/adr/workflow-dsl/NNN-a-secret-is-a-parameter-type.adoc` (new; number at outline, R11)
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/doc/developer/workflow-dsl.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`
- `doc/specification/phase-workflows/08-dynamic-re-planning.adoc`
- `doc/specification/store-schemas/02-workflow-state-store.adoc`
- `doc/specification/store-schemas/10-job-and-lesson-records.adoc`
- `doc/specification/hypermedia-format/02-link-grammar.adoc`
- `doc/specification/workflow-dsl/01-grammar.adoc`
- `doc/specification/state-catalogue/14-machine-onboarding.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanUnit.java`, `doc/specification/state-catalogue/15-project-onboarding.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-CL-77, PLAN-CL-43, PLAN-CL-23, PLAN-CL-68
- Waits outside this epic: none.
- Overlaps: `WorkflowStatus` and `EnvelopeReturn` with `PLAN-CL-83` and the other plans that type a status member; `ReplanApply` with `PLAN-CL-88` deliverable 8. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-104-engine-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
