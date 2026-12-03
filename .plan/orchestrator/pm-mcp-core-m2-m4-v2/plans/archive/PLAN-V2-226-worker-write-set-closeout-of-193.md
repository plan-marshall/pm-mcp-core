# PLAN-V2-226: The closeout of PLAN-V2-193: the passages that still say /tmp is in every write set, the symlinked project root, and the tests that guard nothing

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
origin: the three-layer analysis of 2026-11-29 of the landing of PLAN-V2-193 (#653, merge `dd9fc0ab`, plan-marshall lane); its residue is the leftovers list the orchestrator wrote beside the analysis, every line re-read at the head `dd9fc0ab`. A regular cleanup plan: stale statements of a superseded rule, one real-path defect with its failing test first, tests that cannot fail or are dead, two ADR dates.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-226-worker-write-set-closeout-of-193.md` and is queued as one row file, `queue/PLAN-V2-226.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat both in your landing message.

Rules that apply to this plan: R01, R05, R06, R08, R10, R19, R20. (R07: no question is open; R12: no log message; R13: no stored format changes; R17 is lifted.)

Plan parameters: R06 — developer documentation `pm-runtime/doc/developer/runtime-job.adoc`; ADR directory `pm-runtime/doc/adr/runtime-job/` (no new ADR: ADR 020 is corrected and amended in place with a stamp naming this plan, as PLAN-V2-193 amended ADR 014); layout WS-06. R12 — none.

**Read the skills first (R20):** `java-core`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc` of the marketplace bundles `pm-dev-java`, `pm-dev-java-cui` and `pm-documents`; say in the first progress note which you read.

## Objective

PLAN-V2-193 changed a rule: a worker whose project root lies under the system temporary directory no longer has that directory in its write set, a writer writes its plan worktree and `<root>/.marshall/local/temp`, and a read_only, chat or zero_tool worker writes no path of the project. Its review took six rounds because passages that still stated the old rule were found one round at a time. This plan corrects the rest in one sweep, closes the place where the new rule does not hold (a project root or a system temporary directory reached through a symlink leaves the project writable for a worker), and removes or repairs the tests of the landing that cannot fail or are dead. No job outside a symlinked layout changes its write set.

## Deliverables

All references are read at `dd9fc0ab` (`origin/main`, 2026-11-29) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The passages that state the superseded rule, in one sweep (documents and comments).** Before the first edit run one sweep over `*.java`, `*.adoc`, `*.json` and `*.md` for "every write set", "every job's write set", "system temp", "temp directory", "TMPDIR", "/tmp" and "main checkout"; the patterns and the hit count go into the landing message and every hit gets an outcome (corrected, or kept with its reason). The hits read at the head that state the old rule without its exception: (a) `doc/implementation-watch/job-runtime.adoc`: the positive control of PM-WATCH-JOB-21 lists `/tmp` among the writes that succeed (`:221-222`), false for a worker of a project under `/tmp`; PM-WATCH-JOB-28 (`:349`) and PM-WATCH-JOB-36 (`:414`) say `/tmp` lies in "every" job's or write set. (b) `JobConfinementComposer.java`: the `systemTemp` tag (`:67`) and the comment on `standard` (`:117-118`), and the twin comment in `SubprocessJobRunner.java` (`:375-376`); the Javadoc of `projectUnderSystemTemp` (`:280-283`) calls it "the one decision both composers read", which holds for the runner's default environment composer and not for an `Environment` a caller supplies: it says so. (c) `package-info.java:72` says "Every other kind writes the project root and the enrolment's `write_paths`", which a probe does not (`forProbe`, `:368-386`); the class Javadoc (`:35`) and the guide (`runtime-job.adoc:343`) group a probe the same way and get the same correction. (d) `02-confinement-and-environment.adoc`: `:18` ends "A change in the main checkout is therefore never a worker's" while `:19` and the code let a writer keep a `write_paths` entry inside the root; the `TMPDIR` row (`:220`) opens with the rule and carries its exception for read_only, chat and zero_tool in the same cell: each becomes one statement. `phase-workflows/02-planning-lanes-phases-3-4.adoc:241` ("a plan cannot write the main checkout") is read against the same case and kept or corrected. After deliverable 2 the specification (`:20`), the guide (`:364`) and ADR 020 say in one sentence each that "lies under" is decided by the real paths as well. (e) The Date of ADR `runtime-job/020` and of ADR `provider-git-primitive/012` is `2026-11-27` (`:10`); the template defines the Date as the merge date of the carrying pull request, here `2026-11-29` (#653): both are corrected and the landing message names the template as the reason. (f) ADR 020 (`:87`) says a launcher that cannot open a missing `.marshall/local/temp/` "refuses a writer's start"; the launcher source says it skips the rule (`pm-exec` `LinuxConfinement.java:23` and `addRule` `:77-81` at `pm-mcp-clients` `bac0222a`: an unopenable path only withholds access): the sentence becomes "the launcher skips the grant, the writer starts, and its `TMPDIR` names a path that does not exist".
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: documenter
2. **The project root reached through a symlink (code, test first).** `projectUnderSystemTemp` (`JobConfinementComposer.java:289-291`) compares `toAbsolutePath().normalize()` paths, so a project root reached through a symlink, or a system temporary directory reached through one, makes it false while the launcher's inode-level rule still covers the project: the project is writable for the worker and a writer's `TMPDIR` stays on the system directory (`workerTemp`, `:305-310`). The tests come first, in `JobConfinementComposerTest` and `JobEnvironmentComposerTest`, over directories of a `@TempDir` (the system temporary directory is the composer's parameter; no test touches the real `/tmp`), under `@EnabledOnOs` where symlinks are created: (a) a project root reached through a symlink to a directory inside the system temporary directory, for each role class: the worker's write set holds no entry that contains the project root; (b) the system temporary directory given as a symlink to the directory that holds the project: the same; (c) in both layouts a writer's `TMPDIR` is `<root>/.marshall/local/temp` and a read_only worker keeps the system temporary directory; (d) a build job in both layouts keeps the system temporary directory in its write set. (a), (b) and (c) fail at the head; (d) pins the kinds the rule never touched. The change: the decision is true when the normalized comparison or the comparison of the real paths says so, a path that does not exist falling back to its normalized form, so a layout already caught is never released; it stays one function read by both composers. `standard()` keeps its `/tmp` literal (the launcher is Landlock, Linux only). The protected-tree checks (`requireOutside`, `:349-356`) compare normalized paths too; they are a refusal, not the write set, and only a lead in the landing message.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The tests that guard nothing or are dead (`pm-provider-git`, `pm-runtime`).** (a) `GitStageAndCommitPrimitiveTest` gets the test the landing lacks: through the five-argument `expectScope` of the fixtures (no caller passes a non-empty breach list, `:118`), a plan whose site reports a main-checkout breach fails with `Reason.FOOTPRINT_VIOLATION` naming the breach, before any git call (`untouchedGit()`). The primitive does consult the site (`GitStageAndCommitPrimitive.java:232-233`), so the overload is kept and used. Mutation: the argument replaced by an empty list fails it. (b) `FootprintBoundaryTest.confinedPlanCommitIsWithin` and `unconfinedPlanCommitWithBreachIsViolated` (`:99`, `:108`) repeat `within` and `mainCheckoutAloneBreaksTheBoundary` (`:44`, `:84`) with the same inputs: the judge is confinement-blind and the condition lives in the assembly's `CommitSite`. Both are removed; the mutation that drops the main-checkout list from `FootprintBoundary.check` fails a surviving test, so nothing is lost. (c) `WorkerSupervisorLaunchTest.planWorktreeStartCarriesRoleClassAndWorktree` compares `start.launch().roleClass()` with `start.roleClass()` (`:143-144`), which the `WorkerStart` constructor enforces (`WorkerStart.java:65-68`): that assertion is removed; the plan-worktree assertion (`:146`) stays and fails when the supervisor passes no plan worktree. (d) `OptionalAbsenceContractsTest.workerStartWithoutPlanWorktree` (`:77-91`) asserts `null` of the `null` it passed, with literals that are not contracts; the supervisor path of that absence is pinned by `WorkerSupervisorLaunchTest.projectCheckoutStartCarriesNoWorktree`: it is removed. `WorkerStartRecordsTest` gets one test of the canonical constructor with both arms over its generated `workerLaunch()`: an absent plan worktree stays absent and a given one is kept. Mutations: a constructor that defaults the worktree to the launch's working directory fails the absent arm, one that drops it fails the given arm.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-core
   - Persona: module-tester

**Done when** (against `origin/main` `dd9fc0ab`): the sweep is recorded with patterns and hit count, every hit has an outcome, a repeat of the sweep at the end finds no sentence giving the system temporary directory to every job or write set without its exception, both ADR dates read `2026-11-29`, and the specification, the watch and the guide agree on the exception and on the real-path comparison. Deliverable 2: the controls 2(a), 2(b) and 2(c) fail at `dd9fc0ab` (new behaviour), each recorded by run id, and pass after the change; 2(d) and the existing tests of `JobConfinementComposerTest` and `JobEnvironmentComposerTest` hold at `dd9fc0ab` and after it. Deliverable 3: the control 3(a) holds at `dd9fc0ab`; the mutation runs named in 3(a) to 3(d) are recorded by id and each fails the control it names; the two duplicates, the assertion of 3(c) and the test of 3(d) are gone and `git grep -n "workerStartWithoutPlanWorktree"` finds no definition. `verify -Ppre-commit` (rewrites reviewed, those of files outside this plan committed separately), `verify -pl pm-runtime -am` and `verify -pl pm-providers/pm-provider-git -am` are green (targeted `-Dtest` where the host's budget requires); the open Sonar issues of the pull request are fixed or dismissed with a reason.

## Standing Constraints

- **Read every cited line at the head first**; the lines are those of `dd9fc0ab`. **Sweep first, edit second:** a passage found after the sweep is added to it, not fixed silently.
- **Tests first** (R10): each control is written before the change it guards and fails with the reverted code it names; a control that cannot fail is refused at review. Work to the Done-when without asking which part to continue with.
- **Every carried item gets an outcome** in the landing message and the pull request. Dropped, with the reason: that the two composers may be built with different system temporary directories (they differ only for a caller-supplied `Environment`, which deliverable 1(b) states); that `JobEnvironmentComposer` tolerates a missing role class (it falls back to the system temporary directory); the `/tmp` literal of `standard()`.
- **Decided elsewhere or owed, not this plan's work:** (1) OPEN, the owner's question for the next handle-open, not decided here: `WorkerGradingHarness.java:197-200` starts every non-zero-tool grading worker with `PROJECT_CHECKOUT` and `WorkerSupervisor.java:399-405` passes a plan worktree only for `PLAN_WORKTREE`, so a graded writer-class role writes only `.marshall/local/temp` and its `write_paths`; ADR 020 covers "a start in the project checkout" and not grading, and whether graded writers must write is unknown. (2) OWED to the assembly and `pm-mcp-clients`: nothing in this repository creates `<root>/.marshall/local/temp` (ADR 020 says it must exist when a writer starts); the guide gets one sentence naming that owner, and the specification `job-runtime/02` names no creator (stated in the landing message).
- **No new ADR, no dependency or plugin, no more than 100 files per pull request.** The lessons the lane filed about plan-marshall are routed to its lessons inbox: nothing here.

## Claim Labels

All lines read at `origin/main` `dd9fc0ab` on 2026-11-29.

- OBSERVED: `doc/implementation-watch/job-runtime.adoc` — the positive control lists `/tmp` among the writes that succeed (`:221-222`), the hazard of PM-WATCH-JOB-28 reads "lies in every job's write set" (`:349`), PM-WATCH-JOB-36 reads "because `/tmp` is in every write set" (`:414`)
- OBSERVED: `JobConfinementComposer.java` — `systemTemp` is "the system temporary directory inside the write set" (`:67`); the comment on `standard` (`:117-118`) and `SubprocessJobRunner.java:375-376` say `/tmp` is in every job's write set; "the one decision both composers read" (`:280-283`)
- OBSERVED: the runner builds its default `JobEnvironmentComposer` from the confinement composer's `systemTemp` (`SubprocessJobRunner.java:392-393`); `forJob` takes a worker's `TMPDIR` from `workerTemp` (`JobEnvironmentComposer.java:169-173`)
- OBSERVED: `package-info.java:72` reads "Every other kind writes the project root and the enrolment's `write_paths`"; `forProbe` writes the system temporary directory, the device nodes, the checkout root with a script's caches and a harness probe's paths (`JobConfinementComposer.java:368-386`); the class Javadoc (`:35`) and `runtime-job.adoc:343` group a probe with the other kinds
- OBSERVED: `02-confinement-and-environment.adoc:18` ends "A change in the main checkout is therefore never a worker's", `:19` keeps a `write_paths` entry inside the root for build jobs and writer workers, `:20` and `:46` carry the `/tmp` exception, `:220` rule and exception in one cell; `phase-workflows/02-planning-lanes-phases-3-4.adoc:241` reads "a plan cannot write the main checkout"
- OBSERVED: the Date of both ADRs is `2026-11-27` at `:10`; `doc/adr/template.adoc` defines it as the merge date of the carrying pull request; #653 merged 2026-11-29
- OBSERVED: `projectUnderSystemTemp` compares normalized paths (`JobConfinementComposer.java:289-291`) and is read at `:202` and `:306`; no test builds a symlink (`JobConfinementComposerTest.java:362`, `:381` use a parent directory and the root itself; `JobEnvironmentComposerTest.java:219-262` a generated absolute path)
- OBSERVED: the composer already has file-system effects (`addDaemonStore`, `:316-320`; `gitMetadataInside`, `:413`; `ensureOwnerDirectory`, `:389-396`): a real-path read is no new kind of effect there
- OBSERVED: `GitStageAndCommitPrimitive.execute` passes `site.mainCheckoutBreaches(context)` to `FootprintBoundary.check` (`:232-233`); the five-argument `expectScope` (`GitStageAndCommitPrimitiveFixtures.java:125-133`) is called only by the four-argument one with `List.of()` (`:118`) (`git grep "expectScope("` over the module)
- OBSERVED: `FootprintBoundaryTest` `:99` and `:108` use the inputs of `:44` and `:84`
- OBSERVED: `WorkerStart` refuses a role class that differs from its launch's (`WorkerStart.java:65-68`); `WorkerSupervisor` passes the launch's working directory as plan worktree only for `PLAN_WORKTREE` (`:399-405`); `WorkerSupervisorLaunchTest` compares the role classes at `:143-144`, the plan worktree at `:146`, pins the absent one at `:163`
- OBSERVED: `OptionalAbsenceContractsTest.workerStartWithoutPlanWorktree` (`:77-91`) uses literals and asserts `null` of the `null` it passed; `WorkerStartRecordsTest` has `workerLaunch()` from generators (`:198`) and no test that the constructor keeps or leaves absent the plan worktree (`:51-81` compares builder and constructor)
- OBSERVED: `WorkerGradingHarness.java:197-200` gives a non-zero-tool worker `PROJECT_CHECKOUT`; `git grep "marshall/local/temp"` finds only the composer, documents and tests; ADR 020 states the directory must exist (`:64`)
- OBSERVED (a sibling repository, read by the orchestrator on 2026-11-29): the launcher skips a rule whose path cannot be opened and aborts only on other failures after the ABI probe (`pm-mcp-clients` `bac0222a`, `pm-exec/src/main/java/de/planmarshall/exec/LinuxConfinement.java:23-26` and `addRule` `:77-81`: `kernel.openPath` empty returns), so ADR 020 `:87` ("refuses a writer's start") is false
- HYPOTHESIS: a `toRealPath` of an existing project root throws only `IOException` for a missing path, so the fallback is the only branch — confirm/refute at `JobConfinementComposer.java` `projectUnderSystemTemp` and the callers' enrolments (verify-at-outline)
- Verify-first clause: before 1(d) the outline reads `02-confinement-and-environment.adoc:18-20` and `phase-workflows/02:241` against `workerProjectWrites` (`JobConfinementComposer.java:253-277`): a sentence true for every case the code covers is kept. A leftover a merge since `dd9fc0ab` settled shrinks its deliverable; say so in the landing message.

## Expected Surface

- OBSERVED: `doc/implementation-watch/job-runtime.adoc`
- OBSERVED: `doc/specification/job-runtime/02-confinement-and-environment.adoc`
- HYPOTHESIS (swept: the file exists, the sentence is at `:241`; edited only if the outline finds it false): `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java` (a comment only)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/package-info.java`
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc`
- OBSERVED: `pm-runtime/doc/adr/runtime-job/020-the-worker-write-set-follows-the-role-class.adoc`
- OBSERVED: `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/012-the-main-checkout-check-holds-only-without-confinement.adoc`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobEnvironmentComposerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/OptionalAbsenceContractsTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/WorkerStartRecordsTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorLaunchTest.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/GitStageAndCommitPrimitiveTest.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/FootprintBoundaryTest.java`

Not surface (R19): the traceability document and the plans index. Read, not edited: the test helper GitStageAndCommitPrimitiveFixtures (its five-argument overload is used, not changed) and the classes WorkerStart, WorkerSupervisor, WorkerGradingHarness and FootprintBoundary.

## Dependencies and Sequencing

- Depends on: PLAN-V2-193 (merged, #653).
- Overlaps with (file level, the gate decides at emit): PLAN-V2-217 (`OptionalAbsenceContractsTest`; its deliverable 2(a) draws or marks that file's literals, and this plan removes one of its tests), PLAN-V2-146 and PLAN-V2-198 (`JobConfinementComposer` and its test, and the job-runtime documents), PLAN-V2-149, PLAN-V2-150 and PLAN-V2-223 (job-runtime documents).
- Order: the sweep and the controls first, then the change of 2, then the real-path sentences of 1.
- Adjacent to: the assembly `plan-marshall-mcp` and `pm-mcp-clients` (owed there, untouched), and the grading harness's working-directory kind (an open question of the operator's).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-226-worker-write-set-closeout-of-193.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message (`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary).

## Carried Items of 2026-11-30 (handle-open, the operator's answer "1"; read at `origin/main` `3fbf2389`)

- **The Standing Constraint 1 above is decided.** A graded writer-class role writes its item worktree (the operator's answer "1" of 2026-11-30); the code change is PLAN-V2-197's (48(c)). The sentences of `doc/specification/job-runtime/02-confinement-and-environment.adoc` (`:18-20`) and ADR `pm-runtime/doc/adr/runtime-job/020` that this plan corrects must not say a graded writer is read-only or writes only its plan worktree and temp: a writer-class role under grading writes the item worktree of its item, and the one that has none (a zero-tool role) writes nothing but temp. The hold on emitting this plan until the question was answered is lifted; its sequencing against PLAN-V2-197 (shared sentences) is for the gate at emit.
