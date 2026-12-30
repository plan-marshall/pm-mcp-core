# PLAN-AR-39: What the parsers and the scan miss

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
package: none; leftovers of landings (R22)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-39-what-the-parsers-and-the-scan-miss.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s8), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `core-build.adoc`, `core-config.adoc`, `provider-ci.adoc`. ADRs: `core-build/017` amended (the chain rule), `workflow-model/005` corrected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Verify first.** Every claim below was read again at `main` `6e1fbab64` (2026-12-30), after PLAN-CL-120 had landed in full (#1351, #1359, #1365). Re-read them at your start.

## Objective

Three small holes, each in one place. A red `ruff check` in its full form gives no located finding, because the parser knows the concise lines alone. A Jest suite that never ran counts as examined when it printed to the console. The scan of PLAN-AR-36, which keeps the tests from reading the specification, misses two forms of a path. The plan closes them and corrects the sentences the landings of PLAN-AR-35 and PLAN-AR-36 found false or incomplete.

## Provenance

- `landings/PLAN-AR-35.md`: L3-1 (deliverable 2), L1-3 and L3-3 (deliverable 3).
- `landings/PLAN-AR-36.md`: L2-1, L2-2, L2-3, L1-4, L3-1 and L3-2 (deliverables 4 and 5, under R22).
- Split on 2026-12-30 (operator: at most six deliverables, a soft cap, for the runbook lane; a further plan where necessary): taken out of PLAN-AR-37, whose deliverables 2(e), 4(a) to 4(c) and 5 these were. No condition was dropped.

## Deliverables

Five deliverables, one commit per concern, in this order. They do not build on one another.

1. **A red of ruff has a located finding in its full form (tests first, R10).** `ruff check` prints its full form unless the alias says otherwise. `PyprojectOutputParser` reads that form too, from logs recorded with the ruff versions the run names, so that a red has a located finding.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A suite that never ran is not examined (tests first, R10).** `PendingFailState` takes a block of output (`● Console` and the warnings, as `JestFailureEvidence` knows them) for no executed test; a suite whose only other block is `Test suite failed to run` is not in the examined population. A failing test that is itself named `Console` stays one.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The documents name what the chain rule does not see.** (a) The guide `core-build.adoc` and ADR `core-build/017` name the `post…` scripts of npm beside the `pre…` scripts among what the chain rule does not see. (b) Item 4 of _Gate Honesty Verification_ says that a chain is evidence only where nothing beside its `&&` leaves open what ran, and links the guide for the forms.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
4. **The scan finds the two forms it misses (tests first, R10).** (a) `DocumentReads` also finds `doc/Specification.adoc` and `doc/ImplementationWatch.adoc`, which a documentation-only pull request changes without a build. (b) A path that ends in `resolve("doc")` below any root (`Files.walk(root.resolve("doc"))`) is counted first and then either found or named as a limit, as _Done when_ (4) says.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The guides say what the schema pins and the CI list check now.** The four sentences _Done when_ (5) names.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter

**Done when:** (1) a ruff red in its full form gives a finding with file and line, from recorded logs, and the concise form still gives its own; (2) the log of `FAIL`, `● Console` and `● Test suite failed to run` names no examined module and gives no `baseline_red` row, a pin with a real failing test beside the console output keeps its module; (3) the guide and the ADR name the `post…` scripts, and item 4 of _Gate Honesty Verification_ links the guide for the forms; (4) the scan `DocumentReads` also finds `doc/Specification.adoc` and `doc/ImplementationWatch.adoc`, with a fixture each that fails before the change; the run first counts what the scan would report for a path that ends in `resolve("doc")` below any root (`Files.walk(root.resolve("doc"))`): where no class of today has to be excepted for it, it is a hit with a fixture, else it is named as a limit in the Javadoc beside the others, and the pull request gives the count; (5) `core-config.adoc`, on the schema pins (lines 394 to 396 at `256b12047`), says that the population is every schema file of the module, and that no test reads the table of Configuration File Kinds, as `PM-WATCH-STORE-65` says already; ADR `workflow-model/005` line 73 and the row of `CatalogueWaitsTest` in `store-schemas.adoc` no longer say that a test compares with the State Catalogue, and the guide `provider-ci.adoc` says that the pull request, not a test, keeps the list of the `ci.` operations complete.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (the skill `runbook-lane` of `plan-marshall`), not `land-spec`. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Settled (Orchestrator, 2026-12-29):** the parser of ruff learns the full form, because an alias of the project takes no option from us (~75 %).
- **No Done-when asks for `succeeded`:** a clean ESLint, `tsc`, ruff or mypy run may stay `indeterminate` by ADR `runtime-job/016`. That is not changed here.
- Out of scope: the names of the commands and the sentences on Python aliases (PLAN-AR-37); every other minor of the two landings, which `closing-register.md` accepts.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- No dependency or plugin is added; no new hand-written test double. No test reads the specification (R10): the scan `DocumentReadScanTest` of each module fails for one, and a list this plan changes in the specification is changed in the test that holds it. Quality must not fall; no assertion is weakened.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, beside the build gate of the lane at the head. Where this line and the lane differ on how a build is started, waited for or combined, the lane holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux. A full build on macOS whose log names these alone counts as green; any other failure is judged as the lane says.
- Review: the lane says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `PyprojectOutputParser` knows ruff's concise lines alone — read at its patterns.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 256b12047, where the claim was read, and 6e1fbab64
- OBSERVED: a block `● Console` below a `FAIL` header sets `sawExecutedTest`, and `0 total` counts as measured — read at `JestOutputParser.PendingFailState` and `TestCounts.from`.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 256b12047, where the claim was read, and 6e1fbab64
- HYPOTHESIS: Jest prints the console output of a suite in front of `Test suite failed to run` — confirm by a recorded run before deliverable 2 (verify-at-outline); a refutation leaves the case as a unit test of the parser.
- OBSERVED: `DocumentReads.DOCUMENTS` names neither `doc/Specification.adoc` nor `doc/ImplementationWatch.adoc` — read at the class.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 256b12047 lines 74-75; unchanged at 6e1fbab64
- OBSERVED: `core-config.adoc`, ADR `workflow-model/005` and the row of `CatalogueWaitsTest` in `store-schemas.adoc` still describe a comparison with the specification — read at the three files.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: core-config.adoc:394-396, ADR 005:73 and store-schemas.adoc:856 read again at 6e1fbab64

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestFailureEvidence.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/assertions/DocumentReads.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/assertions/DocumentReadsTest.java`
- OBSERVED: `doc/implementation-watch/store-schemas.adoc`

New files the text implies: the recorded logs of ruff. The guides `core-config.adoc`, `core-build.adoc` and `provider-ci.adoc` and the two ADRs are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- Waits outside this epic (R23): none.
- Runs beside PLAN-AR-37 (no declared file is shared). Not beside PLAN-AR-38: both change `03-parsers-and-gates.adoc` and `ChangeLedgerRowStepTest`.
- Overlaps with: PLAN-CL-122 (`ChangeLedgerRowStepTest` alone); PLAN-KIT-16 (`03-parsers-and-gates.adoc`). The pairing is checked at the emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-39-what-the-parsers-and-the-scan-miss.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
