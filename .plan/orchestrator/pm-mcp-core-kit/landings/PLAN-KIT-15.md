# Landing Analysis: PLAN-KIT-15 — Upstream pool: teardown, idle clock, spawn lock, test strength

epic: pm-mcp-core-kit
workstream: WS-07
pr: #1323, merged 2026-12-28 through the merge queue as `92e3b05584b8b6c2f02326bbe5027f97ea2da490`

Analyzed 2026-12-28 at `92e3b0558`. Paths: `U` is `pm-runtime/src/main/java/de/planmarshall/runtime/upstream`, `UT` the same package below `src/test/java`; `Instance`, `Registry` and `Launcher` are `U/UpstreamServer{Instance,Registry,Launcher}.java`.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 teardown | shipped-as-specified, with more than the spec asked (`RemainingGroupWatch`, `IncompleteTerminationException`); F2 and F3 are gaps in it | Instance `:409-483,530-553`; Registry `:244-270,584-603,631-664,685-699`; Launcher `:295-304`; `UT/UpstreamTeardownTest`; ADR `runtime-upstream/008` |
| D2 idle clock | shipped-as-specified; the relay serialises the callers of a `shared` handle, the handle does not | `U/UpstreamIdleTimer.java:103-167`; Instance `:274-280,576-590`; `UT/UpstreamCallInFlightTest`; ADR `005` |
| D3 spawn outside the monitor | shipped-as-specified; a start whose owner ends or that a stop reaches throws `IllegalStateException` | Registry `:420-468`; `UT/UpstreamSpawnTest`; ADR `006` |
| D4 test strength | shipped-as-specified (F1 is a limit of the one test, not of the suite) | `UT/UpstreamIdleTimerTest:117-131,286-305`; `UT/UpstreamServerLauncherTest:236`; `UT/UpstreamServerIT:116,216` |
| D5 leftovers of PLAN-KIT-14 | shipped-as-specified; one line of an index was not brought along (F7) | Launcher `:313-333`; `job-runtime/02:62,74`; `07-catalogues.adoc:420-422`; `pm-runtime/README.adoc:42-45`; ADR `runtime-job/041`, `runtime-upstream/007` |

F1 to F4 of `landings/PLAN-KIT-14.md` are closed with D5, F5 with D1.

## Three-Layer Analysis

Read by one read-only leaf, by reading only: no build, no test run, no write. The orchestrator re-read F1 to F11 at `92e3b0558`; the rest is the leaf's.

- **Dispatch:** one read-only leaf for this landing — reason: every analyze of merged code is read by its own leaf (R21, operator).
- **Verdict:** layer 1 sound; layer 2 clean but for F6 and F7; layer 3 findings F2 to F5 and F8 to F11. No blocker, no major.
- **Regraded:** the leaf called F1 a major. The orchestrator made it a minor: the case the _Done when_ names (`/dev/null`) fails the test, and an inherited standard input fails `closingStdinEndsInstanceWithoutSignal` of the same class, because closing the null stream the runtime then holds ends nothing (by reading, not by a run).
- **Reach:** no main code here builds the pool, and `plan-marshall-mcp` (read at `1b2c1f0`) names none of its types; every finding is latent until the assembly wires it.
- **Interleavings:** the leaf found every exit of a start that throws an exception to release its reservation and complete its future; the lock order is registry, instance, timer, with no way back.

### Findings

| Finding | File:line | Triggering input | Effect | Severity |
|---------|-----------|------------------|--------|----------|
| F1 | `UT/UpstreamIdleTimerTest.java:298-302` | `redirectInput(INHERIT)` in `launchPiped`, in a test JVM whose own standard input is a pipe | the descriptor test alone stays green: it asks for some pipe held once, not for the pipe of `instance.stdin()` | minor |
| F2 | Registry `:667-673`, Instance `:540-561` | a leader that has not exited 5 s after `SIGKILL`, or an interrupted drain thread | the forced end lists it as terminated and logs nothing; ADR `008` says the drain names nothing as terminated whose kill failed. The landing calls it "watched but not logged", which leaves this out | minor, false claim |
| F3 | Instance `:530-538` | `end()` and then `killAndSettle()` both throw | the second fault replaces the first, which is neither logged nor attached | minor |
| F4 | Instance `:274-286,576-578`, Registry `:363-371,538-549` | a start or `beginCall()` between the expiry of the idle timer and the begin of the end on its own thread, or before `markRunning` | the start is given an instance whose `beginCall()` throws, and a second start may be given it again. The window is older, the thread hand-off makes it wider | minor |
| F5 | Registry `:283-286`, Instance `:418-429` | an owner's end during the grace of an idle end, whose signal is then refused while the leader lives | the instance runs on for the next owner of the path and no record (`PM_RUNTIME-185`) says so; older than this plan | minor |
| F6 | `UT/UpstreamTeardownTest.java:428-456` | either of the two ends of a failed launch taken out | the test stays green, as the landing says; "there is no seam" is too strong: the launcher sends `SIGKILL` first and the watcher `SIGTERM`, so a recording signal port tells them apart | minor |
| F7 | `pm-runtime/README.adoc:182-183` | — | the index line of ADR `004` still says that a template with egress hosts must allowlist "a proxy variable"; the line of ADR `007` below it says `HTTPS_PROXY` | minor |
| F8 | Registry `:242-249,348-361` | an `Error` in a pass over an owner's instances | worse than the landing says: the later instances stay marked as due, and a start of that owner waits without a bound while calls or a refused end keep them alive | info |
| F9 | Launcher `:295-304` | an `Error` out of `endSpawned` | the reservation is not cancelled and the proxy not closed: followers wait, the drain never goes quiet | info |
| F10 | `U/UpstreamIdleTimer.java:77-83,160-162` | timers already closed | the timer reads as running with no wake-up behind it, and `Call.close()` throws | info |
| F11 | Instance `:463-483`; `U/RemainingGroupWatch.java:46-59`; Registry `:685-699` | a group that refuses for good; a stop during an idle end | the group is signalled again after 900 s and probed every 200 ms without an end; `close()` does not wait for the idle end | info |

**Not shown by reading:** the "seen failing" claims; that the builds are green; the visibility of `VirtualClock`'s fields to the new threads; the answer of macOS for a group that holds only a zombie; the own group and the missing socket under the real `pm-exec`.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21.
- Outside the declared surface: `runtime/start` (`DrainParticipant`, `RuntimeDrain`, the new `IncompleteTerminationException`), `runtime-start.adoc`, `VirtualClock`. The landing names them and they follow from review findings. `UpstreamServerRegistry.terminateRemaining()` now declares a checked exception.
- "Seen failing" was run against `1662b77c4`, the base of the branch, not against `2e4b02acc`; the landing says so.
- Commits no full review of the bot saw: `047f982a2`, `48c93ddd0`, `5cf08c8eb`; this read covers them.

## Routing and Merge Behavior

- Review gate re-read 2026-12-28: 0 unresolved threads, `review_body_findings_total: 6`, equal to the landing. It says `body_findings_undisposed`, because it reads dispositions only from its arguments; the handled count of 6 is the landing's and was not verified again.
- Sonar re-read over HTTP for pull request 1323: 0 open issues, quality gate `OK`, new coverage 93.9 %.
- PLAN-AR-33 (#1308) merged ahead of it in the queue without a conflict.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] PLAN-KIT-16 and PLAN-KIT-18 re-grounded at `92e3b0558` (cleanup of the same day)
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers. No finding is a major, and none is staged.

- F2 and F7 are false statements in documents: Open Defect in `epic.md`. PLAN-KIT-16 is at its cap of 8 and PLAN-KIT-18 changes nothing by hand, so they wait for the one shared leftover plan, which needs the operator's word.
- F3 to F5, F8 to F11 and the two residues of the landing for the relay (`beginCall()`, the retry after an `IllegalStateException`): watch in `epic.md` for the wiring in `plan-marshall-mcp`.
- F1 and F6 stay in this record.
