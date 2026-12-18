# PLAN-CL-62 landing — unit levels and recipes: the machine level, the recipe descriptor, registry and composition, the recipe start

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1068

PR #1068, merge commit `120c9cd98` (squash through the merge queue, 2026-12-18T22:11:46Z). Lane plan id: `rb-cl-62-unit-levels-and-recipes`. Five deliverables, all reported met (`deliverables_done=5` of 5). Review gate re-read: 0 unresolved threads, 0 of 1 body finding handled against the lane's 1 of 1; every review of the PR predates the merge (the last at 2026-12-18T15:36Z against a merge at 22:11Z), so the difference is not reproduced. Sonar is `undecidable` on a merged PR; the lane reports 0 open new-code issues, gate OK, coverage 90.4 %. `total_tokens` and `plugin_version` are `unknown` again (R09 watch).

Analysis: one read-only level-3 leaf over the merge (no build, 65 reads), then the orchestrator re-read the verifier's early returns, the composer's applicability rule and the registry's directory check at `120c9cd98`. The surface diff is 57 files against 31 declared.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 three levels, one resolver | **shipped as a library** | `MACHINE` level, `UnitResolver`, `MachineUnitLoader`, `MachineUnitStore`, header round trip of `machine`; an absent project file no longer raises `MISSING`; no production caller of any of them in this repository |
| D2 recipe descriptor | **shipped** | 37-character key bound, `lane` and `skill_uri` refused, unknown members refused, parity test (the schema file still lists the two refused members; the test subtracts them) |
| D3 recipe registry | **shipped as a library** | three sources, a project recipe replaces a machine one, half recipes and a built-in key at the machine level refused; the workflow text is never parsed at load |
| D4 recipe composition | **shipped, but not as the spec describes it** | the composer already composed any root; the real work is in the verifier (`CompiledInvariants.applies`, early returns in INV-EXEC-2 and INV-FIN-4) and the no-route rule landed in `WorkflowValidator` instead of the declared `CompiledInvariants` |
| D5 recipe start | **shipped as a library** | parameter checks, id grammar (7+37+1+19), re-check order and one port call; `RecipePlanCreationPort` has no implementation here |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf, a full ship, 57 files, five deliverables.
- **Verdict:** layer 1 holds except for D4's description; layer 2 finds nothing wired (every new type is a library until the assembly calls it); layer 3 has one arguable major and a security minor. 0 blockers.

### Layer 1 — Specified

Every deliverable's Done-when has a test that names it. The spec's premise that the composer's root "is the constant `plan`" (`:120`) was inaccurate (`PLAN_UNIT` at `:122`, used for positions); the lane's hypothesis "D4 needs only a root other than plan — confirmed" is misleading, because the composer already composed any template.

### Layer 2 — Implemented

`UnitResolver`, `MachineUnitLoader`, `MachineUnitStore`, `RecipeRegistry`, `RecipeStart` and the 5-argument `ProjectUnitLoader` constructor have no production caller in `*/src/main`; `configUnits()` feeds no configuration hash. The assembly wiring is owed to `plan-marshall-mcp` and is in no register row yet (carried by PLAN-CL-63 deliverable 6 (g)).

### Layer 3 — Correct

- **Major (arguable), F1:** INV-EXEC-2 and INV-FIN-4 return early when the expanded call graph lacks `phase-5-execute` or `phase-6-finalize` (`ExecuteInvariants.java:172`, `FinalizeInvariants.java:162`), and `applies` skips every phase-bound invariant of a recipe whose graph lacks the phase (`CompiledInvariants.java:247-275`). Re-read. A recipe unit is verified alone and the shared plan phases supply execute and finalize at composition, so for a recipe this may be the design; for a project or machine replacement of the `plan` unit the early returns let an omitted execute or finalize pass, and `recipeWithoutExecuteKeepsDirectCommitProhibition` pins the omission as accepted. Whether another invariant still catches a `plan` unit without execute is unchecked.
- **Security minor, F10:** `RecipeRegistry.requireReadableDirectory` checks only the last path component for a symlink (`RecipeRegistry.java:232-236`, re-read); a symlinked `.marshall` in a cloned repository redirects `.marshall/recipes` out of the checkout, where `ProjectUnitLoader` confines `.marshall/config` with `PathConfinement`. `MachineUnitStore` is sound (simple-name check, no-follow, size bound before read, strict UTF-8).
- **F3:** a refused machine or project load carries empty units; the public three-map `UnitResolver` constructor and the `Map` parameter of `ProjectUnitLoader` accept them, so a caller that skips `UnitResolver.of` falls back to the next level silently. The refusal is an `IllegalArgumentException`, not a value.
- **Minors:** the resolver digest hashes the printed unit and not the file text (F4); `HeaderJson.origin` maps an unknown origin to DEFAULT (F5); `MachineUnitLoader` logs nothing and reports three refusal kinds as `MISSING` (F6); the registry never parses a recipe workflow at load (F7); the composition test puts one object at all three levels and one assertion is relational (F8, F9); the creation re-check uses `find` and not `offered(activeDomains)` and the title is unvalidated (F11); the 4-argument constructor and the old `compose(request)` overload are shims against the pre-1.0 rule (F14).
- **Refuted lane claims:** the failing runs at `820d9a5c` for D1, D2, D3, D4.1, D4.2 and D5 are compile errors (none of the new classes existed there), so they show nothing about the clause; only D4.3 can fail behaviourally. D4 "met" is silent about the early returns, and "the effective configuration lists its units" is met only as an unwired value. The gate rewrites are in the merged diff and not "post-merge".

### Surface

57 files against 31 declared. Undeclared and needed: the ADR and developer documents the spec's own documentation clause asks for, the test classes that stand in for the declared `PlanInstanceComposerTest` (`UnitResolverTest`, `MachineUnitLoaderTest`, `MachineOriginHeaderTest`, `RecipeCompositionTest`, `RecipeRouteRefusalTest`, `ProjectStepBindingTest`, `AstNodeModelTest`, `PlanInstanceHeaderTest`) and both `generated-builder-refusal-exceptions.txt` files. Undeclared main code: `ExecuteInvariants`, `FinalizeInvariants`, `WorkflowValidator`, `RecipePlanCreationPort`. Pre-commit gate rewrites outside the plan: `ProjectConfigurationSchemaParityTest` and three `pm-provider-github` test files (import and indentation only). Declared and untouched, none leaves a clause unbuilt: `HeaderSchemaCheck` (origins derive from `UnitOrigin.values()`), `PlanInstanceComposerTest`, `CallGraphExpansion` (declared "not surface"), `UnitFinding`, `recipe-descriptor-v1.schema.json` (byte-stable by the spec).

## Placement

All majors and minors are placed in the staged plan PLAN-CL-63 as deliverable 6 (now 6 deliverables): the verifier early returns, the registry confinement, the refused level as a value, the tests that cannot fail with the red evidence, the minors and the register row for the assembly wiring. Nothing is left unowned.
