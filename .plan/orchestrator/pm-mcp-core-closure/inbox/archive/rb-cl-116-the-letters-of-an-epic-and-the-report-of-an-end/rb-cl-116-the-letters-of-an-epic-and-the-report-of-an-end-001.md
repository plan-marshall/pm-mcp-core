envelope_version=1
sender_type=plan
sender_id=rb-cl-116-the-letters-of-an-epic-and-the-report-of-an-end
epic=pm-mcp-core-closure
kind=landing
created=2026-12-28T03:19:01Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-116-the-letters-of-an-epic-and-the-report-of-an-end
epic=pm-mcp-core-closure
pr=#1317
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=4
review_body_findings_handled=4
sonar_open_new_issues=0
```

# Landing of PLAN-CL-116: the letters of an epic and the report of an end

Merged through the merge queue as 270c87e40 (pull request #1317, https://github.com/plan-marshall/pm-mcp-core/pull/1317),
2026-12-28. Worktree removed, branch pruned locally and at the remote, main checkout on `main` at the merge commit.
Executor 0.1.2350, lane 0.1.2355 (skew in the last number only, 5; continued as the owner decided on 2026-12-22).
`spec_source: ledger_worktree`, the copy of the main checkout was identical.

## Standing rules

Revision s6 (2026-12-22). Rules of the spec: R02 R05 R06 R07 R08 R10 R11 R12 R13 R14 R15 R18 R19 R20 R24.
R18: `sonar_open_issues=0` at the final head d94db6089 (issues and hotspots, count confirmed), quality gate OK,
coverage on new code 93.2 %, duplication 0.0 %.

## Deliverables

One pull request, #1317, one commit per deliverable. Each "Done when" case was seen to fail with the behaviour of the
merge base in the sources, unless it is named as held.

1. The creation of an epic keeps its letters from the check to the ledger (e7380e012). `EpicIdentityActs.writeAtCreation`
   takes the ledger step and runs it under the workspace lock, behind the check and before `identity.json`. Two failures
   at base semantics. ADR workflow-epic/013.
2. An end is reported once, also after its report was cleaned up (c6089a300). New `EndReportProof`; `CleanupCheck` leaves
   a read `epic.ended`/`plan.ended` out while its store stands; `CleanupEngine` skips it `no_longer_due`. Four failures at
   base semantics. Held at the merge base: the integrity abort repeated after a cleanup reports nothing
   (`EpicCancelTest`, named "held" in its display name). ADR runtime-start/033.
3. Five statements and one constructor (fa1597cff). All five statements were still false at the head of `main` and are
   corrected; the three-argument constructor of `StartSources.Repository` is gone (15 call sites).
4. The counter of the re-offers has its cap (9a3261868). `WaitRequest.RE_OFFER_BUDGET = 3`, held against Timeouts 04 by a
   test; one reason for the votes in Job Runtime 01. Three failures at base semantics.
5. No task goes on in an envelope a revision made stale (45cb00390). Six failures at base semantics. ADR
   workflow-chat/005 and core-queue/016 amended.
6. Every way out of a plan's run closes the window of a revision (a2f41a198). Two failures at base semantics. Held at
   the merge base: the accept of a returned plan is refused `lapsed` (`PlanChatApplyTest`, "its return, in the post-run
   band"). ADR workflow-engine/042 and core-store/175 amended; State Catalogue 18 changed.
7. A key block stays masked over two reads, and the number of lines is held (b88866523). Three failures in
   `WorkerActivityPumpTest` and two in `SecretRedactorTest` at base semantics. ADR core-build/009 amended.

Further commits: traceability (7c276846f), the findings of the two reviews of the diff (f5ec78853), the rewrites of the
quality gate (e8773bb1d), three points of the review of the pull request (c1a4ebb88), and two merges of `main`
(edfb3e734 before the first full build; 18404bcd3 as d94db6089, the final head).

Builds: `verify -Ppre-commit,coverage` green at e8773bb1d (31,535 tests; eight files rewritten there: import order and
`throws` clauses of tests), `verify -Pcoverage` on that head, and `verify -Ppre-commit,coverage` green with nothing
rewritten at c1a4ebb88 and at d94db6089. All checks of the pull request green at each pushed head, the integration
tests among them. The runs of the merge commit on `main` are green: Maven Build with the deploy of the `SNAPSHOT`
(52211980195), Integration Tests (52211980268) and Scorecard (52211980189).

## Hypotheses

- Lock order workspace before epic: confirmed by reading (`LockLevel` WORKSPACE before EPIC; `EpicIdentityActs`
  released the workspace lock only after `identity.json`). The code review found no place in this repository that takes
  the workspace lock while it holds an epic lock.
- A report from an epic or a plan names its project (`ReportFrom`): confirmed. A report from the machine or a project
  alone has no store to stand, and is due as before.
- The engine knows the state left and the outcome when it enters a state: confirmed (`WorkflowEngine.Run.leave`), so the
  port could take them (`InstanceComposition.Entry`).
- The verifier is right about `completes` on a transition into `finalize.hand-back` (Rule 9, `WorkflowValidator`), so
  the catalogue was changed and not the verifier.
- The actions behind a commit run in the order of their registration, and only an I/O failure of one is caught
  (`ScopeTransaction`): confirmed by reading and by the tests of deliverable 5.

## Findings

- `sonar_open_issues=0`, quality gate OK (see Standing rules).
- `AuditEvent` has no event for the placing or the removal of a unit, and no route applies either; the guide and
  `UnitPlacement` now say that this audit record is owed.
- `QuestionLog.deliver` has no caller in the main sources of this repository; the caller is a row of
  `owed-outside.adoc`.
- State Catalogue 18 without the two `completes`: in the short landings `default:branch-cleanup` and
  `default:land-files` are then recorded `failed` at the hand-back, while the pull-request form completes `done` behind
  `merge.gate-entry`. The unit text that follows the catalogue is a row of `owed-outside.adoc`.
- A return whose composition is refused is not composed again: the plan stands at `finalize.next-step` without
  `post_run_only` and needs the operator (ADR workflow-engine/042).
- The security review of deliverable 7 corrected an example of ADR core-build/009: `"Bearer "+accessToken` is masked,
  the form with white space around the operator is not. A test pins the three forms.
- An empty store directory, as a deletion leaves it that stopped before its tombstone, counts as standing: its end
  report is kept until the cleanup has finished the deletion (ADR runtime-start/033).

## Decisions taken without asking

- The ledger step of the creation is a `Runnable` handed to `writeAtCreation` (seven parameters).
- "Real lock" in `pm-workflow` is an EasyMock lock manager over `ReentrantLock`s; no new hand-written double.
- A store that cannot be read counts as standing, so its report is kept.
- The re-offer constant lives in `WaitRequest`.
- Renames without a shim (pre-1.0): `DecisionWaitPort.withdrawWaitingTask`, `AskedDecision.waitsForAnswer`, the log
  constant `WAITING_TASK_WITHDRAWN_FOR_REVISION`; `TaskProtocol.withdrawForRevision` returns `RevisionRecovery`.
- The withdrawal is the first action behind the commit. A withdrawal that failed with another failure than an I/O
  failure would skip the report `plan.revised` and the epic's notice; the port logs and does not throw, and ADR
  workflow-chat/005 records the cost. CodeRabbit raised this and accepted the answer.
- `post_run_only` is set at the call state whose callee is entered at `finalize.hand-back`, read behind the
  composition of the entry from the version in force; this covers `plan.return` as well.
- The mark of an open key block belongs to the attempt and is reset in `closeTracked` and `finish`. A `BEGIN` line that
  no `END` follows masks the rest of that attempt. No WARN record was added for an attempt that ends with the block
  open.
- No new ADR for deliverables 5 to 7, only amendments.
- Files outside the declared surface: `UnitPlacement` and `workflow-unit.adoc`, Store Schemas 16,
  `doc/log-messages/pm-workflow.adoc`, `WorkflowLogMessages`, `WaitRequest`, `EnvelopeReturn`, `EndReportProof` (new),
  `ActivityEventMapper` (Javadoc), `InstanceComposition`, `doc/Traceability.adoc`.
- Lines over 120 characters in the changed files were left where no gate asks for the limit; the files held many before.
- Commits no reviewer saw: the merge commit d94db6089. CodeRabbit's one review is of e8773bb1d; it read c1a4ebb88 for
  its answer in a comment, not in a review (`review_complete_after_handling: true`).
- The four findings of the review body were counted by `review-gate` as well (4 of 4, with dispositions).
- No attribution line in any commit or in the body: the session forbids it.

## Questions asked

None.

## Residue

- Independent actions behind a commit: `ScopeTransaction` ends the actions behind one that fails with another failure
  than an I/O failure. Making each independent is a change in `pm-core`, outside this plan.
- Three residues of the key-block mark, named in ADR core-build/009: a `BEGIN` line split over two text events sets no
  mark; a key across the end of an attempt or in lines of no task is readable in the task that follows; the mark lives
  in memory.
- Rows of `owed-outside.adoc` for the assembly: the adapter of `serverEventAt(Entry)` that answers `fallback` for a
  returned adoption, the caller of the recovery `withdrawRevised`, the workspace lock around `changeInSettings`, the
  unit text without the two `completes`.
- Sourcery did not review: its monthly allowance is used up until 2027-01-01 (optional reviewer).
- Runbook: see the final message to the operator.
