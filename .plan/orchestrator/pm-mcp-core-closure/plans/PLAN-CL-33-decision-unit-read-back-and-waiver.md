# PLAN-CL-33: The decision unit: own words, read-back, confirmation, none fits, later and the waiver request

epic: pm-mcp-core-closure
workstream: WS-06-decisions-roles-qualification
lane: runbook
package: decision-engine (Tasks 3, 4 and, in part, 2)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record only where a deliverable needs one; R15: the `pm-workflow` code of deliverables 1 to 5; R14 and R16: deliverable 5 changes `pm-runtime` (`DecisionAnswerEndpoint`) and `core.store` (`DecisionPartReader`).)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-decision.adoc` (new) and `pm-workflow/doc/developer/workflow-question.adoc`; ADR directories `pm-workflow/doc/adr/workflow-decision/` (new) and `pm-workflow/doc/adr/workflow-question/` (next free number of each at outline time, R11); for deliverable 5, `pm-runtime/doc/developer/runtime-question.adoc` and the Consequences of ADRs `pm-runtime/doc/adr/runtime-question/005-one-answer-endpoint-validates-and-records-under-the-scope-lock.adoc` (`:49-50`) and `006-the-open-decisions-are-delivered-only-live-plans-only.adoc` (`:42`), which leave the closing of a dependent part to `PLAN-V2-295` and are amended where deliverable 5 closes it.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The second half of the decision as the operator meets it: an answer in the operator's own words reaches a decision only after the interpreting role has understood it and the operator has confirmed the read-back; a decision of several parts, or one that is not reversible, is recorded only after a confirmation; _none fits_ closes a worker's question or sends a quorum's decision to a new vote; _later_ leaves the decision open; and a waiver request is answered only by `waive` or `decline`. The decision record, the revisions and the answer transaction are `PLAN-V2-23`'s (landed #850) and are read here, not rebuilt; the support per option from the quorum's votes is `PLAN-CL-37`'s and is read here, not built. This plan builds the engine logic behind the states of the unit `decision`, pinned to the state ids of the catalogue; the unit's text is the assembly's.

## Provenance

- `PLAN-V2-295 D1` (the interpreting role, the read-back, the clarification and the confirmation): deliverables 1 and 2.
- `PLAN-V2-295 D2` (none fits and later): deliverable 3.
- `PLAN-V2-295 D3` (the waiver request): deliverable 4.
- `PLAN-V2-295 D4` and `D5` (a project's setup and a start's entry): `PLAN-CL-34`.
- Package `decision-engine` Tasks 3 (the unit `decision`) and 4 (own words and the role `interpret`); the part of Task 2 that is the waiver request. Task 1 (`decision.blocks`) is built by `PLAN-V2-23` (#850, `DecisionBlocks.java:71`); this plan removes it from `doc/plans/decision-engine.adoc` (Orchestrator (2026-12-11, grilling pass)).
- The landing carry of `PLAN-V2-23` (#850): deliverable 5, without the support per option, which moves to `PLAN-CL-37` (Orchestrator (2026-12-11, grilling pass): single owner).
- Owed outside: the unit text `decision.pmwf` and the role artifact `interpret` with its skill and corpus topic `own_words` (`plan-marshall-mcp`, model-facing release content), the answer endpoint's routes and both clients' rendering (`plan-marshall-mcp`, `pm-mcp-clients`), the chat state `decision.chat` (`PLAN-CL-76`).

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The interpretation of own words and the clarification bound (tests first, R10).** (a) Verify first: read `workflow/decision` (a `package-info` only), `workflow/question` (`QuestionBound`, `QuestionContinuation`), the state `decision.interpret` and `decision.clarify` of `state-catalogue/16-decision.adoc`, Model Work § Answers in the Operator's Own Words, and the decision log of `PLAN-CL-32`. (b) The interpreting task receives the question, the options and the words, never the recommendation or the votes; its closed result is an option, an option with a condition, a new option in the operator's words, a delegation where the decision allows one, or unclear, each with the passages of the words it rests on. The runtime checks that the option exists and that the quoted passages occur in the words; a result that fails the check counts as unclear. Unclear within the unit's clarification bound goes to one question of the role about the words and a reply that is added to the words; the bound reached, an infeasible or a lost task leaves the part unanswered with the reason shown. Every result of the role is one `decided` line of the decision point `decision.interpret` in the transaction that ends the task, whether or not the operator confirms it. (c) Tests that fail at the head: a result naming an option that does not exist, a quote not in the words and a recommendation leaking into the task's facts are each unclear or refused; the bound; the decision-log line per result.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The read-back and the confirmation (tests first, R10).** The read-back shows "I understood: ..." beside the operator's words and records nothing before the operator confirms; words that fit no option are offered as the operator's own option, in the operator's words, never as the closest option; the operator can `confirm`, `edit` (new words, interpreted again) or `choose` an option instead. A decision of more than one part or one that is not `reversible` goes through `decision.confirm` before `decision.record`, which shows the whole answer part by part with what follows from it as the runtime composes it, with `confirm` and `back` (back returns to the answer). A single reversible part is recorded without it. Tests that fail at the head: each of the three read-back acts, the own-option rule, the confirmation required by a second part and by a non-reversible decision and not by a single reversible part, and `back` leaving the answer unrecorded.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **None fits and later (tests first, R10).** _None fits_ with a note is offered only where the decision names a role that can ask anew or a quorum is declared that can vote again; it closes a worker's question with the answer `none_fits`, which the continuing task carries in `facts.answers` with its `ask` link offered again within the question bound, and for a quorum's decision writes the new revision the quorum votes on (the vote on it, a new adjudication, is `PLAN-CL-37` deliverable 2's). _Later_ answers nothing: the decision stays open and announced (`decision.announce`), the client leaves it, and its subject (the plan, the epic, the setup or the entry) keeps waiting. Tests that fail at the head: _none fits_ offered and refused by the two conditions, the `none_fits` answer in the facts and the `ask` link offered again within the bound, the new revision of a quorum decision written (this plan's own write only; no vote task is asserted here), and _later_ changing no record.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The waiver request (tests first, R10) and the statements.** A waiver request is announced like a decision and answered only by `waive` or `decline` (the outcome `declined`, the remediation unit going on), both operator overrides: no preselection, no interpretation, no chat, and it is never a decision, so it writes no decision-log line; the wait itself is `operator-wait-and-machine-scope`'s. The new developer guide `workflow-decision.adoc`, one ADR per design decision (the engine logic is pinned to the catalogue's state ids; the unit's text is the assembly's), the `doc/Traceability.adoc` lines of `PM-WF-12`, `PM-WF-18` and `PM-WF-20` and the removal of the covered tasks from `doc/plans/decision-engine.adoc` (Tasks 3 and 4, the waiver part of Task 2, and Task 1, which `PLAN-V2-23` built: `DecisionBlocks.java:71`) are written with their code. Tests that fail at the head: `waive` and `decline` answer a request and set its outcome, an own-words answer or a chat on a waiver request is refused, and no decision-log line is written.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The decision's open work left by PLAN-V2-23 (#850) (tests first, R10).** The support per option (`OpenDecisions` fed `Map.of()`, `OpenDecisions.java:193`) is `PLAN-CL-37`'s and not built here; this deliverable reads it. The decision unit closes a dependent part that an answer did not take, so no part stays open and unanswerable; DecisionEnvelopeReader and DecisionPartReader enforce the envelope schema's bounds while reading (recommendation required, 2 to 5 options, the parts bound before the whole array is parsed); the refusal tests of DecisionAnswerEndpointTest assert the transaction stages nothing, so they can fail. The Consequences of ADRs `runtime-question/005` and `006`, which leave "how the decision unit closes such a part" to `PLAN-V2-295`, are amended to name this closing, with the code.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1 to D4: each behaviour above, shown by a test that fails at `d9f4aa11` (no state logic of the unit exists in `pm-workflow`: `workflow/decision` holds `package-info.java` only).
- D5: a dependent part not taken by an answer is closed with its reason; an envelope without a recommendation, with 1 or 6 options, or with too many parts is refused before the array is read in full; a refusal test fails when the endpoint stages a write; each fails at the head of `main` before this plan; the Consequences of ADRs `runtime-question/005` and `006` name the closing.
- `doc/plans/decision-engine.adoc` no longer lists Task 1.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the unit text, the role content, the routes and the clients are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am` and, because deliverable 5 changes `pm-core`, `verify -Pintegration-tests -pl pm-core -am` green (the integration-tests profile exists only for `pm-core` and `pm-runtime`; `pm-workflow` is covered by `verify -Pcoverage`) (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the decision record, the revisions and the answer transaction (`PLAN-V2-23`, landed #850; this plan only tightens the readers and the refusal tests, deliverable 5), the support per option (`PLAN-CL-37`), a project's setup and a start's entry (`PLAN-CL-34`), the chat (`PLAN-CL-75` to `PLAN-CL-80`), the quorum (`PLAN-CL-37`), the unit text and role content.
- Owed outside: `decision.pmwf`, the role `interpret` and its corpus topic, routes and clients: `plan-marshall-mcp` and `pm-mcp-clients`.
- `PLAN-V2-23` landed (#850, merge `62684419`) with the decision record and the answer transaction this plan reads; re-read them at the head of `main`.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 4, C-13, ~70 %): deliverable 3's tests cover only this plan's own write, the new revision of a quorum decision answered _none fits_; the re-adjudication on that revision is `PLAN-CL-37` deliverable 2's.
- Orchestrator (2026-12-11, grilling pass 5, E-4, ~75 %): this plan removes Tasks 1, 3, 4 and the waiver part of Task 2 of `decision-engine` only; `PLAN-CL-34` removes Task 6 and the rest of Task 2, the later of `PLAN-CL-34` and `PLAN-CL-37` removes Task 5, `PLAN-CL-76` removes Task 7, and the last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76` flips the row and deletes the package file.
- Orchestrator (2026-12-11, grilling pass 2): the plan changes `pm-workflow`, `pm-runtime` and `pm-core` (deliverable 5), so R13 to R16 apply and the integration tests run on `pm-runtime` and `pm-core`, never `-pl pm-workflow`, which has no such profile.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/` holds `package-info.java` only; `workflow/question/` holds `QuestionBound`, `QuestionContinuation`, `package-info.java` and the two envelope schemas; `pm-workflow/doc/developer/workflow-decision.adoc` and `pm-workflow/doc/adr/workflow-decision/` do not exist.
- OBSERVED: `state-catalogue/16-decision.adoc` specifies `decision.open`, `.announce`, `.answer`, `.interpret`, `.read-back`, `.clarify`, `.chat`, `.withdraw`, `.confirm`, `.record` and the two terminals; no code names them.
- OBSERVED: `WaiverRequest` and `WaiverRequestOutcome` (`waived`, `raised`, `declined`, `cancelled`) exist in `core.store`; `WorkflowStatus` types the waiver requests (`waiverRequests`).
- OBSERVED: `PLAN-V2-23` landed after `d9f4aa11` (#850, merge `62684419`, landing record `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-23.md`) with `DecisionStructure`, `DecisionBlocks` (`:71`), `DecisionPartReader`, `DecisionEnvelopeReader` and the answer endpoint in `pm-runtime`; support is fed `Map.of()` in production (`OpenDecisions.java:193`).
- HYPOTHESIS: the states' logic is implemented as plain classes in `workflow.decision` that the assembly's unit calls through the primitive registry; verify first at the outline (the `primitive` package holds `package-info.java` only).
- HYPOTHESIS: the clarification bound of the unit is a declaration the unit carries; the outline names where the engine reads it.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/OwnWordsInterpretation.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/ReadBack.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/DecisionConfirmation.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/NoneFitsAndLater.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/WaiverRequestAnswer.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/package-info.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/question/QuestionContinuation.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/question/QuestionBound.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/OwnWordsInterpretationTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/ReadBackTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/DecisionConfirmationTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/NoneFitsAndLaterTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/WaiverRequestAnswerTest.java` (new)
- `pm-workflow/doc/developer/workflow-decision.adoc` (new)
- `pm-workflow/doc/developer/workflow-question.adoc`
- `pm-workflow/doc/adr/workflow-decision/NNN-the-states-are-engine-logic-pinned-to-the-catalogue.adoc` (new; number at outline, R11)
- `doc/plans/decision-engine.adoc`
- `doc/Traceability.adoc` [append]
- Read only: `doc/specification/state-catalogue/16-decision.adoc`, `doc/specification/model-work/06-envelopes-questions-deadlines.adoc`, `pm-core/src/main/java/de/planmarshall/core/store/WaiverRequest.java`.
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/question/OpenDecisions.java` and its test, only if the closing of a dependent part lives there (the support derivation in it is `PLAN-CL-37`'s)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/question/DecisionAnswerEndpoint.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/question/DecisionEnvelopeReader.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/DecisionPartReader.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/question/DecisionAnswerEndpointTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-question/005-one-answer-endpoint-validates-and-records-under-the-scope-lock.adoc` and `pm-runtime/doc/adr/runtime-question/006-the-open-decisions-are-delivered-only-live-plans-only.adoc` (Consequences amended)

## Dependencies and Sequencing

- Depends on: PLAN-CL-32
- Waits outside this epic: none. `PLAN-V2-23` landed (#850); re-read at the head of `main`.
- Overlaps: `pm-workflow/src/main/java/de/planmarshall/workflow/question/` and `pm-workflow/doc/developer/workflow-question.adoc` with `PLAN-CL-34`; `OpenDecisions.java` with `PLAN-CL-37` (the support per option); `doc/plans/decision-engine.adoc` with `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76`, each removing only its own tasks (the last of `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-76` closes the package; grilling pass 5, E-4); `doc/Traceability.adoc` with `PLAN-CL-34` and the other plans of the epic; ADR `runtime-question/005` with `PLAN-CL-34` (which amends its decision-log sentence) and ADR `runtime-question/006` with `PLAN-CL-37` (which amends its rejected log read), both after this plan by their edges.
- `PLAN-CL-34` builds on this plan; `PLAN-CL-37` (the adjudication that sends an escalated set to the operator, and re-adjudicates a quorum decision on the new revision deliverable 3 writes for _none fits_) and `PLAN-CL-76` (the chat) read it. `DecisionAnswerEndpoint` (deliverable 5) is also edited by `PLAN-CL-34` deliverable 1, `PLAN-CL-37` deliverable 5 (the report `decision.closed_elsewhere`) and `PLAN-CL-79` deliverable 5 (`after_chat`); the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-33-decision-unit-read-back-and-waiver.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
