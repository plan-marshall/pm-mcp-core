# PLAN-CL-17: Holds and their acts, without the hold `overdue`

epic: pm-mcp-core-closure
workstream: WS-04-plan-control-and-holds
lane: runbook
package: plan-and-epic-control (Task 5, without `overdue`; Task 6 and the close of the package if this plan lands last of `PLAN-CL-08`, `-14`, `-16`, `-17`, `-19`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R14, R16, R19, R20. (R10: every claim is proved by a test that fails first; R12: the audit record of an act and the announcement of a release are the records this plan needs; R14: an act that changes a store does so in one transaction; R16: the hold record and its acts live in `pm-runtime` `runtime.start`.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-start.adoc` and `pm-core/doc/developer/core-spi.adoc` (the step port of deliverable 2); ADR directory `pm-runtime/doc/adr/runtime-start/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A hold is what holds a plan, an epic or a landing without a decision: a record derived on read from the scope's records and shown by both clients with the acts that resolve it. Today only the hold `stalled` exists, as `StalledHold`, with no act. This plan builds the one hold record with its closed list of kinds (`stalled`, `overdue`, `condition`, `integrity_hold`, `held`, `landing_failed`), the acts of `stalled` and `integrity_hold`, and the one act surface every hold shares: validation, audit with channel and device, the answer with the hold as it stands, the scope's cancel, and the report `plan.hold_released` when a hold clears by itself. The kind `overdue` is declared here with its causes (`no_change`, `long_running`); its derivation, record `plan_overdue` and acts are `PLAN-CL-19`'s. The holds reach the `needs_operator` summary through `PLAN-CL-24`, which implements `NeedsOperatorSource` for this plan's kinds; this plan makes no call of it. No hold carries an operator command as relay text. No route and no client view is built.

## Provenance

- `PLAN-V2-21 D7` (holds and their acts), without `overdue`: deliverables 1 to 4. The `overdue` kind is declared in the closed list with its causes `no_change` and `long_running` (deliverable 1); its derivation and acts are built by `PLAN-CL-19`.
- Package task 5 of `plan-and-epic-control`: the hold record, its acts and no operator relay are this plan's; the engine side of the hold `overdue` and its record `plan_overdue` is `PLAN-CL-19`. Task 6 (operator acts over the local API, never workflow states) and the close of the package go to whichever of `PLAN-CL-08`, `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-17` and `PLAN-CL-19` lands last (grilling pass 4, C-5): deliverable 4.
- The metrics `wait` row of the reason `integrity_hold` (one of the 13 wait reasons of `metrics.schema.json`; grilling pass 4, D-7): deliverable 3.
- `PLAN-V2-21 D3`'s integrity abort (a cancel of a plan held by an integrity hold ends `aborted`): classified by `PLAN-CL-16`; this plan offers the cancel as the hold's act.
- Carried item, `held` and `landing_failed`: their sources arrive with other plans of this epic — an epic's held items with `PLAN-CL-08` and `PLAN-CL-12`, a failed short landing with `PLAN-CL-82` deliverable 2 and a failed epic landing with `PLAN-CL-84` deliverable 4 (the producers of `landing_failed`); this plan declares the kinds and their offered acts and derives them where a record exists at its outline, and the rest is owed in-epic (listed below).
- Owed outside: the endpoints of every act (`POST .../actions/<act>`), the verbs, the rendering and the dialogues of the `condition` acts (enter a credential, grant an access, raise a budget, commit or restore a file): `plan-marshall-mcp` and `pm-mcp-clients`.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The hold record and its closed kinds (tests first, R10).** (a) Verify first: read `StalledScopeDetector.StalledHold`, `Awaited`, `CorrelationIds`, `AuditEvent.planStalled` and the Holds and Their Acts section. (b) One hold record (`hold_id`, `kind`, `cause` of a closed list per kind with its facts, `since`, what was tried, `awaited`, the scope's position `state`, `call_path`, `instance_version`, the correlation ids that apply) with the closed list of all six kinds declared here, `overdue` included with its causes `no_change` and `long_running` (`PLAN-CL-19` derives it and adds no kind); `StalledHold` becomes a hold of kind `stalled` without losing a member it has today; the record carries no `operator_command` and no relay text, and an `integrity_hold` lists every cause it carries. The causes of `landing_failed` are the union of the causes its two producers give: `PLAN-CL-84` deliverable 4 (an epic landing: `ejected`, `closed`, `timed_out`, `cancelled`) and `PLAN-CL-82` deliverable 2 (a short landing: `ejected`, `closed`, `timed_out`, a refused merge, a refused push); the outline reads both at the head of `main` and takes the list of a producer not yet landed from its spec, naming each cause once. This plan makes no call of `NeedsOperatorSource`: `PLAN-CL-24` implements the source for the kinds `held`, `stalled`, `integrity_hold`, `condition` and `landing_failed` over this record. (c) Tests that fail at the head: each kind builds with its causes and refuses a cause of another kind (`overdue` with `no_change` and `long_running`), a hold of every kind serialises with no `operator_command` member, the stalled hold keeps its position and ids, and the matched control of a paused plan carrying no hold (a pause is no hold).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The acts of the hold `stalled` (tests first, R10).** `retry_now` runs the scope's next server step at once, through a port in `pm-core` `core.spi` that steps a scope now (name at outline; `pm-runtime` may not depend on the engine, so the assembly adapts the engine's step to it and that wiring is owed to `plan-marshall-mcp`; this plan changes no `pm-workflow` code; EasyMock in the tests); `recycle_worker` ends the worker of the stalled task and offers the task again within its re-offer budget, through the supervisor's end path with a cause for the operator's act (`RecycleCause` names none today). An act on a scope that is no longer stalled is answered `released`, never run. Tests that fail at the head: each act runs once and answers with the hold as it then stands, the re-offer budget is not exceeded by `recycle_worker`, and a stale act changes nothing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The acts of the hold `integrity_hold` (tests first, R10, R14).** For a tampered store or enrolment file the act `accept-edit` shows the file with its recorded and current size and digest and accepts it as it is (through `ScopeIntegrity.rebaseline`), offering no diff and no restore; for `git_metadata_changed` the act `rebaseline` shows each changed part (the file with its recorded and current digest, a hook also its mode and content), is confirmed first, is refused `rebaseline_stale` when the metadata differs from what was shown, and takes the metadata as the project's baseline, which clears that cause on every plan of the project. An act clears only its own cause; the hold is released when no cause remains. The time the scope was held is one metrics `wait` row of the reason `integrity_hold` (`metrics.schema.json` `waitRow`), from the condition's `raised_at` to the release, written in the transaction of the release through the wait-slice writer (`PLAN-CL-23` deliverable 5's seam over `PLAN-CL-26`'s typed `wait` row), reached through a port in `pm-core` `core.spi` that this plan declares with that seam's name and shape if it has not landed (EasyMock in tests; no edge, G4; the wiring is the assembly's). Tests that fail at the head: each act per cause, `rebaseline_stale`, the unconfirmed act refused, the other causes surviving, the release once the last cause is gone with its one `integrity_hold` wait row, and the matched control of an act that leaves a cause standing writing no row.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The act surface every hold shares, and the statements (tests first, R10).** An act is validated like every operator act, audited with its channel and device, and answered with the hold as it stands then, `released` or still held with its cause; every hold of a plan or an epic also offers the scope's cancel (for a plan through the plan half of `PLAN-CL-15`'s end port `ScopeEnd`, which `PLAN-CL-16` implements, with the outcome mapped by the act: a plan under `integrity_hold` ends `aborted` (the integrity abort), a paused plan `abandoned`, every other plan `cancelled`; for an epic's `integrity_hold` the cancel names `PLAN-CL-09`'s direct entry into `epic.aborted`, which commits nothing from the tampered ledger and is reached through `PLAN-CL-15`'s epic end port); the kinds `condition`, `held` and `landing_failed` offer the acts the specification names (`condition`: the acts its reason names; `held`: `retry` and the item's own acts; `landing_failed`: `retry` and, for the removal of moved documents and the setup's changes, `give_up`), and each runs where its seam exists at the outline and is otherwise listed as owed. A hold that clears by itself (a stall resolved, a provider back) ends its record without an act and hands the report `plan.hold_released` to the port the stalled detector already uses. The developer guide, one ADR per design decision, the `doc/Traceability.adoc` lines of `PM-WF-23` and the removal of the covered part of Task 5 from `doc/plans/plan-and-epic-control.adoc` are written with their code. **The last lander's close (C-5):** when the pull request is prepared (after `main` is merged in), if `PLAN-CL-08`, `PLAN-CL-14`, `PLAN-CL-16` and `PLAN-CL-19` have all landed, this plan also builds Task 6 of `plan-and-epic-control` (State Catalogue § Operator Flows That Are Not Workflow Units): a test that no act of the package is a workflow state (no step name the section maps, `plan.actions` to `plan.inform-epic`, is a state of a unit, and each act answers synchronously with the resource as it stands); the routes stay owed to `plan-marshall-mcp`. It then closes the package: the row of `plan-and-epic-control` in `doc/plans/README.adoc` is set to `done` without a link, the package is dropped from every dependency column that names it, and `doc/plans/plan-and-epic-control.adoc` is deleted. Otherwise it leaves Task 6 and the close to the last of them and says so in the landing message. Tests that fail at the head: each hold kind offers its acts and the cancel, the plan cancel's outcome per hold and activity (`aborted`, `abandoned`, `cancelled`) handed to the `ScopeEnd` port, an act is audited with channel and device, a self-cleared hold writes one release report, and no hold representation carries an operator command.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the six kinds and their causes, `overdue` with `no_change` and `long_running` included, shown by tests that fail at `d9f4aa11` (only `StalledHold` exists there); no call of `NeedsOperatorSource` is made. The absence of `operator_command` holds at `d9f4aa11` (no symbol in `pm-*/src`) and is kept by a test, preserved and not new.
- D2 and D3: each act per kind and cause with its refusals, shown by tests that fail at `d9f4aa11`; `retry_now` reaches the step port and the release of an `integrity_hold` writes its one `integrity_hold` wait row through the wait-slice port, each shown with EasyMock.
- D4: the shared act surface, the plan cancel's outcome mapping and the self-release report, shown by tests that fail at `d9f4aa11`; the report name `plan.hold_released` and its announcement by the stalled detector hold at `d9f4aa11` (`StalledScopeDetector.java:64`) and are kept. If this plan landed last of `PLAN-CL-08`, `-14`, `-16`, `-17`, `-19`: the Task 6 test passes, the row of `plan-and-epic-control` reads `done` with no link and the package file is deleted; otherwise the landing message names the plans still to land.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the endpoints, the dialogues, the assembly's adapters of the step port and the wait-slice port, and every act whose seam is not built (`held`, `landing_failed`, a `condition` dialogue) are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the derivation of the hold `overdue`, its record `plan_overdue` and its acts (`PLAN-CL-19`; the kind and its causes are declared here), the `needs_operator` source of the holds (`PLAN-CL-24`), the CI-wait record (`PLAN-CL-18`), pause and start (`PLAN-CL-14`), the ends (`PLAN-CL-16`), the derivation of an epic's held items (`PLAN-CL-08`, `PLAN-CL-12`) and of a failed landing (`PLAN-CL-82` deliverable 2 for a short landing, `PLAN-CL-84` deliverable 4 for an epic landing), and the clients' rendering.
- Owed outside: the endpoints, verbs, dialogues and rendering: `plan-marshall-mcp` and `pm-mcp-clients`; the assembly's adapter of the step port (deliverable 2) over the engine and its wiring of the wait-slice port (deliverable 3): `plan-marshall-mcp`; the routes of Task 6's acts: `plan-marshall-mcp`.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass): the producers of `landing_failed` are `PLAN-CL-82` deliverable 2 (short landings) and `PLAN-CL-84` deliverable 4 (epic landing), not `PLAN-CL-08`, `PLAN-CL-09` or `PLAN-CL-13`.
- Orchestrator (2026-12-11, grilling pass 2): the cancel an epic's `integrity_hold` offers (deliverable 4) names `PLAN-CL-09`'s direct entry into `epic.aborted`, reached through `PLAN-CL-15`'s epic end port; the act calls the port (EasyMock in tests), with no edge to `PLAN-CL-09` (G4).
- Orchestrator (2026-12-11, grilling pass 3, C-5, ~75 %): deliverable 1 declares all six hold kinds, `overdue` included with its causes `no_change` and `long_running`; `PLAN-CL-19` derives the hold and adds no kind.
- Orchestrator (2026-12-11, grilling pass 3, C-6/D-5, ~70 %): this plan makes no `NeedsOperatorSource` call; `PLAN-CL-24` implements the source for this plan's hold kinds (`held`, `stalled`, `integrity_hold`, `condition`, `landing_failed`) in `HoldNeedsOperator` (`pm-runtime` `runtime.start`, beside the hold record).
- Orchestrator (2026-12-11, grilling pass 4, C-4, ~80 %): `retry_now` steps the scope through a new `core.spi` port that the assembly adapts to the engine (wiring owed); a plan's cancel goes through the plan half of `PLAN-CL-15`'s `ScopeEnd` (implemented by `PLAN-CL-16`) with the outcome `aborted` under an integrity hold, `abandoned` for a paused plan and `cancelled` otherwise.
- Orchestrator (2026-12-11, grilling pass 4, C-5, ~70 %): Task 6 of `plan-and-epic-control` (a test that no act is a workflow state; routes owed) and the close of the package belong to whichever of `PLAN-CL-08`, `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-17` and `PLAN-CL-19` lands last; deliverable 4 carries the clause.
- Orchestrator (2026-12-11, grilling pass 4, C-17, ~85 %): R16 applies (the hold record and its acts are `pm-runtime` code).
- Orchestrator (2026-12-11, grilling pass 4, D-7, ~70 %): this plan owns the metrics `wait` row of the reason `integrity_hold` (deliverable 3), written through the wait-slice writer of `PLAN-CL-23` deliverable 5 over a `core.spi` port, with no edge.
- Orchestrator (2026-12-11, grilling pass 4, G-9a, ~70 %): the causes of `landing_failed` are the union of those `PLAN-CL-84` deliverable 4 and `PLAN-CL-82` deliverable 2 produce.
- ADR rule: the next free number of the ADR directory at outline time (R11); never assume a number.
- The hold is derived on read and never stored as workflow state; the route of the scope is not changed by a hold; a hold appears in no model-facing representation.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `StalledHold` carries the position and the shared `Awaited` and `CorrelationIds` shapes (`StalledScopeDetector.java:194-196`); it has no act and no kind list.
- OBSERVED: `StalledScopeDetector.HOLD_RELEASED = "plan.hold_released"` (`:64`) and the periodic sweep announce it for a stalled scope.
- OBSERVED: `ScopeIntegrity.verify` and `ScopeIntegrity.rebaseline` exist (`ScopeIntegrity.java:141`, `:224`); no class names `rebaseline_stale` or the act `accept-edit` for a plan or an epic (the word appears for a pending entry and an enrolment).
- OBSERVED: `RecycleCause` has five causes (`idle`, `token_budget`, `tasks_per_generation`, `configuration_changed`, `idle_yield`) and none for an operator act (`RecycleCause.java:22-37`).
- OBSERVED: `GitMetadataBaselineStore` reads and writes the baseline (`:195`, `:208`); the cause `git_metadata_changed` is a constant of `SubprocessJobRunner` (`:195`); no hold names it.
- OBSERVED: no symbol `operator_command` exists in `pm-*/src`.
- HYPOTHESIS: the integrity kinds of `WorkflowStatus` (`store_tampered`, `enrolment_tampered`, `WorkflowStatus.java:128`) are the causes of the hold `integrity_hold` together with `git_metadata_changed`; verify first (deliverable 3).
- HYPOTHESIS: `held` and `landing_failed` have no record to derive from at the outline; verify at the head.
- OBSERVED (`origin/main` `5e1cef34`): `metrics.schema.json` lists `integrity_hold` among the 13 wait reasons; no code writes a `wait` row of it.

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/start/Hold.java` (new, name at outline)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldKind.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldActs.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/Awaited.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/CorrelationIds.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/package-info.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/RecycleCause.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerRecycling.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldActsTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorRecordsTest.java`
- `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/ScopeStepNow.java` (new, name at outline; the port `retry_now` steps the scope through)
- HYPOTHESIS: the wait-slice writer port in `pm-core` `core.spi` (`PLAN-CL-23` deliverable 5's seam; declared here only if that plan has not landed it, with its name and shape)
- `pm-core/doc/developer/core-spi.adoc`
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-runtime/doc/adr/runtime-start/NNN-one-hold-record-and-one-act-surface.adoc` (new; number at outline, R11)
- `doc/plans/plan-and-epic-control.adoc` (the covered part of Task 5 removed; deleted with the close if this plan lands last, C-5)
- `doc/plans/README.adoc` [the row of `plan-and-epic-control` and the dependency columns naming it; only if this plan lands last, C-5]
- The Task 6 test that no act of the package is a workflow state (new, module and name at outline; only if this plan lands last, C-5)
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/spi/ScopeEnd.java` (`PLAN-CL-15`'s port, name at its outline), `pm-core/src/main/resources/de/planmarshall/core/store/metrics.schema.json`, `pm-core/src/main/java/de/planmarshall/core/store/ScopeIntegrity.java`, `pm-core/src/main/java/de/planmarshall/core/store/GitMetadataBaselineStore.java`, `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-14, PLAN-CL-16
- Waits outside this epic: none.
- Overlaps: `StalledScopeDetector` and `AuditEvent` are shared with `PLAN-CL-14` (the paused flag) and `PLAN-CL-19`; this plan lands first because `PLAN-CL-19` derives the `overdue` hold over the kind declared here (`PLAN-CL-19` relies on it). `doc/plans/plan-and-epic-control.adoc` and `doc/Traceability.adoc` are shared with the other plans of the workstream, and `doc/plans/README.adoc` with the last lander of `PLAN-CL-08`, `-14`, `-16`, `-17`, `-19` (C-5). The wait-slice port is `PLAN-CL-23` deliverable 5's seam (declared here only if absent; no edge); `PLAN-CL-26` owns the typed `wait` row it writes. `core-spi.adoc` is shared with `PLAN-CL-14` and `PLAN-CL-15`.
- `PLAN-CL-19`, `PLAN-CL-24` and the client's hold views read the record this plan defines; `PLAN-CL-24` implements `NeedsOperatorSource` for its kinds (this plan makes no call of it).
- The epic cancel of an `integrity_hold` is `PLAN-CL-09`'s direct entry into `epic.aborted`, reached through `PLAN-CL-15`'s epic end port (`PLAN-CL-15` precedes this plan through `PLAN-CL-16`); no edge to `PLAN-CL-09`. A plan's cancel reaches the plan half of the same port, which `PLAN-CL-16` (a dependency) implements.
- The causes of `landing_failed` come from `PLAN-CL-84` deliverable 4 and `PLAN-CL-82` deliverable 2 (read from their specs where not landed; no edge).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-17-plan-holds.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
