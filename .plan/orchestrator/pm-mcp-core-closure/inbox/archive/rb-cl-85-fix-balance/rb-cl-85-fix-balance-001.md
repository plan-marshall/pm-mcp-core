envelope_version=1
sender_type=plan
sender_id=rb-cl-85-fix-balance
epic=pm-mcp-core-closure
kind=landing
created=2026-12-26T20:16:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-85-fix-balance
epic=pm-mcp-core-closure
pr=#1280
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2339
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=21
review_body_findings_handled=21
sonar_open_new_issues=0
```

## Standing rules

Revision s6 (2026-12-22), read completely. Rules of the spec: R02 R05 R06 R07 R08 R10 R11 R12 R13 R14 R15 R18 R19 R20 R24. No rule bent. No attribution line in commits or bodies, because the session forbids them.

## Deliverables

Two pull requests, because the whole plan would pass the reviewer's limit of 100 files:

- #1273 (merge commit f03c7781f): D1, D2, D3, D4, D6 with their documents.
- #1280 (merge commit 6bb81fd8a): D7, D8 with their documents.

- D1 done: the `commit` row of a remediation fix has the origin `remediation_fix`, class and round; an unplanned change of a fix names them.
- D2 done: `introduced_by` is written at filing through the port `FixDiffReader`.
- D3 done: `FixBalance`, derived on read; no store holds a figure.
- D4 done: completion report, decision facts and landing envelope show the balance.
- D5 done: specification, watch, traceability, guides, owed rows; the work package `remediation-units` is closed.
- D6 done: the tests count the marking act through the port `ReportMarking`.
- D7 done: a round record names the test of each finding and takes its commit once; the calibration binds on that one record.
- D8 done: a choice is held to the offer, a comparison that was not made is no change, a unit declares only what its class admits.

Met by form, not by a run:
- D4 "no transition reads it": no transition has a parameter for the balance; a test holds the closed list of its readers.
- D7 "attached after `commit-fix`": shown through the functions. The state of an in-branch fix is run by the assembly, which owes the call of `attachFixCommit`.
- The port is tested with EasyMock only. The hunks of a real fix are owed to the assembly's adapter (PM-WATCH-PHASE-116).

ADRs: core-store/162 and /163, core-findings/012 and /013, workflow-engine/040 and /041, workflow-report/002, workflow-verify/054 and /055. Amended: workflow-verify/053, core-store/140.

## Hypotheses

- Round number = the class's `fix_used` at the charge: confirmed (`LoopBackBudget.chargeFix`, `fixUsed + 1`, never reset).
- The decide and choose facts are a typed value that can be extended: refuted, as the cleanup of 2026-12-25 said. They are a `Map<String, String>`; the figures are added through `FixBalanceFacts` (workflow-engine/040).
- The verify-first points of D7 and D8 held unchanged at fa63d2208; nothing was dropped.

## Findings

- CodeRabbit, required: three reviews of #1273 (4 threads, 19 body findings) and one of #1280 (no thread, 2 body findings). All are fixed or answered on the pull request, and `review-gate` agrees with the count. Declined: reading older record shapes, and deriving schema enums from the code, where a parity test is the form of every store.
- Sourcery, optional: refused #1273 for its size (4,359 lines, limit 2,500). It refused #1280 because its free monthly allowance is used up.
- sonar_open_issues: 0 at the final head of both; quality gate OK (new coverage 97.3 % and 96.9 %).
- Own reviews by a fresh agent: two before #1273, two before #1280. The most important result: the second calibration must take the finding as submitted, since the filed record no longer names the test.
- The Q-Gate class admits only `fix`, while the land rule binds `retry` at every policy call. A land plan calls no phase with a Q-Gate call, so there is no conflict; the fixtures were changed.
- `GitOperations.DiffHunk` Javadoc says an empty range starts at 0. That holds at the start of a file only. Named in the owed row, not changed here.

## Decisions taken without asking

- One fix commit per class and round; the latest ledger row names it.
- `introduced` counts the recorded attributions. One that could not be read is filed as null and reported to the caller; the note beside the counts says so.
- A finding is credited to a round only when no later fix without a readable record may have carried it; otherwise the count is `unknown`.
- `self-review` and `loop-back` have no policy counter, so their cleared count is `unknown`. A `loop_back` a policy charged is a round of that policy's class.
- A commit the head does not hold keeps its row with an unknown size. A base that holds the head gives an unknown size, unless the plan made no commit.
- An unreadable references record no longer stops a task or a fix; it is logged as `PM_WORKFLOW-113`.
- The envelope's shape is closed and older record shapes are refused (before 1.0, no shims).
- Executor 0.1.2326, lane 0.1.2327: within the allowed distance.
- #1280 was opened as a draft, so that the checks and Sonar ran while other sessions used the CodeRabbit slots.
- Commits no reviewer saw: 805c63a9a of #1280, which rewords two Javadoc lines and two documents. The review of #1273 covers its final head.

## Questions asked

None.

## Residue

For a follow-up:
- After an unreadable references record nothing replays the derivation of the unplanned changes. The ledger rows hold the paths.
- `FixCommit.state` is not shown to a reader of the balance.
- Duplicate round rows in an envelope are accepted.
- Unstable test, not of this plan: `ArchiveFetcherTest.bodyTimedOutLeavesNothingBehind` (`pm-runtime`) expected `TIMED_OUT` and got `UNREACHABLE` once, on Java 27, in the merge queue (run 51997505876). It dropped #1280 from the queue; the second attempt passed. `ArchiveFetcher.copyAndHash` counts an `IOException` as a timeout only when its own watchdog has fired, and the caller only when the bound has already passed, so an exception just before the bound reads as unreachable. Which side closed the stream was not proven.
- Owed to `plan-marshall-mcp`, all in `doc/plans/owed-outside.adoc`: the adapter of `FixDiffReader`, the filing route with both calibrations, the composer of the envelope, the row of a replayed fix, the charge of the budgets, the call of `attachFixCommit` in `commit-fix`.

About the runbook:
- A draft pull request runs the checks and Sonar without using a CodeRabbit slot.
- With several sessions the CodeRabbit limit is a queue: four sessions agreed an order by message, and no trigger was refused after that.
- A build job waited up to 15 minutes in the queue behind other sessions. A mutation run whose job still waited tested the restored sources and proved nothing; it was made again. The runbook says this already.
- `resolve` counted plugin 0.1.2326 at the start and 0.1.2339 at the end: the plugin was updated during the run.
