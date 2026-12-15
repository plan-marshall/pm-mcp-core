# PLAN-CL-62: The levels of a workflow unit, and a recipe as a workflow

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: recipe-workflows, process-designer

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-62-unit-levels-and-recipes.md` and is queued as one row file, `queue/PLAN-CL-62.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22. (R10: the precedence and the codec are proved by tests that fail first.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-recipe.adoc` (new) and `pm-core/doc/adr/core-recipe/` (new directory); `pm-workflow/doc/developer/workflow-unit.adoc` and `pm-workflow/doc/developer/workflow-plan.adoc`; ADRs in `pm-workflow/doc/adr/workflow-unit/` and `pm-workflow/doc/adr/workflow-plan/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Give a workflow unit its third level and give a recipe its own place. A unit resolves project copy, then machine copy, then the compiled default, in the loader and in the composition alike, only an absent unit deferring to the next level, and the plan instance's header records the level each unit resolved at. A recipe becomes a declarative descriptor with its workflow, from the compiled domains, the machine and the project; the plan of a recipe composes the recipe's unit in place of the plan unit, and its start passes the same re-checks as a plan's. The designer's routes, validation and catalogue are PLAN-CL-63 and PLAN-CL-64; the recipe unit text is plan-marshall-mcp's.

## Provenance

- Old `PLAN-V2-69` D3 (the levels and the shared unit resolver) = deliverable 1; the machine-unit loader's place is `pm-workflow` (resolver) with the machine unit store in `pm-core`.
- Old `PLAN-V2-54` D1 ("Implements ..."): dropped, a statement.
- Old 54 D2 (the recipe as a workflow: descriptor, sources, empty harvest, recipe states of Phases 1 and 3 removed, the simplify recipe) = deliverables 2, 3 and 4. The removal of the composition rule `simplify-recipe` is moot: no such rule or reason `recipe_override` exists at `820d9a5c` (VERIFIED below); it is not carried.
- Old 54 D3 (the recipe start through `start.ready`) = deliverable 5.
- Package `recipe-workflows` T1 to T3; package `process-designer` T1 (levels, resolver, header origin) and the recipes' places (T6).
- Old 69 D1 ("Implements ..."), D11, D12: dropped (statements, negative note); the rest of 69 is PLAN-CL-63 (D13 folded as its deliverable 5), 64 and 66.

## Deliverables

1. **The machine level and the unit resolver (process-designer T1).** `UnitOrigin` gains `MACHINE`; a machine unit is read from `<PM_MCP_BASE>/workflows/<unit>.pmwf` (the operator's, never committed); a unit resolves project copy, then machine copy, then compiled default, in the loader and in the composition; only an absent unit defers to the next level, and this deliverable owns that deferral: `ProjectUnitLoader` no longer raises a `UnitFinding.MISSING` finding for an absent project-ownable file, so a set-up project holds only the units it changes; a unit present but invalid never falls back, and a refused machine unit refuses the plan lifecycle of every project it reaches (a refused project unit that project's) naming file and line; `UnitReference` and the header codec write and read `origin: machine` (the header schema admits it already); the project's effective configuration lists its units with the level in force. Done when: a fixture unit at each of the three levels resolves by the precedence in the loader and in the composition, and removing a copy returns to the next level (fails at `820d9a5c`: `UnitOrigin` has two values and `HeaderJson.java:531` reads any other origin as `DEFAULT`); a project with no `.marshall/config/` unit loads clean and resolves every unit to the machine or compiled level (fails at `820d9a5c`: `UnitFinding.MISSING` is raised for an absent file); an invalid machine unit refuses the lifecycle naming file and line and the next level is not used (the matched control: an absent machine unit defers); the instance header names the level of every unit and round-trips `machine`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The recipe descriptor (recipe-workflows T1, descriptor half).** `core.recipe` gains the descriptor record and its codec over `recipe-descriptor-v1.schema.json` (`recipe_key` with its 37-character bound, `domain`, `scope`, `default_change_type`, parameters, whether it takes sources, no `lane` and no `skill_uri`), with a schema parity test. Done when: a valid descriptor round-trips, an unknown member, a `lane` and a `skill_uri` are refused (fails at `820d9a5c`: `core/recipe/` holds `package-info.java` and the schema only); a `recipe_key` of 38 characters is refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The places of a recipe (recipe-workflows T1, sources; process-designer T6).** The recipe registry over three sources: the recipes of the domains (compiled, registered under the bundle's `domain_id`; two recipes with one key fail the registry's build), the machine's (`<PM_MCP_BASE>/recipes/<recipe_id>.json` with `<recipe_id>.pmwf`, offered in every project), the project's (`.marshall/recipes/`), a project's recipe taking the place of the machine's of the same key; a descriptor without its workflow, or a workflow without its descriptor, refused at load; a machine or project recipe whose key equals a built-in or domain recipe's refused; the workflow of a built-in recipe compiled only, never resolved by level. Done when: the three sources and the replacement are shown by fixtures (fails at `820d9a5c`), the duplicate-key and half-recipe refusals each have a test, a built-in key placed at machine level is refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The recipe's workflow is the plan's process (recipe-workflows T1, T2).** `PlanInstanceComposer` composes the unit of type `recipe` in place of the plan unit (its own harvest and outline phases first, then the plan's shared `plan`, `execute`, `sanity-check`, `finalize`, bound to the plan axes as for every plan); an empty harvest composes the post-run-only version with the composition event `empty_harvest` and prune reason `empty_harvest`; the plan's general workflow routes into no recipe (a verifier invariant over the default units). Done when: a recipe unit composes to an instance whose first phases are the recipe's and whose shared phases are the plan's (fails at `820d9a5c`: the composer's root is the constant `plan`, `PlanInstanceComposer.java:120`); an empty harvest prunes every step below order 900 with `empty_harvest`; a default unit with a state that calls a recipe is refused by the verifier (the matched control: the shipped default units pass).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **A recipe's start passes the gate (recipe-workflows T3, old 54 D3).** The logic of `start.recipe-create` and of the recipe choice: the recipe and its parameters validated against the recipe's own `parameters_schema` (a violation `invalid_link_args` naming the parameter and the rule), a parameter without an option shown with its reason so that the recipe cannot run, a request-scoped recipe gathering sources like a plan (no chat), the plan id `recipe-{recipe_key}-{yyyy-mm-dd-hh-mm-ss}` (UTC, not changeable, the title changeable), and the re-check at creation that returns to `start.ready` with the cause where the recipe, the id or a gate changed, creating nothing. The creation itself is not built here: after the re-check holds, the start hands the creation over to `PLAN-CL-82`'s `CreateScopeSequence` through a `core.spi` port this deliverable declares (EasyMock in the tests; the assembly wires the sequence; no edge), and builds no write order of its own. Done when: each refusal returns its cause and writes nothing, the plan id grammar is pinned by a test (fails at `820d9a5c`: no recipe start logic exists), and an unchanged start hands the creation over once through the port (EasyMock: one call, none after a refusal).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. The start wizard's Back is stated for start.sources and start.recipe
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

Done when: Added 2026-12-15 from the inbox message ui-improvements-orchestrator-005 (the clients' start wizard). The state catalogue offers the act `back` on `start.ready` only (-> `start.sources`, state-catalogue/09-bootstrap-and-lessons.adoc:88); `start.sources` (:43) and `start.recipe` (:75) list no `back`, and `start.choose` is entered from the start and left by `sources` and `recipe`, never entered from `start.sources`. The clients put a Back in the footer of every step and cannot verify it at the sources step. The specification states, in the rows of `start.sources` and `start.recipe` and in the paragraph that lists the acts of the wizard, which of the two it is: (1) both steps offer `back` -> `start.choose`, with what `start.choose` then offers and what the step keeps (the sources already stored, the recipe not yet chosen), or (2) Back at those steps is the client's own act, namely the `sources` act the contract already offers, which re-enters `start.sources` and does not leave it; which of the two is the operator's decision at the outline (recommendation: ask it with the item already placed; do not choose in this plan's own words). Whichever is chosen is pinned by the guard that fits it (a watch row naming the transition table, or, if (1), the test of the engine's start machine in the plan that builds `start.recipe`), the Traceability row names it, and the reply to the sender (ui-improvements-orchestrator, the clients' PLAN-28 and PLAN-6) states the answer after the outline. The same message records that items 2 and 3 of ui-improvements-orchestrator-001 (the setup run's chat subject; the wire address of the chats of a draft and of a review) are not answered in the specification at origin/main; they are the owed outline decisions (3) and (2) of PLAN-CL-76 (the setup run's chat subject; deliverable 2's wire address of the chats of a draft and of a review) and stay there.

Documentation inside the deliverables (R06): `core-recipe.adoc` and its first ADR (new directory), the level section of `workflow-unit.adoc` with the deferral of an absent unit and its ADR (in `pm-workflow/doc/adr/workflow-unit/`, next free number at outline), the recipe composition section of `workflow-plan.adoc`, the Traceability rows (PM-EXT-4, PM-WF-22), the package files `recipe-workflows.adoc` (deleted when T1 to T3 are built) and `process-designer.adoc` (trimmed), the index rows, a spec condense of the implemented sections.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module and the integration tests of `pm-core` (targeted `-Dtest`, per-module, with `--timeout`). The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- Out of scope: the designable set, INV-AXIS-1, the pin of adoption through `config_drift`, name confinement (PLAN-CL-63); the detection of a changed unit at the phase handshake (owed outside with `PLAN-CL-86`'s `config_hash` recomputation); catalogue, validation, placing (PLAN-CL-64); the project-level landing (PLAN-CL-66); the start gate itself (PLAN-CL-59).
- **Owed outside (plan-marshall-mcp):** every `.pmwf` and descriptor of a built-in or domain recipe (`recipe.pmwf` and the recipes' workflows), the compile-time registry that fails the build on a duplicate key, the removal of the recipe states of Phases 1 and 3 from the default units. **Owed outside (pm-mcp-clients):** none.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 3, G-7, ~70 %): deliverable 1 owns the deferral of an absent unit (the change of `ProjectUnitLoader`'s `MISSING` finding); `PLAN-CL-63` deliverable 2 no longer builds it and keeps only a pin test of adoption.
- Orchestrator (2026-12-11, grilling pass 4, G-16, ~70 %): deliverable 5 hands the recipe plan's creation over to `PLAN-CL-82`'s `CreateScopeSequence` through a `core.spi` port (EasyMock; no edge); it builds no write order.
- Orchestrator (2026-12-11, grilling pass 4, G-17, ~70 %): the machine unit store of deliverable 1 is a `pm-core` type and is listed in the surface as a hypothesis (name at outline).
- ADR rule (R11): the next free number of each directory at outline time; `core-recipe/` is a new directory.
- No dependency or plugin is added; shipped `.properties` and `.schema.json` files stay byte-stable.
- `pm-workflow` reads the machine unit store through a `pm-core` type; it opens no path itself outside `PathConfinement`.

## Claim Labels

- OBSERVED: `UnitOrigin` has `DEFAULT` and `PROJECT` only (`pm-workflow/.../ast/UnitOrigin.java`); `HeaderJson.java:531` maps `"project"` to `PROJECT` and everything else to `DEFAULT`; `UnitReference.wireName` switches over two values; `plan-instance-header.schema.json:88` admits `default`, `machine`, `project`.
- OBSERVED: `ProjectUnitLoader` reads `.marshall/config/` only; a missing project-ownable file is a `MISSING` finding (`UnitFinding.java:49, 136`), which deliverable 1 replaces by the deferral; nothing in the main sources calls the loader on a lifecycle path (its class comment).
- OBSERVED: `pm-core/.../recipe/` holds `package-info.java` and `recipe-descriptor-v1.schema.json`; no recipe codec, registry or loader exists; `UnitType.RECIPE` exists (`UnitType.java:34`) and the verifier types it.
- OBSERVED: no composition rule `simplify-recipe` or reason `recipe_override` exists (`CompositionRules.java` has no recipe entry); `CompositionEvent.EMPTY_HARVEST` and `PruneReason.EMPTY_HARVEST` exist.
- OBSERVED: `PlanInstanceComposer.PLAN_UNIT = "plan"` (`:120`) is the composer's root; no recipe handling in the plan package.
- OBSERVED: `PlanUnitMerger` named by the old spec does not exist; the old spec's surface for it is not carried.
- HYPOTHESIS: the machine unit store is a `pm-core` type beside the machine layout types. Verify-first: read `doc/specification/filesystem-layout/02-machine-runtime.adoc#machine-layout` and `core/store/` for the base-directory seam.
- HYPOTHESIS: the plan-id grammar of a recipe plan is not in `core.id`. Verify-first: `doc/specification/identifiers/01-general-rules-and-registry.adoc#id-recipe-plan-id` and the plan-id type; place the grammar where the other plan ids are.
- HYPOTHESIS: deliverable 4 needs only a root other than `plan`. Verify-first: read `PlanInstanceComposer.compose` and `CompositionRequest` for what else assumes the plan unit.

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/UnitOrigin.java` — gains `MACHINE`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/UnitReference.java` — `wireName`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/HeaderJson.java` — origin read and write
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/HeaderSchemaCheck.java` — origin per unit
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java` — the resolver in the composition, the recipe root
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProjectUnitLoader.java` — the level in the load, the deferral of an absent unit
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitFinding.java` — the `MISSING` kind no longer raised for an absent file
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitResolver.java` (new) — deliverable 1
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/MachineUnitLoader.java` (new) — deliverable 1
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/MachineUnitStore.java` (new; name and package at outline) — deliverable 1, the machine unit store `pm-workflow` reads (G-17)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/MachineUnitStoreTest.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the creation hand-over port (new; name at outline) — deliverable 5 (G-16)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java` — the no-route-into-a-recipe invariant (deliverable 4)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/recipe/RecipeDescriptor.java` (new) — deliverable 2
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/recipe/RecipeDescriptorCodec.java` (new) — deliverable 2
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/recipe/RecipeRegistry.java` (new) — deliverable 3
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/RecipeStart.java` (new) — deliverable 5
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/recipe/recipe-descriptor-v1.schema.json` — read; parity target
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/ProjectUnitLoaderTest.java` — precedence, no first copy
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/HeaderSchemaCheckTest.java` — header origin
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java` — recipe root, empty harvest
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/recipe/RecipeDescriptorCodecTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/recipe/RecipeRegistryTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/RecipeStartTest.java` (new)
- HYPOTHESIS: `pm-core/doc/developer/core-recipe.adoc` (new)
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc` — the levels
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc` — the recipe composition
- OBSERVED: `doc/plans/recipe-workflows.adoc` — deleted when done
- OBSERVED: `doc/plans/process-designer.adoc` — trimmed
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CallGraphExpansion.java` (PLAN-CL-63 deliverable 5, folded from PLAN-CL-65, H23).

- OBSERVED: `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- OBSERVED: `doc/implementation-watch/phase-workflows.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-59
- Waits outside this epic: none for deliverables 1 to 4; the machine unit directory and the recipe `.pmwf` text are plan-marshall-mcp's content.
- Sequencing: deliverable 5 shares the creation re-check with PLAN-CL-59 deliverable 1 (`StartGate`), which the dependency list makes a prerequisite; deliverable 5 is built last and reads the gate class; its creation goes through a port to PLAN-CL-82's `CreateScopeSequence` with no edge (G-16). PLAN-CL-63 and PLAN-CL-64 build on deliverable 1 (PLAN-CL-63 no longer touches the loader's `MISSING` finding, G-7); PLAN-CL-63 deliverable 5 (the call-graph keys, folded from PLAN-CL-65, H23) touches `CallGraphExpansion` and `CompiledInvariants` only if its verify-first confirms a change there (this plan's `CompiledInvariants` edit is the recipe invariant of deliverable 4).
- Overlap: `PlanInstanceComposer.java` and `CompiledInvariants.java` with PLAN-CL-40, CL-42, CL-43, CL-63 (WS-07 and this workstream); the listing of a project's units with the level in force (deliverable 1) with PLAN-CL-86 (the effective-configuration resolver, WS-04), to which the listing is offered as a value; the gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-62-unit-levels-and-recipes.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
