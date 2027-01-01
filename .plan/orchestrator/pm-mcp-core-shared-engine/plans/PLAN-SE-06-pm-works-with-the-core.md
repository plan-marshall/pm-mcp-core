# PLAN-SE-06: pm works with the core: loading and composing

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `60b736b` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `60b736b` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-unit.adoc`, `workflow-plan.adoc`, `workflow-dialect.adoc`; ADRs in the directory of the package that decides. R12: `WorkflowLogMessages`, only if a message changes its parameters.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The first of four plans that switch the product to the core. The loaders, the instance store and the composition read, build and print units of the core. Everything behind them still gets the old model through the projection.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The loaders read with the dialect (tests unchanged).** The package `unit`: a refusal keeps pm's rule id, place and log message. A unit of another format is a finding of the dialect with one rule id for an older and one for a newer format; the loaders give the answers of today from them (`plan.format-outdated` and `plan.format-newer`, PLAN-SE-09). Today's are: format 0 is refused by the parser as `STRUCTURE`, so `FORMAT_OUTDATED` is never given; a newer format gives `FORMAT_NEWER` at the header line, where the dialect names the number, in `UnitValidation`, `ProjectUnitLoader` and `MachineUnitLoader`; and `UnitValidation.Result` carries the unit that was read, which the core does not give for a newer format. Rule and place stay as they are; the plan shows who reads that unit before it is left out. Two differences of PLAN-SE-01 get a case here: `do setup . proceed ()` is read where pm refuses it; the column of a refusal of the projection is the start of the construct, and a text with two defects may be refused for the later one (guide, _Places_).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The instance store reads and prints with the dialect (tests unchanged).** `PlanInstanceStore`, `ComposedUnit`, `PlanInstanceVersions` and `ReplanDeclarations`: a stored instance text is byte-identical, so its digest is too. PLAN-SE-10 closes the blanks of the printed text and the characters only the core refuses, PLAN-SE-09 the gaps of cuioss/cui-workflow#73; this plan reads their landings for what is left.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **An order has one definition, and what only pm refuses is a rule of the dialect.** The order of the frontmatter (`Canonical` beside `WorkflowPrinter`) and that of the clauses (`Canonical` and `Projection`) become one definition each, as PLAN-SE-01 promised its reviewer. What `Projection` refuses and the core does not (order and number of the clauses, the form of a guard, reserved words) stays as a rule of the dialect.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The composition works on the core's model.** Pruning, the rules of the composition, the landing steps and the units of an instance (`PlanInstanceComposer` first) read and build units of the core. The composed text of each lane and variant is byte-identical. From here on `CoreTypesStayInTheDialectTest` lists the packages that are switched beside `dialect`; the guard of the build that keeps the core inside `pm-workflow` stays.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **A unit without a route is refused (tests first).** A state, an act or a call that a prune leaves without any route can stand in the model of the core and passes its verifier, while its text is refused by both parsers: the composition refuses such a unit, or reads its printed text back before it hands it on.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:** every test of `pm-workflow` is green, and no assertion is weakened; (1) each refusal of the loaders has the rule id, place and log message of today, and the two differences have their cases; (2), (4) the golden files of PLAN-SE-02 and PLAN-SE-04 are met, and every stored and composed text is byte-identical; (3) each order stands in one place, and a test fails for a clause out of order; (5) the case fails without the change; `pm-core`, `pm-runtime` and the providers are unchanged.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-30, on the operator's word to cut the plans smaller):** the switch is four plans, PLAN-SE-06, PLAN-SE-14, PLAN-SE-15 and PLAN-SE-16, in this order, and not one: 142 production and 122 test classes read the old model, far more than one review covers. A class is switched as a whole, and none reads both models. Where a switched class hands a unit to one that is not switched yet, the projection of PLAN-SE-01 stands at that call, and the later plan takes it away. The old code stays until PLAN-SE-07, and each of the four is taken back by one revert, the last one first (WFP-12).
- **Operator decisions owed (R07):** none.
- Out of scope: the other readers of a unit (PLAN-SE-14); the verification (PLAN-SE-15); the interpreter in force (PLAN-SE-16); the deletion; the diagrams; the file suffix.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: 48 main classes outside the five packages and `dialect` import `workflow.ast`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: git grep at 4d3f4aab5: 48 without dialect, the same classes as at 614279637
- OBSERVED: The digest of a sub-unit is taken of its text, so a text that prints differently would change the header of an instance.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: UnitResolver.java:285-295; PlanInstanceStore.java:110,148; UnitValidation.java changed in two import lines alone since f6eb2576a
- HYPOTHESIS: the tests that build a `WorkflowDefinition` by hand can take a unit from its text instead; count them at outline (164 test classes named a type of the old packages at `c433e025b`, and more do now).
  - verdict: unverifiable | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: a trial at the outline settles it; at 4d3f4aab5 five test classes build the tree by hand: AstNodeModelTest, UnitLayoutFixtures, AstWithoutLocations, WorkflowParserTest, WorkflowPrinterTest

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/DefaultUnitLoader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/MachineUnitLoader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProjectUnitLoader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitResolver.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitValidation.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitPlacement.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/InstalledUnits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/BuildingBlockCatalogue.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/DesignableUnits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProductRegistries.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitFinding.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitLoadResult.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceStore.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceVersions.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ComposedUnit.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstancePruner.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRules.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRule.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/LandingStepComposition.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstanceUnits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstance.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRequest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/HeaderJson.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/HeaderSchemaCheck.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanDeclarations.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-03, PLAN-SE-09, PLAN-SE-10, PLAN-SE-13
- The evidence that the core carries a plan (P1 to P4: PLAN-SE-03 and PLAN-SE-13) stands before the first switch.
- PLAN-KIT-16 of `pm-mcp-core-kit` lands before or starts after: both change `plan/` and the instance header.
- PLAN-SE-12 moves `VerificationContext` from `unit` to `verify`; the units of a version are read through `engine/VersionUnits`, of which `plan/InstanceUnits` is an empty extension since #1361.
- Overlaps: broad: it is emitted when no other plan of any epic runs in `pm-workflow`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-06-pm-works-with-the-core.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
