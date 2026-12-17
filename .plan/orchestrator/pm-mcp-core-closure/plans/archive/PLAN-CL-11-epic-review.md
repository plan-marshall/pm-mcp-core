# PLAN-CL-11: The review of an epic's findings and watches: the engine half

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-review

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-11-epic-review.md` and is queued as one row file, `queue/PLAN-CL-11.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20. (R14 binds the review draft and the one-write commit.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (epic ledger section, additive), `pm-workflow/doc/developer/workflow-epic.adoc`; ADR directories `pm-core/doc/adr/core-store/` and `pm-workflow/doc/adr/workflow-epic/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

The epic keeps what its work surfaces in two registers of its ledger, findings and watches, and the operator decides each item in a review. The registers' records and stores are `PLAN-CL-06`'s; this plan builds what reads and writes them in `pm-core` and `pm-workflow`: the semantics of an item (the repeatable `register_item` submit, the state moves, the watch re-check, the count of new findings the operator is told of), the review draft that keeps the operator's dispositions apart from the ledger until they are written in one write, and the promotion of an item to a staged row under the surface checks. The sub-workflow `review`, its states, the chat and the roles' text are foreign.

## Provenance

- old PLAN-V2-64 D2, engine side only (the registers' items, states and the tasks that add them, the watch re-check, new findings as `needs_operator`): deliverable 1. Its stores are `PLAN-CL-06`.
- old PLAN-V2-64 D4 (promote: the drafted plan staged under the surface checks with its read-back): deliverable 3.
- pkg `epic-review` T1 (the registers): deliverable 1 (the stores: `PLAN-CL-06`); T2 (the sub-workflow `review` with its per-item acts and the commit in one ledger write): deliverables 2 and 3 (the states are unit text); T3 (promote): deliverable 3; T4 (edit through the rewrite and its read-back) and T5 (the operator's words worked from, items read as data): the engine half is the read-back guard of deliverable 2; the role text is foreign.
- old PLAN-V2-64 D1 (a statement), D3 (the sub-workflow's states: unit text), D5 and D6 (role text, negative notes): not carried.
- Watch: none is anchored to the sections the tasks name (the package's Done When).

## Deliverables

Three deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **The semantics of the registers: items, moves, the watch re-check and the new findings.** `EpicRegisters` in `pm-workflow` validates and applies what the epic's tasks submit through `PLAN-CL-06`'s `EpicRegisterStore`: the repeatable `submit:register_item` (`register` `findings` or `watches`, `statement` 10 to 2000 characters, `rules`, `origin`, and for a watch its `trigger`), refused when a watch has no trigger or a finding has one; the item states `open`, `kept`, `dropped` (with the reason), `promoted` (with its row) and the moves between them, a move of a finding to the watches being a new record with the other `register`; the re-check of a watch whose trigger fired (`landing` of the epic or of a named plan, `base_advanced` optionally touching named paths), which turns it into a finding or closes it with its rationale, together with the watch-trigger check that answers the predicate of the outcome `watch_fired` of `epic.next-work`, handed to `PLAN-CL-08`'s `EpicNextWork` as a value (no edge; grilling pass 5, B-2); and the count of the `open` findings the operator has not reviewed yet (opened after the last committed disposition), the epic's `needs_operator` kind `findings`, offered to the `needs_operator` summary through `PLAN-CL-24`'s port `NeedsOperatorSource` (`pm-core` `core.service`; declared here only if `PLAN-CL-24` has not landed it, with the name and shape of that spec), which this deliverable implements for that kind (a port, tested with EasyMock; no hard edge to `PLAN-CL-24`). Only the epic's tasks and the review write the registers; no plan does. Documentation inside this deliverable: guide section, ADR, Traceability rows of PM-WF-15.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The review draft and the read-back guard.** `ReviewDraft` and `ReviewDraftStore` (`pm-core`, `core.store`) hold `epics/<epic_id>/review.json` of the machine store (the file of `review-draft.schema.json`): the register under review, per item the planning role's proposal (`keep`, `drop`, `promote`, `move_to_watches`, with its rationale) and the operator's disposition (`keep`, `drop` with a reason, `promote` with its drafted row, `edit` with the rewritten statement and rules, `move_to_watches`). Leaving the review keeps what was decided and resumes where it stopped. A change a model proposes (a rewrite, a redrafted plan, a chat's proposal) is held as a proposal and becomes a disposition only through the operator's accept; a discard leaves the item unchanged. The remaining proposals are accepted at once only as one act that lists them. Documentation: guide section, ADR on the read-back guard, the spec part.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **The one-write commit and the promotion.** `ReviewCommit` writes the dispositions to the ledger in one write under the epic lock, in an order a crash resumes (R14): each disposition appends its record to the register store, a promoted item stages its row (the queue row through `PLAN-CL-05`'s store and the section through `PLAN-CL-10`'s `EpicSpec`) under the same checks as a decomposition, `PLAN-CL-07`'s staging check and the section parse, and the item becomes `promoted` with its row; the draft is cleared last. A promotion whose row fails the checks stays a disposition the operator corrects, and the commit (_done_) is not offered while one fails. The review is refused on an ended epic by `PLAN-CL-07`'s `EpicActGuard` before a draft is opened or committed (B-1). Documentation: guide section, the package tasks closed, Traceability rows.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Decisions owed at the outline (re-grounded 2026-12-16): a `move_to_watches` disposition needs a trigger, because `EpicRegisterItem` rejects a watch without one, while the disposition of `review-draft.schema.json` has no trigger member; and "promote with its drafted row" needs a shape that carries the section text, because `DecompositionDraft.Row` holds only the anchor and the text lives in the draft's sections. Also: a watch that becomes an open finding keeps its `opened_at` (`EpicRegisterStore.requireIdentity`), so "new since the last committed disposition" keys on the `updated_at` of the record that made it open; the review-draft rules bound is 400 and the register item's is 512.
- Re-read first at the head of `main` (the re-grounding read `6448444ab`); drop what a merge since settled and name the commit.
- D1: a landing and an inbox finding each add an item; every move, including a finding kept as a watch and the reverse, and a watch that fires becoming a finding and being closed; the watch-trigger check answers `watch_fired` for a fired `landing` and `base_advanced` trigger and not for an unfired one (matched control); only an `open` finding is counted as new; the pair of an `open` finding opened before the last committed disposition (not counted) and one opened after it (counted), with the `findings` item offered through `NeedsOperatorSource` while the count is above zero and none at zero (EasyMock); a register record written by a plan's scope is refused. Fails at `6448444ab` (no class exists).
- D2: the draft round-trips and resumes after a simulated restart; a model's proposal never becomes a disposition without the accept (each of accept, instruct again and discard is a test, and the item is unchanged after a discard); the draft is refused when unreadable.
- D3: every disposition lands in one ledger write, also a crash injected between the writes resumes to the same ledger; a promoted item is a staged row that passed the surface check and the section parse; a promotion whose row fails stays a disposition and _done_ is not offered; the review is refused by `EpicActGuard` on a terminal and on a released epic and offered on an active one.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify` of `pm-workflow` green; the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`.
- **Sonar:** the open-finding read at the head (open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the register record, codec and store (`PLAN-CL-06`); the archive check that an `open` finding holds (`PLAN-CL-09`); the staged-specification store and the surface check (`PLAN-CL-10`, `PLAN-CL-07`; called here); the sub-workflow `review`, `epic.review`, `epic.recheck-watches` and the entities `landing` and `coordinate` that submit items; the chat.
- **Owed outside:** the unit text `review.pmwf` and the link registrations of `submit:register_item` and the entity acts, the `…/registers/*` routes and the report registrations to `plan-marshall-mcp`; the role text that works from the operator's words and reads items as data to `plan-marshall-mcp`.
- **Operator decisions still owed (R07):** none. The trust mark and the meaning of "new" are settled by the delegated decision below.
- **ADR rule:** the next free number in `pm-core/doc/adr/core-store/` and `pm-workflow/doc/adr/workflow-epic/` at outline time and again before finalize (R11); never assume one.
- No new hand-written double; no dependency or plugin; no `pom.xml` edit; format versions stay 1; pre-1.0, no shim.
- Where the project analyses its pull requests with Sonar: an open finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Orchestrator (2026-12-11, grilling pass 4, B-1, ~70 %): deliverable 3 calls `PLAN-CL-07`'s `EpicActGuard` for the review, with its refusal test on an ended epic.
- Orchestrator (2026-12-11, grilling pass 5, B-2, ~75 %): deliverable 1 builds the watch-trigger check, the predicate of `watch_fired`, handed to `PLAN-CL-08`'s `EpicNextWork` as a value; no edge.
- Orchestrator (2026-12-11, grilling pass 4, B-7, ~75 %): deliverable 1 implements `PLAN-CL-24`'s `NeedsOperatorSource` for the epic's kind `findings` (declared here only if `PLAN-CL-24` has not landed it, with that spec's name and shape; EasyMock; no edge); `PLAN-CL-24`'s producer list names this plan.
- Orchestrator (2026-12-11, grilling pass 4, B-8, ~80 %): deliverable 1's Done when carries the test pair of a finding opened before and one opened after the last committed disposition.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the trust mark is derived from the item's `origin`, with no new schema member (~75 %); "new" in the count of new findings means opened after the last committed disposition (~75 %).

## Claim Labels

At HEAD `6448444ab` (origin/main, re-grounded 2026-12-16; `PLAN-CL-10` landed as `9a112dd56`, #987).

- OBSERVED: `register-item.schema.json` fixes `item_id` (`EI-<n>`), `register`, `statement` (1 to 2000), `rules`, `origin {kind, ref}`, `state` (`open`, `kept`, `dropped`, `promoted`), `trigger`, `promoted_to`, `opened_at`, `updated_at`, and has no trust or reviewer member — `pm-core/src/main/resources/de/planmarshall/core/store/register-item.schema.json`.
  - verdict: corroborated | checked_at: 6448444ab | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: register-item.schema.json members; no trust or reviewer member
- OBSERVED: the submit's statement bound in the specification is `text[10..2000]`, the schema's `minLength` is 1 — `doc/specification/model-work/08-epic-coordination.adoc` § An Epic's Findings and Watches; the schema file above.
  - verdict: corroborated | checked_at: 6448444ab | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: 08-epic-coordination.adoc:251 text[10..2000] vs schema minLength 1; EpicRegisterItem.java:83-95
- OBSERVED: `review-draft.schema.json` holds `register`, per item `proposal {kind, rationale}` and `disposition {kind, reason, statement, rules, row}` and no Java type reads it — `pm-core/src/main/resources/de/planmarshall/core/store/review-draft.schema.json`.
  - verdict: corroborated | checked_at: 6448444ab | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: review-draft.schema.json exists; no Java type reads it
- OBSERVED: no class of the three modules holds a review draft; the register item and its store exist (`EpicRegisterItem`, `EpicRegisterItemCodec`, `EpicRegisterStore` in `pm-core/src/main/java/de/planmarshall/core/store/`, landed by `PLAN-CL-06`).
  - verdict: contradicted | checked_at: 6448444ab | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: EpicRegisterItem, EpicRegisterItemCodec, EpicRegisterStore exist at origin/main; only the review draft has no class; spec corrected
- OBSERVED: the epic's `needs_operator` kind `findings` is named by the Runtime Model as "new findings of an epic" without a rule for "new" — `plan-marshall-documentation/doc/specification/runtime-model/01-processes-and-transport.adoc` (list at line 382).
  - verdict: corroborated | checked_at: 6448444ab | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: runtime-model/01-processes-and-transport.adoc:388 findings kind new findings of an epic; rule for new sits in 08-epic-coordination.adoc:253
- HYPOTHESIS: the operator's "last reviewed" moment is derivable from the register's records (the `updated_at` of the last disposition) without a new member — confirm/refute at `doc/specification/store-schemas/04-epic-and-change-ledger.adoc` § Findings and Watches Registers (verify-at-outline).
- HYPOTHESIS: a promoted row's section is written through `PLAN-CL-10`'s `EpicSpec` in the same ledger write — confirm/refute against that plan's landed code (verify-at-outline).
- Verify-first clause: `PLAN-CL-06`'s register store (its open-finding filter, id allocation) and `PLAN-CL-10`'s `EpicSpec` are read at the head before D1 and D3 are scoped; a refutation loops back to re-scope.

## Expected Surface

Declared by file; new files marked.

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicRegisters.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewCommit.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicRegistersTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewCommitTest.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraft.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraftCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraftStore.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ReviewDraftStoreTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ReviewDraftSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperatorSource.java` (new only if `PLAN-CL-24` has not landed it, with that spec's name and shape; implemented here for `findings`, B-7)
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-epic/NNN-a-model-proposal-becomes-a-disposition-only-through-the-read-back.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/specification/state-catalogue/17-epic-decomposition-and-review.adoc`
- OBSERVED: `doc/plans/epic-review.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): the register store and item record (`PLAN-CL-06`), `queue-row.schema.json` and the queue store (`PLAN-CL-05`), `EpicSpec` and the draft of the decomposition (`PLAN-CL-10`), `register-item.schema.json` (the trust mark is derived from `origin`; the drop-reason member is `PLAN-CL-06`'s).

## Dependencies and Sequencing

- Depends on: PLAN-CL-06, PLAN-CL-10
- Waits outside this epic: none.
- Overlaps with: `PLAN-CL-10` (the guide, the specification part `model-work/08`, the `core.store` neighbour files, and the promoted row's section store); `PLAN-CL-09` (reads the open-finding filter, not edited here); the other WS-03 plans edit the same guide additively.
- Adjacent to: the chat (`PLAN-CL-75`), whose accepted proposals reach the review draft only through D2's accept; `PLAN-CL-24` (its `NeedsOperatorSource`, implemented here for `findings` through the port, no edge; whichever of the two lands second adds the `implements` or the registration); `PLAN-CL-07` (`EpicActGuard`, reached through `PLAN-CL-10`'s edge); `PLAN-CL-08` (its `EpicNextWork` takes deliverable 1's `watch_fired` predicate as a value; no edge, B-2).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-11-epic-review.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
