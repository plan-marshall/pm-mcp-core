envelope_version=1
sender_type=plan
sender_id=rb-cl-106-leftovers-of-five-landings
epic=pm-mcp-core-closure
kind=landing
created=2026-12-26T01:16:24Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-106-leftovers-of-five-landings
epic=pm-mcp-core-closure
pr=#1257
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2326
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=13
review_body_findings_handled=13
sonar_open_new_issues=0
```

# Landing: PLAN-CL-106, leftovers of five landings

## Standing rules

Revision s6 (2026-12-22). Rules: R02 R05 R06 R07 R08 R10 R11 R12 R13 R14 R15 R19 R20 R24.

The executor was 0.1.2311 and the lane 0.1.2316 at the start, and 0.1.2326 and 0.1.2327 at the end; the runbook allows both distances.

## Deliverables

Two pull requests, because one would have changed 104 files.

- **#1242**, merged as `38ecee15e`: D1 (infeasible tasks), D2 (a leftover with a locked index), D3 (grants end with the enrolment), D4 (modules behind linked folders).
- **#1257**, merged as `9d1ac7aa3`: D5 (completion report and landing envelope), D6 (knowledge search), D7 (reconciliation of an epic), D8 (prerequisite follow-up, the epic told).

Every "Done when" is met. The bodies of the two pull requests name the test of each case.

New ADR: `core-store/159`. All other decisions amend existing ADRs.

## Hypotheses

- *The landing message is found by its sender and kind, and `MessageLog` admits an `annotation` on a processed message only*: **confirmed**. `EpicReconciliation.java:709`, `MessageLog.java:187`. So a merge whose landing message is not processed yet stays owed (`mergeFactsOwed`).
- *The head side can tell a linked module without a change of module discovery*: **confirmed**. `LinkedFolders` of `core.discovery` works it out beside the crawl.
- *`EnvelopeReturn` and `ReplanTriggers` can be handed the active deliverables*: **confirmed**. They get the ids of the settled tasks (`EnvelopeReturn.java:168`, `ReplanTriggers.java:123`), computed by `InfeasibleAnswers.settled`.
- **A premise that was false**: D5 (d) says the place of own calls and the change map in the landing record is named by no specification. Two sentences named it (Phase Workflows 03 § Own Calls, 05 § Change Map item 5). They were corrected, and the members were not built, as the spec orders.

## Findings

- `sonar_open_issues`: 0 at the final head of each pull request, quality gate OK.
- Review by an own agent before the pull requests: D1 to D5 gave 1 major, 4 minor and 3 nits; D6 to D8 gave 3 major, 6 minor and 4 nits. All were fixed but one, which is kept by decision (below).
- CodeRabbit on #1242: 8 threads and 9 findings in the review body. `review-gate` counted 2 of the 9. All 8 threads were valid and fixed. One thread's fix was incomplete, and the reviewer's answer to it found that.
- CodeRabbit on #1257: 4 threads and 4 findings in the review body, all valid, all fixed in `1f9851459`. `review-gate` parsed all four. Three were real gaps of D7 and D8: an inbox that cannot be read ended the whole pass, a repeated staging could close a cycle of prerequisites, and a stop between the row of a prerequisite follow-up and its edge left that follow-up blocked until the staging was repeated. The pass now completes the edge.
- Sourcery refused both pull requests for their size (more than 2,500 changed lines). It is optional.
- An unchanged linked bundle folder made every change map `partial` at the base. Fixed with D4.
- A leftover worktree whose only change was an edit hidden by `assume-unchanged` was deleted with the edit. Fixed with D2.

## Decisions taken without asking

- `WorkflowStatus.answeredInfeasibleTasks()` was replaced by `infeasibleAnswers()`. New refusal `RevisionGuards.waitsForUnanswered`: a re-entry at the outline is refused while a pending task waits for an infeasible task nobody answered.
- A successor carries the criteria of the task it replaces when its deliverable declares none.
- **Effect on existing machines:** a project enrolled before this change has no enrolment instant, so its project grants count no more until it is enrolled again.
- An enrolment beside a workspace journal that cannot be rolled forward is written and logged (`PM_RUNTIME-175`). It records no instant, so no project grant counts until the next enrolment.
- An unenrolment that cannot be recorded in a readable identity ends before anything is removed.
- `GrantLog.forStart` and `ProjectStore.writeUnenrolledAt` changed their signatures. `ProjectStore` joined `PrimitiveGrantIndependenceArchTest` as a reader.
- Two CodeRabbit findings about an older binary reading the new members `enrolled_at` and `replaces` got no change: pre-1.0, no compatibility shims, format version 1 by the spec.
- The pulled-in successor of a knowledge hit is matched by text, module and kind, which a test of PLAN-CL-103 pins.
- A staged row whose plan already exists is left to the startup recovery.
- The reconciliation pass completes the edge to a prerequisite follow-up for a started source only (`Result.edgesCompleted`): a re-cut changes the prerequisites of a staged row and may have taken the edge away.
- `EpicQueueStore.list()` names a directory or a symbolic link under a row's name as unreadable. It left them out before.
- `b9eca8b6a` of #1241 was cherry-picked into #1242, because a new `git-core` SNAPSHOT had broken one test on every branch.
- **Commits no reviewer saw as a whole:** on #1242 everything after `fa6e0f18f`: `b7118f3ec`, `b0ed6e736`, `09a60f3dc`, `e40ae6a0b`, `97bc6fc08`, `92b4db817`, `5cbcef36d` and the merges of `main`. CodeRabbit confirmed three of the fixes in its threads (the leftover's content, `unstage`, the enrolment beside a journal). On #1257: `1f9851459`, which fixes all eight findings, and `c0b4b02ac`, the merge of `main`. CodeRabbit confirmed the fix of one thread; the others are resolved without a word from it.

## Questions asked

One: how to go on with the required review of #1257 after CodeRabbit had refused it four times for the limit of the account. It was not answered. The next request, at 23:00 UTC, was accepted, so the pull request merged with its review.

## Residue

For a follow-up:

- **`store.json` is not covered by the digest sidecar.** It now holds `enrolled_at`, the cut-off of the project grants. An edit by hand, or an old copy put back, brings ended grants back without a mismatch, while the same edit of `grants.jsonl` is noticed. Covering it changes the closed list in Store Schemas 13. ADR `core-store/159` names the limit.
- **The release of a project ends no grant.** `PLAN-CL-13` owes the handler, which must call `ProjectStore.startEnrolment` with the release instant.
- **`parallelization_scope` 1 and a prerequisite follow-up:** the waiting source holds the only slot, so the follow-up it waits for is not admitted (`scope`). The spec exempts the overlap only.
- A whole marketplace behind a link that the head no longer holds names no bundle in the change map.
- A lost record of a pause, a start or a change of settings is not made up, as the spec orders.
- An index lock taken after the listing on a leftover that git removes at once is not seen. Only a second run of the same landing takes one.

Register rows of other plans that this one changed: PLAN-CL-77 (D1), "callers read the repeat of a landing" (D2), PLAN-CL-69 access grants (D3), PLAN-CL-50 (D5), PLAN-CL-103 (D6), PLAN-CL-12 (D7, D8).

What the runbook missed is told to the user at the end of the run:

- The findings of a CodeRabbit review body lie in five sections. This run first counted three findings of nine, and `review-gate` counted two.
- The account's review limit is shared by all sessions, so the wait a refusal names can be used up by another session before it ends.
