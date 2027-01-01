# PLAN-CL-128: An act names the revision it was made on, and a refused start offers a free name

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to six deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `core-store.adoc` of `pm-core/doc/developer/`; `workflow-epic.adoc`, `workflow-primitive.adoc` and `workflow-start.adoc` of `pm-workflow/doc/developer/`. ADRs: one in `core-store` for the revision of the two drafts and their changed schemas (it names the new digests); amend `workflow-epic/016` for the review; one in `workflow-epic` for the commit of a decomposition; one in `workflow-primitive` for the free name.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The operator works in two clients at once, and the drafting role writes too. The contract therefore says that an act names the revision of the state it was made on and that an act against an older one is refused with `conflict`. The two drafts an epic keeps, that of its decomposition and that of a register's review, have no revision. The commit of a decomposition even writes the draft it was handed and then deletes the stored one, so a change made in the other client meanwhile is lost without a word. After this plan both drafts carry a revision, every act on them names it, and what is committed is what is stored. A start whose identifier is taken offers a free one, as the contract promises, and the documents answer what the clients asked about the setup, the consents and the drafts.

## Provenance

- The message `ui-improvements-3-orchestrator-002` (pm-mcp-core #1384), eight questions of the clients, read against the engine at `1716a14e9` on 2026-12-31. Question 2 is deliverables 1 to 3, question 3 deliverable 4, questions 4 to 8 deliverable 5. Question 1 is PLAN-CL-121 deliverable 5 (c).
- The contract: Hypermedia Format 01 (_Operator Representation_, _Operator Links_), and in plan-marshall-documentation MCP Tools 01 (_Bootstrap Commit Re-Check_, `plan_id_taken`), read at `f5be08e`.

## Deliverables

5 deliverables, one commit per concern, in this order.

1. **The draft of a decomposition carries a revision (tests first).** (a) Verify first: re-read Hypermedia Format 01 (_State_, _Operator Links_), Store Schemas 04 (_Decomposition Draft_), `DecompositionDraftStore` with its writers, and `SettingsConflict` with `ExplorerStore` and `PlanOverridesStore`, which hold the pattern. (b) The draft holds a `revision`, a whole number that every write raises: a submit of the drafting role, an edit of the operator, an accepted proposal of the chat. (c) A write names the revision it was made on; the store compares it under the lock of the epic, and an older one is refused as `conflict` with the current revision and the current draft, nothing written. The first write of a draft names that there is none. (d) A new draft never takes up a number an earlier draft of the same epic had, so that a client left open over the old one cannot pass; how, the outline decides. (e) `EpicEndedPlanReaction.proposal` recognises its own proposal after a restart by what it proposes, not by the revision or the instant. (f) The schema changes under its version (R11: the ADR names the new digest, the pin follows).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **What is committed is the stored draft (tests first).** (a) `DecompositionCommit.commit` takes the revision the operator agreed to and reads the draft from the store itself, under the lock its writes run under. A stored draft of another revision is refused `conflict`; nothing is written, and the draft stays. (b) A commit repeated after a crash goes on where it stopped, at every step: the stored draft is still there until the last one, and a commit whose draft is already deleted and whose ledger holds what it agreed to is read as done, as `ReviewCommit` does. How it knows that without the draft, the outline decides. (c) What the checks refuse stays as it is.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The draft of a register's review does the same (tests first).** (a) `ReviewDraft` holds a `revision` with the rules of deliverable 1; the submit of the role (`ReviewProposals`) and each disposition of the operator raise it. (b) `ReviewCommit` refuses a draft that is not the stored one as `conflict`, with the current revision, and no longer as an `IllegalStateException`; its other refusals and its resume stay. (c) The schema changes as in deliverable 1.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A refused start offers a free name (tests first).** (a) Verify first: re-read MCP Tools 01 of plan-marshall-documentation (_Bootstrap Commit Re-Check_, fetched from its `origin/main`), State Catalogue 09 (`start.ready`, `start-epic.ready`, `start.create`), Phase Workflows 01 (_Plan ID Derivation_), `StartGate.recheck` and `CreateScopeSequence`. (b) A refusal with `plan_id_taken` names, beside the identifier and where it exists, a free alternative the server derived from it: a short number behind the name, inside the grammar of a slug (at most eight parts and 64 characters, so the end of a long name gives way), free by the same tests as the first (no live, archived or deleted plan, no waiting row of an epic). An epic's identifier is treated alike. An identifier that cannot be changed (a recipe's, a pull request's, that of an epic's row) gets none, and a place that cannot be read gets none either. (c) The alternative becomes the proposal of the entry (`options`), so that the ready state shows it as the proposed identifier and a `create` without `plan_slug` takes what is shown. A taken name is never replaced silently: the refusal stands in `commit_refused` until the next `create`. (d) A server that starts a plan by itself takes no alternative; it is refused as today.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The documents answer the clients (documents, and tests where a rule is held by one).** (a) Phase Workflows 01 (_No Reuse While Live, Archived, or Staged_, _Phantom-ID Refusal_) names a link `set_slug`, which no state has: the ready state changes the name with `create` (`plan_slug`). (b) The state representation of Hypermedia Format 01 carries, for the scope of the machine, `onboard_run` as the store has it (`first_run`, `auto`, `reconfigure`, `null`), so that a client tells a later run from the first; and for a state whose task runs, the role of the task and since when it has been at work (`offered_at` of its present attempt). (c) A state that asks several consents (`catalogue.consent`) offers for each its own links, the kind behind the colon: `yes:model_advice`, `yes_remember:model_advice`, `no:model_advice`, and likewise for `probe_harness_models`; State Catalogue 19 and Workflow DSL 02 (_Consent states_) say so, and that a state with one consent keeps the plain `yes`, `yes_remember` and `no`. Verify first that the grammar of a unit's links and `OperatorLinks.linkOf` take such an id; a test holds it. (d) State Catalogue 19 says of the tasks `catalogue.advise` and `roles.propose` that the operator cannot leave them: they end by their own time limit, and the next state offers what is needed. (e) Model Work 08 says of the rows of a decomposition that their order is their place in the list and that the deliverables of a plan stand in the text of its section and nowhere else; the title the operator is said to edit is no field of a row, so the sentence names what the row has. (f) Model Work 08 or State Catalogue (_The Review of a Register_) says that the clients get the disposition as it is stored, an object with its `kind`, and nothing while undecided. (g) The register names for the assembly: the routes that hand the revision in and answer `conflict`, the two members of (b), and the links of (c).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) two writes from the same revision leave the first and refuse the second as `conflict` with the current one, for a submit and for an edit; a draft made after a commit refuses an act of the draft before it; the reaction to an ended plan, repeated after a restart, still knows its own proposal; (2) an edit made between the review and the agreement makes the agreement a `conflict`, the ledger and the draft unchanged; a commit stopped after each of its steps ends complete when it is repeated, also after its last; (3) the same for a disposition changed in the other client, and no `IllegalStateException` leaves a commit whose draft is an older one; (4) a taken name gives a free one that the grammar takes, also for a name of eight parts and one of 64 characters, and skips an alternative that is taken as well; a `create` without a name after the refusal creates the shown one; a recipe, a pull request, a row of an epic and an unreadable place give none; (5) no document names `set_slug`; a link id with a consent kind is found by the engine, and each of the clients' questions 3 to 8 has its answer in the section named.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" or "at refine" in this spec means before the code that builds on the point is written; "the first progress note" is the lane's progress file. One pull request; if the change would pass the 100 files a review covers, the lane asks the operator before it splits it. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled for deliverables 1 to 3 (Orchestrator, 2026-12-31):** the contract stands and the engine follows it, because it already does so for the settings and the explorer (~90 %). The revision is a number and not the instant of the last write, since two writes may share one (~90 %). No draft without a revision is read for the sake of old files: the product is before its first release (~85 %).
- **Settled for deliverable 4 (Orchestrator, 2026-12-31):** a second `create` without a name takes the alternative, because the ready state shows it as the proposal and the operator sees it before the act (~80 %).
- **Settled for deliverable 5 (Orchestrator, 2026-12-31):** one link per consent kind and answer, and not a parameter, because a link is keyed by its id and a unit can guard each one (~80 %). The start of the task is served, because the records have it already (~75 %). Leaving a task of the steward stays impossible: `step_out` belongs to a state that waits for the operator, and the task has a time limit (~85 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the open waits (PLAN-CL-121); the unit texts, the routes and the clients (plan-marshall-mcp, pm-mcp-clients); the twelve entries of `doc/input_from_clients.adoc`, which plan-marshall-documentation answers.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: the draft of a decomposition has `updated_at` and no revision, and its store writes without comparing.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: decomposition-draft.schema.json `required`; DecompositionDraftStore.java, write
- OBSERVED: `DecompositionCommit.commit` checks and writes the draft it is handed, reads no stored one, and deletes the stored one as its last step.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: DecompositionCommit.java:192-222
- OBSERVED: `ReviewCommit` compares its draft with the stored one and answers a difference with an `IllegalStateException`; the review draft has no revision.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ReviewCommit.java:449-460; review-draft.schema.json
- OBSERVED: `EpicEndedPlanReaction.proposal` tells its own waiting proposal by the equality of the whole draft.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EpicEndedPlanReaction.java:332-337
- OBSERVED: `SettingsConflict` carries the current revision and value of a store that refuses an older revision; `ExplorerStore` and `PlanOverridesStore` use it.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ExplorerStore.java:301; PlanOverridesStore.java:114
- OBSERVED: the refusal `plan_id_taken` names the identifier and its place alone, while MCP Tools 01 promises a free alternative.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: StartGate.java:356, takenDetail; mcp-tools/01-core-workflow-tools.adoc:96-97 at f5be08e
- OBSERVED: the entry keeps the proposed slug and title in `options` and the reason of the last refusal in `last_refusal`, so the alternative needs no new member.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: pending-entry.schema.json, options, last_refusal
- OBSERVED: Phase Workflows 01 names a link `set_slug`; State Catalogue 09 gives `start.ready` the links `create`, `back` and `abandon`.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: phase-workflows/01:314-315; state-catalogue/09:87
- OBSERVED: the state representation of Hypermedia Format 01 names neither `onboard_run` nor the start of a task.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: hypermedia-format/01, Operator Representation; status.schema.json:87; queue-task.schema.json:71
- OBSERVED: the consent gate answers one kind at a time, and the engine finds a link by its whole id.
  - verdict: corroborated | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ConsentGate.java, Request, answer; OperatorLinks.java, linkOf
- HYPOTHESIS: the grammar of a workflow unit takes a link whose id names a consent kind behind a colon.
  - verdict: unverifiable | checked_at: 1716a14e9 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: the identifier registry allows a qualifier; the parser is read at the outline

## Expected Surface

- `pm-core/src/main/resources/de/planmarshall/core/store/decomposition-draft.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/store/review-draft.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/store/DecompositionDraft.java`
- `pm-core/src/main/java/de/planmarshall/core/store/DecompositionDraftCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/DecompositionDraftStore.java`
- `pm-core/src/test/java/de/planmarshall/core/store/DecompositionDraftStoreTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/DecompositionDraftSchemaParityTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraft.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraftCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraftStore.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewDraftStoreTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewDraftSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/DecompositionDraftCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/test/java/de/planmarshall/core/text/LedgerTextCheckTest.java`
- `pm-core/src/main/java/de/planmarshall/core/config/SettingsConflict.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DecompositionCommit.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DecompositionCommitTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DecompositionSubmits.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DecompositionSubmitsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicEndedPlanReaction.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicEndedPlanReactionTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/RecutEvaluation.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/RecutEvaluationTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewCommit.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewCommitTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewProposals.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewProposalsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DecompositionChecksTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatCoreTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatCoreSubjectsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/EpicChatApply.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartGate.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartGateTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/start/CreateScopeSequence.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/start/CreateScopeSequenceTest.java`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-primitive.adoc`
- `pm-workflow/doc/developer/workflow-start.adoc`
- `pm-core/doc/adr/core-store/120-the-decomposition-draft-and-the-staged-spec-are-core-store-records.adoc`
- `pm-workflow/doc/adr/workflow-epic/016-the-review-commit-guards-each-item-and-writes-the-row-before-the-register.adoc`
- `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `doc/specification/phase-workflows/01-planning-phases-1-2.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `doc/specification/state-catalogue/19-onboarding-aspects-models-providers.adoc`
- `doc/specification/workflow-dsl/02-units-jobs-decisions.adoc`
- `doc/specification/hypermedia-format/01-representation-and-link-forms.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: Model Work 08, State Catalogue 09, `workflow-epic.adoc` and `workflow-primitive.adoc` with PLAN-CL-127, so one after the other; `ConfigFileKindPinTest` with PLAN-CL-126 and `core-store.adoc` with PLAN-CL-124, which run: the pin and the developer guide are bookkeeping, the later one merges `main`. `ConfigFileKindPinTest`, `owed-outside.adoc` and `Traceability.adoc` with PLAN-KIT-20 of `pm-mcp-core-kit` and, but for the first, with PLAN-SE-09 of `pm-mcp-core-shared-engine`, which run: bookkeeping as well. Not beside PLAN-KIT-18 there (the same stores), PLAN-SE-08, PLAN-SE-19 or PLAN-SE-20 (they rename across the same files), or PLAN-AR-38 of `pm-mcp-core-architecture` (Store Schemas 04).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-128-an-act-names-the-revision-it-was-made-on.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
