# PLAN-SE-17: The diagrams and the tests stand on the core

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `60b736b` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `60b736b` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-diagram.adoc`, `workflow-verify.adoc`, `workflow-dialect.adoc`; ADRs in the directory of the package that decides. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The last users of the old code let go of it: the diagrams, the rules that only pm has, and the tests that compare with it. After this plan the old code can be deleted without a test losing its expectation.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The Mermaid text of a unit without a phase is the core's (tests unchanged).** Every golden file is byte-identical (WFP-4). Where the diagram in force shows the clause `depends_on_config` of a guard by then, the clause of the dialect gives that text (`ClauseSpec.guardLabel`, cuioss/cui-workflow#74), which the core writes after the condition.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The other diagrams read the core's model (tests unchanged).** The grouping by phase, the forms of an instance, the table for a terminal with its four columns, the AsciiDoc tables and the positioned layouts stay pm's and read the core's model. The import of `plan` in `diagram` goes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **What only pm has does not depend on the old code (tests first).** Of the nine general checks of `verify.check` two do not simply go: the core has no counterpart of `CycleBoundCheck` (the limit of cycles), and the part of `LinkFormCheck` on `consult` and `abort` is pm's; both are kept as rules of pm where PLAN-SE-05 has not done so. `GuardEvaluator` holds the port `GuardFacts`, which `WorkflowEngine.Ports` shows; the port stays and stands on its own.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The tests hold their expectation themselves.** The tests of PLAN-SE-01 that compare the dialect with the old parser and printer (`PlanUnitReaderTest`, `Mutations`) lose what they compare with: their units and altered lines stay as cases with the expected rule, place and text written down. Each test of the old parser, printer and general checks whose case the core does not have runs against the dialect; the landing lists the others, which PLAN-SE-07 deletes, each with the case of the core that stands for it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
5. **The generators of `pm-workflow:tests` build units of the core.** A test of the old code that still needs an old unit gets it from the projection.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:** (1), (2) every golden file of `WorkflowDiagramGeneratorTest` is byte-identical, and no class of `diagram` reads `ast`, `dsl` or `plan`; (3) a unit over the limit of cycles and a wrong `consult` or `abort` link are refused by a rule of pm in the pass in force, and `GuardFacts` is named by no old class; (4) no test outside the tests of the old code itself names the old parser, printer, general checks or interpreter; (5) no generator names a class of the old model.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Operator decisions owed (R07):** none.
- Out of scope: the deletion (PLAN-SE-07); the place of the types pm keeps (PLAN-SE-18); the file suffix; new behaviour of the core.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: Of the golden files of the diagrams the core can draw one, `diagram-fixture.mmd`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: cui-workflow@60b736b pm-design.adoc, What must not change: one golden file can be a rendering of the core, diagram-fixture.mmd

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/GuardEvaluator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-diagram.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-16
- Waits outside this epic: none. PLAN-CL-127 of `pm-mcp-core-closure`, deliverable 4, shows `depends_on_config` in the text table and the Mermaid diagram; if it has landed, deliverable 1 takes its text over through `guardLabel`.
- Overlaps: broad: it is emitted when no other plan of any epic runs in `pm-workflow`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-17-the-diagrams-and-the-tests-stand-on-the-core.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
