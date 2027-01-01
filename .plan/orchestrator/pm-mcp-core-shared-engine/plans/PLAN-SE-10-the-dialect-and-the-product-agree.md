# PLAN-SE-10: The dialect and the product agree

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `60b736b` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `60b736b` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-dialect.adoc`, `workflow-plan.adoc`, `workflow-verify.adoc`; ADRs in `pm-workflow/doc/adr/workflow-dsl/` for deliverable 2 and in `workflow-verify/` for deliverable 4. No log message is added.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The differences between the dialect and the product that PLAN-SE-01 left are closed before the engine and the verifier are built on the dialect. No caller of the product uses the dialect yet; only deliverables 2 and 4 change what the product admits.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The dialect prints the blanks of the product (tests first).** Without a word of the dialect the core keeps the distance the tokens of a clause had in the text, `WorkflowPrinter` writes the canonical one: `declare wait_after=[]` and bounds written with blanks come out differently, and another text is another digest. The dialect gets a `Spelling` (`Dialect.Builder.spelling`, cuioss/cui-workflow#74): the tokens of a clause, those of the body of a step and the argument of a type are written as `WorkflowPrinter` writes them, and no column of a token is rewritten. `Canonical` keeps the order of fields, clauses and guards, which the core does not know. The core checks nothing of what a `Spelling` answers, so a test reads each printed text back. The altered lines of `Mutations` that both parsers read are printed by both and compared, so the next difference shows; one that is found and not closed here is named in the landing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **pm and the core refuse the same characters and the same exit names (tests first).** The core refuses a space other than the blank (a no-break space), a character of private use, one that is not assigned and half a surrogate pair, in the frontmatter and in a comment. pm refuses only control and format characters and the two separators. pm takes the rule of the core: `UnitFrontmatterReader` and `WorkflowLexer` refuse the same kinds, comments included, with pm's rule id and the place of the character. The specification (_Admitted characters_) and ADR workflow-dsl/007 say so. No unit in the repository holds such a character; the run repeats that search over the units of `plan-marshall-mcp`. The core checks the `instance` line too, whose JSON pm writes: the run shows that no value of a header can hold such a character, or reports the one that can before it changes the reader. A project unit that holds one is refused from then on, with a message that names the character. **The name of an exit** is the second difference (`landings/PLAN-SE-09.md`, L1-1): `UnitFrontmatterReader` holds it against `stepped_out`, its form and a repetition alone, the core against every reserved word. The specification refuses a reserved word as the name of an outcome, and an exit is one; pm refuses it where it reads it, with `RESERVED_KEYWORD` and the place of the name, and the sentence on the reserved keywords names the exit. Then the format is the one difference that is left, as the guide, ADR workflow-dialect/001 and the row of the register say since PLAN-SE-09. Three sentences there are corrected in the same commit: the rows `call_arg` and `state_id` of the guide say that `Projection` refuses a reserved word, which the core does first; the Javadoc of `PlanUnitReader.refusingRule` and `PlanRules.refusalRule` leaves out the ids `plan.format-outdated` and `plan.format-newer`; and the row of the register names cui-workflow#73 for `enteredByClient`, which is #74.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The parameter written `text?` binds (tests first).** Since #70 an act may require what its action leaves optional, and only the reverse is refused. `PrimitiveAction.parametersOf` declares every parameter optional (it declares every one as required today), because an action has one declaration and pm never compares the flag; `text` and `text?` then both pass, as in pm. The act's own declaration still says what an actor has to send. `every-construct.pmwf`, which has both forms for one action, gets its row in `PlanUnitVerifierTest` without that finding; `PrimitiveActionTest` and `PlanDialectTest` pin the new flag, and the guide says why the action declares it so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **A settled outcome holds for a call in pm's own verifier (tests first).** `InstancePruner` settles the outcomes of a call whose routes were all pruned, and `CheckContext` has them, but `CallContractCheck` never reads them (`OutcomeCoverageCheck` alone does) and refuses each exit the call does not route. In the lanes LAND and ADOPT the planning phases are pruned from the first version after `START`, and with them routes of kept calls: by the state catalogue `loop_back_outline` of `phases.finalize` into `phases.outline-rework`, in the fixture `deep` and `light` of `phases.init`. By reading, no such version composes (`invariant_failed`). `CallContractCheck` counts a settled outcome as routed, for the exits of the called unit and `stepped_out`; every other part of the rule stays, and a unit verified without prune records is refused as today. **The fixture:** `unit-fixtures/defaults/plan.pmwf` cannot show it. It calls each phase straight from the one before, so in the lane LAND `phases.execute`, and in ADOPT `phases.finalize` with the two gates, are reached from pruned states alone, and Rule 3 refuses the version whatever is settled (the core's `verify.graph` too). The specified plan unit reaches its phases through the router `phases.route` (state-catalogue/18). The test gets a plan unit of its own with that router; the default fixture and its golden files stay, and Rule 3 is not touched. The specification (_Outcomes settled by a prune_, which names Rule 2 alone), the guides of `plan` and `verify` and an ADR in `pm-workflow/doc/adr/workflow-verify/` say so; the specification says there too, as the guide does, that an outcome of a link, of a `job llm` and of a question is never settled. The first step is the failing test; if such a version composes, the deliverable ends there and the landing says why.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **Every fixture composition is held against the core, with what its prune records settle (tests first).** `PlanUnitVerifier.verify` takes the settled outcomes by the id of the unit and the id of the state (`Map<String, Map<String, Set<String>>>`, because no type of the core leaves `dialect`) and hands them to `Verifier.verify(units, dialect, baseline, settled)` as `SettledOutcomes`; the shorter forms and `Verifier.findings` take none. A state that waits for an actor is left out: the core would lift an outcome of an act too, and pm settles none (`OutcomeCoverageCheck` gives a link the empty set), so the two verdicts stay the same. `ComposedUnitsGenericRulesTest` runs over the five compositions of `ComposedVersionsGoldenTest`, each lane and posture, and one with the merge left to the operator, where it composes one of them at one posture today. Both tests compose at `START` alone, where nothing is pruned by lane: they get the version after it too, for the lanes LAND and ADOPT over the plan unit of deliverable 4. The settled outcomes come from `InstancePruner.Pruned.settled()`, which has every kind of state; the helper `ComposedVersionsGoldenTest.settled` knows an `auto` and a `job` state alone and misses the calls. It pins every finding that is left, and the landing sorts them by the plan that takes them: PLAN-SE-12 (an outcome of a `job` or `composite_job` without a route, the settled outcomes of a composed file, `actions = [retry]` in the lane LAND), or cui-workflow. For a call the core honours the settled outcomes too, keyed by the unit and the state that make the call.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:** (1) the printed texts are equal for every line both parsers read, and the new cases fail without the `Spelling`; (2) for each kind of character one case in a description and one in a comment is refused by both parsers at the same place, an exit named with a reserved word (`consult`, `job`) is refused by both at the same place and by the same rule, and every unit of the test resources is still read; (3) no unit is refused for a parameter written `text?`; (4) the version after `START` composes in the lanes LAND and ADOPT over the plan unit with the specified router, and an exit no record settles is still refused, both without and beside a record of another state; (5) every composition is verified in every lane and posture, no finding is left for an outcome of an action or a call of the plan unit that its record settles, and the test fails when the settled outcomes are not handed over.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core. Deliverable 2 is an exception that changes only which texts are refused, deliverable 4 one that changes only which composed versions are admitted.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-30):** the optional flag of a parameter is answered by the dialect since #70 (~90 %, by reading): every parameter of an action is declared optional. Outcomes of a link stay unsettled in both verifiers (~80 %); not taken: that pm admits them, because it would change what the product admits without a case that needs it.
- **Settled (operator, 2026-12-30):** pm takes the core's stricter rule on characters (deliverable 2). A project unit that holds one is refused from then on. The core is not asked to admit them.
- **Operator decisions owed (R07):** none.
- Out of scope: running a primitive, an atom or a step (PLAN-SE-11); the record of the composed files in `PlanInstanceComposer` (PLAN-SE-12); the plan rules as checks (PLAN-SE-05); switching a loader and the one definition of the orders of `Canonical`, `Projection` and `WorkflowPrinter` (PLAN-SE-06); a change of the core.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: The printer of the core writes a blank between two tokens only where the text had one, unless the dialect has a `Spelling`; the plan dialect has none, and `Canonical` sorts fields and clauses and leaves the tokens as they are.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: cui-workflow@60b736b UnitPrinter.java:218,254,292,353; spi/Spelling.java; PlanDialect.java sets no spelling; Canonical.java:81-82 passes the tokens on
- OBSERVED: `BindingCheck` of the core lets an act require a parameter its action leaves optional and refuses the reverse; `verify.check.BindingCheck` of pm compares name, type and bounds, and `PrimitiveAction` declares every parameter as required.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: cui-workflow@60b736b BindingCheck.java:109-135; verify/check/BindingCheck.java:148-205; PrimitiveAction.java:99-108
- OBSERVED: `UnitFrontmatterReader` refuses control, format, line separator and paragraph separator characters; the core refuses also a space other than the blank, private use, surrogates and unassigned characters.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: UnitFrontmatterReader.java:1055-1066; cui-workflow@60b736b Characters.java:40-56
- OBSERVED: `ComposedUnitsGenericRulesTest` composes the merged fixture alone, at one posture; `ComposedVersionsGoldenTest` knows five compositions and every posture.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: ComposedUnitsGenericRulesTest.java:36-70; ComposedVersionsGoldenTest.java:60-73
- OBSERVED: `CallContractCheck` never reads `CheckContext.settledOutcomes`, and `InstancePruner.settledOutcomes` lists the outcomes of a call too.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: CallContractCheck.java names no settled outcome; OutcomeCoverageCheck.java:53; InstancePruner.java:164-171,262-276
- OBSERVED: No test composes the lanes LAND or ADOPT after `START` over a plan unit that calls the phases.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: ComposedVersionsGoldenTest START only; unchanged since 614279637
- OBSERVED: The merged form of #70 has an overload of `Verifier.verify` that takes the settled outcomes by unit and state, for actions, acts and calls; the outcomes of a step are left to its step kind.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: cui-workflow@60b736b Verifier.java:85-104; SettledOutcomes.java; OutcomesCheck.java:61-82; CallsCheck.java:77-86
- OBSERVED: `UnitFrontmatterReader` reads an exit named with a reserved word, and the core refuses it.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: UnitFrontmatterReader.java:400-405; cui-workflow@60b736b Declarations.java:138-151

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/UnitFrontmatterReader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowLexer.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/UnitFrontmatterReaderTest.java`
- OBSERVED: `pm-workflow/doc/adr/workflow-dsl/007-refused-characters-and-frontmatter-bounds.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-dialect/001-the-plan-dialect-reads-through-a-projection.adoc`
- OBSERVED: `doc/specification/workflow-dsl/01-grammar.adoc`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/PrimitiveActionTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ComposedUnitsGenericRulesTest.java`
- HYPOTHESIS: `pm-workflow/src/test/resources/unit-fixtures/routed/plan.pmwf`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/ComposedVersionsGoldenTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/CallContractCheck.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/AdditionalRulesTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`
- OBSERVED: `pm-workflow/src/test/resources/verify/golden/composed.golden`
- OBSERVED: `doc/specification/workflow-dsl/09-plan-instance.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-verify/`
- `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/owed-outside.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-SE-09
- Compared with the merged #70, #73 and #74 (`60b736b`) on 2026-12-31 and with `main` at `4d3f4aab5`, PLAN-SE-09 (#1385) included, on 2027-01-01: read, not run.
- Changes `ComposedUnitsGenericRulesTest` and `ComposedVersionsGoldenTest`, whose imports part 2 of PLAN-SE-02 (#1361, landed 2026-12-30) changed.
- Before PLAN-SE-11, PLAN-SE-12 and PLAN-SE-05, which change the package `dialect` too.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-10-the-dialect-and-the-product-agree.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
