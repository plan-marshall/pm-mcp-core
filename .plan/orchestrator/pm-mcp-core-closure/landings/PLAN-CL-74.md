# PLAN-CL-74 landing — transcribe

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1032

PR #1032, merge commit `f63dc7576` (squash through the merge queue). Lane plan id: `rb-cl-74-transcribe`. Seven deliverables; the lane reports `deliverables_done=3` (D2, D4, D7 met) and D1, D3, D5 and D6 "not met as written". The
merged result is a **library with no entry point**: the local speech path cannot work as built and the documents and the package row say it can.

Review gate re-read: 0 unresolved threads, but `review_body_findings_handled` is **0 of 1** and `merge_allowed` is `false` with `reason: body_findings_undisposed` (`coderabbit unclassified-1`); the landing says 1 of 1 handled. The lane's
disposition comments (by the lane's account, issue comments of 09:26 to 09:49Z) precede the merge (squash commit 09:50:36Z), so this is not a post-merge change; it is **not reproduced**: the gate now does not recognise
the disposition the lane says it posted. Recorded as an unexplained difference, not as a false claim. Sonar: the lane says 0 open at `f93183b52` and gate OK (new coverage 80.8%); the read is `undecidable` (merged PR) with
`analysis_revision` `f93183b52`, the lane's revision: **not re-verified**. The message was `complete: false` (`total_tokens`, `plugin_version`), the R09 recurrence; every build ran `in_process_fallback` (daemon unreachable).

Analysis: one read-only level-3 leaf over the merge (no build; 27 findings, 4 blockers, 7 majors), verifying every item of the lane's own residue list at file:line, then the orchestrator re-read the merge facts (review gate,
merge time, surface). The leaf's file:line claims on the speech classes are the leaf's reads; the orchestrator re-read the review and queue figures and the surface only, and labels the rest as leaf-verified.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 role value, consents, methods | **shipped-partial** | `ConsentKind` (three kinds), `Consent.ProviderBinding`, codec, schema rule, `TranscribeConfiguration`, `TranscribeMethods` widening refusal exist and are tested; the machine store has no `transcribe` member and no write verb, and `TranscribeMethods.chosen` has no production caller (leaf 17); the plan text and the spec disagree on a withdrawn `scan_speech_model` (leaf 13) |
| D2 job kind `speech` | shipped-as-specified, sizes missing | `JobId` `s`, schema, `requireSpeech`, `SpeechBudget` (`speech:transcribe`, 60 s), `SpeechJobTest.overBudgetTimesOut` can fail; the job record holds no sizes although the spec names them |
| D3 local model | **shipped-partial; unusable** | bounds and the factor arithmetic are built; no wrapper, no network enforcement, check is arithmetic not a probe, binary WAV corrupted, stderr merged (below) |
| D4 provider call | shipped-as-specified, with gaps | `SpeechProviderClient` on the closed list, MockWebServer tests real; the URL test is a prefix test, `toString` prints the token, no body cap |
| D5 ssh agent socket | **shipped-partial** | codec, `ProjectEnrolment.ssh_agent_socket`, `SshAgentResolver` parsing, `addAgentSockets` preference exist; **no producer**, no guard, and `PM-WATCH-CLI-32` deleted anyway |
| D6 unknown provider key | **shipped-modified, defective** | finding plus skip built; an unrelated machine write deletes the skipped key; the test cannot fail for it; the R07 question was not asked |
| D7 spec sentence | shipped-as-specified | `unknown_catalogue_record`, `checkIntegrations`, `cli` rule; anchors exist (leaf, checked) |

Surface delta: 70 realized paths, 51 declared, 35 undeclared (new speech classes and tests, ADRs `core-config/014`, `runtime-config/011`, `runtime-job/030`, the specification pages, and five files of pre-commit whitespace rewrites in `pm-core`
`architecture` and `discovery` that the lane admits and the leaf read as no behaviour change), 16 declared and untouched.

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 70 files, seven deliverables.
- **Verdict:** layer 1 findings (spec contradictions, 2 minors); layer 2 findings (4 majors, minors); layer 3 findings (4 blockers, 3 majors, minors); security reads below.

### Layer 1 — Specified

The specification names no mechanism for a speech job without network (`job-runtime/02:45`: Landlock does not restrict address families; `:150`: each kind keeps the network its operation needs), so the Done-when "an outbound
connection from a speech job refused" has nothing to rest on (finding 2). It names the budget key as `speech` in two places and `speech:transcribe` in two others, and never defines the machine `transcribe` member's fields (finding 20).
The plan text "out of use once withdrawn" contradicts the spec's "a withdrawn `scan_speech_model` leaves a checked local model in use" (finding 13).

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| the check is a caller-supplied millisecond figure; no class of `src/main` calls `SpeechModelCheck`, `SpeechTranscription`, `SpeechProviderClient` or `SshAgentResolver`; `fixedSample()` is ASCII text, not a WAV (`SpeechModelCheck.java:162, :190`) | checked, refutes (leaf) |
| no `transcribe` in `MachineConfigurationStore.Snapshot`; `TranscribeMethods.chosen` has no production caller | checked, refutes (leaf) |
| `SshAgentResolver` has no caller, so `ssh_agent_socket` is never recorded; `PM-WATCH-CLI-32` deleted with its guard unbuilt; the `transcribe` row of `doc/plans/README.adoc` flipped to `done` | checked, refutes (leaf) |
| `MachineConfigurationProviderFindingsTest:84-100` replaces `providers` outright, so it passes with or without the skip logic | checked, test cannot fail (leaf) |
| `forSpeech` and the SPEECH branch of `BuildOutputParser` are tested only through injected lambdas | checked (leaf) |
| the documents state a wrapper, no network, a probe check and "neither logged, audited nor stored" (`runtime-job.adoc:666`, ADR `runtime-job/030:16,:25`, owed-outside row) | checked, refutes (leaf) — the lane named two of these |
| the review body finding is undisposed at the gate | classified above |

### Layer 3 — Correct

| Defect | File:line (leaf, merged tree) | Effect | Severity |
|--------|------------------------------|--------|----------|
| no wrapper: `SpeechStart` built with `List.of()` | `SpeechTranscription.java:130` | the program runs bare with no arguments; a real `whisper.cpp` cannot transcribe | blocker |
| no network enforcement | `JobConfinementComposer.java:673`; `JobConfinement.java:136-149` | only an empty pathname-socket list; TCP unrestricted; the test asserts a list that is empty by construction | blocker |
| the model check is arithmetic | `SpeechModelCheck.java:162` | no sample is run; the whole local path has no entry point | blocker |
| WAV as a `String` | `SpeechTranscription.java:131`; `PmExecLauncher.java:193` | every byte of 0x80 or above becomes U+FFFD: every real 16-bit PCM recording is corrupted; the tests use ASCII | blocker |
| stderr merged into the transcript | `PmExecLauncher.java:216`; `BuildOutputParser.java:143-146` | log lines become the text; an exit-zero stderr-only run counts as success | major |
| the scrub gaps | `SpeechTranscription.java:165-172` | a non-UTF-8 byte or no newline leaves the transcript in the job log (mode 0600) from process end until settlement; a crash leaves it; no crash sweep | major |
| a symlinked `whisper.cpp` | `SpeechModelCheck.java:123,:144` against `SubprocessJobRunner.java:1112` | recorded as checked, then refused for ever as `executable_digest_mismatch` | major |
| `ssh -G` producer unwired | `SshAgentResolver.java:33` | `ssh_agent_socket` never recorded; the hazard of the deleted watch is unchanged | major |
| D6 deletes provider keys on any unrelated write | `MachineConfigurationCodec.java:715` | a switched-off or tampered provider's key, `available` and `verification` data are dropped without an operator act | major |
| `PM_MCP_JOB_ID` in a speech job's environment | `JobEnvironmentComposer.java:268` | the spec lists it for `llm` only | major |
| the provider URL is a prefix test; `ProviderCall.toString()` prints the bearer token; no body cap; `URI.create` outside the try | `SpeechProviderClient.java:89,:68,:167,:187` | defence-in-depth gaps; the production path is stricter (`TranscribeConfiguration:49`) | minor |
| failure detail carries the program's output | `SpeechTranscription.java:177` | a partial transcript can leave in the answer | minor |

Security as asked: audio and transcript do not reach the job record, the audit or a `LogRecord` (the speech classes hold no logger); the plaintext transcript is in the job log until the best-effort scrub; the bearer token reaches nothing
today but prints through `toString`. Not shown by reading: a real `pm-exec` or `whisper.cpp` run, whether the launcher fails the launch when confinement is `unavailable`, what else reads the job log in the scrub window.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| Optional for absence, never a `@Nullable` return | deviates (minor) | `SpeechModelCheck.java:180`, `SshAgentResolver.java:60,:151,:155` |
| pre-1.0: no compatibility shim | deviates (minor) | a second public 15-argument `ProjectEnrolment` constructor |
| test data from generators; literals only where contract | partially deviates | literal transcripts in `SpeechTranscriptionTest`, `SpeechJobTest` |
| documents match the code (R06, R11) and "no claim outruns the evidence" | **deviates** | the documents and the `done` row above |
| `@Builder`, `@UtilityClass`, `package-info`, no new logger, no pom change | conforms (leaf) | |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The provider timeout and body-cap notes, the `SpeechBudget` static override seam, the literal test transcripts, the whitespace rewrites of five `pm-core` files, the two `@Nullable` returns and the 18 body-comment residues the lane lists
(provider-binding URL regex, `ConsentGate` binding awareness, rollback compatibility of the format-1 additions) stay in this record; all items in the table above that are marked blocker or major are placed.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. `self-review: budget-exhausted` with open residue (the lane's own self-review found blockers B1 to B4 and the lane merged without fixing them). The lane admits two rule breaks
(`git checkout --` of tracked test files; a chained `&&` call). CI failed once on 24 Sonar issues and was fixed. The merge queue passed.

## Routing and Merge Behavior

`review-gate`: see above (0 threads; 0 of 1 body findings handled; `merge_allowed` false after the merge). CodeRabbit required, quota-limited, five inline threads fixed or answered and resolved; Sourcery refused (size).
`pr_state: merged`, `merge_commit_sha: f63dc7576…`.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1032`; `landing` `landings/PLAN-CL-74.md`; `plan_marshall_plan_id` `rb-cl-74-transcribe`
- [x] the blockers and majors placed in the new staged plan PLAN-CL-95 (5 deliverables), on the operator's answer "Create PLAN-CL-95" of 2026-12-17
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-95 (`transcribe completion`) carries every blocker and major in five deliverables; its two design questions (what a withdrawn `scan_speech_model` leaves; whether the local method may run before the launcher can refuse the network)
are in the anchor's OPERATOR DECISIONS block. The `transcribe` row of `doc/plans/README.adoc` reads `done` on `main` until PLAN-CL-95 lands (its deliverable 5 puts it back to open). Owed outside: the launcher's network option
(`pm-mcp-clients`), `POST /api/v1/transcriptions` and the daemon's `Permissions-Policy` (`plan-marshall-mcp`), the real `pm-exec` and `whisper.cpp` runs.
