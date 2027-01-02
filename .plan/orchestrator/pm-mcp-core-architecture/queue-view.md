<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-architecture`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-architecture`, and `git add` the result. -->

# Queue view: pm-mcp-core architecture, domains and build chain

## START HERE

**Resume anchor**: No plan runs. PLAN-AR-43 (a job names its module by its path) is emitted on 2027-01-02 and waits for the operator's word that it runs. It was emitted beside the open #1389 (PLAN-CL-124) and #1402 (PLAN-CL-127), which share classes with it; its spec puts the disjoint part first. NEXT ACTION: set PLAN-AR-43 to running on the operator's word and analyze its landing when its message is in the inbox. Look then whether the mutation template of #1389 passes the path of the module too. After it comes PLAN-AR-40 (a standalone package has its own commands, six deliverables), the last one. Do not edit the spec of a running plan: a word to it goes to its mailbox.
OPERATOR DECISIONS: none open.
RUNNER: every emit is /land-spec <spec path> (operator, 2027-01-02), without an effort. A plan holds at most six deliverables, a soft cap (R22, s8). Its resolve reads the ledger worktree first, so a committed spec is enough. It goes on with an executor that is at most ten patch versions behind.
BEFORE THE CLOSE: PLAN-AR-40 and PLAN-AR-43 landed; then close on the operator's word. The standing rules are s8.
**Phase**: orchestrating
**Archived**: 41 rows in queue/archive/, 41 files in plans/archive/ and 5 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-AR-40 (WS-06-recorded-red-leftovers)
2. PLAN-AR-43 (WS-06-recorded-red-leftovers)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-AR-40 | WS-06-recorded-red-leftovers | staged | doc/implementation-watch/domain-extensions.adoc; doc/plans/worktree-build-and-wait-gaps.adoc; doc/specification/domain-extensions/08-catalogue-records.adoc; doc/specification/job-runtime/03-parsers-and-gates.adoc; doc/specification/state-catalogue/05-git-commit-and-push.adoc; doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc; pm-core/src/main/java/de/planmarshall/core/build/FootprintLabels.java; pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java; pm-core/src/main/java/de/planmarshall/core/build/PythonFailureEvidence.java; pm-core/src/main/java/de/planmarshall/core/store/EnrolmentCodec.java; pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java; pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java; pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java; pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/EnrolmentPolicy.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/TreePreparation.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java; pm-workflow/src/main/java/de/planmarshall/workflow/execute/VerifySweepVerdict.java; pm-workflow/src/test/java/de/planmarshall/workflow/execute/GateRowsTest.java | runbook |
| 2 | PLAN-AR-43 | WS-06-recorded-red-leftovers | staged | doc/implementation-watch/domain-extensions.adoc; doc/specification/domain-extensions/06-configuration.adoc; doc/specification/domain-extensions/08-catalogue-records.adoc; pm-core/src/main/java/de/planmarshall/core/buildsystem/OtherPackageManager.java; pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java; pm-core/src/test/java/de/planmarshall/core/buildsystem/OtherPackageManagerTest.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/JobRequest.java; pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/TreePreparationTest.java; pm-runtime/src/test/java/de/planmarshall/runtime/job/TreeSetupJobTest.java; pm-workflow/src/main/java/de/planmarshall/workflow/dialect/Projection.java | runbook |
