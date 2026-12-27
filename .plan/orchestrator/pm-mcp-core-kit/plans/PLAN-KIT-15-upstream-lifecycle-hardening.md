# PLAN-KIT-15: Upstream pool: teardown, idle clock, spawn lock, test strength

epic: pm-mcp-core-kit
workstream: WS-07

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Close the minors of PLAN-KIT-02 in `runtime.upstream`: incomplete teardown paths, the idle timer's thread and clock, the spawn under the registry monitor, and tests that cannot tell the launcher from the fixture.

## Deliverables

1. Teardown completeness: where the leader exited, the group still lives and the signal is refused, the instance ends without closing its streams and the egress proxy (`UpstreamServerInstance.java:275-278`), so they are closed there (a refused signal with a LIVE leader keeps the instance running on purpose, ADRs `runtime-upstream/001` and `002`, and its streams stay open); `forceKill` calls `killGroupNow` (`:314`) without a check that the group still exists after the leader exited; `endIdle`, `close()` and `terminateRemaining` continue after the first exception and report all; a failed launch ends the whole process group, not only the `pm-exec` leader.
   - Done when: failing at `2e4b02acc`: one test per path, each with its matched control.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. Idle clock: expiry runs `end()` (up to five seconds) off the supervisor's timer thread, and the idle clock counts a call in flight so a call over the idle timeout (900 s) is not ended mid-flight. A relay's reader always blocks in `read()`, so a blocked read does not show a call in flight: the handle needs an explicit begin and end of a call, or counts requests. ADR `runtime-upstream/002:55` rejected a separate touch method; the new ADR supersedes that part. The rule stands in `timeouts/02-runtime-leases-operator-web.adoc:154-155`. Decide and record whether concurrent callers of one `shared` handle are serialised by the relay.
   - Done when: failing at `2e4b02acc`: a long call across the timeout survives; expiry does not block a second timer action.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. The spawn runs outside the registry monitor (the reservation already marks it). It reverses ADR `runtime-upstream/001`, which spawns under it, and the new ADR says so.
   - Done when: failing at `2e4b02acc`: a slow spawn does not block `findActive` of another owner; a stop between the spawn and the binding still ends the process.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. Test strength: the descriptor test (`UpstreamIdleTimerTest`) runs against a fixture variant that does not call `setsid()`, so it proves the launcher. The own group is made by `pm-exec` and nothing in the launcher prevents a listening socket, so the own-group and no-socket tests say in their display names what they show, and the proof stays owed to `pm-exec` (`pm-mcp-clients`). The "no new key" test (`idleTimeoutIsFixed900`) names the closed key set.
   - Done when: the descriptor test fails when the launcher's own behaviour is removed, and the key test when a key is added; the other two name their limit.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:junit-integration
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`runtime-upstream` guide and one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: the proof of the own group and of the missing socket, `pm-exec`'s (`pm-mcp-clients`).

## Claim Labels

- OBSERVED: `forceKill`, the `leaderMayLive` read and the lifecycle monitor — `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerInstance.java:262-266,310`; the idle timer takes `WorkerTimers` — `UpstreamIdleTimer.java:41,57,99`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: UpstreamServerInstance.java:261-265,309-323; UpstreamIdleTimer.java:41,57,99
- OBSERVED by reading (2026-12-27, two parts narrowed in the text of deliverable 1), not by a run: each defect listed in deliverables 1-3 and the fixture's own `setsid()` (deliverable 4); confirm each with a failing test first (verify before you build on it); a refuted one is dropped and recorded.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: as reworded, by reading: UpstreamServerInstance.java:261-325, UpstreamServerLauncher.java:205-240
- OBSERVED (re-worded 2026-12-27; "only" was wrong): the idle clock is touched on write, on flush, on a completed read that returned data, and by the launcher on reuse (`UpstreamServerLauncher.java:195,201`), never while a call is in flight.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: as reworded: UpstreamServerLauncher.java:195,201
- OBSERVED (re-grounded 2026-12-24 at `6cb93821a`, by reading): the launcher also touches the idle clock on reuse (`UpstreamServerLauncher.java:195,201`), as the claim above says now; the process group is made by `pm-exec` (`pm-runtime/src/main/java/de/planmarshall/runtime/job/PmExecLauncher.java:33`) and the Java launch is a plain `ProcessBuilder` (`:276-288`), so deliverable 4's "fails when the launcher's own behaviour is removed" cannot be shown for the own group by a Java-side change; say in the landing what the test does show. The fixture is `pm-runtime/src/test/resources/upstream-fixture/pm-exec-fixture.py:29` (`os.setsid`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: PmExecLauncher.java:33,276-288; pm-exec-fixture.py:29

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerInstance.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamIdleTimer.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerRegistry.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerLauncher.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/upstream/`
- OBSERVED: `pm-runtime/src/test/resources/upstream-fixture/` (the fixture of deliverable 4)
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-upstream/` (the decision of deliverable 2)
- OBSERVED: `pm-runtime/doc/developer/runtime-upstream.adoc` [append]
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`, `doc/LogMessages.adoc`, `doc/log-messages/pm-runtime.adoc`, `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` [append] (where a failure of deliverable 1 is logged)
- HYPOTHESIS: `doc/specification/timeouts/02-runtime-leases-operator-web.adoc` [append] (what a call in flight is)
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/job-runtime.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-14
- Overlaps with: PLAN-KIT-14 (`UpstreamServerRegistry`, upstream tests)
- Adjacent to: `WorkerTimers` is read only.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-15-upstream-lifecycle-hardening.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.