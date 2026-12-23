envelope_version=1
sender_type=plan
sender_id=rb-cl-48-own-calls
epic=pm-mcp-core-closure
kind=landing
created=2026-12-23T17:49:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-48-own-calls
epic=pm-mcp-core-closure
pr=#1199
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# Landing of PLAN-CL-48 (own-calls)

Merged as `487cea98f` through the merge queue, pull request #1199. Worktree removed, branch pruned locally and
remotely, main checkout at the merge commit.

## Standing rules

Revision s6 (2026-12-22). Rules of the spec: R02, R05, R06, R07, R08, R10, R11, R12, R13, R15, R19, R20.

Executor skew at setup: executor 0.1.2311, lane 0.1.2313 (last number only, within 10: continued). At the landing
the lane reads 0.1.2316, the executor 0.1.2311.

## Deliverables

One pull request, #1199.

- D1 schema `own-call` and the required parameter `own_calls`: met. `OwnCalls`, `OwnCall`, `SchemaRegistry.defaults()`.
- D2 server checks at the submit: met at the engine types. `OwnCallChecks`, called by `TaskSubmitVerification.submit`.
- D3 records at `execute.own-call`: met. `OwnCallRecords`; the task record keeps each call whole with its decision id.
- D4 fallback answer survives a restart: **partly met**. Met: the record stays durable until the successor's offer
  deletes it; a restart between the fallback and the offer delivers the answer. Not met as written in (c): the
  server-side closes that answer no result type (`fallback(id)`, `checkResume`, `resumeUnacknowledged`, the sweep)
  report an unreadable record by the warning `PM_WORKFLOW-107` and an empty answer, not by a refusal result.
- D5 off-track report as a value after the commit: met. `OffTrackReport`, `EnvelopeEntity.offTrack`.
- D6 held submit: met at the engine types. `TaskSubmit` in the task record, `TaskSubmitVerification`
  (`submit`, `start`, `bind`, `release`, `judge`, `settle`), `EnvelopeEntity.settled`.
- D7 a task answers for its own changes: met. End snapshot of an infeasible task, `TaskChangeSet`, `snapshot.end_order`.

Statements: ADR `workflow-envelope/009`, `010`, `011`, amended `004`, `007`, `008`; `workflow-task/010`;
`core-store/154`, corrected `145`. Phase Workflows 03, Store Schemas 06, State Catalogue 10, Model Work 06,
`owed-outside.adoc`, `doc/Traceability.adoc` (PM-WF-11, PM-WF-19, PM-TEST-6), `PM-WATCH-PHASE-113` narrowed,
package `own-calls` set to `done` and its file deleted.

## Hypotheses

- `rememberNextAnswer` deletes the sidecar after merging into process-local memory: confirmed at the merge base, and
  removed.
- `EnvelopeEntity.offTrack` calls the sink before the transition is committed: confirmed, and removed.
- `EnvelopeEntity.submit` advances without verification, and `start` records no job: confirmed, and changed.
- `owed-outside.adoc` said no class of `src/main` calls `ReferencesStore.write` or `snapshot`: false, as the spec
  says; `UnplannedChanges` calls both. Corrected.
- A consultation task is refused by submit: held, already there (`ConsultationServiceTest:499`); no new test.

## Findings

- `sonar_open_issues`: 0 at the merged head `5a45e6e66`, quality gate OK, new-code coverage 94.7 %. The first two
  analyses listed nine findings (S6878, S6213, S1854, S1481, S1845, S3776 twice, S2637 twice); all fixed
  (`f3af6838d`, `9e5a778e7`), none dismissed.
- Review before the pull request (one fresh agent): no blocker, six points fixed in `380cf7c9d`. Among them: a job
  that ends before its binding is committed left the task held for ever (now `submit_unbound`, settled by the try
  after the binding); a decision log that refuses left the hold bound to an ended job (now released); the
  infeasible end got no end order on the entity path.
- CodeRabbit: seven threads (one major, six minor), one withdrawn by the reviewer, six fixed in `d73f744d7`; all
  resolved. `review_body_findings_total` is my count, 2: the architecture finding of the review body and one point
  that only the summary names (a dependency update drops a held submit's job binding, fixed in `b2df6a4b7`).
  `review-gate` reported 0 body findings.
- Sourcery refused the pull request by size (5,719 changed lines over its limit of 2,500). Optional reviewer.
- The check `quarkus-alignment` failed once at `39364ac57` for a reason outside the change: its
  `help:evaluate` call timed out after 300 s on the runner. Rerun once, green.
- Fail-first for D1 to D3, D6 and D7 is a compile failure of the new tests against the main sources of the merge
  base `f8fabe0de` (jobs `8526144d94f44899a7945ca372ae7b14`, `44788a7f326942ccab23efe7f9145986`), because the API
  is new. Only D4 has a run with failing assertions (12 of 140, `maven-2026-12-23-090200.log`).
- Three tests meet their sentence by form only: "settles although the worktree changed" (`settle` takes no
  snapshot), "a re-offer submits its own" (a submit after a rejected one), "a task ended without submit records
  none" (an empty log for a task with no calls).

## Decisions taken without asking

- A decision-log `choice` holds 64 characters and its schema is byte-stable, a `call` is 10 to 500. The record
  takes the first 63 characters and an ellipsis; the task record keeps the whole call. The Records sentence of the
  specification says so. The alternative, raising `choice` to 500, was put to the operator in chat with a
  recommendation for the cut; no answer came, and the run went on with it.
- `task-record.schema.json` changed three times in this run (the new members; then `site` bounded and the members
  of a shortcut conditional on `kind`). Its digest pin moved with ADR `core-store/154`. Format version stays 1.
- ADR `core-store/153` of this plan was renumbered to `154` at the third merge of `main`, because PLAN-CL-77 landed
  its own 153 meanwhile (R11).
- The held submit is the member `submit` of the task record; the predecessor is chosen by `snapshot.end_order`;
  `touches` names a deliverable as `D<n>`; `limit`, `ends_when` and `site` are bounded at 500.
- D1 to D3, D5 and D6 are one commit, because they change the same two files of `workflow.envelope`.
- `TaskDerivation.withDependsOn` and two rebuilds of `TaskDescriptionSubmission` copy the whole task record now.
  They are outside the spec's surface; they dropped the new members.
- A new log record, `PM_WORKFLOW-107` (`ANSWER_RECORD_UNREADABLE`).
- The commits carry no `Co-Authored-By` trailer: the session's own instruction forbade attribution lines, against
  `CLAUDE.md`, _Git Workflow_.
- Commits no reviewer saw: `b2df6a4b7` and the merge `5a45e6e66` (CodeRabbit is `review_complete_after_handling`;
  its review is of `a5f2d4eb8`, and it confirmed the fixes of `d73f744d7` in the threads).

## Questions asked

- The length of the decision-log `choice` (above). Not answered.

## Residue

- No class of `src/main` calls `TaskSubmitVerification`, `EnvelopeEntity.submit` or `OwnCallChecks`;
  `TaskProtocol.submit` is unchanged. The route is the assembly's (`owed-outside.adoc`, _The task diff's unit and
  adapter_): the sequencing of the steps and their transactions, the delivery of a job's end again after
  `submit_unbound`, the staging of an infeasible record through `PlanTaskWriter.end`, the handing of an owed
  off-track report to the sink, the read of the plan's intent record and outline.
- The own-call checks are proved over a fixture intent record and outline, never over the plan's real stores.
- D4: a restart between the successor's offer and its acknowledgement loses the carried answer; after a failed
  deletion and a restart a surviving record can be handed to a second task; no test provokes the failed deletion
  (`QueueStore` is final, a hand-written double is not allowed); an unreadable predecessor record is skipped at the
  offer without a sign in the offer. A durable association between the offer and its answers needs a new member of
  a queue record.
- `task-record.schema.json` is still looser than the codec in three places: `submit.end` may be `null` or
  unavailable, `end_order` without `end`, and the three members on a wrong status.
- `PlanTaskWriter.end` trusts the caller's list of plan tasks for the order; a stale list gives two ends one order.
- A task moved to the next envelope keeps its hold.
- This runbook: `main` moved three times during the gates, twice by another plan's landing; each cost a full
  round of builds (about 45 minutes with the queue of the build server). The reviewer's rate limit cost 54
  minutes.
