# PLAN-SE-03: The engine can run on the core's interpreter

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-engine.adoc`, `workflow-dialect.adoc`; ADRs in `pm-workflow/doc/adr/workflow-dialect/`. R12 log message holder: `WorkflowLogMessages`, if the adapter reports a fault of the core.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The seam of PLAN-SE-02 gets a second implementation that walks with the runtime of `workflow-core`. The whole test suite of the engine runs on both, and `status.json` is byte-identical. The old interpreter stays in force in the product. The plan shows points P1, P3 and P4 of cui-workflow and tells that repository the result.

## Deliverables

One pull request unless a deliverable or the file limit says otherwise, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The status is the core's instance and back (tests first, P3).** An adapter reads `WorkflowStatus` as `Instance` with its frames, and writes it back with what the core does not hold: `commandId`, `correlationId`, `pushedAt` and `argSources`, kept beside the frames by depth. For every status the tests of the engine produce, the way there and back gives the same bytes. If the data beside the frames becomes awkward, the plan does not work around it: `Frame` gets one opaque value in the core, which is asked for there.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Primitives, atoms and the binding of inputs do their work (tests first).** PLAN-SE-01 wrote them for reading: `PrimitiveAction.run` and `PlanAtom.evaluate` throw, `reasonKeys()` is empty, and `PlanDialect` has neither an input resolver nor a hold. A primitive runs through its action and settles its command as today; one that raises a condition answers `Held`; an exception is not turned into an outcome. The atoms read the facts of the subject and give their reason keys; the configuration clause of a guard acts as PLAN-CL-117 of `pm-mcp-core-closure` makes it act; `result.<f>` reads what the primitives of the called unit returned in this advance. The input resolver binds slot, configuration key and default with the same source marks, and never a value that pm refuses. The core asks it today only for an input of a type of the dialect that the call leaves out; an input of another type with a default or a fallback, and a written `slot.<name>`, need cuioss/cui-workflow#74 point 1 (`InputBindingTest` has both).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The step kinds enter and take their events (tests first, P1).** `PlanStepKind.enter` and `on` throw today. `job` parks its job or routes `refused` at once, `job llm` parks its tasks, `question` waits; the events job settled, tasks settled, question resolved and time elapsed give the outcomes of today, the implicit route of `lost` included.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The adapter goes one state at a time and does pm's work in between (tests first).** The hold of the dialect answers yes at every state, so each call of the core ends at the next state, and the adapter calls `resume` until the plan rests, ends or is stopped. The seam is the package-private interface `StateWalk` of PLAN-SE-02, which `EngineWalk` implements and `WorkflowEngine.walk` builds; the adapter is a second implementation of it and stands in the package `engine`, because `StatePassage`, `Frames`, `Advance` and `UnitsInForce` are package-private there. ADR workflow-engine/043 says what an interpreter owes that takes the place of `EngineWalk`. `EngineImportsTest` (#1361) lets the engine name `ast`, `dsl`, `input`, `finalize` and `verify` alone, and `dialect` would close a cycle today: it reads `unit.VerificationContext`, and `unit` reads `engine`. So `VerificationContext`, which reads `ast`, `verify` and `pm-core` alone, moves to `verify` first; then `dialect` is entered in the test as a package below the engine, and ADR workflow-engine/044 says so (its list of changed signatures gets `composeOperatorEvent`, and ADR 043 loses the sentence on the second part). `CoreTypesStayInTheDialectTest` refuses a type of the core outside `dialect`: it gets this one class as an exemption by name. The adapter needs `VerifiedUnits`, which nothing hands out yet (`PlanUnitVerifier` gives findings alone): the dialect gets a way that verifies the units of an instance, with the frontmatter checks of pm, and returns them. It gives the verifier what the prune records settle, **by unit and state, for the plan unit and for each composed file**; `PlanInstanceComposer` keeps the record of the plan unit alone today (`composeUnit` drops it) and the header stores none, so a stored version gets it from its template and `header.pruned`. That list merges the elements of the plan unit and of the composed files and names no unit (`prunedElements`): it is applied template by template, and a state id that two templates have is told apart or reported. Outcomes of a link are not handed over (PLAN-SE-09, deliverable 4). The engine cannot name the header: the port `VersionUnits` gets the member that answers what is settled in a version. Between two calls the adapter runs `StatePassage` (`left`, `entered`, `resumed`): history, phase, revision window (`RevisionWindow.left` included, at the state that calls the hand-back too), a version composed at the entry with a new runtime for its units, for which the composition is told the state left and its outcome (`VersionComposition.Entry`), and it hands the next call a fresh subject. It counts the chain itself. The core cannot see four things, so the adapter checks them before it calls, each with a test: the pending condition before `resume` and before `advance`; the pause before `resume` and before `advance`, there after the check that the state accepts the event; the call that pm refuses, before `resume` at a state that calls and again at each attempt; the clause `depends_on_config` of a guard (#1332), which the core keeps as an opaque `Clause` and never evaluates. pm takes each entry of the clause as one more operand of an `and` with the expression (`GuardEvaluator.evaluate`): a guard that does not hold refuses the act, one that could not be evaluated raises `guard_indeterminate` before a slot is filled or a primitive runs, and an engine without guard facts refuses a link that has the clause (`OperatorLinks.undecidedGuard`). The clause alone does not decide: where it is undecided and the expression does not hold, pm refuses the act and raises nothing, so the adapter joins the clause with the grant of the expression (or the core does it, cuioss/cui-workflow#74 point 4). Whether an event was taken is known from the adapter's own part alone: when the primitive or the resolver raised a condition, the event was not taken and is sent again; when the hold answered at the next state, the act has run and is never sent twice. `Step.Held` does not tell the two apart, and the same instance is no proof, because a route can lead back to the state. The instance and the effects of `Step.Held` are both stored. A test also shows `step_out`, the fallback of a spent condition budget, and a plan that is held and goes on after a restart.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **One suite, two interpreters, and an answer to cui-workflow.** The fixtures that build an engine take the interpreter as a parameter; every test of `engine` and `scenario` runs on both, and the golden files of PLAN-SE-02 are met by both. The guide says how the two differ inside. The landing states for P1, P3 and P4 what was shown: whether the step-kind contract has to grow, whether the result guard fits the guarded route, whether the data beside the frames holds, whether going one state at a time and the four checks are enough. An outcome that a prune record settles and that occurs all the same fails as pm fails today (`Routing`, `UNDECLARED_OUTCOME`). The core answers `Step.Unsettled` with a text there, and also for the chain limit, an undecided guard and an unbound input: the adapter knows the outcome from its own primitive or from the unit that ended, compares it with the routes and never reads the text. The orchestrator carries it to `cui-workflow`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester

**Done when:** (1) the round trip is byte-identical for every status of the suite; (2) to (4) the new cases fail without the adapter, and each of the four checks has a test that fails when the check is taken out; (5) every composition of `ComposedVersionsGoldenTest`, in each lane and posture, and one with the merge left to the operator (`merge-by-operator`) is verified by the core and gives a `Runtime`; every test of `engine` and `scenario` is green on both interpreters, the golden files are byte-identical, and no `status.json` differs in one byte; no class of `pm-core`, `pm-runtime` or a provider is changed.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** **the adapter goes one state at a time** (~80 %). `pm-design.adoc` uses the hold for a pause only; that is not enough, because pm writes a history line with an outcome for each state of a chain, can compose a version in the middle of it and reads a status its primitives have just changed, while the core gives no trace of a chain, runs on fixed units and shows the hold the subject as it was when the step began. `resume` never asks the hold for the state it goes on from, so this uses the contract as it stands and asks nothing new of the core. **A route that no text has is not added to a composed unit to get it through the verifier**: the unit that runs would not be the unit that is stored (~85 %). If the first test of deliverable 4 refutes the way of one state at a time, the plan stops there and the question goes to the operator, before more is built. No effect type is needed (`Void`), because pm's primitives act themselves; the outline checks this once more, because `Step.Held` does not say whether a primitive raised a condition or the hold answered, nor which outcome was routed, and `StatePassage.left` needs both.
- **Settled (Orchestrator, 2026-12-30), what the core refuses today in units that pm runs** (list of PLAN-SE-01, `landings/PLAN-SE-01.md`): (a) an exit with the name of a state, `finalize.pmwf` 10 to 12: the units of the product name these states `finalize.<name>`, so the fixture follows them, in a commit of its own on the old interpreter, before any golden file is compared (~75 %); (b) `actions = [retry]` at the call of the Q-Gate unit in the lane LAND, which takes `fix` alone: PLAN-SE-05 decides it and this plan names the case if it comes first; (c) a parameter written `text?`: answered by #70, PLAN-SE-09 declares the parameters of an action optional.
- **Settled (Orchestrator, 2026-12-30), what follows from the hold at every state** (`design.adoc` _Stopping at every state_ and `HoldTest` at `7f4df28`, read): a state that rests and a terminal state of the plan are held first, so one more `resume` gives `Resting` or `Ended`, and a step that awaits an event is not entered before it; the hold is not asked at the state that called when a unit ends, so the adapter writes the lines of history for it itself; `start` is held before its first state, so what that state reads of the arguments stands in the subject; the chain limit counts for one call. **One difference at run time:** `OperatorLinks.linkOf` of pm refuses an act that sends no parameter at all where the link declares some, and lets one through that misses a required one or brings an undeclared one beside others; the core refuses the last two and admits the first where all are optional. The shared suite gets a case for each, and the adapter keeps pm's answer.
- **Operator decisions owed (R07):** none.
- Out of scope: switching the product to the new interpreter; `offer`, `normalise` and guard reasons as new behaviour (WFP-11: pm need not use them); a change of the core itself, which is a pull request in `cui-workflow`.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The 100 files a review covers:** where the estimate passes them, the lane asks the operator before the first commit whether it splits the plan, along the deliverables, each part green on its own. The parts then run one after another through the lane's sections 2 to 7, each from the merged `main`; the progress file runs on, and the one landing message is filed after the last and names them all.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: A composed version may leave an outcome without a route: the prune record settles it, and `WorkflowValidator.verify(definition, settledByPrune)` admits it.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: InstancePruner.java:136,164; PlanInstanceComposer.java:962-965; verify/check/OutcomeCoverageCheck.java:80
- OBSERVED: The core refuses each outcome of an action that a state does not route, unless the argument `SettledOutcomes` names it, and an action does not know the routes of its state.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 OutcomesCheck.java:56-81, RouteCoverage.java:49; Action.java
- OBSERVED: `StateHold.holdsAt` gets the subject as it was when the step began, and is asked at every state a step enters except the one `resume` goes on from.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 StateHold.java:24-46; Passage.java:338-345
- OBSERVED: A step of the core returns the instance and the effects, and no list of the states it passed.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 Step.java:45-132
- OBSERVED: `Runtime.of` takes a fixed set of verified units.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 Runtime.java:63
- OBSERVED: pm writes ENTERED, LEFT, CALLED and RETURNED lines within one advance, LEFT with the outcome and the reason.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: StatePassage.java: LEFT 143, CALLED 159, ENTERED 181, RETURNED 357
- OBSERVED: The default units and their composed versions do not all pass the generic rules of the core: `verify.graph` at `finalize` in every lane, `verify.calls` at four phases in the lane LAND. One finding refuses the whole set, and no `Runtime` can be made of it.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: PlanUnitVerifierTest.java:31-46; ComposedUnitsGenericRulesTest.java:38-43; Verifier.java:71-92 refuses the set on one error

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/StateWalk.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EngineWalk.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/StatePassage.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/VersionUnits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceVersions.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationContext.java`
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
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ComposedUnitsGenericRulesTest.java`
- OBSERVED: `pm-workflow/src/test/resources/unit-fixtures/defaults/finalize.pmwf`
- OBSERVED: `pm-workflow/src/test/resources/engine/golden/`
- OBSERVED: `pm-workflow/src/test/resources/verify/golden/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-01, PLAN-SE-02, PLAN-SE-09
- PLAN-SE-09 comes first: it takes what #70 and #73 admit into the dialect, hands the settled outcomes of the plan unit to `PlanUnitVerifier` and pins what the core finds in every fixture composition. Left for this plan are the findings its landing names here: the outcomes of a step state, the settled outcomes of a composed file, and the way to `VerifiedUnits`.
- Waits outside this epic, too: **cuioss/cui-workflow#74, points 1 and 2** (2026-12-30, read, not run): inputs with a default or bound to a slot, and a state only the client enters (`plan.aborted`). Without point 1 deliverable 2 and the shared suite of deliverable 5 cannot be met; without point 2 no plan unit that follows the specification gives a `Runtime`.
- Waits outside this epic: **cuioss/cui-workflow#73; the operator lets no plan start before it has landed.** #70 has landed (`7f4df28`, 2026-12-30): `SettledOutcomes` names the settled outcomes by unit and state, and the hold at every state with `resume` from state to state is a supported use, held by tests there. It covers a state that runs an action, an act and a **call**: `CallsCheck` honours the same argument, keyed by the unit and the state that make the call, `stepped_out` included; a settled outcome that occurs all the same ends the step `Unsettled`. That is what the composed `phase-6-finalize` of the lane LAND needs, where the rule `land-lane` prunes `finalize.allocate-remediation` and the calls `finalize.remediate-*` route `fix_requested` there. One kind of state is left: a **step state** (`job`, `composite_job`), where the core asks `StepKind.outcomes(step)`: `PlanStepKind.outcomesOf` gives every outcome whatever the step routes and has to leave out one without a route, while a rule of pm refuses the one no record settles.
- Read again at `f6eb2576a` (2026-12-30), with PLAN-SE-01 (#1352) and part 1 of PLAN-SE-02 (#1354) on `main`. Read again at `614279637` with part 2 of PLAN-SE-02 (#1361), `landings/PLAN-SE-02.md`. Compared with the merged #70 on 2026-12-30. To be read once more when #73 and #74 have landed.
- Overlaps: none known; every plan that changes `WorkflowEngine` after PLAN-SE-02.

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
