envelope_version=1
sender_type=plan
sender_id=rb-cl-114-leftovers-of-the-chat-narrative-landing
epic=pm-mcp-core-closure
kind=landing
created=2026-12-27T20:47:30Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-114-leftovers-of-the-chat-narrative-landing
epic=pm-mcp-core-closure
pr=#1301
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
```

# Landing of PLAN-CL-114 — leftovers of the chat narrative landing

Pull request #1301, merged through the merge queue as `6d9143beb` on 2026-12-27. Worktree removed, branches pruned,
main checkout on `main`.

## Standing rules

Revision s6 (2026-12-22). Rules of the spec: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24.

## Deliverables

All four in #1301, one commit each, tests first.

1. The window of a revision stays closed once the plan has left it (`95578bd41`): status member `post_run_only`,
   `RevisionWindow.left/contains/passed`, ADR `pm-core/doc/adr/core-store/175`, schema pin by `Pin.changed`.
2. A held task is withdrawn after the plan's commit (`f4d2646a1`): `FallbackReason.PLAN_REVISED`,
   `TaskProtocol.withdrawForRevision` and `withdrawRevised`, `PlanChatApply.DecisionWaitPort.withdrawHeldTask` after
   the commit, `PlanChatApply.lastRevision`, ADR `core-queue/016`, log record `PM_WORKFLOW-5`.
3. The history of a plan tells the lines the chat told (`77fa9fda6`): `NarrativeLines.paused/triggered/rows`,
   `SubjectHistory`, `SinceLastTurn`, ADR `workflow-chat/012`.
4. The masking hides values and never lines (`48865d597`): `SecretRedactor.appendMasked` keeps line ends,
   `JobLog.readRawLines`, `WorkerActivityPump` reads raw lines, `ReplyFeed`.

Fix commits behind them: `15fa03b24` (self-review), `8c3df1d3a` and `5ff1e98d6` (first review and Sonar),
`d7d3cdc67`, `103840439`, `b978a0cdf` (second review). `main` was merged three times (`34d4cbaa4`, `c51805692`,
`487643c67`).

Held clauses, reported as held with their test: `SubjectHistoryTest.lineBetweenAReplysStartAndItsFact`,
`ChatReplyMaskingTest.aPieceWithAQuotedCredentialIsMasked`, the recovery nest of `LessonClaimEndTest`, and the
controls.

## Hypotheses

- H1 refuted: the status held no lasting fact of a left run; the member `post_run_only` was added (ADR core-store/175).
- H2 confirmed: `ReplanRecord.recordedAt` and the attempt's `offeredAt` decide what the recovery withdraws.
- H3 confirmed for the mapped harnesses.

## Findings

- `sonar_open_issues`: 0 open (issues and hotspots), quality gate OK at the merged head. The first analysis listed
  seven findings, one a blocker (`java:S6418` on a constant named `AUTH_SCHEME`); all fixed in `8c3df1d3a`, none
  dismissed.
- The catalogue line `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc:101` contradicts
  verifier Rule 9, which refuses `completes` into `finalize.hand-back`. So `work_performed: false` cannot be reached
  in a verified unit; the not-written case is tested on `RevisionWindow.passed`. The catalogue line is left as it is.
- CodeRabbit, second review: the restart sweep returns a held task to `queued`, where the recovery skips it. A fix
  inside the recovery was written (`d7d3cdc67`) and taken back (`103840439`): `acknowledgeAnswer` keeps the
  continuation, so behind the sweep a holder and a task that took its answer have the same record, and the recovery
  would have closed a working task. The order (recovery before the sweep and before any wait, sweep only after a
  complete recovery) is now required of the adapter in `doc/plans/owed-outside.adoc`.
- CI run 52134767255 failed once on HTTP 429 from Maven Central; one rerun was green.
- Sourcery did not review: its monthly allowance was used up.

## Decisions taken without asking

- The member `post_run_only` with ADR 175 and `Pin.changed`, after H1 was refuted.
- Deliverables 3 and 4 were written by sub-agents and cherry-picked.
- The recovery asks for the offer time of the envelope, not the time of the question.
- `row_failed` carries the instant of the outcome it waits for.
- `toBuilder` on two records; masking of the model id, the tool name and the path.
- `NarrativeLines.triggered(before, after)` over two statuses.
- Mask before cut in `ActivityEventMapper`; the key-block carry lasts one read of the log.
- `CompositionEvent.postRunOnly()` as the one classification.
- Declined: deriving the ordered member list and the fallback list from the schema (guarded by
  `WorkflowStatusSchemaParityTest`); the reviewer accepted both.
- `TaskProtocol.withdrawRevised` returns `RevisionRecovery(withdrawn, unreadable)` instead of a list.
- The recovery does not withdraw a swept holder; the order is the adapter's (see Findings).
- A second CodeRabbit review of `c1cd1d1cc` was requested without being required; it cost about an hour of rate limit
  and found the points above.
- Commits no full review saw: `d7d3cdc67`, `103840439`, `b978a0cdf` and the merges `c51805692`, `487643c67`.
  CodeRabbit inspected `103840439` and `b978a0cdf` in its thread answers; an internal reviewer read `d7d3cdc67`.
- Executor 0.1.2350, lane 0.1.2351: a distance of one, continued.
- One CI rerun for the HTTP 429.

## Questions asked

None.

## Residue

- A key block is followed within one read of the worker's log; a block whose lines fall into two reads is not masked
  as a block.
- An offer and a revision with the same instant: the predicate is strict, so such an older offer is not withdrawn.
  The clock and precision of both instants are the adapter's.
- Owed outside this repository (`doc/plans/owed-outside.adoc`): the recovery before `restartSweep` and before a wait,
  the sweep only after a complete recovery, the serialization per plan against answer delivery and acknowledgement,
  and no answer for a task the recovery left. None of it is verified here.
- The catalogue line 18:101 against Rule 9 (see Findings).
- Test helpers that return builders; the schema-derived lists.
- Runbook: sub-agent worktrees below `.claude/worktrees` broke the `resolve` of another session until they were
  removed.
