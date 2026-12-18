# PLAN-CL-63: The process designer, the designable set: closed set, axis invariants, no first copy, installed units, name confinement, call-graph keys by unit

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: process-designer

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-63-process-designer-designable-set-and-validation.md` and is queued as one row file, `queue/PLAN-CL-63.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22. (R10: each invariant and refusal is proved by a test that fails first; for deliverable 5 the collision is reproduced by a test before any change.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-verify.adoc` (the compiled invariants section and the expansion's keys) and `pm-workflow/doc/developer/workflow-unit.adoc`; ADRs in `pm-workflow/doc/adr/workflow-verify/` (ADR `033-invariants-over-the-call-resolved-graph.adoc` amended by deliverable 5) and `pm-workflow/doc/adr/workflow-unit/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-security`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Make the set of designable units a closed fact of the engine and hold a designed axis variant to the invariants of the part of the process it takes over (INV-AXIS-1). A set-up project holds no copied default unit (the deferral of an absent unit is `PLAN-CL-62` deliverable 1's), and the shipped adoption of a changed machine or project unit by the composer is pinned by a test here. The installed-units read model (a unit per level with its digest and the level in force) and the confinement of a unit name and path are built here, so the catalogue, validation and placing of PLAN-CL-64 stand on them. The call-graph expansion the compiled invariants run over keys its states by bare id, so a call state and a real state of the same name in two units are one key; the specification defines such duplicates by design (the plan unit calls `phase-6-finalize` at its entry `hand_back` in a call state `finalize.hand-back`, and the phase unit has a real state of that name), so the key is qualified by unit, after the collision is reproduced at the head of `main`. Routes and the designer of the web app are owed outside.

## Provenance

- Old `PLAN-V2-69` D1, D11, D12 (statements, the web-listener remark, the negative note): dropped, see PLAN-CL-62.
- Old 69 D2 (what can be designed, INV-AXIS-1) = deliverable 1; the set is read again from the specification's item 1, which now also names `phase-sanity-check.pmwf` and `sanity-check.pmwf` (the old list was stale).
- Old 69 D3 (levels): PLAN-CL-62 deliverable 1.
- Old 69 D4 (no first copy, `config_drift` adoption) = deliverable 2, shrunk to a pin test of the shipped adoption (Orchestrator, grilling pass 3, G-7): the deferral of an absent unit is `PLAN-CL-62` deliverable 1's; the detection at the phase handshake is owed outside.
- Old 69 D5 (the installed units, `GET .../workflows`): the data read = deliverable 3; the routes are owed outside.
- Old 69 D10 (path confinement) = deliverable 4.
- Old 69 D6 to D8 = PLAN-CL-64; D9 = PLAN-CL-66.
- Old 69 D13 (the call-graph expansion qualifies its keys by unit, folded in by the operator's decision of 2026-10-29; source: the landing analysis of PLAN-43 and the scenarios lead of 2026-10-29) = deliverable 5, with the amendment of ADR `workflow-verify/033` (the conservative direction) the old item names. It was staged as PLAN-CL-65 (its single deliverable) and is folded in here (Operator (2026-12-11, grilling pass 2, H23)).
- Package `process-designer` T1 (designable set), T2 (no first copy), T3 (installed units, read model), T4 (confinement part), and its call-graph keying item (deliverable 5).

## Deliverables

1. **The designable set and INV-AXIS-1 (T1).** A closed registry of the designable units (the phase sub-workflows `phase-1-init.pmwf` to `phase-6-finalize.pmwf` and `phase-sanity-check.pmwf`, `land.pmwf`, `sanity-check.pmwf`, `git-commit-and-push.pmwf`, `remediation-*.pmwf`, `replan.pmwf`, `adjudicate-decisions.pmwf`, the axis variants `landing.*`, `method.*`, `ask.*`, and the workflows of machine and project recipes) with the verdict `designable` or `compiled_only` per name, and the compiled invariant `INV-AXIS-1` in `InvariantId` and `CompiledInvariants`: a landing variant lands only through `git.commit_and_push` and runs after every check and review of finalize, a method variant only orders the implementing and testing tasks and keeps `INV-EXEC-2`, an asking variant only adds operator waits at the named points. An axis's variants are a closed list: a variant is changed, never added. Done when: every name of the set answers `designable`, every other name (`plan.pmwf`, `chat`, an axis variant outside its list) `compiled_only`, a test pinning the registry to the specification's item 1 (fails at `820d9a5c`: no registry and no `INV-AXIS-1` exist in `verify/`); a landing variant that lands without `git.commit_and_push`, a method variant that drops a task and an asking variant that removes a wait each violate `INV-AXIS-1`, and the shipped default variants pass (matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The adoption of a changed machine-level unit, pinned (T2).** Adoption is shipped: `PlanInstanceComposer` composes `config_adopted` only when the re-composed instance verifies and still contains the plan's position, and otherwise refuses `position_not_contained` (`CompositionResult.Refusal.POSITION_NOT_CONTAINED`, `PlanInstanceComposer.java:248`) and the version in force is kept. This deliverable adds only a pin test over the composer: a changed machine-level unit (the `MACHINE` level of `PLAN-CL-62` deliverable 1) is adopted with `config_adopted` by a running plan whose position it still contains and refused `position_not_contained`, recording why, for one it does not. The deferral of an absent unit (no first copy) is `PLAN-CL-62` deliverable 1's; the detection of a changed unit at the phase handshake (`config_drift`) is owed outside, as `PLAN-CL-86` already owes the `config_hash` recomputation. Done when: the adopted case and the refused case each have a test against the composer (they may hold at `820d9a5c` for a project-level unit; the machine-level case needs `PLAN-CL-62`'s level and is reported met by form where it passes on first run).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The installed units as a read model (T3, data half).** For a project, the designable units with, per level, whether a copy exists, its text and digest and which level is in force; for the machine scope the machine level's units with the compiled defaults (so a machine-level unit is designed with no project chosen). The level in force and the per-level copies are read from `PLAN-CL-62` deliverable 1's unit resolver (`UnitResolver`, with its machine unit store), never from a precedence rule of this deliverable. Done when: a fixture with a copy at one, two and three levels yields the per-level rows and the level in force for each (fails at `820d9a5c`: no such model); a compiled-only unit is not listed as designable; the digest equals the digest the instance header records for that unit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **Path confinement and the refusals of a unit name (T4, confinement part).** Every act that names a unit accepts only a name of the canonical unit-name grammar (the `state_id` of the identifier registry: no separator, no `..`, no absolute path) and writes or deletes only after the resolved path lies inside its target directory (`<PM_MCP_BASE>/workflows/`, `<PM_MCP_BASE>/recipes/`, `.marshall/config/`, `.marshall/recipes/`) after normalisation and the resolution of links; a malformed name or a path outside is refused `unit_name_invalid` before anything is read, written or removed, and a well-formed name the registry lists as not designable for that level `unit_not_designable`. Done when: a name with a separator, `..`, an absolute path and a name whose path leaves the directory through a link each refuse `unit_name_invalid` for placing and for removing at the machine and the project level with nothing touched (fails at `820d9a5c`: neither code exists), and `chat`, a new axis variant and the key of a built-in recipe refuse `unit_not_designable` (control: a designable name passes).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert
5. **The call-graph expansion's states, edges and owners are keyed by unit and state (verify-first; old 69 D13, folded from PLAN-CL-65).** (a) Reproduce: a new `CallGraphExpansionTest` builds the expansion of the fixture units `plan.pmwf` and `finalize.pmwf` (both hold `finalize.hand-back`) and shows what happens to the call state: the real state is dropped by `putIfAbsent`, the call state's edges are seeded and then replaced, the owners map names one unit. (b) If the collision merges two states, qualify the key by unit (the unit id plus the local state id), keep the local id for the diagnostics, and change `CallGraphExpansion`, its two users `UnitGraph` and `CompiledInvariants`, and the test `DefaultPlanUnitTest.walk`, which reads `expansion.states().get(current)` by bare id. (c) If the expansion is correct for the real default plan, keep only the test that pins the keys and record that in the progress note and the ADR. ADR `workflow-verify/033` is amended, not replaced, with the keying decision. Done when: the new test fails at `820d9a5c` on the collision (or, in case (c), passes and pins the keys, then reported as met by form), the qualified expansion keeps both states of `finalize.hand-back` with the call state's edges intact, every existing `CompiledInvariantsTest` and `DefaultPlanUnitTest` case passes unchanged in meaning (holds at `820d9a5c`), and each violation still names the unit and the state it reports. Order: before deliverable 1's `INV-AXIS-1` checks are written against the expansion's accessors, so they are written once against the key form that stays.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. The leftovers of the PLAN-CL-62 landing: the recipe verifier, the confinement of the recipe directory, the refused machine level and the tests that cannot fail (tests first, R10, R11, R15)
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

Done when: (a) Verify first, at the head of `main`, each leftover of `landings/PLAN-CL-62.md` against the code. (b) INV-EXEC-2 and INV-FIN-4 no longer return early over a unit whose expanded call graph lacks `phase-5-execute` or `phase-6-finalize` without a stated reason: a project or machine replacement of the `plan` unit that omits execute or finalize is refused (a test that fails first), the recipe case is decided and stated in the invariant's Javadoc and ADR `workflow-plan/035` (the recipe is verified composed with the shared plan phases, or the omission is refused), and `recipeWithoutExecuteKeepsDirectCommitProhibition` pins the decided behaviour and not the accepted omission (`CompiledInvariants.java:247-275`, `ExecuteInvariants.java:172`, `FinalizeInvariants.java:162`). (c) `RecipeRegistry` confines `.marshall/recipes` the way `ProjectUnitLoader` confines `.marshall/config` (`PathConfinement`): a symlinked `.marshall` or `recipes` directory that leaves the checkout is refused, tested (`RecipeRegistry.java:232-236` checks only the last component). (d) A refused machine or project level can no longer fall back to the next level by a caller's convention: the public three-map `UnitResolver` constructor and the `Map` parameter of `ProjectUnitLoader` take a loaded result or a value that cannot hold a refused load's empty units, and the refusal is a typed value, not an `IllegalArgumentException` (`UnitResolver.java:147`). (e) The tests that cannot fail are made able to: `compositionResolvesByLevel` puts a distinct unit at each level, the relational `refusal.line() > 0` names the expected line, "bound to the plan axes" and "a built-in's workflow is never resolved by level" each have a test, and the red evidence of the first four deliverables names a failing assertion and not a compile error (the base `820d9a5c` had none of the new classes). (f) The minors: `UnitResolver.digest` states what it hashes against the other header digests (`PlanFacts.sha256`) and the drift consequence; `HeaderJson.origin` refuses an unknown origin string; `MachineUnitLoader` logs its refusals as `ProjectUnitLoader` does and maps `NOT_REGULAR`, `TOO_LARGE` and `UNREADABLE` to their own kinds; `RecipeStart` re-checks the recipe with `offered(activeDomains)` and validates the title; the 4-argument `ProjectUnitLoader` constructor and the old `compose(request)` overload are removed (pre-1.0, no shim). (g) The assembly wiring of `UnitResolver`, `RecipeRegistry`, `RecipeStart` and `RecipePlanCreationPort` (no production caller in this repository) is a row of `doc/plans/owed-outside.adoc` with its recipient. Added 2026-12-18 from the PLAN-CL-62 landing (landings/PLAN-CL-62.md; layer 2 and 3 findings F1, F3 to F11, F14 and the false failing-run claims).

Documentation inside the deliverables (R06): the invariant table and the designable set in `workflow-verify.adoc` with the expansion's keys, the designable-set and installed-units section of `workflow-unit.adoc`, one ADR per decision (the registry as one list), the amended ADR `workflow-verify/033` (deliverable 5), the Traceability rows (PM-WF-22, PM-IMPL-5, PM-SEC-6, and the row where the invariants' implementation is recorded), the watch items PM-WATCH-DSL-39, 43, 50, 51 and 53 where their guard is covered, the package file `process-designer.adoc` trimmed (the call-graph item included), the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module (targeted `-Dtest`, per-module, with `--timeout`). The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- Out of scope: the catalogue, validation with its dry run and the placing guards (PLAN-CL-64); the project-level landing (PLAN-CL-66); the levels and recipes and the deferral of an absent unit (PLAN-CL-62 deliverable 1); the detection of a changed unit at the phase handshake (owed outside; `PLAN-CL-86` owes the `config_hash` recomputation); for deliverable 5, any change to the invariants' meaning, the verifier's rules and the units' text.
- Operator (2026-12-11, grilling pass 2, H23): PLAN-CL-65 folded in as deliverable 5; its row is superseded.
- **Owed outside (plan-marshall-mcp):** the designer routes (`GET/PUT/DELETE /api/v1/.../workflows`), every `.pmwf` unit, and the setup unit's removal of the first copy of default units (its text; `PLAN-CL-62` builds the loader side); the detection of a changed unit at the phase handshake (`config_drift`), with the `config_hash` recomputation `PLAN-CL-86` already owes. **Owed outside (pm-mcp-clients):** the designer of the web app.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 3, G-7, ~70 %): deliverable 2 shrinks to a pin test that a changed machine-level unit is adopted or refused by the composer (adoption is shipped: `position_not_contained`); the deferral is `PLAN-CL-62` deliverable 1's; the detection at the phase handshake is owed outside (`PLAN-CL-86` already owes the `config_hash` recomputation).
- Orchestrator (2026-12-11, grilling pass 4, G-18, ~70 %): deliverable 3's installed-units read model builds on `PLAN-CL-62` deliverable 1's unit resolver for the level in force and the per-level copies; it writes no precedence of its own.
- Orchestrator (2026-12-11, grilling pass 4, G-nit): the sequencing says `PLAN-CL-62` lands first (the edge).
- ADR rule (R11): the next free number of each directory at outline time. ADR `workflow-verify/033` is amended by deliverable 5; a new ADR takes the next free number of `pm-workflow/doc/adr/workflow-verify/` at outline time only if the keying is a decision separate from 033.
- Shipped `.properties` and `.schema.json` files stay byte-stable; no dependency or plugin is added.
- Deliverable 5: pre-1.0, no compatibility shim for the old keys; `CallGraphExpansion`, its two users and the test change together. The expansion stays context-insensitive (ADR 033); only the key changes. The fixtures are test resources of this repository; the default units are plan-marshall-mcp's and are not touched.

## Claim Labels

- OBSERVED: `InvariantId` and `CompiledInvariants` hold no `INV-AXIS-1` (`pm-workflow/.../verify/`); the specification names it (`doc/specification/workflow-dsl/04-ast-node-model.adoc:256`).
- OBSERVED: `ProjectUnitLoader` raises a `MISSING` finding for an absent project-ownable file (`UnitFinding.java:49, 136`); its change is `PLAN-CL-62` deliverable 1's.
- OBSERVED: `CompositionEvent.CONFIG_ADOPTED` exists (`CompositionEvent.java:49`) and `PlanInstanceComposer` composes it, refusing `POSITION_NOT_CONTAINED` where the position is not kept (`PlanInstanceComposer.java:248`, `CompositionResult.java:69`); the `config_drift` condition kind is a verifier-known name (`WorkflowValidator.java:145`); no class detects a changed unit digest at the handshake (owed outside).
- OBSERVED: no code names `unit_name_invalid`, `unit_not_designable`, `unit_invalid` or `no_project_to_compose` in the main sources; `PathConfinement` (`core.store`) exists for the directory check.
- OBSERVED: the specification's designable set (item 1 of `04-ast-node-model.adoc#project-owned-units`) names `phase-sanity-check.pmwf` and `sanity-check.pmwf`, which the old spec's list lacked.
- HYPOTHESIS: the registry lives in `pm-workflow/.../unit/` beside the loaders. Verify-first: `ProductRegistries.java` and `WorkflowCatalog.java` already hold registries of units; reuse one if it fits.
- HYPOTHESIS: the identifier registry's `state_id` grammar has a Java type. Verify-first: `doc/specification/identifiers/01-general-rules-and-registry.adoc#id-state-id` and `core/id/`; a missing type is built here.
- OBSERVED (deliverable 5): the states and owners of the expansion are collected with `putIfAbsent` by bare id (`pm-workflow/.../verify/CallGraphExpansion.java:130-136`), the edges are seeded with `successors.put(state.id(), targets)` (`:237`) and a call state's edges are cleared and replaced (`:253-254`).
- OBSERVED (deliverable 5): the collision is in the fixture corpus: `pm-workflow/src/test/resources/unit-fixtures/defaults/plan.pmwf:114` is a call state `finalize.hand-back` (call `phase-6-finalize entry hand_back`) and `.../finalize.pmwf:59` is a real state of the same name.
- OBSERVED (deliverable 5): users of the expansion's maps: `UnitGraph`, `CompiledInvariants` (`:378-417`, `:502-619`, the accessors with `ownerOf` at `:554` and `phaseOf` at `:619`, which look the owners up by bare id) and `DefaultPlanUnitTest.java:223-240`; no test is named `CallGraphExpansionTest`.
- OBSERVED (deliverable 5): ADR `workflow-verify/033-invariants-over-the-call-resolved-graph.adoc` states the context-insensitive reading and the owners.
- HYPOTHESIS (deliverable 5): the self-loop or the merge the old finding expected was read from the code, not run. Verify-first (a): run the expansion on the fixture corpus; the outcome decides between the fix and the pinning test.
- HYPOTHESIS (deliverable 5): the names `completed`, `handed_back` and `returned`, which the old finding listed as colliding, are terminals of the plan unit and of the phase units, not states with a call. Verify-first: list the actual duplicate keys of the corpus in the progress note.

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/InvariantId.java` — `INV-AXIS-1`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java` — the axis checks
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/DesignableUnits.java` (new) — deliverable 1
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java` — read; the adoption pinned (deliverable 2)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/InstalledUnits.java` (new) — deliverable 3
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitResolver.java` — read (`PLAN-CL-62` deliverable 1's; G-18)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitNames.java` (new) — deliverable 4
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PathConfinement.java` — read
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/CompiledInvariantsTest.java` — `INV-AXIS-1`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CallGraphExpansion.java` — the keys (deliverable 5)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/UnitGraph.java` — a user of the keys (deliverable 5)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/CallGraphExpansionTest.java` (new) — deliverable 5
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/DefaultPlanUnitTest.java` — reads the keys by bare id (deliverable 5)
- OBSERVED: `pm-workflow/src/test/resources/unit-fixtures/defaults/plan.pmwf` — read (deliverable 5)
- OBSERVED: `pm-workflow/src/test/resources/unit-fixtures/defaults/finalize.pmwf` — read (deliverable 5)
- OBSERVED: `pm-workflow/doc/adr/workflow-verify/033-invariants-over-the-call-resolved-graph.adoc` — amended (deliverable 5)
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java` — the adoption pin test (deliverable 2)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/DesignableUnitsTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/InstalledUnitsTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitNamesTest.java` (new)
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc` — compiled invariants and the expansion's keys
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc` — the designable set and the installed units
- OBSERVED: `doc/implementation-watch/workflow-dsl.adoc` — covered items deleted
- OBSERVED: `doc/plans/process-designer.adoc` — trimmed
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/recipe/RecipeRegistry.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/ExecuteInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/FinalizeInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProjectUnitLoader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/MachineUnitLoader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/HeaderJson.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/RecipeStart.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/RecipeCompositionTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/MachineOriginHeaderTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/MachineUnitLoaderTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/RecipeStartTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/recipe/RecipeRegistryTest.java`
- OBSERVED: `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-62
- Waits outside this epic: none.
- Sequencing: PLAN-CL-62 lands first; its deliverable 1 provides the levels, the unit resolver and the deferral of an absent unit that deliverables 2 and 3 read (deliverable 3 builds on the resolver, G-18). PLAN-CL-64 builds on deliverables 1, 3 and 4. Inside this plan, deliverable 5 (the key change at the accessors `:502-619`, `ownerOf` and `phaseOf` included) comes before the `INV-AXIS-1` check bodies of deliverable 1. PLAN-CL-62 lands first; deliverable 5 re-keys every expansion user in `CompiledInvariants`, including PLAN-CL-62 deliverable 4's recipe invariant.
- Overlap: `CompiledInvariants.java`, `PlanInstanceComposer.java` with PLAN-CL-62, PLAN-CL-40, PLAN-CL-42, PLAN-CL-43 (planning lanes and phases).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-63-process-designer-designable-set-and-validation.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
