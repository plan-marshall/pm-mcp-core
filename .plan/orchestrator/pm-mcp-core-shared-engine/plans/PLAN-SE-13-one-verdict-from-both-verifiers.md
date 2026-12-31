# PLAN-SE-13: One verdict from both verifiers

epic: pm-mcp-core-shared-engine
workstream: WS-03-the-verifier
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `60b736b` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `60b736b` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-verify.adoc`, `workflow-dialect.adoc`; ADRs in `pm-workflow/doc/adr/workflow-verify/`. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The general rules come from the core. Every fixture gets the verdict it gets today, with pm's rule id: the known differences between the two verifiers are decided one by one, and a comparison over all units of the golden files shows the result. The plan shows point P2 of cui-workflow.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **A settled outcome is no finding (tests first).** An outcome settled by a prune record goes through the fourth argument of `Verifier.verify` (`SettledOutcomes`, cuioss/cui-workflow#70, merged), for a state that runs an action and for a call; the outcomes of a link are not handed over, because pm settles none (PLAN-SE-10, deliverable 5), and a step state is answered by its step kind (PLAN-SE-12, deliverable 3). pm's rule keeps refusing an unrouted outcome that no record settles.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Rules of pm restore a verdict the core does not give (tests first).** Of the rows of cui-workflow's `open-points.adoc` § _Where the verifier and pm's validator differ_, the depth of calls, a call without entries, a `submit` act without parameters, a unit with very many cycles, a cycle through a call that rests and a chain of migrations get a rule of pm that restores the verdict. **The arguments of a call are a further row, which that page does not name:** since the resolver binds every input (PLAN-SE-11, deliverable 4), the core admits a call that leaves out a required input without default and fallback, and a `slot.<name>` that is not declared or whose type does not fit; it also admits a literal for a `text`, `commit_message`, `path` or `list<path>` input and an empty list. pm refuses each in `CallContractCheck`, and those parts stay rules of pm.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Where the core refuses more than pm, the plan shows whether a unit is hit.** No rule can take a refusal back. (a) A bounding action whose state has no route out of the cycle; the other migrations. (b) An exit with the name of a state, which the core refuses (`verify.graph`) unless the state is a terminal whose outcome is that exit; pm admits every one. No unit of the product is hit by its specification, a unit of a project can be. The abort terminal that nothing reaches is no case any more (PLAN-SE-09, deliverable 4). If a unit of pm is hit, the plan asks `cui-workflow` and does not change the unit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The ids of the core are mapped back to pm's rules (tests first).** The core reports under ids of its own (`verify.graph`, `verify.outcomes` and others), and one id covers several rules of pm. Each finding of a generic rule names its case and what it is about (`Finding.cause`, one of `VerifyCauses`, and `Finding.element`, cuioss/cui-workflow#74), so the map is one table from rule and cause to pm's rule, with a test over every constant of `VerifyCauses`: a new one fails it. The findings of the parser carry no cause; for them `PlanRules.CORE_RULES` stays. No message is read.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **One verdict for every fixture (the measure of P2).** Over all units of the golden files of PLAN-SE-04 the new pass refuses exactly those the old one refuses, with pm's rule id and the same state, taken from `Finding.element` (for a finding about a name of the header it is that name, and the core names the line of the step where pm names that of the state, 43:5 against 42:1 in `remediation-merge-conflict`), and reports the same advisories. `PlanUnitVerifierTest` and the guide call `verify.outcomes` at `remediation-merge-conflict` a difference of the two verifiers; it comes from the registry of the test, pm refuses the unit there too, and both are corrected. A difference of the wording or of the number of findings is allowed and listed. The conformance kit runs over the 18 default units in pm's own build, and over the composed versions with their settled outcomes (`Conformance.verifies(units, baseline, settled)`). The landing states the result for P2.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester

**Done when:** (1), (2) each row has a test for its verdict that fails without the change; (3) each case has a test for its verdict, or a unit-free proof that no unit of pm is hit; (4) every value of `InvariantId` and `VerificationRule` is reported by a check of the dialect or by the core, which a test derives from the enums; (5) the comparison is green for every unit of the golden files and fails when one check is taken out of the rule set.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** `callDepth` stays 5 with a rule of pm, and is not set to 4, because the runtime of pm admits five open calls (~80 %).
- **Operator decisions owed (R07):** none.
- Out of scope: switching a caller of `WorkflowValidator` (PLAN-SE-15); the deletion of pm's general checks (PLAN-SE-07).
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: A client's rule can add a finding and take none away.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@60b736b open-points.adoc:136
- HYPOTHESIS: no unit of pm is refused by the stricter rule on cycles; confirm with the list of PLAN-SE-01 deliverable 5.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: PlanUnitVerifierTest and ComposedUnitsGenericRulesTest list no verify.cycles; default units and START versions alone
- OBSERVED: `CallContractCheck` refuses a required input that a call omits, an undeclared or unfitting slot, a literal for a typed input and an empty list; the core refuses none of them for an input the dialect binds, or for a value of a type of the dialect.
  - verdict: corroborated | checked_at: 9799d9192 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: CallContractCheck.java:264-450; InputDecl.java:44; cui-workflow@60b736b CallsCheck.java isOwed, fits; Fit.java fits(ArgValue, InputType)

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-verify/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationRule.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/VerifierGoldenTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitGoldenTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ComposedVersionsGoldenTest.java`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-05, PLAN-SE-12
- Waits outside this epic: none. cuioss/cui-workflow#74 has landed (`60b736b`).
- Compared with the merged #70, #73 and #74 (`60b736b`) and with `main` at `9799d9192` on 2026-12-31: read, not run.
- Overlaps: the package `dialect` and its guide with PLAN-SE-11 and PLAN-SE-03; they run one after the other, in any order.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-13-one-verdict-from-both-verifiers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
