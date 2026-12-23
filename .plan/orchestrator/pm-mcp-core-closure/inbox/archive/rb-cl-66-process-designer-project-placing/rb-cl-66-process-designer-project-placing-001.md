envelope_version=1
sender_type=plan
sender_id=rb-cl-66-process-designer-project-placing
epic=pm-mcp-core-closure
kind=landing
created=2026-12-23T19:35:49Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-66-process-designer-project-placing
epic=pm-mcp-core-closure
pr=#1195
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=23
review_body_findings_handled=23
sonar_open_new_issues=0
```

# Landing: PLAN-CL-66 process designer, project placing

## Standing rules

Revision s6 (2026-12-22), read completely before the spec. Rules of the spec: R01, R02, R05, R06, R07, R08, R10, R11,
R12, R14, R15, R19, R20, R22. Executor skew: `executor_version` 0.1.2311, `lane_version` 0.1.2313 (last number only,
distance 2), continued under the owner's decision of 2026-12-22.

## Deliverables

One pull request: plan-marshall/pm-mcp-core #1195, merged through the merge queue. No split: about 65 files.

1. `UnitInForce`: the verdict when a project unit is in force, over facts passed in. Done.
2. `ProjectUnitLanding`: the glue from an accepted project-level decision to one `unit` short landing; it writes no
   file itself. Done.
3. The byte cap in `UnitValidation` (bytes, not characters; `validateWithinTheCap` for `UnitPlacement`). Done.
4. The git half of a short landing (`ShortLandingGitPrimitive`): detached worktree at the fetched base, one worktree
   per landing, explicit unit change, leftover recovery, kept-aware adoption of a remote branch, own refusal causes.
   Done.
5. Wait, hold and running-work view (`ShortLandingWait`, `ShortLandingStates`, `LandingFailureCause`, `Hold`), the
   owed rows and the watch item PM-WATCH-PHASE-136. Done.
6. Removal by digest (`RemovalRequest`, `DocumentsIntake`, `kept` in every outcome). Done.

Documentation (R06): the developer guides of `workflow-unit`, `workflow-land`, `workflow-plan`,
`provider-git-primitive`, `runtime-documents-intake`, `runtime-start`; ADRs `provider-git-primitive/018`, `019`
(`016` renumbered to `017`), `workflow-land/003`, `workflow-unit/019` to `021`; specification part 18 of the state
catalogue; `Traceability.adoc` (PM-WF-16, PM-WF-22); `doc/plans/process-designer.adoc` deleted with its index row.

## Hypotheses

Every verify-first claim of the spec was read at the merge base `f8fabe0de` and confirmed, with `file:line` in the
progress file: D4 S1 to S4, (f), (h), (i); D5 S8 to S11; D6; D3 (`UnitValidation.validate:303-327` had no byte check).
Red runs at the merge base: the recovery test of the git half 9 run, 7 failed, 2 held (`rejectedPushIsNeverLanded`,
`removalLandsOnTheBaseBranch`); the wait test 3 failures; the size cap 4 of 30 failed with the matched control
passing. D1 and D2 are new classes, absent at the base. The `ensure()` guard of `EpicWorktree` held at the base.

Premises corrected: the package file `doc/plans/process-designer.adoc` held 2 tasks, not T1 to T7; the count of the
implementation watch (122) did not match the anchors of the file (114) before this plan, which added one to each;
`readFile` of the Git library answers `PATH_NOT_FOUND` for a missing path, while its contract documents `NOT_FOUND`
(the primitive accepts both, `NOT_FOUND` only for a commit that resolves).

## Findings

- `sonar_open_issues`: 0 at the final head `7f8c3a999`, quality gate `OK`, new coverage 90.0 %. Sonar findings on the
  way, all fixed: `java:S9435`, `java:S2637` (a bug, which failed the gate once), `java:S3776` twice, `java:S1481`
  with `java:S1854`.
- Review: CodeRabbit (required) reviewed four times. 14 inline threads, all answered and resolved; 23 findings in
  review bodies and summary comments by my count (13, 6, 4), each answered in a comment. `review-gate` parsed 0 body
  findings every time, so its figure differs from mine. Sourcery (optional) refused the size (4,044 lines above 2,500).
- `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` (`pm-runtime`, not touched by this plan) failed twice on
  the Java 27 leg (runs 51390600951, 51399553456) and passed on the rerun each time. The worker thread ends within
  0.06 to 0.17 s without a result, which points at the interrupt arriving in file I/O and not in the wait. No other
  Maven Build run of the last 40 failed.
- CI run 51353372985: the Java 25 leg was cancelled at its 45 minute limit, `pm-core` took 27 minutes outside its test
  phase; no test stalled; the rerun passed.
- `main` moved in source paths four times while the gates ran; each time it was merged and the gates repeated.

## Decisions taken without asking

- `Hold.java` (`pm-runtime`) is outside the expected surface and was changed: its causes take their wire names from
  `LandingFailureCause`.
- Design: detached worktree, no local branch; the worktree's identity includes the change (a unit's text or removal, a
  removal's digests, a setup's file digests); new refusal causes `worktree_failed`, `commit_failed`, `unit_changed`;
  `push_refused` renamed `refused_push`.
- Beyond the spec, on the reviewer's findings: `UnitExpectation` (the expected version of a unit, checked where the
  change takes effect); `leftover` in `Landed` and `PullRequestOpened`, `pushed` and `leftover` in `Refused`; a unit's
  text is staged and moved in one step with the unit's permissions; a remote branch is adopted only when it changes
  nothing but the set's paths since its merge base with the base.
- Declined, with the reason in the pull request: a mirror of `Hold.Cause` in `pm-core`; generating the guide's refusal
  and exit lists from the constants.
- The tests of review rounds 3 and 4 were written with their fix; no run without the fix was made for them.
- After a formatting-only rewrite of the gate, `verify -Pcoverage` was counted as the full `verify`.
- The pull request was opened while the coverage and integration-test builds of the first head were still running.
- The merge commits of `main` into the branch carry no trailer. The reply comment of round 1 mentions the reviewer.
- Commits no reviewer saw: the last merge of `main`, `7f8c3a999`. The reviewer's last entry is of 17:59Z on
  `77c14a2bd`.

## Questions asked

None.

## Residue

- A unit is not validated again against the landing's base: the handoff carries path, change and expected version
  only. For the plan that wires the route in the assembly.
- Under `landing.files` the check of the expected version and the write are two steps; an editor's save between them is
  overwritten. Named in the guides; an exclusive mutation of the target is not built.
- A setup whose file changes between the identity read and the copy, then crashes, then is retried with the earlier
  content, is refused `worktree_failed` until the leftover is removed. No loss. Reading the setup files once would
  close it.
- A file git ignores goes with a leftover worktree on its non-forced removal (pinned by a test, named in ADR 018).
- Stated limits kept: a leftover directory git no longer registers is removed by a person; nothing serialises two runs
  of one landing; `timed_out` drains without a provider confirmation (owed row).
- The flaky `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` on Java 27 needs an owner.
- What the runbook missed: a required reviewer marked `review_complete_after_handling` still reviews every push and
  opens new threads that block `review-gate`, so each merge of `main` cost a full round; the learned build bound ends
  `verify -Ppre-commit` as `timeout` when other sessions load the machine.
