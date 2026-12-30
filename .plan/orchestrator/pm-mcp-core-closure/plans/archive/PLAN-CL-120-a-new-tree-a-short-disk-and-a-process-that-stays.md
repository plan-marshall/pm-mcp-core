# PLAN-CL-120: A new tree, a short disk and a process that stays

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R14: the checklist for durable multi-step protocols.)

Plan parameters:

- R06 developer documentation: `runtime-job.adoc`, `runtime-start.adoc`, `runtime-metrics.adoc`, `runtime-enrolment.adoc` and `runtime-worker.adoc` of `pm-runtime/doc/developer/`, `core-build.adoc` and `core-store.adoc` of `pm-core/doc/developer/`, `workflow-execute.adoc` of `pm-workflow/doc/developer/`. ADRs: new ones in `pm-runtime/doc/adr/runtime-job/` and `pm-core/doc/adr/core-build/`.
- R12 log message holder: `RuntimeLogMessages`, next free identifiers.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

A new worktree holds what git tracks and nothing else, so an npm build in it finds no dependencies, and nothing the project needs beyond that is set up. A plan that has no worktree yet plans on whatever the operator's checkout holds. And the runtime has two waits without an end or a warning: for a killed process that does not die, and for a disk that is full. This plan builds the operator's five decisions on them, all around the runner of the jobs.

## Provenance

- Message `t3-code-ingestion-2026-12-28-001` (points 1, 2, 5 and 6); the operator decided every point on 2026-12-28 (#1328). Package `doc/plans/worktree-build-and-wait-gaps.adoc`, tasks 2, 3, 4, 7 and 8. The sections it links are the only statement of each rule.
- Read for this cut at `8d15d4173` by a read-only sub-agent; the claims below were re-read by the orchestrator.

## Deliverables

5 deliverables, one commit per concern, in this order.

1. **The wait for a killed process ends (tests first, R10; `PM-WATCH-JOB-55`).** (a) Verify first: re-read Job Runtime 01 (Step 3b), Timeouts 01 (_Kill settle bound_), `SubprocessJobRunner.waitFor` and its callers, `TerminationProtocol`, `JobDrainParticipant`. (b) After `SIGKILL` to the group the runner waits at most 10 s; then the job is settled with the fate of its termination and without an exit code, its slot and the drain are released, and the audit record `process_survived` names the group, its `pid` and its start instant. (c) The working tree stays occupied until a probe of the whole group finds no member: a job or a worker that would work in it, and a job that removes it from elsewhere, is refused `tree_occupied`; `occupied(tree)` answers a removal in the same process. (d) The drain waits longer than the new worst case; today its margin is exactly as long as the bound.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A short disk holds what writes, and the sweep admits it again (tests first, R10).** (a) Verify first: re-read Job Runtime 01 (_A Short Disk_), Timeouts 01 (_Short disk bounds_), `SubprocessJobRunner.admit` (the state `queued`, used for a drain alone today), `PeriodicSweep`, `DiskUse`, `JobRecoveryStep`. (b) A job held at its start keeps its launch in the runner, is recorded `queued`, takes no slot, and is admitted in its order; deliverable 3 uses the same queue. (c) Before a `build` or `project_script` job, a worker or the creation of a worktree the free space of the project's disk and of the machine store's is read; short below the smaller of 5 GiB and 5 %, no longer short from the smaller of 8 GiB and 8 %. A worker's start is declined for the pass and its task stays queued. A removal, a cleanup and every other git operation are never held. A space that cannot be read holds nothing. (d) The sweep reads again and admits what waited. The metric of the free space and the need `disk_short` exist for the assembly to show.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **`prepare` runs before the first build of a tree (tests first, R10; `PM-WATCH-EXT-51`).** (a) Verify first: re-read Job Runtime 02 (_Server-only `prepare` verb_, the verb table), Domain Extensions 07 (_Build Systems_, _Commands a Project Names Itself_), `ArgumentCheck` (the resolution of a template), `BuildLogParsers`. (b) The npm record gets its `prepare` template; Maven, Gradle and the wrapper `pw` have none, and a Maven job triggers nothing. (c) Before the first `build` job of such a build system in a tree, and again when the descriptor or the lockfile changed, the runner runs `prepare` there as a job of its own with its own budget key; jobs of one tree wait for one run. The digest is held in memory per tree and package. (d) Its log is read as that of `install`. When it fails, the job that needed it ends `failed` with the envelope of `prepare` and was never started. (e) A caller cannot ask for the verb: Job Runtime 02 says so since #1339, and the refusal here holds to it. A deliverable cannot list it as its verb either.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **`tree_setup`: the project's own script for a new tree (tests first, R10).** (a) Verify first: re-read Job Runtime 02 (_What else a new tree needs_), Domain Extensions 05 (_Extension Points_), `ProjectEnrolment.WorkerKind` with its codec, `EnrolmentPolicy`, `ExecutableCheck`, `JobConfinementComposer` (a script may write the whole project root today), `WithheldFilesPort.isSecretName`. (b) The sixth worker kind, target `tree`, enrolled and pinned like the others. (c) It runs once per tree, after `prepare` and before the first build job or worker, never in the operator's checkout; the job record names the tree, so a start of the runtime does not repeat it and a tree created anew does not count as set up. (d) It writes its tree, the temporary directory and the enrolled `write_paths`, never the project root, and the git metadata is closed to it. (e) Afterwards a port to git is asked: a changed tracked file, a new one git does not ignore, or an ignored one whose name marks a secret ends the run `failed`. (f) After a failure or an interruption the tree is created anew before the next attempt. That removes a tree, so the script is due only in a tree in which no build and no worker has run: one that is enrolled while a plan is under way runs in the trees created after it, and the guide says so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A plan is made on its base and not on the checkout (tests first, R10; `PM-WATCH-FS-7`).** (a) Verify first: re-read Filesystem Layout 01 (_Planning Tree_, _Baseline Scratch Worktrees_), Phase Workflows 01 (_Base Stamp_), `PlanWorktrees`, `WorktreeInit`, `BaselineWorktreePlan` (the pattern), `ProjectResolver`, `PeriodicSweep`. (b) The decision for `.marshall/local/worktrees/planning-<plan_id>/`: created detached at `main_sha`, reused while clean and there, else created anew; none for a plan of the lanes `land` and `adopt` or one that has its worktree. (c) `ProjectResolver` never takes such a directory for the worktree of a plan; it is told from a plan whose id begins with `planning-` by the plan records. (d) `WorktreeInit` starts the branch at `main_sha` and lets the planning tree go. (e) The sweep removes the tree of a plan that has ended or has its worktree, never one of a live plan that has none. (f) The base ref: the remote's branch, the local one for a project without a push remote or whose first fetch failed, the latter said as `base_not_fetched`. (g) Texts: the directory layout of Filesystem Layout 01 and the description of `main_sha` in the status schema.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) with a process handle that never ends the job is settled within the bound, the slot is free, the audit record names the group, a second job in the tree and a removal from the checkout are refused `tree_occupied` until the group is gone, also when only a descendant is left; a process that ends in time leaves neither note nor occupied tree; (2) a disk reported short holds a build and a worker, lets a removal run, and the sweep admits both once the space is back, not between the two bounds; an unreadable space holds nothing; (3) an npm project with one dependency builds in a worktree the product created; a changed lockfile runs `prepare` once more and an unchanged one does not; two jobs of one tree wait for one run; a failed `prepare` ends the job `failed` with its envelope; a Maven job beside it triggers none; (4) a script that changes a tracked file, one that creates `.env` and one that is killed halfway each end `failed` and the next attempt starts in a tree created anew; one that writes into the checkout is refused by the confinement; the control that writes an ignored directory runs once per tree, also across a start of the runtime; a script enrolled after a worker ran in a tree does not run there; (5) with a checkout behind the remote, on another branch, edited, and clean at the base, the decision names the planning tree at `main_sha` and the checkout is unchanged to the byte; the branch of the change starts at `main_sha`; the sweep keeps the tree of a live plan.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split; the cut then is after deliverable 3. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-29):** the runner keeps the launch of a held job and starts it itself, one queue for a short disk and for `prepare`, because a start that merely answers `queued` leaves nobody who starts it later (~80 %). Which trees are occupied is held in memory: after a restart the recovery of the project ends or finds the group anew (~72 %; the ADR says what is lost). Only job groups have the bound; the waits of the language servers and probes stay as they are (~75 %). Workers held by a short disk get no job record, the next pass asks again (~75 %). `tree_setup` never runs in a tree somebody worked in, because its failure removes the tree and would remove that work with it (~90 %). The check of the tree goes through a port of `core.spi` with its adapter in `pm-provider-git`, because `pm-runtime` has no git (~85 %).
- **The commands a project names itself** (task 1 of the package) are a plan of the epic `pm-mcp-core-architecture`: `command_names`, `build.package_templates` and the refusal of pnpm, Yarn and Bun. `prepare` is built here for the package at the root. For a standalone package with its own templates it is built here when `build.package_templates` is on `main` at Setup 1, and by the architecture epic's plan otherwise; the landing says which.
- **Operator decisions owed (R07):** none.
- Out of scope: the working directory of a planning worker, the path checks and the module discovery that read the planning tree, and the adapter of `PlanWorktrees` (plan-marshall-mcp, `owed-outside.adoc`); the display of `disk_short`; the dialogue that enrols a script; the other tasks of the package (PLAN-CL-121). The package's row stays `open` until its last task has landed; whichever plan lands last closes it.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test reads a file below `doc/` (PLAN-AR-36 of `pm-mcp-core-architecture` removes the ones that do).
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `SubprocessJobRunner.waitFor` waits for the end of a process in a loop without a bound.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SubprocessJobRunner.java:2157
- OBSERVED: A job is recorded `queued` only while the runner drains, and `QueuedJob` keeps the record and the store and no launch.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SubprocessJobRunner.java:376
- OBSERVED: `JobDrainParticipant.TERMINATION_WAIT` is the grace period plus 10 seconds, the length of the new bound.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: JobDrainParticipant.java:52
- OBSERVED: Free disk space is read nowhere in the main sources.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: no getUsableSpace, getUnallocatedSpace or FileStore in pm-*/src/main
- OBSERVED: `prepare` stands in the verb set and two schemas since #1331, and no record has a template for it.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: build-systems.json has no prepare; job-runtime/02:344 as of #1339
- OBSERVED: `ProjectEnrolment.WorkerKind` has five values and not `tree_setup`, and `JobRecord` names no tree.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ProjectEnrolment.java:427
- OBSERVED: `ProjectResolver` refuses the prefix `baseline-` alone, so a directory `planning-<plan_id>` reads as the worktree of a plan.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ProjectResolver.java:67,207
- HYPOTHESIS: what removes a worktree as a job names the tree in its arguments, so that `tree_occupied` can be decided there; confirm at the `git` jobs.
  - verdict: unverifiable | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: no production caller of a worktree removal as a job in this repository; read at outline
- HYPOTHESIS: a record left `queued` by a held job is settled by the recovery like one of a drain; confirm at `JobRecoveryStep`.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: JobRecoveryStep.java:412

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TerminationProtocol.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobRefusal.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/OccupiedTrees.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/DiskSpace.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreePreparation.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreeSetup.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/SubprocessJobRunnerTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobRefusalTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/OccupiedTreesTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/DiskSpaceTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreePreparationTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreePreparationIT.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreeSetupTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildLogParsersTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/JobDrainParticipant.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/JobRecoveryStep.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/PeriodicSweep.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/DiskUse.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/PlanningTreeSweep.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/JobDrainParticipantTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/JobRecoveryStepTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/PeriodicSweepTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/DiskUseTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/PlanningTreeSweepTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MetricCatalogue.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/metrics/MetricCatalogueTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerStartRefusal.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorStartTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/EnrolmentPolicy.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentPolicyTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/job/project-script-input-v1.schema.json`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java`
- `pm-core/src/main/java/de/planmarshall/core/store/EnrolmentCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/JobRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/store/JobRecordCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectResolver.java`
- `pm-core/src/test/java/de/planmarshall/core/store/EnrolmentCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/JobRecordCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ProjectResolverTest.java`
- `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperatorSource.java`
- `pm-core/src/test/java/de/planmarshall/core/service/NeedsOperatorSourceTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/TreeStatusPort.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/PlanWorktrees.java`
- `pm-core/src/main/java/de/planmarshall/core/build/PlanningWorktreePlan.java`
- `pm-core/src/main/java/de/planmarshall/core/build/PlanningWorktrees.java`
- `pm-core/src/test/java/de/planmarshall/core/build/PlanningWorktreePlanTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`
- `pm-core/src/main/resources/catalogues/build-systems.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitTreeStatus.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitTreeStatusTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/WorktreeInit.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/WorktreeInitTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/BaseStamp.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/BaseStampTest.java`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-runtime/doc/developer/runtime-metrics.adoc`
- `pm-runtime/doc/developer/runtime-enrolment.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-core/doc/developer/core-build.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/developer/workflow-execute.adoc`
- `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc`
- `doc/specification/job-runtime/02-confinement-and-environment.adoc`
- `doc/specification/filesystem-layout/01-repository-workspace.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/implementation-watch/filesystem-layout.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/worktree-build-and-wait-gaps.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none that holds the emit. The plan of `pm-mcp-core-architecture` for the commands a project names itself decides only who builds `prepare` for a standalone package (Standing Constraints).
- Overlaps: `WorkerSupervisor`, `JobRecord` with its schema, `AuditEvent` and the pins of `pm-core` with PLAN-CL-121; PLAN-CL-118, which changed `WorkerSupervisor` and `WorkerStartRefusal`, landed on 2026-12-29 (#1334). The running PLAN-CL-119 shares the pins of `pm-core`, `core-store.adoc` and the registers. Not beside PLAN-CL-121 without the operator's word.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-120-a-new-tree-a-short-disk-and-a-process-that-stays.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
