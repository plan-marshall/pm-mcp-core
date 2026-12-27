# PLAN-CL-114: Leftovers of the chat narrative landing

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R14 and R15: engine code and trust boundaries.)

Plan parameters:

- R06 developer documentation: `workflow-chat.adoc`, `workflow-engine.adoc` and `workflow-task.adoc` of `pm-workflow/doc/developer/`, `core-queue.adoc` of `pm-core/doc/developer/`, `runtime-worker.adoc` and `runtime-job.adoc` of `pm-runtime/doc/developer/`. One ADR where the schema of the queue task changes (deliverable 2); others only for a design decision the constraints below do not settle.
- R12 log message holder: `WorkflowLogMessages` for the recovery of deliverable 2, if no record fits.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

PLAN-CL-80 built the narrative of a chat, the states of a proposal and the masking of a streamed reply. Four promises do not hold in every case: a revision is accepted for a plan that was handed back, a held task is said to be withdrawn in a transaction that cannot hold it, the history loses the pause, and the masking swallows whole lines of a worker's output and of a build log.

## Provenance

- `landings/PLAN-CL-80.md`, majors M1 to M5 and minors 1 to 8; pull requests #1274 (`9e8148d17`) and #1287 (`eb6aad3ed`). Every major was re-read by the orchestrator on 2026-12-27.
- `inbox/archive/pm-mcp-core-kit/pm-mcp-core-kit-004.md`: two test methods that name a generated builder type (deliverable 2, point (g)).

## Deliverables

Four deliverables, one pull request, one commit per deliverable, in this order. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The window of a revision stays closed once the plan has left it (tests first, R10, R14).** (a) Verify first: re-read `RevisionWindow` (`contains`, `lapsed`), its callers in `WorkflowEngine`, `PlanChatApply` (`accept`, `boundary`), `ReplanApply.apply`, `RevisionGuards`, `ChatReadBack.reconciled`, `PhaseExitCompleteness.landed`, `LessonClaimEnd.claimEnd`, Phase Workflows 06 (item 8, _Hand-Back_, and the post-run band), State Catalogue 04 and 07, Phase Workflows 08 § Revision from a Chat and ADR `workflow-engine/042` at the head of `main`. (b) `contains` answers no for a plan that was handed back or returned, in every state it passes afterwards, by a lasting fact of its status and not by the state it stands in. Today it knows the state `finalize.hand-back` alone, so in the post-run band after it, and for a plan that was returned and never enters that state, the window is open again: a revision is accepted, and its boundary re-enters execute on a plan whose worktree is gone. (c) `ReplanApply.apply` is not reached for such a plan. (d) A revision that lapsed at the hand-back is told as `lapsed` after a restart, never as `refused`. (e) The record of the landing step that the engine writes since PLAN-CL-80 carries `work_performed`: true where `finalize.land-files` wrote, false where it did not, so the recovery of a claimed lesson can decide. (f) The Javadoc of `RevisionWindow`, the ADR, the guide and the owed row on `inWindow` say the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A held task is withdrawn after the plan's commit, and a stop between the two loses nothing (tests first, R10, R14).** (a) Verify first: re-read `PlanChatApply` (`boundary`, `settleWait`, its port `DecisionWaitPort`), `TaskProtocol` (`fallback`, `pausePlan`, `fence`, the hold filter of the offer), `QueueStore.updateAll`, `PlanActivityActs` (the order it states), `ReplanRecord`, `QuestionContinuation`, Store Schemas 01 § _Writes outside the scope_, Runtime Lifecycle 01 § Per-Project Recovery and ADR `workflow-chat/005` at the head of `main`. (b) The task queue is another store than the plan's scope, so the withdrawal cannot be in the plan's transaction, although the Javadoc, the port and the ADR promise it. The plan's commit comes first; the withdrawal follows it. A commit that fails withdraws nothing. The closing of the decision stays in the transaction, because the question log belongs to the plan's scope. (c) `TaskProtocol` gets the act the port needs: a held task ends `asked`, its question is kept, its attempt is not counted, and the closed list `fallback_reason` of `queue-task.schema.json` gets a value for the revision. It is tested on a real queue record. (d) After a stop between the two, the recovery derives the withdrawal from the plan's own record, once. (e) `DecisionWaitPort`, the class comment of `PlanChatApply`, ADR 005, the guide and the owed row state the order, the recovery and the act; no sentence promises one transaction over both stores. (f) The owed row on a chat's worker says that a turn `ChatWorkerBinding.turnsWithoutWorker` names is served again only while its queue task is open, and that `turnClosed` is called for every end of a turn before the next pass. (g) `ChatWorkerBindingTest.turn` and `PlanChatApplyTest.narrowed` name a generated builder type in their signature, which `CLAUDE.md` forbids; they pass and return the built values.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The history of a plan tells the lines the chat told (tests first, R10).** (a) Verify first: re-read `NarrativeLines` (`paused`, `triggers`, `rows`, `started`), `SubjectHistory` (`since`, `tell`), `SinceLastTurn.after`, `PlanActivityActs.start`, `ReplanUnit` (the step-out without a decision), ADR `workflow-chat/012`, the owed row "The chat narrative's history read" and State Catalogue § the subject's narrative at the head of `main`. (b) `plan_pausing`, `plan_paused` and `replan_triggered` are read from the plan's status, which the start and the step-out clear. So the history loses them, and a pause and a start within one streaming reply are never told. They are derived where the change is made and kept, as `plan_started` is; ADR 012, the Javadoc and the owed row move them to that class. (c) `row_failed` carries the instant of the outcome it waits for, so a reader past the row's earlier instant still gets it. The guide says how a client passes on two lines of the same instant without losing one. (d) The reply is started before `since_last_turn` is composed; the Javadoc and the owed row name that order, so a notice between the two is not hidden from the next turn. (e) `SubjectHistoryTest.historyEqualsTheLinesWritten` runs over the real records before and after a start, no longer over made-up lines alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The masking hides values and never lines (tests first, R10, R15; security).** (a) Verify first: re-read `SecretRedactor` (`redactValuesOverLines`, `AUTH_HEADER`, `BEARER`, `redactGrowing`), every caller, `JobLog` (`readLines`, `redacted`, `redactedLines`), `WorkerActivityPump` (`appendLines` and its retry by line index), `ActivityEventMapper` (`map`, `wholeText`), `ChatReplySink`, ADR `core-build/009` and `core-queue.adoc` at the head of `main`. (b) A masked value keeps the line ends it spans, as an unclosed key block does, so the number of lines is the same before and after. The ADR names the text lost behind an unclosed quote in a build log as a cost. (c) The output stream of a worker is one JSON document per line, so no value there spans two lines. The pump's read masks each line for itself or each mapped value; an event is never swallowed by a quote in an earlier one. Today `grep "password='"` in one event removes every event up to the next closing quote, uncounted. (d) The whole text of a reply reaches `ChatReplySink.text` unmasked and complete, as its contract says: masking a line first can break its JSON, and the piece is lost. The raw line stays inside `runtime.worker`: it is mapped there, every value that leaves for the journal is masked, and the reply masks its own text. The owed row says what the assembly calls. (e) A credential in quotes, back quotes or Markdown marks behind `Bearer` or behind the scheme of an `Authorization:` header is masked, as `core-queue.adoc` claims; the control words of ADR 009 stay readable. The ADR lists that an unquoted value ends at a comma, a semicolon or a quote. (f) `ChatReplyMaskingTest.anEndInsideASecretKeepsNoPrefix` compares the exact stored text; today its random letters can contain the fragment it forbids (seed `4851228111060074173`). (g) The owed rows that still call PLAN-CL-77, -78 and -79 staged say what landed, and the two rows on the pump's feed become one.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A plan handed back, and one returned, each standing in a post-run state: `contains` is false, an accept is refused `lapsed`, nothing re-enters execute; a revision that lapsed at the hand-back is told `lapsed` after a restart; controls: a plan in execute, and one in finalize before the merge, still take a revision. The landing record of `finalize.land-files` says whether it wrote, in both cases, and a claimed lesson is retired or released by it after a crash. (2) A plan commit that fails leaves the held task held; a stop behind the commit is made good once by the recovery, and a second recovery changes nothing; the act ends a real queue record `asked` with its question and an uncounted attempt; control: a plan without a held task writes no queue record. (3) The history from a point before a pause names the pause after the plan was started, and a pause and a start within one reply are told behind it; a failed row is told to a reader whose point lies past the row's end; a notice between the start of a reply and its fact is in the next `since_last_turn`. (4) For every text of the masking tests the number of lines is the same before and after; a worker stream with an open quote behind a credential label loses no event; a reply piece that holds a quoted credential reaches the sink whole and is masked in the stored turn and the delta, and no journal entry holds it; `Bearer` with a quoted, a back-quoted and a marked value is masked, and controls stay readable; the growing text stays stable (`growingTextOfAnyPartsIsStable`).

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-27):** the window is judged by a lasting fact, because an advance can pass the hand-back within one transaction (~88 %). The plan's commit comes before the queue, as Store Schemas 01 orders it for every write outside a scope (~90 %). The held task ends as a fallen-back continuation and not as a pause or a loss, because only that keeps the question (~80 %). The pause lines join the lines the caller keeps, because no lasting record of a pause exists and none is added for the narrative (~80 %). The raw line of a worker does not leave `runtime.worker`; what leaves is masked or handed to the reply, which masks it (~78 %).
- Out of scope: the routes and the wiring (`owed-outside.adoc`), a chat revision that re-enters at the outline while the plan waits on a decision (closing register), the wording of the lines.
- **Operator decisions owed (R07):** none.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `RevisionWindow.contains` excludes the state `finalize.hand-back` and a landing step that is `done`, and nothing else of a hand-back.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: RevisionWindow:56-61
- OBSERVED: The Javadoc of `PlanChatApply` and of `DecisionWaitPort` promise the withdrawal of a held task in the plan's transaction, while the queue has its own lock and transactions.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanChatApply:458-472; Store Schemas 01:35; PlanActivityActs:62-66 states the other order
- OBSERVED: `NarrativeLines.paused` reads the pause of the status, and the start act writes `pause(null)`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: NarrativeLines:262-275; PlanActivityActs:265
- OBSERVED: `redactValuesOverLines` replaces a quoted value with its line ends by one marker, and `JobLog` masks a whole read window before it splits the lines.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SecretRedactor:749-765; JobLog `redacted`, `redactedLines`
- OBSERVED: `BEARER` and `AUTH_HEADER` accept no quote before the value.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SecretRedactor:212-216; core-queue.adoc:135-160 claims the shape
- HYPOTHESIS: the status of a plan holds a lasting fact of a hand-back and of a return (the outcome, the prune reason of the post-run instance, or `merge_outcome`); confirm at `WorkflowStatus` and the composer, else say which member tells it and why.
- HYPOTHESIS: the re-planning record of an applied chat revision, with the open decision's asking task, is enough for the recovery to find a held task that was not withdrawn; confirm at `ReplanRecord` and `QuestionContinuation`.
- HYPOTHESIS: every harness writes one JSON document per line on the stream the pump reads; confirm at the shipped profiles' output mapping.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RevisionWindow.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RevisionWindowTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RevisionWindowEngineTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/PhaseExitCompleteness.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/PhaseExitCompletenessTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/PlanChatApply.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/PlanChatApplyTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ChatWorkerBindingTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatReadBack.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ProposalStatesTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolFallbackAnswerTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolContinuationTest.java`
- `pm-core/src/main/java/de/planmarshall/core/queue/QueueTaskRecord.java`
- `pm-core/src/main/resources/de/planmarshall/core/queue/queue-task.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NarrativeLines.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/NarrativeLinesTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/SubjectHistory.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/SubjectHistoryTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/SinceLastTurn.java`
- `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/SecretRedactorTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobLog.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobLogTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerActivityPump.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerActivityPumpTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ActivityEventMapper.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ActivityEventMapperTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/ChatReplySink.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReplyMaskingTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ChatWorkerBinding.java`
- `pm-workflow/doc/developer/workflow-chat.adoc`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-core/doc/developer/core-queue.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-workflow/doc/adr/workflow-chat/005-a-chats-revision-is-checked-at-its-accept-queued-and-applied-at-the-boundary.adoc`
- `pm-workflow/doc/adr/workflow-chat/012-a-narrative-line-is-derived-from-a-record-and-told-by-a-notice.adoc`
- `pm-workflow/doc/adr/workflow-engine/042-the-engine-clears-a-queued-revision-where-the-plan-leaves-its-window.adoc`
- `pm-core/doc/adr/core-build/009-the-redactor-shapes-the-diagnostic-redaction-and-the-input-bounds.adoc`
- `doc/specification/state-catalogue.adoc`
- `doc/specification/phase-workflows/08-dynamic-re-planning.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `workflow-chat.adoc` and `NarrativeLines.java` with `PLAN-CL-108`; the worker's guide and `WorkerActivityPump` with its test with `PLAN-CL-110`; the pin test with `PLAN-CL-113`; the owed register with every plan. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-114-leftovers-of-the-chat-narrative-landing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
