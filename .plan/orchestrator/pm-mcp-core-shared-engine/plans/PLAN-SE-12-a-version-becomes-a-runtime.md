# PLAN-SE-12: A composed version becomes a runtime

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-dialect.adoc`, `workflow-plan.adoc`, `workflow-engine.adoc`; ADRs in `pm-workflow/doc/adr/workflow-dialect/` and `workflow-engine/`. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The core makes a `Runtime` of verified units alone, and one finding refuses the whole set. After this plan every version pm composes, in each lane and posture, is verified by the core with what its prune records settle and gives a `Runtime`. Nothing walks with it yet.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The fixture `finalize.pmwf` names its states as the product does.** An exit with the name of a state (`finalize.pmwf` 10 to 12) is refused by the core (`verify.graph`); the units of the product name these states `finalize.<name>`, so the fixture follows them, in a commit of its own on the old interpreter, before any golden file is compared (~75 %).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **`VerificationContext` moves from `unit` to `verify`.** The adapter of PLAN-SE-03 stands in `engine` and needs `dialect`, which reads `unit.VerificationContext`, and `unit` reads `engine`: that would close a cycle. The class reads `ast`, `verify` and `pm-core` alone, so it moves to `verify`. ADR workflow-engine/044 says so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **What a prune settles is known by unit and state (tests first).** The dialect gives the verifier what the prune records settle, **by unit and state, for the plan unit and for each composed file**; `PlanInstanceComposer` keeps the record of the plan unit alone today (`composeUnit` drops it) and the header stores none, so a stored version gets it from its template and `header.pruned`. That list merges the elements of the plan unit and of the composed files and names no unit (`prunedElements`): it is applied template by template, and a state id that two templates have is told apart or reported. Outcomes of a link are not handed over (PLAN-SE-10, deliverable 5). The engine cannot name the header: the port `VersionUnits` gets the member that answers what is settled in a version.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **A step state names the outcomes it can have (tests first).** For a `job` or `composite_job` the core asks `StepKind.outcomes(step)`. `PlanStepKind.outcomesOf` gives every outcome whatever the step routes: it leaves out one without a route, and a rule of pm refuses the one no record settles. An undeclared `lost` is left out of the outcomes by the step kind, which sees its own routes and adds it always today (`PlanStepKind.modelJobOutcomes`), and pm's rule refuses it where no default route exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The dialect hands out verified units (tests first).** `PlanUnitVerifier` gives findings alone: the dialect gets a way that verifies the units of an instance, with the frontmatter checks of pm, and returns them as `VerifiedUnits`. **One case goes to the operator:** in the lane LAND the value `[retry]` for the input `actions` of the Q-Gate unit, which takes `fix` and `request_waiver`: pm never sees it, because it verifies the composed plan unit and not the composed files. The plan shows what the unit does with the value and puts the choice, the composition rule `land-lane` or the type of the input, to the operator, because either changes a composed text.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) the golden files change in the names of these states alone; (2) no class of `unit` is read by `dialect`; (3) a stored version gives the same settled outcomes as the version just composed, for each lane; (4) an outcome of a step state that no record settles is still refused, by pm's rule; (5) every composition of `ComposedVersionsGoldenTest`, in each lane and posture, and one with the merge left to the operator (`merge-by-operator`) is verified by the core and gives a `Runtime`.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** **a route that no text has is not added to a composed unit to get it through the verifier**: the unit that runs would not be the unit that is stored (~85 %).
- **Settled (Orchestrator, 2026-12-30), what the core refuses today in units that pm runs** (list of PLAN-SE-01, `landings/PLAN-SE-01.md`): an exit with the name of a state is deliverable 1, `actions = [retry]` deliverable 5; a parameter written `text?` is answered by #70 and PLAN-SE-10.
- **Operator decisions owed (R07):** the choice of deliverable 5 (`[retry]`), asked during the run when its facts are shown.
- Out of scope: the adapter and everything that walks (PLAN-SE-03); the plan rules as checks of the dialect (PLAN-SE-05); a change of the core itself, which is a pull request in `cui-workflow`.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: A composed version may leave an outcome without a route: the prune record settles it, and `WorkflowValidator.verify(definition, settledByPrune)` admits it.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: InstancePruner.java:136,164; PlanInstanceComposer.java:962-965; verify/check/OutcomeCoverageCheck.java:80
- OBSERVED: The core refuses each outcome of an action that a state does not route, unless the argument `SettledOutcomes` names it, and an action does not know the routes of its state.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 OutcomesCheck.java:56-81, RouteCoverage.java:49; Action.java
- OBSERVED: `Runtime.of` takes a fixed set of verified units.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 Runtime.java:63
- OBSERVED: The default units and their composed versions do not all pass the generic rules of the core: `verify.graph` at `finalize` in every lane, `verify.calls` at four phases in the lane LAND. One finding refuses the whole set, and no `Runtime` can be made of it.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: PlanUnitVerifierTest.java:31-46; ComposedUnitsGenericRulesTest.java:38-43; Verifier.java:71-92 refuses the set on one error

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-dialect/`
- OBSERVED: `pm-workflow/doc/adr/workflow-engine/`
- OBSERVED: `pm-workflow/doc/developer/workflow-engine.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationContext.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/VersionUnits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceVersions.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ComposedUnitsGenericRulesTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ComposedVersionsGoldenTest.java`
- OBSERVED: `pm-workflow/src/test/resources/unit-fixtures/defaults/finalize.pmwf`
- OBSERVED: `pm-workflow/src/test/resources/engine/golden/`
- OBSERVED: `pm-workflow/src/test/resources/verify/golden/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/DefaultPlanRunTest.java`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-02, PLAN-SE-10
- PLAN-SE-10 pins what the core finds in every fixture composition; its landing names the findings that are this plan's.
- Waits outside this epic: **cuioss/cui-workflow#74, point 2** (2026-12-30, read, not run): a state only the client enters (`plan.aborted`). Without it no plan unit that follows the specification gives a `Runtime`.
- Waits outside this epic: cuioss/cui-workflow#73, through PLAN-SE-09. #70 has landed (`7f4df28`): `SettledOutcomes` covers a state that runs an action, an act and a **call**: `CallsCheck` honours the same argument, keyed by the unit and the state that make the call, `stepped_out` included. That is what the composed `phase-6-finalize` of the lane LAND needs, where the rule `land-lane` prunes `finalize.allocate-remediation` and the calls `finalize.remediate-*` route `fix_requested` there. A step state is left to its step kind (deliverable 4).
- Read again at `f6eb2576a` (2026-12-30), with PLAN-SE-01 (#1352) and part 1 of PLAN-SE-02 (#1354) on `main`, and at `614279637` with part 2 of PLAN-SE-02 (#1361), `landings/PLAN-SE-02.md`. Compared with the merged #70 on 2026-12-30. To be read once more when #73 and #74 have landed.
- Overlaps: the package `dialect` and its guide with PLAN-SE-11 and PLAN-SE-05; they run one after the other, in any order.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-12-a-version-becomes-a-runtime.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
