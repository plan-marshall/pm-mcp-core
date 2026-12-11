# PLAN-CL-74: The speech role `transcribe`: its values and consents, the `speech` job, the local model and the provider

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: transcribe

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-74-transcribe.md` and is queued as one row file, `queue/PLAN-CL-74.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-config.adoc`, `pm-runtime/doc/developer/runtime-config.adoc`, `runtime-job.adoc`, `runtime-guard.adoc`; ADR directories `pm-core/doc/adr/core-config/`, `pm-runtime/doc/adr/runtime-config/`, `pm-runtime/doc/adr/runtime-job/`; the next free number per directory at outline time (R11).
- R12 log message holders: `RuntimeLogMessages` and `CoreLogMessages`, only where a deliverable needs a log record (nothing of a recording or its text is ever logged).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `java-security`, `cui-logging`, `cui-http`, `junit-core`, `cui-testing`, `cui-http-testing`; say in the first progress note which you read.

## Objective

The operator dictates in the web app; what reaches the runtime is turned into text by a local `whisper.cpp` program run as a confined `speech` job without network, or by a speech provider called through the runtime's outbound client, and nothing of the recording or the text is kept. Only the project's narrowing of the allowed methods exists at `820d9a5c`. This plan builds the role's machine value and the three consent kinds, the job kind `speech` with its fixed budget, the local model's search, check and transcription within the bounds, and the provider's call on the closed outbound list, so that a method is allowed only after its consent and goes out of use when the consent is withdrawn.

## Provenance

- Package `transcribe` T1 (the role's values: machine value, off by default, the project's narrowing) and T2 (the consent kinds `scan_speech_model`, `transcribe_browser`, `transcribe_provider`): deliverable 1.
- Package T4, the identifiers and record half (the job kind `speech`, `job_id` prefix `s`, budget key `speech`, the job-record schema and codecs): deliverable 2.
- Package T3 (the roles step: `roles.speech`, `roles.speech-consent`, `roles.speech-check`, `roles.speech-write`) and T4, the local half (the program's search and check, the transcription as a `speech` job without network): deliverable 3. The consent and write states are unit text, owed outside; the check and the transcription are built here.
- Package T4, the provider half (the one protocol on the closed list of outbound calls): deliverable 4.
- Documentation (developer guides, ADRs, the guard's allow-list and the closed-list sentence, Traceability, package closing): folded into deliverables 1 to 4 (R06).
- Left out by the package and owed outside: `POST /api/v1/transcriptions` with its error codes and the `Permissions-Policy` of the daemon (`plan-marshall-mcp`); the microphone, the browser's recognition and the per-browser choice (`pm-mcp-clients`).

## Deliverables

1. **The role's machine value, the three consent kinds and the allowed methods (tests first, R10).** (a) Verify first, at the head of `main`: read `TranscribeMethods`, `ConsentKind`, `ConsentCodec`, `consents.schema.json`, `MachineConfigurationCodec`, `machine-config.schema.json`, the project `local-config.schema.json` member `transcribe`, and the specifications "Speech Transcription (`transcribe`)" and "Consent Before Acting"; say in the progress note which member a project narrowing is compared with today. (b) There is no gap to correct between `ConsentKind` (fourteen kinds) and the `kind` enum of `consents.schema.json` (twelve): the two kinds the enum leaves out, `verify_harness_profile` and `auto_run`, are `Remembered.NEVER`, the schema says they are never stored (`consents.schema.json:19`), and `ConsentSchemaParityTest.kinds()` already asserts that the enum equals the rememberable kinds (Operator (2026-12-11, grilling pass 3, I1), which revises H27). This deliverable adds only its three new kinds, each `Remembered.MACHINE`: first to `ConsentKind`, so the existing `ConsentSchemaParityTest.kinds()` fails while the schema lacks them (tests first, R10), then to the schema's `kind` enum. Then `machine-config.json` carries `transcribe`: the allowed methods (none by default, off), the local model with the path and digest of its command and the real-time factor its check measured, and the provider with its base URL, model id and credential key; `ConsentKind` and the consents schema gain `scan_speech_model`, `transcribe_browser` and `transcribe_provider` (`Remembered.MACHINE`, remembered for the machine; a consent of `transcribe_provider` covers the provider it was given for, its id and base URL, and another provider asks again: the consent entry carries that binding as a new member of `consents.schema.json` (required for `transcribe_provider`, absent for every other kind, in the schema's `allOf` pattern; exact name at the outline), read and written by `ConsentCodec` and pinned by the parity test, grilling pass 4, A-16); a method is allowed only after its consent and out of use once the consent is withdrawn; a project narrows the machine's methods and a widening is refused (`TranscribeMethods`, already built, is wired to the machine value). Done when: the existing `ConsentSchemaParityTest.kinds()` (the enum equals the rememberable kinds) fails once the three new `MACHINE` kinds are in `ConsentKind` and the schema lacks them (a failing run id), and passes once the schema's enum carries them; `verify_harness_profile` and `auto_run` stay out of the enum; each member round-trips through its codec and its schema-parity test, off is the default, a method is allowed only with its consent and not after withdrawal, a `transcribe_provider` consent given for provider A allows A and not provider B (another id or base URL asks again), the binding member round-trips through `ConsentCodec` and is refused on any other kind, and a project widening is refused, each shown by a test that fails at `820d9a5c` (no machine member and no consent kind exist; `TranscribeMethods` has no machine value to narrow) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The job kind `speech` (tests first, R10).** (a) Verify first: read `JobRecord`, `JobRecordCodec`, `job-record.schema.json` (the `kind` enum), `JobBudget`, the identifier registry (`^[bcglpsv]-[0-9a-f]{16}$`, `s` speech) and the budget specification "speech jobs". (b) A job of kind `speech` runs in the machine scope with no project store; its `job_id` takes the prefix `s`: `JobId.FORM` (`JobId.java:44`, `[bcglpv]`, and its Javadoc and refusal text at `:23`, `:107`) and the `job_id` pattern of `job-record.schema.json` (`:10`) gain `s` (grilling pass 4, A-15); its budget key is the one key `speech`, fixed to the transcription timeout of 60 s, never learned or escalated, and a job over it ends `timed_out` and is never retried; the record holds outcome, duration and sizes, never the audio or the text; the record's schema, record type and codec accept the kind together. Done when: an `s-` job id parses through `JobId` and validates against the record schema's `job_id` pattern; a `speech` record round-trips and the schema-parity test reads it, a `speech` budget is fixed and not learned, and an over-budget job ends `timed_out`, each shown by a test that fails at `820d9a5c` (the `kind` enum lists `build`, `ci`, `git`, `project_script`, `llm`, `probe`) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The local model: its search, its check and its transcription (tests first, R10).** (a) Verify first: read `ProcessExecutables`, `SubprocessProbes`, `ProbeBudget`, `JobConfinementComposer.forProbe` and the specification "Probe Jobs" and "Transcription Bounds"; say how a harness's version probe is composed today. (b) With the consent `scan_speech_model` the runtime looks for the `whisper.cpp` program on the login `PATH` (no other local speech program is looked for), and runs its check as a probe: a fixed sample transcribed, recording the program's path and digest and its real-time factor (the time the sample took divided by its length); the longest recording in time is the transcription timeout divided by the factor and at most the longest recording allowed, recorded where the sample took longer than half its length, and none recorded for a fast one. A transcription runs as a `speech` job through `pm-exec`, the program behind a small wrapper, with the confinement of a job and no network; its command is verified against the path and digest the check recorded; the recording reaches it on standard input as 16 kHz mono WAV and the text is read from standard output and kept nowhere. A recording over 120 s or 8 MB is refused `invalid_arguments` for each method; a failed local model is answered with its reason; the program found and not found are both answered. Done when: the found and not-found cases, the factor and the longest recording in time for a slow and a fast sample, each bound's refusal, an outbound connection from a `speech` job refused, a failure with its reason, and "nothing in a log, the audit or a store" (a log and a store scan after a transcription finds neither audio nor text) are shown by tests that fail at `820d9a5c` with failing run ids.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The provider's call on the closed outbound list (tests first, R10).** (a) Verify first: read `OutboundCallsArchTest` and `runtime-guard.adoc` (the allow-list of destination classes and the exemption map) and one existing destination class of `pm-runtime` that uses `cui-http`. (b) A provider is called through the runtime's outbound client (`cui-http`) with its credential by the one protocol of a speech provider: a `POST` of `multipart/form-data` to its base URL's `/v1/audio/transcriptions` with the fields `file` (the WAV recording), `model` and `response_format` `json`, answered with `{"text": …}`, within the 60 s bound; with `transcribe_provider` off the attempt opens no connection at all; a failure is answered with its reason; neither the recording nor the text is logged, audited or stored. The destination class is added to the guard's allow-list and the closed list's sentence of the specification already names the call, in the same pull request. (c) Closing (grilling pass 4, A-17): once deliverables 1 to 4 are built, the package's tails (the route `POST /api/v1/transcriptions`, its error codes and the daemon's `Permissions-Policy`, and the `roles.speech*` unit text, `plan-marshall-mcp`; the microphone, the browser's recognition, the per-browser choice and the launcher's behaviour for a `speech` job, `pm-mcp-clients`; the run on a real `whisper.cpp`, an operator host) are written by this plan into the register `doc/plans/owed-outside.adoc` (created by PLAN-CL-01), each with its recipient; then the row `transcribe` is flipped to `done` without a link in `doc/plans/README.adoc` and `doc/plans/transcribe.adoc` is deleted. Done when: against `@EnableMockWebServer` the request carries the three fields, the text is answered, a failing provider is answered with its reason, and with the consent off the server sees no request, each shown by a test that fails at `820d9a5c` with a failing run id; `OutboundCallsArchTest` stays green with the new class on its list; every tail is a register line with its recipient, the row reads `done` without a link and the package file is gone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- **No claim that outruns the evidence:** the local model is proven against a scripted stand-in program, never a real `whisper.cpp`; a run on a real program is owed on an operator host and listed so.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the route `POST /api/v1/transcriptions`, its error codes and `Permissions-Policy`; the microphone and the browser's recognition; the roles-step states as unit text; any transcription of a recording kept for later; the shipping of a speech program or model (the product ships neither).
- **Owed outside (recipients):** the route, its error codes and the daemon's `Permissions-Policy` to `plan-marshall-mcp`; the `roles.speech*` unit text (consent, check, write states) to `plan-marshall-mcp`; the microphone, the browser's recognition and the per-browser choice to `pm-mcp-clients`; the launcher's behaviour for a `speech` job under `pm-exec` is `pm-mcp-clients`' (the runtime composes the vector); the run on a real `whisper.cpp` (an operator host). This plan writes each into `doc/plans/owed-outside.adoc` (deliverable 4 (c)).
- **Operator decisions still owed (R07):** none; the provider protocol and the bounds are settled by the specification.
- Operator (2026-12-11, grilling pass 3, I1): there is no gap between `ConsentKind` (14) and the schema enum (12): `consents.schema.json:19` says `verify_harness_profile` and `auto_run` are never stored, and `ConsentSchemaParityTest.kinds()` already asserts enum == rememberable kinds. Deliverable 1 adds only the three new `MACHINE` kinds; the existing parity test fails until the schema has them (tests first).
- Orchestrator (2026-12-11, grilling pass 4, A-14, ~95 %): the former constraint line of H27 (correct a gap between `ConsentKind` and the schema enum) is deleted; I1 superseded it, and deliverable 1 adds only the three new kinds.
- Orchestrator (2026-12-11, grilling pass 4, A-15, ~90 %): deliverable 2 adds `s` to `JobId.FORM` and to the `job_id` pattern of `job-record.schema.json`, and its Done-when shows an `s-` id parsing and validating; `JobConfinementComposer` is a HYPOTHESIS surface of deliverable 3.
- Orchestrator (2026-12-11, grilling pass 4, A-16, ~80 %): deliverable 1 adds the provider binding of a `transcribe_provider` consent as a member of `consents.schema.json`, with `ConsentCodec` and the parity test; its Done-when shows a consent for provider A that does not cover provider B.
- Orchestrator (2026-12-11, grilling pass 4, A-17, ~75 %): deliverable 4 writes the package's tails into `doc/plans/owed-outside.adoc`, flips the row `transcribe` to `done` without a link and deletes the package file; this plan therefore builds on PLAN-CL-01, as PLAN-CL-70 to PLAN-CL-73 do, and R01 joins its rules.
- **ADR rule (R11):** one ADR per design decision (the wrapper contract of the `speech` job; the allowed-method rule); the next free number per directory at outline time, never assumed.
- A recording lives in memory only for its transcription and is gone with its answer, whether it succeeded or failed; the text is the operator's own text, never marked untrusted, and is kept nowhere.
- The provider's call is the one new destination class and uses `cui-http` (R03); no other class opens a connection; `OutboundCallsArchTest` and its exemption map are updated by name in this plan's pull request, never weakened.
- Format versions stay 1 (R13): the consent file, the machine configuration and the job record change in place.
- Quality must not fall. No new hand-written double (EasyMock; HTTP through `@EnableMockWebServer`); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `TranscribeMethods` (the project's narrowing: a non-empty, duplicate-free subset of the machine's methods, `INVALID_ARGUMENTS` for a widening) and the project value `transcribe` in `local-config.schema.json:37` exist (`pm-core/src/main/java/de/planmarshall/core/config/TranscribeMethods.java`).
- OBSERVED: `machine-config.schema.json` and `consents.schema.json` mention neither `transcribe` nor `speech`; `ConsentKind` lists fourteen kinds from `SCAN_HARNESSES` to `CHECK_UPDATES` (`ConsentKind.java:30-60`) and none of the three; the consents schema's `kind` enum lists twelve (`consents.schema.json:19`): it lacks `verify_harness_profile` and `auto_run`, the two `Remembered.NEVER` kinds, and its description says they "are never stored" (read at `5e1cef34e`).
- OBSERVED (settled, I1): the never-remembered kinds are kept out of the stored file by the schema's documented rule, and `ConsentSchemaParityTest.kinds()` already asserts the enum equals the rememberable kinds (`ConsentKind.rememberable()`, `ConsentKind.java:95-97`); there is no gap to correct.
- OBSERVED: the job record's `kind` enum is `build`, `ci`, `git`, `project_script`, `llm`, `probe` (`job-record.schema.json:11`); the port `JobStarter.JobKind` lists `build`, `ci`, `git`, `project_script` (`JobStarter.java:44-52`); the identifier registry already names `s` speech and `v` probe (`identifiers/01-general-rules-and-registry.adoc:217`).
- OBSERVED: the bounds are `120` s and `8` MB for a recording and `60` s for a transcription (`timeouts/02-runtime-leases-operator-web.adoc:366-372`), the speech budget key is fixed (`timeouts/01-job-budgets-and-waits.adoc:22`), the provider's protocol is `POST multipart/form-data` to `/v1/audio/transcriptions` (`model-work/01-roles-and-configuration.adoc:294-303`), and the closed outbound list already names the speech provider behind `transcribe_provider` (`credentials-and-enrolment/03-audit-and-outbound-https.adoc:44`).
- OBSERVED: no class under `pm-*/src/main` mentions `whisper`, a `speech` job or a transcription call (path query at `820d9a5c`).
- HYPOTHESIS: the machine configuration schema is the one of `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json` with `MachineConfigurationCodec`, so the machine value belongs to `pm-runtime`, not `pm-core` (verify-first, D1(a)).
- OBSERVED: `JobId.FORM` is `[bcglpv]-[0-9a-f]{16}` (`JobId.java:44`, the Javadoc `:23` and the refusal `:107`) and the record schema's `job_id` pattern is `^[bcglpv]-[0-9a-f]{16}$` (`job-record.schema.json:10`): neither admits `s` (read at `5e1cef34`).
- OBSERVED: a consent entry of `consents.schema.json` carries `kind`, `project_id`, `scripts`, `granted_at`, `channel`, `device_id` and no provider member (read at `5e1cef34`).
- HYPOTHESIS: the `speech` job's confinement (no network, no project store) needs its own branch of `JobConfinementComposer` beside `forProbe` (verify-first, D3(a)).
- HYPOTHESIS: the `speech` job's wrapper is a runtime-composed argument vector over an existing `pm-exec` contract and needs no new launcher member (verify-first, D3(a): `PmExecLauncher`).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ConsentKind.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ConsentCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/config/consents.schema.json`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/TranscribeMethods.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/JobId.java` (`FORM` and its texts: the prefix `s`)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/JobIdTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConsentCodecTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/JobRecord.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/JobRecordCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- OBSERVED: `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobBudget.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java` (the `speech` job's confinement, deliverable 3; verify-first)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/speech/SpeechModelCheck.java` (new package `runtime.speech`; the program search and check)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/speech/SpeechTranscription.java` (new; the `speech` job and the bounds)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/speech/SpeechProviderClient.java` (new; the one outbound destination class)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/speech/package-info.java` (new)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/TranscribeMethodsTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConsentSchemaParityTest.java` (read and run; its `kinds()` already pins enum == rememberable kinds, I1)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationCodecTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationSchemaParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/JobRecordSchemaParityTest.java`
- OBSERVED: `pm-core/doc/developer/core-config.adoc`, `pm-runtime/doc/developer/runtime-config.adoc`, `pm-runtime/doc/developer/runtime-job.adoc`, `pm-runtime/doc/developer/runtime-guard.adoc`
- OBSERVED: `doc/plans/transcribe.adoc` (deleted)
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` (the row of `transcribe` only)
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append] (created by PLAN-CL-01)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/LogMessages.adoc` [append]

Not surface (R19): the specifications named above (they are right), `pm-core/src/main/java/de/planmarshall/core/profile/`, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-01
- Ordering: PLAN-CL-01 creates `doc/plans/owed-outside.adoc`, into which deliverable 4 (c) writes the package's tails; `doc/plans/README.adoc` and the register are shared with every plan that flips its own row or writes its own tails: rebase, never hold.
- Waits outside this epic: none for the code. The index lists the package `job-confinement-and-environment` (the probe and the job without network) as this package's dependency; its probe-job task is built and its open tail is the Build Egress work of PLAN-CL-73, which this plan does not need. The real `speech` job under `pm-exec` is checked on an operator host.
- Overlaps with: PLAN-CL-73 edits `JobRecord`, `JobRecordCodec` and `job-record.schema.json` (egress members) and `runtime.job`: whichever merges second merges the base branch before the merge gate; run CL-73 first if both are staged together.
- Adjacent to: the chat plans of WS-12 (the operator's dictated text becomes a chat message only after it is text; no code is shared).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-74-transcribe.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
