# PLAN-CL-80: The subject's narrative in the chat: the lines, the notice turn, `since_last_turn`, the queued revision and the proposal states

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
package: chat-narrative

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-80-chat-narrative.md` and is queued as one row file, `queue/PLAN-CL-80.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-chat.adoc` (PLAN-CL-75) and `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-workflow/doc/adr/workflow-chat/` and `pm-core/doc/adr/core-store/`; the next free number per directory at outline time (R11). No `pm-runtime` code changes here (B-29).
- R12 log message holders: `WorkflowLogMessages` and `CoreLogMessages`, only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

While the operator chats, the subject keeps moving: tasks finish, a decision is taken, a plan leaves the window in which it can still be revised. This plan makes the chat tell it. It builds the closed catalogue of narrative lines derived from the subject's events (never a model's words), the notice turn that carries the lines between two replies, the offer fact `since_last_turn` that tells the role what happened since its last turn, the lines read from a point on for the history of a plan and an epic, the lapse and the restart behaviour of the plan's `queued_revision`, and the proposal states `lapsed`, `refused` and `conflict` with the notices that tell them and the instance-version `conflict` at accept. The turns and the within-chat replacement are PLAN-CL-78's, the worker PLAN-CL-79's, the apply, the full `queued_revision` member with its decision-chat set and the queued-revision `conflict` at accept PLAN-CL-77's.

## Provenance

- Package `chat-narrative` T1 (the narrative lines) and T2 (the notice turn): deliverable 1.
- Package T3 (the offer fact `since_last_turn`) and T4 (the lines read from a point on): deliverable 2.
- Package T5 (the queued revision in the plan's status): deliverable 3, limited to the lapse and the restart behaviour; the member itself, with `chat_open` derived on read, is written in full by PLAN-CL-77 deliverable 2 (grilling pass 3, B-13), and its set by a decision's chat by PLAN-CL-77 deliverable 3 (grilling pass 5, L-6).
- Package T6 (`lapsed`, `refused` and `conflict`): deliverable 4, the states, their notices and the instance-version `conflict` at accept (grilling pass 5, L-3); the within-chat replacement rule is PLAN-CL-78 deliverable 4's and the queued-revision `conflict` at accept PLAN-CL-77 deliverable 1's (grilling pass 3, B-12; M1).
- Left out by the package and owed outside: the routes of `pm://plan/{plan_id}/history{?since}` and `pm://epic/{epic_id}/history{?since}` and the events that carry a notice turn, a proposal's state and a queued revision (`plan.revision_queued`) (`plan-marshall-mcp`); the client contract, the folded lines, the status cards and the marks of a queued revision (`pm-mcp-clients`).

## Deliverables

1. **The narrative lines and the notice turn (tests first, R10).** (a) Verify first, at the head of `main`: read the subject's events (`CompositionEvent`, the plan history and the epic ledger events), PLAN-CL-78's `ChatTurn` and its schema, and the specification "The Subject's Narrative" with its `chat.line.*` catalogue; say in the progress note which events are in the catalogue and which are left out or context only. (b) A narrative line is `{key, args, refs, at}`, its key from the closed catalogue `chat.line.*`, derived from a subject event and never from a model's words or untrusted text; each key has exactly one event, an event outside the catalogue yields no line; lines arising together between two replies are written as one notice turn with `lines[]`, a line arising during a reply is held and written after the reply ends. Done when: each key is derived from its event, none from a left-out or context-only event, no line carries model or untrusted text, lines arising together are one notice turn, and a line arising during a reply is written after it, each shown by a test that fails at `820d9a5c` (no catalogue exists) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **`since_last_turn` and the history read from a point on (tests first, R10).** (a) Verify first: read the task protocol's offer ("Since the Last Turn"), the offer structure of `workflow.hypermedia`, the plan's history ("The Plan's History") and the epic's history reading; say where an offer fact is composed. (b) `SinceLastTurn` in `pm-workflow` composes `since_last_turn`: exactly the lines and the outcomes of the chat's own proposals after the generation's previous-turn point, which the caller passes in as a value (none on a generation's first turn, where the value is absent); the offer of a chat's turn carries it, the assembly passing the point from the generation and placing the composed value in the offer (owed to `plan-marshall-mcp`; no `pm-runtime` class changes, B-29); the history of a plan and of an epic is read from a point on (`since`) and equals the lines written. Done when: `since_last_turn` holds exactly the lines and proposal outcomes since the previous turn, is absent on the first turn, and the history from a point equals the lines written, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The queued revision's lapse and restart (tests first, R10).** (a) Verify first: read PLAN-CL-77's `queued_revision` member (written in full by its deliverable 2: `chat_id`, `turn_id`, `subject: {kind, id}`, `applies`, `chat_open` derived on read; set for a decision's chat by its deliverable 3), `WorkflowStatusCodec`, `status.schema.json` and the specification "A Proposal's States" and "Revision from a Chat"; say what PLAN-CL-77 built and confirm it set the member through `chat.apply`, for a plan's chat and a decision's chat, and cleared it at the apply and at a refusal at its boundary. (b) This deliverable builds only what PLAN-CL-77 did not: the member is cleared when the revision lapses, and it is kept across a restart (for a plan's chat and a decision's chat alike). The set of the member by a decision's chat (`subject.kind` `decision`), and the refusal `conflict` of its accept while another revision of the plan is queued, are PLAN-CL-77 deliverable 3's (grilling pass 5, L-6, M1); their states are told by deliverable 4. It changes neither the member's shape nor its codec. Done when: the member is cleared at a lapse and survives a restart, each shown by a test that fails at `820d9a5c` with a failing run id; the plan-chat and decision-chat sets, the clearing at the apply and at a boundary refusal, and `chat_open` derived on read are cited from PLAN-CL-77's tests, not re-built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **`lapsed`, `refused` and `conflict` (tests first, R10).** (a) Verify first: read PLAN-CL-77's apply and window, `chat.read-back` and `chat.apply` in the state catalogue, and the instance version of a plan (`InstanceHeaderReader`; `WorkflowStatus.instanceVersion`, `WorkflowStatus.java:81`, checked at `:622`); say how a plan's version moves. (b) This deliverable builds the states and their notices, and owns the instance-version check at accept (L-3); the within-chat replacement rule is PLAN-CL-78 deliverable 4's and the queued-revision `conflict` refusal at accept PLAN-CL-77 deliverable 1's, consumed here and not re-built. A proposal open or accepted when the plan leaves the revision window is `lapsed`; an accepted revision that fails its guards again at its boundary is `refused`, and where both hold `lapsed` wins; an accept naming a plan's proposal made against an older instance version than the plan's current one is refused `conflict` with its notice, the proposal staying visible to be rejected (`state-catalogue.adoc:140`; `phase-workflows/08-dynamic-re-planning.adoc:133`); a refusal by PLAN-CL-77's queued-revision rule (a revision's accept, from any chat, the same chat and a decision's chat included, while another revision of that plan is queued) is recorded as the state `conflict` and told by its notice (Operator (2026-12-11, grilling pass 5, M1)); a proposal replaced within one chat (PLAN-CL-78's rule) has the state `replaced`, never `conflict`, and an accept naming it is refused `conflict` (PLAN-CL-78 deliverable 4, `state-catalogue.adoc:215`; L-2); another subject's proposal that its subject's changes overtook is refused by its own path's checks with the finding and never `conflict`, tested through PLAN-CL-75's `chat.apply` subject port with an EasyMock subject path that refuses with a finding (no edge to PLAN-CL-76; L-20); each state is told by a notice turn. Done when: each of the six behaviours (both `lapsed` triggers, `refused`, `conflict` for an older instance version at accept, the `conflict` state and notice of PLAN-CL-77's queued-revision refusal, the replaced proposal's state `replaced` and never `conflict` with its accept refused `conflict` as PLAN-CL-78 builds it, and the other subject's refusal through the EasyMock subject path that is not `conflict`) is shown by a test that fails at `820d9a5c` with a failing run id, and `lapsed` winning over `refused` is shown by a test of the both-hold case.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. The reply's masking holds what the redactor cannot mask and flushes no secret prefix (tests first, R10, R19, R20; security). From the PLAN-CL-78 landing (`landings/PLAN-CL-78.md`, #1067, merge `8dc2b736e`), each re-read at the merge: (a) the credential-quote hold only delays a multi-line quoted credential: `SecretRedactor` masks the first line of a quoted assignment and at most one line end of a quoted flag value, so a credential over two or more line ends (three or more for a flag) has its later lines released unmasked after the quote closes, in the turn and the delta (`ChatReply.java:444`); the hold's label set `CREDENTIAL_LABELS` (`:72`) is a closed list matched on the whole word, while the redactor matches the label as a word suffix, so `client_secret`, `github_token`, `accesstoken`, `authtoken`, `clientsecret` and `otp` are never held; the hold's whitespace test mixes `SecretRedactor.isWhiteSpace` with `Character.isWhitespace` (`:353`, `:358`) and a no-break space defeats it; (b) `flushMasked` (`:327`), used by `stop()`, `failed()` and `failTooLong()`, stores the whole raw tail, including the held trailing token and an open credential quote, and adds only `redactCutTokenTail`, `redactCutUrlHead` and `redactKeyBlockTail`: a stop or failure mid-token leaves a prefix of any secret that has a minimum length (a Bearer value under 8 characters, a `key=value` value under 4, a bare `sk-` under 12), the same at the 64 KiB cut, and `ChatReplyTest` pins it with a 300-character token; ADR `workflow-chat/003` says the held part is never stored and is stale in two places (a compile-time window constant that does not exist; the held part); (c) `stable.startsWith(emitted)` returns silently on a mismatch (`:293`), so the stream freezes for the rest of the reply with the stored text stale (`Authorization: Bearer ` with a trailing space; a PEM header released token by token), and `ChatReplyTest:126` passes only because `submitted()` replaces the text: the tail deltas are asserted; (d) `escapeEnd` treats an ESC that `stripAnsi` does not strip as incomplete forever (`ESC ( B`, `ESC 7`, `ESC c`, a byte of 0x80 or above, an OSC with an inner ESC not followed by a backslash), so every later piece is held and the reply can end `too_long`: the hold and the stripper agree. Each fix is shown by a test that fails first for a behaviour reason; the redactor's own multi-line gap is closed in `SecretRedactor` where the fix belongs, not only compensated in the hold.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. The reply stream's remaining clauses, the package close and the register rows (tests first, R08, R10; documentation with its tests). From the PLAN-CL-78 landing: (a) the spec says the reply is not cut to the activity's bound, but `ChatReplySink.accept` takes `ActivityEntry`, whose text the mapper already cut to 2000 code points (`ActivityEventMapper.java:141-148`, `ActivityEntry.TEXT_BOUND`); `ChatReply` ignores `truncated()`, `attempt` and `seq`, joins the cut pieces, loses the rest of a longer text event, and a secret across the cut leaves a prefix glued to the next piece (`ChatReply.java:176`): the sink takes the values it needs (the spec allowed values handed in) or the cut is stated and the clause is owed with a register row, decided at the outline and recorded in an ADR; (b) the package close: the row `chat-reply-stream` of `doc/plans/README.adoc:133` keeps `link:chat-reply-stream.adoc[...]` and `doc/plans/chat-reply-stream.adoc` still exists (Project Setup, Planning the Work: a `done` row keeps no link and the package file is deleted, the row stays); the landing also removed `chat-reply-stream (the turns and their ids)` from the chat-context dependency cell, which a `done` row must keep so the dependency still resolves; (c) the owed items the landing says are registered in `doc/plans/owed-outside.adoc` are not (the file is not in the merge): stop durability and the reconciliation of an orphaned `streaming` turn (`streamingReply()` has no reader; a crash between the stop and the persist leaves the turn streaming forever; a failed directory force after the rename throws although the file was replaced, and a retry asks the stop port twice), recovery after a failed directory force, the activity truncation bound, proposal persistence (`ChatReadBack` keeps the proposals in memory, and the spec line that a proposal is a turn of its own is unbuilt), operator-message masking (the operator's message is stored verbatim at `ChatTranscriptStore.java:107`), the worker-pump and worker-stop wiring; each is a row with its recipient; (d) the tests the landing lacks: `accept`, `submitted` and `stop` after `stop()`, after `failed()` and after an answer are ignored (only the `too_long` case is tested), the `Refused` path of the stop port (the turn stays unchanged), the codec cases (a non-string or null text, content after the document, out-of-order turn ids at `ChatTranscriptStore.java:386`, the `IllegalStateException` of `writeTurn`), and the codec tests of `ChatTurnCodecTest` are parameterized (five and seven cases); `ChatReadBack` states `APPLIED`, `REFUSED` and `LAPSED` are produced or removed, and `ChatRoutePrimitive` is wired to `openProposal()` or its owed row says so; (e) the red-first evidence was compile-only for D1 to D4 and the hardening commits carry none: the pull request names, per clause, a test that fails for a behaviour reason on the base.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- A credential over three line ends is masked in every line in the turn and the delta; each of the six labels is held; a stop, a failure and the 64 KiB cut leave no prefix of a secret in the stored text (a Bearer value of 7 characters, a `key=value` of 3, a bare `sk-`); the stream does not freeze on a prefix that is re-masked differently, with the tail deltas asserted; an ESC the stripper does not strip does not hold the stream; `SecretRedactor.isWhiteSpace` has its own test. Each clause has a test that fails when the behaviour it names is removed, with a matched control, and ADR `workflow-chat/003` states what the code does.
- The reply is not cut at the activity bound, or the cut is stated in an ADR and registered owed with its recipient. The README row `chat-reply-stream` is `done` with no link, its dependency cell is restored, and `doc/plans/chat-reply-stream.adoc` is deleted. `doc/plans/owed-outside.adoc` holds a row with a recipient for each item of (c). The post-terminal guard, the `Refused` stop path and the codec cases each have a test that fails when the behaviour it names is removed, with a matched control. The pull request names the behaviour-failing test of each deliverable of PLAN-CL-78.

## Standing Constraints

- **Out of scope:** the turns, the reply and its stream, and the within-chat replacement with the refused accept of a replaced proposal (PLAN-CL-78), the worker, the core and the origin (PLAN-CL-79), the proposal window, the queued-revision `conflict` at accept, the apply and the full `queued_revision` member with its plan-chat and decision-chat sets (PLAN-CL-77), the routes, the events and the clients' views.
- **Owed outside (recipients):** the history routes and the events that carry a notice turn, a proposal's state and `plan.revision_queued`, and the placing of `since_last_turn` in a chat turn's offer with the generation's previous-turn point (`plan-marshall-mcp`); the client contract, the folded lines, the status cards and the marks of a queued revision (`pm-mcp-clients`); the message texts of the `chat.line.*` keys in the clients' catalogue.
- **Operator decisions still owed (R07):** none.
- Operator (2026-12-11, grilling pass 2, H28; restated by grilling pass 5, M1): a new proposal replaces an open one only within the same chat (`state-catalogue.adoc:140`, "of the same chat"); open proposals of different chats coexist; while a revision of the plan is queued, the accept of any other revision, from any chat, a decision's chat and the same chat included, is refused `conflict` (`a revision is already queued`). PLAN-CL-77's window builds that refusal; deliverable 4 records and tells it.
- Operator (2026-12-11, grilling pass 5, M1): follow the specification: an accept is refused `conflict` only while another revision of the plan is queued, from any chat including the same one; open proposals of different chats coexist; deliverables 3 and 4 say "queued", no longer "open or queued".
- Orchestrator (2026-12-11, grilling pass 3, B-12, ~85 %): deliverable 4 builds the states and their notices; the within-chat replacement rule is PLAN-CL-78 deliverable 4's, the queued-revision `conflict` at accept PLAN-CL-77 deliverable 1's.
- Orchestrator (2026-12-11, grilling pass 3, B-13, ~85 %): deliverable 3 builds only the lapse and the restart behaviours of `queued_revision` (the decision-chat set moved to PLAN-CL-77 deliverable 3 by grilling pass 5, L-6); the member is written in full by PLAN-CL-77 deliverable 2.
- Orchestrator (2026-12-11, grilling pass 5, L-3, ~70 %): deliverable 4 owns the instance-version `conflict` at accept (`WorkflowStatus.instanceVersion`); PLAN-CL-77 deliverable 2's guards no longer classify a stale revision.
- Orchestrator (2026-12-11, grilling pass 5, L-6, ~70 %): PLAN-CL-77 deliverable 3 owns the set of `queued_revision` by a decision's chat; deliverable 3 here keeps only the lapse and the restart behaviour and cites PLAN-CL-77's test.
- Orchestrator (2026-12-11, grilling pass 5, L-20, ~70 %): the other subject's refusal that is not `conflict` is tested through PLAN-CL-75's `chat.apply` subject port with an EasyMock subject path that refuses with a finding; no edge to PLAN-CL-76.
- Orchestrator (2026-12-11, grilling pass 4, B-29, ~70 %): `since_last_turn` is composed in `pm-workflow` with the generation's previous-turn point as a value; the `pm-runtime` guide, ADR directory, log holder and integration-test build are dropped, and the offer's wiring is owed to `plan-marshall-mcp`.
- Orchestrator (2026-12-11, grilling pass 4, B-30, ~75 %): PLAN-CL-78's `ChatTurn`, its codec, `chat-turn.schema.json` and their parity test are changed here (the notice kind, `lines[]`, the proposal states) and are listed as changed in the Expected Surface.
- **ADR rule (R11):** one ADR per design decision (the closed catalogue's event mapping; the version rule of `conflict`); the next free number per directory at outline time, never assumed.
- A line is derived from an event and carries only keys, arguments and references: never a model's words, never untrusted text. The notice turn is `plain` and never interpreted by the role as an instruction.
- Format versions stay 1 (R13); the turn record changes in place with its parity test; `status.schema.json` is not changed here (PLAN-CL-77 writes the full `queued_revision` member). Quality must not fall; no new hand-written double (EasyMock); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: no `chat.line.*` key, notice turn, `since_last_turn` or `lapsed` state exists in `pm-*/src/main` (path query at `820d9a5c`); the specification of the catalogue is `state-catalogue.adoc:148` and the proposal states `:140`.
- OBSERVED: `CompositionEvent` carries `REPLAN("replan", Trigger.SERVER)` (`CompositionEvent.java:62`); the plan history and the epic ledger events are the sources the lines derive from.
- HYPOTHESIS: PLAN-CL-77 has written the full `queued_revision` member in `WorkflowStatus`, `WorkflowStatusCodec` and `status.schema.json` (its deliverable 2, grilling pass 3, B-13), so deliverable 3 adds behaviour only and no member; a member PLAN-CL-77 left out is reported through the inbox, not added here silently (verify-first, D3(a)).
- HYPOTHESIS: the instance version a plan's proposal is made against exists on the plan's instance header (`InstanceHeaderReader`) and moves on every accepted change (verify-first, D4(a)).
- HYPOTHESIS: the catalogue's `chat.line.*` keys are specified in `state-catalogue.adoc` §148 onward in a table, so the code's enum follows that table row by row (verify-first, D1(a)).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NarrativeLine.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NarrativeLines.java` (new; the derivation from events)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NoticeTurn.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/SinceLastTurn.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ProposalStates.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ProposalWindow.java` (created by PLAN-CL-77)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java` (read only; the `queued_revision` member is PLAN-CL-77's)
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json` (read only; PLAN-CL-77's member)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatTurn.java` (created by PLAN-CL-78; changed here: the notice kind, `lines[]`, the proposal states, B-30)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatTurnCodec.java` (created by PLAN-CL-78; changed here, B-30)
- HYPOTHESIS: `pm-core/src/main/resources/de/planmarshall/core/store/chat-turn.schema.json` (created by PLAN-CL-78; changed here, B-30)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ChatTurnCodecTest.java` and `ChatTurnSchemaParityTest.java` (created by PLAN-CL-78; extended here, B-30)
- HYPOTHESIS: `doc/specification/store-schemas/19-chat-records.adoc` (the turn-record section, PLAN-CL-78's, extended by the notice kind and `lines[]`; number as landed)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/NarrativeLinesTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/NoticeTurnTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/SinceLastTurnTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ProposalStatesTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java` (the restart case of deliverable 3, where it is a codec round-trip; else a `pm-workflow` test at outline)
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-chat.adoc` (created by PLAN-CL-75)
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `doc/plans/chat-narrative.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: the generated listing `doc/log-messages/pm-workflow.adoc`, regenerated by the holder test (R12), only where a record is added

Not surface (R19): the chat worker and its core (PLAN-CL-79), `pm-core/src/main/java/de/planmarshall/core/profile/`, the `.pmwf` default units, `pom.xml`.

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatReply.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReplyTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/queue/SecretRedactorTest.java`
- OBSERVED: `pm-workflow/doc/adr/workflow-chat/003-the-reply-streams-through-a-carry-over-masking-window-and-is-bounded-to-64-kib.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatReadBack.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReadBackTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChatTranscriptStore.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/ChatReplySink.java`
- OBSERVED: `doc/plans/chat-reply-stream.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-CL-79, PLAN-CL-43
- Waits outside this epic: none.
- Overlaps with: PLAN-CL-77 (the `queued_revision` member is written there in full, its decision-chat set included, and only its lapse and restart behaviour are added here; the queued-revision `conflict` refusal is built there and recorded as a state here; PLAN-CL-77 lands first, which PLAN-CL-79's dependency on it guarantees) and PLAN-CL-78 (the turn record gains `lines[]` and the proposal state `lapsed` in the same schema, and its deliverable 4's within-chat replacement is recorded `replaced` here: this plan runs after it).
- Adjacent to: PLAN-CL-43 (the re-planning triggers whose events become lines) and PLAN-CL-76 (the epic and ended-work subjects whose events are lines of their own).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-80-chat-narrative.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
