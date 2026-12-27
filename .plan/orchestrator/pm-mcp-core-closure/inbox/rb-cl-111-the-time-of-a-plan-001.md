envelope_version=1
sender_type=plan
sender_id=rb-cl-111-the-time-of-a-plan
epic=pm-mcp-core-closure
kind=landing
created=2026-12-27T05:14:17Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-111-the-time-of-a-plan
epic=pm-mcp-core-closure
pr=#1290
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2339
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=10
review_body_findings_handled=10
sonar_open_new_issues=0
```

# PLAN-CL-111: where the time of a plan went

Merged as `6189ee934` through the merge queue. The worktree and both refs of the branch are removed; the main checkout is on that commit.

## Standing rules

Read completely, revision s6 (2026-12-22). Applied: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24.

The executor was 0.1.2339. The lane was 0.1.2344 at the start and 0.1.2345 at the end, so the distance is 5 to 6 in the last number, which the runbook allows.

## Deliverables

All in #1290.

1. `asleep` is the fourteenth wait reason and `paused` is the operator's pause alone. The schema changed in place under version 1 (ADR `core-store/173`, which names the new digest).
2. `PlanTime` in `workflow.plan` computes the span, the split into eight groups with the unmeasured part, the seconds and count per reason, the split and the number of runs per phase, and the open waits (ADR `workflow-plan/047`).
3. `PlanCompletionReport` carries that answer, and its pause is the answer's group.
4. An entry of `needs_operator` carries the instant of its oldest item, and a running plan's row the instant of its state and its first open wait (ADR `core-service/003`).
5. `EpicTime`, Store Schemas 05 § Where the Time Went, watch item `PM-WATCH-STORE-70`, two rows of `owed-outside.adoc`, and `PM-WF-14` in `Traceability.adoc`.

Every "Done when" is met as written. Two tests have no run in which they failed first, because they are about types the merge base does not have: `generatedIntervalsAddUp` and `carriesWhereTheTimeWent`.

## Hypotheses

- "The queue records of an ended plan are readable from its archive": refuted. They stay in the project's `queue/` for `task_records_days` (`doc/specification/store-schemas/03-project-store.adoc:223`). Without them the queue time is unmeasured, as the spec foresaw.
- "`updated_at` does not move after a plan's end": refuted. `IntegrityBreachRaise.raise` writes it on the status of an ended plan. The end is therefore `phase_entered_at` of the terminal phase.

## Findings

- `sonar_open_issues`: 0 at the merged head; quality gate OK, new code covered to 96.4 %.
- Final gate `verify -Ppre-commit,coverage` at `5a72b5c9c`: green, nothing rewritten, 28,575 tests. The integration tests of `pm-core` and `pm-runtime` ran locally at `27a03d10e`; the check of the pull request covers the head.
- The runs of the merge commit on `main` are green: Maven Build with the deploy of the snapshot, Integration Tests, Scorecard.
- Review by a fresh agent before the pull request: 2 major, 8 minor, 6 nits. Both majors were real. A wait the engine had recorded left a false unmeasured rest, and a composite state was shown as a job. A second look at those fixes found four more points, one of them a wait that was hidden.
- CodeRabbit (required): 11 findings, all minor: 1 inline and 10 in the review body. Its answer to the first fix of the inline finding showed that the fix was incomplete; the second fix it verified. The count of `review-gate` (10) equals mine.
- Kept against a finding, each with its reason in the pull request: `asleep` under format version 1 (R13), the table in `TimeGroup` (deliverable 2 asks for it), the state table in `CatalogueWaits`, and `ENGINE_REASONS`.
- Sourcery (optional) refused the size: 3,529 lines against a limit of 2,500.

## Decisions taken without asking

- The rest behind an engine's row counts as the runtime's work: the engine closes the row before it stamps the history lines. This is settled in the reader; the engine is unchanged.
- A wait without a record is unmeasured however short it is, also one of less than a millisecond, for which the engine writes no row.
- `EpicTime` takes the epic's `WorkflowStatus`, because a released or aborted epic has no `archivedAt`.
- `at least` marks an epic's figure only for a deleted plan.
- No separate ADR for the report; `workflow-plan/047` carries that decision.
- Pre-commit and coverage ran as one build, `verify -Ppre-commit,coverage`.
- Workflow State Store no longer lists the reasons and refers to the tested table of Store Schemas 05.
- No full review saw the commits after `27a03d10e`: `05e790d74` and `6e673a922` (the fixes of the review; CodeRabbit read the change to the short waits in its thread) and `5a72b5c9c` (merge of #1285).

## Questions asked

None.

## Undeclared files (R19)

Declared and not touched: `ProjectDetail.java`, `doc/implementation-watch/runtime-lifecycle.adoc`.

Touched and not declared, 29 of 72:

- New classes of `workflow.plan` and `workflow.report`: `TimeGroup`, `TimePieces`, `PlanTimeReading`, `StateWaits`, `CatalogueWaits`, `TimeSources`; with `CatalogueWaitsTest`, `TimeGroupSpecificationTest` and `generated-builder-refusal-exceptions.txt`.
- Main classes: `CleanupJournal` (the instant a job was opened), `WaitSlices`, `MetricsStore`, `WaitRow`, `MetricCatalogue`, and the `package-info.java` of `runtime.start` and `workflow.plan`.
- Tests: `MetricsStoreTest`, `OverdueWaitDetectorTest`.
- Documents: ADRs `core-store/173`, `workflow-plan/047`, `core-service/003`, `runtime-metrics/001`, `runtime-start/019`; the guides `core-service`, `runtime-metrics`, `runtime-start`, `workflow-engine`; `doc/ImplementationWatch.adoc`; `timeouts/02-runtime-leases-operator-web.adoc`.

## Residue

- Values the wire form of Runtime Model § Where the Time Went cannot always get, or has no place for: an open question names the node and never the decision; a hold over an unmeasured wait has no group; the nodes of an unmeasured wait without a known reason (`PlanTime.Unmeasured`) have no member on the wire.
- `replan.await-prerequisite` is declared with the event `TIME`, so the engine writes its finished wait as `server_retry`, and that time counts as `runtime` and not as `other_work`. The watch item names it.
- Known limits, stated in the specification: a build inside a model state counts as `models`; a pause or an integrity hold that the end of the plan cut off leaves no record.
- Six reasons have no writer until `plan-marshall-mcp` has them; their time shows as unmeasured. The rows are in `owed-outside.adoc`.
- Unstable test from #1274, not touched here: `ChatReplyMaskingTest.anEndInsideASecretKeepsNoPrefix[7]`. It draws random letters before the cut secret `de` and asserts that the text holds no `de`, which the letters can contain. It failed once (seed 4851228111060074173). The cause is read from the code and was not reproduced.
- The build server's daemon was 0.1.2311, older than the executor. Nothing failed because of it.
- The runbook does not say that a session can agree CodeRabbit's hourly slot with the others before it triggers.
