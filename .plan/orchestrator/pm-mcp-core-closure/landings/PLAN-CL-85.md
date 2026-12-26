# Landing Analysis: PLAN-CL-85 — fix balance

epic: pm-mcp-core-closure
workstream: WS-05
pr: #1280 (part 2 of 2, merged as 6bb81fd8a, 2026-12-26) and #1273 (part 1, merged as f03c7781f, 2026-12-26)

> Landing record for PLAN-CL-85, a `land-spec` run (sender `rb-cl-85-fix-balance`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1273: 88 files, 4 review threads, all resolved. #1280: 61 files, no thread. Both: checks green, Sonar 0 issues, 0 hotspots, quality gate OK. `total_tokens` is unknown (not a defect). Builds, coverage and failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 8 of 8; the reading finds five met and three partly met.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the fix commit in the change ledger | partly: M3 | `ChangeLedgerRecord.java:497-504`; `ChainTailCommit.java:377-378`; `FixCommits.java:55-65` |
| D2 `introduced_by` at filing | partly: M3, M4 | `FixAttribution.java:105-200`; `FindingGrounding.java:116-119` |
| D3 the balance | partly: M1, M2 | `FixBalance.java:179-240`; `PlanFixBalance.java:75-95` |
| D4 report, decision facts, envelope | met; "no transition reads it" by form | `PlanCompletionReportTest:308`; `FixBalanceFacts`; `LandingFixBalance` |
| D5 documents and the package `remediation-units` | met; see minors 8 to 10 | the package is rightly closed, no live link to its file is left |
| D6 the marking act counted | met | `ReportService.java:142`; `ReportServiceTest.java:108` |
| D7 the evidence binding | met | `SecurityCalibration.effectiveEvidenceLevel`; `LoopBackBudget.attachFixCommit` |
| D8 the choice held to the offer | met | `RemediationChoice.validate`; `declaredActionsAreTheClassActions` |

## Parallelization Feedback

- The 100-file limit split the plan in two pull requests; the parts were independent.
- #1280 was put out of the merge queue once by `ArchiveFetcherTest.bodyTimedOutLeavesNothingBehind` on Java 27, a test of another package.

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `PLAN-CL-113` D8 takes the four majors, its D7 the unstable test; `PLAN-CL-110` D3 one clause
- [x] `epic.md`, `closing-register.md`, charters, resume anchor and view

## Follow-Ups

- M1 to M4 and minors 1, 4, 8 and 9: **PLAN-CL-113 D8**. `ArchiveFetcher`: **PLAN-CL-113 D7**. Minor 9 also **PLAN-CL-110 D3 (c)**.
- Minor 10: plan-marshall-documentation, with the next pull request there.
- Nothing of the fix balance is called by production code yet. The assembly can wire the filing route and the envelope after PLAN-CL-113.

## Three-Layer Analysis

- **Dispatch:** three read-only sub-agents: D1, D2 and D6; D3 and D4; D5, D7 and D8. The orchestrator re-read the code of all four majors. Nothing was reproduced by a run.
- **Verdict:** layer 1: Fix Size names one merge base for two sizes, which is right only for a linear history. Layer 2: nothing is missing beyond the majors. Layer 3: no blocker, four majors.
- **Not read:** the assembly (when the capture runs, whether `origin/<base>` is refreshed before it, whether every finding gets a head), the review threads.

## Majors

- **M1. `size_before_fix` is measured from the wrong merge base once the base was merged into the branch after the first fix** (`FixBalance.java:188-204`). It compares the merge base of the landed head with the parent of the first fix. After "Update branch" that merge base is newer than the fix, so the lines of the base count as the plan's. The figure is wrong and looks measured. Foreign commits are kept by specification, and a base absorbed through a merge commit is never rebased (Phase Workflows 04:168, 06:145).
- **M2. A plan whose commits are not its own reads as `+0 -0`** (`PlanFixBalance.java:87`, `FixBalance.java:264-266`). A ledger without a `commit` row counts as a plan that changed nothing, so a base that holds the head is accepted. An `adopt` plan holds the author's commits and a `land` plan the captured snapshot. When the capture reads a base that has the merge already, both sizes are `0` instead of `unknown`. The logic is sure (~80 %); whether the assembly refreshes the base first is not known.
- **M3. The lines of an earlier commit of a round read as "no fix"** (`FixCommits.java:58-59`, `FixAttribution.java:119-125`). Only the latest row of a class and round is compared. When a round has two commits (an attempt that stopped, then its repetition), or when a finding was raised at a head before a rebase, the fix that wrote the line is not asked, and the answer is `NotIntroduced`, not `Unread`. ADR core-store/162 names the first case and accepts it, but the balance then counts too few introduced findings without saying so.
- **M4. A finding without a `raised_at_head` is answered as "no fix"** (`FixAttribution.java:112-113`). The member is optional for `analysis` and `pr_comment`. A Sonar issue or a review comment on a line of a fix is filed without an attribution, and nobody is told. The specification exempts only a finding without a location.

## Minors

1. `FixBalance.java:192, 285`: `binary_files` is empty when the diffs could not be read, which the envelope states as none. PLAN-CL-113 D8.
2. `FixBalanceFactsTest:153, 168`: the guard scans `pm-workflow` alone and allows `RemediationOffer`, which decides.
3. `LoopBackBudget.java:205, 317`: the short overloads record "carried no finding" where the caller left the ids out. No production caller.
4. `RemediationCommit.java:196`: a remediation commit handed in without class and round is written as an ordinary change, without a log line. PLAN-CL-113 D8 names it in the owed row.
5. `RemediationCommit.java:207`: the answer of `stageFixes` is dropped; an absent references record leaves no trace.
6. `LandingFixBalance.java:167` accepts two rows of one class and round; `FixBalance.between` sums with a plain `int`; a torn last ledger line is not seen at filing.
7. Tests that miss a case: the hunk boundaries of `FixDiffReader.Hunk`, a direct `journal.markRead` in `ReportService`, the attach of a commit on a step-out.
8. `owed-outside.adoc:56`: `commit-fix` attaches only on `done`, although a push that fails leaves the commit on the branch; and no function is named for a `fix` that runs in the caller. PLAN-CL-113 D8.
9. No row says that class and round go with the remediation envelope to its commit. PLAN-CL-113 D8 and PLAN-CL-110 D3.
10. `action_not_offered` is missing in the closed table of refusal reasons in plan-marshall-documentation (`mcp-tools/04-errors-and-testing.adoc:133`), which has `link_not_available` for a near case.
11. `RemediationOffer.java:277` adds `request_waiver` from the caller's flag alone, also for a class that does not admit it. Older than this plan.
12. Store Schemas 03:85 says of `severity` "never changed" and sets it once more in the same sentence.

## Claims of the message found wrong

- "D1 to D3 done": not for M1 to M4 above.
- "A figure that could not be read is `unknown`": not for M2, and not for the attributions of M3 and M4.
