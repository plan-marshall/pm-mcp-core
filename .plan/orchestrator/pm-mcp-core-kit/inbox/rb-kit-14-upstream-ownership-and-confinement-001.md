envelope_version=1
sender_type=plan
sender_id=rb-kit-14-upstream-ownership-and-confinement
epic=pm-mcp-core-kit
kind=landing
created=2026-12-27T22:10:50Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-14-upstream-ownership-and-confinement
epic=pm-mcp-core-kit
pr=#1306
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
```

# Landing: PLAN-KIT-14 upstream pool, owner-end hooks, confinement, proxy

Pull request #1306, merged through the merge queue as `dbd7535450087cf077059bcc0acca4d0965e6273`. Worktree removed,
branch pruned locally and on the remote, main checkout on `main` at the merge commit.

## Standing rules

Revision s6 (2026-12-22): R10, R11, R12, R13 as the spec lists them; of land-spec R01 (builds), R02, R18, R20.
Executor `0.1.2350`, lane `0.1.2351` at the start and `0.1.2355` at the end (skew in the last number only).

## Deliverables

1. Worker-end observer: done. `WorkerEndListener`, effect `NOTIFY` of `WorkerEnding`, told the generation id (the job
   id) once per end, after the terminal state and before the successor; a fault is `PM_RUNTIME-182` and stays inside.
   ADR `runtime-worker/046`; ADR `runtime-upstream/001` amended.
2. Worktree-removal observer: done. `WorktreeRemovals` in `runtime.workspace`; `WorkerGradingHarness.release` reports
   after a successful release. ADR `runtime-workspace/002`.
3. Late ownership: done. The registry remembers the last 8192 ended worker generations and `beginStart` refuses a
   start for one. A worktree is not remembered. ADR `runtime-upstream/003`.
4. Confinement: done. `JobConfinementComposer.forUpstreamServer` with `UpstreamServerScope`: listed read set without
   `build_credential_files` and without a home credential location; specification corrected. ADR `runtime-job/041`.
5. Proxy advisory: done. Guide and ADR `runtime-upstream/004`; a template with `egress_hosts` and no proxy variable in
   its allowlist is refused (`proxy_not_allowlisted`), with the matched controls.

Every "Done when" test was seen to fail with its behaviour switched off (one run, 20 failures, each on the assertion
its change is to meet).

## Hypotheses

- Surface, "`runtime/workspace/` (new removal seam), `ItemWorktrees.java` and the recovery step": partly refuted.
  The seam is in `runtime.workspace` (`WorktreeRemovals`, `WorktreeRemovalListener`). `ItemWorktrees` and the recovery
  step were not changed: the only removing site of `pm-runtime` is `WorkerGradingHarness.release`
  (`WorkerGradingHarness.java`, the call after the successful release), and `RecoveryStep` names
  `BASELINE_WORKTREE_SWEEP` without an implementation here.
- Surface, "`runtime-worker.adoc` [append]": confirmed, the guide has the section on the end listener.

## Findings

- `sonar_open_issues`: 0 at the head `d093536b2`, quality gate OK, coverage of new code 96.4 %.
- Gate 2 (fresh reviewer agent before the first full build): 2 major (a program below `~/.plan-marshall` granted that
  tree; cognitive complexity) and several minor, all fixed before the pull request (`66e19264a`).
- First push: the check `integration-tests` failed. `UpstreamServerIT` still expected the job confinement; my miss, the
  pull request was opened before the local integration-test build. Fixed in `824ff6664`.
- CodeRabbit reviewed `42c998ddb`: 6 threads (1 major) and 8 body findings. `review-gate` counted the 8 body findings
  as 2 "minor" (the architecture findings) and 6 "additional"; my count is the same. Fixed in `fffb937a5`, `96bb5b6dc`,
  `2e08dfaae`: a temporary directory holding the runtime base or `~/.plan-marshall` left the write set (major); a
  worktree behind a link is listed for ignored secret files; an end in progress is not reported as a refused signal; a
  refused signal at the registration of a pending start is reported; six document corrections. A follow-up of the
  reviewer in a resolved thread found the new test passing without its fix; corrected and seen to fail without it.
- CodeRabbit refused two triggers with its account limit (one review per hour): about two hours of waiting.
- Sourcery (optional) did not review: its monthly line allowance is used up.
- No check was rerun.

## Decisions taken without asking

- D1: the listener is an effect recorded before it is called, so a failing listener is not called again.
- D2: one seam `WorktreeRemovals`; reported only after a successful release; the assembly reports for other modules.
- D3: refuse in `beginStart` (not start and end); worker owners only; bound 8192, oldest first.
- D4: the ignored secret files are withheld from a server too, through an optional `WithheldFilesPort`; a failed
  listing refuses the start; a project root that is the home or holds a credential location is refused; the program is
  the absolute `argv[0]`; the served worktree is read-only.
- D5: refused, not only logged; `HTTP_PROXY` alone satisfies the rule as `HTTPS_PROXY` does.
- `UpstreamServerRegistryTest.claimWaitsForTerminationAndRefusalKeepsOneInstance` moved to a worktree owner.
- `PM_RUNTIME-185` names a server whose signal was refused at its owner's end; no retry was added.
- The pool fixture of the tests composes with its own temporary directory, because `/tmp` holds a test's base.
- Not followed (answered in the pull request): a wait for the listener in `WorkerEnding.exited` against two concurrent
  direct calls; a refusal in place of the ended instance for a pending start; a checkout identity beside the path.
- Commits no reviewer saw as a whole: `fffb937a5`, `96bb5b6dc`, `7298fb763`, `2e08dfaae` and the merges of `main`
  `dabcefa2d`, `d093536b2`. `resolve` marks the reviewer `review_complete_after_handling`; it answered the fixes in the
  threads.
- `verify -Pcoverage` ran last at `7298fb763` and the local integration-test build at `824ff6664`; after them came one
  changed test and two merges of `main`, covered by the checks of the pull request and the final `verify -Ppre-commit`.

## Questions asked

None.

## Residue

- `WorkerEnding.exited` is not safe for two direct calls at the same moment (successor and listener); its one caller
  `SupervisionPass.run()` is synchronized.
- A pending start whose owner ended during the start is completed with the ended instance, not with a refusal.
- A worktree is known by its lexical path: a server whose signal was refused at a removal is found again by a
  worktree created at the same path, and the order of reports across the assembly's removing sites is not established.
- A `per_worker` server whose signal was refused keeps running without an owner until the drain (`PM_RUNTIME-185`).
- The schedule "owner end during an idle end's grace period" has no test of its own.
- Owed outside (rows of `doc/plans/owed-outside.adoc`): the daemon wiring of both listeners, of the removal reports
  and of the `WithheldFilesPort` in `plan-marshall-mcp`; enforcement of the listed read set, `--withhold` and the
  egress route by `pm-exec` in `pm-mcp-clients`.
- Not loaded: the skills `persona-module-tester` and `pm-documents:ref-asciidoc`; the trace matrix was not written to a
  file.
- Runbook: the pull request should be opened only after the local integration-test build when the change touches what
  an `*IT` asserts; `resolve` failed at the start (`build_command_unresolvable`) while agent worktrees of another
  session lay under `.claude/worktrees/`.
