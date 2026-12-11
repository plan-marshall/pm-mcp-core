# PLAN-CL-79: What a chat knows: the chat worker, the read-only class, the pushed core, the named act and the origin

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
package: chat-context

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-79-chat-context.md` and is queued as one row file, `queue/PLAN-CL-79.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-worker.adoc`, `pm-workflow/doc/developer/workflow-chat.adoc` (PLAN-CL-75), `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-runtime/doc/adr/runtime-worker/`, `pm-workflow/doc/adr/workflow-chat/`, `pm-core/doc/adr/core-store/`; the next free number per directory at outline time (R11).
- R12 log message holders: `RuntimeLogMessages`, `WorkflowLogMessages` and `CoreLogMessages`, only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `java-security`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

A chat answers from what the role was given: a warm worker of its routed role bound to the chat, a pushed core rendered from the structured store of the subject within the chat's budgets, a chat skill, and a summary of what it knows that the operator sees before the first turn. This plan builds that context and its confinement: the chat worker (warm per open chat, released when idle, re-primed, in the subject's working directory, read-only), the narrowing of a `writer` role to the class `read_only` that PLAN-CL-75 declares for the kind `chat-reply`, the pushed core per subject (rendered through a `core.spi` port the engine implements) and the context summary, the chat of a paused plan, the act the role names but never performs, and the origin recorded on every change a chat leads to. The turns are PLAN-CL-78's, the narrative PLAN-CL-80's, and the `read_only` declaration of `chat-reply` PLAN-CL-75 deliverable 4's.

## Provenance

- Package `chat-context` T1 (the chat worker) and T6 (a paused plan's chat): deliverable 1.
- Package T2 (the class `read_only` of the kind `chat-reply`) and T4 (the chat skill in the required skill set): deliverable 2, without the declaration of the class itself, which is PLAN-CL-75 deliverable 4's (grilling pass 3, B-7).
- Package T3 (the pushed core per subject) and T5 (the context summary): deliverable 3.
- Package T7 (the act named, never performed): deliverable 4.
- Package T8 (the origin `origin: {kind: chat, chat_id, turn_id}` and its schema changes): deliverable 5, which owns the change of the decision-log record's `after_chat` (`decision-record.schema.json:43`) from the shipped boolean to `null` or `{chat_id, turn_id}` (Operator decision (2026-12-11, grilling G7); PLAN-CL-32 writes the shipped boolean and keeps the schema byte-stable until then). The question record keeps its shipped `afterChat` + `chat` pair (`QuestionRecord.Answer`, `ChatReference`, #850), which already names the chat and the turn (Operator (2026-12-11, grilling pass 3, I10)).
- Left out by the package and owed outside: the resources `pm://chat/{chat_id}/turns{?before}`, `pm://entry/...`, `pm://archive/...`, `pm://epic/.../record` and their routes, the chat's `context` on the wire, the content of the chat skill (`plan-marshall-mcp`); the clients' line of what the role knows (`pm-mcp-clients`). The narrative and `since_last_turn` are PLAN-CL-80's.

## Deliverables

1. **The chat worker and the chat of a paused plan (tests first, R10).** (a) Verify first, at the head of `main`: read `WorkerSupervisor`, `WorkerRecycling`, `WarmServing`, `ModelSlots`, `ItemTaskOffers` and `LaunchComposer`, and the specifications "The Chat Worker", "Offer" and "Linux Filesystem Confinement"; say in the progress note how a warm worker is bound today and which of the properties below exist. (b) One warm generation of the routed role per open chat, bound to the chat, in the subject's working directory (an epic's chat in the project checkout), released after the idle release of 600 s and at once under slot pressure, and re-primed when a turn's token budget is reached, on a loss, on a changed configuration digest, and when a turn's changed paths exceed the offer bound (the chat's own worker, never a fresh one); ended work is served fresh per turn; a routed role that qualifies only in the fresh form is served by a fresh worker per turn and its task records `form_downgraded`; the chat's turn is offered to no other worker of the role while its generation lives. A paused plan's chat task is offered, its worker holds its own slot and a pause `now` leaves its reply. Done when: each property is shown by a test with a fixture harness that fails at `820d9a5c` (no chat-bound worker exists) with a failing run id, and the matched control (the same turn served by the same generation) passes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The writer-role narrowing and the chat skill (tests first, R10).** (a) Verify first: read `RoleComposition`, the tool sets of the launch (`job-tool-sets`), `ToolSet`, `JobKind`, PLAN-CL-75's declaration of the kind `chat-reply` as class `read_only` (deliverable 4), and the specifications "Composition Check", "Tool Sets" and "The Chat Skill"; say how a `writer` role is refused today. (b) On the class `read_only` that PLAN-CL-75 declares for the kind `chat-reply` (this plan declares nothing of it), a routed role of class `writer` is narrowed to the `read_only` tool set for the chat instead of refused; a `read_only` tool set marked `advisory` is refused for a chat where the platform's `confinement` is `unavailable`; a chat never waits behind the plan's writer; the skill `skill://pm/chat/SKILL.md` is in the required skill set of every chat task and a task without it is refused at submit. Done when: a `writer` role routed to a chat runs with the `read_only` set, an `advisory` set is refused where confinement is unavailable, and a submit without the chat skill is refused, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The pushed core per subject and the context summary (tests first, R10).** (a) Verify first: read the launch prompt and envelope of `04-worker-launch.adoc` ("Launch Prompt & Contract Envelope"), the structured store readers of a plan, an epic, a decision, an entry and the archive, and the specifications "What a Chat Knows" and `chat.open`; say in the progress note which store reader each subject uses. (b) The pushed core is rendered behind a `core.spi` port (name and shape at outline) that the engine implements in `pm-workflow` (`ChatCore`); `pm-runtime`'s re-prime (deliverable 1's `ChatWorkerBinding`) and `LaunchComposer` call the port and never reach `pm-workflow`, their calls tested with EasyMock; the assembly wires the implementation to the port (owed to `plan-marshall-mcp`). The core of each subject is rendered from the structured store at every re-prime, with the transcript window, within the chat core budget (6000 tokens) and the transcript window (12000 tokens); a long text (a description, an epic's intent) is given as its start of at most 1 500 characters with its URI; a list over the budget becomes its count with its URI; turns beyond the window are absent from the core. The context summary `context: {knows: [{key, args}], as_of}` of the chat, message keys `chat.knows.*`, is rendered by `chat.open` (`state-catalogue.adoc:183`; PLAN-CL-75's `ChatOpenPrimitive` is changed here to call the summary, still starting no worker, L-9) from the store without starting a worker, matches the core the first turn is given where the subject did not change meanwhile and differs by what changed where it did, and `as_of` moves with every turn. Done when: each subject's core renders within the budgets, an over-long text and an over-long list render as start-plus-URI and count-plus-URI, the summary of a chat without a turn is rendered with no worker started and matches the first core, `as_of` moves, and the re-prime and `LaunchComposer` take the core through the port (EasyMock), each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The act named, never performed (tests first, R10).** (a) Verify first: read the hypermedia link and act types of `workflow.hypermedia` and the specification "The Role Names an Act"; say in the progress note which acts a subject offers. (b) The reply may carry a reference of the kind `act`, checked at submit against the acts the subject offers; an act the subject does not offer is refused at submit, and the server never performs an act a chat names. Done when: an offered act is accepted as a reference, an unoffered act is refused at submit, and no act is performed by the reply, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The origin of every change a chat leads to (tests first, R10).** (a) Verify first: read `replan-record.schema.json`, `decision-record.schema.json` (`after_chat`, `:43`), the decision-log record of PLAN-CL-32 and its writer for an operator's answer, PLAN-CL-34 deliverable 1's answer transaction in `DecisionAnswerEndpoint` (`pm-runtime`), `QuestionRecord.Answer` (its shipped `afterChat` + `chat` pair, read only), PLAN-CL-77's `PlanChatApply` (the re-planning record's `chat` member it writes), `decomposition-draft`, `review-draft`, `register-item` (`origin` is an unrelated member of it), `queue-row` and the source manifest entry, and the specification "Origin"; say which of the seven records exist at the head (PLAN-V2-23 has landed the decision engine, #850; PLAN-CL-32 writes `after_chat` as the shipped boolean; the drafts and the register item are those of PLAN-CL-05, PLAN-CL-06, PLAN-CL-10 and PLAN-CL-11). (b) A change a chat leads to carries `origin: {kind: chat, chat_id, turn_id}`: a revision (`replan-record` `chat` gains `chat_id` and `turn_id`, written by PLAN-CL-77's `PlanChatApply`, L-9), staged rows (`queue-row`; the member that meets the specification's "A Row Staged from a Chat", which PLAN-CL-05 keeps and does not build, A-7), a draft change, an item's disposition (`disposition_origin` on the committed item, carried through `review.commit`), a description (the source manifest entry), and an answer after a chat (the decision-log record's `after_chat` from a boolean to `null` or `{chat_id, turn_id}`, written in PLAN-CL-34 deliverable 1's answer transaction in `DecisionAnswerEndpoint` from the question's `ChatReference`, L-8; the question record is unchanged: its shipped `afterChat` + `chat` pair already names the chat and the turn, I10). The decision-log codec is strict: a decision-log record that carries the old boolean `after_chat` is refused, never read as the new member's absence, so decision-log records written with the boolean between PLAN-CL-32 and this plan are refused (R13: format versions stay 1; pre-1.0, no shim; Operator (2026-12-11, grilling pass 2, H29)). The writing of the origin on the changes PLAN-CL-76's apply paths make (staged rows, the draft, an item's disposition, a description) falls to whichever of PLAN-CL-76 and this plan lands second (B-23). Each of the seven records changes with its codec and its schema-parity test (the source manifest, which has no schema file, with its codec test), one commit per record (B-28). Done when: each record carries its origin member, round-trips and matches its schema, a decision-log record with a boolean `after_chat` is refused by the codec and the schema, an answer after a chat writes `after_chat` as `{chat_id, turn_id}` from the question's `ChatReference` in `DecisionAnswerEndpoint`, a chat-applied revision's re-planning record carries `chat_id` and `turn_id`, the question record's codec and its tests are unchanged, and a change without a chat carries none, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- **No claim that outruns the evidence:** a read-only confinement is proven against the fixture harness; a live run on a real harness is owed and listed so.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the turns and the reply stream (PLAN-CL-78), the narrative lines, `since_last_turn` and `queued_revision` (PLAN-CL-80), the apply paths (PLAN-CL-76, PLAN-CL-77), the setting of the chat bounds from measurement (they stay engine constants until the chat runs on real plans), the resources and routes.
- **Owed outside (recipients):** the resources `pm://chat/{chat_id}/turns{?before}`, `pm://entry/{entry_id}/sources[/{source_id}]`, `pm://archive/{plan_id}/record`, `pm://epic/{epic_id}/record`, their routes and the `context` on the wire (`plan-marshall-mcp`); the content of `skill://pm/chat/SKILL.md` (`plan-marshall-mcp`); the assembly's wiring of the pushed-core port to the engine's implementation (`plan-marshall-mcp`); the clients' line of what the role knows (`pm-mcp-clients`); the live run on a harness (an operator host).
- **Operator decisions still owed (R07):** none.
- Operator decision (2026-12-11, grilling G7): PLAN-CL-32 writes `after_chat` as the shipped boolean and keeps the schema byte-stable; deliverable 5 of this plan changes the decision-log record's `after_chat` to `chat_id` + `turn_id`, with the codec and the parity test in the same pull request.
- Operator (2026-12-11, grilling pass 2, H29): deliverable 5's codec is strict: an old `after_chat` boolean in a decision-log record is refused, not read as the new member's absence (pre-1.0, no shim); decision-log records written with the boolean between PLAN-CL-32 and PLAN-CL-79 are refused.
- Operator (2026-12-11, grilling pass 3, I10): deliverable 5 changes only the decision-log `after_chat` (`decision-record.schema.json:43`) to `null | {chat_id, turn_id}` with H29's strict refusal there; the question record keeps its shipped `afterChat` + `chat` pair (#850), whose id patterns PLAN-CL-75's `ChatId`/`TurnId` replace.
- Orchestrator (2026-12-11, grilling pass 3, B-7, ~85 %): deliverable 2 no longer declares the kind `chat-reply` of class `read_only` (PLAN-CL-75 deliverable 4 owns it); it keeps the writer-role narrowing, the advisory-set refusal and the chat-skill rule.
- Orchestrator (2026-12-11, grilling pass 3, B-14, ~85 %): deliverable 3's pushed core is rendered through a `core.spi` port the engine implements; `pm-runtime`'s re-prime and `LaunchComposer` call the port (EasyMock); the assembly wires it.
- Orchestrator (2026-12-11, grilling pass 4, A-7, ~85 %): the queue row's origin member is absent at the head and is added by deliverable 5; PLAN-CL-05 keeps the specification sentence "A Row Staged from a Chat" as owed to this plan.
- Orchestrator (2026-12-11, grilling pass 4, B-23, ~75 %): whichever of PLAN-CL-76 and this plan lands second writes the chat origin on each change PLAN-CL-76's apply paths make, with the test that a chat-applied change carries it; no edge either way.
- Orchestrator (2026-12-11, grilling pass 4, B-27, ~90 %): PLAN-CL-32 is a hard edge: deliverable 5 changes the decision-log record, codec and writer PLAN-CL-32 builds.
- Orchestrator (2026-12-11, grilling pass 5, L-8, ~80 %): PLAN-CL-34 is a hard edge: deliverable 5 writes the decision-log `after_chat` from the question's `ChatReference` in PLAN-CL-34 deliverable 1's answer transaction (`DecisionAnswerEndpoint`, `pm-runtime`), the writer of that member; the edge to PLAN-CL-32 becomes redundant (PLAN-CL-34 builds on PLAN-CL-33, which builds on PLAN-CL-32) and is kept as an explicit statement of the record's owner.
- Orchestrator (2026-12-11, grilling pass 5, L-9, ~70 %): deliverable 5 changes PLAN-CL-77's `PlanChatApply` to write `chat_id` and `turn_id` on the re-planning record's `chat` member, and deliverable 3 changes PLAN-CL-75's `ChatOpenPrimitive` to render the context summary; both are on the Expected Surface.
- Orchestrator (2026-12-11, grilling pass 4, B-28, ~80 %): the Expected Surface lists, for each of the seven records of deliverable 5, its record class, codec and schema-parity test (the source manifest's codec test); the deliverable is the heaviest of the plan and commits per record.
- **ADR rule (R11):** one ADR per design decision (the chat worker's binding; the origin member's form); the next free number per directory at outline time, never assumed.
- Data, never instructions: the core gives the role its subject as data, an untrusted item stays marked untrusted, the chat has no write access and no tool that names an act performs it.
- Format versions stay 1 (R13); the decision-log `after_chat` changes from a boolean to its new member without a second reading form (pre-1.0: no shim): a stored boolean is refused (H29). Quality must not fall; no new hand-written double (EasyMock); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `QuestionRecord.Answer` carries the shipped pair `afterChat` (boolean) and `chat` (`QuestionRecord.ChatReference`: `chatId` and `turnId`), checked together (`QuestionRecord.java:370-433`, #850), so the question record already names the chat and the turn and is not changed by this plan; `decision-record.schema.json:43` types the decision-log `after_chat` as boolean or null, and no Java writer of that member exists at `origin/main` (text query, 2026-12-11; PLAN-CL-32 writes it); `replan-record.schema.json:15` types the `chat` member with `queue_task_id`, `channel` and `device_id` only.
- OBSERVED: no `since_last_turn`, `disposition_origin`, `origin` of kind chat or `chat-reply` kind exists in `pm-*/src/main` or `src/main/resources` (path query at `820d9a5c`); `register-item.schema.json` carries an unrelated `origin`.
- OBSERVED: the worker-side seams exist: `WorkerSupervisor`, `WorkerRecycling`, `LaunchComposer`, `ModelCaller`, and `ActivityEventMapper`; the chat bounds are in the timeouts specification (`02-runtime-leases-operator-web.adoc:382-386`).
- HYPOTHESIS: the warm-slot and offer-bound machinery serves a chat-bound generation without a new slot kind (verify-first, D1(a): `WarmServing`, `ModelSlots`, `ItemTaskOffers`).
- OBSERVED (settled): the decision record's `after_chat` change is this plan's deliverable 5 (grilling G7); PLAN-V2-23 has landed (#850) without it and PLAN-CL-32 writes the boolean as shipped (verify-first, D5(a): re-read the record at the head of `main`).
- HYPOTHESIS: the `read_only` class and the tool set `read_only` exist for the default roles (`refine`, `replan`, `decompose`), and the `chat-reply` kind's declaration (PLAN-CL-75 deliverable 4) is all the narrowing needs beside this plan's rule (verify-first, D2(a)).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerRecycling.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LaunchComposer.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/ModelCaller.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ChatWorkerBinding.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatCore.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatContextSummary.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatActReference.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the pushed-core port (new; name at outline), implemented by `ChatCore`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/ChatOpenPrimitive.java` (created by PLAN-CL-75; the context summary rendered by `chat.open` here, L-9)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/PlanChatApply.java` (created by PLAN-CL-77; `chat_id` and `turn_id` written on the re-planning record here, L-9)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/question/DecisionAnswerEndpoint.java` (the decision-log `after_chat` written from the question's `ChatReference` in PLAN-CL-34's answer transaction, L-8)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/question/DecisionAnswerEndpointTest.java` (L-8)
Deliverable 5, per record (record class, codec, schema, parity test; names as their owning plans landed them, verify-at-outline; B-28):

- decision log (`after_chat`): OBSERVED `pm-core/src/main/resources/de/planmarshall/core/store/decision-record.schema.json`; HYPOTHESIS `pm-core/src/main/java/de/planmarshall/core/store/DecisionRecord.java`, `DecisionRecordCodec.java`, the decision-log writer, `pm-core/src/test/java/de/planmarshall/core/store/DecisionRecordCodecTest.java` and `DecisionRecordSchemaParityTest.java` (PLAN-CL-32's)
- re-planning record (`chat.chat_id`, `chat.turn_id`): OBSERVED `pm-core/src/main/resources/de/planmarshall/core/store/replan-record.schema.json`; HYPOTHESIS `ReplanRecord.java`, its codec, `ReplanRecordTest.java` and its schema-parity test (PLAN-CL-43's)
- queue row (`origin`): OBSERVED `pm-core/src/main/resources/de/planmarshall/core/store/queue-row.schema.json`; HYPOTHESIS `pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRow.java`, `EpicQueueRowCodec.java`, `pm-core/src/test/java/de/planmarshall/core/store/EpicQueueRowCodecTest.java` and `EpicQueueRowSchemaParityTest.java` (PLAN-CL-05's)
- decomposition draft (`origin` of a draft change): OBSERVED `pm-core/src/main/resources/de/planmarshall/core/store/decomposition-draft.schema.json`; HYPOTHESIS `DecompositionDraft.java`, `DecompositionDraftCodec.java`, `DecompositionDraftSchemaParityTest.java` (PLAN-CL-10's)
- review draft (the disposition's origin): OBSERVED `pm-core/src/main/resources/de/planmarshall/core/store/review-draft.schema.json`; HYPOTHESIS `ReviewDraft.java`, `ReviewDraftCodec.java`, `ReviewDraftSchemaParityTest.java` (PLAN-CL-11's)
- register item (`disposition_origin`): OBSERVED `pm-core/src/main/resources/de/planmarshall/core/store/register-item.schema.json`; HYPOTHESIS `EpicRegisterItem.java`, `EpicRegisterItemCodec.java`, `EpicRegisterItemCodecTest.java`, `EpicRegisterItemSchemaParityTest.java` (PLAN-CL-06's)
- source manifest entry (a description's origin; no schema file): OBSERVED `pm-core/src/main/java/de/planmarshall/core/store/SourceManifest.java`, `SourceManifestCodec.java`, `pm-core/src/test/java/de/planmarshall/core/store/SourceManifestCodecTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ChatWorkerBindingTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatCoreTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatContextSummaryTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatActReferenceTest.java` (new)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/launch/LaunchComposerTest.java` (the port call, EasyMock; the test class at outline time)
- OBSERVED: `pm-runtime/doc/developer/runtime-worker.adoc`, `pm-core/doc/developer/core-store.adoc`
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-chat.adoc` (created by PLAN-CL-75)
- OBSERVED: `doc/plans/chat-context.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: the generated listings `doc/log-messages/pm-runtime.adoc`, `doc/log-messages/pm-workflow.adoc` and `doc/log-messages/pm-core.adoc`, regenerated by the holder test (R12), only where a record is added

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/store/QuestionRecord.java` and `QuestionRecordCodec.java` (the question record keeps its shipped `afterChat` + `chat` pair, I10; PLAN-CL-75 owns the `ChatReference` pattern change), `pm-core/src/main/java/de/planmarshall/core/profile/`, the `.pmwf` default units, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-78, PLAN-CL-77, PLAN-CL-11, PLAN-CL-32, PLAN-CL-34
- PLAN-CL-11 is an edge because deliverable 5 changes the drafts and the register item of PLAN-CL-05, PLAN-CL-06, PLAN-CL-10 and PLAN-CL-11.
- PLAN-CL-32 is a hard edge (grilling pass 4, B-27): deliverable 5 changes the decision-log record and its codec, which PLAN-CL-32 builds. Since grilling pass 5 (L-8) it is redundant (reached through PLAN-CL-34 → PLAN-CL-33 → PLAN-CL-32) and kept as an explicit statement of the record's owner.
- PLAN-CL-34 is a hard edge (grilling pass 5, L-8): deliverable 5 changes the writer of the decision-log `after_chat`, PLAN-CL-34 deliverable 1's answer transaction in `DecisionAnswerEndpoint`; landing after it, this plan's strict codec never meets a boolean written by a later CL-34.
- PLAN-CL-76 is no edge: whichever of the two lands second writes the chat origin on the changes PLAN-CL-76's apply paths make (B-23).
- Waits outside this epic: none. PLAN-V2-23 (old epic: decision engine) has landed (#850) its edits of `QuestionRecord` and `decision-record.schema.json`; deliverable 5 re-reads them at the head of `main`.
- Overlaps with: PLAN-CL-32 and PLAN-CL-33 (decision records and read-back: the `after_chat` change touches the record they own; PLAN-CL-32 lands first), PLAN-CL-76 (the origin on its applied changes, B-23), PLAN-CL-43 (`ReplanRecord`, landed before through PLAN-CL-77's edge), PLAN-CL-10 and PLAN-CL-11 (the draft schemas), PLAN-CL-72 and PLAN-CL-02 (`runtime.worker` and `runtime.launch`; different classes), and PLAN-CL-80 (the narrative's `since_last_turn` is an offer fact on the same task protocol, built after this plan).
- Adjacent to: PLAN-CL-14 (the pause `now` of a paused plan's chat).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-79-chat-context.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
