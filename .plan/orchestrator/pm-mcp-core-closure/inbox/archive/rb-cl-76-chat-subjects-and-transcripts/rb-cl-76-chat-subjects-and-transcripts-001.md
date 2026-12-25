envelope_version=1
sender_type=plan
sender_id=rb-cl-76-chat-subjects-and-transcripts
epic=pm-mcp-core-closure
kind=landing
created=2026-12-25T12:45:34Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-76-chat-subjects-and-transcripts
epic=pm-mcp-core-closure
pr=#1224
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=19
review_body_findings_handled=19
sonar_open_new_issues=0
```

# PLAN-CL-76: chat subjects and transcripts

Merged through the merge queue as `752fcac1e` (PR #1224, head `218ffe59a`).

## Standing rules

Revision s6 (2026-12-22): R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.

R10: the failing runs of the first implementation are test-compile failures with the main sources at the merge base
`459a49685` (jobs `40484b7d…` pm-core, `46aab45f…` pm-workflow, `5a0f0d51…` pm-runtime), because the tests name types the
base does not have. The fixes of review findings were each seen failing by assertion (jobs `b3edaf88…`, `19f9865a…`,
`37c56491…`).

## Deliverables

All in PR #1224. Met as written: 1, 2, 3, 5, 7. Not met as written; the operator was asked before the merge and answered
"merge as it is":

- **4, chat while starting.** The end-first step is built (`core.spi.EntryChatEndPort`, `EntryChatEnd`) and tested. It
  is called at `start.create` (`CreateScopeSequence`) and at the abandonment (`EntryAbandonment`). Nothing calls it at
  `start-epic.create`, because no creation sequence of an epic exists here, nor at the release of a project, whose caller is
  PLAN-CL-13's and had not landed.
- **6, the hosted-chat rule.** `HostedChats` is removed, because the engine has no instance model of a chat; the rule is
  the chat record store's. A second open answers the chat that is already open and does not refuse.
- **8 (f).** `ChatWorkerBinding` refuses the turn and primes nothing, but the reason (`Turn.disabledReason`) comes from
  its caller, which is `plan-marshall-mcp`.

## Hypotheses

- "The epic staging checks are built, this plan calls them": confirmed, `DecompositionChecks.recutFindings`.
- `PendingEntryCreation` copies the chat directory at creation: confirmed (`copyChat`). `PendingEntryStore.remove`
  deletes the entry's stores, `discard` the directory with `chat/` after the commit.
- False premises, corrected in the work: `CreateScopeSequence` serves `start.create` only and has no production caller;
  `StartGate` has no outcome `epic_row`; no production code created a pending entry.
- `RoleValidation` does not bound the harness tools of a `read_only` role (8 (g)): said in the guide, registered.

## Findings

- `sonar_open_issues`: 0 at the final head, quality gate OK, new coverage 93.8 %. Six findings on the way (S1068, S1130,
  S1192, S6878, S3776, S5778), all fixed, none dismissed.
- Coverage of the changed main lines: 602 of 616 (97.7 %).
- CodeRabbit reviewed three heads (`966aa3977`, `6cd4b5337`, `0823aca55`): 16 inline threads, all answered and resolved.
  Its review bodies held 19 findings by my own count (11, 5, 3; some repeat); `review-gate` counts 0. Each is answered in
  a comment. Sourcery (optional) refused the size.
- Not changed, with the reason in the comments: the rows of one epic change are written one after the other (raised twice);
  the reading-tool list is copied in `RoleValidation` and held by a drift test.
- Outside this plan: State Catalogue § Routing says a harness without `resource_tools` offers no chat, and
  `ChatRouting` does not check it. The specification says an abandoned entry's transcript is deleted in the transaction,
  while `chat/` goes with `discard` after it. The static lock map of the chat record store is never emptied. The
  reading-tool list is one union over all harnesses.

## Decisions taken without asking

- Commits no reviewer saw: `bdb80d1d1` (fixes of the third review) and `218ffe59a` (one reindented test line). CodeRabbit
  was at its limit; `review_complete_after_handling` is set.
- The ordinal bound of a queue row is 69: `PLAN-` and the longest plan id. `EpicEndedPlanReaction.ORDINAL_TOO_LONG` stays.
- A derived lesson passes the screener like an external source before a chat is offered.
- `DecisionChat` lies in `workflow.decision`. `EndedWorkChat.PROPOSALS` is read by tests only.
- A repeated apply of one accepted follow-up answers the start it opened, while that start is pending.
- `DecisionChat.answered` closes the record alone; the caller stops a running reply first (registered).
- The work package `start-from-clients` stays open for the epic's creation sequence.
- ADR `runtime-worker/042` became `043`, because another 042 landed meanwhile.
- CI run 51765926345 was cancelled at 41 minutes and run again once; the time was lost while Maven resolved dependencies.
- Executor skew: executor 0.1.2311, lane 0.1.2316 at the start and 0.1.2317 at the end; continued under the rule of
  2026-12-22.
- Commits from 2026-12-25 on carry no attribution trailer (instruction of the session), the earlier ones do.

## Questions asked

One, before the merge: whether to merge with deliverables 4, 6 and 8 (f) as above. Answer: merge as it is.

## Residue

- Callers of the end-first step: PLAN-CL-13 (release), the epic's creation sequence (`start-from-clients`), and the
  assembly for the port's binding, `chat.apply`, `disabledReason` and the answer path (`doc/plans/owed-outside.adoc`).
- A journaled write of several queue rows, for the re-cut and for a chat's change of an epic.
- The four findings outside this plan, above.
