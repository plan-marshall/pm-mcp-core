envelope_version=1
sender_type=plan
sender_id=rb-cl-105-landing-answer-and-grant-leftovers
epic=pm-mcp-core-closure
kind=landing
created=2026-12-24T01:54:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-105-landing-answer-and-grant-leftovers
epic=pm-mcp-core-closure
pr=#1212
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=5
review_body_findings_handled=5
sonar_open_new_issues=0
```

# Landing PLAN-CL-105 landing, answer and grant leftovers

Pull request #1212, merged through the merge queue as `23abd8098`. Worktree removed, branch pruned locally and on the
remote, `main` pulled.

## Standing rules

Revision s6 (2026-12-22), read completely before the spec. Rules of this plan: R02, R05, R06, R07, R08, R10, R11, R12,
R13, R14, R15, R19, R20, R24. Executor 0.1.2311, lane 0.1.2316 (`executor-skew: skew`, last number only, distance 5:
continued as the owner's decision of 2026-12-22 allows).

## Deliverables

All four in pull request #1212, one commit per concern, then the review commits.

1. A short landing is prepared again after a stop at any moment (`df792b818`). A leftover locked `initializing` is
   walked around (directories `<name>`, `-2` to `-4`) and named (`leftover_initializing: <path>`); a clean one is
   released and removed; the reset of a leftover covers the index (`GitOperations.unstage`); a person's edit and a
   lock with another reason still refuse and are unchanged.
2. A removal lands what is there and a repeat says so (`80e2af4bb`): a document not on the base is left out of the
   commit and named in `kept` while the primary checkout holds it; the repeat of a finished landing answers
   `nothing_to_land` (worktree landings) or `left` (`landing.files`), checked before the expected version; a third
   content is still `unit_changed`.
3. An answer handed to the next task is kept until that task has received it (`70bf23ca3`): the offer binds the
   `DeliveredAnswerRecord` to the task (`bound_to`, optional, format version 1), the acknowledging transaction deletes
   it; `carriedAnswers` and `handedOn` are gone. ADR workflow-task/010 and core-queue/014 amended, Model Work 06 says
   when the answer is dropped.
4. A grant to an ended, archived plan answers `plan_ended` and writes nothing (`45509a069`,
   `pm-core/.../store/GrantAct.java:211-217`); Credentials 01 § Cross-Repository Reads corrected.

Every "Done when" has an asserting test; each case failed at the merge base `49148e3ec` except the controls. The
failing runs were made with the contract additions the tests need to compile and without the fix. Builds at the head
`e951c81e5`: `verify -Ppre-commit` green and rewrote nothing, integration tests of `pm-core` (21) and `pm-runtime`
(61) green; `verify -Pcoverage` green at `8173220c7`, the head before a one-sentence Javadoc commit.

## Hypotheses

1. A stop during `worktreeAdd` can be provoked in a test through the library's own files: confirmed. The library
   (`LinkedWorktrees.create` of `de.cuioss:git-core`) claims the target, writes the lock `initializing`, checks out and
   releases the lock; the tests write those files (`ShortLandingGitPrimitiveRecoveryTest.StoppedLanding`).
2. The prepare can tell the library's `initializing` lock from a person's: confirmed, without a library change. The
   reason is the text of git's `locked` file, read by `JGitOperations.lockReason`
   (`pm-providers/pm-provider-git/.../JGitOperations.java:217`) into `GitOperations.Worktree.lockReason`.

## Findings

- `sonar_open_issues`: 0 at the head `e951c81e5`, quality gate OK, 93.3 % coverage of new code. The first analysis
  listed two `java:S1192` (a repeated literal), fixed in `dd94d2c88`.
- Review: one fresh reviewer agent before the pull request (no major, minors fixed in `a59cfcf68`). CodeRabbit
  reviewed `8ff780e17`: 8 inline threads, all answered and resolved, and 5 findings in the review body (my count; the
  gate's parser reports 0). Two of the five are also inline, three are body-only and answered in a comment.
- MAJOR, open, for the orchestrator (leftover of PLAN-CL-69, not of this plan): a project's grant does not end with the
  unenrolment in the code. `AccessGrantCheck.grants` reads the workspace's grant lines with no cutoff
  (`pm-runtime/.../workspace/AccessGrantCheck.java:219`), unlike a plan's lines; the reviewer reports that
  `Enrolments.unenrol` keeps the grant log and `enrol` clears the marker (I did not read `Enrolments`). Credentials 01
  and Store Schemas 15 say the grant ends at the unenrolment. The spec puts the wiring of the grant check and the
  project release out of scope, so nothing was changed; CodeRabbit did not mark this finding as addressed.
- Found by the review and fixed here (`dd94d2c88`), each with a test:
  - a person's staged edit whose file is back at the head was dropped by the new index reset. `unstage` now refuses
    staged content the index alone holds (`WORKTREE_DIRTY`), and the reset puts the index back before the files;
  - the repeat of a held offer could bind a newly waiting answer, which the acknowledgement of the first answer then
    deleted unseen. A repeat now carries only the answers already bound;
  - a received answer whose record deletion failed could be delivered again after a new attempt replaced the
    acknowledged one. A wait that has to delete such a record gives that task no new attempt (`no_task`);
  - the retention sweep could remove the closed task an undelivered answer is read through.
    `StoreResidueSweep.queueCandidate` keeps it while the record is there (`pm-runtime/.../StoreResidueSweep.java:640`).
    The window existed before this plan (fallback to offer) and was made longer by it.
- At the merge base the sequence "failed write of the offer, restart, offer" alone still delivered the answer; what
  failed there is the next wait in the same process. The test asserts both.

## Decisions taken without asking

- "Nothing in it but the base" is a clean status of the leftover worktree. A locked leftover that is not clean stays
  and is walked around; the landing has four directories.
- An unregistered directory that holds only the empty `.git` claim of an addition is removed and reused.
- Contract additions of `GitOperations`: `Worktree.lockReason`, `releaseInitializingLock`, `unstage` with
  `UnstageInput`; `unstage` refuses index-only content.
- `bound_to` as an optional member of the record; the lock `answerLock` removed with the two maps.
- A wait answers `no_task` once where it has to delete the record of a received answer of the selected task.
- Outside the declared surface: new test classes `JGitOperationsLeftoverTest` and `TaskProtocolBoundAnswerTest`; edits
  of `GitOperationsRecordsTest`, `TaskProtocolResumeGateTest`, `TaskProtocolFallbackAnswerTest` (two older tests
  asserted the deletion at the offer and now assert the binding and the deletion at the acknowledgement); ADR
  core-store/156, workflow-task/009, provider-git-primitive/018 and 019; and one production change in `pm-runtime`
  (`StoreResidueSweep`, with its test and `runtime-start.adoc`), which the spec's surface does not name.
- A row in `doc/plans/owed-outside.adoc` for the callers of a short landing (what a repeat answers, where
  `leftover_initializing` is named, look before removing).
- The commits carry no `Co-Authored-By` trailer: the session's instruction forbids attribution lines and overrides
  `CLAUDE.md` there.
- `main` was merged twice into the branch (#1206/#1210/#1211, then #1207).
- Commits no reviewer saw as a whole: `dd94d2c88`, `a6339b9c5` (merge of `main`), `8173220c7` (gate rewrite),
  `e951c81e5` (Javadoc). CodeRabbit is `review_complete_after_handling`; in its thread replies it read parts of
  `dd94d2c88`.
- Two body-only review findings not changed, with the reason in the comment: `unstage` already catches
  `JGitInternalException`; an index write that did not persist leaves the worktree dirty, which the non-forced removal
  refuses.

## Questions asked

None.

## Residue

- The grant finding above (project grant across a re-enrolment).
- A checkout that stopped half way stays locked and untouched until a person removes it; when four such directories
  exist the prepare is refused `worktree_failed` and names them.
- `leftover_initializing` names an absolute path.
- The release of the addition's lock re-reads the lock before deleting it, but git's lock names no owner: the two
  steps are not atomic, and a running addition of the same worktree must be excluded by the caller.
- A build before this change refuses a bound record as one with an unknown member (format version stays 1).
- Delivery is at least once: an acknowledgement whose response the worker never read leaves a worker that
  acknowledged and holds no answer. A binding whose write failed after the offer was written leaves an offer without
  the answer; the answer goes with the next new offer of the slot.
- Branches of `JGitOperations` no test reaches are listed in the pull request body.
- This runbook: the first review of the pull request cost a second full round of the gate (about 13 minutes per
  `verify -Ppre-commit`, plus coverage and two integration runs), because four of its findings needed code.
