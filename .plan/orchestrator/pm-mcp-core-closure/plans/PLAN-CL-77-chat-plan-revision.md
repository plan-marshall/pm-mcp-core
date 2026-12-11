# PLAN-CL-77: The chat on a plan: the proposal window, the apply of a revision, the decision and the intent

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
package: chat-plan-revision, re-planning

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-77-chat-plan-revision.md` and is queued as one row file, `queue/PLAN-CL-77.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-chat.adoc` (PLAN-CL-75), `workflow-plan.adoc` and `workflow-engine.adoc`; ADR directories `pm-workflow/doc/adr/workflow-chat/` and `pm-workflow/doc/adr/workflow-plan/`; the next free number at outline time (R11).
- R12 log message holder: `WorkflowLogMessages`, only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

The operator can steer a running plan by chatting with the planning role: the chat proposes a revision, and the revision is applied only when the operator accepts it and only at the next task boundary of the plan. This plan builds the plan's side of the chat: the window in which a chat's one proposal is open and the pause or resumption it may cause, the apply of an accepted revision through the re-planning path (the guards, the record that names the operator as the decider, the plan's revised event, the epic told through its inbox, the plan's budget untouched), the chat inside a decision of a plan, and the change of the plan's intent. The chat engine is PLAN-CL-75's, the turns PLAN-CL-78's.

## Provenance

- PLAN-V2-75 D1 ("Implements ..."): dropped, a statement with no work.
- PLAN-V2-75 D2 (the proposal window and the plan's pause and resumption while it is open): deliverable 1, with one open proposal per chat and the cross-chat `conflict` of grilling pass 2, H28.
- PLAN-V2-75 D3 (the apply of an accepted revision, guards, next task boundary, record, event, epic's inbox, budget): deliverable 2, with package `re-planning` T5 (the apply path of a revision from a chat), which PLAN-CL-43 does not carry.
- PLAN-V2-75 D4 (chat inside a decision of a plan; withdrawn by the old spec, kept as the plan side of PLAN-CL-76's decision chat): deliverable 3.
- PLAN-V2-75 D5 (the change of the plan's intent): deliverable 4.
- Package `chat-plan-revision`: the work of this plan; the `queued_revision` member of the plan's status is built here as the minimal member the apply needs (deliverable 2), the lines that report it are PLAN-CL-80's.

## Deliverables

1. **The proposal window (tests first, R10).** (a) Verify first, at the head of `main`: read `ReplanRecord`, `CompositionEvent` (`REPLAN`, `:62`), `workflow.plan` (`PlanFacts`, `CompositionRules`), the plan's pause and resume of PLAN-CL-14 (consumed through a port declared here, G4), the specification "A Plan's Chat Proposes a Revision" and the State Catalogue's `chat.read-back` with its outcomes; say in the progress note which pause form a window uses and that the replacement rule below matches `chat.read-back` (a contradiction is reported through the inbox, not chosen). (b) A chat has one open proposal at a time; the window opens when the chat proposes a revision and closes on its accept, its refusal, the chat's end, or the plan's end; while it is open the plan may be paused at its next task boundary (the pause the operator chooses with the proposal, never one the server adds, through the port on PLAN-CL-14's pause) and is resumed when the window closes without an accepted apply; a new proposal of the same chat while one is open replaces the open one, and an accept naming the replaced proposal is refused (Operator decision (2026-12-11, grilling G6); `state-catalogue.adoc:140`, "of the same chat"; the same reading as PLAN-CL-78 deliverable 4, whose turn record carries the proposal); a proposal of another chat of the same plan replaces nothing, and while the plan holds an open proposal of one chat, the accept of a second chat's proposal is refused `conflict` (Operator (2026-12-11, grilling pass 2, H28)). Done when: a new proposal of the same chat replaces the open one and an accept naming the replaced one is refused, the accept of a proposal of a second chat of the plan is refused `conflict` while the first chat's proposal is open, the window closes on each of its four events, and a pause chosen with the proposal holds the plan at its next boundary and releases it again (the port on PLAN-CL-14's pause asserted with EasyMock), each shown by a test that fails at `820d9a5c` (no proposal window exists) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The apply of an accepted revision (tests first, R10).** (a) Verify first: read the re-planning path of PLAN-CL-43 (`replan.review`, `replan.apply-revision`), `ReplanRecord` (`replan-record.schema.json`), the specification "Applying a Revision from a Chat", the guards of a revision, and `status.schema.json`; say which guards, record and event already exist and what `queued_revision` would be. (b) `chat.apply` for a plan hands the accepted revision to `replan.apply-revision`: the guards of a revision (the plan runs, no task of the revised part is in progress, the revision is current against the plan's outline) are checked at the accept and again at the apply; a revision that is still valid is queued and applied at the next task boundary, a stale one is `refused` with the finding; the re-planning record names the operator as the decider (`decided_by: operator`) and the chat that produced it (the member shape is PLAN-CL-79's origin work; this plan writes the minimal `queue_task_id`, `channel` and `device_id` members the record carries today); the plan's revised event is written, the epic's inbox is told `revised`, and the plan's re-plan budget is untouched by an operator's revision. The status member `queued_revision` states a queued revision between its accept and its apply. Done when: an accepted and valid revision is applied at the next boundary with the record, the event and the epic's message, a stale revision is refused, the budget is unchanged, and `queued_revision` appears and clears, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Chat inside a decision of a plan (tests first, R10).** (a) Verify first: read PLAN-CL-76's `DecisionChat` (or its specification, if it has not landed) and the specification "Chat inside a decision" for a plan's decision; say what PLAN-CL-76 builds for the shared part. (b) For a decision of a plan scope the chat reads the plan's context as data, the plan's own task is not touched, and an answer the chat proposes reaches the decision as the operator's own words through the decision's interpretation (PLAN-CL-33), never as the plan's revision; a revision proposed during a decision's chat is a proposal of that chat and goes through the window of deliverable 1: it replaces only an open proposal of the same chat, and while a proposal of another chat of the plan is open, its accept is refused `conflict` (Operator (2026-12-11, grilling pass 2, H28)); the specification at the head keeps the decision chat's revision applied through `chat.apply` (`state-catalogue.adoc:136`, `:216`, `:222`, `:231`). Done when: the plan-scope decision chat reads the plan context, never applies a revision itself, a revision proposed in it goes through the window and is applied only through `chat.apply`, and its accept is refused `conflict` while another chat's proposal of the plan is open, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The change of the plan's intent (tests first, R10).** (a) Verify first: read the specification of an intent change ("the operator changes what the plan is for"), the request document handling of `manage-plan-documents` as the model of the plan's original description and the re-planning triggers of PLAN-CL-43; say in the progress note whether the specification names a new revision form or the existing one. (b) A chat that changes the plan's intent proposes a revision of the plan's outline whose trigger is the operator's change of intent; the original request stays as it was and the changed intent is stored beside it as a new source; the revision is applied by deliverable 2's path, the budget untouched. Where the revision cannot be expressed as a revision of the outline (the intent leaves the plan's surface), the proposal is a follow-up plan and the running one ends as the operator chooses. Done when: an intent change yields a revision with the new source stored beside the original request, one outside the surface yields the follow-up proposal, and neither changes the plan's budget, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the chat identity and the engine (PLAN-CL-75), the reply and its turns (PLAN-CL-78), the origin members on the re-planning record (PLAN-CL-79), the lines that report the queued revision (PLAN-CL-80), the re-planning triggers and `replan.review` themselves (PLAN-CL-43), the operator's endpoints.
- **Owed outside (recipients):** the routes and events of a plan's chat and the status line of a queued revision (`plan-marshall-mcp`); `replan.pmwf` and `chat.pmwf` text (`plan-marshall-mcp`); the clients' proposal view (`pm-mcp-clients`).
- **Operator decisions still owed (R07):** none.
- Operator decision (2026-12-11, grilling G6): a new proposal replaces the open one (PLAN-CL-78 deliverable 4's reading); deliverable 1 is aligned with it, and the outline verifies it against State Catalogue `chat.read-back`.
- Operator (2026-12-11, grilling pass 2, H28): a new proposal replaces an open one only within the same chat (`state-catalogue.adoc:140`, "of the same chat"); across chats of one plan, a second open proposal is refused as `conflict` at accept. Deliverables 1 and 3 follow it.
- Orchestrator (2026-12-11, grilling pass 2): deliverable 3 is kept; the specification at the head keeps the decision chat's revision applied through `chat.apply` (`state-catalogue.adoc:136`, `:216`, `:222`, `:231`). Its shared part stays PLAN-CL-76 deliverable 3's.
- Orchestrator (2026-12-11, grilling pass 2): PLAN-CL-14's pause and resume are consumed through a port declared here and tested with EasyMock (edge policy G4); no hard edge to PLAN-CL-14.
- **ADR rule (R11):** one ADR per design decision (the window's pause form; the apply's guard order); the next free number per directory at outline time, never assumed.
- A revision is applied only after the operator's accept, at a task boundary, and never changes a task in progress. The operator's messages are not interpreted. A server rule never proposes a revision through a chat.
- Format versions stay 1 (R13); the `status` and `replan-record` schemas change in place with their parity tests. Quality must not fall; no new hand-written double (EasyMock); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `CompositionEvent.REPLAN("replan", Trigger.SERVER)` exists (`CompositionEvent.java:62`); `replan-record.schema.json:15` requires only `queue_task_id`, `channel` and `device_id` in its `chat` member; no class of `pm-*/src/main` writes a `queued_revision` or a proposal window (path query at `820d9a5c`).
- OBSERVED: no chat engine exists at `820d9a5c` (PLAN-CL-75 builds it); the re-planning path `replan.apply-revision` is the package `re-planning`'s T5 and is not in PLAN-CL-43's T1 to T4 and T6.
- HYPOTHESIS: `status.schema.json` has no `queued_revision` member and `WorkflowStatusCodec` (`WorkflowStatusCodec.java:170` lists the members) must gain it (verify-first, D2(a)).
- OBSERVED: the State Catalogue at the head keeps the decision chat's revision applied through `chat.apply` (`state-catalogue.adoc:136`, `:216`, `:222`, `:231`) and replaces an open proposal only "of the same chat" (`:140`).
- HYPOTHESIS: the intent change needs no new revision form beyond the trigger value (verify-first, D4(a)).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ProposalWindow.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/PlanChatApply.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/IntentRevision.java` (new)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanFacts.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRules.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/replan-record.schema.json`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ProposalWindowTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/PlanChatApplyTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/IntentRevisionTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-chat.adoc` (created by PLAN-CL-75), `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `doc/plans/chat-plan-revision.adoc`, `doc/plans/re-planning.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: `doc/LogMessages.adoc` [append]

Not surface (R19): the re-planning triggers and `replan.review` (PLAN-CL-43), `QuestionRecord` and the decision record, the `.pmwf` default units, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-75, PLAN-CL-43, PLAN-CL-78
- PLAN-CL-14 (the plan's pause and resume) is no hard edge: deliverable 1 calls its pause through a port declared here and tests it with EasyMock (edge policy G4; Orchestrator (2026-12-11, grilling pass 2)).
- Waits outside this epic: none.
- Overlaps with: PLAN-CL-80 (it owns the lines that report `queued_revision`: this plan writes the member, PLAN-CL-80 writes what reports it, so PLAN-CL-80 runs after this plan).
- Adjacent to: PLAN-CL-76 (the apply path by subject: `chat.apply` dispatches, each plan adds its subject).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-77-chat-plan-revision.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
