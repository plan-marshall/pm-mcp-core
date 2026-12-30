# PLAN-SE-02: The interpreter is separated from what pm does between two states

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `915b681` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `915b681` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-engine.adoc`; ADRs in `pm-workflow/doc/adr/workflow-engine/`. R12 log message holder: none expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

`WorkflowEngine` is one class of about 2,650 lines (at `42d35319c`) in which the walk through the states is mixed with history, phases, pauses, slots, revisions and the composition of versions. This plan separates the two without changing what the engine does, so that PLAN-SE-03 can put the core's interpreter in the place of pm's own. It needs no new dependency and is worth having even if the move ends.

## Deliverables

One pull request unless a deliverable or the file limit says otherwise, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The engine no longer reaches back into its callers (tests unchanged).** The imports of `engine` from `plan`, `finalize`, `input`, `verify` and `dsl` (18 lines at `42d35319c`) are turned around or their types moved to where both sides may read them, so that the cycles `engine` with `plan` and `engine` with `verify` are gone. A test reads the import lines of the package and names the packages the engine may use, as the scans of this repository do; no new test dependency. `RemediationInvariants` of `verify` names two types of the engine: PLAN-SE-04 turns that side.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **What happens between two states has one place.** Entering and leaving a state: the phase and its instant, the cleared bindings, the window of a revision, the history lines, the wait that is closed, the version composed at an entry and the switch of the units in force. Since #1317 this place also hands the state left and its outcome to the composition (`InstanceComposition.Entry`) and closes the window of a revision at the state that calls the hand-back, asked behind the composition of the entry. Since #1332 it closes that window at every state where the exit to the hand-back is taken (`leadsToTheHandBack`: the call, and the terminal of a phase or of a unit it called), an advance that resumes at a state reads the transition that led there from the history (`resumeEntry`), and the history line of a version names its composition event; since #1337 the fallback closes the row of a condition hold (`closeConditionHold`). All of it moves from `WorkflowEngine.Run` behind one package-private type with two calls, the state entered and the state left with its outcome and reason. The order within one transition stays as it is, and the Javadoc states it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The walk is a type of its own.** The loop over the states that do not rest, the route by an outcome with the result guard, the call, the return through a frame, `step_out` and the fallback stand behind one package-private interface that knows the call stack and the units, and asks the type of deliverable 2 and the parts below. The binding of the inputs of a call with its refusals, the slots, and the pause become one class each. The guard asked again when the operator acts (`undecidedGuard`, `Ports.guardFacts`, since #1332) is asked before anything is written and stays so. `WorkflowEngine` keeps every public method and its signature.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The order of an advance is pinned by a test before anything moves (first commit).** For the 18 default units a run with a fixed clock and fixed ids writes the status and the history of each advance, and a golden file holds both. It is recorded at the merge base and is byte-identical after every commit of this plan. PLAN-SE-03 compares the core against the same file.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:** (1) the import test is green and fails when one of the removed imports is put back; (2) and (3) every test of `engine`, `plan` and `scenario` is green with no changed assertion; `WorkflowEngine` and each class the split makes have at most about 800 lines, or the landing says why; (4) the golden files hold at the merge base and at every commit.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** the split follows what the core will take and what pm keeps, and not the size of the parts (~90 %). The recording of the golden files comes first, although it is numbered last, because it is the measure of the other three. No behaviour is corrected on the way: a defect that is found goes into the landing.
- **Operator decisions owed (R07):** none.
- Out of scope: the core; any change of `status.json`, of a history line or of a public signature; the verifier.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The 100-file limit of `land-spec` (Setup 1):** where the estimate passes it, the run plans the split before the first commit, along the deliverables, and each part is green on its own.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: `Run.chain` enters a state, composes a version there, asks the pause and then does what the state says, in this order.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-shared-engine/next | rescoped: n/a | evidence: WorkflowEngine.java:1695 chain: enter, composeAtEntry, pauseHolds, switch over the behaviour
- OBSERVED: A version composed at an entry replaces the units in force for the rest of the same advance.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-shared-engine/next | rescoped: n/a | evidence: WorkflowEngine.java:2065 takeForce: justComposed, unitsInForce.clear()
- OBSERVED: No main class constructs a `WorkflowEngine`; eleven test classes do.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-shared-engine/next | rescoped: n/a | evidence: git grep new WorkflowEngine( at 42d35319c: no main class, 11 test classes
- HYPOTHESIS: the types of `plan` that the engine imports (`CompositionEvent`, `CompositionResult`, `InstanceComposition`, `InstancePosition`, `InstanceUnits`) can stand behind a port of the engine; confirm at their own imports.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-shared-engine/next | rescoped: n/a | evidence: import lines at 42d35319c: four of the five types import nothing of workflow, InstanceUnits only ast.WorkflowDefinition

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/CallStack.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/GuardEvaluator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EntityAddressResolver.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanDeclarations.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanUnit.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RevisionGuards.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RevisionWindow.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/InputBindingContext.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstanceComposition.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionEvent.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionResult.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstancePosition.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstanceUnits.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/EngineFixtures.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/DefaultPlanRunTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/PlanHistoryEngineTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/InstanceVersionEngineTest.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-engine.adoc`
- HYPOTHESIS: `pm-workflow/src/test/resources/engine/golden/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none any more. PLAN-CL-116 (#1317) and PLAN-CL-117 (#1332) landed, and #1337 with the wait reasons `condition_hold` and `stalled`; this spec was read again at `42d35319c`.
- Overlaps: `plan/` with PLAN-KIT-16, which declares the package by directory; the gate decides at the emit. PLAN-CL-121 (`WorkflowEngine`, `InstanceComposition`) and PLAN-CL-122 (`EngineFixtures`) of `pm-mcp-core-closure` are staged and come after this plan. PLAN-SE-01 and PLAN-SE-04 run beside it and share only the two append-only documents.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-02-the-interpreter-is-separated.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
