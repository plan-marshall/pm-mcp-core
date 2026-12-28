# PLAN-KIT-15: Upstream pool: teardown, idle clock, spawn lock, test strength

epic: pm-mcp-core-kit
workstream: WS-07

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Close the minors of PLAN-KIT-02 in `runtime.upstream`: incomplete teardown paths, the idle timer's thread and clock, the spawn under the registry monitor, and tests that cannot tell the launcher from the fixture.

## Deliverables

1. Teardown completeness: where the leader exited, the group still lives and the signal is refused, the instance ends without closing its streams and the egress proxy (`UpstreamServerInstance.java:280-283`), so they are closed there (a refused signal with a LIVE leader keeps the instance running on purpose, ADRs `runtime-upstream/001` and `002`, and its streams stay open); `forceKill` calls `killGroupNow` (`:319`) without a check that the group still exists after the leader exited; `endIdle`, `close()`, `terminateRemaining` and `ownerEnded` (`UpstreamServerRegistry.java:215-219`, the same loop, added 2026-12-28) continue after the first exception and report all; a refused signal after the leader exited is said in a record, which `PM_RUNTIME-185` does not do, because it is written for state `RUNNING` alone (`UpstreamServerRegistry.java:234`) and `processExited` logs nothing (`UpstreamServerInstance.java:356-358`); a failed launch ends the whole process group, not only the `pm-exec` leader.
   - Done when: failing at `2e4b02acc`: one test per path, each with its matched control.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. Idle clock: expiry runs `end()` (up to five seconds) off the supervisor's timer thread, and the idle clock counts a call in flight so a call over the idle timeout (900 s) is not ended mid-flight. A relay's reader always blocks in `read()`, so a blocked read does not show a call in flight: the handle needs an explicit begin and end of a call, or counts requests. ADR `runtime-upstream/002:55` rejected a separate touch method; the new ADR supersedes that part. The rule stands in `timeouts/02-runtime-leases-operator-web.adoc:154-155`. Decide and record whether concurrent callers of one `shared` handle are serialised by the relay. The end of an owner during the grace period of an idle end has no test (residue of PLAN-KIT-14); this deliverable moves that path, so it gets one.
   - Done when: failing at `2e4b02acc`: a long call across the timeout survives; expiry does not block a second timer action.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. The spawn runs outside the registry monitor (the reservation already marks it). It reverses ADR `runtime-upstream/001`, which spawns under it, and the new ADR says so. The window in which an owner ends during a start grows with it; since PLAN-KIT-14 such a start is completed with the ended instance (`UpstreamServerRegistry.java:431-434`), so the ADR says what the caller gets.
   - Done when: failing at `2e4b02acc`: a slow spawn does not block `findActive` of another owner. Regression guards, which hold today because `launch` and `stopAdmitting` share the monitor, and which are seen failing once the spawn has left the monitor and the check after it is taken out: a stop, and an owner's end, between the spawn and the binding still end the process.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. Test strength: the descriptor test (`UpstreamIdleTimerTest.childHasOneDescriptorForItsStdinPipe`, `:249`) says what it proves of the launcher (corrected 2026-12-28: `setsid()` does not touch the descriptor table, so a fixture variant without it proves nothing here, and taking out `redirectInput(PIPE)` changes nothing, because a pipe is the default). The own group is made by `pm-exec` and nothing in the launcher prevents a listening socket, so the own-group and no-socket tests say in their display names what they show, and the proof stays owed to `pm-exec` (`pm-mcp-clients`). The "no new key" test (`idleTimeoutIsFixed900`) names the closed key set.
   - Done when: the descriptor test is seen failing when `launchPiped` gives the child another stdin than its own pipe (such as `/dev/null`), and the key test when a key is added; the other two name their limit.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:junit-integration
   - Persona: module-tester
5. What PLAN-KIT-14 left wrong (F1 to F4 of `landings/PLAN-KIT-14.md`, added 2026-12-28 under the operator's leftovers rule of 2026-12-13): (a) `domain-extensions/07-catalogues.adoc:420` and `pm-runtime/README.adoc:43` still give a local upstream server "the confinement of a job of its project", which ADR `runtime-job/041` says is corrected; both point to its listed read set (`job-runtime/02`, anchor `upstream-read-set`). (b) `job-runtime/02-confinement-and-environment.adoc:74` says _Workers only_ for the withheld secret files, against `:62`, and `:62` does not say that a system temporary directory that holds the home, a credential location, the runtime base or `~/.plan-marshall` leaves the write set, nor that `TMPDIR` then names a directory the server cannot write. (c) The _Consequences_ of ADR `runtime-job/041` say what a program that is a link gets: its resolved target and that prefix alone (`WorkerReadSet.java:148`), not the virtual environment or the `npx` tree around the link. (d) OPERATOR DECISION 2026-12-28: a template with `egress_hosts` names `HTTPS_PROXY`; `HTTP_PROXY` alone is refused as `proxy_not_allowlisted`, because the proxy serves `CONNECT` alone (`WorkerEgressProxy.java:376`) and refuses addresses that are not public. `UpstreamServerLauncher.namesProxy` (`:319-322`), the message and Javadoc of `UpstreamRefusal`, ADR `runtime-upstream/004` (its _Decision_ and the false reason under _Require `HTTPS_PROXY` alone_; a decision that is reversed gets the new ADR), the guide `runtime-upstream.adoc`, `job-runtime/01-pipeline-and-subprocesses.adoc:198` and the row of `doc/plans/owed-outside.adoc` on the advisory proxy say the same. `HTTP_PROXY` beside `HTTPS_PROXY` stays allowed.
   - Done when: a test seen failing first: a template with `egress_hosts` and `HTTP_PROXY` alone is refused before any reservation, proxy or process; the matched controls, `HTTPS_PROXY` alone and both names, start. By reading: no place of `doc/` or `pm-runtime/` outside the context section of ADR 041 gives the server the confinement of a job; `:62` and `:74` agree; the ADR names the case of the link; no place says that `HTTP_PROXY` alone is enough.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`runtime-upstream` guide and one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: the proof of the own group and of the missing socket, `pm-exec`'s (`pm-mcp-clients`).

## Claim Labels

- OBSERVED: `forceKill`, the `leaderMayLive` read and the lifecycle monitor — `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerInstance.java:266-269,314`; the idle timer takes `WorkerTimers` — `UpstreamIdleTimer.java:41,57,99`.
  - verdict: corroborated | checked_at: f63fa4c92 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: UpstreamServerInstance.java:266-269,314; UpstreamIdleTimer.java:41,57,99
- OBSERVED by reading (2026-12-27, two parts narrowed in the text of deliverable 1), not by a run: each defect listed in deliverables 1-3 and the fixture's own `setsid()` (deliverable 4); confirm each with a failing test first (verify before you build on it); a refuted one is dropped and recorded.
  - verdict: corroborated | checked_at: f63fa4c92 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: by reading: UpstreamServerInstance.java:280-283,319; UpstreamServerRegistry.java:368-382,478,527-532,552-554; UpstreamServerLauncher.java:291-293
- OBSERVED (re-worded 2026-12-27; "only" was wrong): the idle clock is touched on write, on flush, on a completed read that returned data, and by the launcher on reuse (`UpstreamServerLauncher.java:248,254`), never while a call is in flight.
  - verdict: corroborated | checked_at: f63fa4c92 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: UpstreamServerInstance.java:405-455; UpstreamServerLauncher.java:248,254
- OBSERVED (re-grounded 2026-12-24 at `6cb93821a`, by reading): the launcher also touches the idle clock on reuse (`UpstreamServerLauncher.java:248,254`), as the claim above says now; the process group is made by `pm-exec` (`pm-runtime/src/main/java/de/planmarshall/runtime/job/PmExecLauncher.java:33`) and the Java launch is a plain `ProcessBuilder` (`:276-288`), so deliverable 4's "fails when the launcher's own behaviour is removed" cannot be shown for the own group by a Java-side change; say in the landing what the test does show. The fixture is `pm-runtime/src/test/resources/upstream-fixture/pm-exec-fixture.py:29` (`os.setsid`).
  - verdict: corroborated | checked_at: f63fa4c92 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: UpstreamServerLauncher.java:248,254; PmExecLauncher.java:33,276-288; pm-exec-fixture.py:29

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
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/package-info.java` (it describes the owner and the idle end)
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/job-runtime.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamRefusal.java`, `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc` (deliverable 5)
- OBSERVED: `doc/specification/domain-extensions/07-catalogues.adoc`, `doc/specification/job-runtime/02-confinement-and-environment.adoc`, `pm-runtime/README.adoc`, `pm-runtime/doc/adr/runtime-job/041-an-upstream-server-reads-a-listed-set-without-credentials.adoc` (deliverable 5)

## Dependencies and Sequencing

- Depends on: PLAN-KIT-14
- Overlaps with: PLAN-KIT-16 (`RuntimeLogMessages.java` and shared documents; no other file). PLAN-KIT-14, on whose code it builds, landed as #1306 (`dbd753545`); the next free ADR number of `runtime-upstream` was 005 then.
- Adjacent to: `WorkerTimers` is read only.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-15-upstream-lifecycle-hardening.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.