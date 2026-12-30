# PLAN-AR-38: A gate may consist of several jobs

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
package: `worktree-build-and-wait-gaps`, the standalone packages of task 1; the row of `doc/plans/README.adoc` stays `open`

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-38-a-gate-may-consist-of-several-jobs.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s7), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `core-store.adoc`, `core-build.adoc`, `runtime-job.adoc`, `workflow-execute.adoc`. ADRs: a new one in `core-store` (a row names its build system), which also names the new digest of the schema; a new one in `core-build` (a gate of several jobs); `core-build/019` amended (whose modules a run is asked for).
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Verify first.** Every claim below was read at `main` `880d70013` (2026-12-29). PLAN-AR-37, PLAN-CL-120 and PLAN-CL-122 change files of this plan and have to be on `main`; re-read them there.

## Objective

A gate is fresh today only when one run covers every module the plan changed. A run of Maven names no npm package and a run of npm no Maven module, so a plan that touches both never gets a fresh gate. The same holds for a project with several npm packages that no root package joins. Nothing passes wrongly, but such a plan cannot reach its commit. After this plan a row says which build system ran, each run is judged by its own part of the change, and the gate reads the rows together: it is fresh when every part has its row. A standalone npm package gets its own commands and its own job.

## Provenance

- The operator's decision of 2026-12-29 (handle-open, question 1, option 1): a plan of its own that combines the results of several runs into one gate and supports separate npm packages, landed before `plan-marshall-mcp` connects to the gates.
- `epic.md`, Open Defects: the gate over two build systems (2026-12-28); the standalone packages of the message `t3-code-ingestion-2026-12-28-001.md`, which PLAN-AR-37 leaves out.

## Deliverables

Four deliverables, one commit per concern, in this order.

1. **A row names its build system (tests first, R10).** (a) Verify first: list every place that builds, copies or reads a `build` or `baseline_red` row, the test fixtures included. (b) `ChangeLedgerRecord` gets `build_system`, in the record, the codec and the schema. A row whose gate is a canonical verb carries it; a row of a `ci_check:<name>` and every other kind carries none, and either mistake is refused. (c) `ChangeLedgerRowStep` writes the build system it already reads from the budget key of the job; `BaselineRedRow` and `DeliverableBuildFate`, which write rows too, take it from their callers. (d) An empty `modules` then means the whole tree of that build system and says nothing about another. Store Schemas 04, _Build Rows_, states it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **Each run is judged by its part, and the gate reads the rows together (tests first, R10).** (a) `ChangeLedgerRowStep` asks a run for the footprint modules of its own build system, in the population check and in the test-scope divergence. A run whose build system has no module in the footprint gets its row where the log names an examined module or, for a gate without tests of npm or Python, by the scope of its command. (b) `FreshnessGate` takes the required modules with their build system. For each it reads the latest row of that gate and build system that covers the module; a later red row that covers it always wins, and one of another build system or module changes nothing for it. The gate is fresh when every required module is; each row is checked against the live tree by itself, and one `baseline_red` among them makes the basis `baseline_red`. (c) A required whole tree asks for one whole-tree row of every build system the caller names; an input that names none is not fresh. (d) A `missing_module_build` verdict names the build system and the modules without a row, so that the caller knows which job to start. (e) `GateRows` of `pm-workflow` follows the same rule, and so do the checks of `ChangeLedgerRowStep` for a row that is already there: two jobs of one gate at one tree each keep their row.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A standalone package has its own commands (tests first, R10).** (a) `build.package_templates` in the enrolment: per module path the templates of its verbs, without a module-argument group, under the checks Store Schemas 11 names. (b) A job scoped to a standalone package takes them and never falls back to the project's; without an entry it is refused `verb_not_supported`, naming `pm-operator project add`. (c) The lookup of PLAN-AR-37 proposes them with the path written in (`--prefix <path>`). (d) `prepare` runs for a standalone package under a budget key with its module. `TreePreparation` knows only the package at the root of a tree today: its key is the tree and the build system, and its due check reads the descriptor and the lockfiles at the root. Both get the package's folder, so that a changed lockfile of `web-app` prepares `web-app` alone and a build of it waits for that run and no other. (e) A standalone package is a package in a subfolder with no `package.json` in a directory above it inside the project. That is what the Module Set Rule already discovers; the section in Domain Extensions 07, which also counts a package that a root package leaves out, is corrected to it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The gate over standalone packages, and the documents (tests first, R10).** (a) A command of npm that names no module covers every npm module of the footprint except the standalone packages; `FootprintLabels` and `FreshnessGate` are told which those are. (b) One pure function answers the jobs of a gate from the required modules, the build systems and the standalone packages: one per build system, for npm one for the package at the root, where there is one, and one per standalone package. The gate and its caller read the same function. (c) Items 1 to 3 of _Gate Honesty Verification_, the _Worktree Freshness Gate_ and the guides say so; no sentence is left by which one run has to cover the whole footprint. (d) `PM-WATCH-EXT-51` and the first task of the package say that the standalone packages are built. (e) `owed-outside.adoc` gets the rows for `plan-marshall-mcp`: its adapter supplies the build system of each module, the standalone packages and the build systems of the project, and starts the jobs the function names.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a `build` row of `quality-gate` without `build_system` and a `ci_check` row with one are refused by the codec and by the schema; the schema's pin names its ADR; (2) over a footprint with a Maven and an npm module, a green `maven:quality-gate` and a green `npm:quality-gate` at one tree make the gate fresh in either order, and each of them alone gives `missing_module_build` with the other build system's module; a red npm run after both makes the gate stale and a later red run of a module the plan did not change does not; the first of these tests fails at the merge base; (3) a job scoped to a standalone `web-app` runs `run lint --prefix web-app`, is refused without its entry although the project has a template for the verb, and a package below a root package is no standalone one; (4) a green npm run at the root does not make the gate fresh for a change in the standalone `web-app`, and with the job of that package it does; the tests of a footprint with one build system pass with no assertion changed but for the new member.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (the skill `runbook-lane` of `plan-marshall`), not `land-spec`. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Settled (Orchestrator, 2026-12-29):** the row carries the build system as a member of its own instead of a prefix in `gate_kind`, because the gate names are a closed list other readers match (~85 %). A standalone package is one with no `package.json` above it, because that is what discovery finds; a package a root package leaves out stays a reported diagnostic and no module (~75 %). A run of a build system without a module in the footprint may get a row, because the row claims nothing about another build system (~75 %).
- **Fails closed stays:** a build system that has no command for a required verb leaves the gate not fresh, and the verdict names it. Which verbs a plan requires is the caller's decision and is not changed here.
- Out of scope: the adapter and the start of the jobs (R24); `e2e` as a gate that claims tests (PLAN-CL-122); packages of pnpm, Yarn or Bun (PLAN-AR-37).
- A schema that changes under its version: its pin becomes the changed form with the ADR and the new digest in `ConfigFileKindPinTest`; the format version stays 1 (R13). No reader for rows without the member: pre-1.0.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- No dependency or plugin is added; no new hand-written test double. No test reads the specification (R10): the scan `DocumentReadScanTest` of each module fails for one, and a list this plan changes in the specification is changed in the test that holds it. Quality must not fall; no assertion is weakened.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, beside the build gate of the lane at the head. Where this line and the lane differ on how a build is started, waited for or combined, the lane holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux. A full build on macOS whose log names these alone counts as green; any other failure is judged as the lane says.
- Review: the lane says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `FreshnessGate` reads the latest row of a notation alone, whatever build system wrote it — read at `latestGateRow`.
  - verdict: corroborated | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged since 880d70013, and the section still says it
- OBSERVED: a row without modules covers every footprint, and `ChangeLedgerRecord` has no member for the build system — read at `covers` and at the record.
  - verdict: corroborated | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged since 880d70013, and the section still says it
- OBSERVED: the step asks a run for every footprint module, of whatever build system — read at `ChangeLedgerRowStep.populationProblem`.
  - verdict: corroborated | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: populationProblem still passes input.footprintModules whole; #1351 changed another line of the step
- OBSERVED: `GateRows.latestCovering` of `pm-workflow` reads the latest row of a gate the same way — read at `GateRows.java`.
  - verdict: corroborated | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged since 880d70013, and the section still says it
- OBSERVED: `DeliverableBuildFate` appends a build row of its own — read at its builder call.
  - verdict: corroborated | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged since 880d70013, and the section still says it
- OBSERVED: a command of npm without a module covers every module of the footprint — read at `FootprintLabels.evaluateCommandScope`.
  - verdict: corroborated | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged since 880d70013, and the section still says it
- OBSERVED: no source names `package_templates`, and the enrolment holds canonical and discovery templates alone — read at `EnrolmentPolicy.java` and by a search.
  - verdict: corroborated | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged since 880d70013, and the section still says it
- OBSERVED: Domain Extensions 07 counts a package that no `workspaces` glob above it names as standalone, while the Module Set Rule makes a package below a root package that does not name it no module — read at both sections and at `ModuleDiscovery.exclusion`.
  - verdict: corroborated | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged since 880d70013, and the section still says it
- HYPOTHESIS: the `prepare` of PLAN-CL-120 can take a module in its budget key without a change of its due check — confirm at `TreePreparation` before deliverable 3 (verify-at-outline).
  - verdict: contradicted | checked_at: 256b12047 | by: pm-mcp-core-architecture/cleanup | rescoped: yes | evidence: TreePreparation keys a run by tree and build system and reads the inputs at the root of the tree; deliverable 3(d) now changes both

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FreshnessVerdict.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EnrolmentCodec.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/EnrolmentPolicy.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/GateRows.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/DeliverableBuildFate.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/VerifySweepVerdict.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerSchemaParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/DeliverableBuildFateTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/VerifySweepVerdictTest.java`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- OBSERVED: `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`
- OBSERVED: `doc/specification/domain-extensions/07-catalogues.adoc`
- OBSERVED: `doc/implementation-watch/domain-extensions.adoc`
- OBSERVED: `doc/plans/worktree-build-and-wait-gaps.adoc`

New files the text implies: the function that names the jobs of a gate with its test, two ADRs. The lookup of PLAN-AR-37 and the `prepare` of PLAN-CL-120 are extended where they landed. Test fixtures that build rows change with the new member. Guides, ADR directories, `doc/Traceability.adoc` and `owed-outside.adoc` are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- Depends on: PLAN-AR-37
- Waits outside this epic (R23, checked by hand before the emit): PLAN-CL-120 of `pm-mcp-core-closure`. Its first part is on `main` (#1351: the verb `prepare`, the catalogue, `ArgumentCheck`); the second is an open pull request (#1359) and a third follows, which change the enrolment and `TreePreparation`; and PLAN-CL-122 of the same epic, which changes `ChangeLedgerRowStep` and `EnrolmentCodec`.
- Overlaps with: PLAN-KIT-16 (`03-parsers-and-gates.adoc`). The pairing is checked at the emit.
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
