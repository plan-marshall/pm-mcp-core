# PLAN-CL-78: The chat's reply as it is written: the turns, the streamed reply, stop, and writing on while a proposal is open

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
package: chat-reply-stream

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-78-chat-reply-stream.md` and is queued as one row file, `queue/PLAN-CL-78.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-chat.adoc` (PLAN-CL-75) and `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-workflow/doc/adr/workflow-chat/` and `pm-core/doc/adr/core-store/`; the next free number at outline time (R11).
- R12 log message holders: `WorkflowLogMessages` and `CoreLogMessages`, only where a deliverable needs a log record (a reply's text is never logged).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

A chat's transcript is a list of turns: the operator's messages, the role's replies, and (PLAN-CL-80) the runtime's notices. This plan builds the turn record and its pages, the transcript store with the one resolver of where each subject's transcript lives (`core.store`; its rules and refusals are PLAN-CL-76's tests), the operator's message recorded as its own turn before any reply, the reply written into its turn as the worker's activity comes (secrets masked, steps derived from the activity, the turn replaced by the submitted reply at its end), the link `stop` that ends the reply's job, the failed reply with its reason and the bound that ends a too long one, and the operator writing on while a proposal is open, with the replacement of an open proposal within one chat and the refused accept of a replaced proposal for every subject. The worker that produces the activity is PLAN-CL-79's; this plan is proven against a fixture activity and a fixture reply job.

## Provenance

- Package `chat-reply-stream` T1 (the operator's message as its own turn, the idempotency of `client_turn_id`) and T6 (the turns read in pages): deliverable 1, with the transcript-location resolver moved here from PLAN-CL-76 (grilling pass 3, I12).
- Package T2 (the reply written into its turn from the worker's activity): deliverable 2.
- Package T3 (stop) and T5, first half (a failed reply, the bound `too_long`): deliverable 3.
- Package T4 (writing on while a proposal is open) and T5, second half (a new proposal replacing the open one): deliverable 4.
- Documentation (the turn record's section, written by this plan's deliverable 1 into the store-schemas part PLAN-CL-75 creates with its chat-record section; the developer guide, the package closing): folded into the deliverables (R06; grilling pass 4, B-19).
- Left out by the package and owed outside: the routes, the events on the streams and the `202` answer of the daemon (`plan-marshall-mcp`); the client contract and the mock runtime (`pm-mcp-clients`).

## Deliverables

1. **The turn record, the operator's message and the pages (tests first, R10).** (a) Verify first, at the head of `main`: read PLAN-CL-75's `ChatRecord` and the store-schema part it wrote, `ActivityEntry` and the journal, the specification "The Reply as It Is Written" and the chat routes "A message" and "Reading", and the timeouts "Chat Transcript Page", the specification "Transcript" (the locations per subject, `state-catalogue.adoc:173`) and `PendingEntryStore.chatDirectory`; say in the progress note whether PLAN-CL-75 has landed and what the chat record holds. (b) A turn is `turn_id`, `kind` (`message`, `reply`, and the notice kind PLAN-CL-80 adds), status, `format` (`plain`, or `markdown` for the role's reply only), `untrusted`, `model`, `steps` and `refs`; the operator's message is recorded as its own turn when `message` is taken and its id is the answer of the request, before any reply is started; a repeat with the same `client_turn_id` records nothing and answers the first turn's id; the operator's messages and every untrusted item are always `plain`; the transcript reads in pages of at most 50 turns, older turns by a `before` cursor. The transcript store (`ChatTranscriptStore`) finds a chat's transcript through one transcript-location resolver in `pm-core` `core.store` beside it (Operator (2026-12-11, grilling pass 3, I12)): it maps a chat subject (plan, epic, decision, entry, ended work) to its directory in the machine store; the rules and refusals of that mapping (each subject's location, the refusal of a location below an epic ledger, no transcript readable as a source or task input) are PLAN-CL-76 deliverable 1's, tested against this class; this deliverable builds the class on the one subject-to-directory mapping of PLAN-CL-75's `ChatRecordStore` (reused, never a second mapping; B-20) and the store's own use of it. This deliverable writes the turn record's section into the store-schemas part PLAN-CL-75 created with its chat-record section (B-19). Done when: each member round-trips and matches its schema and the turn-record section, the message is recorded before the reply, a repeated `client_turn_id` records one turn, a markdown message of the operator is stored `plain`, a page boundary and the cursor are exact, and the transcript store writes and reads a plan's transcript at the location the resolver gives, the same directory `ChatRecordStore` keeps the plan's chat record in, each shown by a test that fails at `820d9a5c` (no turn record exists) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The reply written into its turn (tests first, R10).** (a) Verify first: read `ActivityEventMapper`, `WorkerActivityPump`, `SecretRedactor` and the harness profile's worker-activity section; say which activity events carry a piece of the reply. (b) `pm-workflow` cannot depend on `pm-runtime`: `ChatReply` takes the reply pieces through a `core.spi` sink that `pm-workflow` implements (or as values handed in; name and shape at outline), fed by the assembly from `WorkerActivityPump` and `ActivityEventMapper` (owed outside; L-10). While `chat.reply` runs, each piece of the worker's reply is appended to its turn in order and announced, each derived step (a tool call, a read of a resource) is a step of the turn as a message key and never the model's words, a secret split across two pieces is masked in both the stored turn and its announcement, and at the end the turn is replaced by the reply the worker submitted. Done when: pieces append in order, a secret split across two pieces is masked in the turn and in the announcement, steps are message keys, and the turn is replaced by the submitted reply, each shown by a test over a fixture activity fed through the sink that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Stop and a failed reply (tests first, R10).** (a) Verify first: read the job-state rules of the Workflow DSL ("Workflow Definition Units") and the `chat.reply` state of the state catalogue; say how a job state takes `cancelled`. (b) The link `stop` is offered while `chat.reply` runs and ends the reply's job (the state takes `cancelled`, the worker is stopped, not only the text kept; `core.spi.JobStarter` has no cancel, so the stop is asked through a `core.spi` port declared here, name at outline, that the assembly wires to the worker stop, owed outside; L-10) and the text so far is kept with the status `stopped`; a reply that ends `infeasible` or `lost` keeps its text so far with the reason; a reply longer than the chat reply bound (64 KiB) ends its job and the turn is `failed` with `too_long`, its text so far kept. Done when: stop ends the job (the stop port asserted with EasyMock) and keeps the text `stopped`, `infeasible` and `lost` keep theirs with the reason, and a reply over the bound ends the job and fails the turn `too_long`, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **Writing on while a proposal is open (tests first, R10).** (a) Verify first: read the `chat.read-back` state and its outcomes in the state catalogue and PLAN-CL-75's `chat.route`. (b) In `chat.read-back` the operator may `message` (the message is a turn; the open proposal stays open and the next reply may replace it) or `end` (the open proposal is dropped, nothing applied); a new proposal of the same chat replaces the chat's open one (`replaced`, `state-catalogue.adoc:140`, "of the same chat"); an accept naming a replaced proposal is refused `conflict` (`state-catalogue.adoc:215`: "one that names a replaced proposal is refused `conflict`"), while its `reject` is taken. This deliverable is the single owner of the within-chat replacement and the refused accept of a replaced proposal, for every subject (a plan, an epic, a draft, an item, a decision, a start, ended work); PLAN-CL-77's proposal window consumes it and adds only a plan's queued-revision `conflict` (H28 as restated by grilling pass 5, M1), and PLAN-CL-80 builds the states, their notices and the instance-version `conflict` at accept. Done when: `message` keeps the proposal open, `end` drops it, a new proposal of the same chat replaces the open one (state `replaced`), and an accept naming the replaced proposal is refused `conflict`, for a plan's chat and for at least one other subject (an epic's), each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the chat worker, its context and the origin members (PLAN-CL-79), the notice turn and the lines (PLAN-CL-80), the apply paths and the rules and refusals of the transcript locations (PLAN-CL-76), the queued-revision `conflict` and the pause of a plan's window (PLAN-CL-77), the routes, events and the `202` answer.
- **Owed outside (recipients):** the routes `message`, `stop`, `end`, the transcript read and the chat events (`plan-marshall-mcp`); the wiring of the worker pump to the chat reply's sink and of the worker stop to the chat reply's stop port (`plan-marshall-mcp`, assembly; L-10); the client contract, the mock runtime and the views (`pm-mcp-clients`); the `chat-reply` task kind's registration at the assembly.
- **Operator decisions still owed (R07):** none.
- Operator (2026-12-11, grilling pass 3, I12): deliverable 1 also builds the transcript-location resolver in `pm-core` `core.store` beside `ChatTranscriptStore`; its rules and refusals are owned by PLAN-CL-76 deliverable 1's tests.
- Orchestrator (2026-12-11, grilling pass 3, B-12, ~85 %): deliverable 4 is the single owner of the within-chat replacement and the refused accept of a replaced proposal, for every subject; PLAN-CL-77 deliverable 1 adds only the queued-revision `conflict` at accept (H28 as restated by grilling pass 5, M1) and the pause, PLAN-CL-80 deliverable 4 the states and the instance-version `conflict` at accept (grilling pass 5, L-3).
- Orchestrator (2026-12-11, grilling pass 5, L-10, ~70 %): deliverable 2 takes the reply pieces through a `core.spi` sink that `pm-workflow` implements and deliverable 3 asks for the worker stop through a `core.spi` port (EasyMock); the assembly wires both, owed to `plan-marshall-mcp`.
- Orchestrator (2026-12-11, grilling pass 4, B-19, ~80 %): deliverable 1 writes the turn-record section into the store-schemas part PLAN-CL-75 creates; PLAN-CL-75 writes only the chat-record section.
- Orchestrator (2026-12-11, grilling pass 4, B-20, ~70 %): `ChatTranscriptLocation` reuses the subject-to-directory mapping of PLAN-CL-75's `ChatRecordStore` (the location `state-catalogue.adoc:173` states) and defines no second one.
- **ADR rule (R11):** one ADR per design decision (the turn record's members; the masking window across pieces; the transcript-location resolver); the next free number per directory at outline time, never assumed.
- A reply's text is never logged or audited; the operator's messages are not interpreted; an untrusted item stays marked untrusted and `plain`; a model's words never become a step key.
- Format versions stay 1 (R13). Quality must not fall; no new hand-written double (EasyMock); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: no turn record, `client_turn_id`, `too_long` reason, or `chat-reply` kind exists in `pm-*/src/main` (path query at `820d9a5c`); `ActivityEventMapper` and `WorkerActivityPump` exist in `pm-runtime/.../runtime/worker/` and `SecretRedactor` in `pm-core/.../queue/SecretRedactor.java`.
- OBSERVED: the bounds are 50 turns per page and a reply of at most 64 KiB (`timeouts/02-runtime-leases-operator-web.adoc:382-386`); the turn id grammar is `^t-[0-9]{4,}$` (`identifiers/02-registry-stores-to-web.adoc:96-108`).
- HYPOTHESIS: PLAN-CL-75 will have written the chat record, its `ChatRecordStore` and the store-schema part with the chat-record section; this plan adds the turn-record section to that part (B-19) and builds its resolver on the store's mapping (B-20) (verify-first, D1(a)).
- HYPOTHESIS: `SecretRedactor` masks a secret spanning two pieces only with a carry-over window the redactor does not have today (verify-first, D2(a): read `SecretRedactor` for a streaming form).
- HYPOTHESIS: the reply worker's activity can be fixture-driven without the chat worker (`WorkerActivityPump` takes a journal) so this plan does not wait for PLAN-CL-79 (verify-first, D2(a)).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatTurn.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatTurnCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/resources/de/planmarshall/core/store/chat-turn.schema.json` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatTranscriptStore.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatTranscriptLocation.java` (new; the transcript-location resolver, I12)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatReply.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the chat reply's piece sink and its stop port (new; names at outline, L-10)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatReadBack.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ChatTurnCodecTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ChatTurnSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ChatTranscriptStoreTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ChatTranscriptLocationTest.java` (new; PLAN-CL-76 adds the rule and refusal tests)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/queue/SecretRedactorTest.java`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReplyTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReadBackTest.java` (new)
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-chat.adoc` (created by PLAN-CL-75)
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- HYPOTHESIS: `doc/specification/store-schemas/19-chat-records.adoc` (created by PLAN-CL-75 with the chat-record section, number as landed; the turn-record section added here, B-19)
- OBSERVED: `doc/plans/chat-reply-stream.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/log/CoreLogMessages.java` [append]
- OBSERVED: the generated listings `doc/log-messages/pm-workflow.adoc` and `doc/log-messages/pm-core.adoc`, regenerated by the holder test (R12), only where a record is added

Not surface (R19): `pm-runtime/.../runtime/worker/` (read only), the chat record (PLAN-CL-75), the `.pmwf` default units, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-75
- Waits outside this epic: none.
- Overlaps with: PLAN-CL-76 (it builds on this plan's transcript-location resolver and adds its rules and refusals with their tests in the same `core.store` class, so PLAN-CL-76 runs after this plan), PLAN-CL-77 (proposal records; the proposal is part of a turn and its record is this plan's `ChatTurn`: PLAN-CL-77 builds on this plan and consumes deliverable 4's replacement rule in its proposal window, Operator decision (2026-12-11, grilling G6)), PLAN-CL-79 (the chat worker whose activity this plan's reply consumes; this plan is tested on a fixture, PLAN-CL-79 wires the real worker) and PLAN-CL-80 (adds the notice kind and `lines[]` to the same turn record and schema: PLAN-CL-80 runs after this plan).
- Adjacent to: PLAN-CL-80 (its proposal states read this plan's replacement as `replaced`).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-78-chat-reply-stream.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
