# Landing Analysis: PLAN-CL-107 — leftovers of the execute and speech landings

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1243 (merged by the merge queue as d662d87ad, 2026-12-26)

> Landing record for PLAN-CL-107, a `land-spec` run (sender `rb-cl-107-leftovers-of-the-execute-and-speech-landings`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- Merged at 10:20 UTC, 68 files. All 13 review threads are resolved. Sonar: 0 issues, 0 hotspots, quality gate OK. `total_tokens` is unknown (not a defect). Builds, coverage and failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 5 of 5; the reading finds four met and one partly met.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 a sweep with nothing to build | met | `VerifySweepVerdict.java:189-205`; `ExitBarrier.java:253`; `FreshnessGate.java:133` |
| D2 a path that is gone again | met | `VerificationScope.java:219`; `DeliverableBuildScope.java` |
| D3 the guard and the refused start | met; see minor 1 | `StartFailureGuard.java:202-207, 284-298`; `WorkerSupervisor.java:224-229` |
| D4 secret files in nested repositories | partly: (b) see M1, (d) see M2 | `GitWithheldFiles.java:80-109`; `WorktreeStatusReader.java:133-171` |
| D5 the last lines and the unread recording | met; see minor 5 | `WorkerActivityPump.java:125-441`; `SpeechTranscription.java:187-200` |

## Parallelization Feedback

- The branch took 14 merges of `main`, and nearly each one cost another round of builds. Log-record identifiers clashed twice; the first clash merged without a conflict.

## Orchestration Notes

- Harness `claude`, model `claude-opus-5-6`, plugin 0.1.2326. No review bot saw the commits after `c9c598aad`; the sub-agents judged the merged code as a whole.
- Six findings of a review body were overlooked until `review-gate` counted them; they were settled before the merge.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `PLAN-CL-110` D7 and D8 added, which fills it
- [x] `epic.md`, `closing-register.md`, resume anchor and view

## Follow-Ups

- M1 and minor 6: **PLAN-CL-110 D7**. M2 and minors 1, 2 and 5: **PLAN-CL-110 D8**.
- In plan-marshall-mcp the end-of-phase sweep and the guard's callback may be wired now. The listing of secret files is safe to wire too; M1 needs a rare layout.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents, split by deliverable. The orchestrator re-read the code of M1 (with the library's `worktreeList`), of M2 (with Model Work 01, 03 and 07) and of minors 1, 2 and 6. Nothing is reproduced by a run.
- **Verdict:** layer 1: Model Work 03 says a `zero_tool` start is never counted and leaves out who ends its task. Layer 2: nothing missing beyond that. Layer 3: no blocker, two majors.
- **Not read:** how `SubprocessJobRunner.run` settles a failed launch, the assembly's side of the ports, the `whisper-cli` source the run cites.

## Majors

- **M1. A worktree of a bare repository below a project root stops every worker of the project** (`GitWithheldFiles.java:93-96, 141-152`). The walk finds the worktree and asks for the other worktrees of its repository. The library then opens the common directory for the main worktree, and a bare repository has none (`JGitWorktreeOperations.worktreeList`, `NoWorkTreeException`). The listing fails, and after three starts each role with a connection is held. Before this plan such a directory was passed over. The layout is common, but rare below another project; ignoring the directory in the outer repository is the way out.
- **M2. A task of a refused `zero_tool` start has no end** (`WorkerSupervisor.java`, `startFailed`). The screener and the judge make no call, so the plan no longer counts their refused starts. Before, three refusals closed the role's tasks with `role_unavailable`; now such a task stays queued, whatever the refusal was (harness not enrolled, tampered, not composable). No text and no row of `owed-outside.adoc` says who closes it. The assembly has no caller yet, so nothing waits today.

## Minors

1. `StartFailureGuard.java:284-298`: after a close that failed, a later start admitted as the probe can close the role's queued tasks, its own among them. Two rare conditions. PLAN-CL-110 D8.
2. `StartFailureGuard.java:36-37` and `runtime-worker.adoc` say the supervisor asks the guard only for roles with a connection; it asks for every role. PLAN-CL-110 D8.
3. `SupervisorCalls.java:419-427` (older, ADR `runtime-worker/014`): enrolling a harness again clears only roles with a generation in the registry; another held role waits up to 30 minutes for its probe.
4. By design: a `.env` in a clone that only the outer rules ignore is neither listed nor logged.
5. `WorkerActivityPump.java:340-357, 496`: start-up lines of the first task are passed over without a record when a pass runs before the task's facts can be read; ADR 044, the guide and Model Work 04 say they belong to the first task. PLAN-CL-110 D8.
6. The command named in `DeliverableBuildScope.java:106`, `workflow-plan.adoc:1134` and `owed-outside.adoc:1738` lacks `-z`: git quotes a name outside ASCII, the comparison misses it, and a stray file would hold no deliverable. Plausible. PLAN-CL-110 D7.
7. `WorkerActivityPump.java:425-440`: a log that is missing at the hand-over and comes back gives its old end to the new task.
8. `PlanWorktrees.create` does not say that git refuses a path a prunable entry still names.
9. Tests: the ones that lock the log are skipped for a privileged user; `unreadableErrorOutputIsAFailure` asserts a code every job failure gives; `StartFailureGuardTest:308-330` names a probe and makes none.
10. `runtime-worker.adoc`, about line 926: "none is built" stands directly above "built by PLAN-CL-107".

## Claims of the message found wrong

- "Linked worktrees below a root are listed" does not hold for a bare repository (M1).
- "Start-up lines go to the first task" does not always hold (minor 5).
- The decision on `zero_tool` starts is told, its consequence is not (M2).
