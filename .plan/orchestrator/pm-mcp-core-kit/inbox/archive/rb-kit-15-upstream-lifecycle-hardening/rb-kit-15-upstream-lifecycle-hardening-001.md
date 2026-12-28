envelope_version=1
sender_type=plan
sender_id=rb-kit-15-upstream-lifecycle-hardening
epic=pm-mcp-core-kit
kind=landing
created=2026-12-28T18:08:53Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-15-upstream-lifecycle-hardening
epic=pm-mcp-core-kit
pr=#1323
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=6
review_body_findings_handled=6
sonar_open_new_issues=0
```

# Landing PLAN-KIT-15: upstream pool teardown, idle clock, spawn lock, test strength

Pull request #1323, merged through the queue as `92e3b0558`; final head `5cf08c8eb`.

## Standing rules

Standing rules: s6 (2026-12-22), read completely before the spec. The spec lists R10, R11, R12, R13; `land-spec` cites R01, R02, R18, R20.

## Deliverables

All five are met; the pull request body lists each "Done when" with its evidence.

1. **Teardown.** The passes over several instances go on after a failed end and log it (`PM_RUNTIME-188`); a group that outlives its leader and refuses the signal gives up its streams and proxy and is named (`PM_RUNTIME-187`); `forceKill` checks the group first; a failed launch ends the group. ADR `runtime-upstream/008`, `UpstreamTeardownTest`.
2. **Idle clock.** `UpstreamServerInstance.beginCall()` returns a `Call`; the idle end runs on a thread of its own. Concurrent callers of one `shared` handle are serialised by the relay, not by the handle. ADR `005`, `UpstreamCallInFlightTest`.
3. **Spawn outside the monitor.** A stop or an owner's end during the spawn kills the group, and `start` throws an `IllegalStateException`. ADR `006`, `UpstreamSpawnTest`.
4. **Test strength.** The descriptor test and the closed key set were seen failing as the spec asks; the own-group and no-socket tests name their limit.
5. **Leftovers of PLAN-KIT-14.** (a) to (d) corrected; `HTTP_PROXY` alone is refused. ADR `007`.

The fail-first runs were made against `1662b77c4`, the base of the branch, not against `2e4b02acc`.

## Hypotheses

- The defects listed in deliverables 1 to 3 (OBSERVED by reading): confirmed, each by a test seen failing. One precision: a refused signal after the leader exited did not leave the streams open in every case, because `destroyForcibly` closes them; the test therefore uses a leader that exits by itself.
- Deliverable 3, regression guards: with only the check at the binding taken out, `register` still ends the process of an owner that ended, and the guard fails on the start that is no longer refused. With both checks out it fails on the living process.
- Expected surface, HYPOTHESIS entries (the ADR directory, `RuntimeLogMessages` with its documents, ADR 035, `timeouts/02`): all touched.
- Outside the expected surface: `runtime/start` (`DrainParticipant` Javadoc, `RuntimeDrain`, the new `IncompleteTerminationException`), its guide `runtime-start.adoc`, and the test clock `VirtualClock`. All three follow from review findings.

## Findings

- **Sonar:** `sonar_open_issues` = 0 at the final head, quality gate OK, coverage of new code 93.9 %. Five findings came up on the way and were fixed, none dismissed.
- **CodeRabbit, two reviews:** 8 threads and 6 body findings (4 and 2), all fixed or, for one, reduced (below). `review-gate` counts the same 6.
- **Fresh agents:** three reads (the diff before the pull request, the fixes of each CodeRabbit review). The second found four minors in the fixes of review 1, the third one minor in the fixes of review 2: a failed probe ended the watch of a remaining group.
- **Builds at `5cf08c8eb`:** `verify -Ppre-commit,coverage` 31766 tests, `verify -Pintegration-tests -pl pm-runtime -am` 61 tests, nothing rewritten.
- **Runs of the merge commit on `main`:** Maven Build (52350069990, with `deploy-snapshot`), Integration Tests (52350069813) and Scorecard (52350069878) all green at the first attempt.

## Decisions taken without asking

- An end that fails leaves the instance tracked, so that a later pass tries again. A server whose end failed after its owner ended is given to no start any more.
- A group the pool could not end is probed every 200 ms after its leader exited and forgotten once it is gone (`RemainingGroupWatch`).
- The forced end throws `IncompleteTerminationException` with what it ended and what it did not; `RuntimeDrain` reports both.
- The count of kept catches in the _Consequences_ of ADR 035 ("24 … 29 in all") was stale before this plan and is taken out; the table is the count.
- Commits after the last full CodeRabbit review (`f16dcf048`): `047f982a2`, `48c93ddd0`, `5cf08c8eb`. CodeRabbit marked two of its three threads as addressed by these commits, the third as confirmed by our reply, and checked the two body findings at `5cf08c8eb`; it made no full review of that head. A fresh agent read `047f982a2`; nobody but the author read the last two.
- Executor 0.1.2350 against lane 0.1.2358: continued, distance 8.
- `f16dcf048` was pushed before its own run of gate 1 had finished; the run was green at that head later.
- #1308 (PLAN-AR-33) merged ahead of this one in the queue. It was not merged into the branch; the merge queue built the two together.

## Questions asked

None.

## Residue

- No code of this repository calls `beginCall()` yet. Until the relay of the assembly does, a call over 900 s without traffic is ended as before (`doc/plans/owed-outside.adoc`).
- A forced end during a spawn that has not returned does not name that process; the starting thread ends it (ADR `006`). When both of its tries fail after the drain has returned, that is logged and not part of the drain's result.
- Between the last probe of a remaining group and a signal, its id could be given to another group (ADR `008`). CodeRabbit agrees that the risk is reduced, not removed.
- Two notes of the last agent read are not fixed: an `Error` (not an exception) in a pass over an owner's instances leaves the later ones marked as due, so a start for that owner waits for their idle end; and a killed leader that has not exited after 5 s is watched but not logged.
- `aFailedLaunchEndsTheWholeGroup` does not isolate the launcher's own kill, because the watcher would end the group as well; there is no seam between the spawn and the registration.
- "No proxy started" for `HTTP_PROXY` alone follows from the order in `start`, not from an assertion.
- On macOS a probe of a group that holds only a zombie may answer `EPERM`; not verified.
- Sourcery did not review: its monthly allowance is used up until 2027-01-01.
- Runbook: see the points told to the user at the end of the run.
