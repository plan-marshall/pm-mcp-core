envelope_version=1
sender_type=plan
sender_id=rb-cl-24-needs-operator-overview-and-ended-work
epic=pm-mcp-core-closure
kind=landing
created=2026-12-20T14:06:48Z

Standing rules: s5, R02, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20.
Guard: guard: none on this harness (unenforced).

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-24-needs-operator-overview-and-ended-work
epic=pm-mcp-core-closure
pr=#1118
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

## Deliverables

All eight deliverables are implemented and merged (PR #1118, merge commit `03cb0ef0d84476713a816fe958b593996d43727e`).
Each Done-when is proved with `order: mutation-after`; the PR body's **Test evidence** section carries the lines.

1. D1 (`0216cfe1a`) — met: `NeedsOperator`, `PlanNeedsOperator`, `HoldNeedsOperator`; `NeedsOperatorTest`, `PlanNeedsOperatorTest`, `HoldNeedsOperatorTest`; failing run `0216cfe1a` log `maven-2026-12-20-105438.log`. ADR `core-service/002`, `core-service.adoc`.
2. D2 (`e6da16a82`) — met: `RunningWork`, `ProjectDetail`, `InFlightLandingStatePort`; `RunningWorkTest`; failing run `e6da16a82` log `maven-2026-12-20-105516.log`. ADR `workflow-plan/038`.
3. D3 (`1a4577840`) — met: `ScopeEvent`, `ScopeEventStream`; `ScopeEventStreamTest`; failing run `1a4577840` log `maven-2026-12-20-105609.log`. ADR `runtime-web/002`.
4. D4 (`62cde2332`) — met: `EndedWork`; `EndedWorkTest`; failing run `62cde2332` log `maven-2026-12-20-105635.log`; package docs narrowed and README remainder named. ADR `workflow-plan/039`.
5. D5 (`27c08b421`) — met: overdue detector/acts proofs, null-digest catch, factor load, deferral fact, vanished-scope release, port failure contract, nested-object detail and refusal statement; failing runs `27c08b421` logs `maven-2026-12-20-105249.log`, `-105329.log`, `-105403.log`.
6. D6 (`d355ea580`) — met: stable identity-derived timeline sequence; `PlanTimelineTest.lateChangesKeepCursorStable`; failing run `d355ea580` log `maven-2026-12-20-105215.log`. ADR `workflow-plan/040`.
7. D7 (`76a80d5dd`) — met: traceability block, wait-row section in `02-workflow-state-store.adoc`; order `none`.
8. D8 (`df224e849`) — met: `CleanupCheck.reopenedItems` retires a reopened postponed job; `CleanupCheckTest.reopenedPostponedJobIsRetired`; failing run `df224e849` log `maven-2026-12-20-105136.log`; owed-outside rows and ADR `runtime-start/034`.

Follow-up commits on the PR after CI and review: `137e90d45` (builders on ended records, message lengths), `510eeaeca`
(Sonar findings), `987412c4b` (pm-api snapshot claude acknowledgement deadline), `a15e28ccb` (coverage tests for the
store readers), `515a3dea8` (restricted loop variable), `df2d87f33` (CodeRabbit findings), `3531e82f9` (record patterns
and setup classification).

## Personas and skills

Implementer persona applied for all code; `persona-code-reviewer` lenses applied to every review comment and mutation.
Domain skills loaded and applied per deliverable: `java-core`, `java-null-safety`, `java-lombok`, `junit-core`,
`cui-testing`, `javadoc`, `ref-asciidoc`; `skills added: none`.

## Hypotheses

Confirmed: `NeedsOperatorSource`, `OverdueNeedsOperator`, `EpicRegisters` existed without a composer (`NeedsOperatorSource.java:30`, `OverdueNeedsOperator.java:26`, `EpicRegisters.java:56`); workspace question log and status readable from `pm-workflow` for `setup`; `credential`/`bundle_drift` have no producer; PLAN-CL-82's in-flight port was absent and declared here; `PlanLocation` reused; `CleanupCheck.reopenedItems` kept selecting reopened POSTPONED jobs.

## Findings

- Self-review mutations confirmed each named test fails on its mutation.
- CI first failed at the Sonar scanner because the PR was not yet known to SonarCloud; on rerun the analysis ran and found 25 → 1 → 2 issues, all fixed (`510eeaeca`, `515a3dea8`, `df2d87f33`, `3531e82f9`). Coverage rose from 79.4% to 87.7% with the store-reader tests (`a15e28ccb`).
- CI flake `BuildLogBoundsTest` was rerun green; `WorkerParametersTest.claude` failed on the updated pm-api snapshot (ack deadline 15s) and was fixed in `987412c4b`.
- CodeRabbit published 11 inline threads and one review; all 11 were fixed in `df2d87f33`/`3531e82f9`, replied to with the commit, and resolved; review-gate returned `merge_allowed: true` (`all_handled`, 0 unresolved threads, 0 body findings).
- Final Sonar gate: 0 open issues, quality gate OK (89.1% before the last fixes, 87.7% after), 0 hotspots.

## Reviewers

- `coderabbit`: triggered `@coderabbitai review` at 10:54, 11:10, 11:40, 12:03, 12:13, 12:33 and 12:52; reviewed at `515a3dea8` (1 review, 11 inline comments), all handled and resolved; `review_complete_after_handling` covers the later head `3531e82f9`.
- `sourcery` (optional): triggered, declined for monthly free-line quota.

## Operator questions

none asked.

## Rule check

- Guard: guard: none on this harness (unenforced).
- `spec_source: ledger_worktree`, no `spec_differ`; `executor-skew` verdict `match` (executor 0.1.2304, lane 0.1.2304).
- All commits carry the resolved trailer; staged by path; no checkout/restore/stash/rebase/force push; shell file reads used `ls`/`find`/`grep`/`tail`/`sed`/`cat` during reading (deviation from the file-tools-only Shell rule); source edits only in the worktree; temporary files under `.plan/temp/`.

## Build server

- Setup preflight `down` (`unreachable`), resolve `build_server: down`; all local builds ran `in_process_fallback` (reason `unreachable`); no `daemon_longpoll`, no killed jobs, no launch-fault retry. `runtime_stamp_reason` absent; `plugin_version: unknown`.

## Residue

- Owed outside as recorded in `doc/plans/owed-outside.adoc`: routes/transport/event catalogue/machine-wide list and the injected event set (`plan-marshall-mcp`), `credential`/`bundle_drift` producers and cleanup due-check/engine wiring (`plan-marshall-mcp`), client renderings (`pm-mcp-clients`), `roadmap.adoc:706` correction (`plan-marshall-documentation`). The `process-and-overview` package remains `open` with that remainder named in `doc/plans/process-and-overview.adoc` and `doc/plans/README.adoc`.
- Local `verify -Ppre-commit` on this host still hits the two pre-existing environment-dependent `AsciidocLinkCheckerTest` message assertions; CI's full build passed.
