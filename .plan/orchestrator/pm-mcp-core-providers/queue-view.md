<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-providers`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-providers`, and `git add` the result. -->

# Queue view: pm-mcp-core providers and git contract

## START HERE

**Resume anchor**: EPIC WORK DONE EXCEPT PLAN-PV-20: PLAN-PV-17 (#1089), -18 (#1075) and -19 (#1088) shipped, analysed and archived; the only live row is PLAN-PV-20 (staged, WS-01), whose emit is HELD until the library git-document-repository accepts a credential on a pinned fetch (GitFetchCommitInput). Open: the close question to the operator (close now with PV-20 retired, or keep the epic open until the library change lands), the watches (PV-06 L3-4, live isRequired, Forgejo wire shapes, x-gitlab-meta second instance, L3-17), PV-18 minors L3-1 and L3-2, and two environment leads (pm-runtime 0.79 coverage, EpicWorktreeTest local failure). Land the ledger after this analyze.
**Phase**: orchestrating
**Archived**: 19 rows in queue/archive/, 19 files in plans/archive/ and 1 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-PV-20 (WS-01)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-PV-20 | WS-01 | staged | doc/Traceability.adoc; doc/adr/006-corpus-fetch-split-across-pm-core-pm-provider-git-and-pm-runtime.adoc; doc/adr/036-corpus-import-in-an-unshipped-module.adoc; pm-providers/pm-provider-git/doc/adr/provider-git/001-cache-repository-operations-on-the-shared-git-contract.adoc; pm-providers/pm-provider-git/doc/adr/provider-git/018-git-operations-stays-the-facade-over-git-core.adoc; pm-providers/pm-provider-git/doc/adr/provider-git/NNN-the-fetch-at-a-pin-carries-the-callers-credential.adoc; pm-providers/pm-provider-git/doc/developer/provider-git.adoc; pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitCoreMapping.java; pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java; pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java; pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/package-info.java; pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitOperationsRecordsTest.java; pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsMockCapabilityTest.java; pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTransportTest.java | runbook |
