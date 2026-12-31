# PLAN-SE-15: Verification is one pass of the core

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-verify.adoc`, `workflow-unit.adoc`, `workflow-plan.adoc`, `workflow-dialect.adoc`; ADRs in `pm-workflow/doc/adr/workflow-verify/`. R12: `WorkflowLogMessages`, only if a message changes its parameters.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The third of four plans that switch the product to the core. Every unit is verified by the core with pm's rule set, and the checks of pm read the core's model.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **Every caller of `WorkflowValidator` uses the verifier with pm's rule set (tests unchanged).** A composed version goes through the form with the settled outcomes, since `Verifier.findings` and the shorter forms take none.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The plan checks read the core's model (tests unchanged).** The checks of PLAN-SE-05 lose the projection.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The compiled invariants read the core's model (tests unchanged).** They lose the projection too, all ten classes of them.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **`WorkflowStructure` moves with them (tests unchanged).** It stands in `verify` and reads the old tree too; it names the line of each entry, which the core does not hold (cuioss/cui-workflow#74 point 6).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every test of `pm-workflow` is green, and no assertion is weakened; (1) a test finds no caller of `WorkflowValidator` outside its own tests, and the golden files of PLAN-SE-04 are met by the pass in force; (2), (3) no check of pm and no invariant reads the projection, which a test holds; (4) the structure of each fixture is the one of today, its lines included.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-30, on the operator's word to cut the plans smaller):** the switch is four plans, PLAN-SE-06, PLAN-SE-14, PLAN-SE-15 and PLAN-SE-16, in this order, and not one: 142 production and 122 test classes read the old model, far more than one review covers. A class is switched as a whole, and none reads both models. Where a switched class hands a unit to one that is not switched yet, the projection of PLAN-SE-01 stands at that call, and the later plan takes it away. The old code stays until PLAN-SE-07, and each of the four is taken back by one revert, the last one first (WFP-12).
- **Operator decisions owed (R07):** none.
- Out of scope: the general checks of pm, which stay unused until PLAN-SE-07; the engine (PLAN-SE-16); the deletion; the diagrams; the file suffix.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: 48 main classes outside the five packages and `dialect` import `workflow.ast`.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: git grep at 614279637: 48 without dialect, 54 with it
- OBSERVED: A client's rule can add a finding and take none away.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 open-points.adoc:136

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowStructure.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/ConfigReachability.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/ConfigReachabilityCheck.java`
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
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitValidation.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitResolver.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceVersions.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/`
- OBSERVED: `pm-workflow/doc/adr/workflow-verify/`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-14
- Not waited for: cuioss/cui-workflow#74 point 6 (the line of an entry); without it the text answers the line, as today.
- PLAN-KIT-16 of `pm-mcp-core-kit` lands before or starts after: both change `plan/` and the instance header.
- Overlaps: broad: it is emitted when no other plan of any epic runs in `pm-workflow`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-15-verification-is-one-pass-of-the-core.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
