# Landing Analysis: PLAN-CL-37 — Quorum adjudication

epic: pm-mcp-core-closure
workstream: WS-06-decisions-roles-qualification
pr: #1129 (merged by the merge queue as e3ce8f650c72a6692e8b191fce85bb8dee25bfa2, 2026-12-21)

> Landing record for PLAN-CL-37, a runbook-lane run (sender `rb-cl-37-quorum-adjudication`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1129 merged; the merge is 68 files. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane).
- Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:budget-exhausted` after round 2. Lane: `deliverables_done=6` of 6, D1-D5 "met by form" (compile-red base evidence only), D6 "met" (`mutation-after`). The leaf agrees on D1-D5; D6 is overstated (L2, L3-2). Sonar, test counts and the base evidence are the lane's own, **not re-verified**.
- The lane asked the operator nothing.

## Surface delta (declared 41, realized 68)

`expansion_detected`: 39 added, 12 declared paths not in the merge. **All 12 omissions are legitimate:** read-only files (`RoleCatalog`, `DeclarationDigest`, `DecisionSupport`, `DecisionVote`, `QuestionLog`, `state-catalogue/13`), `ReportSink` (landed by CL-20), the ADR placeholder (covered by `workflow-decision/008`), "verify, do not rebuild" files (`DecisionDeclaration`, `ModelIdentity`, `CompositionRefusal`), and `doc/plans/README.adoc` (the package stays open: PLAN-CL-76's task still stands).

Added (39) include behaviour changes outside the declared surface: `ScopeTransaction` (new `afterCommit` hook and decision-allocation reservation), `DecisionLog` (the entry-log "next id" strictness replaced by the transaction's allocation marks), `NoneFitsAndLater` (new public API), new log records `PM_CORE-103` and one in `RuntimeLogMessages` (justified by R12), four watch-link lines removed from `model-work/10-decision-quorum.adoc` (listed read-only), and gate rewrites of foreign files (imports and indentation in `SubprocessJobRunner`, `OverdueActs`, `BuildEgress`, `WorkerEgressProxy`, `Speech*` tests and `workflow/plan` tests; a `cui-rewrite:disable` marker on a `catch (RuntimeException)` in `RunningWork.java`). The gate-rewrite rule wants them in their own commit; whether they are could not be checked.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 declarations, availability, validation | shipped | `QuorumAvailability.java:262-374`; `DeclarationBounds` refuses a role name outside the grammar; `shadow` refused as STRUCTURE; edge tests at 1 role/50, 3 roles/100 pass, 4 roles/49/101 refuse |
| D2 adjudication check, vote tasks, end, vote-wait | shipped, **plans only** | `AdjudicationUnit.check` `:394`, `voteTaskPlans` `:499`, `end` `:666`, `voteWaitSeconds` `:541`; no queue task or task entity is created anywhere |
| D3 blind input and vote link | shipped | `BlindVoteInput.java:198` sorts the options; `VoteTask.submit` `:262`; serialised-facts test `BlindVoteInputTest.java:68-96` |
| D4 decision rule | shipped | `QuorumRule.decide` `:385`, reason order `:400-416`, revision and SUBMITTED enforcement `:458-464` |
| D5 record, delivery with votes, audit, statements | shipped, **defect (L3-1)** | `AdjudicationRecord.write` `:205`, corrections `:496-520`; `DecisionAnswerEndpoint.reportClosed` `:309` registers an `afterCommit` action; ADR `runtime-question/006` amended; Task 5 removed from `decision-engine.adoc` |
| D6 none-fits-and-later and revisits hand-off | partial | the test and its matched control exist; the "production path" has no caller and its decision-log half cannot fail (L3-2); the owed-outside row for `revisits` exists |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`), reading at `e3ce8f650`. The orchestrator **re-read** M1 at the merge commit.
- **Verdict:** layer 1 partial; layer 2 D1-D5 shipped as libraries, D6 partial; layer 3 defects (2 major, many minor). **Blocker (leaf): yes, L3-1** before `AdjudicationRecord.write` is wired and before PLAN-CL-38 D4 reads the corrections. Nothing in `src/main` calls `AdjudicationUnit.check`, `QuorumRule.decide`, `VoteTask.task`, `BlindVoteInput.facts`, `AdjudicationRecord.write` or `NoneFitsAndLater.recordOutcome`: the wiring is owed outside, so the defect does not act yet.

### Layer 1

- **L1-1 (minor)** The spec says "five deliverables" and lists six; the D6 anchor `DecisionAnswerEndpoint.java:233-245` is stale (the correction code is at `:281-287`).
- **L1-2 (minor)** The `reverted` correction cannot occur under the spec's own rules (a decided revision-1 set closes its question and the revision-2 run never decides); it is reachable only by a hand-seeded log. The hypothesis names `RoleCatalog`; the ports used are `RoleResolver`, `QualificationLookup` and `AvailabilityGuard`.

### Layer 3

- **L3-1 (major, D5) A revisit is applied to every question of a set.** Re-read. `AdjudicationRecord.planQuestion` (`:287`, `:293-296`, `:316-319`, `:329-338`) reads `revisits` from the first asked line and compares it per question against the revisited record's single `choice`. The operator path uses the first answered part only (`DecisionAnswerEndpoint.java:239-267`); the quorum path does not. Scenario: set Q-001 (`revisits: D-0001`, choice `alpha`) and Q-002; the quorum decides Q-001 `alpha` and Q-002 `beta`; Q-002 differs, so a `corrected` line with cause `answered_differently` and choice `beta` is appended to D-0001 although Q-001 agreed; both differing gives two corrections and the last one folds into the export target. Falsifies D5's "none when it agrees"; the test covers single-question sets only (`AdjudicationRecordTest.java:390-418`). **Placed:** PLAN-CL-38 deliverable 5 (PLAN-CL-38 D4 reads these corrections).
- **L3-2 (major, D6) The "production path" is not one, and its decision-log half cannot fail.** `NoneFitsAndLater.recordOutcome` has no caller in `src/main` and only null-checks its `decisionLog` argument, so "the decision log is unchanged" is a tautology; the test also swallows `IllegalStateException` on commit. A judgement call on the Done-when wording; the lane's "met" is overstated. **Placed:** PLAN-CL-38 deliverable 5(c).
- **L3-3 (minor)** `AdjudicationRecord.java:417-428` stages decision records and the amendment before the question-log append (`:440`); a later refusal returns `Refused` with lines staged, against the Javadoc (`:174-175`).
- **L3-4 (minor)** `agreeing_votes` counts matches against the first ballot (`:572-575`); `.confidence(null)` on a quorum record (`:485`) against `model-work/11` (lowest vote confidence); the revision-2 advisory record (`adjudicate.escalated`, `choice` null) is a shape the spec never defines and CL-38 D4's reader could count it as a decision; `reverted` is unreachable in production.
- **L3-5 (minor)** The "at most once per decision" revision limit is not enforced (`CheckInput` accepts any revision >= 1); `DEFAULT_VOTE_WAIT_SECONDS` and `declaredVoteWait` are unused.
- **L3-6 (minor)** `DecisionVote` carries one `branch_key`, so a several-option vote records none and `DecisionSupport` treats it as no answer (the lane's known limitation, documented); `QuorumRule.java:495-499` an asking role on a value part never matches a voter's value and escalates `disagreement`; `:462` a caller-supplied `asker=true` ballot skips the revision and SUBMITTED checks.
- **L3-7 (minor)** `BlindVoteInput.java:47-48, 148-161`: the denylist is exact lowercase keys (`recommended_option`, `declared_score` pass); a legitimate evidence key `confidence` or `score` makes `toToon` throw instead of escalating; `VoteTask.Task` holds the full part list, recommendation included, beside the blind facts; value-schema bounds are not in the facts. `VoteTask.java:262` "second vote of the same task" is a caller boolean.
- **L3-8 (minor)** `ScopeTransaction.commit` `:470-482`: the `afterCommit` report is in memory; a crash between commit and report loses `decision.closed_elsewhere` with no reconciler; withdrawn dependent parts get no closing report (owed-outside row exists); `OpenDecisions.votesByQuestion` ignores the revision.

### Done-when clauses without an asserting test

D1/D2 "read at the time of the check" (no role-set change between calls); D2 "a vote task is created through the task entity" (none is); D3 "facts composed as for the asking task" (caller-supplied) and confidence 0 and 100 accepted; D4 an `infeasible` outcome, a role unavailable after the check, a 3-role 2:1 vote, a missing task at `end`; D5 a forced failure inside `stage`, the `reverted` case beyond seeded state, a multi-question set with `revisits`; D6 "decision log unchanged".

### Lane message vs code

The lane's "vote task via the task entity and queue task record without a schema change: confirmed" is unsupported: only the pure `VoteTask.Task` exists and no queue record is touched.

### Conformance

Deviates: R10 for the clauses above, the gate-rewrite rule (foreign files in the plan's pull request), a watch-link edit to a file the spec lists read-only. Conforms: no dependency change, blind input is sorted and serialised, the package file is kept because PLAN-CL-76's task stands.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`.

## Routing

Both majors went to staged PLAN-CL-38 (the quorum corrections plan that reads these records; 4 to 5 deliverables, at the cap) as deliverable 5. The minors stay in this record.
