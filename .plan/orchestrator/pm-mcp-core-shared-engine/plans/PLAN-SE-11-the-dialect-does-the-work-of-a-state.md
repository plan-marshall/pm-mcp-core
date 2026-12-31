# PLAN-SE-11: The dialect does the work of a state

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-dialect.adoc`; ADRs in `pm-workflow/doc/adr/workflow-dialect/`. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

PLAN-SE-01 wrote primitives, atoms and step kinds for reading: `PrimitiveAction.run`, `PlanAtom.evaluate`, `PlanStepKind.enter` and `on` throw. This plan lets them do their work and carries the status into the core's instance and back. Each part is tested on its own; no engine walks with them before PLAN-SE-03, and nothing in the product changes.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The status is the core's instance and back (tests first, P3).** An adapter reads `WorkflowStatus` as `Instance` with its frames, and writes it back with what the core does not hold: `commandId`, `correlationId`, `pushedAt` and `argSources`, kept beside the frames by depth. For every status the tests of the engine produce, the way there and back gives the same bytes. If the data beside the frames becomes awkward, the plan does not work around it: `Frame` gets one opaque value in the core, which is asked for there.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A primitive runs through its action (tests first).** `PrimitiveAction.run` settles the command of the primitive as today; one that raises a condition answers `Held`; an exception is not turned into an outcome.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The atoms read the facts (tests first).** `PlanAtom.evaluate` reads the facts of the subject and gives its reason keys; `reasonKeys()` is empty today. `result.<f>` reads what the primitives of the called unit returned in this advance. The configuration clause of a guard, `depends_on_config`, is no atom: the core keeps it as an opaque `Clause`, and PLAN-SE-03 evaluates it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The input resolver binds what a call leaves out (tests first).** `PlanDialect` has no input resolver today. It binds slot, configuration key and default with the same source marks, and never a value that pm refuses. The core asks it today only for an input of a type of the dialect that the call leaves out; an input of another type with a default or a fallback, and a written `slot.<name>`, need cuioss/cui-workflow#74 point 1 (`InputBindingTest` has both).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The step kinds enter and take their events (tests first, P1).** `PlanStepKind.enter` and `on` throw today. `job` parks its job or routes `refused` at once, `job llm` parks its tasks, `question` waits; the events job settled, tasks settled, question resolved and time elapsed give the outcomes of today, the implicit route of `lost` included.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:** (1) the round trip is byte-identical for every status of the suite; (2) to (5) each new case fails without the part it tests, and the cases take their expectation from the test of the old interpreter for the same primitive, atom, input or step.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** no effect type is needed (`Void`), because pm's primitives act themselves; the outline checks this once more, because `Step.Held` does not say whether a primitive raised a condition or the hold answered, nor which outcome was routed (PLAN-SE-03 needs both).
- **Operator decisions owed (R07):** none.
- Out of scope: the hold and the walk from state to state, the clause `depends_on_config` (PLAN-SE-03); the way to `VerifiedUnits` and the outcomes of a step state (PLAN-SE-12); a change of the core itself, which is a pull request in `cui-workflow`.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: A step of the core returns the instance and the effects, and no list of the states it passed.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 Step.java:45-132
- OBSERVED: `PrimitiveAction.run`, `PlanAtom.evaluate`, `PlanStepKind.enter` and `PlanStepKind.on` throw, because PLAN-SE-01 wrote them for reading (`landings/PLAN-SE-01.md`).

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/InputBindingTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/SlotFillTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/SecretParameterEngineTest.java`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-01, PLAN-SE-02, PLAN-SE-10
- Waits outside this epic: **cuioss/cui-workflow#74, point 1** (2026-12-30, read, not run): inputs with a default or bound to a slot. Without it deliverable 4 cannot be met.
- Waits outside this epic: cuioss/cui-workflow#73, through PLAN-SE-09.
- Read again at `f6eb2576a` (2026-12-30), with PLAN-SE-01 (#1352) and part 1 of PLAN-SE-02 (#1354) on `main`, and at `614279637` with part 2 of PLAN-SE-02 (#1361), `landings/PLAN-SE-02.md`. Compared with the merged #70 on 2026-12-30. To be read once more when #73 and #74 have landed.
- Overlaps: the package `dialect` and its guide with PLAN-SE-12 and PLAN-SE-05; they run one after the other, in any order.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-11-the-dialect-does-the-work-of-a-state.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
