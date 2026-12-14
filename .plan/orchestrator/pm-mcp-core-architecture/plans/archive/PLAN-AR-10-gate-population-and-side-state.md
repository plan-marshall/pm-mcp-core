# PLAN-AR-10: The examined population and the untracked side state of a gate

epic: pm-mcp-core-architecture
workstream: WS-03-gate-honesty-and-build-chain
lane: runbook
package: build-parsers-and-gate-honesty (task 1, checks 1 and 5)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-10-gate-population-and-side-state.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-build/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the two remaining pure checks of the gate honesty on the `GateFacts` type of PLAN-AR-04. The examined population: from a parsed build, the modules and source files actually compiled and tested must be non-empty and cover every module mapped from the plan's realized file footprint. The untracked side state: the ignored paths that are no build output and no tool cache, filtered through a compiled artifact pattern table, capped at 100 with the total count, recorded in the gate's `side_state`. Neither blocks anything, and neither is rendered to the model.

## Provenance

- PLAN-V2-37 D1 (examined population): deliverable 1.
- PLAN-V2-37 D4 (untracked side state, with the artifact pattern table): deliverable 2, re-cut to the specification of `820d9a5c` (`job-runtime/03-parsers-and-gates.adoc:104`): the ignored listing is an operation of the git contract (CLI variant `git status --porcelain --ignored`, native variant JGit, ignored directories collapsed in both), so this plan filters and records it and does not compose a `git` command itself.
- PLAN-V2-37 D5 (documentation for these checks): folded into deliverable 2 (R06); not a deliverable.
- PM-WATCH-JOB-39 (the plan's completion report lists the side state of a plan that lands without CI): the record is built here, the report is the closure epic's.
- Items 2, 3 and 4 of the Gate Honesty Verification are PLAN-AR-04; the `side_state` object type is defined there.
- Leftover of PLAN-AR-14 (landing 2026-12-13, `landings/PLAN-AR-14.md`, C1, C3, E2, F1): deliverable 3; it shares the parsers and `core.build` with deliverables 1 and 2.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The examined population (check 1; tests first, R10).** From a parsed build, the set of modules and source files actually compiled and tested must be non-empty and must cover every module mapped from the plan's realized file footprint (the mapping through the module roots and the build map arrives as input). `ParsedBuild` is extended with the examined modules the log names (a parser whose log names none says so, and the population is then `UNKNOWN`, never "empty and fine"); the extension is recorded in an ADR beside the skipped-test extension of PLAN-AR-04.
   - Done when: an empty population is refused, a footprint module missing from the log is named, a complete population passes, and a log that names no modules gives `UNKNOWN`, never a pass (matched controls over each parser family: Maven, Gradle, npm, pyproject). Each fails at `820d9a5c` (no population check) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The untracked side state, the artifact pattern table and the documentation of both checks (tests first, R10).** A compiled, test-pinned artifact pattern table in `core.build` (build output, dependency and tool caches, for example `target/`, `node_modules/`, `build/`, `__pycache__/`); a pure function from the listing of ignored paths to the `side_state` record: every path that matches a table entry or lies under `.marshall/**` is dropped, the rest is recorded, at most 100 paths with the total count (the bound is the fixed compiled constant of Timeouts & Budgets). It blocks nothing, changes no `gate_coverage`, and is not rendered to the model. The listing arrives through a seam implemented by the git contract operation (PLAN-PV-01); no `git` call is made here. Documentation inside this deliverable (R06, R05): the two sections of `core-build.adoc`, the ADR for the artifact pattern table and the examined population, the condense of § Gate Honesty Verification items 1 and 5, the amendment or deletion of PM-WATCH-JOB-39 where covered, and the Traceability rows of PM-EXEC-6.
   - Done when: an ignored fixture file a worker created is in `side_state` while `target/` and `node_modules/` are not; a path under `.marshall/` is dropped; 150 ignored paths give 100 paths and a total of 150; the table's entries are each pinned by a test; the record changes no `gate_coverage`. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The tests and statements of PLAN-AR-14 that cannot fail or that the code refutes (tests first, R10; leftover of PLAN-AR-14).** PLAN-AR-14's landing analysis left four items in `core.build`: the most-severe-first sort of `BaselineVerdictEngine.occurrencesOnTheBase` (`:166-168`) is covered by no test (a mutation removing it survives, because every mixed-severity case uses a base that the floor already filters); the Javadoc and the ADR claim a bound in code points that never splits a surrogate pair, with no test at the boundary; `SkippedTest.moduleOf("/x.js")` answers `x.js` (the file name as a module) while its Javadoc says a path without another segment to name is `root` (`SkippedTest.java:93-103`); and `core-build.adoc` says a log the schema accepts is always parsed to the end, which one removed throw path does not make true. Re-read the points at the head of `main` first (landing record `landings/PLAN-AR-14.md`, C1, C3, E2, F1).
   - Done when: (a) a test with a plan list of one WARNING and one ERROR of the same fingerprint against a base holding one ERROR asserts WHICH diagnostic is baseline (the ERROR) and fails when the most-severe-first sort of BaselineVerdictEngine.occurrencesOnTheBase is removed (recorded mutation run); (b) a message with a supplementary character straddling the 400th code point yields a fingerprint input that never splits the surrogate pair, asserted, as the Javadoc and the ADR claim; (c) SkippedTest.moduleOf of a path with a leading separator and a file name only (`/x.js`) answers what its Javadoc says (`root`, the file name is no module) or the Javadoc says what the code answers, pinned by a test either way, and the choice is the label alignment with TestScopeDivergence.moduleForPath that PLAN-AR-11 inherits; (d) the sentence of core-build.adoc that a log the schema accepts is always parsed to the end is corrected to what the change removes (one throw path of SkippedTest.recorded). Each test fails at the head of main, or its mutation survives there, with a run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: the gate coverage facts, the test-scope divergence and the verdict engine (PLAN-AR-04); the baseline proof, the freshness gate and the settlement step that stamps the ledger (PLAN-AR-11); the second check of a pushed plan by CI (the finalize pipeline); the rendering of the side state (never rendered) and the completion-report listing (closure epic).
- Owed outside: PLAN-PV-01 (providers epic): the git contract operation `git.status --ignored` that lists the ignored paths in both variants; `plan-marshall/plan-marshall-mcp`: the call of the operation and the registration of the settlement step.
- `core.build` already holds `TestsPopulation` (`MEASURED`/`UNMEASURED`); the outline reuses it for the examined population or names in the ADR why the population needs its own type (grilling 2026-12-11).
- Operator decisions owed (R07): none expected. The contents of the artifact pattern table beyond the three named families (build output, dependency caches, tool caches) are this plan's decision and are recorded in its ADR; an entry that would hide a worker-created file is rejected, not added.
- ADR rule (R11): next free number at outline time, renumbered against `origin/main` before finalize; never assume a number.
- No dependency or plugin is added; `pom.xml` is not edited; format version 1 stays (R13); no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: no population check, side-state record or artifact pattern table exists in `pm-*/src/main` at `820d9a5c`; `ParsedBuild(diagnostics, status, successMarker, testCounts, noTestsRan)` carries no module list (`pm-core/src/main/java/de/planmarshall/core/build/ParsedBuild.java:44-49`).
- OBSERVED: the specification states the side-state listing as a git contract operation with a CLI and a native variant, the filter and the bound of 100 (`doc/specification/job-runtime/03-parsers-and-gates.adoc:104`; `doc/specification/timeouts/03-retention-harness-config.adoc:292-298`); `GitOperations` has no status or ignored-listing operation (`GitOperations.java:35-163`).
- OBSERVED: `side_state` is one of the eight required members of the closed `gate_facts` block (`pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json:124-`).
- HYPOTHESIS: the git contract operation returns a parsed list of ignored paths and not porcelain text — verify-first at the PLAN-PV-01 specification at the head; if it returns text, the porcelain parse joins deliverable 2 and its fixture set.
- HYPOTHESIS: the Maven and Gradle logs name their modules (the Maven reactor summary, the Gradle `Project` lines) and the npm and pyproject logs may not — verify-first at the parser fixtures; a family that names none is `UNKNOWN` and says so in the ADR.
- HYPOTHESIS: "source files actually compiled and tested" is reduced to modules in this plan because the logs seldom name files — verify-first against the specification text (`03-parsers-and-gates.adoc:88-92`); a files-level population is recorded as not derivable, not faked.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/build/ExaminedPopulation.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/PopulationCheck.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/ArtifactPatternTable.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/SideStateFilter.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/IgnoredPathSource.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/ParsedBuild.java`
- `pm-core/src/main/java/de/planmarshall/core/build/MavenOutputParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java`
- `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- `pm-core/src/test/java/de/planmarshall/core/build/PopulationCheckTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/build/SideStateFilterTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/build/ArtifactPatternTableTest.java` (new)
- `pm-core/doc/developer/core-build.adoc` [append]
- `pm-core/doc/adr/core-build/NNN-the-artifact-pattern-table-and-the-examined-population.adoc` (new; number at outline, R11)
- `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/plans/build-parsers-and-gate-honesty.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/build/GateFacts.java` (PLAN-AR-04 owns the type; this plan only fills its `side_state` member through the type's public constructor), `pm-core/src/main/java/de/planmarshall/core/store/JobRecord.java`, `job-record.schema.json`, `pm-providers/`, `doc/plans/README.adoc`, `pom.xml`.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/SkippedTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictMatchTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FailureFingerprintTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/TestScopeDivergenceTest.java`

## Dependencies and Sequencing

- Depends on: PLAN-AR-04, PLAN-AR-14
- Waits outside this epic: PLAN-PV-01 (providers epic) for the real ignored listing; the seam is tested with values, so the landing does not wait on it.
- Sibling plans: PLAN-AR-04, PLAN-AR-09 and PLAN-AR-11 also edit `core.build` and `core-build.adoc`; PLAN-AR-04 and this plan both extend `ParsedBuild` and the four output parsers (AR-04 the skipped tests, this plan the module list): this plan merges the base after AR-04 and extends the record, never replaces it. The footprint-to-module mapping arrives as an input value (deliverable 1), computed by the caller with PLAN-AR-02's `OwningModule`; this plan compiles against no type of PLAN-AR-02, so the edge to it is dropped (grilling pass 6, 2026-12-11, over 70 %).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-10-gate-population-and-side-state.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
