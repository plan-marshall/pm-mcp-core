envelope_version=1
sender_type=orchestrator
sender_id=t3-code-ingestion-2026-12-28
epic=pm-mcp-core-closure
kind=finding
created=2026-12-28T21:01:56Z

# Dependencies in a new worktree, planning on the base, waits that end, a usage limit (code follow-ups)

Source: the comparison with T3 Code (https://github.com/plan-marshall/plan-marshall-documentation/blob/main/doc/articles/t3-code-life-t3code-topics.adoc). The operator decided every point. Documents: pm-mcp-core #1328 (2492d59d3), pm-mcp-clients #1028 (90f341fc2), plan-marshall-documentation #301 (d37323572). No code was touched. The linked sections are the only statement of each rule.

Package: https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/plans/worktree-build-and-wait-gaps.adoc. _Built today_ was read at `97b5f0a9c`.

1. **`prepare`** (Milestone 6): https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/job-runtime/02-confinement-and-environment.adoc#prepare-verb, watch PM-WATCH-EXT-51. _Built today_: no template of `pm-core/src/main/resources/catalogues/build-systems.json` installs npm dependencies, so an npm build in a new worktree finds no `node_modules/`. With it comes the project's setup script `tree_setup` (https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/job-runtime/02-confinement-and-environment.adoc#tree-setup): `ProjectEnrolment.WorkerKind` (`ProjectEnrolment.java:417`) has five kinds and not this one.
2. **The planning tree** (Milestones 8 and 9): https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/filesystem-layout/01-repository-workspace.adoc#planning-tree, watch PM-WATCH-FS-7. _Built today_: `PlanWorktrees` (`pm-core/src/main/java/de/planmarshall/core/spi/PlanWorktrees.java:29`) and `WorktreeInit.Input(planId, branch, base)` (`pm-workflow/src/main/java/de/planmarshall/workflow/execute/WorktreeInit.java:70`) take a base nobody specified until now; it is `main_sha`.
3. **The CI start window** (Milestone 10): https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/timeouts/01-job-budgets-and-waits.adoc#ci-start-window, watch PM-WATCH-PHASE-137. _Built today_: `CompositeWaitEvaluator.java:503` turns `NOT_TRIGGERED` into a CI failure at once.
4. **A rate limit told by its text** (Milestone 6): https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/timeouts/03-retention-harness-config.adoc#provider-rate-limit-reset. _Built today_: `HttpClient.isRateLimited` (`pm-provider-http`, `HttpClient.java:283`) reads the status and two headers only.
5. **The kill settle bound** (Milestone 4): https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc#kill-settle, watch PM-WATCH-JOB-55. _Built today_: `SubprocessJobRunner.waitFor` (`SubprocessJobRunner.java:2153`, called at `:1805` and `:2041`) has no bound.
6. **A short disk** (Milestone 4): https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc#disk-short. _Built today_: `DiskUse` (`pm-runtime`, `runtime.start`) measures the size of the machine store; free space is read nowhere.
7. **A role at its harness's usage limit** (Milestone 4): task of the package, watch PM-WATCH-DISP-91; the roadmap item of Milestone 4 names the sections. The attempt end of the queue schema needs a value that spends no re-offer. _Built today_: `usage_limit` occurs in no main source or schema.
8. **A report unread again** (Milestone 11): https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/store-schemas/12-machine-stores.adoc#report-journal. _Built today_: `report-event.schema.json:14` knows `report`, `read` and `deleted`; `unread` is missing.

Recommended actions:

1. Take 1 to 6 as the package cuts them; 1 needs the command names, which went to `pm-mcp-core-architecture` with a message of its own.
2. Look at 7 beside PLAN-CL-118, whose title names a role that stays shut. Its fixture is a recorded output of a limited account, which nobody has yet.
3. Give each plan its watch item.
4. The daemon's share (`disk_short`, the keep-alive, commits, `reports/unread`) is the package `live-view-routes` of `plan-marshall-mcp`; the clients' share went to `ui-improvements-3`.
