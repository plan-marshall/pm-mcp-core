# PLAN-CL-102: The local speech program called and checked as it is, the language and the silence of a dictation, and the ignored secret files withheld from a worker

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec
package: transcribe-real-program (closed by this plan but for the real run), job-confinement-and-environment (its last task, _The withheld secret files of a worker_; the row stays `open`)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. Two follow-ups of 2026-12-22 whose specifications have landed are one plan, because both change how `pm-runtime` composes and starts a job.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: `machine-config.schema.json` changes in place, format version 1; R24: an entry point with no caller is a row of `owed-outside.adoc`.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-job.adoc` (it also describes `runtime.speech`); one ADR per decision, among them the successor of ADR `runtime-job/035`, which fixes the wrapper's arguments (next free number at outline time, R11).
- R12 log message holder: `RuntimeLogMessages` (one record: the withheld paths of a job).
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The specification of the local speech program and of the withheld secret files changed on 2026-12-22 (#1175, #1181) and the code does what the old text said. The runtime starts the speech program with the recording alone, looks for a program name that does not exist, checks it on a generated tone, knows no language, and calls an empty text a failure. A worker can read an ignored `.env` of the project it works on. This plan builds both. The specification sections named are the single statement of what each deliverable builds; this spec repeats them only as far as the order needs.

## Provenance

- Deliverables 1 to 4: the inbox message `freefall-ingestion-2026-12-22-001` (the operator's decisions, specifications landed in #1175 `c3b1897ac`), package file `doc/plans/transcribe-real-program.adoc`; findings L3-3 and L3-5 of `landings/PLAN-CL-95.md`.
- Deliverable 5: the inbox message `secure-local-environment-ingestion-2026-12-22-001` (the operator's decision, specification landed in #1181 `7d7ba1382`), the last task of `doc/plans/job-confinement-and-environment.adoc`.
- Both were re-read by the orchestrator against `89abdf9b2` on 2026-12-22 (Claim Labels).
- Deliverable 7: `landings/PLAN-CL-79.md` M3 (2026-12-24). Deliverable 8: the inbox message `ui-improvements-orchestrator-008` of the clients' epic.

## Deliverables

Five deliverables, one pull request, one commit per concern, tests first. Each re-reads its points at the head of `main` first and says in the progress note what it found. Deliverables 1 to 4 build in this order; deliverable 5 is independent of them.

1. **The program, its model file and its full call (tests first, R10).** `doc/specification/model-work/01-roles-and-configuration.adoc` `#transcribe-role` and `#transcribe-call`. (a) Verify first: `SubprocessJobRunner.speechWrapper`, `SpeechStart`, both callers (`SpeechTranscription`, `SpeechModelCheck`), `JobConfinementComposer.forSpeech` and the member `transcribe.local_model` of the schema and its codec. (b) `transcribe.local_model` gains `model_path` and `model_sha256` (schema, `MachineConfigurationCodec` and their parity test together); the model file is named by the operator and verified by its digest before every run, like the command, and it is in the speech job's read set. (c) The call names the model (`-m`), the recording (`-f`), the language (`-l`) and no timestamps (`-nt`), as an argument vector and never as shell text; the ADR that succeeds `runtime-job/035` states it. (d) The program looked for is `whisper-cli`; a symbolic link is resolved and the path and digest recorded are those of the file it leads to.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

2. **The check on recorded speech and the model that knows English only (tests first, R10).** `#transcribe-check`, `#transcribe-speed`, `#transcribe-english-only`. (a) The fixed sample is a recording of 30 s of English speech with known words, shipped as a resource with its licence and source beside it; it replaces the generated 440 Hz tone. The recording is in the public domain (Standing Constraints); the run names its source in the pull request. (b) The check passes when at least half of the sample's words are in the text, whatever their case and punctuation, and names the shortfall otherwise; the real-time factor is measured on this sample. (c) The check calls the program with `auto`, reads the warning on standard error and records `english_only`; the wording of the warning is a compiled constant with its source named. (d) An `english_only` model transcribes a request for `en` and refuses every other, one without a language included, with `transcription_not_allowed` before a job starts.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

3. **The language of a request, for both methods (tests first, R10).** `#transcribe-language`. A request carries an ISO 639-1 code of two letters or none (`Optional` at the return, `@Nullable` at the parameter); a value of another form is refused before anything starts, so that it can never be read as an option of the program. It reaches the local program as `-l` (`auto` where none) and the provider as the field `language`, left out where none. It is never derived from the interface or the model languages.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

4. **Nothing heard (tests first, R10).** `#transcribe-nothing-heard` and the silence level of `doc/specification/timeouts/02-runtime-leases-operator-web.adoc#transcription-bounds`. (a) One function decides silence before either method and one decides an empty text after either; no second spelling. (b) A recording that stays below the level throughout starts no job and opens no connection; the level is taken over short stretches and never over the whole recording. (c) A text without a letter or digit outside bracketed, parenthesised or starred passages is empty; a passage beside other words stays unchanged. (d) An empty text is an answer of both methods: today the local method refuses it (`SpeechTranscription.outcome`) and so does the provider client.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

5. **Ignored secret files are listed at every worker start and handed to the launcher (tests first, R10).** `doc/specification/job-runtime/02-confinement-and-environment.adoc#withheld-secret-files`, `PM-WATCH-JOB-54`, `PM-SEC-5`. (a) Verify first: `JobConfinementComposer` (the worker's branch), `JobConfinement`, `WorktreeStatusReader` with `getIgnoredNotInIndex` and the ports `runtime.job` can reach; `pm-runtime` depends on `pm-core` alone, so the listing comes through a `core.spi` port whose git adapter is `pm-provider-git`'s. Say whether an existing port serves. (b) The compiled list is `.env*`, `*.pem`, `*.key`, matched against the file name at any depth. The roots are the main checkout, every linked worktree below it and every project root granted across projects. A directory git ignores as a whole is one entry and is not searched. A tracked file of such a name stays readable. A symbolic link is withheld together with the untracked file it names. (c) A listing that fails fails the worker's start; a project without git has no ignored file. (d) `JobConfinement` gains the withheld list and renders it as an option of the launcher. The launcher does not know it yet: agree its name with `pm-mcp-clients` first (the specification there is landed, #931), and until the launcher parses it the option is composed and logged but not rendered, so that no worker start breaks, with an owed-outside row that names the switch. (e) One log record names the withheld paths with the job, never a content. (f) `build` and `project_script` jobs are unchanged.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **Unowned rests of `pm-runtime` are built or registered (handle-open of 2026-12-23; verify first, tests first R10, R24).** (a) A test for the guard that closes a pending CONNECT when the egress proxy closes (`WorkerEgressProxy.java:544`): the guard exists and no test fails without it (rest of PLAN-CL-98 deliverable 4). (b) The register gets the rows that stand only in the guides: the wiring of `WaitSlices` into `Ports.waits` and the call of `MetricsRecorder.restore()` at the start (PLAN-CL-26, PLAN-CL-23; `runtime-metrics.adoc`), and the lane of `PlanSettingsChange.Validation`, which the assembly supplies (PLAN-CL-94). (c) The specification promises that the periodic sweep removes caches and names none; no cache kind exists. Store Schemas 13 § Evidence-Based Removal Sweeps and Runtime Lifecycle 01 § Periodic Sweep drop the word, and the Unowned row, the Javadoc of `FilesystemResidueSweep`, its ADR and guide no longer name it as unbuilt. (d) Two register rows are corrected: the compiled defaults are shipped (PLAN-CL-86), and the kit's git fetch names a finished epic as its recipient. (e) Operator decision (2026-12-23): the tamper check of every store read inside an act is not built. The register row _The live-read verification of a store inside a transition_ and Store Schemas 13 (the sentence that calls it unowned until a plan carries it) say that it is a later improvement by that decision, and what is checked today: the recovery at startup, `LessonStore`, and `PendingEntryStore.verify` where a caller asks. No code changes for it. (f) From the PLAN-CL-66 landing: `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` failed twice on the Java 27 leg (runs 51390600951 and 51399553456) and passed on the rerun. The worker ended within 0.2 s without a result, which points at an interrupt that arrives during file access and not during the wait. Verify first which of the two is wrong: where `SpeechTranscription` can end without a result and leave its stderr file, it is repaired; otherwise the test interrupts only once the wait has begun.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

7. **A failed worker start never holds the supervisor while it closes tasks (leftover of PLAN-CL-79 D1, `landings/PLAN-CL-79.md` M3; verify first, tests first R10).** (a) Verify first: re-read `WorkerSupervisor` (`startOne`, `declineRefused`, `generation`), `StartFailureGuard.startFailed`, `WorkerProtocol.closeUnavailable`, `ChatWorkerBinding.isChatGeneration` and `generationOf`, `TaskProtocol.chatBound`, and ADR `runtime-worker/024` at the head of `main`. (b) An offer asks the chat binding inside the queue transaction, so it takes the supervisor's monitor while it holds the queue lock. A start that fails for the third time calls `closeUnavailable` while it holds that monitor, and closing tasks needs the queue lock. The two wait for each other for ever, because the queue's thread lock has no timeout. (c) The guard counts and records inside the monitor as today; the tasks are closed after the monitor is released, once per hold. The answer of the start is unchanged. (d) The lock order (queue lock before the supervisor's monitor, never the other way) stands in an ADR and in the Javadoc of `closeUnavailable` and of the binding's port, and the sentence that a wait never stands behind a chat worker's start is corrected.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
8. **An activity entry carries the harness's call id (request of the clients, message `ui-improvements-orchestrator-008`; tests first, R10, R13).** (a) Verify first: re-read `ActivityEntry`, `ActivityEntryCodec`, `activity-entry.schema.json`, `ActivityEventMapping`, `ActivityEventMapper`, `harness-profile-v1.schema.json` § `headless.events.kinds`, Store Schemas 16 § Activity Journal and Harness Profiles 01 § What a Worker Does at the head of `main`. (b) The entries `tool_call` and `tool_result` get the optional member `call_id`: the harness's own id of the call, by which a client pairs a result with its call. It is masked and bounded like a tool's name and is no key of the server. (c) The profile maps it with an optional pointer `call_id` in both kinds; a profile without it stays valid, and format versions stay 1. (d) Store Schemas 16 says that a harness that reports no id leaves the member out, and that a client then pairs by order. (e) The shipped profiles are content of `plan-marshall-mcp`: the pointer there is a row in `owed-outside.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) with a stand-in program that records its arguments and fails without `-m`: a transcription passes the recorded model file, the recording, the request's language or `auto`, and `-nt` (fails at `89abdf9b2`: the wrapper passes `-f` and the recording only); a model file changed after the check refuses the job; a program reached through a symbolic link is recorded by the file it leads to (fails at `89abdf9b2`: a link is refused); `local_model` with the two new members round-trips and the parity test holds; (2) a check whose text holds fewer than half of the sample's words fails and names it, and the sample's words in another case and punctuation pass; a tone or an invented text fails the check (fails at `89abdf9b2`: any text that is not blank passes); a stand-in that writes the program's warning is recorded `english_only`, after which a request for `de` and one without a language are refused with no job started and one for `en` is transcribed; the licence and source of the recording stand beside it; (3) a request's language reaches the local program and the provider's form field, none gives `auto` and no field, and a value that is no two-letter code is refused with nothing started; (4) for both methods a silent recording is answered with an empty text with no job started and no connection opened, `[BLANK_AUDIO]`, `(coughing)` and `*laughs*` alone are answered empty (each fails at `89abdf9b2`); as matched controls 100 ms of speech level in 110 s of silence is transcribed and `Rename the method (the old one stays)` returns unchanged; (5) on a real repository fixture an ignored `.env` in the main checkout, `app/.env.local` and one in a linked worktree are in the worker's withheld list (fails at `89abdf9b2`: nothing is withheld); a tracked `.env` and a `.pem` inside `target/` ignored as a whole are not; a failing listing fails the start; a `build` job's confinement holds no withheld path; the log record is asserted by its constant. `PM-WATCH-DISP-91` and `-92` are deleted only where a named test covers each clause, and what needs the real `whisper-cli` stays with an owed-outside row; `PM-WATCH-JOB-54` stays, reduced to the confined runs its guard names; (deliverable 6) a CONNECT that is pending when the proxy closes ends closed, shown by a test that is red when the guard is removed; `owed-outside.adoc` names the three wirings with their recipient, holds no Unowned row on cache kinds, and lists neither the compiled defaults nor a finished epic as open; no specification sentence promises a cache sweep, and none names the per-read tamper check as owed to a plan. (deliverable 7) A test with two threads, one that offers inside a queue transaction and one whose start fails for the third time, ends within its bound (fails at the merge base: both block), and the role's tasks are closed exactly once; (deliverable 8) a mapped call and its result carry the same `call_id` and round-trip through the codec, a profile without the pointer is valid and gives entries without the member, and the parity test of the schema holds.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit (`820d9a5c`, `5e1cef34e` or a landing's merge), the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the route `POST /api/v1/transcriptions` and the `roles.speech*` unit text (`plan-marshall-mcp`); the microphone, the language's choice and the client contract (`pm-mcp-clients`, `web-voice-input`); the refusal of a withheld file by the launcher and the launcher option that lifts `local_transcription_unavailable` (`pm-exec`).
- `local` stays refused with `local_transcription_unavailable` until the launcher option exists (operator, 2026-12-19). The run on a real `whisper-cli` stays owed as the register says; the rows of `owed-outside.adoc` that say `whisper.cpp` or leave the program name open are corrected.
- **Settled (Orchestrator, 2026-12-23, handle-open, ~80 %; the run asks nothing):** the shipped recording is in the public domain, so that no attribution duty travels with the artifact. Its source, the statement of its public-domain status and its SHA-256 stand beside it and in the pull request. A recording under another licence, CC BY included, needs the operator's word.
- `PLAN-KIT-14` of the epic `pm-mcp-core-kit` names `JobConfinement` as well: re-read that spec at outline; the later plan merges `main` first.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `89abdf9b2` (2026-12-22); the plan re-grounds each claim at its start.

- OBSERVED: the speech wrapper runs `"$@" -f "$recording"` (`SubprocessJobRunner.java:1189-1198`), and both callers pass `List.of()` as arguments (`SpeechTranscription.java:154`, `SpeechModelCheck.java:365`).
  - verdict: corroborated | checked_at: 6cb93821a81ba98fc309a55df204a6850acc88b9 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SubprocessJobRunner.java:1194 appends -f; SpeechTranscription:154 and SpeechModelCheck:365 pass List.of()
- OBSERVED: `SpeechModelCheck.PROGRAM` is `whisper.cpp` (`:62`) and a symbolic link is refused (`:236-238`); the sample is a 440 Hz tone of 10 s (`:65`, `:428-447`) and the check fails only on a blank text (`:377`).
  - verdict: corroborated | checked_at: 6cb93821a81ba98fc309a55df204a6850acc88b9 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SpeechModelCheck :62, :65, :237, :377 (blank-only check), :447
- OBSERVED: `SpeechTranscription.outcome` refuses an empty text with `transcription_failed` (`:181-185`); the provider form holds `model`, `response_format` and the file (`SpeechProviderClient.java:359-366`).
  - verdict: corroborated | checked_at: 6cb93821a81ba98fc309a55df204a6850acc88b9 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SpeechTranscription:183-184; SpeechProviderClient:362-363, :379
- OBSERVED: a worker's read set holds the whole project root (`JobConfinementComposer.java:337`), and `JobConfinement` has no option for a withheld file (`:63-78`).
  - verdict: corroborated | checked_at: 6cb93821a81ba98fc309a55df204a6850acc88b9 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: JobConfinementComposer:337; deniedPaths is refused with a listed read set, so no withheld-file option for a worker
- OBSERVED: `WorktreeStatusReader` (`:59-64`) lists the ignored entries and marks a directory with a trailing `/`; it walks a full status, whose cost at every worker start is to be measured.
  - verdict: corroborated | checked_at: 6cb93821a81ba98fc309a55df204a6850acc88b9 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WorktreeStatusReader.read(): full status, ignored entries with "/" suffix
- HYPOTHESIS: a `core.spi` port of the worktree read can carry the ignored listing without a second git read path — confirm at outline (`WorktreeGitRead`).
  - verdict: unverifiable | checked_at: 6cb93821a81ba98fc309a55df204a6850acc88b9 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WorktreeGitRead statusPorcelain :54 and treeAt :80, no ignored listing; GitOperations.status has listIgnored
- HYPOTHESIS: the model file needs its own read grant in `forSpeech` — confirm at outline.
  - verdict: unverifiable | checked_at: 6cb93821a81ba98fc309a55df204a6850acc88b9 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: forSpeech (JobConfinementComposer:834) reads jobPrivate and denies; need for a grant takes a run or design

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SpeechStart.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinement.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/speech/SpeechModelCheck.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/speech/SpeechTranscription.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/speech/SpeechProviderClient.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/speech/TranscriptionBounds.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/config/TranscribeMethods.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/WorktreeGitRead.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/WorktreeStatusReader.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/speech/SpeechModelCheckTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/speech/SpeechTranscriptionTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/speech/SpeechProviderClientTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/SpeechJobTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementTest.java`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-runtime/doc/adr/runtime-job/035-the-local-speech-refusal-and-the-wrapper-contract.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- `doc/log-messages/pm-runtime.adoc` [append]
- `doc/implementation-watch/model-work.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/plans/transcribe-real-program.adoc`
- `doc/plans/job-confinement-and-environment.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/WorkerEgressProxy.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/WorkerEgressProxyTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/FilesystemResidueSweep.java`
- OBSERVED: `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- OBSERVED: `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/StartFailureGuard.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerProtocol.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ChatWorkerBinding.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/StartFailureGuardTest.java`
- OBSERVED: `pm-runtime/doc/developer/runtime-worker.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/queue/ActivityEntry.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/queue/ActivityEntryCodec.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/queue/ActivityEventMapping.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/queue/activity-entry.schema.json`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/profile/harness-profile-v1.schema.json`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ActivityEventMapper.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ActivityEventMapperTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/queue/ActivityEntryTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/queue/ActivityEventMappingTest.java`
- OBSERVED: `doc/specification/store-schemas/16-task-queue.adoc`
- OBSERVED: `doc/specification/harness-profiles/01-profile-schema.adoc`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none that hold the emit; the launcher's option (deliverable 5 (d)) and the real run are owed.
- Overlaps: the shared bookkeeping files with every plan; `RuntimeLogMessages.java` with PLAN-CL-61. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-102-transcribe-real-program-and-withheld-files.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
