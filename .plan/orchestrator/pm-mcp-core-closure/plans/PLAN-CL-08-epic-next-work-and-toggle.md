# PLAN-CL-08: An epic starts its launchable rows: settings, admission, next work and the epic told

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-auto, epic-resource-and-release, plan-and-epic-control

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-08-epic-next-work-and-toggle.md` and is queued as one row file, `queue/PLAN-CL-08.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20. (R14 binds the header read-modify-write of deliverable 1 and the inbox-and-row write of deliverable 4; R15 the `pm-workflow` checklist.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-epic.adoc` (additive sections); ADR directory `pm-workflow/doc/adr/workflow-epic/` (created by `PLAN-CL-07`, or by this plan if it runs first).
- R12: a log record only if a deliverable needs one; the holders are `WorkflowLogMessages` and `CoreLogMessages`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing` and `cui-logging`; say in the first progress note which you read.

## Objective

An epic starts its launchable rows by itself while its automatic mode is on, and on the operator's _next plan_ in both modes, never more than its limit and never beside a running plan it overlaps beyond `overlap_max_files`. This plan builds the engine half in `pm-workflow`: the epic's three settings (taken from the project at creation, changed by the operator as audited header writes, refused on an ended epic), the launchable set with its derived wait reasons and the overlap admission, the decision of `epic.next-work` with its fixed outcome order, and the epic told of the operator's acts on its plans with the queue row following the plan. The routes, the unit text and the start transaction of an `epic_row` source are foreign (Standing Constraints).

## Provenance

- old PLAN-V2-38 D2 (the settings `auto_start`, `overlap_max_files`, `parallelization_scope` from the project): deliverable 1.
- old PLAN-V2-38 D3 = PLAN-V2-27 D3 (the toggle and the limit as the epic's actions): deliverable 1 (header writes); the actions decompose again, review, archive, cancel are `PLAN-CL-10`, `PLAN-CL-11`, `PLAN-CL-09`; chat is `chat`'s.
- old PLAN-V2-38 D4 = PLAN-V2-27 D4 (on and off; next plan with the answer per row and the raise of the scope): deliverable 3.
- old PLAN-V2-38 D5 (overlap at admission): deliverable 2.
- old PLAN-V2-21 D5 (the epic told, the row follows the plan): deliverable 4.
- pkg `epic-auto` T1 to T4: deliverables 1 to 3; pkg `epic-resource-and-release` T3 (next plan): deliverable 3; pkg `plan-and-epic-control` T4: deliverable 4.
- Watch PM-WATCH-DISP-22 (launchable), PM-WATCH-DISP-59 (does a start take a model slot) and the first half of PM-WATCH-DISP-37 (the row follows the plan): tested here; the remainder of DISP-37 is `PLAN-CL-12`'s.
- regr-G carry `regrounded_at_sha`, `reground_verdict`, `overlap_found`: closed, nothing is built. All three were removed from the schemas by design (`RemovedSchemaMembersTest.java:245-320` asserts it), and the record of an overlap found while running is the landing note read by `PLAN-CL-12`.
- old PLAN-V2-38 D1, old PLAN-V2-27 D1 and D2: not carried (a statement, foreign routes, an obsolete chat bullet).

## Deliverables

Four deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **The epic's settings: taken at creation, changed by the operator (tests first).** `EpicSettings` resolves `parallelization_scope`, `auto_start` and `overlap_max_files` for a new epic from the project's values `epic.parallelization_scope`, `epic.auto_start`, `epic.overlap_max_files`, read through a port (`EpicSettingsSource`, declared by this plan in `pm-core` `core.spi` so that a `pm-core` store can implement it) that `PLAN-CL-59` deliverable 5's `EpicSettingsStore` implements for all three members; this plan builds no store and no reader of `settings.epic`, and its tests drive the port with EasyMock. An unset value takes its machine default (1, `true`, 0), and that default also reaches this plan through the port: `EpicSettingsStore` resolves it (PLAN-CL-86 deliverable 5 switches that store's compiled defaults to the table), and `EpicSettings` reads no default of its own (Standing Constraints, grilling pass 3, G-6); the bounds are those `EffectiveConfigKeys` declares (at least 1; 0 to 20); an out-of-bound value is refused, and no start state asks for any of them. `EpicSettingsActs` builds the operator's acts as header writes through `EpicHeader.withSettings` and `EpicHeaderStore.update(...)`: the toggle _Automatic: on/off_, a change of `overlap_max_files`, a change or a raise by one of `parallelization_scope`; each is refused on an ended epic by `PLAN-CL-07`'s `EpicActGuard`, answers the epic's new state, and yields the audit record and the `operator_action` event value that re-enters `epic.next-work`. The read-modify-write runs in one transaction on the epic lock (R14) through `EpicHeaderStore.update(...)`, the single owner of that method being `PLAN-CL-05` deliverable 4; this plan consumes it and adds no store method. Documentation inside this deliverable: guide section, ADR, Traceability rows.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The launchable set, the wait reasons and the overlap admission.** `EpicLaunchability` answers, per queue row, whether it is launchable: `staged`, every prerequisite in `terminal.shipped` (`merged` or `completed`), every such prerequisite's landing recorded and analysed, every re-cut that analysis caused applied, no claim section `unreadable`, not `held`; a row with no prerequisite edge to a plan whose landing is still to be analysed is not held by it. `EpicAdmission` admits launchable rows in `position` order (the member PLAN-CL-05 adds), breaking a tie of two rows that share a `position` (a crash window of PLAN-CL-10's row-by-row re-order) by `plan_id`; such a duplicate is tolerated and reported (PLAN-CL-05's `list()` names it), never refused; it admits while fewer than `parallelization_scope` rows are `running`, `pausing` or `paused`, and only while the row's declared surface shares at most `overlap_max_files` files with each running plan's declared surface and realized changes (the shared-file count of `PLAN-CL-07`); over the limit the row waits with the reason `overlap` naming that plan until that plan has ended, never started in parallel by the epic or by _next plan_. The wait reasons `dependency`, `lock`, `scope`, `overlap` and the `held` hold are derived on read, never stored; a row that starts to wait for an overlap yields the report value `epic.waits_overlap` once. The landing and claim-section facts are inputs (Claim Labels). Documentation: guide section, ADR, the decision of PM-WATCH-DISP-59 and the deletion of the watch items its tests cover.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **The decision of `epic.next-work`: on, off, next plan, restart.** `EpicNextWork` takes a pending operator request first, in the order received, then selects the first outcome that holds in the fixed order of Model Work § Epic Workflow (the closed outcome list from `reconciled` to `idle`), skipping `held` items. This plan builds the order, the closed list, `settings_changed`, `idle`, the start of rows and the guard that, while the epic's archive flag is set, it starts and serves nothing (the archive outcomes' predicates are `PLAN-CL-09`'s; the other outcomes' predicates are `PLAN-CL-10`, `PLAN-CL-11` and `PLAN-CL-12`'s and arrive as input facts). With `auto_start` on it starts every admitted row, with it off it starts nothing and reports each row that became launchable since its last run once (`epic.launchable`). _Next plan_ starts the next launchable row now under the same admission in both modes; with none launchable it answers why per row. With `parallelization_scope` full it starts the next row that is launchable apart from the scope, once, on the operator's confirmation: the scope stays unchanged, the extra plan counts toward it (so automatic mode starts nothing more until fewer rows than the scope run), the overlap limit, prerequisites, locks and `held` still apply, the start's audit record names the over-scope start, and no raise of the scope is offered (operator decision 2026-12-11, 4b). The specification's _Next plan_ (`model-work/08` § Epic Actions) and _Admission_ (§ Server-Started Plans) are corrected to that in this plan; the raise by one stays a separate settings act of deliverable 1, never offered by _next plan_. After a restart the mode and the rows are read back from the ledger and the wait reasons derived again; a row whose plan exists is no longer launchable, so no row starts twice. A start is server logic and takes no model slot (the decision of deliverable 2). Documentation: guide section, ADR on the closed outcome list and where each predicate lives.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
4. **The epic told, and the row follows the plan (operator acts).** `EpicPlanFollow` maps a plan's activity and an operator end onto the queue row (`pausing`, `paused`, back to `running` on start, `cancelled`, `abandoned` for a paused plan the operator abandoned; the outcome `released` changes no row) and appends, in the act's transaction under the epic lock, one server record of the kind `paused`, `started`, `cancelled`, `abandoned`, `revised` or `settings_changed` with the reason, the channel and the device to the epic's inbox through `PLAN-CL-06`'s `EpicInbox`, for a plan whose `origin.epic_id` names a live epic; a plan of a terminal epic (detached) appends nothing. A pausing or paused row counts toward `parallelization_scope`. This deliverable also owns the wiring: it adds the call of `EpicPlanFollow` inside the transactions of the plan acts that `PLAN-CL-14` (pause, start) and `PLAN-CL-16` (cancel, abandon, settings) have landed, with a test per act that the row moves and the inbox record is appended in that act's transaction. `EpicPlanFollow` is also called, for the kind `revised`, by PLAN-CL-77's apply transaction of a revision; that call is PLAN-CL-77's, which is ordered after this plan (the edge is PLAN-CL-77's), so this plan only makes `revised` callable and tests it directly (grilling pass 3, B-6, I11). Documentation: guide section and the Traceability rows of PM-WF-23, the first half of the watch item DISP-37, the package task closed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: a new epic takes the three values from the project, from the machine defaults when none is set, and a value over its bound is refused; the toggle, the limit and the scope are audited header writes that leave every other header member unchanged, are refused on an ended epic, and two acts in a row do not lose one another. Fails at `d9f4aa11` (no class exists), passes after.
- D2: a row launchable by each rule and refused by each negative (a prerequisite not shipped, a landing unanalysed, a re-cut pending, an `unreadable` section, `held`); a row over `overlap_max_files` waits `overlap` naming the running plan, is admitted once that plan has ended, in both modes and through _next plan_; the limit 0 makes any common file wait; two launchable rows sharing one `position` are admitted in `plan_id` order and the duplicate is reported, neither refused. Fails at `d9f4aa11`.
- D3: automatic on starts every admitted row up to the limit and no more, also after a restart, never twice; off starts nothing while every other outcome still selects, and each newly launchable row is reported once; _next plan_ with no launchable row answers per row; _next plan_ at a full scope, on the operator's confirmation, starts the next row once: the scope is unchanged, the extra plan counts toward it, the overlap limit and `held` still apply, the audit record names the over-scope start, and no raise is offered (decision 4b); the outcome order is pinned against the excerpt of Model Work § Epic Workflow; the epic with its archive flag set starts nothing.
- D4: each operator act of `PLAN-CL-14` and `PLAN-CL-16` calls `EpicPlanFollow`, appends its inbox record in the act's transaction and moves the row; a direct call for the kind `revised` appends its record (the caller is PLAN-CL-77's apply transaction); `released` moves none; a row `paused` still counts toward the scope; a detached plan appends nothing (matched control: an orchestrated plan does).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed), `verify -Pcoverage` and `verify` of `pm-workflow` (and of the module of the plan acts deliverable 4 wires) green; the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`.
- **Sonar:** the open-finding read at the head (open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the reconciliation of shipped and handed-back rows, the reaction on a finished plan, the overlap found while running (`PLAN-CL-12`); archive, cancel and through (`PLAN-CL-09`); decompose again and the recut (`PLAN-CL-10`); review (`PLAN-CL-11`); the plan acts themselves (`PLAN-CL-14`, `PLAN-CL-16`); the report writer (`PLAN-CL-20`); the reader and writer of the project's `settings.epic` (`PLAN-CL-59` deliverable 5, `EpicSettingsStore`, which implements this plan's port).
- **Owed outside:** the `PUT …/auto` and `PUT …/settings` routes, the epic resource and its actions, the report registrations and the unit text of `epic.pmwf` to `plan-marshall-mcp`; the pm-api contracts exist in `pm-mcp-clients` and are not changed here. The start transaction of an `epic_row` source (`source-epic-row`, `start.launch`, the row set `running` under the epic lock, `row_unknown`, `row_not_launchable`, `spec_unreadable`) belongs to the start packages of WS-10 (`PLAN-CL-59`, `PLAN-CL-60`); it re-uses `EpicLaunchability` and receives the row id from deliverable 3.
- **Operator decisions still owed (R07):** none. PM-WATCH-DISP-59 and the order of admission are settled (the operator decisions below); if `position` is not in the schema when this plan starts, it stops and reports.
- Orchestrator (2026-12-11, grilling pass): the header's read-modify-write is `PLAN-CL-05` deliverable 4's `EpicHeaderStore.update(...)`, consumed here; deliverable 4 owns the wiring of the `EpicPlanFollow` calls into the acts of `PLAN-CL-14` and `PLAN-CL-16`, so both are edges of this plan.
- Operator (2026-12-11, grilling pass 2, H20): `EpicSettings` reads `parallelization_scope`, `auto_start` and `overlap_max_files` through a port that `PLAN-CL-59` deliverable 5's `EpicSettingsStore` implements; `PLAN-CL-59` owns the store for all three members, and this plan builds no store for `settings.epic`. Port and EasyMock, no hard edge (G4): whichever of the two plans lands second adds the `implements` of the port to the store.
- Operator decision (2026-12-11, grilling G15): until `PLAN-CL-86` (the configuration model with its compiled-defaults table) lands, `EpicSettings` reads its defaults from their current owners; no default is invented here. (Revised by grilling pass 3, G-6: the defaults reach this plan through `PLAN-CL-59`'s `EpicSettingsStore` port, and `PLAN-CL-86` switches that store, not `EpicSettings`.)
- Orchestrator (2026-12-11, grilling pass 3, G-6, ~85 %): this plan reads its settings and their defaults only through the port that `PLAN-CL-59`'s `EpicSettingsStore` implements (H20); `PLAN-CL-86` deliverable 5 switches that store's compiled defaults to the table; no plan switches `EpicSettings` itself to the table.
- Orchestrator (2026-12-11, grilling pass 3, A-3, ~85 %): admission in `position` order breaks ties by `plan_id`; duplicate positions after a crash mid-re-order are tolerated and reported, never refused.
- Operator (2026-12-11, grilling pass 3, I11): `EpicPlanFollow` is also called by `PLAN-CL-77`'s apply transaction for the kind `revised`; `PLAN-CL-77` holds the edge and the call (B-6).
- Orchestrator (2026-12-11, grilling pass 3, B-11, ~90 %): deliverable 3's Done when states decision 4b: _next plan_ at a full scope, on confirmation, starts the next row once, scope unchanged, the extra plan counting toward it, overlap and `held` still applying, the audit naming the over-scope start, and no raise offered.
- **ADR rule:** the next free number in `pm-workflow/doc/adr/workflow-epic/` at outline time and again before finalize (R11); never assume one.
- No new hand-written double; no dependency or plugin; no `pom.xml` edit; format versions stay 1; pre-1.0, no shim.
- Where the project analyses its pull requests with Sonar: an open finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

- Operator decision (2026-12-11, open question 3, option A): the admission order is a stored `position`. PLAN-CL-05 adds `position` to `queue-row.schema.json` (a required integer, unique within the epic; a staged row is placed last), PLAN-CL-08 admits in `position` order, and an applied re-cut that re-orders rows (PLAN-CL-10 deliverable 4) rewrites it. The specification's _Staging Order_ sentence stays. The outline does not ask again.

- Operator decision (2026-12-11, open question 4): a start takes no model slot. The operator: the epic's slots (`parallelization_scope`) are load balancing and limit the overlaps between plans that have to be merged later; the number is obeyed as it stands, with no reasoning about the model. Admission therefore counts `parallelization_scope` (and the overlap limit) only; the model slots bound the tasks, never the start. This plan corrects `PM-WF-15` of the documentation repository ("within its `parallelization_scope` and the model slots" loses "and the model slots") in its own pull request there, and deletes PM-WATCH-DISP-59. The operator's rule that an additional plan must always be startable beyond the scope (open question 4b, option A): _Next plan_ with the scope full starts the next row once on confirmation, scope unchanged, overlap limit still obeyed (deliverable 3).

## Claim Labels

At HEAD `d9f4aa11` (origin/main; its one change since `820d9a5c` is the epic header record, #847).

- OBSERVED: `EpicHeader.withSettings(parallelizationScope, autoStart, overlapMaxFiles)` exists and copies every other member — `pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java:108`.
- OBSERVED: `EpicHeaderStore.replace` reads the stored header and writes the given one in one transaction on the epic lock, without a revision or a function; two read-modify-writes can therefore lose an update — `EpicHeaderStore.java:104-118`. `PLAN-CL-05` deliverable 4 adds `update(...)` for this; this plan consumes it.
- OBSERVED: the project keys exist with their domains: `local-config.epic.auto_start` (bool), `overlap_max_files` (0 to 20), `parallelization_scope` (at least 1) — `pm-core/src/main/java/de/planmarshall/core/config/EffectiveConfigKeys.java:161-164`; the schema defaults are `true`, 0, 1 — `pm-core/src/main/resources/de/planmarshall/core/config/local-config.schema.json:134-143`.
- OBSERVED (from `PLAN-CL-59`'s claim labels): no class reads or writes `settings.epic` of `local-config.json`; `PLAN-CL-59` deliverable 5 adds `EpicSettingsStore` in `pm-core` `core.store`.
- OBSERVED: `regrounded_at_sha`, `reground_verdict`, the report kind `epic.overlap_found` and the message kind `overlap_found` are absent from the schemas, asserted by a test — `RemovedSchemaMembersTest.java:245-320`.
- OBSERVED: the inbox kinds `paused`, `started`, `cancelled`, `abandoned`, `revised`, `settings_changed` are declared in `message-event.schema.json`; the report kinds `epic.launchable`, `epic.waits_overlap`, `epic.through` exist in `report-event.schema.json` as schema only, no Java type of the catalogue exists.
- OBSERVED: the queue row has the member `held {reason, at}` and no member `position`; its `ordinal` is display-only — `queue-row.schema.json` (`required` list); the specification still orders admission by `position` — `doc/specification/store-schemas/04-epic-and-change-ledger.adoc` § Queue Row, _Staging Order_.
- OBSERVED: no class of `pm-core` or `pm-workflow` holds the landing record, the landing analysis state or the claim-section parse state of a row: `landing-record.schema.json` references a `landing-envelope.json` that no resource holds, and `landings.jsonl` and `spec.md` are left out of `epic-ledger-records` (`doc/plans/epic-ledger-records.adoc:19`).
- HYPOTHESIS: the launchable facts (landing recorded and analysed, re-cut applied, claim-section state) are inputs of a small value type the caller fills, and the producers (the landing store, `PLAN-CL-10`'s claim-section parser) arrive later — settle at the outline; if the input proves unusable, stop and report the missing owner.
- HYPOTHESIS: the wait reason `lock` is a fact the caller supplies (a cross-plan lock the row would take) — confirm/refute at `doc/specification/model-work/08-epic-coordination.adoc` § Server-Started Plans, _Admission_ (verify-at-outline); the spec names the reason and defines no primitive.
- HYPOTHESIS: a plan's realized changes arrive as a set of paths (the references' `realized_files`) — confirm/refute at `pm-core/src/main/resources/de/planmarshall/core/store/references.schema.json` and `PlanFacts` (verify-at-outline).
- Verify-first clause: before D2 read `PLAN-CL-05`'s landed status partition and ordering member, and `PLAN-CL-06`'s `EpicInbox`; a refutation loops back to re-scope.

## Expected Surface

Declared by file; new files marked.

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/EpicSettingsSource.java` (new; the port `PLAN-CL-59`'s `EpicSettingsStore` implements)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicSettings.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicSettingsActs.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicLaunchability.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAdmission.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicNextWork.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicPlanFollow.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicSettingsActsTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicAdmissionTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicNextWorkTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicPlanFollowTest.java` (new)
- HYPOTHESIS: the classes of the plan acts of `PLAN-CL-14` (pause, start) and `PLAN-CL-16` (cancel, abandon, settings) and their tests (the call of `EpicPlanFollow`; names as those plans landed them, verify-at-outline)
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-epic/NNN-the-closed-outcome-list-of-next-work.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/implementation-watch/model-work.adoc`
- OBSERVED: `doc/plans/epic-auto.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): the queue and inbox stores (`PLAN-CL-05`, `PLAN-CL-06`), `EpicHeader` and `EpicHeaderStore` (`PLAN-CL-05`), `EpicSettingsStore` (`PLAN-CL-59`; only the `implements` clause, if this plan lands second), the schema files, `doc/plans/epic-resource-and-release.adoc` and `doc/plans/plan-and-epic-control.adoc` (their tasks close with `PLAN-CL-09`/`PLAN-CL-13` and the WS-04 plans).

## Dependencies and Sequencing

- Depends on: PLAN-CL-05, PLAN-CL-06, PLAN-CL-07, PLAN-CL-14, PLAN-CL-16
- Waits outside this epic: none.
- Sequencing note (orchestrator, 2026-12-10): the landing store is PLAN-CL-81 deliverable 2; read it through its port until that plan lands.
- Overlaps with: `PLAN-CL-09`, `PLAN-CL-10`, `PLAN-CL-11`, `PLAN-CL-12` extend `EpicNextWork` with their predicates and share the guide, the specification part and `doc/implementation-watch/model-work.adoc`; `PLAN-CL-09` and `PLAN-CL-12` run after this plan, `PLAN-CL-10` and `PLAN-CL-11` may run beside it. The header store method is `PLAN-CL-05`'s; neither this plan nor `PLAN-CL-10` adds one.
- Call sites of deliverable 4: the plan acts of `PLAN-CL-14` (pause, start) and `PLAN-CL-16` (cancel, abandon, settings) are landed first (both are edges of this plan); deliverable 4 adds the call of `EpicPlanFollow` into their transactions.
- Adjacent to: `PLAN-CL-77` (its apply transaction calls `EpicPlanFollow` for `revised`; `PLAN-CL-77` is ordered after this plan and holds the edge), `PLAN-CL-86` (deliverable 5 switches `EpicSettingsStore`'s defaults, not this plan's classes), `PLAN-CL-20` (the report writer; this plan yields report values only), `PLAN-CL-59`/`PLAN-CL-60` (the start of an `epic_row` source) and `PLAN-CL-59` deliverable 5 (`EpicSettingsStore` implements this plan's settings port; no edge, H20).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-08-epic-next-work-and-toggle.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
