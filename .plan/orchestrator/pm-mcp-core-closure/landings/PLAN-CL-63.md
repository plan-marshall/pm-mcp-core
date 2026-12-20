# Landing Analysis: PLAN-CL-63 — Process designer: the designable set, validation and confined names

epic: pm-mcp-core-closure
workstream: WS-06-process-designer
pr: #1110 (merged by the merge queue as 19ea739759236c4088484e620a7a5482ee8034f7, 2026-12-20)

> Landing record for PLAN-CL-63, a runbook-lane run (sender `rb-cl-63-process-designer-designable-set-and-validation`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1110 merged; the merge is 79 files. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version`. Open Defect of the lane.
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `steps` all `done`, `self-review:clear`. `deliverables_done=6` of 6. Review numbers (0 unresolved, Sonar 0 open) are the lane's own, **not re-verified**.

## Surface delta (declared 39, realized 79)

`expansion_detected`: 44 added, 4 declared paths not in the merge.

- **Missing (4), none matters:** `PathConfinement.java` (labelled "read", used unchanged), `UnitGraph.java` (an opaque string-keyed graph that needed no edit, yet the PR body and the landing message say "UnitGraph updated", which the diff does not bear out), `plan.pmwf` and `finalize.pmwf` fixtures (labelled "read", the collision is already in them).
- **Added (40 not explained by a deliverable):** mostly the D5 re-keying consequence, ADRs and docs, the D6 loader and recipe changes; the only logic files outside the declared surface are `ChatUnitContract.java` and `PlanFacts.java` (both now read the shared registry). The deletion of `PM-WATCH-DSL-39` is supported by existing tests (`CompiledInvariantsTest.java:949`, `:1004`).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 designable set and INV-AXIS-1 | shipped, two clauses weaker than the wording | `DesignableUnits`, `AxisInvariants` registered at `CompiledInvariants.java:384`; violations for landing, method and asking tested; "after every check and review" is enforced only through step-completion order, "keeps INV-EXEC-2" is not applied in the axis check |
| D2 adoption pin | shipped, met by form (the spec allows it) | `PlanInstanceComposerTest$Adoption`; production unchanged |
| D3 installed-units read model | shipped | `InstalledUnits` reads the resolver; machine scope excludes project rows; digest equals the header digest |
| D4 confinement and refusals | shipped, soft spots | `UnitNames` grammar and refusal order, link tests; soft spots below |
| D5 call-graph keys by unit and state | shipped | `CallGraphExpansion` keys, collision test reproduces and separates `finalize.hand-back`; residual bare-id lookups remain (L3-3) |
| D6 PLAN-CL-62 leftovers (a)-(g) | shipped, (e) partial | (b) (c) (d) (f) (g) met; (a) is a process claim; one named test cannot fail for its stated reason (L2-2) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`), reading at `19ea73975`: no build, no test run, no write.
- **Verdict:** layer 1 sound; layer 2 partial; layer 3 defects, **no blocker and no major**. The orchestrator **re-read** `UnitNames.java:196-216`, `AxisInvariants.java:96-108` and `:176-184`, `DesignableUnits.java:80-112`, `RecipeRegistryTest.java:306-332` and the `git grep` of the new types' callers in `src/main` (only `ChatUnitContract.java:77` references `DesignableUnits`). The remaining points are the leaf's reading.

### Layer 1 — Specified

- **L1-1** Spec item 6 requires every unit name to follow the `state_id` grammar (segments of at most 32), but a recipe key may have 37 characters; the code uses the recipe-key grammar for `Kind.RECIPE` (ADR 015). The spec premise is inconsistent and the code deviates from its literal wording.
- **L1-2** The cited `PlanInstanceComposer.java:248` is stale (now `:300`). `UnitGraph` needed no edit.
- The matched control "the shipped default variants pass" is shown only for the three fixtures this plan wrote; the other five closed variants live in `plan-marshall-mcp`.

### Layer 2 — Implemented

- **L2-1** `InstalledUnits`, `UnitNames`, `DesignableUnits` (only through the test-only `ChatUnitContract`), `RecipeStart` and `UnitResolver.of` have no production caller in this repository; `owed-outside.adoc:660` and the new row at about `:1237` cover the routes and the assembly wiring but not these types one by one. Placing is PLAN-CL-64. No new placement.
- **L2-2 (minor)** `RecipeRegistryTest.builtInWorkflowNeverResolvedByLevel` (`:309-325`) writes recipes under other keys and never places a copy of the built-in's key at a level, so it passes even if the registry resolved by level; `compiledKeyAtMachineRefused` (`:333`) is the real guard. The test named recipe-without-execute still says `...KeepsDirectCommitProhibition` while pinning the refusal.
- **L2-3 (minor)** `DesignableUnits` Javadoc claims one source of the designable set, but the three loaders take their `unitFiles` from the caller; the restated ids (`replan`, `adjudicate.decisions`, `git.commit_and_push`, the remediation prefix) duplicate constants in `DeclarationBounds` and `CompiledInvariants`.

### Layer 3 — Correct

- **L3-1 (minor) The directory check in `UnitNames` is self-referential.** The canonical file path is compared with the canonical directory path (`UnitNames.java:205-214`), so a symlinked `.marshall/config` or `recipes` directory that resolves to another directory still inside the root is accepted and the unit is written there; only links that leave the root are caught (`UnitNamesTest.java:241`). Leaf reading, partly re-read.
- **L3-2 (minor)** Two names can address one file: `canonicalStem` maps `.`, `_` and `-` to `-` (`DesignableUnits.java:83-112`), so `remediation.a_b` and `remediation-a-b` place to the same file. ADR 015 states this and defers it to PLAN-CL-64. `place` has no size bound while the loaders refuse an oversize unit and a refused machine load refuses every project load. `confine` throws `IllegalArgumentException` for `Level.COMPILED` after the name checks, against the "values, never exceptions" Javadoc. A first placement on a not-yet-created base is refused as `unit_name_invalid` with a misleading detail. For `Kind.RECIPE` only compiled recipe keys are consulted, so a recipe key equal to a unit id passes.
- **L3-3 (minor)** After the D5 re-key, residual bare-id lookups remain (`returnsThrough` and `ordered()` via the first state with a local id); the terminals `completed`, `handed_back`, `returned` exist in both `plan.pmwf` and `finalize.pmwf`, so the first match can be the plan unit's terminal. Whether any verdict flips is not shown by reading, and no test drives a violation through a duplicated local id.
- **L3-4 (minor)** `orderingOnly` allows any `AutoStep` in a method or asking variant and restricts only the commit and push primitives (`AxisInvariants.java:100-105, 176-184`); whether another rule confines other primitives is not shown.
- **L3-5 (info)** A refused machine load is logged twice (`MACHINE_UNIT_REFUSED`, then `PROJECT_UNIT_REFUSED`).

### Conformance

Deviates: `AxisVariants` is a hand-written final class and not `@UtilityClass`; the four new test classes carry `@EnableGeneratorController` without a single `Generators.` use; the landing message's "UnitGraph updated". Conforms: `Optional` only as return, `@Builder`, log holders with `INFO 3` and `WARN 103` documented and asserted, no Mockito, no deprecation shim, Traceability and ADRs present, no POM change.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`.

## Routing

No major, so no deliverable is placed. The minors in L3-1 and L3-2 concern `UnitNames.place` and `remove`, which PLAN-CL-64 (the placing plan, now admitted) builds on; PLAN-CL-64 is told through the `epic.md` entry rather than a new deliverable. Everything else stays here.

## Reconciliation actions

Row stamped (`pr 1110`, this landing, `rb-cl-63-process-designer-designable-set-and-validation`), `shipped`, archived; inbox message archived; `epic.md` Open Defect entry written. PLAN-CL-64's dependency on PLAN-CL-63 is satisfied.
