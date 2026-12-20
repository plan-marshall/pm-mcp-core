envelope_version=1
sender_type=plan
sender_id=rb-cl-95-transcribe-completion
epic=pm-mcp-core-closure
kind=landing
created=2026-12-20T11:03:05Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-95-transcribe-completion
epic=pm-mcp-core-closure
pr=#1117
merge_state=open
cleanup_owed=false
deliverables_total=8
deliverables_done=0
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:failed,self-review:budget-exhausted,pr:done,reviews:blocked,merge:open
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

guard: none on this harness (unenforced)

Standing rules: s5 (2026-12-17), rule ids R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20.
Skills read: java-core, java-null-safety, java-lombok, java-security, junit-core, cui-logging, cui-http, cui-testing, cui-http-testing.

# PLAN-CL-95 landing — open, not merged

PR #1117 is open at head `a9304463b` (CI rerun pending). This run made substantial code and document changes but did **not** meet the deliverables as written and did not merge. The honest state follows.

## 1. Deliverables

All Done-when orders are `none` (no failing-before-fix output was captured); every clause that requires a failing run at a base sha is therefore **not met as written**, and every deliverable is not fully met. The PR body's **Test evidence** section carries the same orders.

- **D1 (not fully met):** byte-on-stdin fix, wrapper with private recording file, sidecar stderr, byte-safe scrub, startup sweep, closed failure reason, `forSpeech` job-id removal and `local_transcription_unavailable` refusal were implemented and targeted tests passed (`SpeechTranscriptionTest`, `SpeechJobTest`, `JobEnvironmentComposerTest`, `BuildOutputParserTest`, `PmExecLauncherTest` at `e9a9badd5`), but order `none` is recorded and the fixed-sample stdout evidence is not shown in the test suite at the CI head. The network refusal is correctly not claimed (launcher's).
- **D2 (not fully met):** `ProviderUrl` parse-by-parts, 10 s connect / 60 s total bound, response cap, redacted `toString`, binding-aware consent and tests passed at `92cd872de`, order `none`.
- **D3 (not fully met):** `SpeechModelCheck` real WAV probe seam and budget test, symlink refusal, `MachineConfigurationStore` transcribe snapshot/write and project narrowing method, local model requirement, consent refusal passed at `149c75534`, order `none`. No production caller beyond the store's project narrowing method was established.
- **D4 (not fully met):** quoted/relative `IdentityAgent` parsing, producer seam `SshAgentEnrolment`, FIDO guard tests, raw provider preservation on unrelated writes, escaped pointer and finding messages passed at `935179bf6`, order `none`. `PM-WATCH-CLI-32` is restored.
- **D5 (not met):** docs/registers/ADRs updated in `e4be94f04`, but (e) the second `ProjectEnrolment` constructor was not removed and parts of (b)/(c) remain partial.
- **D6 (not met):** PLAN-CL-02 rows, drift pin and surrogate-bound work were not built.
- **D7 (not met):** (a) build listed read set test, ADR 036 and register rows; (f) ADR core-store/133; (d) egress-host grammar hardened. (b), (c) tests-that-cannot-fail and remaining (d) coverage were not built.
- **D8 (not met):** (a) 64-host bound in schema/code/BuildEgress/WorkerEgressProxy and shaped audit destination, (b) proxy URL validation and flags before `--`, (c) record mode requires unenrolled entry scope, (d) non-CONNECT refusal audited and sink failure contained. (e) constructor/refusalBlock/null-default removal and (f) `JAVA_HOME` grant limitation were not built.

## 2. Personas and skills

- Persona: `implementer` applied for D1-D4, D7, D8; `documenter` for D5/D6 (documenter skill content was not separately loaded beyond the nine core skills above).
- Domain skills: D1-D4/D7/D8 named `pm-dev-java`/`pm-dev-java-cui` skills were read as listed; `pm-documents` skills were not loaded. `skills: none named` does not apply; all deliverables named skills.

## 3. Hypotheses

- H1 (wrapper over pm-exec keeps the contract without a launcher option): **refuted for the real `whisper.cpp` CLI** (no model path is carried by `LocalModel`; the wrapper passes the fixed `-f` recording argument and the stand-in tests pass), **confirmed for the scripted stand-in** path (`SubprocessJobRunner.startSpeech`).
- OBSERVED claims about the old code were confirmed at the worktree's start; no re-grounding leaf was rerun.

## 4. Findings

- Self-review: not performed as a separate sub-agent round; the run was stopped by context/effort budget while handling CI and review feedback.
- CI at `80dfce4c6`: `build (27)` failed on `CatchAuditAdrTest` (ADR 035 line drift caused by added lines in `SubprocessJobRunner`), `AssertionMessageScanTest` (7 messages), `GeneratedBuilderContractTest` (`ProviderCall` byte[] equality) and `HandWrittenDoubleScanTest` (two typed lambdas). All four were fixed in `a9304463b` and the targeted scan tests passed locally (`CatchAuditAdrTest`, `AssertionMessageScanTest`, `GeneratedBuilderContractTest`, `HandWrittenDoubleScanTest`, plus the edited speech/config tests); CI has not yet confirmed the new head.
- CodeRabbit review at `80dfce4c6` has 18 unresolved inline threads (24 unresolved comments total). They were not handled. Highlights: missing `JobRecord` count bound beyond schema, `198.51.101.1` over-broad exclusion, startup sweep reading full log and unchecked record errors, cleanup of staged speech files on failed `startSpeech`, `BuildEgress`/`WorkerEgressProxy` compound bound race, empty-host after trailing dot, findings message newline, transcribe conflict path null default, and stale/incorrect ADR wording. Sourcery refused on monthly quota.
- Quality gate `verify -Ppre-commit` locally at `80dfce4c6` failed in `pm-core` with `AsciidocLinkCheckerTest` hardening assertions (2 environment-dependent long-name message failures, not reproduced from this diff) after `ConfigFileKindPinTest` was fixed. CI's pm-core shard was cancelled when the pm-runtime shard failed.

## 5. Reviewers

- CodeRabbit (required, quota-limited, `review_complete_after_handling: true`): reviewed at `80dfce4c6`; marker-bearing summary comment covers `80dfce4c6`; 18 inline threads unresolved, findings not all handled.
- Sourcery (optional): refused — monthly free quota exhausted (10,000 lines; next allowance 2027-01-01).
- Current head `a9304463b` has no CodeRabbit review yet; no re-trigger was posted after the push because the run stopped in the review-handling step.

## 6. Operator questions

None asked in this run (no question-tool call). No free-text operator message was received.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`.
- `spec_source`: `ledger_worktree`; no `spec_differ` marker reported.
- `executor-skew`: `match` (executor `0.1.2304`, lane `0.1.2304`).
- Self-reported rule deviations: shell read operations used `grep`, `ls`, `sed`, `tail`, `sha256sum`, `head` and multi-command lines in exploratory steps instead of file tools; one temporary edit added concatenation to an assertion message (fixed); no guard refusals exist because the harness has no guard. Builds ran in-process through the executor (`in_process_fallback`, daemon unreachable at setup).

## 8. Build server

- Setup preflight: `down` (`reason: unreachable`), project registered.
- Builds: all `in_process_fallback` (`requested=auto, resolved=in_process, reason=unreachable`): test-compile and targeted tests in `pm-runtime`/`pm-core`, one local `verify -Ppre-commit` quality gate (failed in pm-core on 3 test failures: `ConfigFileKindPinTest` fixed in `80dfce4c6`, two `AsciidocLinkCheckerTest` hardening failures environment-dependent).
- Killed jobs: none in the local run. No `runtime_stamp_reason` returned by resolve (plugin version reported `unknown`).

## 9. Residue

PR #1117 open with unresolved CodeRabbit threads, CI rerun pending for head `a9304463b`, Sonar not read (no green CI head), quality gate not green locally on the two environment-dependent `AsciidocLinkCheckerTest` assertions, and the unfinished D5/D6/D7/D8 items above. No merge was attempted. Base worktree not created (`cleanup_owed=false`).
