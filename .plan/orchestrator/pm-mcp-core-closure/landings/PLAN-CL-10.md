# PLAN-CL-10 landing — epic decomposition

PR #987, merge commit `9a112dd56` (2026-12-16). Lane plan id: `rb-cl-10-epic-decomposition`. Harness `opencode`, model `deepseek-v4.1-flash/high`. Five
deliverables, all reported met; self-review clear; Sonar 0 open; no operator question was asked. The lane records two CodeRabbit findings as deferred
residue (the duplicate `epic.recut_applied` after a crash, the persisted recut target order).

Analysis: one read-only level-3 leaf over the merged code (no build run, so no test count, Sonar or CI figure was re-checked); the orchestrator re-read the
majors at the merge commit (`DecompositionChecksTest.java:326-347` with `DecompositionChecks.ready` `:198`, `DecompositionSubmitsTest.java:412-444` and
`:495-517`, the landing's residue 9(1) against ADR `workflow-epic/009`). The spec had been re-grounded before the emit (two claims corrected: `claim_section_unreadable`
existed and `ClaimSectionState` lacked `EMPTY`; the link-grammar row already named `source_claims`).

## Verdict

D1 (`EpicIntent.source_claims` with schema, codec and parity test; the draft record and store with restart, unreadable refusal and deletion with the
ledger write; the `operator_dropped` member) and D4 (the crash-resumable `DecompositionCommit`: header, rows, dropped rows, sections, draft delete,
each step idempotent; `RecutEvaluation` applied or review, the report after the transaction; `decomposition_pending`; `EpicActGuard`) are met; the
crash test compares clean and resumed ledgers byte for byte at the four step boundaries. D2 (`EpicSpec`, the six submits; the claim-section enum was
moved to `pm-core` as `EpicSpec.ClaimSectionState` with `EMPTY` and a producer) and D5 (refusals `operator_edited` and `operator_dropped`) are met in
code, with Done-when tests that cannot fail. D3 (the server checks and the ready condition) is correct in code, with one such test. 0 blockers, 4 majors
(3 confirmed by re-reading, the third a landing-message claim), 12 minors.

## Majors, placed in staged plans (PLAN-CL-94 D8, PLAN-CL-12 D5)

- M1 (D3, a test that cannot fail): `droppedRowAndCommittedClaimPlacement` builds the dropped-row draft with `rows(List.of())`, so `ready()` answers
  false (`DecompositionChecks.java:198`) and `agreeOffered` is false whatever `checkSourceClaims` does; the test never looks for
  `UNPLACED_SOURCE_CLAIM`. Deleting the check or the operator-drop exclusion leaves it green. The landing says the unplaced claim "does so again after
  the named row is dropped". Placed: **CL-94 D8**.
- M2 (D2 and D5, tests that cannot fail): `noSubmitChangesTheLedger` writes files the submits never receive (they are pure functions with no path),
  and `redraftKeepsOperatorWork`'s byte-identical assertion compares a store the submits never touch; the guarantee holds by construction but the
  tests do not check it. Placed: **CL-94 D8**.
- M3 (D3, an unsupported claim in the landing message): "no state asks `parallelization_scope`" is attributed to `DecompositionChecksTest`, which asserts
  no such thing, and no such state exists in this repository. Not a deliverable: a claim in a message, noted here.
- M4 (docs, borderline): ADR `workflow-epic/009` says `epic.recut_applied` is reported once per applied proposal; `RecutEvaluation.java:226-276` has no
  zero-change guard, so re-evaluating an applied proposal reports again, and a crash between the report and the return duplicates it. The landing
  discloses it as residue 9(1); the ADR and the guide do not. Placed: **CL-12 D5** (CL-12 sends its proposals through `RecutEvaluation`).

## Minors (kept here, not deliverables)

1. Main code never sets `editedByOperator(true)` and never adds to `operatorDropped`; only a draft written by outside code triggers the guards. The
   landing reports every D5 Done-when met without saying so, and PM-WATCH-DISP-86 was deleted although its guard text asks for a scenario over a draft in
   `decomposition.review`, which does not exist here.
2. `DecompositionCommit.commit(draft, view)` does not check that the draft equals the stored one, and `drafts.delete()` removes whatever is stored.
3. The checks accept a committed retired or to-be-dropped row as a placed claim target or a known prerequisite (`DecompositionChecks.java:256-258, 371-374`).
4. Applying a re-order moves rows that were not moved: the targets are the first free integers (`RecutEvaluation.java:361-372`).
5. `movedWithinCommitted` uses committed rows that all have position 0 and a no-op move, so it cannot detect a wrong insertion.
6. D3 "each check fails alone" is not asserted.
7. D2 "every submit refused with its reason": the `intent` submit and the hidden-character refusals of `spec_section` and `workstream` have no refusal test.
8. `stageRefusals` is titled "accepted in the matched control" but asserts no acceptance.
9. A non-edited row of the draft cannot be re-staged (`duplicate_plan_id`, `DecompositionSubmits.java:401-404`); whether intended was not verified.
10. `DecompositionCommit` does not call the decompose-again guard; the commit refuses only lifecycle `TERMINAL` (`:225`), so a released epic still `ACTIVE` would commit.
11. The lifecycle goes to `ACTIVE` in the header write before any row exists (`:230`), so `firstDecompositionCommitted` is true in the crash window; this follows the specification's order.
12. The change bundles unrelated gate rewrites (`BoundedDocumentReadTest`, `CrossRefResolversTest`, `AsciidocLinkCheckerTest` and others) into the same PR; ADR 009's
    context mentions "the archive order", which does not belong there.

## Residue the lane reported

Deferred, by the lane: the duplicate `epic.recut_applied` across a crash (needs a durable proposal identity beyond `ReportSink`'s contract; now PLAN-CL-12 D5)
and the persisted recut target order before row moves (needs a new machine-store record outside `decomposition.json`; not placed: a design change of the
store, to come with the next plan that touches the recut, and kept in this record).
