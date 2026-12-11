# PLAN-CL-42: The initial planning-lane router, the clarification bounds and the evidence class of the refine score

epic: pm-mcp-core-closure
workstream: WS-07-planning-phases-lanes-replanning
lane: runbook
package: initial-lane-router (Tasks 1 to 4 and 7)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: format versions stay 1, the status member is already in the schema; R14: `core.store` is changed; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-plan.adoc` and `workflow-classification.adoc`, `pm-core/doc/developer/core-store.adoc` and `core-spi.adoc`; ADR directories `pm-workflow/doc/adr/workflow-plan/`, `pm-core/doc/adr/core-store/` and `core-spi/` (next free number of each at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The plan's initial lane (`light` or `deep`) is chosen by a deterministic router in `init.classify`, without a model and without discovery. The router, the bound of the refine task's clarification batch, the routing of a first pass, the builder check's overflow, the counter of the outline review's revisions and the server-derived evidence class of the refine score are specified and not built. This plan builds them. It builds no light gate, no tie rule of the domain detection and no phase unit text.

## Provenance

- `initial-lane-router` Task 1 (the router `LaneRouter`, the signals `S1`, `S4`, `S5`, the minimum lane, the `lane_route` record): deliverable 1.
- Task 2 (the bound of the clarification batch, the routing of a first pass): deliverable 2.
- Task 3 (the builder check's overflow `facts.builder_open_questions`): deliverable 3.
- Task 4 (the outline review's revisions of a light plan, `outline_review_revisions`): deliverable 4.
- Task 7 (the evidence class of the refine score): deliverable 5.
- Tasks 5 and 6 (the light gate, the tie rule of `init.classify`): `PLAN-CL-44`.
- Owed outside: the `init`, `refine` and `outline` unit text and the role skills: `plan-marshall-mcp`; the detection of `domain-detect` that the tie rule calls: `PLAN-AR-07`.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The router `LaneRouter` and the `lane_route` record (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/01-planning-phases-1-2.adoc#initial-lane-router`, `02-planning-lanes-phases-3-4.adoc#planning-lanes`), `AuditRecord`, `audit-record.schema.json` (`details` is event-specific) and `AuditEvent`, and say in the note where the `lane_route` event is written (the specification says `audit.jsonl`) and which module holds the router; `pm-workflow` may not read stores, so the inputs arrive as values. (b) `LaneRouter` computes the lane from the request text (the original input of `request.md` without its title line and the stored text of every source, a line over 2000 characters skipped, the scan stopped after 50000), the path references (the token pattern the specification fixes), the concrete-request test, the signals `S1` source, `S4` compatibility (`breaking`) and `S5` concreteness, and the team's minimum lane (`deep` wins whatever the signals say, which are still evaluated and recorded); it returns every signal with its value and whether it fired, the minimum lane and the lane, in the form the `lane_route` record carries. A `local_changes` or `pr` plan is not routed. (c) The tests: one case per signal, fired and not fired; the minimum lane `deep` over a `light` route; the bounds of the scan; a heading inside an ingested document never shortening the read text; the record with every signal — each fails at `820d9a5c` (no router exists).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The bound of the clarification batch and the routing of a first pass (tests first, R10).** (a) Verify first: read the specification's Single-Batch Clarification & Relaunch Ceiling (items 1 and 4), `WorkflowStatusCodec` (`refine_relaunch_count`) and `BuilderCheck`. (b) A `refine_prompt` of more than four parts is refused `invalid_link_args`; a submission with questions opens the clarification round whatever its score; a submission without questions below the confidence threshold (95) continues with `low_confidence_manual_review`. (c) The tests: a five-part prompt refused and a four-part one accepted; questions at score 100 opening the round; no questions below 95 continuing with the reason — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The builder check's overflow (tests first, R10).** (a) Verify first: read `BuilderCheck` and the specification's Builder Check, _Routing_ (`phase-workflows/01-planning-phases-1-2.adoc#builder-check`), and the state catalogue entry `refine.builder-check`. (b) The operator questions that remain when the refine relaunch is spent are kept as `facts.builder_open_questions` and the check continues; before the relaunch is spent they route to `refine.awaiting_answers`. (c) The tests: operator questions after the round and after the spent relaunch kept in the facts, with the matched control of questions routed while the relaunch is left — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The outline review's revisions of a light plan (tests first, R10, R14).** (a) Verify first: read the specification (`02-planning-lanes-phases-3-4.adoc#outline-gate`, Outline Review; `timeouts/01-job-budgets-and-waits.adoc#outline-review-revisions`), `LoopBackBudget`, `WorkflowStatus` and `WorkflowStatusCodec.MEMBERS`; `status.schema.json` declares `outline_review_revisions` and the codec does not name it (`WorkflowStatusSchemaParityTest` is `@Disabled` at `820d9a5c`; `PLAN-CL-22` re-enables it with an exclusion of `pause` and `outline_review_revisions`). (b) Each `revise` answer of the outline review of a light plan is charged once by `outline.route-review` to the counter, never reset, against the budget the specification fixes (the default of the `fix` budget of `qgate-findings`, hard cap 5); the budget's end takes the fallback `returned`. This plan adds the one member `outline_review_revisions` to the codec and the typed status (its single owner, Orchestrator (2026-12-11, grilling pass)) and, where `PLAN-CL-22` has landed, removes it from the parity test's exclusion that `PLAN-CL-22` leaves; if `PLAN-CL-22` has not landed, the parity test stays `@Disabled` with its reason naming `PLAN-CL-22` (which re-enables it; this plan never re-enables it), and the parity item is reported met by form. Five other members are `PLAN-CL-22`'s and `pause` is `PLAN-CL-14`'s. (c) The tests: each revise charged once; a spent budget routed as the section states; a restart keeping the count; the member round-trips; the parity test no longer excludes the member (where `PLAN-CL-22` has landed; otherwise met by form) — each fails at `820d9a5c` (the codec refuses the field).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The evidence class of the refine score, and the statements (tests first, R10).** (a) Verify first: read the specification's Six Quality Dimensions, _Evidence Class_ item, the question records (`IntentAcceptance.AnswerChannel`), and watch item `PM-WATCH-PHASE-68`. (b) The server derives `evidence_class` on read from the score's inputs, its own records: `operator_answered` when the plan's clarification round `refine.awaiting_answers` holds an answer the operator gave in the channel `web` or `cli`, otherwise `self_assessment` (a quorum answer never counts); it is not stored (no status member, no schema change) and is shown in `facts`; `submit:refine` carries no class and a submitted one is refused. The specification's statement that the class is "persisted beside the score" (`phase-workflows/01-planning-phases-1-2.adoc:400`) and the text of `PM-WATCH-PHASE-68` are corrected to the derivation on read. (c) The tests: all six dimensions at 100 with an unanswered round derive `self_assessment`; the same submission after a `web` or `cli` answer derives `operator_answered`; a round answered by the quorum derives `self_assessment`; a submission naming a class refused; the class read twice over the same records is the same and no store is written — each fails at `820d9a5c`. (d) The statements of the five deliverables, written with their code: the developer guides, one ADR per design decision (the router's home, the evidence class), `doc/Traceability.adoc` rows of `PM-WF-10` and `PM-WF-11`, watch items `PM-WATCH-PHASE-109` and `-68` deleted where a named test covers their guard, and the removal of Tasks 1 to 4 and 7 from `doc/plans/initial-lane-router.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id; D4's parity item is shown by `WorkflowStatusSchemaParityTest` no longer excluding `outline_review_revisions` where `PLAN-CL-22` has landed, and otherwise the test stays `@Disabled` with a reason naming `PLAN-CL-22` and the item is reported met by form.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the unit text of `init.classify`, `refine.*` and `outline.*` and the routes are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the light gate and the tie rule (`PLAN-CL-44`), the confidence aggregation of the six dimensions and the premise verdicts of refine (not a task of this package), the status members other than `outline_review_revisions` (`PLAN-CL-22`; `pause`: `PLAN-CL-14`).
- Owed outside: the unit text of `init`, `refine` and `outline` and the role skills: `plan-marshall-mcp`; the question-and-answer routes: `plan-marshall-mcp`.
- Operator (2026-12-11, grilling pass 2, H6): `evidence_class` is derived on read from the score's inputs and is not stored; no status member and no schema change carry it; the specification sentence that says "persisted beside the score" is corrected by this plan.
- Orchestrator (2026-12-11, grilling pass 3, E-12, ~85 %): deliverable 4 never re-enables `WorkflowStatusSchemaParityTest`; if `PLAN-CL-22` has not landed, the test stays `@Disabled` with a reason naming `PLAN-CL-22` and the parity item is reported met by form.
- Orchestrator (2026-12-11, grilling pass 4, E-22, ~85 %): `WorkflowStatusSchemaParityTest` is in the Expected Surface, because deliverable 4 edits its exclusion list where `PLAN-CL-22` has landed.
- Orchestrator (2026-12-11, grilling pass 4, E-24, ~70 %): `PLAN-CL-48` no longer builds on this plan (the edge consumed nothing: the intent and outline records it reads exist at the head); this plan gates `PLAN-CL-44` only.
- Operator decisions still owed (R07): none. The router takes its inputs as values handed in, no port; if the outline finds it cannot live in `pm-workflow` without reading a store, it reports that as a refutation and re-scopes.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: no `LaneRouter`, `lane_route`, `evidence_class`, `builder_open_questions` or `low_confidence_manual_review` exists in `pm-*/src` (a `git grep` of those strings finds the specification only).
- OBSERVED: `status.schema.json:285` declares `outline_review_revisions`; `WorkflowStatusCodec.MEMBERS` (`:166-171`) does not name it; `WorkflowStatusSchemaParityTest.java:84-89` is `@Disabled` for it and five other members.
- OBSERVED: `BuilderCheck` exists and its facts carry the intent record only (`BuilderCheck.java`, `BuilderCheckTest`); `IntentAcceptance.AnswerChannel` has `WEB`, `CLI` and `QUORUM` (`IntentAcceptance.java:42`).
- OBSERVED: `audit-record.schema.json` carries `event` as a free string and `details` as an event-specific object, so a `lane_route` record needs no schema change.
- OBSERVED: `WorkflowStatusCodec` carries `refine_relaunch_count` (`:171`).
- HYPOTHESIS: the router belongs to `pm-workflow.plan` or `classification` with its inputs handed in as values, and the `lane_route` write goes through the `AuditSink` port; verify first (Deliverable 1(a)).
- HYPOTHESIS: the clarification bound and the first-pass routing are checks of a submit primitive that the assembly registers; their pure logic lives here; verify first (Deliverable 2(a)).

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/LaneRouter.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/LaneRoute.java` (new, name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/classification/LaneRouterTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/spi/validation/BuilderCheck.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/BuilderCheckTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/validation/RefineSubmission.java` (new, name at outline)
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/RefineSubmissionTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java` (deliverable 4: the exclusion of `outline_review_revisions`, `:84-89`, lifted only where `PLAN-CL-22` has landed; E-12 of pass 3)
- `pm-core/src/main/java/de/planmarshall/core/store/IntentAcceptance.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/LoopBackBudget.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/OutlineReviewRevisionsTest.java` (new)
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/doc/developer/workflow-classification.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/developer/core-spi.adoc`
- `pm-workflow/doc/adr/workflow-plan/NNN-the-initial-lane-is-routed-from-values.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-the-evidence-class-is-derived-on-read-and-not-stored.adoc` (new; number at outline, R11)
- `doc/specification/phase-workflows/01-planning-phases-1-2.adoc` (the _Evidence Class_ sentence, `:400`)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/initial-lane-router.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`, `doc/specification/timeouts/01-job-budgets-and-waits.adoc`, `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-40
- Waits outside this epic: none.
- Gate for `PLAN-CL-44` (the light gate and the tie rule follow the router).
- Overlaps: `WorkflowStatusCodec.MEMBERS` and `WorkflowStatusSchemaParityTest` are edited by this plan (`outline_review_revisions`), by `PLAN-CL-14` (`pause`) and by `PLAN-CL-22` (five members, in schema order); whichever lands later merges `main` first and re-reads the list. `LoopBackBudget` is shared with `PLAN-CL-41` and `PLAN-CL-43`; `BuilderCheck` and `IntentAcceptance` with `PLAN-CL-40`; `doc/plans/initial-lane-router.adoc` with `PLAN-CL-44`. The gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-42-initial-lane-router.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
