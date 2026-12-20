envelope_version=1
sender_type=plan
sender_id=rb-cl-95-transcribe-completion
epic=pm-mcp-core-closure
kind=landing
created=2026-12-20T14:33:01Z

# PLAN-CL-95 landing — transcribe completion

plan_id: rb-cl-95-transcribe-completion
spec: .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-95-transcribe-completion.md
standing-rules: s5 (2026-12-17), rules R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-95-transcribe-completion
epic=pm-mcp-core-closure
pr=#1117
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=0
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Report

### 1. Deliverables

All orders are `none`: no failing-before-fix or mutation output was captured in this run. The durable record of per-Done-when evidence is the **Test evidence** section of PR #1117. `deliverables_done=0`: no deliverable has every Done-when met as written.

- **D1 — not fully met.** Tests `SpeechTranscriptionTest`, `SpeechJobTest`, `JobEnvironmentComposerTest`, `BuildOutputParserTest`, `PmExecLauncherTest`; order `none`; green at `e9a9badd5` and later heads. Open: no test for interrupted-wait or settlement-failure scrub paths; the direct SPEECH parser test is pre-existing; the wrapper/no-network statements of ADR `runtime-job/030` remain overstated.
- **D2 — not fully met.** Tests `SpeechProviderClientTest`, `ConsentGateTest`; order `none`; green at `92cd872de`. Open: no test proves the 60 s bound as one total deadline for the streaming body; the response body read is not bounded by a total-deadline test.
- **D3 — not fully met.** Tests `SpeechModelCheckTest`, `SpeechJobTest`, `TranscribeConfigurationTest`, `MachineConfigurationStoreTest`, `MachineConfigurationCodecTest`; order `none`; green at `149c75534`. Open: `projectMethods`/`writeTranscribe` have no production caller in this repository; the probe's real-job test was added only at `d99f78609`.
- **D4 — not fully met.** Tests `SshAgentResolverTest`, `MachineConfigurationProviderFindingsTest`, `MachineConfigurationStoreTest`, `MachineConfigurationCodecTest`; order `none`; green at `935179bf6`. Open: the quoted `ssh -G` fixture is hand-written, not a real `ssh -G` output fixture; no presence-wait/withholding-agent test or verification-job FIDO failure test; producer wiring stays owed to the assembly.
- **D5 — partially met, not fully met.** Documentation-only; order `none`; pin updated at `80dfce4c6`. Open: D5(e) compatibility `ProjectEnrolment` constructors remain; parts of D5(b)/(c) remain (ADR `runtime-job/030`, `runtime-config.adoc`/ADR `runtime-config/011`, and speech cwd wording in `job-runtime/01` and `02` still contradict the code); D5(d) rows are folded into other rows.
- **D6 — not met.** Not built; no changes.
- **D7 — partially met, not fully met.** `BuildReadSetTest` and `EnrolmentCodecTest`; order `none`; green at `e4be94f04`/`9383b6123`. Open: D7(b) failure-envelope caller/row, D7(c) replacement tests and D7(e) constructor/refusalBlock/WorkerState removals; the read-set test names an engine-socket absence it does not assert.
- **D8 — partially met, not fully met.** `BuildEgressTest`, `WorkerEgressProxyTest`, `EgressJobTest`, `EnrolmentCodecTest`, `ProjectEnrolmentBuilderContractTest`; order `none`; green at `9383b6123`; `ConfigFileKindPinTest` green at `80dfce4c6`. Open: D8(a) `BuildEgress`/`WorkerEgressProxy` bound tests, D8(b)/(c)/(d) tests, D8(e) pre-1.0 removals, D8(f) ADR `core-store/072`/`JAVA_HOME` limitation.

Per-head CI evidence (full `verify` on the pushed head): `a9304463b` failed Sonar; `b5ec0331a` failed the stale `WorkerParametersTest`; `2c5ac5f08` failed `CatchAuditAdrTest`; `f825dc2bc` failed Sonar with 9 open issues; `705d96b21` green (build 25/27, integration tests, SonarCloud); `d99f78609` green CI with 1 new Sonar S1192; `943bfb3f6` green CI and Sonar gate OK; `bf09585e3` (merge of `origin/main`) green CI, integration tests and SonarCloud, then merged as `4a85c8ef1`.

### 2. Personas and skills

- Production code / tests: `persona-implementer` (D1, D2, D3, D4, D6, D7, D8) and `persona-module-tester`; D5: `persona-documenter`; self-review and review triage: `persona-code-reviewer`; security surface: `persona-security-expert` judgement applied to URL, confinement and log scrub work.
- Declared skills read: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `java-security`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-logging`, `cui-http`, `cui-testing`, `cui-http-testing`, `pm-documents:ref-asciidoc`, `ref-documentation`.
- Surface drift: no extra domain skill added. One changed file outside the spec's Expected Surface: `pm-core/src/test/java/de/planmarshall/core/profile/WorkerParametersTest.java` — stale expectation after the pm-api SNAPSHOT shipped claude's `ack_deadline_seconds=15` per `doc/specification/harness-profiles/01-profile-schema.adoc:226`.

### 3. Hypotheses

- HYPOTHESIS (wrapper over `pm-exec` keeps the contract without a launcher option): **confirmed for the wrapper contract** — built in `SubprocessJobRunner` (`speechWrapper`/`speechStderrFile`) and `SpeechLogs`; the no-network refusal remains the launcher's, so `local` is refused `local_transcription_unavailable` in `SpeechTranscription.transcribeLocal`.

### 4. Findings

- **CodeRabbit review at `80dfce4c6`**: 18 inline threads. 3 addressed in `a9304463b` (assertion messages and lambda shape); 15 fixed in `b5ec0331a` (table row, README link, PROJECT host rules, JobRecord bound, ADR 036 qualification, finding message escaping, conflict default, atomic bounded sets, staged-file cleanup, audit-failure refusal path, bounded scrub/sweep, StartupSequence lock release, EasyMock doubles, assertion message). Every thread replied to and resolved.
- **Sonar (21 issues at `a9304463b`, 9 at `f825dc2bc`, 1 at `d99f78609`)**: all fixed in `b5ec0331a`, `705d96b21` and `943bfb3f6`; final Sonar read on merge head `bf09585e3`: `count_status=confirmed`, 0 issues, 0 hotspots, gate `OK` (83.0% new-code coverage, 0.0% duplication).
- **Self-review round 1 (sub-agent, read-only)**: blocker fixed in `d99f78609` — speech wrapper stderr was written into the read-only job `cwd/`; now written to the writable system temp file via `SpeechLogs.stderrFile`, cleaned by scrub/sweep. Also fixed: `@Nullable Sample.detail`, probe cancel awaits settlement, `JobRecord.MAX_EGRESS_HOSTS` reuse, corrected `PM-WATCH-CLI-32` Guard text. Still open as reported above: doc contradictions (D5), missing tests/removals (D1-D8) and evidence orders `none`; hence `self-review:budget-exhausted` and `deliverables_done=0`.
- **CI failures**: `b5ec0331a` pm-core `WorkerParametersTest.claude` fixed in `2c5ac5f08`; `2c5ac5f08` `CatchAuditAdrTest` line drift fixed in `f825dc2bc` and again after later edits in `d99f78609`; all later runs green.
- **Sourcery (optional)**: triggered, quota-refused (`10,000` lines used), no review; no gate impact.

### 5. Reviewers

- **coderabbit (required)**: reviewed at `80dfce4c6`; qualifying review on record; `review_complete_after_handling=true`; 18 threads, all resolved (15 replied to in `b5ec0331a`, 3 addressed in `a9304463b`); no re-trigger needed for later heads under the reviewer's done marker. | Findings: every thread handled as above. | Head reviewed: `80dfce4c6`; merge head `bf09585e3`; review-gate on merge head: `merge_allowed=true`, `all_handled`, 0 unresolved threads, 0 body findings.
- **sourcery (optional)**: triggered once at setup, refused quota; no review. | No trigger waits.

### 6. Operator questions

None asked. No free-text operator messages in this run.

### 7. Rule check

- `guard: none on this harness (unenforced)` (resolve `guard: none`).
- Rule compliance: runbook-lane workflow, one-command shell calls, executor-only scripts/builds/CI, worktree-only edits, single inbox message; no sub-agent restarts or killed agents; one self-review sub-agent dispatched and completed.
- Spec read: `spec_source=ledger_worktree`, no `spec_differ` marker.
- `executor-skew`: `match` (executor `0.1.2304` = lane `0.1.2304`).
- No operator question or rule bend was needed.
- Known environment-dependent test failure: local `verify -Ppre-commit` exposed 2 pre-existing `AsciidocLinkCheckerTest` failures on `pm-core`; CI `verify` is green on the merge head.

### 8. Build server

- Setup preflight: `build_server: down` (`unreachable`); resolve same (`down`, `unreachable`).
- Resumed-session local builds: 20 builds, all `in_process_fallback` (`requested=auto`, `resolved=in_process`, `reason=unreachable`); 0 `daemon_longpoll`; no killed jobs. Fallbacks: none beyond the per-build degraded resolution (`reason=unreachable`), repeated for each build.
- CI builds used the project's normal matrix; both `build (25)` and `build (27)` green on `bf09585e3`; integration tests green; final merge-queue run `50636706663` success.
- No `runtime_stamp_reason`; `plugin_version=unknown`.

### 9. Residue

- Deliverables 1–4 are implemented in the main but carry order-`none` evidence and some unbuilt/missing-test Done-when items; D5, D7 and D8 are partial; D6 is not built. The PR body and this report name them as not met.
- Open documentation contradictions (D5(b)/(c)): ADR `runtime-job/030`, `pm-runtime/doc/developer/runtime-config.adoc`, ADR `runtime-config/011`, `job-runtime/01` and `02` speech cwd/wrapper wording.
- D5(e)/D8(e) pre-1.0 constructor and provenance-default removals, D7(b)/(c), D8(a) bound tests and D8(b)/(c)/(d) tests remain open.
- Surface delta: `WorkerParametersTest.java` updated to the pm-api SNAPSHOT's 15 s claude acknowledgement deadline.
- Optional `sourcery` reviewer quota-refused; no review obtained (not required).
