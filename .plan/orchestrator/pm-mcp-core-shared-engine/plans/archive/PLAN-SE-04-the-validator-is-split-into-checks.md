# PLAN-SE-04: The validator is split into checks

epic: pm-mcp-core-shared-engine
workstream: WS-03-the-verifier
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `915b681` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `915b681` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-verify.adoc`; ADRs in `pm-workflow/doc/adr/workflow-verify/`. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

`WorkflowValidator` is one class of about 3,310 lines with 49 `check…` methods, and seven of its rules mix what holds for any workflow with what holds for a plan. This plan gives each rule its own class and separates the two parts, without changing one verdict, so that PLAN-SE-05 can take the general part from the core. It needs no new dependency.

## Deliverables

One pull request unless a deliverable or the file limit says otherwise, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **Each finding is pinned before anything moves (first commit).** For each of the 119 refused and 9 passing fixtures (at `42d35319c`) of the verifier, the units of `product-registries`, `reasons` and `fuzz`, the 18 default units and the composed versions of the tests (with what their prune records settle), a golden file holds every violation and every advisory (`VerificationResult.advisories`, since #1316) with its rule, place and message, recorded at the merge base.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **One class for each rule, and the general part apart from the plan part.** Rules 1, 2, 3, 6, 9, 11 and 12 become two checks each, one that reads the graph alone and one that knows jobs, roles, questions, phases or configuration; the table in cui-workflow's `design.adoc` § _Verification_ says which is which. The part of Rule 3 on configuration is a class already (`ConfigReachability`, #1316) and joins the list as it is, with its second list of findings and with the refusal of a state that a combination leaves without a way on (#1332). Rules 4, 8, 10, 13 and 14 stay whole and Rule 5 is general as a whole. `WorkflowValidator` runs the list in the order of today. A check writes findings and reads those of no other.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The verifier no longer reaches into its callers.** The imports of `verify` from `engine`, `plan`, `finalize` and `setup` (`RemediationInvariants`, `ExecuteInvariants`, `FinalizeInvariants`, `CompiledInvariants`, `WorkflowValidator`) are turned around or their types moved, so that `verify` stands below all four. A test reads the import lines, as in PLAN-SE-02.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) the golden files are byte-identical after every commit; (2) each check is a class of its own with its rule id, and a test derives the list of rules from `VerificationRule` and finds each one implemented; (3) the import test is green and fails when a removed import is put back.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** the order and the wording of the findings stay, because the golden files are the measure and a changed order would hide a changed verdict (~90 %). Where a finding belongs to both parts, the general one keeps it.
- **Operator decisions owed (R07):** none.
- Out of scope: the core; a changed verdict, also where one looks wrong: it goes into the landing.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The 100-file limit of `land-spec` (Setup 1):** where the estimate passes it, the run plans the split before the first commit, along the deliverables, and each part is green on its own.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: The checks of the validator write into one list and read no finding of each other; the abort check alone gathers a set over the states.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-shared-engine/next | rescoped: n/a | evidence: WorkflowValidator.java verify(definition, settledByPrune): one list of violations, targetedAbortTerminals alone gathered over the states
- OBSERVED: `verify` imports types of `engine`, `plan`, `finalize` and `setup` in five classes.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-shared-engine/next | rescoped: n/a | evidence: import lines of verify at 42d35319c: 8 lines in 5 classes
- HYPOTHESIS: the two types of the engine that `RemediationInvariants` reads can move below both packages; confirm at `RemediationAction` and `RemediationOutcome`.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-shared-engine/next | rescoped: n/a | evidence: RemediationAction and RemediationOutcome import only java.util and core.spi.OutcomeClass

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/ExecuteInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/FinalizeInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/RemediationInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/UnitGraph.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RemediationAction.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RemediationOutcome.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/WorkflowValidatorTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/WorkflowValidatorStructureTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/VerifyFixtures.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/`
- HYPOTHESIS: `pm-workflow/src/test/resources/verify/golden/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none any more. PLAN-CL-110 (#1316) and PLAN-CL-117 (#1332) landed; this spec was read again at `42d35319c`.
- Overlaps: `RemediationAction` and `RemediationOutcome` are read by PLAN-SE-02's package; the two plans share only the two append-only documents. PLAN-CL-122 of `pm-mcp-core-closure` changes one verdict of `WorkflowValidator` (`cancel_landed`) and is staged; it comes after this plan. If it lands first all the same, the golden files are recorded behind it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-04-the-validator-is-split-into-checks.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
