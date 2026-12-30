# PLAN-SE-05: pm's rules run as a rule set of the core's verifier

epic: pm-mcp-core-shared-engine
workstream: WS-03-the-verifier
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-verify.adoc`, `workflow-dialect.adoc`; ADRs in `pm-workflow/doc/adr/workflow-verify/`. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The general rules come from the core, and pm's rules and compiled invariants run as its rule set in the same pass. Every fixture gets the verdict it gets today. pm's own general checks stay beside it until PLAN-SE-06 switches the callers. The plan shows point P2 of cui-workflow.

## Deliverables

One pull request unless a deliverable or the file limit says otherwise, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The plan parts and the compiled invariants are checks of the dialect (tests first).** The classes of PLAN-SE-04 that know a plan, `ConfigReachability` among them, Rules 4, 8 and 10, and the compiled invariants (`InvariantId`) are given to the dialect as a rule set. In the code of PLAN-SE-04 these are the ten plan checks of `verify.check` and `ConfigReachabilityCheck`, in the order of the list in `WorkflowValidator`. Rule 11 stands the other way round than the design table: `PlanCycleCheck` holds the generic rule, a cycle of states that do not rest is bounded, which the core has as `verify.cycles`, and the general `CycleBoundCheck` holds only the limit of cycles, which the core has not. The plan takes the generic half from the core and keeps the limit and the awaited event of the other cycles as rules of pm. `CallContractCheck`, general by name, asks at a `fills` clause for a task or an operator wait: that part is pm's too. Rules 13 and 14 are not in the verifier: `CompositionChecks` of `plan` holds them at the composition, and they stay there. The invariants run today as a second pass behind the rules (`CompiledInvariants.check`), with the result of the rules, the default units, the roster of the finalize steps and the findings of the pipeline as input, while a check of the core gets the unit and the units alone: the plan says how they get the rest. Each reads the unit through the projection of PLAN-SE-01, so no check is written twice. `Projection.project` needs the text, the typed frontmatter and the origin besides the unit, and a `Check` gets the unit and the lookup alone: the rule set (`Dialect.Builder.ruleSet`) is built for one verification, with these and the settled outcomes. The classes that implement `Check` stand in `dialect` (`CoreTypesStayInTheDialectTest`). An advisory of pm is a finding of the severity `WARNING` there, which refuses nothing. Baseline, configuration keys, fact kinds, schemas and entity kinds enter as today.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The known differences are decided one by one.** An outcome settled by a prune record goes through the fourth argument of `Verifier.verify` (`SettledOutcomes`, cuioss/cui-workflow#70, merged), for a state that runs an action and for a call; the outcomes of a link are not handed over, because pm settles none (PLAN-SE-09, deliverable 4). For a `job` or `composite_job` the step kind leaves an outcome without a route out (PLAN-SE-03, _Waits outside_); if this plan runs before PLAN-SE-03, it does that here. pm's rule keeps refusing an unrouted outcome that no record settles. An undeclared `lost` is left out of the outcomes by the step kind, which sees its own routes and adds it always today (`PlanStepKind.modelJobOutcomes`), and pm's rule refuses it where no default route exists. The rows of cui-workflow's `open-points.adoc` § _Where the verifier and pm's validator differ_, and one difference that page does not name (read, not run): pm admits an abort terminal that nothing reaches (`PlanExemptions.engineEntered`), the core's graph check refuses each state that nothing reaches. The default units of the tests declare none, but the specification of the plan unit does (`state plan.aborted terminal aborted failure`, state-catalogue/04), and a rule cannot take the refusal back: asked as cuioss/cui-workflow#74 point 2. PLAN-SE-01 found three more, of which the parameter written `text?` is closed by PLAN-SE-09: an exit with the name of a state, which pm admits and the core refuses (`verify.graph`; no unit of the product is named so by its specification, a unit of a project can be); and in the lane LAND the value `[retry]` for the input `actions` of the Q-Gate unit, which takes `fix` and `request_waiver`: pm never sees it, because it verifies the composed plan unit and not the composed files. For the last one the plan shows what the unit does with the value and puts the choice, the composition rule or the type of the input, to the operator, because either changes a composed text. Of the rows, the depth of calls, a call without entries, a `submit` act without parameters, a unit with very many cycles, a cycle through a call that rests and a chain of migrations get a rule of pm that restores the verdict. Where the core refuses more than pm (a bounding action whose state has no route out of the cycle; the other migrations), no rule can take it back: the plan shows whether a unit of pm is hit, and if one is, it asks `cui-workflow` and does not change the unit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **One verdict for every fixture (the measure of P2).** Over all units of the golden files of PLAN-SE-04 the new pass refuses exactly those the old one refuses, with pm's rule id and the same state (the core names the line of the step where pm names that of the state, 43:5 against 42:1 in `remediation-merge-conflict`), and reports the same advisories. The core reports under ids of its own (`verify.graph`, `verify.outcomes` and others), so pm maps them back; the map is one table with a test over all ids (`PlanRules.CORE_RULES` maps the ids of the parser alone). An id of the core covers several rules of pm (`verify.graph`, `verify.calls`, `verify.binding`), and its message is no contract; cuioss/cui-workflow#74 point 3 asks for a reason and the id of the element. Without it the table needs the place too, which does not tell the cases of `verify.calls` apart, and the plan says how it does. `PlanUnitVerifierTest` and the guide call `verify.outcomes` at `remediation-merge-conflict` a difference of the two verifiers; it comes from the registry of the test, pm refuses the unit there too, and both are corrected. A difference of the wording or of the number of findings is allowed and listed. The conformance kit runs over the 18 default units in pm's own build, and over the composed versions with their settled outcomes (`Conformance.verifies(units, baseline, settled)`). The landing states the result for P2.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:** (1) every value of `InvariantId` and `VerificationRule` is reported by a check of the dialect or by the core, which a test derives from the enums; (2) each row has a test for its verdict, or a unit-free proof that no unit of pm is hit; (3) the comparison is green for every unit of the golden files and fails when one check is taken out of the rule set.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** the checks read the projection and move to the core's model in PLAN-SE-06 with every other reader, because a second copy of about 5,000 lines of rules would have to be kept equal in between (~85 %). `callDepth` stays 5 with a rule of pm, and is not set to 4, because the runtime of pm admits five open calls (~80 %).
- **Operator decisions owed (R07):** none.
- Out of scope: switching a caller of `WorkflowValidator`; the deletion of pm's general checks.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The 100 files a review covers:** where the estimate passes them, the lane asks the operator before the first commit whether it splits the plan, along the deliverables, each part green on its own. The parts then run one after another through the lane's sections 2 to 7, each from the merged `main`; the progress file runs on, and the one landing message is filed after the last and names them all.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: A client's rule can add a finding and take none away.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 open-points.adoc:136
- OBSERVED: The verifier of the core takes further checks with their own rule ids and reports them in the same pass.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 spi/Dialect.java:384; Verifier.java:130
- HYPOTHESIS: no unit of pm is refused by the stricter rule on cycles; confirm with the list of PLAN-SE-01 deliverable 5.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: PlanUnitVerifierTest and ComposedUnitsGenericRulesTest list no verify.cycles; default units and START versions alone

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationRule.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/ConfigReachability.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/ConfigReachabilityCheck.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/InvariantId.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/AxisInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/ExecuteInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/FinalizeInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/GeneralInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/InitInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/OutlineInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/PlanInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/RefineInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/RemediationInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/SubWorkflowInvariants.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/VerifierGoldenTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitGoldenTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ComposedVersionsGoldenTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-01, PLAN-SE-04, PLAN-SE-09
- PLAN-SE-09 comes first: it hands the settled outcomes of a verification to the core and pins the findings of every fixture composition; its landing names those that are this plan's.
- Waits outside this epic, too: cuioss/cui-workflow#74, points 1 and 2 (a call that leaves out an input with a default; a state only the client enters); point 3 makes deliverable 3 simpler and is not waited for.
- Waits outside this epic: cuioss/cui-workflow#73, as for PLAN-SE-03. #70 has landed on 2026-12-30 and has the argument deliverable 2 needs, for a call too. pm's own rule for calls reads the settled outcomes from PLAN-SE-09 on.
- Read again at `f6eb2576a` (2026-12-30), with PLAN-SE-04 (#1353) and PLAN-SE-01 (#1352) on `main`. Compared with the merged #70 on 2026-12-30. To be read once more when #73 and #74 have landed.
- Overlaps: the package `dialect` with PLAN-SE-03; the two run one after the other.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-05-the-plan-rules-run-in-the-core.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
