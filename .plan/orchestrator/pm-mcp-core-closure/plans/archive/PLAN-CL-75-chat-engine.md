# PLAN-CL-75: The chat engine: the subject, the routing to the planning role, the chat identity and the chat states

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
package: chat

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-75-chat-engine.md` and is queued as one row file, `queue/PLAN-CL-75.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-chat.adoc` (new), `pm-core/doc/developer/core-id.adoc` and `core-store.adoc` (extended); ADR directories `pm-workflow/doc/adr/workflow-chat/` (new), `pm-core/doc/adr/core-id/`, `pm-core/doc/adr/core-store/`; the next free number per directory at outline time (R11).
- R12 log message holders: `WorkflowLogMessages` (`de.planmarshall.workflow.log`, prefix `PM_WORKFLOW`) and `CoreLogMessages`, only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

The operator chats with the planning role about a plan, an epic, an epic's decomposition draft or register, a decision, a start's entry, or ended work, and the chat steers the work only through changes the operator accepts. Nothing of the chat exists in the engine at `820d9a5c`: no subject, no routing, no chat identity, no state. This plan builds the engine core every other chat plan stands on: the closed set of chat subjects with the routing of each to its planning role (or the reason chat is offered disabled), the chat identity and the one-open-chat-per-subject rule, the server-side states `chat.open`, `chat.route`, `chat.apply`, `chat.end` and `chat.carried` as primitives with closed outcomes, and the contract of the compiled unit `chat` (called by a state or hosted by its subject) checked against a fixture copy. The unit text, the routes and the endpoints are owed to other repositories.

## Provenance

- PLAN-V2-29 D1 ("Implements ..."): dropped, a statement with no work.
- PLAN-V2-29 D2 (the unit `chat`, called or hosted): deliverable 4, the in-repository share; `chat.pmwf` itself is default-unit content owed to `plan-marshall-mcp`.
- PLAN-V2-29 D3 (routing, disabled with its reason): deliverable 1.
- PLAN-V2-29 D4 (the states): deliverables 2 and 3; the operator waits `chat.turn` and `chat.read-back` and the job state `chat.reply` are unit text, their server work is PLAN-CL-78's and PLAN-CL-76's.
- PLAN-V2-29 D6 (a plan's chat proposes no revision) and D7 (chat as an action, the endpoints): D6 is a negative note, dropped (the proposal window is PLAN-CL-77's); D7's endpoints are routes, owed to `plan-marshall-mcp`, and its availability rule is deliverable 1's disabled-with-reason.
- Package `chat` T3 (data, never instructions; every change through a read-back), T5 (chat as an action): the read-back rule is held by deliverable 3's outcomes; the rest is carried by PLAN-CL-76.

## Deliverables

1. **The subject and the routing (tests first, R10).** (a) Verify first, at the head of `main`: read `ModelCaller`, `QualificationLookup`, `RoleUse`, `RoleComposition` and the specification "Chatting with the Planning Role", _Routing_; say in the progress note how a role is resolved to an effective configuration and how an unqualified role is reported. (b) A closed set of chat subjects (a plan, an epic, the decomposition's draft, an epic's register or one of its items, a decision, a start's entry of a plan or of an epic, an ended plan, an ended epic) is routed to its planning role: a plan to `replan`, an epic and its decomposition and review to `decompose`, a start's plan entry to `refine` and its epic entry to `decompose`, ended work to `replan` for a plan and `decompose` for an epic, a decision a worker asked to the role of the task that asked, and a decision a server rule raised or a quorum escalated to the subject's planning role; a workspace decision a worker asked goes to that role, and one the setup's workflow raised has no planning role. Chat is offered disabled, with the reason, while no configuration of the routed role qualifies (and, for the cases the specification names, while no role exists). Done when: each subject yields its role, and each disabled case yields its reason, shown by a table test that fails at `820d9a5c` (no chat routing exists) with a failing run id; an unqualified role and a qualified one for the same subject are the matched control.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The chat identity and the one-open-chat rule (tests first, R10).** (a) Verify first: read `core.id` (the typed identifiers), the identifier registry rows `chat_id` and `turn_id` and the Runtime Model "The Chat's Routes"; say in the progress note that no store-schema section defines the chat record. (b) `chat_id` (`^chat-[0-9a-f]{16}$`, minted at `chat.open`, random, never reused) and `turn_id` (`^t-[0-9]{4,}$`, at most 32 characters, monotonic within its chat) are typed identifiers `ChatId` and `TurnId` in `core.id`; they replace the private patterns of `pm-core` `QuestionRecord.ChatReference` (`CHAT_ID`, `TURN_ID`, `MAX_TURN_ID`, `QuestionRecord.java:370-388`, shipped by #850), which validates through them, its behaviour and wire form unchanged and its existing tests green; the chat record names its id, its subject (kind and id), the routed role, its scope and its state; `ChatRecordStore` (`pm-core` `core.store`) keeps it keyed by its subject at the location the specification states for the subject's chat (`state-catalogue.adoc` § Transcript, `:173`: a plan's `plans/<plan_id>/chat/`, an epic's `epics/<epic_id>/chat/` of the machine store, a decision's with the decision, an entry's `pending/<entry_id>/chat/`, ended work's beside the archived record), one subject-to-directory mapping that `PLAN-CL-78`'s `ChatTranscriptLocation` reuses rather than repeats (B-20); a subject has one open chat at a time and opening again answers the open one; the chat record is specified in a new store-schemas part of this repository by this plan, its chat-record section only (the section is written with the code that reads it, R05; the turn-record section is `PLAN-CL-78` deliverable 1's, B-19), and carries its schema-parity test. Done when: the grammar accepts and refuses its edge cases, the ids are minted unique, `QuestionRecord.ChatReference` holds no pattern of its own and refuses a malformed chat or turn id through `ChatId`/`TurnId` (its refusal tests pass unchanged), a second open on one subject answers the first, the store keeps one record per subject at that subject's stated location, and the record round-trips and matches its schema, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The chat states as primitives (tests first, R10).** (a) Verify first: read `core.spi.Primitive`, `PrimitiveRegistry` and `PrimitiveOutcome`, and the state table of the specification (`chat.open`, `chat.route`, `chat.apply`, `chat.end`, `chat.carried`). (b) `chat.open` resolves the routed role and mints the chat, answering `opened` or `refused` (the routed role does not qualify or none exists, the reason shown), starts no worker and renders no core; `chat.route` answers `proposal_open` or `no_proposal`; `chat.apply` hands an accepted change to the subject's apply path through a port the subject plans implement (PLAN-CL-76 for an epic, a description and a follow-up start, PLAN-CL-77 for a plan's revision) and answers `queued`, `applied` or `refused` with the finding; `chat.end` and `chat.carried` close the chat as the caller's `ended` or `proposed`. Nothing changes without an accepted proposal, and the operator's messages are never interpreted. Done when: each primitive is registered, declares its closed outcomes and passes the registry's contradiction check, and each outcome is produced from a fixture, shown by tests that fail at `820d9a5c` (the package `workflow.primitive` holds only `package-info`) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The unit contract: called or hosted (tests first, R10).** (a) Verify first: read `UnitType`, `ProductRegistries`, `CallGraphExpansion`, `Phase` and the specifications "Workflow Definition Units" and "Reusable Sub-Workflows"; say in the progress note which of the rules below the engine and the verifier already carry, and name the type that carries a task kind and its class (at `5e1cef34` `QueueTaskRecord.Kind` holds `work` and `consultation` only and `TaskClass` is set per record at creation, `queue-task.schema.json:14`; no catalogue of task kinds with their class is located): if a carrier exists, the declaration goes there; if none does, this deliverable adds the member that carries the kind `chat-reply` with its class to the type the outline names, with its schema and parity test where the type has one (B-21). (b) Against a fixture copy of `chat.pmwf` (the default copy is `plan-marshall-mcp`'s): the unit is compiled only and never designable; a chat called by a state (`decision.chat`, `start.chat`, `start-epic.chat`, `decomposition.chat`, `review.chat`) stands on the call stack, carries the caller's phase and exits `ended` or `proposed`; a hosted chat is an instance with its own state that never moves its subject's current state and never stands on its call stack, one at a time per subject; the task kind `chat-reply` is declared of class `read_only` (this deliverable is the single owner of that declaration; PLAN-CL-79 builds the writer-role narrowing, the advisory-set refusal and the chat-skill rule on it). Documentation: the developer guide and the package's closing note. Done when: a called chat reports the phase it is called in, a hosted chat leaves its subject's state and call stack untouched, a second hosted chat on one subject is refused, a designable `chat` unit is refused, and the task kind `chat-reply` reads as class `read_only`, each shown by a test that fails at `820d9a5c` where it is not already built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the chat worker and its context (PLAN-CL-79), the turns, the turn-record section, the transcript store and its resolver (PLAN-CL-78, which reuses this plan's subject-to-directory mapping), the apply paths and the rules and refusals of the transcript's locations (PLAN-CL-76), a plan's revision (PLAN-CL-77), the narrative (PLAN-CL-80), the `chat.pmwf` text, the routes and the endpoints.
- **Owed outside (recipients):** the default unit `chat.pmwf` and its drift test (`plan-marshall-mcp` `default-units-and-drift-tests`); the `.../chat` routes and the operator endpoints of Chat on a plan, an epic, a decision, a start and ended work, with their error codes (`plan-marshall-mcp`, assembly); the chat skill's content (`plan-marshall-mcp`); the clients' chat views (`pm-mcp-clients`).
- **Operator decisions still owed (R07):** none (the part that holds the chat and turn records is settled by the delegated decision below).
- **ADR rule (R11):** one ADR per design decision (the subject set and its routing table; the hosted chat's lock); the next free number per directory at outline time, never assumed.
- Data, never instructions: the chat's context gives the role its subject as data, an untrusted item stays marked untrusted, and the operator's messages are not interpreted.
- The server never starts a chat; a chat is the operator's act.
- Format versions stay 1 (R13). Quality must not fall; no new hand-written double (EasyMock); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the chat and turn records get a new store-schemas part with the next free number; PLAN-CL-78 and PLAN-CL-80 extend it (~80 %).
- Orchestrator (2026-12-11, grilling pass 3, B-7, ~85 %): deliverable 4 owns the declaration "task kind `chat-reply` is of class `read_only`"; PLAN-CL-79 deliverable 2 no longer declares it and builds the writer-role narrowing, the advisory-set refusal and the chat-skill rule on it.
- Orchestrator (2026-12-11, grilling pass 4, B-19, ~80 %): deliverable 2 writes only the chat-record section of the new store-schemas part; `PLAN-CL-78` deliverable 1 writes the turn-record section into it.
- Orchestrator (2026-12-11, grilling pass 4, B-20, ~70 %): deliverable 2's `ChatRecordStore` keeps the chat record keyed by its subject at the location the specification states (`state-catalogue.adoc:173`); `PLAN-CL-78`'s `ChatTranscriptLocation` reuses that one subject-to-directory mapping.
- Orchestrator (2026-12-11, grilling pass 4, B-21, ~70 %): deliverable 4's verify-first names the type that carries the task kind `chat-reply` and its class; if none exists, deliverable 4 adds that member.
- Operator (2026-12-11, grilling pass 3, I10): deliverable 2's `ChatId` and `TurnId` replace the private patterns of `QuestionRecord.ChatReference` (shipped by #850); the question record keeps its shipped `afterChat` + `chat` pair.

## Claim Labels

- OBSERVED: no class of `pm-*/src/main` models a chat: the `chat` matches of a path query are the entry directory (`PendingEntryStore.CHAT`), `QuestionRecord.Answer.afterChat` with its `chat` member `QuestionRecord.ChatReference` (shipped by #850; private `CHAT_ID`/`TURN_ID` patterns and `MAX_TURN_ID = 32`, `QuestionRecord.java:370-388`), and comments; `workflow/primitive/` holds `package-info.java` only; `core.spi` holds `Primitive`, `PrimitiveRegistry` and the other SPI types.
  - verdict: corroborated | checked_at: 7cee5befe | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: no chat class in pm-*/src/main; QuestionRecord ChatReference :370-388 (CHAT_ID, MAX_TURN_ID); workflow/primitive holds package-info only; no workflow/chat
- OBSERVED: the routing seam exists: `ModelCaller` (`:57`, `:70`), `QualificationLookup.qualifiedForm` (`QualificationLookup.java:23-33`), `RoleUse`, and the default roles `refine`, `replan` and `decompose` are `read_only` (`model-work/01-roles-and-configuration.adoc:176-202`).
  - verdict: corroborated | checked_at: 7cee5befe | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ModelCaller :57 and call :70; QualificationLookup.qualifiedForm :33 (interface :23-33), citation corrected; refine, replan, decompose read_only at 01-roles :176-202
- OBSERVED: the specification names the states and their outcomes (`state-catalogue.adoc:179-227`) and the identifiers (`identifiers/02-registry-stores-to-web.adoc:96-108`); no part of `doc/specification/store-schemas/` defines a chat record or a turn record (a text query for `chat_id` there finds only the re-planning and decision references).
  - verdict: corroborated | checked_at: 7cee5befe | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: state-chat.open :179 to chat.end :227; identifiers 02 :96-108; chat_id found only in re-planning and decision refs of store-schemas
- OBSERVED: `Phase.java:24` and `CallGraphExpansion.java:44` already say a chat carries the phase of the frame that calls it; `history-line.schema.json` names a chat among the called sub-workflows.
  - verdict: corroborated | checked_at: 7cee5befe | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: Phase.java:24 (citation corrected) and CallGraphExpansion.java:44; history-line.schema.json names chat
- HYPOTHESIS: the hosted-instance rule (an instance with its own state that never stands on the call stack) is built for entity units and extends to a chat without an engine change (verify-first, D4(a): `WorkflowEngine`, `EntityAddress`, `InstanceHeaderReader`).
- HYPOTHESIS: the chat code belongs in a new package `workflow.chat` with the primitives in `workflow.primitive`, and the identifiers in `core.id` (verify-at-outline against `workflow-model.adoc` and `core-id.adoc`).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatSubject.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatRouting.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatUnitContract.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/package-info.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/ChatOpenPrimitive.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/ChatRoutePrimitive.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/ChatApplyPrimitive.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/ChatEndPrimitive.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/id/ChatId.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/id/TurnId.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatRecord.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatRecordCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatRecordStore.java` (new; keyed by subject, B-20)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ChatRecordStoreTest.java` (new)
- HYPOTHESIS: the carrier of a task kind's class, with its schema and parity test (the type named at the outline; changed only if deliverable 4 finds no carrier, B-21)
- HYPOTHESIS: `pm-core/src/main/resources/de/planmarshall/core/store/chat-record.schema.json` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatRoutingTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/ChatPrimitivesTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatUnitContractTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ChatRecordSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/id/ChatIdTest.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/QuestionRecord.java` (`ChatReference` validates through `ChatId`/`TurnId`)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/QuestionRecordRefusalsTest.java` (the chat-reference refusals; the test class at outline time)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/ModelCaller.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/RoleUse.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-model.adoc`, `pm-core/doc/developer/core-id.adoc`, `pm-core/doc/developer/core-store.adoc`
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-chat.adoc` (new)
- HYPOTHESIS: `doc/specification/store-schemas/19-chat-records.adoc` (new; a new part with the next free number at outline time, per the delegated decision of 2026-12-10)
- OBSERVED: `doc/specification/state-catalogue.adoc`
- OBSERVED: `doc/plans/chat.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: the generated listings `doc/log-messages/pm-workflow.adoc` and `doc/log-messages/pm-core.adoc`, regenerated by the holder test (R12), only where a record is added

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/profile/`, the `.pmwf` default units, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-40
- Waits outside this epic: none. The old epic's decision engine (PLAN-V2-23) has landed (#850) its edits of the decision record and `core.store`; this plan adds new store files only and routes a decision by its record's raiser, re-read at the head of `main` (verify-first, D1(a)).
- Overlaps with: PLAN-CL-76, PLAN-CL-77 and PLAN-CL-78 build on this plan's subject, ids and primitives; none starts before it lands. PLAN-CL-78 and PLAN-CL-76 both add records beside `ChatRecord` in `core.store`; PLAN-CL-78's `ChatTranscriptLocation` reuses `ChatRecordStore`'s subject-to-directory mapping (B-20) and writes the turn-record section into the store-schemas part this plan creates (B-19).
- Adjacent to: PLAN-CL-40 (the phase sub-workflows and the call-stack phase); `chat-plan-revision` (PLAN-CL-77) closes a plan's apply path.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-75-chat-engine.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
