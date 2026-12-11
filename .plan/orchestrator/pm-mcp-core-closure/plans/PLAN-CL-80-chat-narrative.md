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

- R06 developer documentation: `pm-workflow/doc/developer/workflow-chat.adoc` (PLAN-CL-75), `pm-runtime/doc/developer/runtime-worker.adoc` and `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-workflow/doc/adr/workflow-chat/`, `pm-runtime/doc/adr/runtime-worker/` and `pm-core/doc/adr/core-store/`; the next free number per directory at outline time (R11).
- R12 log message holders: `WorkflowLogMessages`, `RuntimeLogMessages` and `CoreLogMessages`, only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

While the operator chats, the subject keeps moving: tasks finish, a decision is taken, a plan leaves the window in which it can still be revised. This plan makes the chat tell it. It builds the closed catalogue of narrative lines derived from the subject's events (never a model's words), the notice turn that carries the lines between two replies, the offer fact `since_last_turn` that tells the role what happened since its last turn, the lines read from a point on for the history of a plan and an epic, the plan's `queued_revision` as the status shows it, and the proposal states `lapsed`, `refused` and `conflict` with the notices that tell them. The turns are PLAN-CL-78's, the worker PLAN-CL-79's, the apply PLAN-CL-77's.

## Provenance

- Package `chat-narrative` T1 (the narrative lines) and T2 (the notice turn): deliverable 1.
- Package T3 (the offer fact `since_last_turn`) and T4 (the lines read from a point on): deliverable 2.
- Package T5 (the queued revision in the plan's status): deliverable 3, extending the minimal member PLAN-CL-77 writes with `chat_open` derived on read and the lapse and restart behaviour.
- Package T6 (`lapsed`, `refused` and `conflict`): deliverable 4.
- Left out by the package and owed outside: the routes of `pm://plan/{plan_id}/history{?since}` and `pm://epic/{epic_id}/history{?since}` and the events that carry a notice turn, a proposal's state and a queued revision (`plan.revision_queued`) (`plan-marshall-mcp`); the client contract, the folded lines, the status cards and the marks of a queued revision (`pm-mcp-clients`).

## Deliverables

1. **The narrative lines and the notice turn (tests first, R10).** (a) Verify first, at the head of `main`: read the subject's events (`CompositionEvent`, the plan history and the epic ledger events), PLAN-CL-78's `ChatTurn` and its schema, and the specification "The Subject's Narrative" with its `chat.line.*` catalogue; say in the progress note which events are in the catalogue and which are left out or context only. (b) A narrative line is `{key, args, refs, at}`, its key from the closed catalogue `chat.line.*`, derived from a subject event and never from a model's words or untrusted text; each key has exactly one event, an event outside the catalogue yields no line; lines arising together between two replies are written as one notice turn with `lines[]`, a line arising during a reply is held and written after the reply ends. Done when: each key is derived from its event, none from a left-out or context-only event, no line carries model or untrusted text, lines arising together are one notice turn, and a line arising during a reply is written after it, each shown by a test that fails at `820d9a5c` (no catalogue exists) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **`since_last_turn` and the history read from a point on (tests first, R10).** (a) Verify first: read the task protocol's offer ("Since the Last Turn"), the offer structure of `workflow.hypermedia`, the plan's history ("The Plan's History") and the epic's history reading; say where an offer fact is composed. (b) The offer of a chat's turn carries `since_last_turn`: exactly the lines and the outcomes of the chat's own proposals since the generation's previous turn, absent on a generation's first turn; the history of a plan and of an epic is read from a point on (`since`) and equals the lines written. Done when: `since_last_turn` holds exactly the lines and proposal outcomes since the previous turn, is absent on the first turn, and the history from a point equals the lines written, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The queued revision in the plan's status (tests first, R10).** (a) Verify first: read PLAN-CL-77's `queued_revision` member, `WorkflowStatusCodec`, `status.schema.json` and the specification "A Proposal's States" and "Revision from a Chat"; say what member PLAN-CL-77 wrote. (b) The plan's status carries `queued_revision: {chat_id, turn_id, subject: {kind, id}, applies}` with `chat_open` derived on read, set by `chat.apply` (`queued`) and by the accept of a revision in a decision's chat (a chat of its own: its accept while another chat's revision of the plan is open or queued is refused `conflict`, deliverable 4, H28), cleared when the revision is applied, refused at its boundary, or lapsed, and kept across a restart. Done when: the member is set by both paths, cleared by each of the three ends, `chat_open` is derived on read and never stored, and the member survives a restart, each shown by a test that fails at `820d9a5c` (or, where PLAN-CL-77 built the base member, by the extensions it did not carry) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **`lapsed`, `refused` and `conflict` (tests first, R10).** (a) Verify first: read PLAN-CL-77's apply and window, `chat.read-back` and `chat.apply` in the state catalogue, and the instance version of a plan (`InstanceHeaderReader`); say how a plan's version moves. (b) A proposal open or accepted when the plan leaves the revision window is `lapsed`; an accepted revision that fails its guards again at its boundary is `refused`, and where both hold `lapsed` wins; an accept naming a plan's proposal made against an older instance version, or accepting one chat's revision while another chat's proposal or revision of that plan (a decision's chat included) is open or queued, is refused `conflict` with its notice; within one chat a new proposal replaces the chat's open one and is never `conflict` (Operator (2026-12-11, grilling pass 2, H28); `state-catalogue.adoc:140`, "of the same chat"); another subject's proposal that its subject's changes overtook is refused by its own path's checks with the finding and never `conflict`; each state is told by a notice turn. Done when: each of the six behaviours (both `lapsed` triggers, `refused`, `conflict` for an older version and for a revision of a second chat of the plan, the replacement within one chat that is not `conflict`, and the other subject's refusal that is not `conflict`) is shown by a test that fails at `820d9a5c` with a failing run id, and `lapsed` winning over `refused` is shown by a test of the both-hold case.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the turns, the reply and its stream (PLAN-CL-78), the worker, the core and the origin (PLAN-CL-79), the proposal window and the apply (PLAN-CL-77), the routes, the events and the clients' views.
- **Owed outside (recipients):** the history routes and the events that carry a notice turn, a proposal's state and `plan.revision_queued` (`plan-marshall-mcp`); the client contract, the folded lines, the status cards and the marks of a queued revision (`pm-mcp-clients`); the message texts of the `chat.line.*` keys in the clients' catalogue.
- **Operator decisions still owed (R07):** none.
- Operator (2026-12-11, grilling pass 2, H28): a new proposal replaces an open one only within the same chat (`state-catalogue.adoc:140`, "of the same chat"); across chats of one plan, a decision's chat included, a second open proposal or queued revision is refused `conflict` at accept. Deliverables 3 and 4 follow it, as PLAN-CL-77's window does.
- **ADR rule (R11):** one ADR per design decision (the closed catalogue's event mapping; the version rule of `conflict`); the next free number per directory at outline time, never assumed.
- A line is derived from an event and carries only keys, arguments and references: never a model's words, never untrusted text. The notice turn is `plain` and never interpreted by the role as an instruction.
- Format versions stay 1 (R13); `status.schema.json` and the turn record change in place with their parity tests. Quality must not fall; no new hand-written double (EasyMock); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: no `chat.line.*` key, notice turn, `since_last_turn` or `lapsed` state exists in `pm-*/src/main` (path query at `820d9a5c`); the specification of the catalogue is `state-catalogue.adoc:148` and the proposal states `:140`.
- OBSERVED: `CompositionEvent` carries `REPLAN("replan", Trigger.SERVER)` (`CompositionEvent.java:62`); the plan history and the epic ledger events are the sources the lines derive from.
- HYPOTHESIS: PLAN-CL-77 writes a minimal `queued_revision` member in `WorkflowStatusCodec` and `status.schema.json`; if PLAN-CL-77 built the whole member, deliverable 3 shrinks to the behaviours it did not carry and the progress note says so (verify-first, D3(a)).
- HYPOTHESIS: the instance version a plan's proposal is made against exists on the plan's instance header (`InstanceHeaderReader`) and moves on every accepted change (verify-first, D4(a)).
- HYPOTHESIS: the catalogue's `chat.line.*` keys are specified in `state-catalogue.adoc` §148 onward in a table, so the code's enum follows that table row by row (verify-first, D1(a)).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NarrativeLine.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NarrativeLines.java` (new; the derivation from events)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NoticeTurn.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/SinceLastTurn.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ProposalStates.java` (new)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ProposalWindow.java` (created by PLAN-CL-77)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChatTurn.java` (created by PLAN-CL-78)
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/chat-turn.schema.json` (created by PLAN-CL-78)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/NarrativeLinesTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/NoticeTurnTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/SinceLastTurnTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ProposalStatesTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-chat.adoc` (created by PLAN-CL-75), `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `doc/plans/chat-narrative.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: `doc/LogMessages.adoc` [append]

Not surface (R19): the chat worker and its core (PLAN-CL-79), `pm-core/src/main/java/de/planmarshall/core/profile/`, the `.pmwf` default units, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-79, PLAN-CL-43
- Waits outside this epic: none.
- Overlaps with: PLAN-CL-77 (the `queued_revision` member is written there and extended here; PLAN-CL-77 lands first, which PLAN-CL-79's dependency on it guarantees) and PLAN-CL-78 (the turn record gains `lines[]` and the proposal state `lapsed` in the same schema: this plan runs after it).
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
