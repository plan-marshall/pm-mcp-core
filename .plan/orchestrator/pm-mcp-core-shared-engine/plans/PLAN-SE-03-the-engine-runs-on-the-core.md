# PLAN-SE-03: The engine runs on the core

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-engine.adoc`, `workflow-dialect.adoc`; ADRs in `pm-workflow/doc/adr/workflow-dialect/` and `workflow-engine/`. R12 log message holder: `WorkflowLogMessages`, if the adapter reports a fault of the core.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The seam of PLAN-SE-02 gets a second implementation that walks with the runtime of `workflow-core`. The whole test suite of the engine runs on both, and `status.json` is byte-identical. The old interpreter stays in force in the product. The plan shows points P1, P3 and P4 of cui-workflow and tells that repository the result. The parts it needs come from PLAN-SE-11 (primitives, atoms, inputs, steps, the status) and PLAN-SE-12 (a `Runtime` for every version).

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The adapter goes one state at a time (tests first).** The hold of the dialect, which `PlanDialect` does not have today, answers yes at every state, so each call of the core ends at the next state, and the adapter calls `resume` until the plan rests, ends or is stopped. The seam is the package-private interface `StateWalk` of PLAN-SE-02, which `EngineWalk` implements and `WorkflowEngine.walk` builds; the adapter is a second implementation of it and stands in the package `engine`, because `StatePassage`, `Frames`, `Advance` and `UnitsInForce` are package-private there. ADR workflow-engine/043 says what an interpreter owes that takes the place of `EngineWalk`. `EngineImportsTest` (#1361) lets the engine name `ast`, `dsl`, `input`, `finalize` and `verify` alone: `dialect` is entered in the test as a package below the engine, which is possible since PLAN-SE-12 moved `VerificationContext`, and ADR workflow-engine/044 says so (its list of changed signatures gets `composeOperatorEvent`, and ADR 043 loses the sentence on the second part). `CoreTypesStayInTheDialectTest` refuses a type of the core outside `dialect`: it gets this one class as an exemption by name. The adapter counts the chain itself.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Between two calls the adapter does pm's work (tests first).** It runs `StatePassage` (`left`, `entered`, `resumed`): history, phase, revision window (`RevisionWindow.left` included, at the state that calls the hand-back too), a version composed at the entry with a new runtime for its units, for which the composition is told the state left and its outcome (`VersionComposition.Entry`), and it hands the next call a fresh subject. The hold is not asked at the state that called when a unit ends, so the adapter writes the lines of history for it itself.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **What the core cannot see is checked before the call (tests first).** Four things, each with a test: the pending condition before `resume` and before `advance`; the pause before `resume` and before `advance`, there after the check that the state accepts the event; the call that pm refuses, before `resume` at a state that calls and again at each attempt; the clause `depends_on_config`, which is deliverable 4. **One difference at run time stands beside them:** `OperatorLinks.linkOf` of pm refuses an act that sends no parameter at all where the link declares some, and lets one through that misses a required one or brings an undeclared one beside others; the core refuses the last two and admits the first where all are optional. The suite gets a case for each, and the adapter keeps pm's answer.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The clause `depends_on_config` of a guard (tests first; #1332).** The core keeps it as an opaque `Clause` and never evaluates it; it acts as PLAN-CL-117 of `pm-mcp-core-closure` makes it act. pm takes each entry of the clause as one more operand of an `and` with the expression (`GuardEvaluator.evaluate`): a guard that does not hold refuses the act, one that could not be evaluated raises `guard_indeterminate` before a slot is filled or a primitive runs, and an engine without guard facts refuses a link that has the clause (`OperatorLinks.undecidedGuard`). The clause alone does not decide: where it is undecided and the expression does not hold, pm refuses the act and raises nothing, so the adapter joins the clause with the grant of the expression (or the core does it, cuioss/cui-workflow#74 point 4).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **What the answer of a step means (tests first).** Whether an event was taken is known from the adapter's own part alone: when the primitive or the resolver raised a condition, the event was not taken and is sent again; when the hold answered at the next state, the act has run and is never sent twice. `Step.Held` does not tell the two apart, and the same instance is no proof, because a route can lead back to the state. The instance and the effects of `Step.Held` are both stored. An outcome that a prune record settles and that occurs all the same fails as pm fails today (`Routing`, `UNDECLARED_OUTCOME`). The core answers `Step.Unsettled` with a text there, and also for the chain limit, an undecided guard and an unbound input: the adapter knows the outcome from its own primitive or from the unit that ended, compares it with the routes and never reads the text. A test also shows `step_out`, the fallback of a spent condition budget, and a plan that is held and goes on after a restart.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. **One suite, two interpreters, and an answer to cui-workflow.** The fixtures that build an engine take the interpreter as a parameter; every test of `engine` and `scenario` runs on both, and the golden files of PLAN-SE-02 are met by both. The guide says how the two differ inside. The landing states for P1, P3 and P4 what was shown: whether the step-kind contract has to grow, whether the result guard fits the guarded route, whether the data beside the frames holds, whether going one state at a time and the four checks are enough. The orchestrator carries it to `cui-workflow`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester

**Done when:** (1), (2), (5) the new cases fail without the adapter; (3), (4) each of the four checks has a test that fails when the check is taken out; (6) every test of `engine` and `scenario` is green on both interpreters, the golden files are byte-identical, and no `status.json` differs in one byte; no class of `pm-core`, `pm-runtime` or a provider is changed.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** **the adapter goes one state at a time** (~80 %). `pm-design.adoc` uses the hold for a pause only; that is not enough, because pm writes a history line with an outcome for each state of a chain, can compose a version in the middle of it and reads a status its primitives have just changed, while the core gives no trace of a chain, runs on fixed units and shows the hold the subject as it was when the step began. `resume` never asks the hold for the state it goes on from, so this uses the contract as it stands and asks nothing new of the core. If the first test of deliverable 1 refutes the way of one state at a time, the plan stops there and the question goes to the operator, before more is built. `Step.Held` does not say whether a primitive raised a condition or the hold answered, nor which outcome was routed, and `StatePassage.left` needs both: the outline looks at the effect type (`Void`, PLAN-SE-11) with this in mind.
- **Settled (Orchestrator, 2026-12-30), what follows from the hold at every state** (`design.adoc` _Stopping at every state_ and `HoldTest` at `7f4df28`, read): a state that rests and a terminal state of the plan are held first, so one more `resume` gives `Resting` or `Ended`, and a step that awaits an event is not entered before it; `start` is held before its first state, so what that state reads of the arguments stands in the subject; the chain limit counts for one call.
- **Operator decisions owed (R07):** none.
- Out of scope: switching the product to the new interpreter; `offer`, `normalise` and guard reasons as new behaviour (WFP-11: pm need not use them); a change of the core itself, which is a pull request in `cui-workflow`.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: `StateHold.holdsAt` gets the subject as it was when the step began, and is asked at every state a step enters except the one `resume` goes on from.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 StateHold.java:24-46; Passage.java:338-345
- OBSERVED: A step of the core returns the instance and the effects, and no list of the states it passed.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 Step.java:45-132
- OBSERVED: `Runtime.of` takes a fixed set of verified units.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 Runtime.java:63
- OBSERVED: pm writes ENTERED, LEFT, CALLED and RETURNED lines within one advance, LEFT with the outcome and the reason.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: StatePassage.java: LEFT 143, CALLED 159, ENTERED 181, RETURNED 357

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/StateWalk.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EngineWalk.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/StatePassage.java`
- OBSERVED: `pm-workflow/doc/adr/workflow-engine/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/EngineImportsTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/DefaultUnitsAdvanceGoldenTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/EngineFixtures.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/CommandDispatchFixtures.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/ReasonFixtures.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/DefaultPlanRunTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WorkflowEngineTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/SubWorkflowExecutionTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/InputBindingTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/SlotFillTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/OperatorWaitTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/SecretParameterEngineTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/scenario/ScenarioFixtures.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-engine.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/src/test/resources/engine/golden/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-02, PLAN-SE-11, PLAN-SE-12
- Waits outside this epic: cuioss/cui-workflow#73 and #74, points 1 and 2, through PLAN-SE-11 and PLAN-SE-12. The hold at every state with `resume` from state to state is a supported use since #70, held by tests there.
- Read again at `f6eb2576a` (2026-12-30), with PLAN-SE-01 (#1352) and part 1 of PLAN-SE-02 (#1354) on `main`, and at `614279637` with part 2 of PLAN-SE-02 (#1361), `landings/PLAN-SE-02.md`. Compared with the merged #70 on 2026-12-30. To be read once more when #73 and #74 have landed.
- Overlaps: every plan that changes `WorkflowEngine` after PLAN-SE-02; the package `dialect` with PLAN-SE-05.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-03-the-engine-runs-on-the-core.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
