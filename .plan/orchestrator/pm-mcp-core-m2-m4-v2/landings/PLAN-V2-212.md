# Landing Analysis: PLAN-V2-212 — the lesson claim at hand-back and the merged completion of the cleanup step

epic: pm-mcp-core-m2-m4-v2
workstream: WS-12
pr: #657 (https://github.com/plan-marshall/pm-mcp-core/pull/657), merge `c3ce90f5` (squash through the merge queue; 14 files, +133/-31), analysed on the forty-eighth run, 2026-11-29

> Landing record. Source: the plan's inbox message `rb-v2-212-lesson-claim-at-hand-back-and-merged-completion-of-the-cleanup-step-001` (landing-facts present, `merge_state=merged`, `complete: false` for tokens and plugin version, both `unknown`; no candidate lesson), read against git by one read-only leaf (`execution-context-level-3`, R21) that was given the spec and the message as data and ran no build. The orchestrator re-read at the line: `LessonStore.java:556-585` (the guard and the reason), `FinalizeInvariants.java:84-90` and `:260-272`, and `workflow-dsl/04-ast-node-model.adoc:246`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the failing tests first | partly | 1a: `LessonClaimTest.afterRelease`, the UNCLAIMED cells of `otherStates`/`otherStatesByB`, `test-first` (run `bb1a7b26`, 3 failures); 1b: `CompiledInvariantsTest:179-239`, `mutation-after` only (the widening reverted, one failure); the pass and preservation cases cannot fail at the base by nature |
| D2 the changes | shipped | `LessonStore.java:563-566` refuses only `claim() != null && !planId.equals(claimant)`; `FinalizeInvariants.java:85,88,266-271` `MERGE_OUTCOMES = {merged, pr_merged}` with the outcome named in the message; the alternative (change nothing) is rightly rejected: `workflow-dsl/03:240-241,314,319` and `state-catalogue/07:41,130` name `pr_merged` |
| D3 documents | shipped | `core-store.adoc:957-965`, ADR `core-store/076`, `workflow-verify.adoc:322-324`, `store-schemas/10:83`, `workflow-dsl/04:246`; `Traceability.adoc:1134` was not updated (L3-11) |

## Three-Layer Analysis

### Layer 1 — Specified

All three deliverables hold. Spec inconsistencies: the Objective says INV-FIN-6 lets the cleanup complete "only on a transition named merged" while the code never forbade `pr_merged` (a coverage gap, not a disagreement); the Done-when "the D1 tests fail at `939578b6`" cannot hold for the pass and preservation cases; the cited `CompiledInvariantsTest:837-843` is `:944-946` at the head (a stepped-out route, not a merged-without-cleanup transition); `workflow-dsl/03:319` lists "branch-cleanup on `local_only` and `pr_merged`" and omits `merged`; pre-existing: `phase-workflows/04:237` and `state-catalogue/04:180` say `finalize.open-pr` ends `merged` and enters the merge gate, an edge a name-keyed INV-FIN-6 would flag.

### Layer 2 — Implemented

14 files; the spec's surface names six, the other eight are explained: two specification sentences (R05), `workflow-verify.adoc` (D3), five fixtures forced by the new enum constant (`MergeOutcome`, `InvariantFixtures:685-687`, must now be routed exhaustively), and two anchor changes (`UnitFixtures:87`, `ProjectUnitLoaderTest:429-430`) because `merged -> finalize.land` is now a substring of `pr_merged -> finalize.land` (`Mutation.apply` requires an exactly-once match, `UnitFixtures:275-281`). The existing lesson and invariant tests are unchanged apart from the flipped UNCLAIMED cells.

### Layer 3 — Correct

No major finding.

| Defect | File:line | Reading | Effect | Severity |
|--------|-----------|---------|--------|----------|
| L3-1 | `LessonStore.java:443,484,517,520,563` | the ends decide from the recorded claim: claim refuses a claimed lesson, release refuses an unclaimed one and another plan's claim, retire refuses a claimed one, the applied end now accepts an unclaimed lesson and its own claim and refuses another plan's; the read at `:551` is a locked read inside the scope transaction, so a concurrent claim cannot slip between read and write (residual caveat, pre-existing: `ScopeTransaction.java:65-67`) | consistent | info |
| L3-2 | `LessonStore.java:585,541` | **re-read:** `END_OF_CLAIM_REASON` "the plan landed its changes" and the `@param planId` wording are now also recorded for a handed-back plan whose pull request merged after the hand-back | the reason does not tell the two causes apart | minor |
| L3-3 | `LessonStore.java:546-582` | the applied end retires an unclaimed lesson for ANY plan id; the store cannot check the plan started from it; the spec puts that proviso on the epic queue's call site, which is not in this repository | follows the spec; unproven here | info |
| L3-4 | `LessonClaimTest` | the new tests run through `withoutCommit`; none writes the unclaimed end and reads the record back after commit | persistence of the new path is unasserted | info |
| L3-5 | `FinalizeInvariants.java:263-271` | **re-read:** the check still bites: a transition outside `archive-plan` on `merged` or `pr_merged` without `completes default:branch-cleanup as done` is reported; `pr_merged_unlanded` is not matched (exact name); the mutation edge is anchored exactly once and no other INV-FIN-6 clause fires on it; no vacuous pass in the tests read | sound | info |
| L3-5b | `CompiledInvariantsTest` | no test removes the cleanup from the plain `merged` edge: the `merged` half is covered by no test | pre-existing gap, the spec asks only that `merged` keeps passing | info |
| L3-6 | `FinalizeInvariants` against the assembly | the check is keyed by outcome name alone, not by state or primitive; the shipped default finalize unit lives in plan-marshall-mcp and `Traceability.adoc:2873` states the check of shipped default units is not implemented here; `state-catalogue/07:41,130` complete the cleanup on every `pr_merged` route, so it should pass | not shown from here | minor |
| L3-7 | `FinalizeInvariants.java:245-258` | INV-FIN-5 keys on `merged` only (the gate itself and `archive-plan` exempt): a project unit routing `pr_merged` from a state the gate does not dominate is not caught | a spec question (`workflow-dsl/04:240-242` "every path to the merge"), not a defect today | info |
| L3-8 | `InvariantFixtures`, `finalize.pmwf:47-52` | the declined dedicated gate-entry enum (a new double would enter the ADR 026 baseline) leaves one fixture state routing both outcomes where the spec has two states; a regression keyed on the state or primitive would pass | an acceptable trade | info |
| L3-9 | `store-schemas/10:83`, `workflow-dsl/04:246`, `LessonStore:65-67` | consistent with each other and with the code; the class comment "every other end decides from the claim actually recorded" is vague | info | info |
| L3-10 | `workflow-dsl/04:246` | **re-read:** the row also names the `local_only` route and the barrier's `pass_hand_back`, which the check does not enforce (no reference in `pm-workflow/src/main` apart from unrelated enums) | pre-existing spec and code drift | minor |
| L3-11 | `Traceability.adoc:1134` | still says the claim end "retires the lesson when the plan landed its work" | a documentation lag | info |

**Layer 3 verdict:** findings — 12 points (three minor, nine info). Not shown by reading — every build, test and verify result and the Sonar count (the message's words), that a mutation revert reproduces the claimed failures, the persistence of the unclaimed end through a commit, the epic queue's call site and proviso, the default finalize unit of the assembly. No major finding, nothing reported at once.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| Standing rule R10 | failing test first | partly deviates | 1b is `mutation-after` |
| CLAUDE.md Code Standards | assertion messages 20-60 characters; no new hand-written fake, log record, dependency | conforms | the sample read (21-52); `MergeOutcome` is an existing baseline entry (`hand-written-doubles.txt:64`) |

## Metrics and Anomalies

- Harness opencode, model `deepseek-v4.1-flash/high`, effort `high`, plugin `unknown`, executor `0.1.2184`; `total_tokens=unknown`, `plugin_version=unknown` (never 0); `review_body_findings_total=0`; one Sonar finding (`java:S6126`) fixed.
- The lane's two shell `ls` breaches at the start (the file tools would not list the hidden `.plan` tree) are recorded, no remedy owed. One environment-dependent `pm-runtime` `LspClientTest` flake on the merge head, green on re-run.
- CodeRabbit (required) reviewed `fc52ac08`, "No actionable comments"; Sourcery refused on its budget (optional).

## Routing and Merge Behavior

- Merge: through the merge queue as `c3ce90f5`.
- No candidate lesson in the message; none forwarded.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `#657`; `landing` `landings/PLAN-V2-212.md`; `plan_marshall_plan_id` `rb-v2-212-lesson-claim-at-hand-back-and-merged-completion-of-the-cleanup-step`
- [x] the message archived
- [x] L3-2, L3-4, L3-5b, L3-10, L3-11 and the `workflow-dsl/03:319` omission are carried by the staged cleanup plan PLAN-V2-225 (L3-10 is an ask-at-refine question there: enforce or narrow, recommendation narrow, 65); L3-7 is a Watch
- [x] the Decisions entry and the Open Defects written; resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- **Owed outside this repository:** whether the shipped default finalize unit of the assembly passes the widened INV-FIN-6 (L3-6); the epic queue's proviso at its call site (`epic-auto.adoc:21,36`).
- **Staged:** PLAN-V2-225.
