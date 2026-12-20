# PLAN-CL-64: The process designer: the catalogue of building blocks, validation with a dry run, placing and removing

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: process-designer

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-64-process-designer-catalogue-and-placing.md` and is queued as one row file, `queue/PLAN-CL-64.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22. (R10: the catalogue is compared with its registries by a test that fails first.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-unit.adoc`, `pm-workflow/doc/developer/workflow-verify.adoc`; a new section for the catalogue; ADRs in `pm-workflow/doc/adr/workflow-unit/` and `pm-workflow/doc/adr/workflow-verify/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the read and decide logic of the designer on top of PLAN-CL-63: the catalogue of building blocks in two scopes, generated from the registries the parser, the verifier and the composition use and never from a list kept apart; the validation of a unit exactly as its level loads it, with a dry-run composition against the project's effective configuration (for a machine target against every enrolled project, with `no_project` reported as `not_run`); and the decision of a placing or a removal (re-validation in the same request, the digest of the replaced unit, the refusal codes). The routes are owed to plan-marshall-mcp; the project-level landing is PLAN-CL-66.

## Provenance

- Old `PLAN-V2-69` D6 (the catalogue, two scopes, complete, one source, a digest) = deliverable 1.
- Old 69 D7 (validation with its dry run) = deliverable 2.
- Old 69 D8 (placing and removing: the guard logic, refusals `unit_invalid`, `no_project_to_compose`, `conflict`, `unit_not_designable`) = deliverable 3; the `PUT`/`DELETE` routes are owed outside.
- Package `process-designer` T3 (the catalogue, validation) and T4 (the placing refusals); the confinement refusals `unit_name_invalid` and `unit_not_designable` are PLAN-CL-63 deliverable 4 and are called here.

## Deliverables

1. **The catalogue of building blocks (T3).** The model of what a unit can use, in two scopes: for a project as it resolves them (its copies over the machine's over the compiled defaults, its effective role set), for the machine the compiled and machine-level units and the machine's role set. It lists the primitives of `do`, `auto`, `job` and `guard` with their parameter records and outcomes, the guards and their condition kinds, the link relations and forms, the reusable and compiled sub-workflows with their parameters, entries and exits (the phases among them), the roles with their class, the declarable parameters with their compiled bounds, and the keywords and clauses with a template each, each unit shown by the name and description of its frontmatter; it is generated from the registries (primitive registry, role sets, unit loader, grammar keywords), carries the runtime's version and a digest that changes after an upgrade or a placing. Done when: a test compares the catalogue with the primitive registry's ids, the role set, the loader's sub-workflows and the grammar's keywords and finds each of them listed (fails at `820d9a5c`: no catalogue exists; `PrimitiveRegistry.ids()` is the one enumeration present); every block it offers, inserted into a fixture unit, passes validation; the digest changes after a placing and after a version change and stays equal otherwise (matched control); the machine scope lists no project copy.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Validation exactly as the level loads it, with the dry run (T3).** A validation takes the unit's text, kind, name and target (a project or the machine) and returns every finding with its rule or invariant, line and column: the frontmatter's format, fields and interface, the parse, Rules 1 to 12, the compiled invariants (including `INV-AXIS-1`), and a dry-run composition of a plan instance with the unit in place against the project's effective configuration, roles, skills and providers (Rules 13 and 14); for a machine target the dry run runs against every enrolled project the unit would reach and each finding names its project; for a valid unit it returns the composed process in the form of the plan's process resource (nodes `planned` or `not_in_plan` with their prune reasons); with no enrolled project the dry run is `not_run` with the reason `no_project`. The dry run starts nothing and stores nothing. Done when: a fixture with a frontmatter error, a parse error, a rule violation and an invariant violation returns each with rule or invariant, line and column (fails at `820d9a5c`: no validation entry point exists beside the verifier), a valid unit returns its composed process, a machine unit failing for one of two enrolled projects names that project, the no-project case reports `not_run` / `no_project`, and nothing is written (a store-snapshot equality before and after).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The decision of a placing and a removal (T4).** The operator acts re-validate in the same request: at machine level against every enrolled project the unit would reach (a removal validating the unit of the next level), refused `unit_invalid` with each failing project's findings and `no_project_to_compose` while no project is enrolled; refused `conflict` when the digest of the replaced unit changed meanwhile; refused `unit_invalid` when the author is `plan-marshall` or when the type, entries or exits differ from the replaced unit (`INV-GEN-1`); a well-formed name the registry does not list for that level is `unit_not_designable` before anything is written (PLAN-CL-63); a placing or removal writes no audit record (the origin of a unit is its frontmatter). The function returns the decision and the file change to make; the write at machine level goes through the confined path of PLAN-CL-63, the project level through PLAN-CL-66. Done when: each refusal code is returned for its fixture with nothing written (fails at `820d9a5c`: no placing logic exists), a placing over a unit whose digest changed meanwhile is `conflict` and the unchanged control is accepted, a machine removal that would break one enrolled project is refused naming it, and no audit record is appended.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. The validate answer carries each state's line, transitions, entry bindings and call targets

Done when: Added 2026-12-14 from the inbox message ui-improvements-orchestrator-003, ask 1 (drained the process designer). Verify first at the head of main: the structure of the validate answer gives each state outcomes as display strings (client type client.ts:1540-1545, record Structure in pm-api WorkflowValidationResult) with no target and no source line; the core AST holds OutcomeTransition, entryBindings, SubWorkflowCall and SourceLocation (pm-workflow ast package), which the orchestrator has not read; the field names of the clients' proposal are line, transitions: [{outcome, target}] with target a state id or {kind: exit, name}, per entry its bound state and the line of its binding, per call its called unit id and entry: core owns the final words and the outline states them. Done when: the structure the engine produces for a validated unit carries for each state its first line, its transitions with the target of each outcome (a state id or an exit), for each entry its bound state and the line of the binding, and for each call the called unit id and entry; outcomes stay for display; a unit with a loop, a call and an exit is pinned by a test that fails at the head of main; the wire names are stated in the guide and in the reply to the sender, the pm-api record being owed outside (pm-mcp-clients).

Documentation inside the deliverables (R06): the catalogue section and the validation section of `workflow-unit.adoc` and `workflow-verify.adoc`, one ADR per decision (the catalogue's single source; the dry run's per-project reading), the Traceability rows (PM-WF-22, PM-IMPL-5, PM-WF-16), the package file `process-designer.adoc` trimmed (T5 and T7 stay for PLAN-CL-66 and the owed routes), the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module (targeted `-Dtest`, per-module, with `--timeout`). The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- Out of scope: the designable set, `INV-AXIS-1`, no first copy, name confinement (PLAN-CL-63); the project-level landing and a landing's hold (PLAN-CL-66); the call-graph keys (PLAN-CL-63 deliverable 5, folded from PLAN-CL-65).
- **Owed outside (plan-marshall-mcp):** the routes `GET .../workflows/catalogue`, `POST /api/v1/workflows/validate`, `PUT` and `DELETE` of a unit, on the web listeners with the device secret; the units themselves. **Owed outside (pm-mcp-clients):** the web app's designer, the `icon` display of a catalogue entry (the specification decides it).
- Operator decisions still owed (R07): none.
- ADR rule (R11): the next free number of each directory at outline time.
- The `icon` frontmatter key is required of every unit (`#150`); validation lists and checks the frontmatter fields exactly as the loader does, `icon` included.
- No dependency or plugin is added; shipped `.properties` and `.schema.json` stay byte-stable.

## Claim Labels

- OBSERVED: `PrimitiveRegistry.ids()` is the only enumeration of the registries (`PrimitiveRegistry.java:111`); `RoleCatalog` has no enumeration accessor (`RoleCatalog.java:49-96`); `WorkflowCatalog` holds the verifier's registered units.
- OBSERVED: `WorkflowValidator.verify(WorkflowDefinition)` (`WorkflowValidator.java:238`) and `PlanInstanceComposer.compose` (`:204`) exist; `PlanProcessStates.derive(instance, history)` (`PlanProcessStates.java:52`) derives the nodes `planned` and `not_in_plan` of a composed instance.
- OBSERVED: no validation entry point takes text and a target; no class names `unit_invalid`, `no_project_to_compose` or `conflict` as a placing refusal.
- HYPOTHESIS: the grammar keywords and clauses with a template each are not held as a registry in code (the parser has them inline). Verify-first: `WorkflowParser.java`, `VerificationRule.java` and `UnitFrontmatterReader.java`; a missing registry is built from the parser's own tables, not copied.
- HYPOTHESIS: `PlanProcessStates` can render a dry-run instance without a status store. Verify-first: its `derive` takes a `PlanInstance` and a history list; an empty history is the dry-run case. PLAN-CL-23 extends the same class (timeline, counters), so the process resource's shape is read at the head of that plan.
- HYPOTHESIS: the effective role set and the project's effective configuration reach the catalogue through ports of `pm-workflow`. Verify-first: `VerificationContext.java` and `RoleCatalog`; a registry the catalogue needs and `pm-workflow` cannot see is passed by the caller.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/BuildingBlockCatalogue.java` (new) — deliverable 1
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitValidation.java` (new) — deliverable 2
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitPlacement.java` (new) — deliverable 3
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/PrimitiveRegistry.java` — an enumeration accessor may be added
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/RoleCatalog.java` — an enumeration accessor may be added
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java` — read, called
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java` — the dry-run composition, read
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessStates.java` — the composed process form, read
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/DefaultUnitLoader.java` — read
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/BuildingBlockCatalogueTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitValidationTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitPlacementTest.java` (new)
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc` — catalogue and placing
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc` — validation
- OBSERVED: `doc/implementation-watch/workflow-dsl.adoc` — covered items deleted
- OBSERVED: `doc/plans/process-designer.adoc` — trimmed
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/WorkflowValidatorStructureTest.java` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-63, PLAN-CL-23
- Waits outside this epic: none.
- Sequencing: PLAN-CL-23 (the plan's process tree and events) extends `PlanProcessStates`, the form of deliverable 2's composed process; this plan reads it after that plan lands. PLAN-CL-66 builds on deliverable 3 (staged; un-parked by Operator decision (2026-12-11, grilling G1)).
- Overlap: `PrimitiveRegistry.java` and `RoleCatalog.java` with any plan that adds a registry accessor; `PlanProcessStates.java` with PLAN-CL-23 and PLAN-CL-24.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-64-process-designer-catalogue-and-placing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
