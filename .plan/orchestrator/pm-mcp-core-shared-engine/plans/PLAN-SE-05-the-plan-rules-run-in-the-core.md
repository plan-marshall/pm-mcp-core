# PLAN-SE-05: The plan rules run in the core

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

pm's rules about a plan and its compiled invariants run as the rule set of the dialect, in the same pass as the general rules of the core. That both verifiers then give one verdict is PLAN-SE-13. pm's own validator stays in force in the product until PLAN-SE-15.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **A rule set is built for one verification (tests first).** `Projection.project` needs the text, the typed frontmatter and the origin besides the unit, and a `Check` gets the unit and the lookup alone: the rule set (`Dialect.Builder.ruleSet`) is built for one verification, with these and the settled outcomes. Each check reads the unit through the projection of PLAN-SE-01, so no check is written twice. The classes that implement `Check` stand in `dialect` (`CoreTypesStayInTheDialectTest`). An advisory of pm is a finding of the severity `WARNING` there, which refuses nothing. Baseline, configuration keys, fact kinds, schemas and entity kinds enter as today.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The plan checks are checks of the dialect (tests first).** The classes of PLAN-SE-04 that know a plan, `ConfigReachability` among them, and Rules 4, 8 and 10 are given to the rule set. In the code of PLAN-SE-04 these are the ten plan checks of `verify.check` and `ConfigReachabilityCheck`, in the order of the list in `WorkflowValidator`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Two rules lie the other way round (tests first).** Rule 11 stands the other way round than the design table: `PlanCycleCheck` holds the generic rule, a cycle of states that do not rest is bounded, which the core has as `verify.cycles`, and the general `CycleBoundCheck` holds only the limit of cycles, which the core has not. The plan takes the generic half from the core and keeps the limit and the awaited event of the other cycles as rules of pm. `CallContractCheck`, general by name, asks at a `fills` clause for a task or an operator wait: that part is pm's too.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The compiled invariants run in the same pass (tests first).** The compiled invariants (`InvariantId`) run today as a second pass behind the rules (`CompiledInvariants.check`), with the result of the rules, the default units, the roster of the finalize steps and the findings of the pipeline as input, while a check of the core gets the unit and the units alone: the plan says in an ADR how they get the rest.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a check of the rule set sees the text, the frontmatter, the origin and the settled outcomes of the unit it is asked for, and an advisory refuses nothing; (2) to (4) every value of `InvariantId`, and every value of `VerificationRule` that is not one of the general rules, is reported by a check of the dialect, which a test derives from the enums; the test names the general rules one by one and leaves them to PLAN-SE-13; for every unit of the golden files of PLAN-SE-04 these checks give the findings the old classes give, and the comparison fails when one check is taken out of the rule set.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** the checks read the projection and move to the core's model in PLAN-SE-15 with the callers of the validator, because a second copy of about 5,000 lines of rules would have to be kept equal in between (~85 %).
- **Rules 13 and 14 are not in the verifier:** `CompositionChecks` of `plan` holds them at the composition, and they stay there.
- **Operator decisions owed (R07):** none.
- Out of scope: the general rules, the differences between the two verifiers and the ids of the core (PLAN-SE-13); switching a caller of `WorkflowValidator` (PLAN-SE-15); the deletion of pm's general checks (PLAN-SE-07).
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: The verifier of the core takes further checks with their own rule ids and reports them in the same pass.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 spi/Dialect.java:384; Verifier.java:130

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationRule.java`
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
- OBSERVED: `pm-workflow/doc/adr/workflow-verify/`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/VerifierGoldenTest.java`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-01, PLAN-SE-04, PLAN-SE-10
- Waits outside this epic: cuioss/cui-workflow#73, through PLAN-SE-09. #74 is not waited for: no general rule is touched here.
- Read again at `f6eb2576a` (2026-12-30), with PLAN-SE-04 (#1353) and PLAN-SE-01 (#1352) on `main`. Compared with the merged #70 on 2026-12-30. To be read once more when #73 and #74 have landed.
- Overlaps: the package `dialect` and its guide with PLAN-SE-11, PLAN-SE-12 and PLAN-SE-03; they run one after the other, in any order.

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
