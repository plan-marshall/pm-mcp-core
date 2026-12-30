# PLAN-CL-126: What the clients wait for, and a text that grows without taking back

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `core-build.adoc`, `core-queue.adoc` and `core-profile.adoc` of `pm-core/doc/developer/`; `runtime-worker.adoc`, `runtime-question.adoc` and `runtime-start.adoc` of `pm-runtime/doc/developer/`; `workflow-chat.adoc`. ADRs: amend `core-build/009` for the growing text and `core-queue/007` for the blocks of a line; one in `core-profile` for the changed schema; one in `runtime-question` for the body; one in `runtime-start` for the list of a drain.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The reply of a chat is shown while it is written, and for one text the redactor took back what it had shown. The clients cannot show a worker's tool calls, cannot send an answer with several options, cannot say what a drain waits for, and guess where a piece of a reply belongs. After this plan an answer of the redactor for a growing text only ever goes on, and the engine supplies the four things.

## Provenance

- The message `shared-engine-landing-2026-12-30-001`, point 2 (the redactor), `shared-engine-se-01-2026-12-30-001`, point 1 (the unstable test), and `ui-improvements-3-orchestrator-001`, points 1 to 4 (the clients); the members of the local API added by plan-marshall-documentation #314 (`b011b1f`). Each was compared with the code at `8bb222261` on 2026-12-30; nothing was run.

## Deliverables

5 deliverables, one commit per concern, in this order.

1. **A growing text takes nothing back (tests first).** (a) Verify first: re-read `SecretRedactor.redactGrowing`, `openSpans`, `withoutMaskedBefore` and `redactText`, `ChatReply.emitStable`, ADR `core-build/009`; run `growingTextOfAnyPartsIsStable` with the seed `1911197469004562200`, whose text is, with `\r\n` for the line ends and a blank at its end: `--password "a token='-----BEGIN PRIVATE KEY----------BEGIN '\r\n\r\n-----END PRIVATE KEY-----"Authorization: a', `. (b) The cause is found and named: which credential the text leaves open and `openSpans` does not see. (c) The text, and the smallest one with the same cause, become fixed cases, and the answer for every start of them goes on from the one before. (d) The landing says whether what was shown too early could hold characters of a secret, with the text that shows it or the reason why there is none; if it could, a case proves that it no longer does. (e) The fix holds more back and masks nothing less: no text that is masked today becomes readable. The cost stays one pass per kind. (f) `BuildLogBoundsTest.colouredLogOf` builds lines of 20 to 60 letters, so that 50 of them stay below 4,096 bytes for every seed; the product code there is right and stays.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
2. **One line gives several activities (tests first).** (a) Verify first: re-read Harness Profiles 01 (_What a Worker Does_ with the shipped declarations) and 04 (row `events`), Store Schemas 16 (_Activity Journal_), `ActivityEventMapper` with every caller, `ActivityEventMapping`, `WorkerActivityPump.appendLine`, `HarnessEventVerification`, ADR `core-queue/007`. (b) The mapping of the events gets the optional member `blocks`: `pointer`, to an array in the line, and `kind_pointer`, relative to one of its elements. For a line in which the array stands, the kind is read per element and the pointers of a kind are read in the element; the usage and the stop reason of a `turn` stay pointers into the line. A line without the array is read as today, and so is a profile without the member. (c) One value of a kind pointer may stand in the `match` of more than one kind: the line or the element then gives one entry per kind, in the order `text`, `tool_call`, `tool_result`, `file_changed`, `turn`; a kind with a required pointer that resolves to nothing gives none. (d) `map` answers a list, in the order of the line, bounded per line; `wholeText` joins the texts of its blocks. (e) The pump appends the entries of a line in order. An append that fails in the middle of a line is resumed behind the last entry written, and none stands twice; the reply of a chat gets each text once, and the observation of the files runs once behind the line, not once per result. (f) A line is counted as unmapped only when it gave nothing. (g) The specification states the member and the two cases, for `claude` and for OpenCode 2.x; the profiles are the clients' and follow.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The body of an answer has names (tests first).** (a) Verify first: re-read Hypermedia Format 02 (`question-answer`), Model Work 06 (_The Decision Structure_, _Answers & Amendments_), `AnswerRequest`, `PartAnswer`, `DecisionAnswerEndpoint`, `QuestionRecordCodec` (the names of the stored answer), `NoneFitsAndLater`, `OwnWordsInterpretation`. (b) Hypermedia Format 02 states the members: `revision`; `parts[]`, each with `question_id`, and `branch_keys[]` or `value`, `own_words`, `note`; or, for the whole decision and instead of `parts`, `none_fits: true` or `later: true`. The choice is always a list, with one entry for a part of the type `one`. A part is named by its `question_id`: a stored part has no `part_key`. (c) A schema and a reader in `runtime.question` turn the body into the parts of `AnswerRequest`, or for the whole decision into its _none fits_ or _later_; the kind of an answer is derived and never sent, and own words go into the interpretation as they do today. (d) Refused with the pointer of the member: an unknown member, `channel` and `device_id` among them; a question twice; options and a value together; neither of them and no own words; a body over the bound. No refusal repeats a text of the operator.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
4. **What a drain waits for, and where a piece belongs (tests first).** (a) Verify first: re-read Runtime Lifecycle 01 (_Lifecycle state_, _Drain_), `RuntimeLifecycle.Draining`, `RuntimeDrain`, the three `DrainParticipant`s, State Catalogue (_The reply as it is written_), `ChatReply.emitStable` and `Events`. (b) A participant names what of it still runs: per item its kind (`job`, `task`, `server`), its id and its scope where it has one, never a command line or a path. The status of a draining runtime carries the list, sorted and cut at 50 with the full count; one participant that cannot be read makes the list incomplete and says so, and holds no drain up. (c) The drain tells its listener when the list has become another one, at most once a second, and never after its end; the event stays `runtime.draining`. (d) `Events.delta` carries `offset`: the length of the text announced before the piece, in UTF-16 code units, which is how Java and JavaScript count. The specification says both.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The registers name what the local API now asks (documents).** `owed-outside.adoc` says, for plan-marshall-mcp, from which part of the engine each member of documentation #314 comes: `can_propose_revision` of a chat from `RevisionWindow.contains` and the routed role; the `chat_id` of a message, whose `409` for a chat that is no longer the open one is decided under the lock of the subject; the `question_id` of a setup that waits; the subject of a reference of a turn; the `device` of a closed decision from `device_id` and the paired devices; `disposition_origin`, `draft` and `read_back` of the review from `ReviewDraft`; `submit_landing` with the findings and watches, whose registration is that of `EpicRegisters` and no link of its own any more. Each row is read against the code first: where the engine does not hold what the row says, the plan adds the small reading beside its data, or the landing names what is missing. The composite job of `finalize.land-main` with its retry of a refused lease gets a row beside that of `finalize.land-files`. The clients' rows follow deliverables 2 to 4. No row is written twice.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) the seed and both fixed texts pass, and fail without the fix; 20,000 texts per start stay stable; every masked text of the tests is masked as before; the build log test holds for 1,000 seeds; (2) an `assistant` line with a text and two calls gives three entries in order, a `user` line with two results two, each paired by its `call_id`; one `tool_use` line of OpenCode 2.x gives a call and its result; an append that fails between two entries of a line leaves each of them once after the retry; a chat reply gets a text of two blocks once; a profile without `blocks` gives what it gives today, and the shipped profiles load; (3) a decision with a part of each type is answered by one body and stored with the names of the record; each refusal of (d) has its case with the pointer, and none holds the operator's words; (4) two running jobs and a task are listed, the list gets shorter as they end and the listener is told; an unreadable participant leaves the drain running and the list marked; the pieces of a reply, laid at their offsets in any order, give the whole text, also with characters beyond the basic plane; (5) every member #314 added has its row or its reading, checked name by name in the landing.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-30):** the clients' proposal for the blocks is taken as it stands, plus the double `match`, since OpenCode 2.x writes a call and its result as one line without an array (~85 %). A part is addressed by `question_id` and not by the `part_key` the clients propose, because a stored part has none and the endpoint already takes the answers per question id (~95 %). The drain names what it waits for: the participants know it, they name it today when they kill it (~75 %). The offset counts UTF-16 code units (~90 %). The redactor comes first and may be landed alone where the pull request has to be split.
- **Operator decisions owed (R07):** none.
- Out of scope: the profiles, `pm-api` and the display (`pm-mcp-clients`); the routes and the wire form of the status (`plan-marshall-mcp`); the address of the vendor's tracker (a question to the operator, epic `pm-mcp-core-closure`).
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `redactGrowing` promises that a later answer goes on from an earlier one, and one text broke it; `ChatReply` shows its answers as they come.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SecretRedactor.java:647; ChatReply.java emitStable; the build log quoted in the message
- HYPOTHESIS: what was shown too early can hold characters of a secret.
  - verdict: unverifiable | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: by reading not decided; deliverable 1 (d) settles it
- OBSERVED: a line gives at most one activity, read by one kind pointer.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ActivityEventMapper.java event, map; ActivityEventMapping.java:42; harness-profile-v1.schema.json /headless/events
- OBSERVED: the specification has `claude` map blocks inside a line and OpenCode 2.x map a call and its result from one line.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: harness-profiles/01-profile-schema.adoc:329, :336
- OBSERVED: the endpoint takes an answer per question id with a list of branch keys, and nothing reads a JSON body into it; the specification names no members.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: AnswerRequest.java; PartAnswer.java; hypermedia-format/02-link-grammar.adoc question-answer
- OBSERVED: a stored part carries a `question_id` and no `part_key`.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: DecisionPart.java class Javadoc
- OBSERVED: a draining runtime names who asked, whether it can be withdrawn, what follows and the deadline, and no work; a participant names its work only when it kills it.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: RuntimeLifecycle.java:120; DrainParticipant.java terminateRemaining
- OBSERVED: a piece of a reply is announced without its place.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ChatReply.java:98, :348
- OBSERVED: whether a plan takes a revision is answered by one method.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: RevisionWindow.java contains
- OBSERVED: a generated log line of up to 120 letters can bring 50 lines over 4,096 bytes.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: BuildLogBoundsTest.java:381

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/SecretRedactorTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/BuildLogBoundsTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/profile/harness-profile-v1.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/profile/ProfileValidator.java`
- `pm-core/src/test/java/de/planmarshall/core/profile/ProfileValidatorTest.java`
- `pm-core/src/test/java/de/planmarshall/core/profile/HarnessProfileSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/java/de/planmarshall/core/queue/ActivityEventMapping.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/ActivityEventMappingTest.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/ActivityEventMappingBuilderContractTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ActivityEventMapper.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ActivityEventMapperTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerActivityPump.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerActivityPumpTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/launch/HarnessEventVerification.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/launch/HarnessEventVerificationTest.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/launch/HeadlessBlock.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/AnswerRequest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/PartAnswer.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/question/DecisionAnswerEndpoint.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/question/AnswerRequestTest.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/question/AnswerBodyReader.java`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/question/AnswerBodyReaderTest.java`
- HYPOTHESIS: `pm-runtime/src/main/resources/de/planmarshall/runtime/question/question-answer.schema.json`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/DrainParticipant.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/JobDrainParticipant.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerDrainParticipant.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerRegistry.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeLifecycle.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeDrain.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/JobDrainParticipantTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeDrainTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeLifecycleTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatReply.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReplyTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReplyMaskingTest.java`
- `pm-core/doc/developer/core-build.adoc`
- `pm-core/doc/developer/core-queue.adoc`
- `pm-core/doc/developer/core-profile.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-runtime/doc/developer/runtime-question.adoc`
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-workflow/doc/developer/workflow-chat.adoc`
- `pm-core/doc/adr/core-build/009-the-redactor-shapes-the-diagnostic-redaction-and-the-input-bounds.adoc`
- `pm-core/doc/adr/core-queue/007-the-events-mapping-is-projected.adoc`
- `doc/specification/harness-profiles/01-profile-schema.adoc`
- `doc/specification/hypermedia-format/02-link-grammar.adoc`
- `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc`
- `doc/specification/state-catalogue.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. The plans PLAN-UI3-21 and PLAN-UI3-9 of `ui-improvements-3` (pm-mcp-clients) wait for deliverables 2 and 3.
- Overlaps: `JobDrainParticipant` with its test, the guides `runtime-start.adoc`, `runtime-worker.adoc` and `core-build.adoc` and the pins with the running PLAN-CL-120, so it starts after that has landed; the profile schema with its validator with PLAN-CL-121 and PLAN-CL-123, so not beside either: one after the other, in any order; the pins with PLAN-CL-122, PLAN-CL-124 and PLAN-CL-125.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-126-what-the-clients-wait-for-and-a-text-that-grows.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
