# PLAN-CL-10: The decomposition of an epic: draft, checks, agreement and the intent it is cut from

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-decomposition

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-10-epic-decomposition.md` and is queued as one row file, `queue/PLAN-CL-10.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20. (R14 binds the draft store and the one ledger write; R13: the schema members are added to format version 1.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the epic ledger records section, additive) and `pm-workflow/doc/developer/workflow-epic.adoc`; ADR directories `pm-core/doc/adr/core-store/` and `pm-workflow/doc/adr/workflow-epic/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `cui-logging`; say in the first progress note which you read.

## Objective

The cut of an initiative into plans shapes all of an epic's work, so a draft is kept apart from the ledger, checked by the server, shaped by the operator, and written to the ledger in one write only when the operator agrees and every check passes. This plan builds the engine half in `pm-core` and `pm-workflow`: the epic intent's `source_claims` and the draft record with its store, the staged specification and the submits that fill the draft, the server's checks and the ready condition, the agreement with the later runs and the return evaluation of `epic.recut`, and the guard that a new draft never undoes the operator's edits and drops. The sub-workflow `decomposition`, the chat on the draft and the roles' text are foreign.

## Provenance

- old PLAN-V2-32 D2 (the draft of the role `decompose`, kept apart, the server's checks, `agree` only while every check passes, the commit in one ledger write): deliverables 1 to 4.
- old PLAN-V2-32 D5 (a later run over staged rows only; the recut applied without the review or routed to it, the same as old PLAN-V2-38 D7's recut half): deliverable 4. The other half of old 38 D7 (the reactions on a finished plan) is `PLAN-CL-12`.
- old PLAN-V2-32 D7 (the epic intent: persisted with the draft and the decomposition, seeding each plan's claims, read by `epic.through`): deliverables 1 and 4.
- pkg `epic-decomposition` T6 (the epic's `source_claims`, placed in a row, a non-goal or dropped with a reason): deliverables 1 and 3.
- pkg `epic-decomposition` T7 (drafting again keeps the operator's work, PM-WATCH-DISP-86): deliverable 5.
- pkg `epic-decomposition` T1 to T5: T1 deliverable 1, T2 deliverables 2 to 4 (the review, edit/add read-back and chat are unit text), T3 deliverable 4, T4 closed (the restructuring of `epic.decompose` exists only in the unit text, foreign), T5 deliverables 1 and 4.
- old PLAN-V2-32 D1, D3, D4, D6 (a statement, unit text, the scope question, the restructure of code that does not exist): not carried.
- PM-WATCH-GEN-64 (carried to this plan by the old epic's register): closed as not applicable. The carry text of the old epic names for this plan the `source_claims` and the redraft, not a lease; the decomposition has no bound measured from a sign of life (the draft has no lease and no deadline). The outline re-reads the decomposition's waits and reports if it finds one.
- PM-WATCH-DISP-72 (a row a task proposes reaches the ledger only through the operator's review): its engine half is deliverable 4 (a proposal changes the draft, never the ledger).

## Deliverables

Five deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found. The cap is five; each is one real unit.

1. **The intent's `source_claims` and the draft record with its store.** In `pm-core` (`core.store`): `EpicIntent` gains `source_claims` (each load-bearing claim of the epic's sources with where it landed: the plan id of a row, one of the `non_goals`, or `dropped` with a reason, in the form of a plan's `source_claims`), with `epic-intent-v1.schema.json`, `EpicIntentCodec` and the parity test changed together; `EpicIntent.requiredClaims` keeps seeding a plan's claims from the row's `done_when` and the non-goals. `DecompositionDraft` and `DecompositionDraftStore` hold `epics/<epic_id>/decomposition.json` of the machine store (the file of `decomposition-draft.schema.json`): run (`first`, `again`, `recut`), instruction, intent, rows (each with `edited_by_operator`), sections, workstreams, the committed rows a later run drops, and a new member for the plan ids the operator dropped in the review. The draft is kept across leaving the review and a restart, served while open, and deleted with the ledger write. Documentation inside this deliverable: § Epic Intent of the store-schemas specification checked against the schema file it includes (the link-grammar row already names `source_claims`), the guide section, ADRs.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The staged specification and the submits that fill the draft.** `EpicSpec` reads and writes the staged plan sections of `spec.md` by anchor (unique within the file, the anchor grammar of the Identifier Registry), and the claim-section parse gives each section one of `absent`, `empty`, `unreadable`, `parsed`. The submits `stage`, `spec_section`, `workstream`, `intent` and, in a recut, `drop` and `reorder` are validated and persisted into the draft (into the proposal in a recut), never into the ledger: `stage` checks the plan id's grammar and uniqueness, that its `spec_section` exists, the declared surface through `PLAN-CL-07`, prerequisites naming rows of the same epic and `done_when` of 10 to 300 characters; `spec_section` is refused `invalid_link_args` with `claim_section_unreadable` or `section_too_large` (more than six deliverables). The section grammar a claim section must have is stated in the specification first (Claim Labels). Documentation: guide section, ADR, the spec parts.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **The server's checks over a draft and the ready condition.** `DecompositionChecks` checks a draft as the ledger would: the surface disjointness of every staged row against every other non-terminal row (`PLAN-CL-07`'s staging check), prerequisites without a cycle, a workstream for every plan, every staged section parsing, and every source claim of the intent placed (a row the draft holds, a non-goal, or `dropped` with a reason), so that a row the operator drops returns its claims to be placed again. A failing check is a finding with its row and cause and never discards the draft. `epic.decomposition-ready` holds when the draft or the committed epic holds an intent, at least one row is staged and every staged row's section parses; the closing submit is refused `decomposition_not_ready` before it, and _agree_ is offered only while every check passes. Documentation: guide section, Traceability rows of PM-WF-15 and PM-WF-20 for the checks.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
4. **Agreement, a later run and the recut.** `DecompositionCommit` writes, under the epic lock and in an order a crash can resume (R14), the agreed intent and workstreams into the header (`EpicHeader.withDecomposition` through `PLAN-CL-05`'s `EpicHeaderStore.update(...)`, the lifecycle `decomposing` to `active` with the first agreed row), the new and amended queue rows through `PLAN-CL-05`'s store, the sections into `spec.md` and the draft's deletion last; the same intent and decomposition are written in that one write, a plan revision never changes the intent, and a later run changes only staged rows, shows each change against the row it replaces, and leaves what shipped, runs or is paused; a later run (_decompose again_) is refused on an ended epic by `PLAN-CL-07`'s `EpicActGuard` before anything is drafted (B-1). An applied re-order rewrites the `position` of the rows it moves row by row through `PLAN-CL-05`'s `replace` (a row-local write under the epic lock), so the re-order is crash-resumable row by row; two rows that share a `position` during a crash window are tolerated, reported by `PLAN-CL-05`'s `list()` and ordered by `PLAN-CL-08`'s admission tie-break (`plan_id`), and the resumed re-order completes the rewrite. `RecutEvaluation` is the return evaluation of `epic.recut`: a proposal that only re-orders staged rows or amends a staged row's declared surface or prerequisites is applied once the staging check and the cycle check pass (outcome `applied`; the report `epic.recut_applied` is written once after the applying transaction committed and outside it, through `PLAN-CL-20`'s port `core.service.ReportSink`, EasyMock in the tests, no hard edge; declared here only if `PLAN-CL-20` has not landed it, with that spec's name and shape); one that adds, drops or re-scopes a plan (a changed section) is the draft's input and waits for the review (outcome `review`), whatever the epic's automatic mode. No plan starts before the first decomposition is committed. `RecutEvaluation` also answers the predicate of the outcome `decomposition_pending` of `epic.next-work` (a draft waits for its review, or a recut proposal is pending), which `PLAN-CL-08`'s `EpicNextWork` takes as a value (no edge; grilling pass 5, B-2). Documentation: guide section, ADR, the package tasks closed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
5. **Drafting again keeps the operator's work (PM-WATCH-DISP-86).** The draft records the rows the operator edited and the plan ids the operator dropped; a new `decompose` task gets both as facts, and the server refuses a submit that changes an edited row (`operator_edited`) or stages a dropped plan id again (`operator_dropped`) unless the operator's instruction names that row or plan. Documentation: guide section, the watch item deleted when its guard is covered, Traceability rows.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: an intent round-trips through its codec and the header with `source_claims`; the parity test fails when the schema file and the record differ; the draft round-trips, survives a simulated restart, is refused when unreadable, and is gone after the ledger write. Fails at `d9f4aa11` (the intent has no `source_claims`, no draft type exists).
- D2: every submit refused with its reason and accepted in its matched control; a section of each parse state; no submit changes the ledger bytes (compared byte for byte).
- D3: each check fails alone with the row and cause, and the draft stays; a source claim naming no row, no non-goal and no reason refuses _agree_, and does so again after the operator drops the row it named; no state asks `parallelization_scope`.
- D4: a first decomposition and a later one that adds, drops or re-scopes a plan reach the ledger only through the agreement, every check passing; a crash injected between each pair of writes resumes to the same ledger; an applied re-order interrupted after some rows were rewritten leaves rows sharing a `position` readable (reported, not refused) and resumes row by row to the agreed order; a later run changes staged rows only; a recut that only re-orders or amends is applied without the review, handing `epic.recut_applied` to `ReportSink` once (EasyMock), and one that adds, drops or re-scopes waits and reports none, with automatic on and off; _decompose again_ is refused by `EpicActGuard` on a terminal and on a released epic and offered on an active one; `decomposition_pending` holds for a draft awaiting review and for a pending recut proposal, and not for a committed epic with neither (matched control).
- D5: the edited row refused `operator_edited`, the dropped plan refused `operator_dropped`, and the draft after the task holds the edited row byte-identical; the matched control with an instruction naming the row accepts its change.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify` of `pm-workflow` green; the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`.
- **Sonar:** the open-finding read at the head (open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the sub-workflow `decomposition`, `epic.decompose`, `epic.recut`, the `decompose` entity and its link registrations, the chat on the draft and every role's text; the review of registers (`PLAN-CL-11`); the reaction on a landed plan that proposes a recut (`PLAN-CL-12`); the epic landing and the commit state; building the hidden-character check of a ledger submit (`hidden_characters`), which `PLAN-CL-57` builds in `pm-core` beside `HiddenCharacters` (`core/text/`, `PLAN-CL-81`'s table). This plan's `pm-core` writers of the ledger (the draft store, `EpicSpec`) call that check; whichever of this plan and `PLAN-CL-57` lands second wires the call (Dependencies and Sequencing).
- **Owed outside:** the unit text `decomposition.pmwf` and `epic.pmwf`, the `submit:*` link definitions and the registration of the named parameter schema `epic-intent`, and the epic resource's serving of the draft to `plan-marshall-mcp`; the client views of the review to `pm-mcp-clients`. The phantom-ID guard of the plan id derivation is the start packages' (`stage` checks grammar and uniqueness here).
- **Operator decisions still owed (R07):** none. The grammar of a claim section is settled by the delegated decision below and written into `doc/specification/model-work/08-epic-coordination.adoc` before the parser is written.
- Operator decision (2026-12-11, grilling G9): `section_too_large` stays at more than six deliverables — the product's rule; five is only this epic's working cap for its own plans.
- Orchestrator (2026-12-11, grilling pass): the header's read-modify-write is `PLAN-CL-05` deliverable 4's `EpicHeaderStore.update(...)`, consumed here; this plan adds no store method. The `hidden_characters` refusal of a submit is `PLAN-CL-57`'s. (Refined by grilling pass 3, I8/F-7, below.)
- Operator (2026-12-11, grilling pass 3, I8): `PLAN-CL-57` builds the `hidden_characters` check of a ledger submit in `pm-core` beside `HiddenCharacters` (`core/text/`); this plan's `pm-core` writers call it; whichever of this plan and `PLAN-CL-57` lands second wires the call (soft order, no edge; F-7).
- Orchestrator (2026-12-11, grilling pass 3, A-3, ~85 %): deliverable 4 rewrites `position` row by row through `PLAN-CL-05`'s `replace` (row-local, crash-resumable); duplicate positions during a crash window are tolerated by `PLAN-CL-08`'s admission tie-break by `plan_id`.
- Orchestrator (2026-12-11, grilling pass 4, B-1, ~70 %): deliverable 4 calls `PLAN-CL-07`'s `EpicActGuard` for _decompose again_, with its refusal test on an ended epic.
- Orchestrator (2026-12-11, grilling pass 5, B-2, ~75 %): deliverable 4 builds the predicate of `decomposition_pending`, handed to `PLAN-CL-08`'s `EpicNextWork` as a value; no edge.
- Orchestrator (2026-12-11, grilling pass 4, B-3/D-1, ~85 %): `epic.recut_applied` is written through `PLAN-CL-20`'s `core.service.ReportSink` after the transaction committed (EasyMock, no edge); `PLAN-CL-20` has landed it (re-grounded 2026-12-15), so it is read and not declared here.
- **ADR rule:** the next free number in `pm-core/doc/adr/core-store/` and `pm-workflow/doc/adr/workflow-epic/` at outline time and again before finalize (R11); never assume one.
- No new hand-written double; no dependency or plugin; no `pom.xml` edit; format versions stay 1 (members are added to version 1, as the header was); pre-1.0, no shim.
- Where the project analyses its pull requests with Sonar: an open finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the claim-section grammar is the one the orchestrator's own spec parser reads today; the plan writes it into the specification as the stated grammar and builds the parser to it (~70 %).

- Operator decision (2026-12-11, open question 3, option A): the admission order is a stored `position`. PLAN-CL-05 adds `position` to `queue-row.schema.json` (a required integer, unique within the epic; a staged row is placed last), PLAN-CL-08 admits in `position` order, and an applied re-cut that re-orders rows (PLAN-CL-10 deliverable 4) rewrites it. The specification's _Staging Order_ sentence stays. The outline does not ask again. Here: the commit of a decomposition stages each row with the next `position` (assigned by `PLAN-CL-05`'s `create`), and an applied `reorder` rewrites the `position` of the rows it moves row by row through `replace` (grilling pass 3, A-3).

## Claim Labels

Re-grounded 2026-12-15 at `origin/main` `a1b1d1ea4` (the drafting read `d9f4aa11`; 41 commits since, among them PLAN-CL-05, -07, -08, -09, -20). Claims 1, 2 and the surface unchanged; citations moved and two claims were wrong, corrected below.

- OBSERVED: `EpicIntent` has `destination`, `doneWhen`, `nonGoals`, `notYetSpecified` and no `source_claims`; `requiredClaims(rowDoneWhen)` exists — `pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java:37, 59`; `epic-intent-v1.schema.json` has four required members and `additionalProperties: false`.
  - verdict: corroborated | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at a1b1d1ea4 by a read-only leaf; EpicIntent.java:37-38 and :59, codec MEMBERS and schema unchanged since d9f4aa11
- OBSERVED: `decomposition-draft.schema.json` exists with `edited_by_operator` per row and a `dropped` list for committed rows a later run drops; no member records the operator's drops in the review; no Java type reads or writes it — `pm-core/src/main/resources/de/planmarshall/core/store/decomposition-draft.schema.json`.
  - verdict: corroborated | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at a1b1d1ea4; schema unchanged, no Java type reads it (ChatSubject.DecompositionDraft is a chat subject only)
- OBSERVED: the machine store has an `epics` directory kind — `pm-core/src/main/java/de/planmarshall/core/store/ProjectStore.java:61` (`EPICS("epics")`).
  - verdict: corroborated | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at a1b1d1ea4; citation moved to ProjectStore.java:61 and fixed in the spec
- OBSERVED: `EpicHeader.withDecomposition(intent, workstreams, lifecycle)` exists; `EpicHeaderStore.replace` is a blind replace — `EpicHeader.java:121`, `EpicHeaderStore.java:107`; `PLAN-CL-05` deliverable 4 has landed `EpicHeaderStore.update(UnaryOperator<EpicHeader>)` (`:146`, under the epic lock, refuses a callback that rewrites the header), which this plan consumes; no caller of `withDecomposition` exists in `pm-workflow` yet.
  - verdict: corroborated | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at a1b1d1ea4; citations moved to EpicHeader.java:121 and EpicHeaderStore.java:107, update() landed at :146 (PLAN-CL-05 D4); fixed in the spec
- OBSERVED: no `spec.md` reader or writer, no claim-section parse that produces a state, no `section_too_large`, `operator_edited`, `operator_dropped` or `decomposition_not_ready` exists in `pm-core`, `pm-workflow` or `pm-runtime`. `claim_section_unreadable` does exist since PLAN-CL-08: `EpicLaunchability.CLAIM_SECTION_UNREADABLE` (`pm-workflow/.../epic/EpicLaunchability.java:40`) with `ClaimSectionState {PARSED, UNREADABLE, ABSENT}` (`:46`), read by `EpicRowSourceRead` (`:134`) and produced by no class; the enum has no `EMPTY`, so deliverable 2 adds it and writes the producer (the specification, `model-work/08-epic-coordination.adoc:393`, names four states).
  - verdict: contradicted | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read at a1b1d1ea4; claim_section_unreadable exists since PLAN-CL-08 (EpicLaunchability.java:40, ClaimSectionState has three states, no producer); spec rewritten, D2 adds EMPTY and the producer
- OBSERVED (corrected 2026-12-15; the first reading was wrong): the link-grammar row of `epic-intent` (`doc/specification/hypermedia-format/02-link-grammar.adoc:141-142`) already names `source_claims`, and did at `d9f4aa11` (#667). `model-work/08-epic-coordination.adoc:176` already specifies `epic-source-claims`. The row needs no edit.
  - verdict: contradicted | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read at a1b1d1ea4; link-grammar row 141-142 already names source_claims (since d9f4aa11, #667); spec corrected, no row edit owed
- HYPOTHESIS: adding `source_claims` to `epic-intent-v1.schema.json` is compatible with `epic.schema.json`, which embeds the intent — confirm/refute at `pm-core/src/test/java/de/planmarshall/core/store/EpicHeaderSchemaParityTest.java` (verify-at-outline).
  - verdict: unverifiable | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: hypothesis settled in the leaf's reading at a1b1d1ea4 as consistent with D1 (parity test pins the $ref and members); verify-first at the outline
- HYPOTHESIS: the `queue/` rows and `spec.md` are written by the commit in an order a crash resumes to the same ledger (create refuses an existing row; a row equal to the draft's is read as written) — settle at the outline against `PLAN-CL-05`'s store (verify-at-outline).
  - verdict: unverifiable | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: hypothesis settled in the leaf's reading at a1b1d1ea4 as consistent with D1 (parity test pins the $ref and members); verify-first at the outline
- Verify-first clause: `PLAN-CL-05`'s row and store, `PLAN-CL-07`'s staging check and `PLAN-CL-05`'s `EpicHeaderStore.update(...)` are read at the head before D3 and D4 are scoped; a refutation loops back to re-scope.
  - verdict: unverifiable | checked_at: a1b1d1ea4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: hypothesis settled in the leaf's reading at a1b1d1ea4 as consistent with D1 (parity test pins the $ref and members); verify-first at the outline

## Expected Surface

Declared by file; new files marked.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EpicIntentCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/epic-intent-v1.schema.json`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/decomposition-draft.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/EpicHeaderSchemaParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/EpicIntentCodecTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/EpicIntentBuilderContractTest.java` — the record gains `source_claims`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicLaunchability.java` — `ClaimSectionState` gains `EMPTY`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/EpicIntentGenerator.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/DecompositionDraft.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/DecompositionDraftCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/DecompositionDraftStore.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicSpec.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/DecompositionDraftStoreTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/DecompositionDraftSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicSpecTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DecompositionChecks.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DecompositionSubmits.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DecompositionCommit.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/RecutEvaluation.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DecompositionChecksTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DecompositionCommitTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DecompositionSubmitsTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/RecutEvaluationTest.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` — landed by PLAN-CL-20 (`ReportKind.EPIC_RECUT_APPLIED` is registered); read, not created
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- HYPOTHESIS: `pm-core/doc/adr/core-store/NNN-the-epic-intent-carries-source-claims.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- OBSERVED: `doc/specification/hypermedia-format/02-link-grammar.adoc`
- OBSERVED: `doc/implementation-watch/model-work.adoc`
- OBSERVED: `doc/plans/epic-decomposition.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `queue-row.schema.json` and the queue store (`PLAN-CL-05`), the register store (`PLAN-CL-06`), `EpicHeader` and `EpicHeaderStore` (read; `update(...)` is `PLAN-CL-05`'s), the unit text.

## Dependencies and Sequencing

- Depends on: PLAN-CL-05, PLAN-CL-07
- Waits outside this epic: none.
- Overlaps with: `PLAN-CL-08` (the guide; the specification part; deliverable 4's `decomposition_pending` predicate reaches its `EpicNextWork` as a value, B-2), `PLAN-CL-11` (the staged-specification store of deliverable 2 and the `review.json` neighbour; `PLAN-CL-11`'s promote stages a row through it, so run this plan's deliverable 2 before it), `PLAN-CL-12` (the recut evaluation of deliverable 4 is applied by its reaction). `PLAN-CL-06` shares `core.store` and the Traceability file only.
- Dependency finding for the orchestrator: `PLAN-CL-08`'s launchability and its row read `source-epic-row.read` (its deliverable 5, grilling pass 4, G-11) read the claim-section parse state that deliverable 2 produces, and the register declares no edge from `PLAN-CL-08` to this plan; `PLAN-CL-08` takes the state as an input value.
- `PLAN-CL-20`'s `ReportSink` has landed and is called through its port (no hard edge).
- Adjacent to: the chat (`PLAN-CL-75`, whose accepted changes enter the draft through this plan's submits).
- Soft order with `PLAN-CL-57` (no edge; grilling pass 3, I8/F-7): `PLAN-CL-57` builds the `hidden_characters` check in `pm-core` beside `HiddenCharacters` (`core/text/`); whichever of the two lands second wires the call of the check into this plan's `pm-core` ledger writers, with the test that a submit holding a hidden character is refused `hidden_characters` and nothing is written.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-10-epic-decomposition.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
