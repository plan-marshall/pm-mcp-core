# Landing Analysis: PLAN-CL-95 — Transcribe completion

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
pr: #1117 (merged by the merge queue as 4a85c8ef183f51ac155447bd24b57be0db1f36f2, 2026-12-20)

> Landing record for PLAN-CL-95, a runbook-lane run (sender `rb-cl-95-transcribe-completion`, messages `-001` and `-002`). The lane's message is a lead. `-001` was written with the PR open and the run stopped; `-002` is the final one. **The lane reports `deliverables_done=0` of 8, `self-review:budget-exhausted`: the plan merged knowing that no deliverable meets its Done-when as written and that D6 was never built.**

## Corroborated against ground truth

- PR #1117 merged; the merge is 51 files (2540 insertions, 299 deletions). `landing-check` (`-002`): `complete: false`, `missing_keys` = `total_tokens`, `plugin_version`. Open Defect of the lane.
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `steps`: `self-review:budget-exhausted`, the others `done`. Review numbers (CodeRabbit 18 threads fixed and resolved, Sonar 0 open at the merge head, gate OK, 83.0 % new-code coverage) are the lane's own, **not re-verified**.
- The merge head `bf09585e3` is a merge of `origin/main` into the branch; five earlier heads failed CI (Sonar twice, `WorkerParametersTest`, `CatchAuditAdrTest` twice) before the green run.

## Surface delta (declared 56, realized 51)

`expansion_detected`: 21 added, 26 declared paths not in the merge. **The omissions are the finding:** they are the files of the deliverables that were not built — D6 (`HarnessProfileRendererTest`, `HarnessProfileRendererRefusalTest`, `core-profile.adoc`, ADR `core-profile/025`), D7(c) and D8 (`BuildEgressTest`, `WorkerEgressProxyTest`, `WorkerSupervisorStartTest`, `WorkerDrainParticipantTest`, `ConfinementSelfCheckTest`, `JobConfinementComposerTest`, `SubprocessJobRunnerTest`, `WorkerEgressActivity`, `LaunchComposer`, `LaunchRequest`, `WorkerState`) and D5 (`doc/Traceability.adoc`, `runtime-config.adoc`, `runtime-guard.adoc`, `core-config.adoc`, `job-runtime/02`).

Added (21): the three ADRs (`runtime-job/035`, `036`, `core-store/133`) and ADR `doc/adr/035`, true scope (`ProviderUrl`, `SpeechLogs`, `SpeechStart`, `SshAgentEnrolment`, `JobRecord` and its schema, `RuntimeLock`, `StartupSequence`, new tests), and one forced fix (`WorkerParametersTest`).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 speech job | shipped, **partial** | byte-on-stdin wrapper, stderr kept out of the transcript, empty stdout refused, `forSpeech` without `PM_MCP_JOB_ID`, `local` refused; the scrub of the stderr file never works (L3-1), no test for the interrupted wait or settlement failure, fixed arguments are `List.of()` |
| D2 provider call | shipped, **partial** | `ProviderUrl` by parts, redacted `toString`, response cap, binding-aware consent; **no total 60 s deadline** (L3-2) |
| D3 model check | shipped, **partial** | real-job probe and factor; the symlink refusal has no reason; `startSpeech` takes the literal `true` at both callers; `projectMethods` and `writeTranscribe` have no production caller |
| D4 ssh agent and key preservation | shipped, **partial** | seam and register row, `PM-WATCH-CLI-32` restored; the `ssh -G` fixture is hand-written, no withholding-agent or FIDO test, the preservation test does not compare bytes |
| D5 documents | **partial** | pin and README row done; ADR `runtime-job/030`, `runtime-config/011`, `job-runtime/01`, `02` and the "sidecar" wording still contradict the code; the second `ProjectEnrolment` constructor remains |
| D6 register rows and drift pin | **not met** | no file touched |
| D7 read set and egress proofs | **partial** | read-set test and ADR `036` exist; (b) `failureEnvelope` has no caller and no row; (c) the replacement tests were not written |
| D8 egress bounds | **partial** | the 64 bounds, proxy URL validation, record-mode selection and non-CONNECT audit are in code; no `BuildEgress` or `WorkerEgressProxy` test; (e) shims remain; (f) `JAVA_HOME` limit not done |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`), reading at `4a85c8ef1`: no build, no test run, no write.
- **Verdict:** layer 1 inconsistent; layer 2 partial (D6 not met); layer 3 defects, **no blocker** because no production code calls the speech engine. The orchestrator **re-read** `SpeechLogs.java:78-90,178-190` with the three callers (`SpeechTranscription.java:166-173`, `SubprocessJobRunner.java:1155-1175`), `SpeechProviderClient.java:203-224`, `ProjectEnrolment.java:125-162`, and the absence of any D6 file in the merge. The remaining points are the leaf's reading.

### Layer 1 — Specified

- **L1-1 (minor)** ADR `runtime-job/030` still says "confinement of a job and no network" (`:16`), "neither logged…" (`:17`), "socket list is empty" (`:24-25`), "scrubs it from the job log" (`:28`) and "a file over budget ends `timed_out`" (`:41`).
- **L1-2 (minor)** ADR `runtime-config/011` (`:26`, `:30-31`, `:37`) and `runtime-config.adoc:203-204` say a write drops a skipped provider key; `MachineConfigurationCodec.java:715-731` keeps it.
- **L1-3 (minor)** `job-runtime/01:53` and `02:22` call the speech `cwd/` "empty" (the runner writes `speech-wrapper.sh` and `recording.wav` there) and name an in-memory stdin the code never uses (`SubprocessJobRunner.java:1161`).
- **L1-4 (minor)** `runtime-job.adoc:701`, ADR 035 and the `SpeechLogs` Javadoc say stderr goes to a "sidecar"; the code writes a file in the system temporary directory.
- **L1-5 (major)** ADR `runtime-job/036` says a build "may refuse" and never states whether a build launches, is refused or runs without the denials while the launcher does not parse `--listed-read`; D7(a) required the outline to read `pm-exec` and name which. **Placed:** PLAN-CL-98 deliverable 3(c).
- **L1-6 (minor)** The restored `PM-WATCH-CLI-32` Guard sentence is garbled and names no test for the presence wait or the FIDO failure.
- ADR numbering: no new collision (`runtime-job/035`, `036`, `core-store/133` are unique; the duplicates `runtime-job/030`, `core-store/104, 121, 126, 127, 131, 132` and `core-config/015` predate the merge).

### Layer 2 — Implemented

- **L2-1 (major, D6)** Not built at all. **Placed:** PLAN-CL-98 deliverable 5.
- **L2-2 (major, D7(b)(c), D8(a)-(d))** The code of the egress bounds, proxy validation, record mode and non-CONNECT audit exists with **no test** for `BuildEgress` or `WorkerEgressProxy`; the supervisor, drain, lease and close-guard tests, the `LogAsserts` for `WORKER_READ_SET_ENTRY_REFUSED` and the `JAVA_HOME` refusal test were not written; `BuildEgress.failureEnvelope()` has no caller and no row. **Placed:** PLAN-CL-98 deliverables 2(d) and 4.
- **L2-3 (major, D5(e), D8(e))** The second `ProjectEnrolment` constructor, the three-argument `LaunchComposer.refusalBlock` and the `WorkerState` provenance defaults remain (`ProjectEnrolment.java:129`, `:160`). **Placed:** PLAN-CL-98 deliverable 3(d).
- **L2-4 (major, D2(c))** The 60 s bound is not one total deadline (L3-2). **Placed:** PLAN-CL-98 deliverable 1(c).
- **L2-5 (major, D3(e))** `startSpeech` takes a consent parameter but both production callers pass the literal `true` (`SpeechTranscription.java:153`, `SpeechModelCheck.java:339`); the one-argument form always refuses. **Placed:** PLAN-CL-98 deliverable 1(d).
- **L2-6 (partial, D4)** The `ssh -G` fixture is hand-written, the presence-wait and FIDO tests are not built, the preservation test has no byte comparison or tampered, retired and removed keys. **Placed:** PLAN-CL-98 deliverable 2.
- **L2-7 (partial, D1(d))** No test for the interrupted wait or the settlement failure although the `finally` exists. **Placed:** PLAN-CL-98 deliverable 1(b).

### Layer 3 — Correct

- **L3-1 (major) The speech program's stderr file is never removed.** Re-read. `SpeechLogs.scrub(base, store, jobId, Path systemTemp)` resolves `stderrFile(systemTemp, jobId)` below the directory it is given, but `SpeechTranscription.java:170` and `SubprocessJobRunner.java:1173` (and `SpeechModelCheck.java:349`) pass `runner.speechStderrFile(jobId)`, which is the file. The cleanup resolves a path below a file and never matches, so `/tmp/pm-mcp-speech-<id>.stderr`, written by `sh` with the default umask, stays after every run. `SpeechLogsTest` uses the 3-argument overload and `anyFileContains` walks only the base, so no test sees it. **Placed:** PLAN-CL-98 deliverable 1(b).
- **L3-2 (major) No total deadline on the provider call.** Re-read. `SpeechProviderClient.java:206-221` sets `request.timeout(60 s)` and reads `answer.body()` with `readNBytes(MAX + 1)` and no deadline around the body; the test `timeoutConstants` asserts the constants `10` and `60` against themselves. Whether the JDK request timeout ends before the body is read is inference. **Placed:** PLAN-CL-98 deliverable 1(c).
- **L3-3 (major, partly inference) The wrapper passes no model argument.** The program is started with the wrapper's `-f` only (`SpeechTranscription.java:152`, `SubprocessJobRunner.java:1191-1192`); a real `whisper.cpp` needs a model flag, so "made real" is unproven. The real run is owed outside; the plan keeps the clause as a hypothesis (PLAN-CL-98 Claim Labels).
- **L3-4 (disclosed) No production caller** of `SpeechModelCheck.probe`, `SpeechTranscription.transcribe`, `SpeechProviderClient.call`, `SshAgentEnrolment`, `projectMethods`, `writeTranscribe`, `findingMessages` or `failureEnvelope` (only `sweepLogs` is wired). `owed-outside.adoc` holds the route row, the `ssh -G` wiring row and one sentence at `:1098`; it does not name these callers. **Placed:** PLAN-CL-98 deliverable 2(d).
- **L3-5 (minor)** `SpeechModelCheck.java:351` needs non-blank text from a sine sample (a real model may answer blank); `ProviderUrl.java:41` is a public global mutable switch for cleartext loopback in production `pm-core`; `SshAgentEnrolment.java:61-64` records a socket although `missingCause` says it is missing; a record-mode proxy tunnels the 65th public host and does not record it, silently (`BuildEgress.java:145-148`, `WorkerEgressProxy.java:467-474`); a hostname is not constrained beyond controls, whitespace, `@`, `/` and `\` (unchecked); the startup sweep uses `java.io.tmpdir` while the runner uses `confinementComposer.systemTemp()` (unchecked); `JobEnvironmentComposer.forSpeech` keeps an unused `jobId`; the wrapper creates `recording.wav` before `chmod`. The two that touch deliverables 2 and 4 are carried there (`missingCause`, the 65th host); the rest stay here.
- Held, read by the leaf: `ProviderUrl` rejects userinfo, query, fragment, whitespace and path; `ProviderCall` and `Text` redact in `toString`; consent binding is exact on `providerId` and `baseUrl`; `SpeechModelCheck.digest` uses NOFOLLOW; `startSpeech` verifies the digest before launch; `JobRecord` and `ProjectEnrolment` bound at 64; the `StartupSequence` lock is released on `Error` and `RuntimeException`.

### Conformance

Deviates: R10 (every order is `none`, no failing-before-fix output), the First Instruction ("a deliverable you did not build is reported as not built": it is, in the message and the PR; the self-review round 2 was not run), R06 (documents contradict the code), the pre-1.0 rule (shims remain). Conforms: ADR numbers unique, EasyMock, no dependency change, Sonar gate green on the merge head by the lane's read.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`. One CodeRabbit review (18 threads), Sourcery refused (quota). The lane ran 20 local builds, all `in_process_fallback` (build server `down`).

## Routing

Every major above, and the unmet clauses of D1 to D8 grouped by location, become **PLAN-CL-98 deliverables 1 to 5** (the third shared leftover plan, 8 deliverables with the three of PLAN-CL-24): no staged plan sits on `pm-runtime/speech`, `job` or `pm-core/store` with room, and the unbuilt part is a plan's worth. The `process-and-overview`-style package row `transcribe` stays `open` until PLAN-CL-98 lands. Minors stay here.

## Reconciliation actions

Row stamped (`pr 1117`, this landing, `rb-cl-95-transcribe-completion`), `shipped`, archived; inbox messages `-001` and `-002` archived; `epic.md` Open Defect entry written; the `transcribe` package row stays `open`.
