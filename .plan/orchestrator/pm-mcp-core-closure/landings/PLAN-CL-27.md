# PLAN-CL-27 landing — runtime control

PR #975, merge commit `7d2500643` (2026-12-15; the first attempt #953 was closed and recreated as #957, then #975, after CodeRabbit quota refusals).
Lane plan id: `rb-cl-27-runtime-control`. Harness `opencode`, model `deepseek-v4.1-flash/high`. Six deliverables. The lane's own landing facts say
`deliverables_done=4` of 6 and `self-review: budget-exhausted`; its text reports D1 and D4 met, D2 met "on the lane's clarified reading", D3 and D5
"met by form", D6 met by form. CodeRabbit reviewed `a8ec8a1bb` (8 inline Major threads, all answered and resolved; two Minor threads at `a88aa15f8`,
fixed in `52f05e372`); Sonar 0 open on `52f05e372`. No operator question was asked. The message was amended once after the merge (revision 1).

Analysis: one read-only level-3 leaf over the merged code (read with `git show 7d2500643:<path>`, no build run); the orchestrator re-read each of
the four majors at the merge commit (`RuntimeDrain.java:567-592` and `RuntimeControl.java:190-202`; `runtime-start.adoc:758` against `:591, :615`;
the Drain bullet of `runtime-lifecycle/01-startup-recovery-drain.adoc` at `0cabf8cc0` and at `7d2500643`; ADR 035 against the eight catch lines of
`SubprocessJobRunner.java`). Build, coverage, Sonar and the failing-at-base logs were not re-run.

## Verdict

D1 (lifecycle record and installed version) is met: `RuntimeLifecycle` in three states, the saturating deadline, the version read from `runtime.json`.
D2 (the ask, `now`, the withdrawable drain) is partly met: the normal path is sound (`Ask`, `cutNow`, `withdraw`, `readmit` on the job and worker
participants, `not_withdrawable` for a signal, a service-manager or a stopping drain); the readmit-failure path is broken (M1). D3 (`RuntimeRestart`)
is met by form and the landing says so: exit `75` under a service manager, one detached successor outside it, idempotent per instance, and
`RuntimeControl.restart` does not call it. D4 (`RuntimeControl`: privilege first, the two audit records, the events) is met on its happy paths with
strict mocks proving an unprivileged call changes nothing. D5 is met in code (`RuntimeResponsiveness.statusOf`, the pure classifier with its four
answers) and not in its documents (M2, M3). D6 (ADR 035 and the suppression reasons) is met except the line numbers (M4). 0 blockers, 4 majors
(confirmed), 12 minors.

## Majors, placed in a staged plan (PLAN-CL-94, now 5 deliverables: D4 and D5)

- M1 (D2 and D4, a guarantee broken on one path): a withdrawal whose participant cannot readmit leaves the runtime `RUNNING` and refuses, with no
  audit record and no event. `RuntimeDrain.finishWithdrawal` resets the phase to `RUNNING`, clears the run and counts the withdrawal (`:567-592`)
  before it completes the withdrawal as `Withdrawal(false, READMIT_FAILED)`; `RuntimeControl.withdraw` appends `runtime_stop_withdrawn` and
  announces `runtime.drain_withdrawn` only when the withdrawal succeeded (`:190-202`). The operator is told "refused" after the state changed, and no
  test or document names `readmit_failed`. The landing's §9 admits "still sets RUNNING while reporting readmit_failed" and says nothing of the
  missing record and event. Placed: **CL-94 D4**; the choice (stay draining, or return to running audited and announced) is asked at its outline.
- M2 (D5, a Done-when not met and not reported): the guide `runtime-start.adoc:758` still says the status report "not responding" consumes the
  lifecycle (`runtime-control`, not built yet), which contradicts the new section of the same file (`:591, :615`); D5 asks for exactly that
  sentence to be ended. Placed: **CL-94 D5**.
- M3 (D5, silent loss of contract text): the condensed Drain bullet of the specification no longer states that a `pm_build` call during the drain is
  answered with its queued job, that a held `pm_wait` is answered `end`, that idle warm workers end, that calls arriving during the drain receive
  `facts.runtime: draining` with no new task offered, that fenced generations have their job tokens revoked, nor that the web setting is unchanged
  so the next start opens the listeners again. The watch entries PM-WATCH-RUN-6 and -13 still guard the first ones, and the guide (`:801`) still
  cites `facts.runtime: draining`. D5 asks for a condensation, so the removal may be allowed; what is missing is the decision, the re-pointing of the
  anchors and the landing's mention (about 70 % sure this is a major and not a minor). Placed: **CL-94 D5**.
- M4 (D6, a stated Done-when): ADR 035 names the eight `SubprocessJobRunner` catch sites at `:1561, :1631, :1881, :1890, :1916, :2088, :2096,
  :2310`; the catches are at `:1566, :1636, :1886, :1895, :1921, :2093, :2101, :2315`, every row five lines off, and `:1881` is the
  `@SuppressWarnings` line. D6 says "right line numbers". Placed: **CL-94 D5**.

## Minors (kept here, not deliverables)

1. A `now` stop is withdrawable for a short window: `stopBegun` is set only at `STOPPING` (`RuntimeDrain:512-513`), so `withdrawable()` and
   `lifecycle()` report `true` for a `now` ask until the participants finished; ADR 029 says withdrawal needs "the stop has not begun".
2. Untested: `begin(Ask NOW)` and `drain(Ask NOW)` cutting a running drain (only `cutNow()` is tested), `accepts()` and `DRAIN_CONFLICT`, the re-drain
   after a withdrawn run, `SubprocessJobRunner.cancel`/`settleQueued` keeping a job queued when the settle write fails, and `RuntimeControl`'s
   `not_withdrawable` refusal appending nothing.
3. No test combines `now` with the real job and worker participants; `stopNowSkipsTheWait` asserts a list the fake returns.
4. `RuntimeRestartTest.drainReleasesTheLockBeforeTheSuccessorStarts` cannot catch an ordering fault (the restart is not linked to the drain), and
   `unitRestartPolicyIsPresent` asserts the key `SuccessfulExit` and not its value `false`.
5. `JobDrainParticipant.readmit` settles the jobs queued during a withdrawn drain as `killed`; ADR 029's wording "a task created during a withdrawn
   drain is not spawned" means a job.
6. `RuntimeControl.stop` audits and announces again for a repeated ask on a running drain and after the drain is `DRAINED` or `STOPPING`; `accepts()`
   and `begin()` are not atomic. "Announced once" holds per act.
7. ADR 029 says "a repeated ask never starts a second successor" without the qualifier the landing gives (per `RuntimeRestart` instance, not wired in
   `RuntimeControl`).
8. The landing says D5 changed the spec-watch documents; nothing under `doc/implementation-watch/` changed in the merge. RUN-6 and RUN-13 are guarded
   by tests that predate it, RUN-9 by none (the web-listener guard stays in the assembly).
9. A withdrawn drain's outcome still carries `exitCode` `EXIT_DRAINED` (`RuntimeDrain:590`); a caller that exits with it without checking
   `withdrawn()` exits `0`.
10. `RuntimeDrain:555` completes `readmitted` exceptionally when the drain ends abnormally; `withdraw()` then answers `not_withdrawable` although
    `withdrawals()` was already incremented (`:459`).
11. ADR 035's `IsolationStage:247` row lacks the "context only" wording the other rows got; a test literal `"1.0.0"` (`RuntimeControlTest:220`) and
    the participant name `"jobs"` are hard-coded.
12. `RuntimeResponsiveness.classify` reports only the first of several late heartbeats; a test with two would pin the choice.

## Residue the lane reported, and the operator's

- Open follow-ups named by the lane: the withdrawal audit append failure is not retained for recovery; a partial readmit failure (M1); the
  worker and job readmission order depends on the participant list order; `RuntimeRestart` idempotence per instance and `RuntimeControl.restart` not
  wiring `finish`; some test participant names and version literals; PM-WATCH-RUN-9 stays in the assembly.
- ADR 035's class (c) names the suppression reasons' authority, while `CLAUDE.md` allows a generic catch only where a specification names it. The
  lane left it as a follow-up that needs an operator rule or a specification sentence; it is the operator's, not a plan deliverable.
- Owed outside, as the spec says: the operator routes (`POST` and `DELETE /api/v1/operator/runtime/stop`, the status route), the operator-channel
  privilege check and the events' transport (`pm-mcp-server`); the `pm-operator runtime stop` and `status` verbs and the client round trip of "not
  responding" (`pm-mcp-clients`); the update check and the upgrade stay deferred.
- The lane's rule breaks (a shell `git grep`, a shell `cp`/`mkdir`/`rm`, a `git add -u`, raw maven arguments, tests-first not visible in history) are
  its own report and are not re-examined here.

## Surface checks

The merge changed 30 files: `RuntimeLifecycle`, `RuntimeControl`, `RuntimeRestart`, `RuntimeResponsiveness` (new), `RuntimeDrain`, `DrainParticipant`,
`JobDrainParticipant`, `WorkerDrainParticipant`, `WorkerSupervisor`, `SubprocessJobRunner` and five catch-site classes, six new test classes and three
changed, the guide, the specification, ADR 035 and the new ADR `runtime-start/029`, the package file and the Traceability rows. No file outside the
spec's surface was found by the leaf.
