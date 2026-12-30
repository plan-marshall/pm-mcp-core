# PLAN-SE-09: The dialect follows the core

epic: pm-mcp-core-shared-engine
workstream: WS-02-the-engine
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: `workflow-dialect.adoc`, `workflow-plan.adoc`, `workflow-verify.adoc`; ADRs in `pm-workflow/doc/adr/workflow-dialect/`, in `workflow-dsl/` for deliverable 3 and in `workflow-verify/` for deliverable 5. No log message is added.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Read the merged form of cuioss/cui-workflow#73 first**, code and pages, and say in the progress note where it differs from what this spec says of it: deliverable 1 was written from the outline, before a pull request existed. #70 is merged (pull request 76, `7f4df28`, ADR-0020 there) and this spec was compared with it on 2026-12-30.

## Objective

The plan dialect of PLAN-SE-01 takes what `workflow-core` admits since cuioss/cui-workflow#70 and #73, so that the builds of this repository are green on the published snapshot. It then closes the differences between the dialect and the product that PLAN-SE-01 left and that PLAN-SE-03, -05 and -06 would meet. No caller of the product uses the dialect yet; only deliverables 3 and 5 change what the product admits.

## Deliverables

**Two pull requests.** Part one is deliverable 1 alone. It merges first and as soon as it is green, because every other pull request of this repository is red until then. Part two is deliverables 2 to 5. One commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The dialect takes the productions #73 admits (part one).** `Mutations.GAPS` pins nine altered lines the core refused; `PlanUnitReaderTest` fails for each the new snapshot reads. (a) A reserved word as the id of a link, as its suffix and as the name of an entry is free in the core: `PlanWords.RESERVED_OUTSIDE_LINK_IDS` goes, `consult` is handed to the core as reserved like the others, and `Projection` keeps refusing a reserved word where the product does and the core does not. (b) `text` is registered as a type of an input; its bounds are those `UnitFrontmatterReader` checks. (c) A bracketed list as `input_default` needs no code. (d) A unit of another format: the dialect gives a finding of its own (`OtherFormat` in the outline of #73), one rule id for an older and one for a newer format, so that PLAN-SE-06 can keep the two answers `UnitValidation` gives. The core refuses such a unit in any case, while `WorkflowParser` reads it: this one difference stays, is pinned as such and is named in the guide. (e) The placeholder of a link id is admitted by a predicate, for the identifiers `WorkflowParser` admits. The other eight lines move to the lines both parsers read. The guide (_Productions without a Place_ and the rows that point to it), ADR workflow-dialect/001 and the row of the register of owed work say what is left.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The dialect prints the blanks of the product (tests first).** The core keeps the distance the tokens of a clause had in the text, `WorkflowPrinter` writes the canonical one: `declare wait_after=[]` and bounds written with blanks come out differently, and another text is another digest. `Canonical` gives the tokens the canonical distance before the core prints them. The altered lines of `Mutations` that both parsers read are printed by both and compared, so the next difference shows; one that is found and not closed here is named in the landing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **pm and the core refuse the same characters (tests first).** The core refuses a space other than the blank (a no-break space), a character of private use, one that is not assigned and half a surrogate pair, in the frontmatter and in a comment. pm refuses only control and format characters and the two separators. pm takes the rule of the core: `UnitFrontmatterReader` and `WorkflowLexer` refuse the same kinds, comments included, with pm's rule id and the place of the character. The specification (_Admitted characters_) and ADR workflow-dsl/007 say so. No unit in the repository holds such a character; the run repeats that search over the units of `plan-marshall-mcp`. The core checks the `instance` line too, whose JSON pm writes: the run shows that no value of a header can hold such a character, or reports the one that can before it changes the reader. A project unit that holds one is refused from then on, with a message that names the character.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Every fixture composition is held against the core, with what its prune records settle (tests first).** `PlanUnitVerifier.verify` takes the settled outcomes by the id of the unit and the id of the state (`Map<String, Map<String, Set<String>>>`, because no type of the core leaves `dialect`) and hands them to `Verifier.verify(units, dialect, baseline, settled)` as `SettledOutcomes`; the shorter forms and `Verifier.findings` take none. A state that waits for an actor is left out: the core would lift an outcome of an act too, and pm settles none (`OutcomeCoverageCheck` gives a link the empty set), so the two verdicts stay the same. `ComposedUnitsGenericRulesTest` runs over the five compositions of `ComposedVersionsGoldenTest`, each lane and posture, and one with the merge left to the operator, where it composes one of them at one posture today. Both tests compose at `START` alone, where nothing is pruned by lane: they get the version after it too, for the lanes LAND and ADOPT over the plan unit of deliverable 5. The settled outcomes come from `InstancePruner.Pruned.settled()`, which has every kind of state; the helper `ComposedVersionsGoldenTest.settled` knows an `auto` and a `job` state alone and misses the calls. It pins every finding that is left, and the landing sorts them by the plan that takes them: PLAN-SE-03 (an outcome of a `job` or `composite_job` without a route, the settled outcomes of a composed file), PLAN-SE-05 (`actions = [retry]` in the lane LAND), or cui-workflow. For a call the core honours the settled outcomes too, keyed by the unit and the state that make the call. **The parameter written `text?` binds:** since #70 an act may require what its action leaves optional, and only the reverse is refused. `PrimitiveAction.parametersOf` declares every parameter optional (it declares every one as required today), because an action has one declaration and pm never compares the flag; `text` and `text?` then both pass, as in pm. The act's own declaration still says what an actor has to send. `every-construct.pmwf`, which has both forms for one action, gets its row in `PlanUnitVerifierTest` without that finding; `PrimitiveActionTest` and `PlanDialectTest` pin the new flag, and the guide says why the action declares it so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
5. **A settled outcome holds for a call in pm's own verifier (tests first).** `InstancePruner` settles the outcomes of a call whose routes were all pruned, and `CheckContext` has them, but `CallContractCheck` never reads them (`OutcomeCoverageCheck` alone does) and refuses each exit the call does not route. In the lanes LAND and ADOPT the planning phases are pruned from the first version after `START`, and with them routes of kept calls: by the state catalogue `loop_back_outline` of `phases.finalize` into `phases.outline-rework`, in the fixture `deep` and `light` of `phases.init`. By reading, no such version composes (`invariant_failed`). `CallContractCheck` counts a settled outcome as routed, for the exits of the called unit and `stepped_out`; every other part of the rule stays, and a unit verified without prune records is refused as today. **The fixture:** `unit-fixtures/defaults/plan.pmwf` cannot show it. It calls each phase straight from the one before, so in the lane LAND `phases.execute`, and in ADOPT `phases.finalize` with the two gates, are reached from pruned states alone, and Rule 3 refuses the version whatever is settled (the core's `verify.graph` too). The specified plan unit reaches its phases through the router `phases.route` (state-catalogue/18). The test gets a plan unit of its own with that router; the default fixture and its golden files stay, and Rule 3 is not touched. The specification (_Outcomes settled by a prune_, which names Rule 2 alone), the guides of `plan` and `verify` and an ADR in `pm-workflow/doc/adr/workflow-verify/` say so; the specification says there too, as the guide does, that an outcome of a link, of a `job llm` and of a question is never settled. The first step is the failing test; if such a version composes, the deliverable ends there and the landing says why.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) the full `verify` is green on the published snapshot that has #70 and #73; eight of the nine lines give the same tree in both parsers, the line with format 2 gives the finding of the dialect for a newer format and a line with format 0 that for an older one, and no name in the code or the guide speaks of a gap that is closed; (2) the printed texts are equal for every line both parsers read, and the new cases fail without the change of `Canonical`; (3) for each kind of character one case in a description and one in a comment is refused by both parsers at the same place, and every unit of the test resources is still read; (4) every composition is verified in every lane and posture, no finding is left for an outcome of an action or a call of the plan unit that its record settles, the test fails when the settled outcomes are not handed over, and no unit is refused for a parameter written `text?`; (5) the version after `START` composes in the lanes LAND and ADOPT over the plan unit with the specified router, and an exit no record settles is still refused, both without and beside a record of another state.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core. Deliverable 3 is an exception that changes only which texts are refused, deliverable 5 one that changes only which composed versions are admitted.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-30):** part one does not wait for PLAN-SE-02. When the snapshot of #73 is published, its pull request is red too and needs part one (~85 %). The optional flag of a parameter is answered by the dialect since #70 (~90 %, by reading): every parameter of an action is declared optional. Outcomes of a link stay unsettled in both verifiers (~80 %); not taken: that pm admits them, because it would change what the product admits without a case that needs it.
- **Operator decisions owed (R07):** none.
- **Settled (operator, 2026-12-30):** pm takes the core's stricter rule on characters (deliverable 3). A project unit that holds one is refused from then on. The core is not asked to admit them.
- Out of scope: running a primitive, an atom or a step (PLAN-SE-03); the plan rules as checks (PLAN-SE-05); switching a loader and the one definition of the orders of `Canonical`, `Projection` and `WorkflowPrinter` (PLAN-SE-06); the record of the composed files in `PlanInstanceComposer` (PLAN-SE-03); a change of the core.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The pull requests of this plan** are decided above and need no question. The lane goes through its sections 2 to 7 once for each, one after another, each from the merged `main`; the progress file runs on, and the one landing message is filed after the last and names them all. Where one would pass the 100 files a review covers, the lane asks the operator before it splits it further; each part is green on its own.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: `Mutations.GAPS` pins nine lines, and `PlanUnitReaderTest.gapIsRefusedByTheCore` asserts for each that the core refuses it by the rule named.
  - verdict: corroborated | checked_at: dd738b959 | by: pm-mcp-core-shared-engine/handle-open | rescoped: n/a | evidence: Mutations.java:52-61; PlanUnitReaderTest.java:232-244
- OBSERVED: `version.cui-workflow` is `0.1.0-SNAPSHOT`, which each build looks up anew, so the publication of a new snapshot changes the result of a build without a commit here.
  - verdict: corroborated | checked_at: dd738b959 | by: pm-mcp-core-shared-engine/handle-open | rescoped: n/a | evidence: pom.xml:71; .mvn/settings.xml updatePolicy always
- OBSERVED: The printer of the core writes a blank between two tokens only where the text had one; `Canonical` sorts fields and clauses and leaves the tokens as they are.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 UnitPrinter.java, unchanged since 280eeb8; Canonical.java, no token is changed
- OBSERVED: `BindingCheck` of the core lets an act require a parameter its action leaves optional and refuses the reverse; `verify.check.BindingCheck` of pm compares name, type and bounds, and `PrimitiveAction` declares every parameter as required.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 BindingCheck.java:109-132; verify/check/BindingCheck.java:148-205; PrimitiveAction.java:104
- OBSERVED: `UnitFrontmatterReader` refuses control, format, line separator and paragraph separator characters; the core refuses also a space other than the blank, private use, surrogates and unassigned characters.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: UnitFrontmatterReader.java:1055-1064; cui-workflow@7f4df28 Characters.java:40-56
- OBSERVED: `ComposedUnitsGenericRulesTest` composes the merged fixture alone, at one posture; `ComposedVersionsGoldenTest` knows five compositions and every posture.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: ComposedUnitsGenericRulesTest.java:46-57; ComposedVersionsGoldenTest.java:60-73
- OBSERVED: `CallContractCheck` never reads `CheckContext.settledOutcomes`, and `InstancePruner.settledOutcomes` lists the outcomes of a call too.
  - verdict: corroborated | checked_at: dd738b959 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: CallContractCheck.java:174-255; OutcomeCoverageCheck.java:53; InstancePruner.java:164-171,262-276
- OBSERVED: No test composes the lanes LAND or ADOPT after `START` over a plan unit that calls the phases.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: ComposedVersionsGoldenTest START only; the four composition tests changed in import lines alone since dd738b959
- HYPOTHESIS: The merged form of #73 has the shape of its outline of 2026-12-30: `Dialect.Builder.otherFormat`, a predicate for placeholders, `text` admitted by `Dialect.Builder.build`. Confirm at `cuioss/cui-workflow`, `workflow-core`, package `spi` (verify-at-outline).
- OBSERVED: The merged form of #70 has an overload of `Verifier.verify` that takes the settled outcomes by unit and state, for actions, acts and calls; the outcomes of a step are left to its step kind.
  - verdict: corroborated | checked_at: e53ca6935 | by: pm-mcp-core-shared-engine/analyze | rescoped: n/a | evidence: cui-workflow@7f4df28 Verifier.java:85-104; SettledOutcomes.java; OutcomesCheck.java:77-81; CallsCheck.java:77-86

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- OBSERVED: `pm-workflow/doc/developer/workflow-dialect.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-dialect/001-the-plan-dialect-reads-through-a-projection.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/UnitFrontmatterReader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowLexer.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/UnitFrontmatterReaderTest.java`
- OBSERVED: `pm-workflow/doc/adr/workflow-dsl/007-refused-characters-and-frontmatter-bounds.adoc`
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
- OBSERVED: `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Not waited for: cuioss/cui-workflow#74. Its point 5 (the spacing of tokens the printer does not read) would replace the column rewriting of `Canonical`; deliverable 2 is built without it.
- Depends on: PLAN-SE-01
- Waits outside this epic: **cuioss/cui-workflow#73 has landed and its snapshot is published** (operator, 2026-12-30: no plan before both issues). #70 has landed on 2026-12-30, its snapshot is `0.1.0-20261230.182457-33`, and by reading it turns no test of this repository red. When #73 has landed, this plan is the first to start.
- Part two changes `ComposedUnitsGenericRulesTest` and `ComposedVersionsGoldenTest`, whose imports part 2 of PLAN-SE-02 (#1361, landed 2026-12-30) changed.
- Before PLAN-SE-03 and PLAN-SE-05, which change the package `dialect` too.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-09-the-dialect-follows-the-core.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
