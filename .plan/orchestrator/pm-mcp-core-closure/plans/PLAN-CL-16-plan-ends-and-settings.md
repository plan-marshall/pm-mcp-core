# PLAN-CL-16: The ends of a plan and a plan's settings

epic: pm-mcp-core-closure
workstream: WS-04-plan-control-and-holds
lane: runbook
package: plan-and-epic-control (Tasks 2 and 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R12: log and audit records only where a deliverable needs one; R13: no schema changes; the outcome is typed to the existing enum; R14: the end and the settings write are durable and crash-safe; R15: the end acts, the end transition and the settings composition in `pm-workflow`.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-plan.adoc`, `pm-workflow/doc/developer/workflow-task.adoc`, `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-workflow/doc/adr/workflow-plan/`, `pm-workflow/doc/adr/workflow-task/` and `pm-core/doc/adr/core-store/` (next free number of each at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

An operator can end a plan that has not finished, and can change a running plan's own settings. A plan ends early only through `plan.aborted`, as `cancelled` (a running, pausing, waiting or held plan), `abandoned` (a paused one) or, for an integrity hold, `aborted`, with the operator's reason, and is then archived like a completed plan. A plan's overrides are read with each value's origin and written by an operator act, validated, composed into a new instance version through the event `override`, and refused with `position_not_contained` or `conflict` where the specification says so. The archive writer is `PLAN-CL-15`'s and the activity is `PLAN-CL-14`'s; this plan builds neither a route nor a client view.

## Provenance

- `PLAN-V2-21 D3` (the ends of a plan): deliverables 1 and 2. Its claimed-lesson release is deliverable 2; the claim's write is `PLAN-CL-82` deliverable 3, and its end is `PLAN-CL-60` deliverable 4 (`LessonClaimEnd`), which deliverable 2 calls once that plan has landed (K-1).
- `PLAN-V2-21 D4` (a plan's settings): deliverables 3 and 4.
- `PLAN-V2-21 D5` (the epic told of each act, the queue row): `PLAN-CL-08`, whose deliverable 4 wires the call of `EpicPlanFollow` into this plan's acts; this plan leaves the act's transaction open to it (see Dependencies).
- Package tasks 2 and 3 of `plan-and-epic-control`. Task 6 (operator acts over the local API, never workflow states) and the close of the package go to the later of `PLAN-CL-08` and `PLAN-CL-19` (grilling pass 5, C-9: this plan always lands before both), not to this plan.
- Owed outside: the routes and verbs of the ends (`pm-operator abort plan`) and of the settings (`PATCH` of the plan's settings), the confirmation dialogue and the settings view in both clients: `plan-marshall-mcp` and `pm-mcp-clients`. The CI operation that closes a pull request with a comment (`ci.pr-close`) is `PLAN-PV-04` deliverable 4's; this plan records only the operator's pull-request choice and calls no provider operation, so the call of `ci.pr-close` on that choice is owed to the assembly (`plan-marshall-mcp`) and holds no emit (H1).

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The outcome of an end and the act that chooses it (tests first, R10).** (a) Verify first: read `WorkflowStatus` (`outcome` is retained text), `status.schema.json` (`outcome`, enum at `:66`), the Plan Terminal States and Cancelling and Abandoning Archive sections, and `PlanPause` and the activity of `PLAN-CL-14`. (b) The plan outcome becomes a closed type with the schema's eight values and the rule the schema states (non-null exactly once the phase is `completed` or `aborted`). The classification of an end is one pure function in `pm-core` `core.store` beside `PlanOutcome` (in it or a class next to it, name at outline) over the plan's activity (`PLAN-CL-14`'s `pause` record and phase) and its stored `pending_condition`: running, pausing, waiting or held is `cancelled`, paused is `abandoned`, a plan held by an integrity hold is `aborted`; the end act calls it, and `PLAN-CL-17` deliverable 4 calls the same function for a hold's cancel and keeps no table of its own (C-4). The operator's reason is required (blank refused); the confirmation facts it returns name what the end stops (the running work, the open pull request, the reason). The operator's choice about an open pull request, closed with a comment naming the reason or left open, is carried in the request and recorded; the branch is kept either way. This plan calls no provider operation: acting on the recorded choice (`ci.pr-close`) is the assembly's. (c) Tests that fail at the head: each classification by the pure function, the refusal of a blank reason, an end of an ended plan refused `plan_ended`, the confirmation facts, and the typed outcome refusing a value outside the list and a non-null outcome before the terminal.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The end transaction (tests first, R10, R14).** An engine-owned transition from every state of every phase, a paused plan included, enters `plan.aborted` in the next transaction: the outcome (the typed outcome of deliverable 1) and its reason are written, never `terminal_reason` (that member is the epic's alone, `status.schema.json:71`, and `PLAN-CL-22`'s codec refuses it on a plan scope), the plan is moved by the archive writer of `PLAN-CL-15`, every lesson the plan claimed is released (an end without a landing) through `PLAN-CL-60` deliverable 4's `LessonClaimEnd`, the only release function, if that plan has landed, and otherwise through `LessonStore.release` directly, the later of the two plans making this call go through `LessonClaimEnd` (K-1), and the report `plan.ended` with its outcome is handed to `PLAN-CL-20`'s port `core.service.ReportSink` after the transaction committed (the store of the report is `PLAN-CL-20`'s; the port is declared here only if `PLAN-CL-20` has not landed it, with that spec's name and shape: kind, `from`, the argument maps and the detail; tested with EasyMock, no edge). The end port of `PLAN-CL-15` is implemented here for plans, so `pm-runtime` ends a released project's plans with the outcome `released`. Tests that fail at the head: each outcome ends archived with its reason and with `terminal_reason` null, the report `plan.ended` handed to `ReportSink` once, a crash between the status write and the move leaves an ended plan under `plans/` that `PLAN-CL-15`'s archive recovery (the `core.store` recovery its `pm-runtime` recovery step runs) moves to `archive/` (the test drives that recovery over the state the crash left), a claimed lesson is released and a lesson claimed by another plan is untouched, the release of a project ends a paused plan `released`, never `abandoned`, and the matched control of an unclaimed plan ending with no lesson call.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **A plan's settings read with their origin (tests first, R10).** The plan's overrides of the machine onboarding unit are read through `PlanOverridesStore` and `PlanAxisLevels` with the origin of each value under the specification's source names (`plan`, `project`, `machine`, `default`; `store-schemas/07-project-configuration.adoc:72`) and the document's revision; if `PLAN-CL-86` has landed when the outline is written, the origins come from its effective-configuration resolver (the plan's values given as its `plan` level) and are not derived here a second time; otherwise this plan derives them under the same names (no edge to `PLAN-CL-86`). An override to a role configuration that has no valid qualification record is shown unqualified and takes the qualification fallback. Tests that fail at the head: each value reports its origin by its source name, an absent override defers to the next level, and an unqualified role configuration is shown unqualified.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **A settings change: validate, write, compose, refuse (tests first, R10, R14) and the statements.** A change is validated like the machine's values (an enrolled harness, an allowed model or `model_not_allowed`, an available provider, a landing variant checked by `LandingVariantValidation` as for the project), audited with its channel and device, written to `overrides.json` at the revision the operator read (a change against an older revision is refused `conflict` with the current value, reusing `SettingsConflict`), and composed into a new instance version by the event `override` under the position rule: a version that does not contain the plan's position is refused `position_not_contained` and nothing is written. What runs keeps its value; the new one applies where the plan next reads it. The developer guides, one ADR per design decision, the `doc/Traceability.adoc` lines of `PM-WF-23` and `PM-WF-25` and the removal of Tasks 2 and 3 from `doc/plans/plan-and-epic-control.adoc` are written with their code; Task 6 and the close of the package are not this plan's (the later of `PLAN-CL-08` and `PLAN-CL-19`, C-9). Tests that fail at the head: each refusal with its reason, the conflict with the current value, the composed version of event `override`, and the unchanged document after a refusal.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. The `now` pause honours the worker-end refusal and the merge section (tests first, R10, R14). Added 2026-12-14 from the PLAN-CL-14 landing (`landings/PLAN-CL-14.md`, majors F2, F3 and F4, verified at merge `f797d8585`). (a) Verify first, at the head of `main`: `PlanActivityActs.java:141-144` calls `workers.end(...)` and returns `Result.Done` whatever the port answered, although `WorkerEndPort` promises 'never a silently ignored request' and answers `EndResult.Refused(reason)` for an unmapped kind (no test returns `Refused`); for a `now` pause the act withdraws tasks, ends workers and, through `PlanWorkerEnding.cancelling`, cancels every non-settled job of the plan without reading the state, while the engine lets a plan in the merge section drain (`WorkflowEngine.java:845,854`), so a rebase or merge-sync job is cancelled mid-flight and the engine then routes the cancelled outcome as a failure in a state it treats as running (the specification: a pause never leaves a merge half done); the merge section is `stateId.startsWith("finalize.merge")` (`WorkflowEngine.java:203,899-900`), which also matches the waiting states `finalize.merge-evidence-wait`, `finalize.merge-queue-wait`, `finalize.merge-queue-exit`, `finalize.merge-refused` and `finalize.merge-lease-interrupted` that the phase workflow says hold no mutex, so a plan paused `now` in a wait keeps routing events and can merge the PR while the operator sees `paused`. (b) The act inspects the `EndResult` and surfaces a refusal to its caller; it leaves the record `pausing` and withdraws and cancels nothing while the state is in the section, and the engine's hold stamps `reached_at`; the section is the explicit set of its non-waiting states (sync, barrier, dispatch, gate), not a prefix. (c) Tests go through the act and the engine together, with the real selection of `PlanWorkerEnding` (landing minor F7).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the classification as one pure function in `pm-core`, the reason rule and the typed outcome, each shown by a test that fails at `d9f4aa11` (the outcome is retained text there).
- D2: each outcome is archived with its reason (the plan's `terminal_reason` stays null) and a crash is recovered, each shown by a test that fails at `d9f4aa11`; `ReportSink` is reported as declared here or as `PLAN-CL-20`'s; the landing says whether the lesson release goes through `LessonClaimEnd` or, `PLAN-CL-60` not yet landed, through `LessonStore.release`.
- D3: each value reports its origin by the specification's source name, shown by a test that fails at `d9f4aa11`; the landing message says whether the origins come from `PLAN-CL-86`'s resolver or are derived here. The store's revision rule (`PlanOverridesStore.write`) holds at `d9f4aa11` and is kept.
- D4: each refusal, the conflict and the composed version are shown by tests that fail at `d9f4aa11`; the composer's `position_not_contained` check holds at `d9f4aa11` (`PlanInstanceComposer.java:248`) and is kept, the act that reaches it is new.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the routes, the clients, the pull-request close and the epic's inbox record are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready; D5: a `now` pause whose worker-end port answers `Refused` surfaces the refusal and does not answer `Done`; a `now` pause in a non-waiting merge-section state cancels no job and withdraws no task and the plan holds when the section ends; a `now` pause in `finalize.merge-evidence-wait` and `finalize.merge-queue-wait` holds the plan at once and routes no event; `PlanWorkerEnding.ending` and `.cancelling` select only the named plan's generations and jobs, each shown by a test that fails at the head of `main` before this plan.

## Standing Constraints

- Out of scope: pause and start (`PLAN-CL-14`), the archive writer (`PLAN-CL-15`), the epic's inbox record and queue row (`PLAN-CL-08`), the epic's own cancel (`PLAN-CL-09`), the release of a project beyond its use of the port (`PLAN-CL-13`), the holds (`PLAN-CL-17`), the report store (`PLAN-CL-20`).
- Owed outside: routes, verbs, confirmation and settings views: `plan-marshall-mcp` and `pm-mcp-clients`; the call of `ci.pr-close` (`PLAN-PV-04` deliverable 4) on the recorded pull-request choice: `plan-marshall-mcp` (assembly).
- Operator (2026-12-11, grilling pass 2, H1): the emit wait on `PLAN-PV-04` (`ci.pr-close`, cancel-run) is dropped: this plan records only the operator's pull-request choice and calls no provider operation, and a sibling-epic wait holds an emit only where this plan's own code calls the operation or compiles against it.
- Operator (2026-12-11, grilling pass 2, H9; its reason revised by grilling pass 3, D-4): `PLAN-CL-22` is a hard edge of this plan: the end writes into the status whose members `PLAN-CL-22` types, and that codec refuses `terminal_reason` on a plan scope. The edge stays.
- Orchestrator (2026-12-11, grilling pass 3, D-4, ~85 %): a plan's end writes `outcome` and its reason, never `terminal_reason`; `terminal_reason` is written for an epic scope only.
- Orchestrator (2026-12-11, grilling pass 3, C-3, ~85 %): deliverable 1 classifies the end by `PLAN-CL-14`'s activity and `pause` record, so `PLAN-CL-14` becomes a hard edge.
- Orchestrator (2026-12-11, grilling pass 3, C-9, ~75 %): `ReportSink` is declared here only if `PLAN-CL-20` has not landed it, with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`); no edge to `PLAN-CL-20`.
- Orchestrator (2026-12-11, grilling pass 4, C-2, ~70 %): the crash between the status write and the move is recovered by `PLAN-CL-15`'s archive recovery (a `core.store` recovery run by its `pm-runtime` recovery step); deliverable 2's crash test drives that recovery over the state the crash left.
- Orchestrator (2026-12-11, grilling pass 4, C-3, ~70 %): deliverable 3 names the origins by the specification's source names (`store-schemas/07-project-configuration.adoc:72`) and takes them from `PLAN-CL-86`'s resolver if it has landed; the overlap with `PLAN-CL-86` is declared in both specs, with no edge.
- Orchestrator (2026-12-11, grilling pass 4, C-5, ~70 %): Task 6 of `plan-and-epic-control` (a test that no act is a workflow state; routes owed) and the close of the package belong to whichever of `PLAN-CL-08`, `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-17` and `PLAN-CL-19` lands last; deliverable 4 carries the clause. Superseded by the grilling-pass-5 C-9 entry below.
- Orchestrator (2026-12-11, grilling pass 4, C-17, ~85 %): R15 applies (the end acts, the end transition and the settings composition change `pm-workflow`).
- Orchestrator (2026-12-11, grilling pass 5, C-9, ~85 %): this plan always lands before `PLAN-CL-08` and `PLAN-CL-19`, so Task 6 of `plan-and-epic-control` and the close of the package are the later of those two; this plan removes only its own Tasks 2 and 3 and carries no conditional close.
- Orchestrator (2026-12-11, grilling pass 5, C-4, ~80 %): the classification of a plan's end is one pure function in `pm-core` beside `PlanOutcome`, built by deliverable 1; the end act and `PLAN-CL-17` deliverable 4 (a hold's cancel) both call it, and neither keeps a table of its own.
- Orchestrator (2026-12-11, grilling pass 5, K-1, ~75 %): `PLAN-CL-60` deliverable 4's `LessonClaimEnd` is the only release function of a claimed lesson; deliverable 2 calls it if `PLAN-CL-60` has landed, otherwise `LessonStore.release` directly, and the later of the two plans switches the call to `LessonClaimEnd`.
- Operator decisions still owed (R07): none. The `EpicPlanFollow` calls into this plan's acts are wired by `PLAN-CL-08` deliverable 4 (Orchestrator (2026-12-11, grilling pass)).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `status.schema.json:68` lists the outcomes `merged`, `handed_back`, `returned`, `no_change`, `cancelled`, `abandoned`, `released`, `aborted`; the codec keeps `outcome` as retained text (`WorkflowStatusCodec.MEMBERS`, `:178`; not in `TYPED_MEMBERS`, `:191`). A typed `Outcome` of four of the eight values exists in `pm-core/spi/ScopeEnd.java:131`; deliverable 1 reconciles the closed type with it (re-grounded 2026-12-14 at `9b78d1727`).
  - verdict: contradicted | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: no | evidence: line drift (:68, :178) and a typed Outcome of 4 values exists in ScopeEnd.java:131; claim corrected in place
- OBSERVED: `PlanOverridesStore.write` takes the revision the operator read and throws `SettingsConflict` carrying the current revision and document (`PlanOverridesStore.java:98-114`).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanOverridesStore.java:98-114
- OBSERVED: `CompositionEvent.OVERRIDE` exists with the trigger `OPERATOR` (`CompositionEvent.java:53`) and `PlanInstanceComposer` refuses `position_not_contained` (`PlanInstanceComposer.java:248`).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: CompositionEvent.java:53, PlanInstanceComposer.java:248
- OBSERVED: `LessonStore.release` clears the claim of the named plan only (`LessonStore.java:506`); `LessonStore.claims` lists the claimed lessons (`:345`).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: LessonStore.java:506, :345
- OBSERVED: `CiProvider` now has `closePullRequest(PullRequestRef, String reason)` (`CiProvider.java:294`) and `cancelRun` (`:307`) beside `prObserve`, `merge`, `enqueue` and `createPullRequest` (re-grounded 2026-12-14 at `9b78d1727`); this plan still calls no provider operation, so the call on the operator's pull-request choice stays owed to the assembly.
  - verdict: contradicted | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: no | evidence: CiProvider now has closePullRequest :294 and cancelRun :307; claim corrected in place
- OBSERVED: no `plan.aborted` primitive or act exists outside the workflow grammar and its tests.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: no act enters plan.aborted; ScopeEnd port has no implementor in src/main
- HYPOTHESIS: the roles' qualification state can be read at the act through the existing qualification store without a new port; verify first (deliverable 3).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: QualificationRecordStore, QualificationRecords, QualificationLookup exist

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PlanOutcome.java` (new, name at outline)
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanOutcomeTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/PlanOverridesStore.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanOverridesStoreTest.java`
- `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`
- `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (new only if `PLAN-CL-20` has not landed it, with that spec's name and shape)
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanEndActs.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanSettings.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanEndActsTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanSettingsTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WorkflowEngineTest.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/adr/workflow-task/NNN-an-end-is-classified-by-the-activity.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-plan/NNN-a-settings-change-composes-the-event-override.adoc` (new; number at outline, R11)
- `doc/plans/plan-and-epic-control.adoc` (Tasks 2 and 3 removed)
- `doc/Traceability.adoc` [append]
- Read only: `PLAN-CL-15`'s archive recovery in `core.store` (name at its outline; driven by deliverable 2's crash test), `PLAN-CL-86`'s resolver in `core.config` (if landed; deliverable 3), `PLAN-CL-60`'s `LessonClaimEnd` (if landed; deliverable 2, name at its outline), `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/LandingVariantValidation.java`, `pm-core/src/main/java/de/planmarshall/core/config/RoleAssignmentValidation.java`.
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanActivityActs.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanActivityActsTest.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/PlanWorkerEndingTest.java` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-14, PLAN-CL-15, PLAN-CL-22
- Waits outside this epic: none. `ci.pr-close` (`PLAN-PV-04` deliverable 4) is called by the assembly on the recorded choice, not by this plan (H1).
- Overlaps: `WorkflowStatus`, `WorkflowStatusCodec` and `AuditEvent` are shared with `PLAN-CL-14`, `PLAN-CL-17` and `PLAN-CL-18`, and `AuditEvent` also with `PLAN-CL-73` (its two network constants; the later lander rebases); `WorkflowEngine` with `PLAN-CL-14`; `PlanInstanceComposer` and `PlanOverridesStore` with no sibling; `doc/plans/plan-and-epic-control.adoc` and `doc/Traceability.adoc` with the other plans of this workstream; the close of the package and `doc/plans/README.adoc` are the later of `PLAN-CL-08` and `PLAN-CL-19` (C-9). The classification function of deliverable 1 is called by `PLAN-CL-17` deliverable 4 (C-4). The lesson release of deliverable 2 overlaps `PLAN-CL-60` deliverable 4 (`LessonClaimEnd`; the later of the two switches the call, K-1; no edge). The origins of deliverable 3 overlap `PLAN-CL-86`'s resolver (the same source names; deliverable 3 takes the resolver's origins if `PLAN-CL-86` landed first; no edge, C-3). `PLAN-CL-22` types further members of the status codec, `terminal_reason` among them (refused on a plan scope), and lands first (H9); `outcome` is not among its seven named members, so this plan types it. `PLAN-CL-14` lands first: deliverable 1 classifies by its activity and `pause` record. `ReportSink` is `PLAN-CL-20`'s (declared here only if absent; no edge).
- `PLAN-CL-08` puts the epic's inbox record into the transactions of the acts of this plan and of `PLAN-CL-14`: it builds on both and its deliverable 4 wires the call of `EpicPlanFollow`, so this plan and `PLAN-CL-14` land first and leave the act's transaction open to that call.
- `PLAN-CL-13` uses the end this plan builds; `PLAN-CL-09`, `PLAN-CL-17` and `PLAN-CL-08` call it.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-16-plan-ends-and-settings.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
