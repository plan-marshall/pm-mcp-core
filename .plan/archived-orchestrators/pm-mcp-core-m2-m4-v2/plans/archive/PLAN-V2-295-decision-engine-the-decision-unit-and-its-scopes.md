# PLAN-V2-295: Decisions as the operator meets them, second half: the decision unit's states, the waiver request and the scopes of a setup and an entry

epic: pm-mcp-core-m2-m4-v2
workstream: WS-03
origin: the cut of PLAN-V2-23 (nine deliverables, cap five), on the operator's word of 2026-12-10 ("1, 2 yes"); old Deliverables 3 to 7 of PLAN-V2-23
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-295-decision-engine-the-decision-unit-and-its-scopes.md` and is queued as one row file, `queue/PLAN-V2-295.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record is added where the trace matrix shows a message; R14 and R16 do not apply: `pm-workflow` only.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-decision.adoc` (new) and `workflow-question.adoc`, the ADR directories `pm-workflow/doc/adr/workflow-decision/` (new) and `workflow-question/`; layout: workstream WS-03.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Implement the second half of the work package `decision-engine` of `doc/plans/decision-engine.adoc`: the states of the unit `decision` (the interpreting role, the read-back, the confirmation, none fits and later, the announcement), the waiver request, and the decisions of a project's setup and of a start's entry. It builds on the decision record, the support per option and the answer transaction of PLAN-V2-23 and adds no store of its own. Serves: roadmap Milestone 7 (the operator wait and decisions with their structure), UC-PLN-2 (`PM-WF-12`, `PM-WF-18`, `PM-WF-20`); State Catalogue § Unit `decision`, Model Work § Answers in the Operator's Own Words and § Delivery to the Operator. Where: `pm-workflow` (the decision unit's states, `workflow/decision`, `workflow/question`).

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. The interpreting role `interpret` (`read_only`, its corpus topic `own_words`), the read-back (`decision.read-back`: _confirm_, _edit_ with new words interpreted again, _choose_ an option instead) and the clarification; the confirmation `decision.confirm` before `decision.record` for a decision of more than one part or one not `reversible`, showing the whole answer and what follows from it, with _confirm_ and _back_.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. None fits and later: _none fits_ (with a note; offered only where the decision names a role that can ask anew or a quorum is declared that can vote again) goes to `decision.withdraw`: a worker's question closes with the answer `none_fits`, which the continuing task carries in `facts.answers` with its `ask` link offered again within the question bound, and a quorum's decision is voted again on a new revision; _later_ answers nothing, the decision stays open and announced (`decision.announce`), the client leaves it, and its subject (the plan, the epic, the setup, or the entry) waits.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. A waiver request is announced like a decision and answered by `waive` or `decline` (the outcome `declined`, the remediation unit going on; the wait is `operator-wait-and-machine-scope`'s), both operator overrides: no preselection, no interpretation, no chat.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. A project's setup asks: a decision of a project's workspace scope (a question of its setup) is delivered, announced with its project, and answered like a plan's, through the same states and record; it holds the setup only, never a plan; Chat over it is offered as for a plan's, disabled with its reason where the setup's workflow raised the question and no planning role exists (the routing is `chat`'s).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. A start's entry asks: a decision of a start's entry is announced with its entry, held in the entry's `questions.jsonl` and `decisions.jsonl`, answered through the same states and record, and holds only the entry; the stores and their move into the new scope at `start.create-scope` are `start-source-intake`'s, the routing of its chat to `refine` or `decompose` `chat`'s.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:** an answer in own words reaches the decision only after its read-back, _edit_ interpreting the new words again and _choose_ taking an option instead; a decision of several parts or not `reversible` is recorded only after `decision.confirm`, and _back_ returns to the answer; _none fits_ closes a worker's question with `none_fits` and offers its `ask` link again within the question bound, and has a quorum vote again on a new revision, _later_ leaves the decision open and announced and changes nothing; a waiver request is announced like a decision and answered by `waive` or `decline` (no preselection, no interpretation, no chat); a decision of a project's setup is announced with its project, answered and recorded like a plan's, holds no plan, and offers its chat disabled where the setup's workflow raised it; a decision of a start's entry is announced with the entry, held in the entry's `questions.jsonl` and `decisions.jsonl`, and holds only it. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **No record, no answer transaction, no endpoint here:** `DecisionRecord`, the revisions, the support per option, the answer transaction with its four refusals and the answer logic are PLAN-V2-23's; this plan reads them.
- **The routing of the chat is `chat`'s (PLAN-V2-29)** and the stores of an entry with their move are shipped (PLAN-V2-22, #560).
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the findings of the re-ground of the parent spec at `2ee7d70c` (2026-12-10, a read-only leaf); the outline re-reads each.

- OBSERVED: `pm-workflow/.../workflow/decision` holds `package-info.java` only; `pm-workflow/.../workflow/question` holds `QuestionBound` and `QuestionContinuation` beside its package-info and two resources, `decision-envelope-v1.schema.json` among them (`blocks` is not required there, `:6`).
- OBSERVED: `pm-workflow/doc/developer/workflow-question.adoc` and `pm-workflow/doc/adr/workflow-question/001` and `002` exist; `workflow-decision.adoc` and `pm-workflow/doc/adr/workflow-decision/` do not.
- OBSERVED: no `decision.interpret`, `decision.read-back`, `decision.confirm`, `decision.withdraw`, `decision.announce` state exists in code; `doc/specification/state-catalogue/16-decision.adoc` specifies them.
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- OBSERVED: `doc/specification/state-catalogue/16-decision.adoc`, `doc/specification/model-work/06-envelopes-questions-deadlines.adoc`, `doc/specification/model-work/10-decision-quorum.adoc`, `doc/plans/decision-engine.adoc`, `doc/Traceability.adoc`.
- HYPOTHESIS: new classes under `pm-workflow/src/main/java/de/planmarshall/workflow/decision/` and edits in `.../workflow/question/`, possibly `.../workflow/engine/` (`WorkflowEngine`, `ModelWait`, `RestingWait`); the new guide `pm-workflow/doc/developer/workflow-decision.adoc` and ADR directory.

Not surface (R19): `doc/plans/README.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-V2-23, PLAN-V2-83
- PLAN-V2-23 (staged) ships the record, the revisions, the support per option and the answer transaction this plan reads; PLAN-V2-83 is shipped. PLAN-V2-29 (`chat`) and PLAN-V2-41 (`operator-reports`) wait on this plan for the announced states.
- Overlaps with: the Java is disjoint from PLAN-V2-23 (`pm-core` store and `pm-runtime` question logic); shared documents only: `doc/plans/decision-engine.adoc`, `doc/Traceability.adoc` and `doc/log-messages/*.adoc`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-295-decision-engine-the-decision-unit-and-its-scopes.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
