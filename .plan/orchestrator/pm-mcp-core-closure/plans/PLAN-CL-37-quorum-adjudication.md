# PLAN-CL-37: The decision quorum: declarations, the adjudication unit, blind votes, the rule and the record

epic: pm-mcp-core-closure
workstream: WS-06-decisions-roles-qualification
lane: runbook
package: decision-quorum-and-calibration (Tasks 1 to 5); decision-engine (Task 5 if this plan lands after `PLAN-CL-34`, and the close of the package if it lands last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record only where a deliverable needs one; R14: the record of a vote and of a decision is written in the deciding transaction; R15: the `pm-workflow` code of deliverables 1 to 5; R16: `OpenDecisions` of `pm-runtime`, deliverable 5.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-decision.adoc`, `pm-workflow/doc/developer/workflow-verify.adoc` and `pm-runtime/doc/developer/runtime-question.adoc`; ADR directories `pm-workflow/doc/adr/workflow-decision/` and `pm-runtime/doc/adr/runtime-question/` (next free number of each at outline time, R11); ADR `runtime-question/006` (`:35-43`, which rejected reading the decision log in `OpenDecisions`) is amended or superseded where deliverable 5 reads the logged votes.
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A decision a role may take is put to a quorum of roles that vote blind, and the operator is asked only where the quorum cannot decide. This plan builds the engine side of that, in the order of the package: the declaration `decide <kind> -> quorum(<roles>, <score>)` with its compiled bounds, availability and validation; the adjudication unit's check, vote tasks, end and vote-wait bound; the blind input a voter receives and the one link it answers by; the decision rule (decided, or escalated with `role_unavailable`, `disagreement` or `below_score`); and the record, the delivery with the votes and the audit. It builds no shipped role, no calibration and no live correction (`PLAN-CL-38`), and it leaves out the judgment vote, shadow votes and unconfirmed decisions, which the specification dropped. The unit text `adjudicate-decisions.pmwf` and the default unit files are the assembly's.

## Provenance

- Package `decision-quorum-and-calibration`, Tasks 1 to 5, one deliverable each, in the same order.
- From `PLAN-CL-33` D5 (the landing carry of `PLAN-V2-23`, #850): the support per option that `OpenDecisions` derives from the quorum's votes (fed `Map.of()` in production, `OpenDecisions.java:193`), folded into deliverable 5 (Orchestrator (2026-12-11, grilling pass): single owner; `PLAN-CL-33` reads it).
- The report kind `decision.closed_elsewhere` (a source owed by `PLAN-CL-20` to "the decision plans"): deliverable 5 (Orchestrator (2026-12-11, grilling pass)).
- Carried watch: `PM-WATCH-DISP-45` (a quorum decides blind, and a missing vote is never agreement; deliverables 3 and 4), `PM-WATCH-DISP-52` (a vote task's options are sorted by `branch_key`; deliverable 3) and `PM-WATCH-DISP-67` (two routes to one model are one voter; deliverable 1, with `PLAN-CL-38`'s shipped-role half).
- Dropped by the specification and not built: the judgment vote (`L-39`), shadow votes (`L-38`) and unconfirmed decisions (`L-37`); the form `shadow` is excluded from the declaration's grammar.
- Owed outside: `adjudicate-decisions.pmwf` and the default unit files with their drift test (`plan-marshall-mcp`, `default-units-and-drift-tests`), the vote roles' content, the routes and the clients' display of the votes.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found: the declaration, its bounds and the model identity are partly built at `d9f4aa11`, and a part that is built is verified and not rebuilt. A deliverable not built is said so in the landing message.

1. **The declarations, availability and validation (tests first, R10).** (a) Verify first: read `workflow/ast/DecisionDeclaration` (`Ask`, `Quorum`, `DECISION_KINDS`), `workflow/verify/DeclarationBounds`, `workflow/model/ModelIdentity` and `CompositionRefusal`, `PlanInstanceComposer`, and Model Work § Decision Declarations; name what exists and what is missing. (b) The declaration `decide <kind> -> ask` or `-> quorum(<roles>, <score>)` of the nine kinds, without the form `shadow`; the compiled bounds on the listed roles (1 to 3, no repeat, the name pattern) and the score (50 to 100) are enforced by the static verification with a reason per refusal; the model identity of two listed roles is one voter (`quorum_not_diverse`, `PM-WATCH-DISP-67`), and availability (the role exists, is valid and is qualified for its form) is read per declaration at the time of the check, with the refusals `role_unavailable`, `role_unqualified` and `quorum_invalid`. (c) Tests that fail at the head for what is missing: each refusal with the declaration named, the bounds at their edges, and the matched control of a declaration that passes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The adjudication unit's check, vote tasks, end and vote-wait bound (tests first, R10).** The unit `adjudicate.decisions` of State Catalogue § Unit `adjudicate.decisions`: its check reads the declaration of the question's decision kind, a question without a quorum goes to the operator unchanged, one vote task is created per listed role through the task entity (not a worker call of the unit's own), the unit ends when every vote task has ended or the vote-wait bound is reached, and a vote that did not arrive by then is a missing vote. A quorum decision the operator answered _none fits_ is adjudicated again on the new revision `PLAN-CL-33` deliverable 3 writes: the check runs again and new vote tasks are created on that revision, the earlier votes not counted. The vote-wait bound is read from the unit's declaration and compiled bounds, never a time decided inside the engine; tests run on a test clock. Tests that fail at the head: one vote task per role, the end on the last vote, the end on the bound with a missing vote, a question of a kind that declares `ask` never creating a vote task, and a new revision after _none fits_ getting one new vote task per role with the old votes left out.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Blind input and the vote link (tests first, R10).** A vote task's facts carry, per question, its `question_id`, `question_text`, `decision_kind`, answer type and options (`branch_key`, `label`, `description`, `consequences`) sorted by `branch_key` and never in their recorded order (an asker lists its recommended option first, so the recorded order would reveal it; `PM-WATCH-DISP-52`), and the facts of the asking state with the evidence, composed as for the asking task; the facts carry no other voter's vote, the declaration's score and, for a role that is not the asker, no recommendation. The voter answers by the one link `submit:vote` with an option and a confidence of 0 to 100; a vote that names an option the question lacks, a confidence outside the bound or a second vote of the same task is refused with its reason. Tests that fail at the head: a recommended option listed first by the asker reaches the voter sorted, the facts carry none of the withheld values (a test over the whole serialised facts), each refused vote, and the link offered once.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The decision rule (tests first, R10).** For each question the votes are those of the declaration's listed roles: the asking role's recommended option with its recommendation confidence where that role is listed, and the answer of every other listed role whose task ended `submitted` with a valid answer. A question is decided on a choice when every listed role voted for the same choice (the same option, the same set of options or the same value), each with a confidence of at least the score; the set is decided when every question is. Otherwise it is escalated with the first reason that holds, in the specification's order: `role_unavailable` (a listed role has no vote: its task ended `lost` or `infeasible`, its role became unavailable after the check, its re-offers were spent or the vote wait expired), `disagreement` (the votes of a question name different options), `below_score` (they agree and a confidence is below the score); a missing vote never counts as agreement (`PM-WATCH-DISP-45`). A mixed set is delivered whole. Tests that fail at the head: one fixture per reason, the order when two hold, a missing vote under otherwise unanimous agreement, confidence exactly at the score and one below, the asker's recommendation counting as a vote only where listed, and a mixed set delivered whole.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The record, the delivery with the votes and the audit (tests first, R10, R14) and the statements.** The adjudication of a set writes, in one transaction, one decision-log record per question (decision point `question.adjudicate`, written through `PLAN-CL-32`'s log) and one `adjudicated` line on each question record that names it. The decision-log record holds the outcome (`decided`: the agreed option as `choice` and the reason `agreement`; `escalated`: `choice: null` and the reason), the declaration applied with its source (the unit and its digest, or `compiled`), the declaration digest of `PLAN-CL-36` for a quorum declaration, the declared score and the agreeing votes against the listed roles as measurements, and every vote (role with harness and model, the chosen `branch_key`, the confidence, the rationale and, for a vote task, its `queue_task_id` and outcome); every question of a set carries the set's outcome and reason, its votes its own. A decided question is closed `answered` with `channel: quorum` and, where it changes the plan's intent, recorded as an amendment of source `quorum`, appended in the same transaction through `PLAN-CL-32`'s amendment appender (the typed `amendments` member; no writer of this plan's own), by this deliverable and by no other plan (`PLAN-CL-34` writes the amendments of source `operator`); in the same transaction, a quorum-decided question whose decision `revisits` a decision-log record and whose agreed option differs from the revisited `choice` gets a `corrected` line of cause `answered_differently`, and a later `question.adjudicate` on the same question that takes another choice than the earlier one gets a `corrected` line of cause `reverted` naming the earlier decision (`model-work/11-decision-records.adoc:230-240`; Operator, grilling pass 5, M4); an escalated decision is delivered to the operator with the votes and dissent as each option's support, which `OpenDecisions` derives with the shipped `DecisionSupport.derive` (`pm-core`, #850) over the votes logged in the decision log (`DecisionVote`) instead of the empty map it is fed at `OpenDecisions.java:193`; no new support or vote type; ADR `runtime-question/006`, which rejected that read while the log did not exist, is amended or superseded with the code. When a decision is answered, withdrawn or cancelled, one report `decision.closed_elsewhere` is written with the channel that closed it, after the closing transaction committed, at each closing site: the answer transaction of `DecisionAnswerEndpoint` (`pm-runtime`; answered), and the callers of `QuestionLog.withdraw` (withdrawn) and `QuestionLog.cancel` (cancelled), which have no production caller at `5e1cef34` (a site that does not exist at the outline is listed as owed with the plan that builds it, never invented here); through the port `ReportSink` (EasyMock in tests; no hard edge): `PLAN-CL-20` builds it as `core.service.ReportSink`; if `PLAN-CL-20` has not landed it when this plan runs, this plan declares it with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`) and the later plan merges `main` first, as `store-schemas/14-plan-instance-waivers-questions.adoc:160` and `model-work/06-envelopes-questions-deadlines.adoc:178` state. The reasons the plan builds are `agreement`, `role_unavailable`, `disagreement`, `below_score` and `kind_ask`; `quorum_invalid`, `role_unqualified`, `calibration_failed` and `live_corrections` are written by the checks of deliverable 1 and `PLAN-CL-38`. The developer guides, one ADR per design decision, the `doc/Traceability.adoc` lines of `PM-WORK-1` and the lines appended to the `PM-WF-19` section `PLAN-CL-32` creates, the dispositions of `PM-WATCH-DISP-45`, `-52` and `-67` (deleted where a named test covers the guard, otherwise amended) and the removal of Tasks 1 to 5 from `doc/plans/decision-quorum-and-calibration.adoc` are written with their code; in `doc/plans/decision-engine.adoc`, Task 5 (answers and amendments) is removed if `PLAN-CL-34` has landed (else `PLAN-CL-34` removes it), and, if `PLAN-CL-34` and `PLAN-CL-76` have both landed, the package is closed (the row set to `done` without a link, the package dropped from every dependency column, the file deleted; otherwise the later of them closes it). Tests that fail at the head: one record per question with its votes in one transaction, the rollback leaving none, the `adjudicated` line, the amendment source, the `answered_differently` correction of a revisiting quorum decision that agrees on another option (none when it agrees on the same), the `reverted` correction of a later adjudication of the same question that takes another choice, the delivered support per option read from logged votes (fails with the empty map), and one `decision.closed_elsewhere` report per closing with its channel at each site that exists (an answer through `DecisionAnswerEndpoint` at least), none for a refused answer.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour above, shown by tests that fail at `d9f4aa11` (no adjudication code exists in `pm-*/src/main`); what D1 found built is named and verified by its existing tests.
- D5: the `answered_differently` and `reverted` corrections, each shown by a test; ADR `runtime-question/006` no longer rejects the log read; `doc/plans/decision-engine.adoc` no longer lists Task 5 if `PLAN-CL-34` has landed; if `PLAN-CL-34` and `PLAN-CL-76` have both landed, its row reads `done` with no link and the file is deleted.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the unit text, the vote roles, the routes and the clients are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the integration-tests profile exists only for `pm-core` and `pm-runtime`; `pm-workflow` is covered by `verify -Pcoverage`; `-pl pm-core -am` is added only if the plan changes `pm-core`) (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the shipped quorum roles, the calibration, its validity and live corrections (`PLAN-CL-38`), the calibration record (`PLAN-CL-36`), the decision log writer (`PLAN-CL-32`), the unit's operator-facing states (`PLAN-CL-33`), the unit text, shadow votes, the judgment vote and unconfirmed decisions.
- Owed outside: see Provenance.
- Operator decisions still owed (R07): none; the order of the escalation reasons is the specification's (`model-work/10-decision-quorum.adoc`, Decision Rule).
- Orchestrator (2026-12-11, grilling pass 2): the plan changes `pm-workflow` and `pm-runtime` (`OpenDecisions`), so R13, R15 and R16 apply beside R14, and the integration tests run on `pm-runtime`, never `-pl pm-workflow`.
- Operator (2026-12-11, grilling pass 2, H4): deliverable 5 owns the amendment of source `quorum`; `PLAN-CL-34` writes amendments of source `operator` only.
- Orchestrator (2026-12-11, grilling pass 3, C-2, ~85 %): the quorum's amendments are appended through `PLAN-CL-32`'s amendment appender (the typed `amendments` member, `A-<n>` counter); this plan builds no amendment writer.
- Orchestrator (2026-12-11, grilling pass 3, C-9, ~85 %): `ReportSink` is declared here only if `PLAN-CL-20` has not landed it, with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`); otherwise this plan calls `PLAN-CL-20`'s port.
- Orchestrator (2026-12-11, grilling pass 3, C-10, ~90 %): deliverable 5's support per option comes from the shipped `DecisionSupport.derive` (`pm-core`, `DecisionSupport.java:41`) over the logged votes (`DecisionVote`); no new support or vote type.
- Orchestrator (2026-12-11, grilling pass 4, C-13, ~70 %): deliverable 2 re-adjudicates a quorum decision answered _none fits_ on the new revision `PLAN-CL-33` deliverable 3 writes (new vote tasks, the old votes not counted); `PLAN-CL-33` tests only its own write of the revision.
- Orchestrator (2026-12-11, grilling pass 4, C-18, ~85 %): `PLAN-CL-36` becomes a hard edge: deliverable 5's record carries `PLAN-CL-36`'s declaration digest of a quorum declaration.
- Orchestrator (2026-12-11, grilling pass 4, C-19, ~70 %): deliverable 5 names the closing sites of `decision.closed_elsewhere` (the answer transaction of `DecisionAnswerEndpoint`; the callers of `QuestionLog.withdraw` and `QuestionLog.cancel`, none in production at `5e1cef34`, owed where absent); `DecisionAnswerEndpoint` and its test are in the surface, with the overlap on it declared with `PLAN-CL-33` deliverable 5 and `PLAN-CL-34` deliverable 1.
- Operator (2026-12-11, grilling pass 5, M4): deliverable 5 appends the `corrected` record of cause `answered_differently` for a quorum-decided answer that revisits a decision and picks another option, and of cause `reverted` for a later `question.adjudicate` on the same question, each with a test; `PLAN-CL-38` deliverable 4 reads them.
- Orchestrator (2026-12-11, grilling pass 5, E-4, ~75 %): the later of this plan and `PLAN-CL-34` removes Task 5 of `decision-engine`; the last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76` flips the row and deletes the package file.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- No wall-clock assertion and no real sleeping: tests use a test clock. A vote's content (rationale included) is untrusted model output: it is validated and never executed or interpolated.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `DecisionDeclaration` (a sealed interface of `Ask` and `Quorum(roles, score, location)`, with `DECISION_KINDS`), `DeclarationBounds`, `ModelIdentity` (Model Work § Model Identity, Rule 13) and `CompositionRefusal` exist in `pm-workflow/src/main`; no class names `adjudicate` or a vote in `pm-workflow/src/main`. Re-grounded 2026-12-19 at `2c640a065`: No class implements adjudication, although several mention it (`StateBehavior`, `UnitType`, `WorkflowDefinition`, `ChatUnitContract`, `PlanInstanceComposer`).
  - verdict: contradicted | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read by the re-grounding leaf at 2c640a065 after the PLAN-CL-33/-54/-84/-97 merges; the claim bullet corrected in place
- OBSERVED: `PlanInstanceComposer` mentions the adjudication; no file of `pm-*/src/main` carries the escalation reasons `role_unavailable`, `disagreement` or `below_score` as a type.
  - verdict: corroborated | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read by the re-grounding leaf at 2c640a065 (read-only); unchanged by the four merges
- OBSERVED: the watch items `PM-WATCH-DISP-45`, `-52` and `-67` stand at `doc/implementation-watch/model-work.adoc` (`:474`, `:493`, `:928`). Re-grounded 2026-12-19 at `2c640a065`: The watch anchors are `PM-WATCH-DISP-45` at `doc/implementation-watch/model-work.adoc:451`, `PM-WATCH-DISP-52` at `:470` and `PM-WATCH-DISP-69` at `:491`.
  - verdict: contradicted | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read by the re-grounding leaf at 2c640a065 after the PLAN-CL-33/-54/-84/-97 merges; the claim bullet corrected in place
- OBSERVED (`origin/main` `5e1cef34`): `DecisionSupport.derive(List<DecisionVote>, List<String>)` (`pm-core` `core.store`, `DecisionSupport.java:41`) and `DecisionVote` exist (#850); no `ReportSink` exists in the tree. Re-grounded 2026-12-19 at `2c640a065`: `ReportSink` exists (`pm-core/.../core/service/ReportSink.java:36`, `report(...)` at `:48`, implemented by `JournalReportSink`; PLAN-CL-20); `OpenDecisions` feeds `Map.of()` at `:194`.
  - verdict: contradicted | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read by the re-grounding leaf at 2c640a065 after the PLAN-CL-33/-54/-84/-97 merges; the claim bullet corrected in place
- OBSERVED (`origin/main` `5e1cef34`): a question is closed by `QuestionLog.answer`, `.withdraw` and `.cancel` (`QuestionLog.java`); the answer is reached from `DecisionAnswerEndpoint` (`pm-runtime`), while `withdraw` and `cancel` have no caller under `pm-*/src/main`.
  - verdict: corroborated | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read by the re-grounding leaf at 2c640a065 (read-only); unchanged by the four merges
- HYPOTHESIS: availability and qualification are read through ports the engine already has (`RoleCatalog` in `pm-core`); verify first (deliverable 1). Re-grounded 2026-12-19 at `2c640a065`: `DeclarationDigest` exists (`pm-core/.../core/role/qualification/DeclarationDigest.java`; PLAN-CL-36).
  - verdict: contradicted | checked_at: 2c640a065 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read by the re-grounding leaf at 2c640a065 after the PLAN-CL-33/-54/-84/-97 merges; the claim bullet corrected in place
- HYPOTHESIS: the vote task is created through the task entity and the queue task record without a change to `queue-task.schema.json`; verify first (deliverable 2).

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/ast/DecisionDeclaration.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/DeclarationBounds.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/model/ModelIdentity.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/model/CompositionRefusal.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/QuorumAvailability.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/AdjudicationUnit.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/VoteTask.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/BlindVoteInput.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/QuorumRule.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/AdjudicationRecord.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/package-info.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/QuorumAvailabilityTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/AdjudicationUnitTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/BlindVoteInputTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/QuorumRuleTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/AdjudicationRecordTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/DeclarationBoundsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/OpenDecisions.java` (created by `PLAN-V2-23`, #850)
- `pm-runtime/src/test/java/de/planmarshall/runtime/question/OpenDecisionsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/DecisionAnswerEndpoint.java` (created by `PLAN-V2-23`, #850; the report `decision.closed_elsewhere` of an answer)
- `pm-runtime/src/test/java/de/planmarshall/runtime/question/DecisionAnswerEndpointTest.java`
- `pm-workflow/doc/developer/workflow-decision.adoc` (created by `PLAN-CL-33`)
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `pm-runtime/doc/developer/runtime-question.adoc`
- `pm-runtime/doc/adr/runtime-question/006-the-open-decisions-are-delivered-only-live-plans-only.adoc` (amended or superseded: the log read)
- `doc/plans/decision-engine.adoc` (Task 5 removed if `PLAN-CL-34` has landed; deleted if this plan lands last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76`)
- `doc/plans/README.adoc` [the row of `decision-engine`, only if this plan closes the package]
- `pm-workflow/doc/adr/workflow-decision/NNN-the-quorum-rule-orders-its-escalation-reasons.adoc` (new; number at outline, R11)
- `doc/implementation-watch/model-work.adoc`
- `doc/plans/decision-quorum-and-calibration.adoc`
- `doc/Traceability.adoc` [append]
- `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (new only if `PLAN-CL-20` has not landed it, with its name and shape)
- Read only: `doc/specification/model-work/10-decision-quorum.adoc`, `doc/specification/state-catalogue/13-question-adjudication.adoc`, `pm-core/src/main/java/de/planmarshall/core/role/RoleCatalog.java`, `pm-core/src/main/java/de/planmarshall/core/store/DecisionSupport.java`, `pm-core/src/main/java/de/planmarshall/core/store/DecisionVote.java`, `pm-core/src/main/java/de/planmarshall/core/role/qualification/DeclarationDigest.java` (`PLAN-CL-36`, name at its outline), `pm-core/src/main/java/de/planmarshall/core/store/QuestionLog.java`, the amendment appender of `PLAN-CL-32` (`pm-core` `core.store`, name at its outline).

## Dependencies and Sequencing

- Depends on: PLAN-CL-32, PLAN-CL-33, PLAN-CL-36
- Waits outside this epic: none. `PLAN-V2-23`, whose decision record and answer transaction deliverable 5 delivers into, landed (#850); re-read at the head of `main`.
- `PLAN-CL-20`'s `ReportSink` is called through its port (no hard edge); if `PLAN-CL-20` has not landed it, this plan declares it with `PLAN-CL-20`'s name and shape (`core.service.ReportSink`), and whichever of the two lands second merges `main` first.
- `PLAN-CL-36` supplies the declaration digest deliverable 5 records for a quorum declaration (`DeclarationDigest`, `core.role.qualification`); `PLAN-CL-33` deliverable 3 writes the new revision deliverable 2 re-adjudicates after _none fits_.
- Overlaps: `OpenDecisions.java` with `PLAN-CL-33` (deliverable 5, the rest of the `PLAN-V2-23` carry) and `PLAN-CL-34`; `DecisionAnswerEndpoint.java` and its test with `PLAN-CL-33` deliverable 5 (the refusal tests), `PLAN-CL-34` deliverable 1 (the answer line) and `PLAN-CL-79` deliverable 5 (`after_chat`), the later plan merging `main` first; `doc/plans/decision-engine.adoc` with `PLAN-CL-33`, `PLAN-CL-34` and `PLAN-CL-76` (each removes its own tasks; the last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76` closes the package); ADR `runtime-question/006` with `PLAN-CL-33` (which amends its Consequences first); `pm-workflow/src/main/java/de/planmarshall/workflow/decision/` and `workflow-decision.adoc` with `PLAN-CL-33` and `PLAN-CL-34`; `doc/plans/decision-quorum-and-calibration.adoc`, `doc/implementation-watch/model-work.adoc` and `doc/Traceability.adoc` with `PLAN-CL-36` and `PLAN-CL-38`, each deleting only its own lines; `ModelIdentity` and `DeclarationBounds` with `PLAN-CL-38`'s role validation.
- `PLAN-CL-38` (the shipped roles, the calibration run and live corrections) relies on this plan.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-37-quorum-adjudication.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
