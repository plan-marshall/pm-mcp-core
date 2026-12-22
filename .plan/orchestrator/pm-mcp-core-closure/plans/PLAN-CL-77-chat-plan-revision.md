# PLAN-CL-77: The chat on a plan: the proposal window, the apply of a revision, the decision and the intent

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
runner: land-spec
package: chat-plan-revision, re-planning

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-CL-77-chat-plan-revision.md` and is queued as one row file, `queue/PLAN-CL-77.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-chat.adoc` (PLAN-CL-75), `workflow-plan.adoc` and `workflow-engine.adoc`; ADR directories `pm-workflow/doc/adr/workflow-chat/` and `pm-workflow/doc/adr/workflow-plan/`; the next free number at outline time (R11).
- R12 log message holder: `WorkflowLogMessages`, only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

The operator can steer a running plan by chatting with the planning role: the chat proposes a revision, and the revision is applied only when the operator accepts it and only at the next task boundary of the plan. This plan builds the plan's side of the chat: the window in which a chat's one proposal is open and the pause or resumption it may cause, the apply of an accepted revision through the re-planning path (the guards, the record that names the operator as the decider, the plan's revised event, the epic told through PLAN-CL-08's `EpicPlanFollow`, the plan's budget untouched, the full `queued_revision` member), the chat inside a decision of a plan, and the change of the plan's intent. The chat engine is PLAN-CL-75's, the turns PLAN-CL-78's, and the replacement of an open proposal within one chat with the refused accept of a replaced proposal is PLAN-CL-78 deliverable 4's, which this plan consumes.

## Provenance

- PLAN-V2-75 D1 ("Implements ..."): dropped, a statement with no work.
- PLAN-V2-75 D2 (the proposal window and the plan's pause and resumption while it is open): deliverable 1, with the queued-revision `conflict` (grilling pass 2, H28, restated by grilling pass 5, M1); the within-chat replacement is PLAN-CL-78 deliverable 4's (grilling pass 3, B-12).
- PLAN-V2-75 D3 (the apply of an accepted revision, guards, next task boundary, record, event, epic's inbox, budget): deliverable 2, with package `re-planning` T5 (the apply path of a revision from a chat), which PLAN-CL-43 does not carry.
- PLAN-V2-75 D4 (chat inside a decision of a plan; withdrawn by the old spec, kept as the plan side of PLAN-CL-76's decision chat): deliverable 3.
- PLAN-V2-75 D5 (the change of the plan's intent): deliverable 4.
- Package `chat-plan-revision`: the work of this plan; the `queued_revision` member of the plan's status is written here in full as specified (deliverable 2; grilling pass 3, B-13); its set for a decision's chat is deliverable 3's (grilling pass 5, L-6); the lapse, the restart behaviours and the lines that report it are PLAN-CL-80's.

## Deliverables

1. **The proposal window (tests first, R10).** (a) Verify first, at the head of `main`: read `ReplanRecord`, `CompositionEvent` (`REPLAN`, `:62`), `workflow.plan` (`PlanFacts`, `CompositionRules`), PLAN-CL-14's `PlanPause` and its `core.spi` pause port (called directly: PLAN-CL-14 lands first through PLAN-CL-08, L-7), the specification "A Plan's Chat Proposes a Revision" and the State Catalogue's `chat.read-back` with its outcomes; read PLAN-CL-78's `ChatReadBack` (deliverable 4: the within-chat replacement and the refused accept of a replaced proposal); say in the progress note which pause form a window uses and that PLAN-CL-78's replacement rule matches `chat.read-back` (a contradiction is reported through the inbox, not chosen). (b) A chat has one open proposal at a time; the window opens when the chat proposes a revision and closes on its accept, its refusal, the chat's end, or the plan's end; while it is open the plan may be paused at its next task boundary (the pause the operator chooses with the proposal, never one the server adds, through PLAN-CL-14's `core.spi` pause port) and is resumed when the window closes without an accepted apply. The replacement of an open proposal by a new one of the same chat and the refused accept naming a replaced proposal are PLAN-CL-78 deliverable 4's, for every subject (Operator decision (2026-12-11, grilling G6); `state-catalogue.adoc:140`, "of the same chat"); this window consumes them and builds neither. This deliverable adds only the queued-revision rule and the pause: a proposal of another chat of the same plan replaces nothing, and open proposals of different chats coexist; while a revision of the plan is queued, the accept of any other revision, from any chat, the same chat included, is refused `conflict` (`a revision is already queued`), the proposal staying open to be rejected (`state-catalogue.adoc:140`, `:215`; `phase-workflows/08-dynamic-re-planning.adoc:133`; Operator (2026-12-11, grilling pass 5, M1), restating H28). Done when: while a revision of the plan is queued, the accept of another revision is refused `conflict` (`a revision is already queued`) from a second chat and from the same chat; with no revision queued, open proposals of two chats coexist and the accept of either is taken (matched control; PLAN-CL-78's within-chat replacement still replaces); the window closes on each of its four events; and a pause chosen with the proposal holds the plan at its next boundary and releases it again (PLAN-CL-14's pause port asserted with EasyMock), each shown by a test that fails at `820d9a5c` (no proposal window exists) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The apply of an accepted revision (tests first, R10).** (a) Verify first: read the re-planning path of PLAN-CL-43 (`replan.review`, `replan.apply-revision`), `ReplanRecord` (`replan-record.schema.json`), PLAN-CL-08's `EpicPlanFollow` (its `revised` kind), the specification "Applying a Revision from a Chat" (`state-catalogue.adoc:134`, `phase-workflows/08-dynamic-re-planning.adoc:136`), the guards of a revision, and `status.schema.json`; say which guards, record and event already exist and that `status.schema.json` has no `queued_revision` member. (b) `chat.apply` for a plan hands the accepted revision to `replan.apply-revision`: the guards of a revision are those of the re-planning actions, called through PLAN-CL-43 deliverable 4 (the outline rules, the derivation dry-run, the task graph, the Q-Gate's mechanical checks and the checks of a `revised_intent`; `phase-workflows/08-dynamic-re-planning.adoc:134`), checked at the accept and again at the boundary against the plan as it is then; a revision that is still valid is queued and applied at the next task boundary, one that fails a guard is `refused` with the finding (at the boundary it clears `queued_revision`); the accept of a proposal made against an older instance version is refused `conflict`, which is PLAN-CL-80 deliverable 4's check, not a guard here (L-3); the `amendments[]` entry of the applied revision carries `source: operator`, passed through PLAN-CL-43's amendment port (`phase-workflows/08-dynamic-re-planning.adoc:133-136`, L-5); the re-planning record names the operator as the decider (`decided_by: operator`) and the chat that produced it (the member shape is PLAN-CL-79's origin work; this plan writes the minimal `queue_task_id`, `channel` and `device_id` members the record carries today); the plan's revised event is written, the epic is told `revised` by a call of PLAN-CL-08's `EpicPlanFollow` inside the apply's transaction (this plan holds that call; a plan whose epic is not live appends nothing), and the plan's re-plan budget is untouched by an operator's revision. The status member `queued_revision` states a queued revision between its accept and its apply, written in full as specified (`state-catalogue.adoc:134`, `phase-workflows/08-dynamic-re-planning.adoc:136`): `chat_id` and `turn_id` of the accepted proposal, `subject: {kind, id}` (`kind` `plan` or `decision`), and `applies` as a message key (`chat.applies.after_task {task_id}`, or `chat.applies.on_start` while the plan is paused); `chat_open` is derived on read from the chat's state and never stored. The record, the codec in `WorkflowStatusCodec` and `status.schema.json` change together with their parity test `WorkflowStatusSchemaParityTest`; `replan-record.schema.json` is read only here (its `chat` member's `chat_id` and `turn_id` are PLAN-CL-79 deliverable 5's; B-25). Done when: an accepted and valid revision is applied at the next boundary with the record, the event and the epic's `revised` record appended in the apply's transaction through `EpicPlanFollow` (matched control: a plan of no live epic appends nothing), a revision that fails a guard at the accept or at its boundary is refused with its finding, the amendment entry carries `source: operator` (EasyMock on PLAN-CL-43's amendment port), the budget is unchanged, and `queued_revision` appears with every specified member, round-trips and matches its schema, carries no stored `chat_open`, and clears at the apply and at a refusal at its boundary, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Chat inside a decision of a plan (tests first, R10).** (a) Verify first: read PLAN-CL-76's `DecisionChat` (or its specification, if it has not landed) and the specification "Chat inside a decision" for a plan's decision; say what PLAN-CL-76 builds for the shared part. (b) For a decision of a plan scope the chat reads the plan's context as data and the plan's own task is not touched; how an answer the chat proposes reaches the decision (as the operator's own words through `decision.interpret` and `decision.read-back`) is PLAN-CL-76 deliverable 3's shared part and is not built or tested here (B-26); a revision proposed during a decision's chat is a proposal of that chat and goes through the window of deliverable 1: it replaces only an open proposal of the same chat (PLAN-CL-78 deliverable 4's rule), and while another revision of the plan is queued, its accept is refused `conflict` (Operator (2026-12-11, grilling pass 5, M1)); the specification at the head keeps the decision chat's revision applied through `chat.apply` (`state-catalogue.adoc:136`, `:216`, `:222`, `:231`). This deliverable owns the set of `queued_revision` for a decision's chat (`subject.kind` `decision`, written by the accept through `chat.apply`; L-6). A plan that is not paused and waits on an operator decision with no task running takes the wait as its boundary, a held `awaiting_answer` task withdrawn where the revision removes it; the decision stays open unless the applied revision removes the task or state that asked it, which closes it `withdrawn` with the reason (`state-catalogue.adoc:136`; `phase-workflows/08-dynamic-re-planning.adoc:136`; L-5). Done when: the plan-scope decision chat reads the plan context, never applies a revision itself, a revision proposed in it goes through the window and is applied only through `chat.apply`, its accept sets `queued_revision` with `subject.kind` `decision`, its accept is refused `conflict` while another revision of the plan is queued, a plan waiting on the decision with no task running applies the revision at that wait, and a revision that removes the asking task closes the decision `withdrawn` while one that does not leaves it open (matched control), each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The change of the plan's intent (tests first, R10).** (a) Verify first: read the specification of `revised_intent` (`phase-workflows/08-dynamic-re-planning.adoc:101`, `:134`), `replan-record.schema.json` (its `allOf`: `trigger: null` where `decided_by` is `operator`) and PLAN-CL-43 deliverable 4's apply of `revised_intent` and its guard. (b) A chat that changes the plan's intent proposes a revision carrying `revised_intent`, a new revision of the plan's intent record, with `trigger: null` and `decided_by: operator`; this deliverable only proposes it: the apply of `revised_intent` and its guard (the `Satisfies` coverage against the new intent revision) are PLAN-CL-43 deliverable 4's, reached through deliverable 2's path (Orchestrator (2026-12-11, grilling pass 5, L-4)); the original request stays as it was, and the budget is untouched. Where the revision cannot be expressed as a revision of the outline (the intent leaves the plan's surface), the proposal is a follow-up plan and the running one ends as the operator chooses. Done when: an intent change yields a proposed revision carrying `revised_intent` with `trigger: null`, which, accepted and applied through deliverable 2's path, yields a new revision of the plan's intent record with its `Satisfies` coverage checked (PLAN-CL-43's apply, a prerequisite), one outside the surface yields the follow-up proposal, and neither changes the plan's budget, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **Out of scope:** the chat identity and the engine (PLAN-CL-75), the reply and its turns, and the within-chat replacement with the refused accept of a replaced proposal (PLAN-CL-78), the origin members on the re-planning record (PLAN-CL-79), the lapse of `queued_revision`, its restart behaviour and the lines that report it, and the instance-version `conflict` at accept (PLAN-CL-80), `EpicPlanFollow` itself (PLAN-CL-08), the re-planning triggers, `replan.review`, the guards of the re-planning actions and the apply of `revised_intent` with its guard (PLAN-CL-43), the operator's endpoints.
- **Owed outside (recipients):** the routes and events of a plan's chat and the status line of a queued revision (`plan-marshall-mcp`); `replan.pmwf` and `chat.pmwf` text (`plan-marshall-mcp`); the clients' proposal view (`pm-mcp-clients`).
- **Operator decisions still owed (R07):** none.
- Operator decision (2026-12-11, grilling G6): a new proposal replaces the open one (PLAN-CL-78 deliverable 4's reading); deliverable 1 consumes it, and the outline verifies it against State Catalogue `chat.read-back`.
- Operator (2026-12-11, grilling pass 3, I11): the epic is told `revised` by a call of PLAN-CL-08's `EpicPlanFollow` in deliverable 2's apply transaction; this plan holds the call and builds on PLAN-CL-08.
- Orchestrator (2026-12-11, grilling pass 3, B-12, ~85 %): PLAN-CL-78 deliverable 4 is the single owner of the within-chat replacement and the refused accept of a replaced proposal; deliverable 1 consumes them and adds only the queued-revision `conflict` at accept (H28 as restated by M1) and the pause.
- Orchestrator (2026-12-11, grilling pass 3, B-13, ~85 %): deliverable 2 writes the full specified `queued_revision` member (`state-catalogue.adoc:134`, `phase-workflows/08-dynamic-re-planning.adoc:136`; `chat_open` derived on read, never stored), not a minimal one; PLAN-CL-80 deliverable 3 builds only the lapse and the restart behaviours (the decision-chat set is deliverable 3's, grilling pass 5, L-6).
- Operator (2026-12-11, grilling pass 2, H28; restated by grilling pass 5, M1): a new proposal replaces an open one only within the same chat (`state-catalogue.adoc:140`, "of the same chat"); open proposals of different chats coexist; while a revision of the plan is queued, the accept of any other revision, from any chat, the same chat included, is refused `conflict` (`a revision is already queued`). Deliverables 1 and 3 follow it.
- Operator (2026-12-11, grilling pass 5, M1): follow the specification: an accept is refused `conflict` (`a revision is already queued`) only while another revision of the plan is queued, from any chat including the same one; open proposals of different chats coexist (`state-catalogue.adoc:140`, `:215`; `phase-workflows/08-dynamic-re-planning.adoc:133`).
- Orchestrator (2026-12-11, grilling pass 5, L-3, ~70 %): deliverable 2's guards are those of the re-planning actions, called through PLAN-CL-43 deliverable 4; "stale → refused" is dropped; the instance-version `conflict` at accept is PLAN-CL-80 deliverable 4's.
- Orchestrator (2026-12-11, grilling pass 5, L-4, ~75 %): PLAN-CL-43 deliverable 4 builds the apply of `revised_intent` and its guard for every revision; deliverable 4 only proposes it, with `trigger: null`.
- Orchestrator (2026-12-11, grilling pass 5, L-5, ~70 %): deliverable 2 owns the `amendments[]` entry of `source: operator` (through PLAN-CL-43's amendment port); deliverable 3 owns the decision wait as the boundary and the `withdrawn` close of a decision whose asking task or state the revision removes.
- Orchestrator (2026-12-11, grilling pass 5, L-6, ~70 %): deliverable 3 owns the set of `queued_revision` for a decision's chat; PLAN-CL-80 deliverable 3 keeps only the lapse and the restart behaviour.
- Orchestrator (2026-12-11, grilling pass 2): deliverable 3 is kept; the specification at the head keeps the decision chat's revision applied through `chat.apply` (`state-catalogue.adoc:136`, `:216`, `:222`, `:231`). Its shared part stays PLAN-CL-76 deliverable 3's.
- Orchestrator (2026-12-11, grilling pass 5, L-7, ~70 %): PLAN-CL-14 lands before this plan through PLAN-CL-08 (which builds on it), so deliverable 1 calls PLAN-CL-14's `PlanPause` through its own `core.spi` pause port, tested with EasyMock; no port is declared here (this replaces the pass-2 port-declared-here line).
- Orchestrator (2026-12-11, grilling pass 4, B-25, ~80 %): `replan-record.schema.json` is read only here (PLAN-CL-79 deliverable 5 changes its `chat` member); `WorkflowStatusSchemaParityTest` is in the Expected Surface for the `queued_revision` member.
- Orchestrator (2026-12-11, grilling pass 4, B-26, ~70 %): deliverable 3 drops the half on an answer reaching the decision through interpretation and read-back; that is PLAN-CL-76 deliverable 3's.
- **ADR rule (R11):** one ADR per design decision (the window's pause form; the apply's guard order); the next free number per directory at outline time, never assumed.
- A revision is applied only after the operator's accept, at a task boundary, and never changes a task in progress. The operator's messages are not interpreted. A server rule never proposes a revision through a chat.
- Format versions stay 1 (R13); the `status` schema changes in place with `WorkflowStatusSchemaParityTest`; `replan-record.schema.json` is read only (B-25). Quality must not fall; no new hand-written double (EasyMock); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).

## Claim Labels

- OBSERVED: `CompositionEvent.REPLAN("replan", Trigger.SERVER)` exists (`CompositionEvent.java:62`); `replan-record.schema.json:15` requires only `queue_task_id`, `channel` and `device_id` in its `chat` member; no class of `pm-*/src/main` writes a `queued_revision` or a proposal window (path query at `820d9a5c`).
- OBSERVED: no chat engine exists at `820d9a5c` (PLAN-CL-75 builds it); the re-planning path `replan.apply-revision` is the package `re-planning`'s T5 and is not in PLAN-CL-43's T1 to T4 and T6.
- OBSERVED: `status.schema.json` has no `queued_revision` member at `origin/main` (text query, 2026-12-11); `WorkflowStatusCodec` (`WorkflowStatusCodec.java:170` lists the members) must gain it; the specified shape is `state-catalogue.adoc:134` and `phase-workflows/08-dynamic-re-planning.adoc:136`.
- OBSERVED: the State Catalogue at the head keeps the decision chat's revision applied through `chat.apply` (`state-catalogue.adoc:136`, `:216`, `:222`, `:231`) and replaces an open proposal only "of the same chat" (`:140`).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ProposalWindow.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/PlanChatApply.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/IntentRevision.java` (new)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanFacts.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRules.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java` (the `queued_revision` member)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicPlanFollow.java` (created by PLAN-CL-08; read only, called from `PlanChatApply`)
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java` (B-25)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ProposalWindowTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/PlanChatApplyTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/IntentRevisionTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-chat.adoc` (created by PLAN-CL-75)
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `doc/plans/chat-plan-revision.adoc`, `doc/plans/re-planning.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: the generated listing `doc/log-messages/pm-workflow.adoc`, regenerated by the holder test (R12), only where a record is added

Not surface (R19): the re-planning triggers and `replan.review` (PLAN-CL-43), `replan-record.schema.json` (read; its `chat` member is PLAN-CL-79's, B-25), `QuestionRecord` and the decision record, the decision's interpretation and read-back (PLAN-CL-33, PLAN-CL-76), the `.pmwf` default units, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-75, PLAN-CL-43, PLAN-CL-78, PLAN-CL-08
- PLAN-CL-08 is a hard edge (Operator (2026-12-11, grilling pass 3, I11)): deliverable 2 calls its `EpicPlanFollow` for the `revised` kind in the apply transaction.
- PLAN-CL-78 deliverable 4's within-chat replacement and refused accept of a replaced proposal are consumed by deliverable 1 (grilling pass 3, B-12).
- PLAN-CL-14 (the plan's pause and resume) is reached through PLAN-CL-08, which builds on it, so it lands first; deliverable 1 calls its `core.spi` pause port directly and tests it with EasyMock (grilling pass 5, L-7).
- PLAN-CL-43 deliverable 4 supplies the guards of a revision, the amendment port and the apply of `revised_intent` (grilling pass 5, L-3, L-4, L-5).
- Waits outside this epic: none.
- Overlaps with: PLAN-CL-80 (this plan writes the full `queued_revision` member, the decision-chat set included; PLAN-CL-80 adds its lapse and restart behaviours, the instance-version `conflict` at accept and the lines that report it, so PLAN-CL-80 runs after this plan).
- Adjacent to: PLAN-CL-76 (the apply path by subject: `chat.apply` dispatches, each plan adds its subject).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-77-chat-plan-revision.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
