# PLAN-CL-107: Leftovers of two landings: a sweep that builds nothing, a stray file a fix removed, the deadlock of the start-failure guard, secret files in nested repositories, the last lines of a task

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
runner: land-spec
package: none (leftovers of landed packages; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the epic's shared leftover plan (R22 item 3 b) since PLAN-CL-106 reached its cap: a later leftover without a similar staged plan is added here while it is staged.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R14 and R15: engine code.) R13 does not apply: no shipped schema changes.

Plan parameters:

- R06 developer documentation: `workflow-execute.adoc` and `workflow-plan.adoc` of `pm-workflow/doc/developer/`, `runtime-worker.adoc` and `runtime-job.adoc` of `pm-runtime/doc/developer/`, `provider-git.adoc` of `pm-providers/pm-provider-git/doc/developer/`, where they name the behaviour; one ADR per decision in the directory of its package.
- R12 log message holder: `RuntimeLogMessages`, only if a record is needed.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The landings of PLAN-CL-83 and PLAN-CL-102 left five faults. A plan that changed nothing a module builds is red at the end of Phase 5, although there is no failure anybody could repair. A stray file keeps its deliverable without a verdict even after the fix deleted it. Enrolling a harness again while one of its starts is refused can stop the project's workers for good. A secret file in a nested repository is not found, and a worker start fails when a build deletes a directory at the wrong moment. The last lines of a worker's task can be stored under the wrong task, and a recording the speech program could not read is answered as silence.

## Provenance

- Deliverables 1 and 2: `landings/PLAN-CL-83.md` M1 and M2, with its minors 1 to 4. Its M3 and its minors 5 to 7 are `PLAN-CL-88` deliverable 4.
- Deliverable 3: `landings/PLAN-CL-102.md` M1, with its minors 4 and 8.
- Deliverables 4 and 5: `landings/PLAN-CL-102.md` minors 1 to 3 and 5 to 7.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order.

1. **A sweep with nothing to build passes, and a sweep nobody ran does not (tests first, R10).** (a) Verify first: re-read `VerifySweepVerdict` (`Input`, `exit`), `VerificationScope.Decision.buildsNothing` and `leavesUnclaimed`, `DeliverableBuildScope.endOf`, `FreshnessGate` (its verdict `exempt`), `ExitBarrier.covers`, Phase Workflows 03 § Footprint-Driven Scope and the row `execute.verify-sweep` of the State Catalogue at the head of `main`. (b) `exit` answers `red` for a sweep without a constituent, and the input cannot say why there is none. A plan whose realized footprint is empty or build-neutral alone runs no gate, is red at every sweep and spends its budget without a failure to repair. The scope decision enters as a value: where it builds nothing and leaves no path unclaimed, an empty sweep is `all_green`; with any other decision, and with none handed in, it stays `red`. A stale tree and a cancel keep their exits. (c) The exit barrier behind such a sweep passes on the verdict `exempt`. (d) Phase Workflows 03 and the catalogue say it. The statements that still call a build-map refusal of the Q-Gate a blocking finding (Phase Workflows 02 § Q-Gate) and the catalogue row `plan.qgate`, which lacks that outcome, are corrected with them.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A path that is gone again holds no deliverable (tests first, R10, R14).** (a) Verify first: re-read `DeliverableBuildScope.of`, `VerificationScope.of`, `DeliverableBuildFate.Input.end` and `settle`, Phase Workflows 03 § Per-Deliverable Module Build and ADR `workflow-plan/042` at the head of `main`. (b) The scope is the union of all change rows ever written for a deliverable. A stray file that no route claims therefore stays in it after a fix deleted the file, and the state ends `indeterminate` each time until the budget is spent. The caller hands in which of the unclaimed paths still differ from the plan's base at `HEAD`; a path that does not is dropped from the unclaimed ones. Where the caller cannot read that, every path counts, as today. A claimed path that was deleted or renamed still widens the build. (c) `PlanWorktrees.find` says that a worktree git lists as prunable, because its directory is gone, is answered as empty, and `restore` says that it clears that entry: an adapter that follows today's text makes `WorktreeInit` keep a worktree that is not there. (d) `QgateBypass` recognises a directory without a trailing slash where the caller's expansion shows one. The Javadoc of `TaskDescriptionSubmission` and the line of `doc/Traceability.adoc` that say the composer takes no task list are corrected.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Clearing the start-failure guard and a refused start cannot stop each other (tests first, R10, R14).** (a) Verify first: re-read `StartFailureGuard` (`clear`, `startFailed`, `closeHeld`, `takeUnclosed`, `rebuild`), `WorkerSupervisor` (`startOnDemand` with the refusals that call `startFailed`, `forgetStartFailures`), `SupervisorCalls.harnessEnrolled`, `WorkerRecycling.afterTaskClosed`, `WorkerProtocol.closeUnavailable`, `WorkerStartLockOrderTest` and the ADRs `runtime-worker/024` and `/042` at the head of `main`. (b) `clear` holds the guard's monitor and takes the supervisor's through its callback; a refused start holds the supervisor's and takes the guard's. There is one order, supervisor before guard, and `clear` keeps it: the failed generations are retired and the state is forgotten under the supervisor's monitor, or the callback runs after the guard's monitor is released. Choose at outline and say in the ADR what a failure between the two steps leaves behind; a hold that was cleared never comes back from the registry. (c) A close of a hold's tasks that throws leaves its mark, so the next caller closes them; the exception does not replace the result of the start. A hold that is cleared while its close waits closes no task of the opened role. No check inside the queue's transaction takes the guard's monitor. (d) The Javadoc of `closeUnavailable` names the monitors under which it is called and forbids a call back into the chat binding. ADR 024 no longer lists the cycle as open, ADR 042 says which monitor is held during the close, and ADR `runtime-job/039` no longer says that an offer waits for the listing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The listing of secret files covers nested repositories and does not stop a project (tests first, R10, R12).** (a) Verify first: re-read `WorktreeStatusReader.ignoredEntries` with `requireReadable`, `GitWithheldFiles` (`checkouts`, `read`), `WithheldFilesPort`, `SubprocessJobRunner` where it lists before a worker's start, `WorkerSupervisor`'s handling of a refused and of a failed start, Job Runtime 02 § Ignored secret files, `PM-WATCH-JOB-54` and ADR `provider-git/025` at the head of `main`. (b) JGit names a directory with its own `.git` a git link, so a submodule or an untracked clone below the root is neither entered nor listed, and an ignored `.env` in it is missed without a word. Each such repository in the read set is listed as a checkout of its own, by its own ignore rules and its own index. A directory the outer repository ignores as a whole stays one entry and is not searched, as the specification says. (c) A directory that is gone when the walk reaches it holds no file and fails nothing; one that is there and cannot be read still fails. (d) A listing that fails is a failed start and is counted by the start-failure guard with its cause, so a role whose listing always fails is held and its tasks are closed and named, instead of waiting without an end. (e) Measure the cost on this repository with its worktrees and say it in the pull request. The specification, the watch item, the ADR and the guides agree with the code.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:java-security
   - Persona: security-expert
5. **The last lines of a task and an unread recording are told as what they are (tests first, R10, R14).** (a) Verify first: re-read `WorkerActivityPump` (`begin`, `closeTracked`, `appendLines`), `SupervisionPass` where it begins a leased task and ignores the answer, `JobLog`, `SpeechTranscription` (`transcribe`, `outcome`), `SpeechJobRun.Settled` and `SpeechModelCheck` where it reads the error output at the head of `main`. (b) Where the log cannot be read when a warm worker takes its next task, the pump stays with the old task and the next pass reads on to the present end, so lines of the new task are stored under the old one; a chat can lose the beginning of a reply. The length of the log at the handover is kept, the old task is closed up to it, and the new task begins there. Where the length cannot be had either, the lines are marked as not attributable and are given to neither. (c) A speech job that succeeded with an empty output is "nothing heard" only when its error output names no failure to read the recording; otherwise the answer is `transcription_failed`. An error output that cannot be read is a failure, as the model check already says. The message texts of `whisper-cli` are read from its source and named with the version in the test. Nothing of a transcript enters a log. (d) Phase Workflows 02 and Hypermedia Format 02 say that an edit from outside is found when a store is verified, at recovery, as Store Schemas 13 fixes it, and not at the next call.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A sweep without a constituent whose scope builds nothing is `all_green` and the barrier behind it passes; controls: without a scope decision, with one that names a module and with one that leaves a path unclaimed it is `red`, and a cancelled one is `cancelled`. (2) A deliverable whose only unclaimed path was deleted by its remediation commit gets the build of its modules and that build's end; controls: a path that is still there ends `indeterminate`, and so does one whose state cannot be read. (3) One thread that clears a role's guard and one whose start of that role is refused both end, in either order, shown with a latch and a time limit and without a sleep; a close that throws is made good by the next caller; a hold cleared during the wait closes no task. (4) An ignored `.env` in a submodule and in an untracked clone below the root is listed; a directory deleted during the walk fails nothing; three failed listings hold the role; controls: an ignored directory is not searched, an unreadable one fails the listing. (5) After an unreadable log at the handover the lines before it are under the old task and the lines after it under the new one; a succeeded speech job with an empty output and an error text for an unreadable recording is `transcription_failed`; control: the same without an error text is an empty text.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit (`820d9a5c`, `5e1cef34e` or a landing's merge), the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the routers of the remediation and the commit decision `ChainTailCommit` (`PLAN-CL-88`), the launcher's option that refuses the listed files (`pm-mcp-clients`), the run on a real `whisper-cli` (the operator's), the public release of the local speech method, the wiring of the ports (the assembly's, `owed-outside.adoc`), the infeasible tasks (`PLAN-CL-106`).
- **Settled (Orchestrator, 2026-12-25):** an empty sweep passes only on a handed-in decision that builds nothing, because an empty list alone can also be a wiring fault (~92 %); an unclaimed path is judged by the state of the tree and not by the history of the rows, because only the tree can be repaired (~88 %); the guard keeps the order supervisor before guard, which the start path already has (~90 %); a nested repository is listed by its own rules, because the operator's reason, no secret reaches the model provider, does not end at its border (~87 %); a listing that always fails holds the role, because a wait without an end tells nobody (~85 %).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `37d5984cb` (2026-12-25); the plan re-grounds each claim at its start.

- OBSERVED: `VerifySweepVerdict.exit` answers `RED` when `constituents` is empty, and `Input` has no member for the scope decision; `DeliverableBuildScope.endOf` answers `succeeded` for a decision that builds nothing.
- OBSERVED: `DeliverableBuildScope.of` collects the changed paths of every `change` row of the deliverable, and `endOf` answers `indeterminate` when one is unclaimed; `DeliverableBuildFate.Input.end` keeps that end whatever the job answers.
- OBSERVED: `PlanWorktrees.find` is documented as empty "when git lists no worktree there"; `WorktreeInit` answers `KEPT` for a found worktree on the recorded path.
- OBSERVED: `StartFailureGuard.clear` is `synchronized` and calls `retireFailures` inside; `WorkerSupervisor.forgetStartFailures` is `synchronized`; the start path calls `startFailed` at `WorkerSupervisor.java:517` and `:566` under the supervisor's monitor.
- OBSERVED: `WorktreeStatusReader.ignoredEntries` enters a directory only when its mode is `TREE`, and `requireReadable` throws for one that is gone.
- OBSERVED: `WorkerActivityPump.closeTracked` answers `Closed(false, null)` for an unreadable log and keeps task and offset; `SpeechTranscription.outcome` does not take the error output `SpeechJobRun.Settled` carries.
- HYPOTHESIS: JGit answers the mode `GITLINK` for a directory with its own `.git` in a `FileTreeIterator` without a further option; confirm with the first failing test.
- HYPOTHESIS: `whisper-cli` ends with exit code 0 when it cannot read the recording; confirm in its source, and drop deliverable 5(c) to the check of the error output alone if it does not.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/VerifySweepVerdict.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/VerifySweepVerdictTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/ExitBarrierTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/DeliverableBuildScope.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/DeliverableBuildScopeTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/VerificationScope.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/VerificationScopeTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/DeliverableBuildFate.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/DeliverableBuildFateTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/PlanWorktrees.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/QgateBypass.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/classification/QgateBypassTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/TaskDescriptionSubmission.java`
- `pm-workflow/doc/developer/workflow-execute.adoc`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`
- `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`
- `doc/specification/state-catalogue/03-plan-phases-4-5-land.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/StartFailureGuard.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/StartFailureGuardTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorStartFailureTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerStartLockOrderTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisorEnvironment.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisorCalls.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisorCallsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerRecycling.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerRecyclingTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerProtocol.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/WorktreeStatusReader.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitWithheldFiles.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitWithheldFilesTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/WithheldFilesPort.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/SubprocessJobRunnerTest.java`
- `doc/specification/job-runtime/02-confinement-and-environment.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerActivityPump.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerActivityPumpTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisionPass.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisionPassTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/speech/SpeechTranscription.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/speech/SpeechTranscriptionTest.java`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `doc/specification/hypermedia-format/02-link-grammar.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/025-the-withheld-files-come-from-a-walk-of-names.adoc`
- `pm-runtime/doc/adr/runtime-job/039-the-withheld-files-are-listed-and-logged-until-the-launcher-parses-them.adoc`
- `pm-runtime/doc/adr/runtime-worker/024-the-start-spacing-has-an-owner-and-waits-outside-the-monitor.adoc`
- `pm-runtime/doc/adr/runtime-worker/042-an-offer-waits-for-no-monitor-of-the-supervisor.adoc`
- `pm-workflow/doc/adr/workflow-plan/042-the-scope-of-a-verification-follows-the-realized-footprint.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/execute/ExitBarrier.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/execute/WorktreeInit.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/speech/SpeechJobRun.java`, `doc/specification/store-schemas/13-leases-integrity-testing.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-CL-83, PLAN-CL-102
- Waits outside this epic: none.
- Overlaps: `workflow-execute.adoc`, the State Catalogue and Phase Workflows 03 with `PLAN-CL-88`, no code file; the worker's recycling and calls with `PLAN-CL-80`; Phase Workflows 02 and 03 with several plans. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-107-leftovers-of-the-execute-and-speech-landings.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
