envelope_version=1
sender_type=plan
sender_id=rb-cl-115-what-an-end-leaves-behind
epic=pm-mcp-core-closure
kind=landing
created=2026-12-27T19:48:15Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-115-what-an-end-leaves-behind
epic=pm-mcp-core-closure
pr=#1302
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
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

# Landing: PLAN-CL-115 "What an end leaves behind"

## Standing rules

Revision s6 (2026-12-22). Rules of the spec: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. Run by the project skill `land-spec`, no effort named in the call. Executor and lane 0.1.2350 (no skew).

## Deliverables

One pull request, https://github.com/plan-marshall/pm-mcp-core/pull/1302, merge base `83ebe5859`, one commit per deliverable.

1. `25f2ae3b2` done. A cancel, a release and a pause find a plan's workers by its tasks (`PlanWorkerEnding`, `SupervisorCalls`); a repeated integrity abort and a repeated plan end make a lost report good (`EpicCancel`, `PlanEndActs.madeGood`); a refused archive ends tasks and workers first; `LifecycleGate.decideLanding` reads the enrolment behind its look at the release.
2. `2b371e21d` done. `EndedWork` and `EpicCoreReader.ended` read an end without an archive from the machine status; `EpicIdentityActs.writeAtCreation` checks the pair again under the workspace lock.
3. `3ccca7122` done. A decision waits since its delivery (`QuestionLog.deliveredAt`, shared with `OpenDecisions`); the end of a plan closes the rows of a pause and of an integrity hold; a row is the engine's only where it names the reason of its state and the state runs no several jobs (`StateWait.severalJobs`); an open composite counts from its job; a breach after the end is no wait. Store Schemas 05, `PM-WATCH-STORE-70`, `PM-WF-14` (names `RunningWork`), ADR `workflow-plan/047` and `core-service/003` amended.
4. `adf895e4f` done. GitLab: only a plain `changes_count` the read entries reach is complete. The project's own forge is its derived provider (`StartSources.Repository.provider`). A held pull request whose `flagged-changes.json` is damaged is answered as a changed file and is not accepted. State Catalogue 09 lists `grant_missing` and `duplicate_source`.

Further commits: `dd69b6885` (findings of the self-review), `03c67dc1c` (rewrites of the quality gate), `57973f2d8`, `611b58975`, `90e56cf01` (findings of the review), `6bfd7b05b` (one more rewrite of the gate), `4788401b5` (merge of `main`, #1305, documentation only; one conflict in State Catalogue 09, resolved with this plan's list of reasons and the link target of `main`). Merge commit on `main`: `4abf79d0f`.

## Hypotheses

1. REFUTED: `delivered` lines for the classes `setup` and `ask`. `doc/specification/store-schemas/14-plan-instance-waivers-questions.adoc:139` states a delivery for a decision alone (`:130` lists the setup choices as questions of a server primitive), and `QuestionLog.deliver` (`pm-core/src/main/java/de/planmarshall/core/store/QuestionLog.java:310`) has no caller in the main sources of this repository. Only the kind `decision` changed its instant; `setup` and `ask` wait since they were asked. A decision whose asked line the log lacks stays an item without an instant.
2. CONFIRMED with a correction: the caller knows the derived provider, but the caller is not here. No main class of this repository builds `StartSources.Repository` or `SourceRequest` (`StartSources.java` reads `request.own()` in `storeIssue` and `storePullRequest` only). The record gained the component `provider`; the owed row asks the assembly to hand in `ci_provider`.
3. CONFIRMED as far as the documentation goes: GitLab's API documentation says of "List merge request diffs" that "Merge requests that exceed the diff limits return limited results", and its developer documentation names hard stops at 1000 files, 50,000 lines and 5 MB. Neither states the form of `changes_count` (`<n>+`, empty while counting), so the rule fails closed: anything that is no plain number the entries reach is a cut list.

## Findings

- `sonar_open_issues`: 0 (issues and hotspots), quality gate OK, new coverage 90.3 % at `03c67dc1c`; 0 open and gate OK again at the merged head `4788401b5`, new coverage 90.9 %.
- The self-review (one fresh agent, persona code reviewer, before the first full build) found two major and several minor points; fixed in `dd69b6885`:
  - The Forgejo adapter read a list without any count as complete (`ForgejoCiProvider.completeness`), the GitLab defect in another place. GitHub fails the read without a count.
  - `PlanEndActs.madeGood` reported behind the archive, so an archive that stays refused lost the report on every repeat.
  - `EpicCancel.integrityAbort` took an epic the operator had cancelled for its own repeat (same status); the two are told apart by the archived ledger (`EpicArchiveLedger.isArchived`).
  - A derived provider could override `github.com`; it is now one of the three forges and never overrides a host whose forge is fixed.
  - `EpicCoreReader.ended` read the machine status also for an archived epic; it reads it only where the header does not tell.
- Checks of the pull request green at every pushed head. CodeRabbit (required) reviewed `03c67dc1c`: 9 inline findings (4 major) and 7 findings in the review body (2 architecture, 5 additional). `review-gate` counted the same 7 body findings and all 9 threads; `merge_allowed: true` with one disposition per body finding.
  - Fixed (`57973f2d8`, `611b58975`, `90e56cf01`), each with a test seen to fail without the fix: a plan paused and held at once could not be ended, because each wait replaced `metrics.json` in the one transaction; unreadable metrics stopped the end of a held plan (now `PM_WORKFLOW-114`); a repeated integrity abort read the headers of the other archived epics; a host with a port and a host named like a forge did not take the derived provider; a breach raised at the instant of the reading was cut from a running plan; a pause could leave an end request on a worker a supervision pass had ended meanwhile; one GitLab test no longer reached the guard it was written for.
  - Kept with a reason, answered on the pull request: the report journal is the only record that an end was reported (two findings: no durable identity, and the reason of a repeated end); `StartSources.FORGES` repeats the provider set of `pm-provider-ci`, which `pm-workflow` may not read (the reviewer withdrew it).
  - A fresh reviewing agent read the first fix commit before the gate build and found two minor points (an I/O failure of the metrics still stopped the end; the pause did not check again that the worker still serves the plan), fixed in `611b58975`.
- Sourcery (optional) reviewed nothing: its monthly allowance is used up until 2027-01-01.

## Decisions taken without asking

- `SupervisorCalls` gained a constructor with the `QueueStore`; the old one is kept. `planPaused` holds no monitor, because it reads the queue.
- A repeated plan end stays refused for the caller and makes good behind the refusal; a repeated end of an archived plan still answers `unknown_scope`. The report is made before the archive, in the first call and in a repeat, so a refused archive fails the call behind the report.
- `LifecycleGate.decideLanding(projectId, Supplier<ProjectEnrolment>)` replaces the old signature (pre-1.0, no shim).
- No class here wrote `identity.json` at a creation, so `EpicIdentityActs.writeAtCreation` is a new act; the assembly's call is owed.
- `EndedWork.EpicEnd.archivedAt` is renamed `endedAt`.
- `StateWait` gained the component `severalJobs` instead of a second table of ids; `PlanEndActs` gained a constructor with the `SleepSpans` (a public wither is refused by `OperatorFlowsAreNotWorkflowStatesTest`).
- No new ADR: the decisions amend ADRs `workflow-plan/047`, `core-service/003`, `runtime-worker/045`, `workflow-epic/019` and `core-store/164`.
- `GitLabClient.MergeRequestPayload.providerResultCap` became `changesCount` with `listsEveryChange(int)`; a count of more than nine digits is no plain number.
- `StartSources.Repository` has four components now and carries `@Builder`; it and `SourceRequest` are named in `generated-builder-refusal-exceptions.txt`.
- State Catalogue 09 had `not_readable` and the four URL causes already; `grant_missing` and `duplicate_source` were added, and the list is called closed.
- Four owed rows were appended to `doc/plans/owed-outside.adoc`, none changed (R08).
- Three fixes were partly written before their failing run; the failing run was then made with the fix switched off, and the progress file named the files in that state each time.
- A repeated integrity abort beside an archive that cannot be searched is made good and not refused: an operator's cancel and an abort cannot be told apart then, and ending tasks and workers again harms nothing.
- A new log record `PM_WORKFLOW-114` (`END_WAITS_UNRECORDED`) and a new public method `WaitSlices.rows(...)`.
- No follow-up issue was opened by CodeRabbit, on my answer: the follow-ups are named here.
- Commits no reviewer saw as a whole: `57973f2d8`, `611b58975`, `6bfd7b05b`, `90e56cf01`, `4788401b5`. CodeRabbit is `review_complete_after_handling`; it verified `90e56cf01` and the fixes in their threads, and made no second full review. `611b58975` and `90e56cf01` were read by no agent as a whole.
- The two tests added in `611b58975` (`endBesideMetricsThatAreNoFile`, `storesTheOwnIssueOfAHostWithAPort`) and the one of `90e56cf01` were not run without their fix; the reviewing agent derived the failure from the code, and the sibling tests failed on the same paths.

## Questions asked

None.

## Residue

- The two landing tests (`LifecycleGateTest.landingLooksAtTheReleaseFirst`, `ShortLandingTest.aLandingBesideAReleaseThatEndsIsRefused`) fail at the merge base by not compiling, because the new signature is the fix; the order is proved by the supplier that is never read. No main code here calls `decideLanding`.
- `EpicIdentityActsTest.Creation` runs over a mocked lock manager and two calls one after the other; a test over the file lock manager with two real callers is not written. `changeInSettings` still checks under the epic lock (owed row).
- The tests of the rows an end closes read the time with an empty history; a pause over a state wait the end cut off is covered by `PlanTimeTest` only in general.
- "The start flags it" for a GitLab list that is not whole rests on the existing flag for an incomplete list and on the assembly's mapping of `PullRequest.pathCompleteness` into `PullRequestView.changedPathsComplete`; no class here maps it.
- Composite states that wait for a model or the operator have no writer of the engine either; documented, not changed (out of scope).
- `doc/adr/024` still names `1000+` in a measured log line; it is history and was left.
- The Maven Build of the merge commit `4abf79d0f` on `main` (run 52157099999) failed once outside the change: SonarCloud answered HTTP 502 when the scanner loaded its settings, and the deploy was skipped. The one rerun was green and deployed the `SNAPSHOT`; Integration Tests and Scorecard were green at once.
- Follow-up, from the review: a durable record that an end was reported, checked atomically and kept beyond the cleanup of read reports, with the reason of the end itself; today a repeated end behind a removed report reports again, two overlapping repeats can each report, and the report of a repeat carries the repeat's reason (documented in `workflow-task.adoc`).
- Follow-up, from the review: a marker in the machine status that tells an integrity abort from an operator's cancel; today the two are told apart by the place of the ledger.
- Follow-up: the set of the three provider ids lives in `pm-provider-ci` and again in `StartSources.FORGES`; a home in `pm-core` would end the copy.
- `PlanWorkerEnding.ending` (cancel and release) still ends each worker on the reading it listed, outside the monitor of the calls; only the pause reads again under it.
- A host that is literally named `gitlab`, `github` or `forgejo` and has no provider is still read as that forge (as before this plan).
- CodeRabbit refused the first two triggers for its account-wide limit of one review per hour (another session had used it): about 100 minutes of waiting before the review started. Sourcery had no quota.
- `main` moved once after every gate was met (#1305, 160 documentation files): one more merge and one more round of the gate build and the checks, about 40 minutes.
