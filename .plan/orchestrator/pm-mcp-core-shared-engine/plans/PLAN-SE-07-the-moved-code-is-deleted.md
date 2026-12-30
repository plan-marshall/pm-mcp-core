# PLAN-SE-07: Diagrams from the core, the moved code deleted, the documents split

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-ast.adoc`, `workflow-dsl.adoc`, `workflow-diagram.adoc`, `workflow-verify.adoc`, `workflow-engine.adoc`, `workflow-dialect.adoc`; ADRs in the directory of the package that decides. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

With every test green on the core, pm deletes what the core now holds, takes the plain Mermaid lines from it, and its specification describes the plan dialect and points to the core for the rest. This ends the move of the engine.

## Deliverables

One pull request unless a deliverable or the file limit says otherwise, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The diagrams draw a unit of the core (tests unchanged).** The Mermaid text of a unit without a phase is the core's. The grouping by phase, the forms of an instance, the table for a terminal with its four columns, the AsciiDoc tables and the positioned layouts stay pm's and read the core's model. The import of `plan` in `diagram` goes. Every golden file is byte-identical (WFP-4).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The moved code is deleted.** The model, lexer, parser and printer, the general checks, pm's interpreter (`StateWalk`, `EngineWalk` and their helpers in `engine`), the projection and what only they used; a refusal that `Projection` alone makes has its rule in the dialect by then (PLAN-SE-06). The tests of PLAN-SE-01 that compare the dialect with the old parser and printer (`PlanUnitReaderTest`, `Mutations`) lose what they compare with: their units and altered lines stay as cases with the expected rule, place and text written down. Of the nine general checks of `verify.check` two do not simply go: the core has no counterpart of `CycleBoundCheck` (the limit of cycles), and the part of `LinkFormCheck` on `consult` and `abort` is pm's; both are kept as rules of pm where PLAN-SE-05 has not done so. `GuardEvaluator` holds the port `GuardFacts`, which `WorkflowEngine.Ports` shows; the port stays. What pm keeps of `ast` and `dsl` moves to `dialect`; a package without a type goes with its guide. A test is deleted only where the core has its case; each of the others runs against the dialect, and the landing counts both. The generators of `pm-workflow:tests` build units of the core. Coverage stays above the limit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The specification is split along the core's boundary.** `doc/specification/workflow-dsl/` keeps what is a plan's: words, clauses, state kinds, the rules of pm, the invariants, the instance. What the core defines (the format, its statements, the generic rules, how a unit runs) becomes one statement of what pm requires, with a link to the released page of `workflow-core`. Watch and `Traceability.adoc` follow. No test reads the specification since PLAN-AR-36 (#1358): a test that holds a list of it as a literal names the section in a comment, and that comment follows a section that moves.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
4. **What is owed elsewhere is said.** The landing states for P1 to P4 the final result, so that `cui-workflow` can release 0.1.0; `owed-outside.adoc` names for `plan-marshall-mcp` the native build once it uses `pm-workflow` (WFP-8: nothing to register for the core) and the drift tests, which join the measure when they exist; the module structure in `plan-marshall-documentation` is read once more against the result.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:** (1) every golden file of `WorkflowDiagramGeneratorTest` is byte-identical; (2) `pm-workflow` holds no lexer, no parser of a statement and no interpreter; the golden files of PLAN-SE-02 and PLAN-SE-04 are met without the old code; the landing names the lines deleted and added; (3) every rule and every production has one home, and no link is dead; (4) the rows and the statement exist.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** the deletion is a plan of its own and comes after the switch has landed, because until then the way back is one revert (WFP-12).
- **Operator decisions owed (R07):** none.
- Out of scope: the file suffix; new behaviour of the core.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The 100 files a review covers:** where the estimate passes them, the lane asks the operator before the first commit whether it splits the plan, along the deliverables, each part green on its own. The parts then run one after another through the lane's sections 2 to 7, each from the merged `main`; the progress file runs on, and the one landing message is filed after the last and names them all.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: Of the golden files of the diagrams the core can draw one, `diagram-fixture.mmd`.
  - verdict: corroborated | checked_at: f6eb2576a | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: cui-workflow@280eeb8 pm-design.adoc:78-82
- OBSERVED: No test opens a file of the specification; `ReservedKeywordsTest` and others hold their lists as literals and name the section in a comment.
  - verdict: corroborated | checked_at: f6eb2576a | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: DocumentReadScanTest in each module; GrammarProductionsHaveAPlaceTest holds its 78 names as a list

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/ArgSource.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/CallFrame.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/CallValue.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/DecisionDeclaration.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/GuardExpr.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/GuardResult.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/GuardSpec.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/InputDecl.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/InputType.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/InstanceHeader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/InstanceInputs.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/LandingSteps.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/LinkAction.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/LinkForm.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/LinkRelation.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/LinkSpec.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/OutcomeTransition.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/ParamSpec.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/ParamType.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/Phase.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/ReservedKeywords.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/ResultGuard.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/SourceLocation.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/StateBehavior.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/StateMigration.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/StateNode.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/StepCompletion.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/StepCompletionStatus.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/TerminalOutcome.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/UnitFrontmatter.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/UnitOrigin.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/UnitType.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/ValueDeclaration.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/WorkflowDefinition.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/WorkflowScope.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/package-info.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/AsciiDocTableRenderer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/AsciiTableRenderer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/DiagramFormWriter.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/InstanceAnnotations.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/InstanceAsciiDocTableRenderer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/InstanceAsciiTableRenderer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/InstanceMermaidRenderer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/LayoutDirection.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/LayoutForm.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/LayoutGraph.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/LayoutResult.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/MermaidRenderer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/PositionedLayout.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/StateKind.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/StateTransitions.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/TextWidth.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/UnitLayoutGraph.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/WorkflowDiagramGenerator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/package-info.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/Diagnostic.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/GrammarClause.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/GuardKind.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/InstanceHeaderReader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/ParseResult.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/RefusalRule.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/Token.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/UnitFrontmatterReader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/UnitLimits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowLexer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowParser.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowPrinter.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/package-info.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/ConfigCondition.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/StateWalk.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EngineWalk.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/CallStack.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/GuardEvaluator.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/WorkflowDiagramGeneratorTest.java`
- OBSERVED: `doc/specification/workflow-dsl/01-grammar.adoc`
- OBSERVED: `doc/specification/workflow-dsl/02-units-jobs-decisions.adoc`
- OBSERVED: `doc/specification/workflow-dsl/03-reference-excerpt.adoc`
- OBSERVED: `doc/specification/workflow-dsl/04-ast-node-model.adoc`
- OBSERVED: `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc`
- OBSERVED: `doc/specification/workflow-dsl/07-loop-back-diagrams-verification.adoc`
- OBSERVED: `doc/specification/workflow-dsl.adoc`
- OBSERVED: `doc/implementation-watch/workflow-dsl.adoc`
- OBSERVED: `AGENTS.md`
- OBSERVED: `pm-workflow/README.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-ast.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-dsl.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-diagram.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-dialect/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-06
- Waits outside this epic: none that blocks. PLAN-CL-121 of `pm-mcp-core-closure`, deliverable 5 (c), shows `depends_on_config` in the Mermaid diagram; the diagram of the core draws no clause (cuioss/cui-workflow#74, _Smaller_). If it has landed and the core has no way for it, the Mermaid text of a unit without a phase stays pm's, and deliverable 1 says so.
- Overlaps: the specification of the workflow DSL with any plan that changes the grammar.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-07-the-moved-code-is-deleted.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
