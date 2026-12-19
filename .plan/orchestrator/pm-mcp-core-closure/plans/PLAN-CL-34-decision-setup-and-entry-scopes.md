# PLAN-CL-34: Decisions of a project's setup and of a start's entry, and the decision-log line of an answer

epic: pm-mcp-core-closure
workstream: WS-06-decisions-roles-qualification
lane: runbook
package: decision-engine (Task 2 apart from its waiver part, Task 6, Task 5 if this plan lands after `PLAN-CL-37`, and the close of the package if it lands last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20. (R10: every claim is proved by a test that fails first; R14: a record is written in the deciding transaction; R12: a log record only where a deliverable needs one; R15: the `pm-workflow` code of `DecisionScopes`; R16: the `pm-runtime` code of the answer transaction.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-decision.adoc` and `pm-runtime/doc/developer/runtime-question.adoc`; ADR directories `pm-workflow/doc/adr/workflow-decision/` and `pm-runtime/doc/adr/runtime-question/` (next free number of each at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A decision is asked in more scopes than a plan: a project's setup asks about its workspace, and a start asks in its entry before any plan exists. Each is delivered, announced with its subject, answered through the same states and recorded like a plan's, and holds only its own subject. This plan builds the scopes of the setup and the entry in the engine logic of the decision unit, and the one thing every scope needs and nobody owns yet: the decision-log line of an operator's answer (decision point `question.answer`), appended in the answer transaction. The decision record, the answer transaction and the endpoint are `PLAN-V2-23`'s (landed #850), the writer is `PLAN-CL-32`'s and the states are `PLAN-CL-33`'s; this plan builds no store and no route.

## Provenance

- `PLAN-V2-295 D4` (a project's setup asks): deliverable 2.
- `PLAN-V2-295 D5` (a start's entry asks): deliverable 3.
- Carried, now this plan's (Orchestrator (2026-12-11, grilling pass 2)): the decision-log line of an answer, written in the answer transaction (`DecisionAnswerEndpoint`, `pm-runtime`) that records the operator's answer, not by a state of its own (grilling pass 3, C-7) (chosen, interpreted and confirmed, or delegated, with the channel, the device, `after_chat` and the revision it answers; Store Schemas § Decision-Log Record). No old deliverable names it, `PLAN-V2-23`'s answer transaction records the answer without it (its writer did not exist), and `PLAN-CL-33` stops at the confirmation: deliverable 1 builds it.
- Package `decision-engine`: the setup and entry halves of Task 2 (the delivery across scopes) and the line of `decision.record` for an operator's answer, written in the answer transaction (Task 3 itself is removed by `PLAN-CL-33`). Deliverable 3 removes Task 6 (the question record and the answer endpoint) and the rest of Task 2 (the plan-scope delivery and its channels), both built by `PLAN-V2-23` (#850; verify first); Task 5 (answers and amendments) is removed by the later of this plan and `PLAN-CL-37`, Task 7 by `PLAN-CL-76`, and the last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76` flips the row and deletes the package file (grilling pass 5, E-4).
- Owed outside: the stores' move into the new scope at `start.create-scope` is shipped (`PendingEntryCreation`); the routing of a chat to `refine` or `decompose` is `PLAN-CL-76`'s; the routes and the clients' rendering: `plan-marshall-mcp` and `pm-mcp-clients`.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The decision-log line of an answer (tests first, R10, R14).** (a) Verify first: read the answer transaction (`DecisionAnswerEndpoint`) and `OpenDecisions` of `PLAN-V2-23` (#850) at the head of `main`, `DecisionLog` and the amendment appender of `PLAN-CL-32`, the state `decision.record` of the catalogue and Store Schemas § Decision-Log Record (Interpretation, decider `operator`). (b) The answer transaction in `DecisionAnswerEndpoint` (`pm-runtime`), which records an operator's answer, appends one `decided` line of the decision point `question.answer`, `state_id` `decision.record` (`model-work/11-decision-records.adoc:193`), subject `question` with the question id, decider `operator` with the channel (`web` with its device, or `cli`), how the answer was taken (`chosen`, `interpreted`, `own_option`, `delegated` or `none_fits`), `after_chat` (the shipped boolean, Operator decision (2026-12-11, grilling G7); `PLAN-CL-79` D5 changes it in this transaction after this plan), and `follows` the question's `question.adjudicate` record where one exists (`kind_ask` included once `PLAN-CL-37` writes it), else null (`:213`); when the decision `revisits` a decision-log record and the answer picks another option than the revisited `choice`, the same transaction appends a `corrected` line of cause `answered_differently` naming the revisited decision, with this answer's decision as its reference (`:230-240`; Operator, grilling pass 5, M4); the question record's `answered` line names the line by the `decision_id` that `PLAN-CL-32`'s log allocates in this transaction (never one the caller supplies: `AnswerRequest.decisionId`, which today carries a caller-chosen id into the `answered` line, `DecisionAnswerEndpoint.java:505`, is dropped; a reader of it found at the outline is reported); an answer that changes the plan's intent records an amendment of source `operator`, appended in the same transaction through `PLAN-CL-32`'s amendment appender (the typed `amendments` member of `WorkflowStatus`; this plan has no amendment writer of its own); this plan writes no amendment of another source (the amendment of source `quorum` is `PLAN-CL-37` D5's). A rolled-back transaction leaves neither line. ADR `runtime-question/005` (`:30`, `:51`: the caller appends the decision-log record) is amended by this plan's ADR, which records that the endpoint writes the line, and the endpoint's Javadoc (`DecisionAnswerEndpoint.java:55`) is corrected. (c) Tests that fail at the head: one line per answer kind and channel with `state_id` `decision.record`, `follows` naming the adjudication record where one exists and null where none does, the link from the question record naming the allocated id, a request without a decision id accepted (it carries none), the rollback leaving none, the amendment source `operator`, and an answer to a decision that `revisits` one writing the `answered_differently` correction when it picks another option and none when it picks the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A project's setup asks (tests first, R10).** A decision of the project's workspace scope (a question of its setup) is delivered, announced with its project and answered like a plan's, through the same states and the same record; its line goes to the workspace's decision log; what it blocks is the setup only, derived on every read, never a plan. Chat over it is offered as for a plan's and disabled with its reason where the setup's workflow raised the question and no planning role exists (the routing itself is `PLAN-CL-76`'s). Tests that fail at the head: the announcement names the project, the answer records to the workspace's log and question log, the block is `setup`, and the chat is disabled with the reason where no planning role exists and offered where one does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **A start's entry asks (tests first, R10) and the statements.** A decision of a start's entry is announced with its entry, held in the entry's `questions.jsonl` and `decision-log.jsonl`, answered through the same states and record, and holds only the entry; at `start.create-scope` the entry's lines reach the new scope as `PendingEntryCreation` moves them, and the decision-log lines keep their identifiers, the new scope's counter continuing after the highest of them (`PLAN-CL-32`'s copy, which this plan does not change; Operator decision (2026-12-11, grilling G12)); this plan asserts that copy end to end only (an entry's decision answered, the scope created, the plan's log holding the line with its id), with `PendingEntryCreation` read only. The developer guides, one ADR per design decision (the answer line is written by the answer transaction, not by a state of its own; the scopes share one path), the `doc/Traceability.adoc` lines of `PM-WF-12` and the lines appended to the `PM-WF-19` section `PLAN-CL-32` creates, and the removals from `doc/plans/decision-engine.adoc` are written with their code: Task 6 and the rest of Task 2 (built by `PLAN-V2-23`, #850; verify first and name what each rests on), Task 5 if `PLAN-CL-37` has landed (else `PLAN-CL-37` removes it), and, if `PLAN-CL-37` and `PLAN-CL-76` have both landed, the close of the package (the row set to `done` without a link, the package dropped from every dependency column, the file deleted; otherwise the later of them closes it). Tests that fail at the head: the announcement names the entry, both entry stores receive the lines, the block is `entry`, an entry's decision never holds a plan, and, end to end, the copy at creation keeps the lines and their ids.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. The leftovers of the PLAN-CL-33 landing: the tests that cannot fail, the checks that live by convention and the stale statements (tests first, R10, R15)
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the answer line per kind and channel, and the `answered` line naming the allocated id with `AnswerRequest.decisionId` gone, shown by tests that fail at `d9f4aa11` (no decision-log writer exists there); the rollback test is new too; the `answered_differently` correction for a revisiting answer that picks another option, shown by a test; ADR `runtime-question/005` and the endpoint's Javadoc state that the endpoint writes the decision-log line.
- D2: the setup scope's delivery, record and block, shown by tests that fail at `d9f4aa11`.
- D3: the entry scope's delivery, record and block, shown by tests that fail at `d9f4aa11`, and the copy asserted end to end; the move of the entry's stores at creation holds at `d9f4aa11` (`PendingEntryCreation`) and is kept, unedited here; `doc/plans/decision-engine.adoc` no longer lists Task 6 or Task 2, nor Task 5 if `PLAN-CL-37` has landed; if `PLAN-CL-37` and `PLAN-CL-76` have both landed, the row reads `done` with no link and the file is deleted.- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the chat's routing, the routes and the clients are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the answer transaction is `pm-runtime` code; this plan changes no `pm-core` code, `PendingEntryCreation` is read only, so no separate `-pl pm-core` run is required; the integration-tests profile exists only for `pm-core` and `pm-runtime`; `pm-workflow` is covered by `verify -Pcoverage`) (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- (a) Verify first, at the head of `main`, each leftover of `landings/PLAN-CL-33.md` against the code. (b) The tests that cannot fail are made able to: `WaiverRequestAnswer.*.decisionLogLine()` is no hard-coded `Optional.empty()` that its test compares with itself (a declined or waived request has a stated log line, or the tests state that none is owed and a test fails when one is written), `NoneFitsAndLater.later()` is tested against a record that must not change, `ReadBackTest.ownOptionInTheOperatorsWords` asserts against the code and not against its own fixture (`ReadBack.show` never consults the part), and the clause 'a recommendation leaking into the task facts is refused' has a refusal test. (c) The checks that live by convention are enforced where the act is produced: the none-fits conditions in `workerContinues` and `quorumRevision` (`NoneFitsAndLater.java:57,143,184`), a `Checked` record that cannot be built around `check` (`OwnWordsInterpretation.java:223`), and a `prompt` and `result` that are checked against each other in `ReadBack.act` (the dropped branch condition on CONFIRM of an option with a condition, the NPE of an own-option result without an own option, `ReadBack.java:150,181`). (d) `check` no longer reports `passagesOccur=false` for a genuine unclear result with no passages (`OwnWordsInterpretation.java:359,390-391`), and the option-count bound is checked before the options array is read in full or the developer guide says it is checked after (`DecisionPartReader.java:202,226`). (e) `AnswerOutcome.Accepted.answeredLines()` and the class Javadoc of `DecisionPartReader` say what they now carry (WITHDRAWN lines; the recommendation is required). (f) The assembly wiring of the five new classes is a row of `doc/plans/owed-outside.adoc` with its recipient. Added 2026-12-19 from the PLAN-CL-33 landing (landings/PLAN-CL-33.md, findings F1 to F8).

## Standing Constraints

- Out of scope: the decision record, the answer endpoint's validation and its four refusals (`PLAN-V2-23`, landed #850), the decision-log store and the amendment appender (`PLAN-CL-32`), the states of the unit (`PLAN-CL-33`), the support per option and the amendment of source `quorum` (`PLAN-CL-37`), the chat (`PLAN-CL-76`), the change of `after_chat` to `chat_id` with `turn_id` (`PLAN-CL-79` D5), the pending entry's creation (shipped).
- Owed outside: routes and clients: `plan-marshall-mcp` and `pm-mcp-clients`.
- `PLAN-V2-23` landed (#850, merge `62684419`) with the endpoint, `OpenDecisions` and `QuestionScope`, which address the workspace and the entry; re-read them at the head of `main` and build on the merged code.
- Operator decisions still owed (R07): none for this plan. The chat subject of the project setup run (before and after enrolment, and the `chat_disabled_reason` while none exists) is not decided here; it is decided at the outline of `PLAN-CL-76` (handle-open item 1, 2026-12-14), which this plan's deliverable 2 feeds.
- Orchestrator (2026-12-11, grilling pass 2): deliverable 1 owns the decision-log line of an operator's answer (decision point `question.answer`); the integration tests run on `pm-runtime` (narrowed by C-15), never `-pl pm-workflow`, and R13, R15 and R16 apply beside R14.
- Operator (2026-12-11, grilling pass 2, H4): this plan writes amendments of source `operator` only; the amendment of source `quorum` is `PLAN-CL-37` D5's.
- Orchestrator (2026-12-11, grilling pass 3, C-2, ~85 %): the operator's amendments are appended through `PLAN-CL-32`'s amendment appender (the typed `amendments` member, `A-<n>` counter); this plan builds no amendment writer of its own.
- Orchestrator (2026-12-11, grilling pass 3, C-7, ~90 %): the `question.answer` decision-log line is written in the answer transaction (`DecisionAnswerEndpoint`, `pm-runtime`), not by the state `decision.record`; the former hypothesis on its place is settled.
- Orchestrator (2026-12-11, grilling pass 4, C-14, ~75 %): the `answered` line names the `decision_id` the log allocates in the answer transaction; `AnswerRequest.decisionId` (a caller-supplied id) is dropped, with `AnswerRequest.java` and its test in the surface.
- Orchestrator (2026-12-11, grilling pass 4, C-15, ~80 %): this plan asserts the entry's copy at creation end to end only; `PendingEntryCreation` and its test are read only here (the copy and its counter are `PLAN-CL-32`'s), so the integration tests run on `pm-runtime` alone.
- Orchestrator (2026-12-11, grilling pass 5, E-4, ~75 %): deliverable 3 removes Task 6 and the rest of Task 2 of `decision-engine` (verify first); the later of this plan and `PLAN-CL-37` removes Task 5; `PLAN-CL-76` removes Task 7; the last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76` flips the row and deletes the package file.
- Operator (2026-12-11, grilling pass 5, M4): deliverable 1 appends the `corrected` record of cause `answered_differently` in the answer transaction when the decision `revisits` one and the answer picks another option, with a test; `PLAN-CL-38` deliverable 4 reads it.
- Orchestrator (2026-12-11, grilling pass 5, L-8, ~80 %): hard edge `PLAN-CL-79` → `PLAN-CL-34`: `PLAN-CL-79` deliverable 5 changes `after_chat` in the answer transaction deliverable 1 writes, after this plan.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `PendingEntryStore.DECISION_LOG` and `QUESTIONS` name the entry's two stores (`PendingEntryStore.java:72-75`) and `PendingEntryCreation` moves the question log and copies the decision store at creation (`PendingEntryCreation.java:52`). Re-grounded 2026-12-19 at `2c640a065`: `PendingEntryStore.QUESTIONS` is at `:73` and `DECISION_LOG` at `:76`.
  - verdict: contradicted | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read by the re-grounding leaf at 2c640a065 after the PLAN-CL-33/-54/-84/-97 merges; the claim bullet corrected in place
- OBSERVED: no class writes a decision-log line (see `PLAN-CL-32`), and `QuestionRecord` carries a `decisionId` member that an `answered` line names (`QuestionRecord.java:93`). Re-grounded 2026-12-19 at `2c640a065`: `QuestionRecord.decisionId` is at `:94`.
  - verdict: contradicted | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read by the re-grounding leaf at 2c640a065 after the PLAN-CL-33/-54/-84/-97 merges; the claim bullet corrected in place
- OBSERVED: `PLAN-V2-23` landed after `d9f4aa11` (#850, merge `62684419`); its branch carried `QuestionScope`, which addresses the workspace and a pending entry (`pm-runtime/.../question/QuestionScope.java`), and `DecisionBlocks` (`:71`) with the values `setup` and `entry`; verify-first that both are in `main` as landed.
  - verdict: corroborated | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read by the re-grounding leaf at 2c640a065 (read-only); unchanged by the four merges
- OBSERVED: the answer transaction is in `DecisionAnswerEndpoint` as landed by #850 (`pm-runtime/src/main/java/de/planmarshall/runtime/question/DecisionAnswerEndpoint.java`, present at `origin/main` `5e1cef34`); the answer line is written there (grilling pass 3, C-7), and the ADR records it.
  - verdict: corroborated | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read by the re-grounding leaf at 2c640a065 (read-only); unchanged by the four merges
- OBSERVED: `status.schema.json` `amendments` is retained untyped at `d9f4aa11`; `PLAN-CL-32` D1 types it and builds the appender this plan calls. Re-grounded 2026-12-19 at `2c640a065`: `amendments` is typed: `Amendment` and `AmendmentAppender` exist in `pm-core` and `AMENDMENTS` is in `WorkflowStatusCodec.TYPED_MEMBERS` (`:246`), landed by PLAN-CL-32 before this plan.
  - verdict: contradicted | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read by the re-grounding leaf at 2c640a065 after the PLAN-CL-33/-54/-84/-97 merges; the claim bullet corrected in place
- OBSERVED (`origin/main` `5e1cef34`): `AnswerRequest` carries a required `decisionId` (`AnswerRequest.java:46`, checked at `:62` and `:70`) that `DecisionAnswerEndpoint` copies into the `answered` line (`DecisionAnswerEndpoint.java:505`): the caller chooses the id today. Re-grounded 2026-12-19 at `2c640a065`: `AnswerRequest` carries `decisionId` at `:48` (checked at `:64` and `:72`), and `DecisionAnswerEndpoint` copies it at `:534`.
  - verdict: contradicted | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read by the re-grounding leaf at 2c640a065 after the PLAN-CL-33/-54/-84/-97 merges; the claim bullet corrected in place

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/question/DecisionAnswerEndpoint.java` (created by `PLAN-V2-23`, #850)
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/QuestionScope.java` (created by `PLAN-V2-23`, #850)
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/OpenDecisions.java` (created by `PLAN-V2-23`, #850)
- `pm-runtime/src/test/java/de/planmarshall/runtime/question/DecisionAnswerEndpointTest.java` (created by `PLAN-V2-23`, #850)
- `pm-runtime/src/test/java/de/planmarshall/runtime/question/OpenDecisionsTest.java` (created by `PLAN-V2-23`, #850)
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/AnswerRequest.java` (`decisionId` dropped)
- `pm-runtime/src/test/java/de/planmarshall/runtime/question/AnswerRequestTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/DecisionScopes.java` (new, name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/DecisionScopesTest.java` (new)
- HYPOTHESIS: the end-to-end test of the entry copy (deliverable 3) in `pm-runtime` `runtime.question` beside `DecisionAnswerEndpointTest`, because it answers through the answer transaction (module and name at outline)
- `pm-workflow/doc/developer/workflow-decision.adoc` (created by `PLAN-CL-33`)
- `pm-runtime/doc/developer/runtime-question.adoc`
- `pm-runtime/doc/adr/runtime-question/005-one-answer-endpoint-validates-and-records-under-the-scope-lock.adoc` (amended: the endpoint writes the decision-log line)
- `pm-workflow/doc/adr/workflow-decision/NNN-the-setup-and-the-entry-share-the-plan-path.adoc` (new; number at outline, R11)
- `pm-runtime/doc/adr/runtime-question/NNN-the-answer-line-is-written-in-the-answer-transaction.adoc` (new; number at outline, R11)
- `doc/plans/decision-engine.adoc` (deleted if this plan lands last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76`)
- `doc/plans/README.adoc` [the package's row, only if this plan closes the package]
- `doc/Traceability.adoc` [append]
- Read only: `doc/specification/store-schemas/18-decision-records.adoc`, `doc/specification/model-work/11-decision-records.adoc`, `doc/specification/state-catalogue/16-decision.adoc`, the amendment appender of `PLAN-CL-32` (`pm-core` `core.store`, name at its outline), `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java` and `pm-core/src/test/java/de/planmarshall/core/store/PendingEntryCreationTest.java` (the copy is `PLAN-CL-32`'s).
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/OwnWordsInterpretation.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/ReadBack.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/NoneFitsAndLater.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/WaiverRequestAnswer.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/decision/OwnWordsInterpretationTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/decision/ReadBackTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/decision/NoneFitsAndLaterTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/decision/WaiverRequestAnswerTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/DecisionPartReader.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/question/AnswerOutcome.java`

## Dependencies and Sequencing

- Depends on: PLAN-CL-33
- Waits outside this epic: none. `PLAN-V2-23` landed (#850); re-read at the head of `main`.
- Overlaps: `pm-runtime/src/main/java/de/planmarshall/runtime/question/` with `PLAN-CL-33` (deliverable 5) and `PLAN-CL-37` (`OpenDecisions`, the support per option, and the report `decision.closed_elsewhere` written from `DecisionAnswerEndpoint`), so the later plan merges `main` first; `PendingEntryCreation.java` is read only here (`PLAN-CL-32`'s copy; `PLAN-CL-59`/`PLAN-CL-61` edit it for the start's sources); `doc/plans/decision-engine.adoc` with `PLAN-CL-33`, `PLAN-CL-37` and `PLAN-CL-76` (each removes its own tasks; the last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76` closes the package); `DecisionAnswerEndpoint.java` and its test with `PLAN-CL-79` deliverable 5 (`after_chat`), which lands after this plan; ADR `runtime-question/005` with `PLAN-CL-33` (which amends its Consequences first).
- `PLAN-CL-76` (chat subjects) relies on `PLAN-CL-33`, not on this plan, and reads the setup and entry scopes this plan makes decidable.
- `PLAN-CL-79` builds on this plan (grilling pass 5, L-8): its deliverable 5 changes `after_chat` in the answer transaction deliverable 1 writes.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-34-decision-setup-and-entry-scopes.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
