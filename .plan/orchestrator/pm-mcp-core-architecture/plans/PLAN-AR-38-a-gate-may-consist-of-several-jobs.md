# PLAN-AR-38: A gate may consist of several jobs

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
package: none; before the adapter of `plan-marshall-mcp` (operator, 2026-12-29)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-38-a-gate-may-consist-of-several-jobs.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s8), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `core-store.adoc`, `core-build.adoc`, `runtime-job.adoc`, `workflow-execute.adoc`. ADRs: a new one in `core-store` (a row names its build system), which also names the new digest of the schema; a new one in `core-build` (a gate of several jobs); `core-build/019` amended (whose modules a run is asked for, and 5(d)).
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Verify first.** Every claim below was read again at `main` `4d3f4aab5` (2027-01-01), after PLAN-CL-122 (#1379, #1380) and PLAN-AR-39 (#1375) had landed: the verb `test` is gone, `e2e` is a gate that claims tests, and `ChangeLedgerRowStep` itself is unchanged. Re-read them at your start.

## Objective

A gate is fresh today only when one run covers every module the plan changed. A run of Maven names no npm package and a run of npm no Maven module, so a plan that touches both never gets a fresh gate. Nothing passes wrongly, but such a plan cannot reach its commit. After this plan a row says which build system ran, each run is judged by its own part of the change, and the gate reads the rows together: it is fresh when every part has its row. PLAN-AR-40 builds on it for npm packages that stand alone. It also closes what PLAN-AR-39 left in the reading of ruff (deliverable 6).

## Provenance

- The operator's decision of 2026-12-29 (handle-open, question 1, option 1): a plan of its own that combines the results of several runs into one gate and supports separate npm packages, landed before `plan-marshall-mcp` connects to the gates.
- `epic.md`, Open Defects: the gate over two build systems (2026-12-28).
- Split on 2026-12-30 (operator: at most six deliverables, a soft cap, for the runbook lane; a further plan where necessary): the standalone packages are PLAN-AR-40 now, and the two halves of the old deliverable 2 are deliverables 2 to 4. No condition was dropped.
- The landing of PLAN-AR-39 (`landings/PLAN-AR-39.md`): deliverable 6 and clause 5(d), added on 2027-01-01.

## Deliverables

Six deliverables, one commit per concern, in this order. Deliverable 6 and clause 5(d) need nothing of the others.

1. **A row names its build system (tests first, R10).** (a) Verify first: list every place that builds, copies or reads a `build` or `baseline_red` row, the test fixtures included. (b) `ChangeLedgerRecord` gets `build_system`, in the record, the codec and the schema. A row whose gate is a canonical verb carries it; a row of a `ci_check:<name>` and every other kind carries none, and either mistake is refused. (c) `ChangeLedgerRowStep` writes the build system it already reads from the budget key of the job; `BaselineRedRow` and `DeliverableBuildFate`, which write rows too, take it from their callers. (d) An empty `modules` then means the whole tree of that build system and says nothing about another. Store Schemas 04, _Build Rows_, states it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **Each run is judged by its part (tests first, R10).** (a) `ChangeLedgerRowStep` asks a run for the footprint modules of its own build system, in the population check and in the test-scope divergence. A run whose build system has no module in the footprint gets its row where the log names an examined module or, for a gate without tests of npm or Python, by the scope of its command. (b) The checks of `ChangeLedgerRowStep` for a row that is already there follow: two jobs of one gate at one tree each keep their row.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The gate reads the rows together (tests first, R10).** (a) `FreshnessGate` takes the required modules with their build system. For each it reads the latest row of that gate and build system that covers the module; a later red row that covers it always wins, and one of another build system or module changes nothing for it. The gate is fresh when every required module is; each row is checked against the live tree by itself, and one `baseline_red` among them makes the basis `baseline_red`. (b) A required whole tree asks for one whole-tree row of every build system the caller names; an input that names none is not fresh. (c) A `missing_module_build` verdict names the build system and the modules without a row, so that the caller knows which job to start.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The workflow reads the rows the same way (tests first, R10).** `GateRows` of `pm-workflow` follows the rule of deliverable 3: for each required module the latest row of that gate and build system that covers it. `VerifySweepVerdict` and what else reads it answer accordingly.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **One function names the jobs of a gate, and the documents (tests first, R10).** (a) One pure function answers the jobs of a gate from the required modules and the build systems: one per build system. The gate and its caller read the same function. PLAN-AR-40 adds the standalone packages to it. (b) Items 1 to 3 of _Gate Honesty Verification_, the _Worktree Freshness Gate_ and the guides say so; no sentence is left by which one run has to cover the whole footprint. (c) `owed-outside.adoc` gets the rows for `plan-marshall-mcp`: its adapter supplies the build system of each module and the build systems of the project, and starts the jobs the function names. (d) The sentences PLAN-AR-39 left wrong are corrected: ADR `core-build/019` and the Javadoc of `CONSOLE_BEFORE_SUITE_FAILURE` in `ChangeLedgerRowStepTest` say that Jest does not print `● Console` inside a suite that failed to run; Jest 30.5.2 prints it when `afterAll` throws, so the fixture becomes a recording of that, and the ADR adds that such a suite counts as not examined although its tests ran. The guide `core-build.adoc` and ADR `core-build/017`: a `post…` script that runs prints its command line; unseen is one that never ran because the script before it failed. `core-config.adoc`: a schema file without a pin fails too. `core-buildsystem.adoc`: the sentence on `an option on the command line` and `those arguments` names the option. The watch entry in `domain-extensions.adoc`: PLAN-AR-39 documented the limits of the chain rule and did not build it. `AGENTS.md` and the comment in `.github/project.yml` name `doc/Specification.adoc` and `doc/ImplementationWatch.adoc` among the documents no test opens; `doc/Traceability.adoc` names the full ruff log beside the concise one.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **Every red of ruff has a located finding (tests first, R10).** `PyprojectOutputParser` reads a title only where it starts with a code such as `F401`. (a) It also reads a title that starts with a name: `invalid-syntax: …` for a syntax error, and the rule names ruff prints under `preview = true` (`unused-import: [*] …`), in the full and the concise form, from recorded logs. (b) A place in a `.pyi` file and in `pyproject.toml` is read as one in a `.py` file is. (c) A line of the source excerpt (`12 | …`) is never read as a concise row, and a `-->` place whose title the parser does not know takes the completeness evidence away, because `ruff -q` prints no count that would show the gap. (d) The two patterns of the full form take time in proportion to the line, and their suppressions of `java:S8786` go; `BuildLogBoundsTest` gets the hostile line. (e) The guide says what is read, and that the two forms can differ in the message (F811 names the second place in the concise form alone).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a `build` row of `quality-gate` without `build_system` and a `ci_check` row with one are refused by the codec and by the schema; the schema's pin names its ADR; (2) a run of npm is not asked for the Maven modules of the footprint, and two jobs of one gate at one tree leave two rows; (3) over a footprint with a Maven and an npm module, a green `maven:quality-gate` and a green `npm:quality-gate` at one tree make the gate fresh in either order, and each of them alone gives `missing_module_build` with the other build system's module; a red npm run after both makes the gate stale and a later red run of a module the plan did not change does not; the first of these tests fails at the merge base; (4) the same two rows give `pm-workflow` the same answer, and each alone does not; (5) for a footprint with a Maven and an npm module the function names two jobs, and a verdict that lacks one names that one; the tests of a footprint with one build system pass with no assertion changed but for the new member; none of the sentences clause (d) names is left, and the log of the suite whose `afterAll` throws is a recording; (6) from recorded logs, a syntax error and a finding under `preview = true` give a finding with file and line in both forms, and so does one in a `.pyi` file; an excerpt line that reads like a concise row files nothing; a place with an unknown title leaves no completeness evidence; a line of 8192 characters `-->` and blanks is read within the bound `BuildLogBoundsTest` sets for its other hostile lines; the first of these tests fails at the merge base.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (the skill `runbook-lane` of `plan-marshall`), not `land-spec`. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Settled (Orchestrator, 2026-12-29):** the row carries the build system as a member of its own instead of a prefix in `gate_kind`, because the gate names are a closed list other readers match (~85 %). A run of a build system without a module in the footprint may get a row, because the row claims nothing about another build system (~75 %).
- **Fails closed stays:** a build system that has no command for a required verb leaves the gate not fresh, and the verdict names it. Which verbs a plan requires is the caller's decision and is not changed here.
- Out of scope: the adapter and the start of the jobs (R24); standalone npm packages (PLAN-AR-40); `e2e` as a gate that claims tests (landed with PLAN-CL-122).
- A schema that changes under its version: its pin becomes the changed form with the ADR and the new digest in `ConfigFileKindPinTest`; the format version stays 1 (R13). No reader for rows without the member: pre-1.0.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- No dependency or plugin is added; no new hand-written test double. No test reads the specification (R10): the scan `DocumentReadScanTest` of each module fails for one, and a list this plan changes in the specification is changed in the test that holds it. Quality must not fall; no assertion is weakened.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, beside the build gate of the lane at the head. Where this line and the lane differ on how a build is started, waited for or combined, the lane holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux. A full build on macOS whose log names these alone counts as green; any other failure is judged as the lane says.
- Review: the lane says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `FreshnessGate` reads the latest row of a notation alone, whatever build system wrote it — read at `latestGateRow`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 04f9c027c and 4d3f4aab5
- OBSERVED: a row without modules covers every footprint, and `ChangeLedgerRecord` has no member for the build system — read at `covers` and at the record.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 04f9c027c and 4d3f4aab5
- OBSERVED: the step asks a run for every footprint module, of whatever build system — read at `ChangeLedgerRowStep.populationProblem`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 04f9c027c and 4d3f4aab5
- OBSERVED: `GateRows.latestCovering` of `pm-workflow` reads the latest row of a gate the same way — read at `GateRows.java`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 04f9c027c and 4d3f4aab5
- OBSERVED: `DeliverableBuildFate` appends a build row of its own — read at its builder call.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 04f9c027c and 4d3f4aab5
- OBSERVED: a title of ruff is read only as capital letters and digits followed by a blank, in both forms, and a place only with the ending `.py` — read at `RUFF`, `RUFF_FULL_TITLE` and `RUFF_FULL_LOCATION` of `PyprojectOutputParser.java`; ruff 0.17.8 prints `invalid-syntax: …` and, with `--preview`, `unused-import: [*] …` (run on 2027-01-01).
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 4d3f4aab5 lines 97-111; ruff 0.17.8 run on a syntax error and with --preview
- OBSERVED: Jest 30.5.2 prints `● Console` and then `● Test suite failed to run` inside one `FAIL` suite when `afterAll` throws — run on 2027-01-01 with several suites.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: Jest 30.5.2 run with a suite whose afterAll throws

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FreshnessVerdict.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/GateRows.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/DeliverableBuildFate.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/VerifySweepVerdict.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BuildLogBoundsTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerSchemaParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/DeliverableBuildFateTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/VerifySweepVerdictTest.java`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- OBSERVED: `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`

New files the text implies: the function that names the jobs of a gate with its test, two ADRs, the recorded logs of ruff. Test fixtures that build rows change with the new member. Guides, ADR directories, `doc/Traceability.adoc` and `owed-outside.adoc` are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- Waits outside this epic (R23): none. PLAN-CL-120 and PLAN-CL-122 have landed.
- PLAN-AR-39 has landed (#1375). Beside PLAN-AR-41 (#1387) it may run: no class in common. Both change ADR `core-build/017`, `core-buildsystem.adoc` and the watch entry `domain-extensions.adoc`; the later one merges `main` and keeps both changes.
- Overlaps with: PLAN-KIT-23 (`03-parsers-and-gates.adoc`). The pairing is checked at the emit.
- To land before the adapter of `plan-marshall-mcp` supplies the gate inputs.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-38-a-gate-may-consist-of-several-jobs.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
