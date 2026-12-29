# PLAN-AR-35: A gate is judged by the command that ran, and console output is no failure

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: build-parsers-and-gate-honesty (`done`); this plan reopens no package row of `doc/plans/README.adoc` and touches none

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-35-a-gate-is-judged-by-the-command-that-ran.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s6), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** Write the test first and quote its failing assertion message in the pull request.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc`, `pm-core/doc/developer/core-buildsystem.adoc`, `pm-core/doc/developer/core-domain.adoc` and `pm-runtime/doc/developer/runtime-job.adoc`. The ADRs named below are amended in place with a dated amendment section; no new ADR is expected.
- R12: no log record is added or changed.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at `main` `92e3b0558` (2026-12-28, #1323), whose files of this surface are those of `9b1dc6f8f` (#1308). Re-read each point at the head you start from and say in the progress note what you found. A line number here may have moved.

## Objective

PLAN-AR-33 let the scope of the command say what a gate without tests examined. Reading its landing showed two ways in which that is not yet true, and one older fault beside them. **The step does not ask which command ran:** it looks at the modules of the plan alone, so a green `maven:quality-gate` over a plan that touched only npm modules is recorded as a fresh quality gate, although no tool looked at one of them. **A command that chains tools stops at its first failure:** with `eslint . && tsc --noEmit` an ESLint error of the base ends the run, and the red passes as the base's although the type check, where the plan's own error is, never ran. **A passing Jest run whose tests write to the console is read as a failure,** so its job never succeeds. This plan closes the three and corrects the false sentences the last two landings left.

## Provenance

- `landings/PLAN-AR-33.md` (PR #1308, merge `9b1dc6f8f`): L3-1 and L2-2 (deliverable 1), L3-2 (deliverable 2), L3-3 (deliverable 3), L2-1, L2-3, L2-4, L2-5, L2-6 and the false sentence the run reported itself (deliverable 4).
- `landings/PLAN-AR-34.md` (PR #1313): the two false sentences L2-1 and L2-2 (deliverable 4).
- L1-1 of `landings/PLAN-AR-33.md`: the fault of deliverable 1 goes back to the spec of PLAN-AR-33, which decided by the family of the footprint and did not name the command's own.
- Orchestrator's decisions of 2026-12-28, each above the threshold of 70: the build system is read from the budget key of the job, which the step holds already, and no member is added to `GateInput` (80); a chain keeps its evidence only where the failing tool is its last link (75); a block that states no failure is not filed at all, instead of filed as a warning (75).

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first.

1. **The scope of a command decides only for the build system that ran it (tests first, R10).**
   - Done when: (a) `ChangeLedgerRowStep` lets the scope of the command decide the population only where the build system of the job's budget key (`npm` in `npm:quality-gate`, `pyproject` in `pyproject:quality-gate@lib`) is the one the footprint modules belong to: npm for modules of the npm family, pyproject for modules of the Python family. For every other build system, `maven`, `gradle` and an unknown one among them, the log decides as it did before PLAN-AR-33, and its unknown or missing population withholds the row. (b) The build system is read from the job record the step has, by the grammar `BuildOutputParser` uses, stated once and not copied. (c) Tests that fail at the base, end to end in `ChangeLedgerRowStepTest` for `quality-gate` over a footprint of npm modules alone: a passing `maven:quality-gate` gets no fresh row, a passing `pyproject:quality-gate` gets none, and a red `maven:quality-gate` whose failures all stand on the base gets a failed `build` row and no `baseline_red` one. The cases of PLAN-AR-33 keep their result, with the budget key of the build system they are about: today every job of that test class carries `maven:verify`. (d) A test for the half of PLAN-AR-33 5(a) that has none: a gate without tests whose command was scoped to another module gets no row, also where its log names the module of the footprint. It is a pin and reported as such. (e) ADR `core-build/019` is amended with a dated section; item 1 of Gate Honesty Verification, the Javadoc of `FootprintLabels` and of the step, and `runtime-job.adoc`, which does not name the rule of the command's scope at all today, say the rule with this condition. The rows of ADR `035` that cite moved lines of `ChangeLedgerRowStep` are derived again.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A chain of commands that stopped gives no evidence (tests first, R10).**
   - Done when: (a) npm prints the command line of the script it runs (`> eslint . && tsc --noEmit`, behind the line `> web@1.0.0 lint`). A red log of ESLint, TypeScript or Jest in which such a line chains commands with `&&` says `everyFailureFiled` only where the last link names the tool of the parser (`eslint`, `tsc`, `jest`) and no other link does: then every link before it ended well and none was left out. A chain whose last link names no tool (`npm run lint && npm run format:check`) gives no evidence. A log without such a line is judged as today. (b) The run records the form in which the installed npm versions print that line, npm 12 among them, before it writes the rule; a form that differs is taken as printed. (c) Tests that fail at the base: `eslint . && tsc --noEmit` with an ESLint red gives `false`, and end to end in `ChangeLedgerRowStepTest` its red under `npm:quality-gate`, the same on both sides, gets a failed `build` row; the same for `jest && tsc --noEmit` under `npm:module-tests`. Controls that stay `true`: the same chain with a red of `tsc`, `npm run build && jest` with a Jest red, and every complete log of the existing tests. (d) The guide says what stays unseen: a run with `npm --silent` and a chain in a command of a Python project print no command line. The known limit "one script runs Jest and then such a tool" is narrowed to what is left of it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Console output and warnings are no failures of a Jest run (tests first, R10).**
   - Done when: (a) `JestOutputParser` files no diagnostic for a block that states no failure (`● Console`, `● Validation Warning:`, `● Deprecation Warning:`, the titles `JestFailureEvidence` holds), so a passing run with one has the status success and its success marker, and a failing run is compared with the base without it. (b) The rule stands once: the parser and the evidence read the same titles. (c) Tests that fail at the base: a passing log with each of the three blocks has its marker and no diagnostic; under `npm:module-tests` with exit `0` its job is `succeeded` (`BuildOutputParserTest`); the same failing test with other console output on the two sides gets its `baseline_red` row (`ChangeLedgerRowStepTest`). The passing log with a console block is recorded with an installed Jest. Controls: a failing run with a console block stays red and complete; tests that are themselves named `Console` still leave the member `false`. (d) ADR `core-build/003` is amended, because this is a deliberate change against the ported parser, and `core-build.adoc` no longer says that these blocks are filed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The documents say what is true (no test; documentation).**
   - Done when: (a) `core-build.adoc` and ADR `core-build/019` name as a limit that what the project's own `lint` script or a tool's configuration leaves out is not seen (condition 5(d) of PLAN-AR-33, met in the ADR alone). (b) The list of the ways in which a failure stays unseen gives no wrong number: it says "six" and leaves out the finding a Maven plugin prints at `[INFO]` only, which the same guide states further up. (c) The paragraph on the labels of `FootprintLabels` stands under _The examined population_ again and not under _The scope of the command_, which compares paths and uses no label. (d) The guide, the Javadoc of `NpmScriptFailure` and the comment of `JestFailureEvidenceTest` say of `npm notice run <package>@<version> <script>` that a run of npm 12.2.3 printed it (recorded 2026-12-27), not that a review reported it. (e) `core-buildsystem.adoc` says of the default format of ruff only what was recorded, with ruff 0.17.8, and not "since 0.5". (f) `core-domain.adoc` and ADR `core-discovery/014` say that the evaluation of a rule reads no working tree, not that the package `core.domain` reads none: four of its classes read files. (g) The same ADR no longer names a "follow-up on the confined traversal"; no such plan exists, and the point is stated as a limit. (h) The row of the `GateInputs` adapter in `doc/plans/owed-outside.adoc` says that the scope decides only for the build system whose command ran (deliverable 1).
   - Skills: pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: documenter

The plan adds its own entry to `doc/Traceability.adoc` beside the one of PLAN-AR-33, in the same form.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **When in doubt a failure is the plan's.** No case is added in which a failure nobody filed is excused. Deliverables 1 and 2 only take rows and evidence away; deliverable 3 changes what counts as a failure and leaves every failing test filed.
- Not changed: a footprint that mixes build systems is still left to the log (its consequence is a question to the operator, recorded in `epic.md`); `BaselineRedRow`, `OutcomeDerivation`, `FreshnessGate`, the members of `GateInput` and `ParsedBuild`, the fingerprint and its pinned digests, every format version (R13), and the catalogue `build-systems.json`.
- Not taken here: the points that stay in `closing-register.md` of the epic. Anything the run finds beyond this spec is recorded in its landing message, not built.
- Owed outside (R24): only the wording of the adapter's row, deliverable 4(h).
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (R20, ADR `doc/adr/026`); a test that needs a double uses EasyMock.
- Recorded logs: npm, Jest and ESLint run in a temporary directory outside the repository, with no change to the machine's own installation. Where a tool cannot be run, the form comes from its published source, and the pull request says so.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included. Where this line and `land-spec` differ on how a build is started, waited for or combined, `land-spec` holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux; `land-spec` says how a full build is judged there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `ChangeLedgerRowStep.populationProblem` decides by the gate kind and the families of the footprint and never reads the build system of the job; `GateInput` has no member for it — read at `ChangeLedgerRowStep.java`.
  - verdict: corroborated | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: populationProblem reads gateKind, footprintModules and selection alone; GateInput has no build-system component
- OBSERVED: the budget key of a build job starts with its build system, and `BuildOutputParser` reads system and verb from it — read at `BuildOutputParser.java`.
  - verdict: corroborated | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: buildSystemRecord and verb split the budget key at the colon
- OBSERVED: every job of `ChangeLedgerRowStepTest` has the budget key `maven:verify`, also where the test is about npm or Python — read at `ChangeLedgerRowStepTest.java`.
  - verdict: corroborated | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: settled() sets budgetKey maven:verify and every settle call uses it
- OBSERVED: `everyFailureFiled` of ESLint, TypeScript and Jest reads no command line, and `NpmTool.isMarkedByAnother` sees a second tool only by its output — read at `NpmTool.java`, `EslintOutputParser.java`, `TypeScriptOutputParser.java` and `JestOutputParser.java`.
  - verdict: corroborated | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: the three parsers ask cut, isMarkedByAnother and their own count; no pattern reads a command line
- OBSERVED: npm prints the command line of a script with its chain; the recorded log `npm-tap-test-real.log` holds `> npm run lint && npm run build` — read at that fixture.
  - verdict: corroborated | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: npm-tap-test-real.log line 2; npm-eslint-errors.log and npm-jest-test-failure.log hold the plain form
- HYPOTHESIS: npm 12 prints the command line of a script in a form the rule can read — confirm with a recorded run at the start (verify-at-outline); the banner of npm 12 differs already (`npm notice run …`).
  - verdict: unverifiable | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: no recorded npm 12 log with a command line in this repository
- OBSERVED: `JestOutputParser` files every `●` block with a body as an error, and one filed diagnostic makes the status a failure and takes the success marker away — read at `JestOutputParser.java`.
  - verdict: corroborated | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: extractBlocks files each block with a body as ERROR; parseStripped needs an empty list for SUCCESS and printsPassingSummary needs SUCCESS
- HYPOTHESIS: Jest prints a `● Console` block below the header of a passing suite when a run has several suites — confirm with a recorded run at the start (verify-at-outline); a refutation narrows deliverable 3 to the two warnings.
  - verdict: unverifiable | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: known of Jest's reporter, no recorded passing log with the block here
- OBSERVED: the sentences deliverable 4 corrects stand on `main` — read at `core-build.adoc`, `core-buildsystem.adoc`, `core-domain.adoc`, ADR `core-discovery/014` and `NpmScriptFailure.java`.
  - verdict: corroborated | checked_at: 92e3b0558 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: core-build.adoc 749, 1219 and 1229; core-buildsystem.adoc 80; core-domain.adoc 131; ADR core-discovery/014 87-88 and 112; NpmScriptFailure 85

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/NpmTool.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/NpmScriptFailure.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/EslintOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/TypeScriptOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestFailureEvidence.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FootprintLabelsTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/EslintOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/TypeScriptOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestFailureEvidenceTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildOutputParserTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/003-the-six-remaining-parsers-and-their-deliberate-changes.adoc`
- OBSERVED: `pm-core/doc/adr/core-build/019-the-examined-population-and-the-artifact-pattern-table.adoc`
- OBSERVED: `pm-core/doc/adr/core-discovery/014-a-file-rule-is-answered-by-the-crawl-and-stays-out-of-the-record.adoc`
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- OBSERVED: `pm-core/doc/developer/core-build.adoc`
- OBSERVED: `pm-core/doc/developer/core-buildsystem.adoc`
- OBSERVED: `pm-core/doc/developer/core-domain.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Overlaps with: every plan appends to `doc/Traceability.adoc`, so the run reads the head of `main` first and keeps both hunks.
- Adjacent to: `OutcomeDerivation` reads the success marker of deliverable 3 and is not changed.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-35-a-gate-is-judged-by-the-command-that-ran.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
