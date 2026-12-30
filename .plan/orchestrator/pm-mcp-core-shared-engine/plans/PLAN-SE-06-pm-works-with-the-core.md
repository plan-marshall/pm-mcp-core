# PLAN-SE-06: pm reads, verifies and runs its units with the core

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-unit.adoc`, `workflow-plan.adoc`, `workflow-engine.adoc`, `workflow-verify.adoc`, `workflow-dialect.adoc`; ADRs in the directory of the package that decides. R12: `WorkflowLogMessages`, only if a message changes its parameters.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Reading, verifying and running are switched to the core, and every reader of a unit outside the old packages reads the core's model. After this plan nothing in the product calls pm's own parser, general checks or interpreter. They are still there, so that the way back is one revert.

## Deliverables

One pull request unless a deliverable or the file limit says otherwise, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The loaders and the instance store read and print with the dialect (tests unchanged).** `unit`, `PlanInstanceStore`, `ComposedUnit`, `PlanInstanceComposer`, `PlanInstanceVersions` and `ReplanDeclarations`. A refusal keeps pm's rule id, place and log message; a stored instance text is byte-identical, so its digest is too. PLAN-SE-09 closes the blanks of the printed text and the characters only the core refuses; this plan reads its landing for what is left. Two differences of PLAN-SE-01 get a case here: `do setup . proceed ()` is read where pm refuses it; the column of a refusal of the projection is the start of the construct, and a text with two defects may be refused for the later one (guide, _Places_). The gaps of cuioss/cui-workflow#73 are closed by PLAN-SE-09. A unit of another format is a finding of the dialect with one rule id for an older and one for a newer format; the loader gives the two answers of `UnitValidation` from them. What `Projection` refuses and the core does not (order and number of the clauses, the form of a guard, reserved words) stays as a rule of the dialect. The order of the frontmatter (`Canonical` beside `WorkflowPrinter`) and that of the clauses (`Canonical` and `Projection`) become one definition each, as PLAN-SE-01 promised its reviewer.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The composition works on the core's model.** Pruning, the rules of the composition, the landing steps and the units of an instance read and build units of the core. The composed text of each lane and variant is byte-identical. A state, an act or a call that a prune leaves without any route can stand in the model of the core and passes its verifier, while its text is refused by both parsers: the composition refuses such a unit, or reads its printed text back before it hands it on.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The other readers of a unit read the core's model.** The process tree, its states and events, waits, time line and counters of `plan`; `ChatUnitContract` and `NarrativeLines`; `QuestionContinuation`; the units of `decision`; `RoleUse` and `ModelCaller` of `model`; `LandingMessage`; `InputValidator`. One typed reader in `dialect`, built on `Steps` and `Clauses` of PLAN-SE-01, answers what they ask of a step or a clause (the job, the roles, the question class, the completed step), so that no caller takes tokens apart.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **Verification is one pass of the core, and the checks read its model.** `CoreTypesStayInTheDialectTest` ends with deliverable 2, because the readers name the core from there on; the guard of the build that keeps the core inside `pm-workflow` stays. Every caller of `WorkflowValidator` uses the verifier with pm's rule set; a composed version goes through the form with the settled outcomes, since `Verifier.findings` and the shorter forms take none. The plan checks and the invariants lose the projection. `WorkflowStructure` (`verify`) reads the old tree too and moves with them; it names the line of each entry, which the core does not hold (cuioss/cui-workflow#74 point 6).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The engine runs on the core.** The interpreter of PLAN-SE-03 is the one in force, and the public methods, events and steps of `WorkflowEngine` stay. A plan stored by the old interpreter in the middle of a run, one for each way to stand still (waiting, paused, with a condition, held at a call), goes on with the new one.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every test of `pm-workflow` is green, and no assertion is weakened; the golden files of PLAN-SE-02 and PLAN-SE-04 are met; a test finds no import of the old parser, printer, general checks and interpreter outside their own packages and `diagram` (it names classes, not packages, because the general and the plan checks share `verify.check`, and the old interpreter and `WorkflowEngine` share `engine`); the stored plans of deliverable 5 go on with the status the old interpreter would have written; `pm-core`, `pm-runtime` and the providers are unchanged.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** one plan and not two, because a half switch leaves both models in the same callers (~75 %). If the 100 files a review covers force a split, the cut is behind deliverable 2.
- **Operator decisions owed (R07):** none.
- Out of scope: the deletion; the diagrams; the file suffix.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The 100 files a review covers:** where the estimate passes them, the lane asks the operator before the first commit whether it splits the plan, along the deliverables, each part green on its own. The parts then run one after another through the lane's sections 2 to 7, each from the merged `main`; the progress file runs on, and the one landing message is filed after the last and names them all.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: 48 main classes outside the five packages and `dialect` import `workflow.ast`.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: git grep at 614279637: 48 without dialect, 54 with it
- OBSERVED: The digest of a sub-unit is taken of its text, so a text that prints differently would change the header of an instance.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: UnitResolver.java:285-295; PlanInstanceStore.java:110,148; UnitValidation.java changed in two import lines alone since f6eb2576a
- HYPOTHESIS: the tests that build a `WorkflowDefinition` by hand can take a unit from its text instead; count them at outline (164 test classes named a type of the old packages at `c433e025b`, and more do now).
  - verdict: unverifiable | checked_at: f6eb2576a | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: a count and a trial at the outline settle it; five test classes build the tree by hand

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
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/VerificationContext.java`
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
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessLayout.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessStates.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessTree.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ProcessEvents.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanTimeline.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CatalogueWaits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanCounters.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanFacts.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/LanePhases.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/DiffSummary.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/BoundArgument.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRequest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/HeaderJson.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/HeaderSchemaCheck.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ProcessNode.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/UnitReference.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatUnitContract.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NarrativeLines.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/question/QuestionContinuation.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/AdjudicationUnit.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/AdjudicationRecord.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/CalibrationCheck.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/QuorumAvailability.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/QuorumCalibrationRun.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/QuorumCalibrationValidity.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/RoleUse.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/ModelCaller.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/LandingMessage.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/input/InputValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/VersionUnits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EngineWalk.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanDeclarations.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EntityAddressResolver.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/`
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-engine.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-03, PLAN-SE-05, PLAN-SE-09
- Waits outside this epic: cuioss/cui-workflow#73 (#70 has landed on 2026-12-30), through PLAN-SE-03 and PLAN-SE-05. PLAN-KIT-16 of `pm-mcp-core-kit` lands before or starts after: both change `plan/` and the instance header.
- PLAN-SE-03 moves `VerificationContext` from `unit` to `verify`; the units of a version are read through `engine/VersionUnits`, of which `plan/InstanceUnits` is an empty extension since #1361.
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
