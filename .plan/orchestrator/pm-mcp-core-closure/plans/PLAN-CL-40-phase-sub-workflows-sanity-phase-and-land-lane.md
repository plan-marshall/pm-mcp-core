# PLAN-CL-40: The seventh phase, the land lane, the planning records in the phases and the simplify step

epic: pm-mcp-core-closure
workstream: WS-07-planning-phases-lanes-replanning
lane: runbook
package: phase-sub-workflows (Tasks 1, 2, 4, 5 and 9)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: the format versions stay 1, the schema enums gain one value; R14: `core.store` changes; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-ast.adoc`, `workflow-plan.adoc`, `workflow-verify.adoc` and `workflow-finalize.adoc`, `pm-core/doc/developer/core-store.adoc` and `core-findings.adoc`; ADR directories `pm-workflow/doc/adr/workflow-ast/`, `workflow-plan/`, `workflow-verify/` and `pm-core/doc/adr/core-store/` (next free number of each at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A plan runs as a workflow of seven phases; the engine and every store know six. This plan adds the seventh phase `sanity-check` with its phase value everywhere a store admits a phase, builds what is still missing of the lanes and the land lane's `land.*` sub-workflow, builds the two missing rules of the outline record (the plan's `change_type` derived by the server, and the refusal of a read-only deliverable that declares a mutating intent), and closes the simplify step's roster wiring. It builds no Q-Gate, no build scope and no default unit text.

## Provenance

- `phase-sub-workflows` Task 1 (the default units as phase sub-workflows): its `Phase` and store part is deliverable 1, its lane and call-depth part is deliverable 2; the unit files `plan.pmwf` and the seven phase units are owed outside.
- Task 2 (the land lane's `land.*` sub-workflow within `execute`): deliverable 2.
- Task 4 (the intent record in the phases) and Task 5 (the outline record and its validation): deliverable 3, as far as they are open at `820d9a5c`.
- Task 9 (the simplify step): deliverable 4.
- Tasks 3 and 6 (the plan's history, the builder check): done at `820d9a5c`, not carried. Tasks 7 and 8: `PLAN-CL-44`. Task 10: obsolete (contradicted by `self-review-submission-shape`), marked by `PLAN-CL-01`.
- Owed outside: `plan.pmwf`, the seven phase units, `phase-sanity-check.pmwf` and the default `land.*` unit text and their drift test: `plan-marshall-mcp` / `default-units-and-drift-tests`; the lane entries' unit text and the diagram of the drill-down: `plan-marshall-mcp` and `pm-mcp-clients`.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **`sanity-check` is a phase of the engine and of every store that admits a phase (tests first, R10).** (a) Verify first: read `Phase`, `MetricsRow.Phase`, `FindingPhase`, the four schemas that enumerate a phase value (`status`, `metrics`, `finding-record` and `references` under `pm-core/src/main/resources/de/planmarshall/core/`) and the keys `workflow.plan.phase-*` of `config-workflow.schema.json` and `EffectiveConfigKeys` and the specification table `store-schemas/03-findings-and-review-records.adoc` § Phases as Sub-Workflows (the value is `phase-sanity-check`, between `phase-5-execute` and `phase-6-finalize`). (b) `Phase` gains `SANITY_CHECK` with the unit `phase-sanity-check`, and so do `MetricsRow.Phase`, `FindingPhase` (admitted: the sanity check reports its items as findings, the delegated decision of 2026-12-10, Standing Constraints) and the schemas that admit a phase (the config key `workflow.plan.phase-sanity-check` is added only if the specification names it); the call state `phases.sanity-check` and the lane choice (a `land` plan and a local-only plan call it too) are part of `Phase.ofCallState`. A `Phase` value the code does not know is refused. The shipped schemas gain only the one enum value; this is the one deliberate change of shipped `.schema.json` files, each with its parity test. (c) The tests: the seven phases in order with `sanity-check` between `execute` and `finalize`; each store round-trips a record with the new value and refuses an unknown one; a state of `phase-sanity-check` reports its phase to the engine — each fails at `820d9a5c` (the value is refused everywhere).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The lanes as a choice of phases and the land lane's `land.*` sub-workflow (tests first, R10).** (a) Verify first: read `LaneEntryIds`, `InstancePruner`, `CompositionRules` and its shipped rule file, `PlanInstanceHeader.Lane`, `PruneReason.LAND_LANE`, `CallGraphExpansion` (the phase of a called sub-workflow), `ExecuteInvariants` (`land.*`) and the fixtures under `pm-workflow/src/test/resources/unit-fixtures/defaults`; say in the note which of these the specification's Plan Unit Phases and Land Lane sections already hold at `820d9a5c`: the lane entries `refine.analyze`, `outline.light` and `outline.light-gate` exist (`LaneEntryIds`), so the gap is named, not assumed. (b) Build what the note names as missing, within these four points: a lane is the plan unit's choice of phases (light and deep call all seven, `land` calls no refine, outline or plan and calls `land.*` inside `execute`, `adopt` calls `init` then `finalize`), each with its called and its pruned phases; a sub-workflow called within a phase reports the enclosing phase; the call depth at and beyond the limit is refused statically and at run time; the land lane's shipped composition rule binds every remediation call with `actions: [retry]` (this plan owns that binding; `PLAN-CL-41` tests only the land plan's exhaustion, Orchestrator (2026-12-11, grilling pass)), prunes task allocation with `land_lane` and `simplify`, runs `security-audit` findings-only and binds the sanity-check unit with `fix_budget=0`. (c) The tests, over fixture copies of the units: one test per lane with its called and pruned phases; a call path at and beyond the depth limit; the land lane's bindings; each fails at `820d9a5c` or is reported as held.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The planning records in the phases: the server-derived `change_type` and the read-only refusal (tests first, R10, R14).** (a) Verify first: read `IntentRecord`, `IntentAcceptance`, `IntentStore`, `ClarifiedRequestRenderer`, `OutlineRecord`, `OutlineCodec`, `OutlineValidator`, `ChangeType` and the specification (`phase-workflows/03-q-gate-and-execute.adoc#change-type-derivation`, `02-planning-lanes-phases-3-4.adoc#outline-validation-gate`); the record parts of Tasks 4 and 5 (the intent record, its true deciders and seeded claims, `history[]`, the outline codec that refuses `scope_estimate` and `added_dependencies`) hold at `820d9a5c` and are kept; say in the note whether any submission-level gap of Task 4 remains. (b) The plan's `change_type` is derived by one pure function when an outline is accepted and again whenever an accepted revision changes the deliverables: the first mutating type of the deliverables in the priority order (`feature`, `enhancement`, `bug_fix`, `tech_debt`), and only when every deliverable is read-only `analysis` if one is `analysis`, else `verification`; the function returns the content of the `outline.change-type` decision record, and the append is made through a port this plan declares for the writer of `PLAN-CL-32` (EasyMock in the tests; edge policy G4). `OutlineValidator` refuses a deliverable of type `verification` or `analysis` that carries `write-new`, `write-replace` or `delete` with the reason `change_type_scope_disagreement`. (c) The tests: the derivation for one deliverable of each type and for mixed sets in the priority order; all-read-only sets; a re-derivation after a revision; the `outline.change-type` record appended to the plan's decision log in the accepting transaction; the refusal per mutating intent with the matched control of a `read` entry; each fails at `820d9a5c` (neither the function nor the reason exists).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The simplify step's roster wiring and its fixture-plan test (tests first, R10) and the statements.** (a) Verify first: read `SimplifyStep` (descriptor, review task, `recordProposals`, `apply`), `FinalizeStepDescriptor`, `FinalizePipelineValidator`, `SimplifyStepTest`, `CompositionRules` and the specification row `simplify` of `04-finalize-step-bands.adoc`; the descriptor, the clone-candidate facts and the apply of the accepted subset hold at `820d9a5c` and are kept. (b) What the note finds missing of the states, the roster entry and the model tasks of `finalize.simplify` and `finalize.simplify-apply` is built: the step is in the finalize roster at order 5 and pruned for a `land` plan, the review task carries no write tool and never takes the writer slot, and the apply task's change routes through `finalize.settle-commit`. (c) The tests: the step on a fixture plan end to end (candidates, proposals, accepted subset, settle), and in a `land` plan pruned with its reason. (d) The statements of the four deliverables, written with their code: the developer guides, one ADR per design decision (the phase value, the derivation's home), `doc/Traceability.adoc` rows of `PM-WF-16` and `PM-IMPL-5`, the removal of Tasks 1, 2, 4, 5 and 9 from `doc/plans/phase-sub-workflows.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1: the seventh phase round-trips through every store that admits a phase and an unknown value is refused, each shown by a test that fails at `820d9a5c` with a failing run id.
- D2: each lane's called and pruned phases and the land lane's bindings are shown per lane; a row the code already holds at `820d9a5c` (the lane entries, `land_lane`) is reported as held, not as new.
- D3: the derivation and the refusal fail at `820d9a5c` and hold after; the record parts of Tasks 4 and 5 hold at `820d9a5c` and stay green.
- D4: the fixture plan runs the step end to end; the rest of the step holds at `820d9a5c`.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the unit text is listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the Q-Gate bypass, the `realized` composition, the build scope and the second `derive-verification` call (`PLAN-CL-44`); the finalize pipeline and the sanity-check phase's steps (`PLAN-CL-54`, `PLAN-CL-57`); the router (`PLAN-CL-42`); re-planning (`PLAN-CL-43`).
- Owed outside: see Provenance. The route that receives `submit:refine` and `submit:outline`: `plan-marshall-mcp`.
- Operator decisions still owed (R07): none.
- **The land lane's `actions=[retry]` binding is this plan's** (deliverable 2; Orchestrator (2026-12-11, grilling pass)); `PLAN-CL-41` D4 tests only the land plan's exhaustion over it.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. The shipped `.schema.json` files stay byte-stable except the one enum value of Deliverable 1. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): `FindingPhase` admits the sanity-check phase, because the sanity check reports its items as findings (~70 %).
- Orchestrator (2026-12-11, grilling pass 4, E-23, ~80 %): the overlap on `OutlineValidator` is with `PLAN-CL-87` (the dry-run), not `PLAN-CL-44`, which does not touch it; `SchemaRegistry` is not this plan's surface and leaves the overlap line.
- Orchestrator (2026-12-11, grilling pass 4, E-4, ~80 %): `PLAN-CL-87` builds on this plan (the phase enum of `references.schema.json` and `OutlineValidator`); this plan gates it.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: `Phase` has six values `INIT`..`FINALIZE` (`Phase.java:35-50`); `MetricsRow.Phase` (`MetricsRow.java:122`) and `FindingPhase` (`FindingPhase.java:21`) have none for the sanity check; `status.schema.json:63` lists six plan phases; no `sanity-check` or `phase-sanity-check` string exists in `pm-*/src`.
- OBSERVED: the specification fixes seven phases and the value `phase-sanity-check` (`store-schemas/03-findings-and-review-records.adoc:17,37`).
- OBSERVED: the lane entries exist (`LaneEntryIds.java:32`), `PruneReason.LAND_LANE` (`PruneReason.java:30`), `PlanInstanceHeader.Lane.LAND` (`:112`) and `land.*` invariants (`ExecuteInvariants.java:55-73`); `LandingStepComposition` composes the landing axis only.
- OBSERVED: no derivation of the plan's `change_type` exists: `ChangeType.priorityOrder` is read only by `ChangeTypeTest`; the string `change_type_scope_disagreement` occurs nowhere in `pm-*/src`; `OutlineValidator` checks only the affected-file grammar, `satisfies` coverage and the unchanged-guard order.
- OBSERVED: `IntentAcceptance` seeds the epic's required claims (`:266-273`), `OutlineCodec` refuses `scope_estimate` and `added_dependencies` (`OutlineCodec.java:64`), `PlanHistory` exists; the simplify step's descriptor, `recordProposals` and `apply` exist (`SimplifyStep.java`, `SimplifyStepTest`).
- HYPOTHESIS: the roster wiring of the simplify step is what is missing of Task 9 (`doc/Traceability.adoc:790-818` records the step as implemented): verify first at the outline; if nothing is missing, Deliverable 4 is reported held and only the fixture-plan test is built.
- HYPOTHESIS: the land lane's composition rule file already binds `actions: [retry]`; verify first (`CompositionRules` shipped resource).

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/ast/Phase.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/ast/PhaseTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CallGraphExpansion.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/LaneEntryIds.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstancePruner.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRules.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/InstancePrunerTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/CompositionRulesTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/DefaultPlanUnitTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/ChangeType.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/ChangeTypeDerivation.java` (new, name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/classification/ChangeTypeDerivationTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SimplifyStep.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/SimplifyStepTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/MetricsRow.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingPhase.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/validation/OutlineValidator.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/OutlineValidatorTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/store/metrics.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/store/references.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/findings/finding-record.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/config/config-workflow.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/store/MetricsSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-workflow/doc/developer/workflow-ast.adoc`, `pm-workflow/doc/developer/workflow-plan.adoc`, `pm-workflow/doc/developer/workflow-verify.adoc`, `pm-workflow/doc/developer/workflow-finalize.adoc`, `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/adr/workflow-ast/NNN-the-seventh-phase-is-sanity-check.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-plan/NNN-the-plan-change-type-is-derived-from-the-deliverables.adoc` (new; number at outline, R11)
- `doc/plans/phase-sub-workflows.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/store-schemas/03-findings-and-review-records.adoc`, `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`, `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `doc/specification/phase-workflows/09-sanity-check.adoc`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- `PLAN-CL-32` (WS-06) supplies the decision-log writer; deliverable 3 appends the `outline.change-type` record through a port this plan declares (EasyMock in the tests; the caller wires CL-32's writer), with no hard edge (edge policy, Operator decision (2026-12-11, grilling G4): the plan only appends records through the writer's seam). This keeps the hub plan startable now.
- Gate for `PLAN-CL-41`, `PLAN-CL-42`, `PLAN-CL-43`, `PLAN-CL-44`, `PLAN-CL-54`, `PLAN-CL-57`, `PLAN-CL-60`, `PLAN-CL-61`, `PLAN-CL-75` and `PLAN-CL-87` (its `references.json` codec reads the `phase` enum of `references.schema.json` (`:39`), which is in this plan's surface, and its dry-run edits the `OutlineValidator` this plan changes; grilling pass 4, E-4); run it first of `WS-07` (it changes `Phase`, which most of them read).
- Overlaps: `MetricsRow`, `status.schema.json` and `WorkflowStatusCodec` are shared with `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-22` and `PLAN-CL-23`; `finding-record.schema.json` and `FindingPhase` with `PLAN-CL-51`; `OutlineValidator` and its test with `PLAN-CL-87` (the task-derivation dry-run; it lands after this plan); `doc/plans/phase-sub-workflows.adoc` with `PLAN-CL-44`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-40-phase-sub-workflows-sanity-phase-and-land-lane.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
