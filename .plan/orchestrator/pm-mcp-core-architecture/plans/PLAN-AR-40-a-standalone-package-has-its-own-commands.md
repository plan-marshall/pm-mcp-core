# PLAN-AR-40: A standalone package has its own commands

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: `worktree-build-and-wait-gaps`, the standalone packages of task 1; the row of `doc/plans/README.adoc` stays `open`

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-40-a-standalone-package-has-its-own-commands.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s8), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `core-store.adoc`, `core-build.adoc`, `runtime-job.adoc`, `runtime-enrolment.adoc`. ADRs: a new one in `core-store` (the templates of a package in the enrolment), which names the new digest where a schema changes; the ADR of PLAN-AR-38 on the gate of several jobs amended.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Verify first.** Every claim below was read again at `main` `2db5405a4` (2027-01-02), after PLAN-AR-38 (#1392) and PLAN-AR-41 (#1387) had landed. Re-read them at your start. PLAN-AR-42 landed after that (#1399) and changed `FreshnessGate` and its test; deliverable 6 was read at it. PLAN-AR-43 changes files of this plan and has to be on `main`; re-read them there.

## Objective

An npm package in a subfolder that no root package joins is a root of its own to npm: `--workspace` does not reach it, and an install at the root misses it. Today such a package has no command, no preparation and no job of its own, so a change in it never gets a fresh gate. After this plan the enrolment holds its templates, a job scoped to it takes them, it is prepared by itself, and a gate of npm is one job for the package at the root and one for each standalone package.

## Provenance

- The operator's decision of 2026-12-29 (handle-open, question 1, option 1): a plan of its own that combines the results of several runs into one gate and supports separate npm packages, landed before `plan-marshall-mcp` connects to the gates.
- The standalone packages of the message `t3-code-ingestion-2026-12-28-001.md`, which PLAN-AR-37 leaves out.
- Split on 2026-12-30 (operator: at most six deliverables, a soft cap, for the runbook lane; a further plan where necessary): taken out of PLAN-AR-38, whose deliverables 3 and 4 these were. No condition was dropped.
- `landings/PLAN-AR-42.md`: L2-1 to L2-5, L3-2 and L3-3 (deliverable 6).

## Deliverables

Six deliverables, one commit per concern, in this order; the sixth stands by itself. The single statement of the rules is Domain Extensions 08, _A standalone npm package_ (`08-catalogue-records.adoc#standalone-packages`).

1. **The enrolment holds the templates of a package (tests first, R10).** (a) `build.package_templates` in the enrolment: per module path the templates of its verbs, without a module-argument group, under the checks Store Schemas 11 names. (b) A standalone package is a package in a subfolder with no `package.json` in a directory above it inside the project. That is what the Module Set Rule already discovers; the section in Domain Extensions 08, which also counts a package that a root package leaves out, is corrected to it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A job of the package takes its own command (tests first, R10).** (a) A job scoped to a standalone package takes the templates of that package and never falls back to the project's; without an entry it is refused `verb_not_supported`, naming `pm-operator project add`. The path of the module comes with the request since PLAN-AR-43. (b) The lookup of PLAN-AR-37 proposes these templates with the path written in (`--prefix <path>`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The package is prepared by itself (tests first, R10).** `prepare` runs for a standalone package under a budget key with its module. `TreePreparation` knows only the package at the root of a tree today: it keeps a run apart by the tree and the step, the step names the build system alone, and `needOf` reads the descriptor and the lockfiles at the root. Step and need get the folder of the package, so that a changed lockfile of `web-app` prepares `web-app` alone and a build of it waits for that run and no other. The choice between `ci` and an install without a lockfile looks at the folder of the package too, and so does the check for another package manager: a standalone package of Yarn, pnpm or Bun is not prepared and stops nobody else (PLAN-AR-41 deliverable 1).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The gate over standalone packages (tests first, R10).** (a) A command of npm that names no module covers every npm module of the footprint except the standalone packages; `FootprintLabels` and `FreshnessGate` are told which those are. (b) The function of PLAN-AR-38 that names the jobs of a gate (`GateJobs.jobs`) gets the standalone packages: for npm one job for the package at the root, where there is one, and one per standalone package.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The documents say what is built.** (a) The items of _Gate Honesty Verification_ and the guides name the standalone packages. (b) `PM-WATCH-EXT-51` and the first task of the package say that they are built. (c) `owed-outside.adoc` gets the rows for `plan-marshall-mcp`: its adapter supplies the standalone packages of the project.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
6. **What PLAN-AR-42 left at the gate (tests first).** (a) `03-parsers-and-gates.adoc`, item 1: a red run that stopped early gets no `baseline_red` row; its failed `build` row is one of the whole tree. Item 2: "its latest row" is its latest green row. (b) State Catalogue 05 (`git.pre-commit-verify-freshness`) and Workflow DSL 06 say that a passing row of the same tree is fresh; both point to the rule in Phase Workflows 03, where a later red ends it. (c) The Javadoc of `VerifySweepVerdict.recordedBaselineRed`: a green row of one module leaves the proof alone only where no red of that module stands before it. (d) The common table of `GateRowsTest` takes the workflow's answer from production code and not from a filter in the test, and it gets the proof of one module behind a green whole tree without a red between them. (e) mypy's `(errors prevented further checking)` is an early end, so `mayHaveStoppedEarly` holds for it. (f) `owed-outside.adoc`: the adapter reads a resumed reactor (`-rf`) from the arguments and gives such a run no row of the whole tree.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) an enrolment with templates for `web-app` is read and written unchanged, and one with a module-argument group in such a template is refused; a package below a root package is no standalone one; (2) a job scoped to a standalone `web-app` runs `run lint --prefix web-app` and is refused without its entry although the project has a template for the verb; the lookup proposes that template; (3) a changed lockfile of `web-app` makes its own preparation due and not that of the root, and a build at the root does not wait for it; (4) a green npm run at the root does not make the gate fresh for a change in the standalone `web-app`, and with the job of that package it does; for a root package and two standalone ones the function names three jobs; (5) no sentence of the watch, the package or the guides says that standalone packages are not built; (6) no sentence named in deliverable 6 is left, the table gives its answers through the readers themselves and fails when `isGreen` in `FreshnessGate.unsettledRuns` is read as "not red", and a red of mypy with that suffix leaves no proof where the footprint has no Python module.

## Standing Constraints

- **Runner (operator, 2027-01-02): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`). "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Settled (Orchestrator, 2026-12-29):** A standalone package is one with no `package.json` above it, because that is what discovery finds; a package a root package leaves out stays a reported diagnostic and no module (~75 %).
- **Fails closed stays:** a build system that has no command for a required verb leaves the gate not fresh, and the verdict names it. Which verbs a plan requires is the caller's decision and is not changed here.
- Out of scope: the adapter and the start of the jobs (R24); packages of pnpm, Yarn or Bun, which PLAN-AR-37 refuses.
- A schema that changes under its version: its pin becomes the changed form with the ADR and the new digest in `ConfigFileKindPinTest`; the format version stays 1 (R13).
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- No dependency or plugin is added; no new hand-written test double. No test reads the specification (R10): the scan `DocumentReadScanTest` of each module fails for one, and a list this plan changes in the specification is changed in the test that holds it. Quality must not fall; no assertion is weakened.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included. Where this line and `land-spec` differ on how a build is started, waited for or combined, `land-spec` holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux; `land-spec` says how a full build is judged there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: a command of npm without a module covers every module of the footprint — read at `FootprintLabels.evaluateCommandScope`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: no source names `package_templates`, and the enrolment holds canonical and discovery templates alone — read at `EnrolmentPolicy.java` and by a search.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: Domain Extensions 08 counts a package that no `workspaces` glob above it names as standalone, while the Module Set Rule makes a package below a root package that does not name it no module — read at both sections and at `ModuleDiscovery.exclusion`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: `TreePreparation` keeps a run apart by the tree and the step, a step names its build system alone, and `needOf` reads the descriptor and the lockfiles at the root of the tree — read at `Place`, `Step.Install` and `needOf`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: `VerifySweepVerdict` says that a green row of one module leaves the proof as it is, and `FreshnessGate` lets the latest row that covers a red run's modules decide, whatever its tree — read at `recordedBaselineRed` and `unsettledRuns`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 2d1f599e2 lines 222 and 228; unchanged at 82a805db5
- OBSERVED: the count line of mypy is accepted with any suffix, and only pytest's banner says that a Python run ended early — read at `PythonFailureEvidence.java`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: read at 2d1f599e2 line 63; unchanged at 82a805db5

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EnrolmentCodec.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/EnrolmentPolicy.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- OBSERVED: `doc/specification/domain-extensions/08-catalogue-records.adoc`
- OBSERVED: `doc/implementation-watch/domain-extensions.adoc`
- OBSERVED: `doc/plans/worktree-build-and-wait-gaps.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreePreparation.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- OBSERVED: `doc/specification/state-catalogue/05-git-commit-and-push.adoc`
- OBSERVED: `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PythonFailureEvidence.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/VerifySweepVerdict.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/GateRowsTest.java`

New files the text implies: one ADR. The lookup of PLAN-AR-37 and the function of PLAN-AR-38 are extended where they landed. Guides, ADR directories, `doc/Traceability.adoc` and `owed-outside.adoc` are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- Depends on: PLAN-AR-42, PLAN-AR-43
- Waits outside this epic (R23): none. PLAN-CL-122 of `pm-mcp-core-closure` has landed (#1379, #1380), and so have PLAN-AR-37 (#1376), PLAN-AR-38 (#1392), PLAN-AR-41 (#1387) and PLAN-AR-42 (#1399).
- Overlaps with: PLAN-KIT-23 (`03-parsers-and-gates.adoc`). The pairing is checked at the emit.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-40-a-standalone-package-has-its-own-commands.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
