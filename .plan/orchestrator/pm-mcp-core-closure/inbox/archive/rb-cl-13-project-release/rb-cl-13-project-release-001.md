envelope_version=1
sender_type=plan
sender_id=rb-cl-13-project-release
epic=pm-mcp-core-closure
kind=landing
created=2026-12-27T02:59:30Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-13-project-release
epic=pm-mcp-core-closure
pr=#1289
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
review_body_findings_total=14
review_body_findings_handled=14
sonar_open_new_issues=0
```

## Standing rules

Standing rules: s6 (2026-12-22), R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20. Read completely before the work.

Executor skew: `executor_version` was 0.1.2326 against lane 0.1.2338, above the limit of 10. The operator chose to regenerate the executor; the run used 0.1.2339 on both sides. The spec expects the run on Fable; it ran on `claude-opus-5-6`.

## Deliverables

The plan landed in two pull requests, because the whole would have passed 100 files.

- **#1283**, merged as `9773083d5` on 2026-12-26: deliverables 1 to 5 (the release of a project; the ends of plans and epics; entries, setup run and report; the worker end of an epic; `epic.ended` behind the commit), and two ADR renames of deliverable 8 (`runtime-job/040`, `runtime-start/037`).
- **#1289**, merged as `c39000e9a`: deliverables 6 to 8 (the start gate, the sources and the pins; the qualification settings at the root; the identity mark).

Every "Done when" is met; the bodies of both pull requests list each with its test. Package `epic-resource-and-release` is closed. PM-WATCH-CLI-29 is deleted; PM-WATCH-CLI-23 stays, because `project-onboarding-unit` names its open half.

## Hypotheses

- The terminal marker of an epic: confirmed, the epic-scope status carries `terminal_reason`, written by `EpicArchiveLedger.settleTerminal`.
- The openings and the lifecycle gate: first half confirmed (nothing called the gate), second half refuted (`StartGate.recheck` reads a `LifecycleState` it is given). One mapping of the gate's decision now serves the openings and the re-check.
- New classes: `ProjectRelease`, `ReleaseEnds`, `ReleaseEntries` and `NotEnded` in `de.planmarshall.runtime.release`, guide `runtime-release.adoc`; `EpicRelease` and `EpicTerminal` in `workflow.epic`; the ports `EpicReleasePort`, `EntryTaskEndPort` and `SetupRunEndPort`. `ReportSink` was there already.
- ADRs: `core-store/164` (a release in progress closes the lifecycle), `workflow-epic/019`, `runtime-worker/045`.

Premises of the spec that did not hold:

- The end of a plan did not cancel its open decisions. No end of a scope did; every ending transaction the specification names now does (`scope_ended`).
- The constructors of older arity of `ProjectEnrolment` were gone at the head.
- Clause (c) of deliverable 8, the restore act: replaced by the standing constraint "Deliverable 8 after #1267"; no restore is built or owed.

## Findings

- **Sonar:** `sonar_open_issues` 0 and quality gate OK at the final head of both pull requests. Two findings on #1289 (S8786, S5778) were fixed. Coverage of new code: 93.1 % on #1283, 91.9 % on #1289.
- **CodeRabbit on #1283:** two reviews, 10 threads and 10 body findings; the gate counts 10 body findings too. Fixed or answered, all threads resolved. A follow-up in a thread was right: a second release of the same project waited without bound. It now waits its turn within the 600 s of its own call.
- **CodeRabbit on #1289:** one review, 7 threads and 4 body findings by my count, and by the gate's. All seven threads led to a fix; three of the body findings were fixed and one was answered.
- **Reviews by a fresh agent:** two on part 1 and one on part 2, before the pull requests. The largest results: one loop over entries, plans and epics until nothing new appears; what follows the commit of an end is repeated on a resume; the restore act goes.
- **CI:** the first build of `9136e04a5` failed on HTTP 429 from Maven Central for `cui-java-parent` 2.2.1. It was run again once and passed.
- Sourcery refused #1289 by its size (optional reviewer).
- **`main`:** every workflow run of both merge commits is green, the deploy of the `SNAPSHOT` included.

## Decisions taken without asking

Release (part 1):

- The releasing state is held in the gate instance, in process only, and ends when the release is recorded. A landing asks its own question (`decideLanding`).
- `release.json` is written before `released_at` and deleted last; it counts only when both instants are equal. It names each item before its end begins and drops it once it has ended.
- A release that left something stays open and unreported (WARN 180); the next call or `resume()` finishes it. An end that answers that the scope has ended already, or is unknown, counts as ended.
- A new enrolment during the ends stops the release (`enrolled_again`). The overtaken release still makes up what the plans and epics it had ended are owed; a failure of that is carried into the record of the next release.
- A second release of the same project waits its turn and is refused `release_landing_pending` only when a landing runs at the end of its own 600 s.
- The audit record `project_released` carries reason, channel and device, not the plans and epics.
- Open decisions are cancelled `scope_ended` in every ending transaction; a damaged question log stays and is logged.
- Tasks of an entry are withdrawn before and after its deletion and the end of its chat is asked twice; an entry that does not verify is kept.
- The workers of an epic are found by the scope of their queue task. The race between that comparison and `forceEnd` is accepted (ADR `runtime-worker/045`).
- ADR `workflow-epic/008` corrected.

Start, settings and mark (part 2):

- The three pin tests share one check, `SchemaPins`, with a list of first digests per module to which lines are only added.
- A pull request of another repository with a grant whose answer names another reference is refused `not_readable`; so is a start from the project's own repository after a rename on the forge, until the remote is updated.
- A pull request is not offered beside an epic row. `StartSources` never answers `unknown_forge`; the caller's forge lookup does.
- The acts of the mark take the records and the owning write; the event carries the whole mark.
- `enrol` and `rebaseline` refuse a used pair under the locks of all enrolments; the refusal is logged and not audited.
- An enrolment, or a staged file, that cannot be read holds no pair. If such a staged file becomes readable later and the recovery completes it, two projects can hold one pair. The reviewer kept its finding for this case; it is accepted, because one damaged file would otherwise block every project of the machine.
- A neighbour's enrolment edited outside the runtime holds the pair its file names.

Commits no reviewer saw: on #1283 `79245bfbd`, `420274328` (whitespace) and the merge `5c9d375a6`; on #1289 `fad1af59e` (the fixes of the review; the reviewer confirmed the one of the staged enrolments in its thread) and the merge `9136e04a5`.

## Questions asked

One: the executor skew. Answer: "Regenerate the executor".

## Residue

- An unconfirmed `project_released` audit record holds `not_confirmed` and loses the operator's reason, because the specification fixes that shape for every enrolment record.
- The report `project.released` is recognised by instant and reason. A clock set back plus the same reason can hide a second report; an identity of its own needs a change of the specification first.
- The assembly owes the adapters of the new ports, `ProjectRelease.resume()` before `RESUME_DRIVE`, and `ShortLanding` behind `git.land-short`: rows in `doc/plans/owed-outside.adoc`.
- `GitMetadataJobTest.worktreeJobAdvancesTheBaseline` is reported unstable on `main` by another session (it does not wait for its second job); not seen here.

What the runbook missed:

- A second worktree made with plain `git worktree add` has no executor; it had to be copied before a build ran there.
- The body slot belongs to the checkout the command runs in: `ci pr create` run in the worktree does not find a body prepared in the main checkout.
- The hourly CodeRabbit slot was agreed with four other sessions by message; the label `skip-bot-review` keeps a push from taking the slot of another session. The runbook does not name the label.
- A build behind a `git merge` in one command chain started on an unresolved merge once. On a system with another language the marker is not "CONFLICT": git reported `KONFLIKT`.
- Moving small independent files between the parts avoided a third pull request twice.
