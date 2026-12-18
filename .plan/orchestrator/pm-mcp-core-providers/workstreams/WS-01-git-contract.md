# WS-01: Git contract

epic: pm-mcp-core-providers

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-01-git-contract.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The git contract `GitOperations` of `pm-provider-git` and its native variant on JGit gain the four reads that the job-runtime and phase-workflow specifications name and that four planned plans of the other epics consume: the status with its ignored paths, the merge base, the tree at a revision and the blame at a revision (PLAN-PV-01). The workstream closes when the nine operations of PLAN-PV-01 (four) and PLAN-PV-09 (five) are on the contract with tests and documentation; the CLI variant stays with the assembly.

## Scope

- In scope: `pm-providers/pm-provider-git` (`GitOperations`, `JGitOperations`, their tests, the module's developer guide and ADRs), the `git-local-budget` read-family list of the timeouts specification.
- In scope: the trial merge `git.merge-preview`, the diff hunks between two revisions `git.diff`, and the path-limited log of the commits not on a base (PLAN-PV-09; operator 2026-12-11, grilling G3), for PLAN-CL-43, PLAN-CL-85 and PLAN-CL-84 of `pm-mcp-core-closure`; and the capture snapshot commit with its capture ref write (PLAN-PV-09 D4; closure grilling pass 4, G-7), whose adapter over PLAN-CL-82 D3's `pm-core` port is owed to the assembly.
- In scope: the switch-over of the module's JGit foundation onto the SNAPSHOT of `de.cuioss:git-core` of `git-document-repository` (PLAN-PV-10; operator word 2026-12-12): the dependency and its resolution, the repository and working-tree parts, the per-operation match of the project reads and the PLAN-PV-09 operations against the library, and the test generators and documents. The facade `GitOperations` stays the assembly's interface.
- Out of scope: the consumers and the ports through which `pm-core` and `pm-runtime` reach the operations (PLAN-AR-05, PLAN-AR-10, PLAN-AR-11 of `pm-mcp-core-architecture`, PLAN-CL-49 of `pm-mcp-core-closure`); the commit primitives of the module (PLAN-CL-53); the CI contract and the providers (WS-02); the CLI variant (`plan-marshall-mcp`); any change to `git-document-repository` or to the Module Structure Specification (both owed outside).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-PV-01-git-status-merge-base-and-tree-listing | shipped (PR 856) | `git.status` with the ignored listing, `git.merge-base`, the tree listing and the blame at a revision, native on JGit; owns `NO_COMMON_ANCESTOR` and the shared `resolveCommit` |
| PLAN-PV-09-git-trial-merge-diff-hunks-and-path-log | running (2026-12-12) | `git.merge-preview` (trial merge, for PLAN-CL-43), `git.diff` hunks between two revisions (for PLAN-CL-85), path-limited log of commits not on a base (for PLAN-CL-84), the capture snapshot and ref write (D4, for the CL-82 D3 adapter), native on JGit; depends on PLAN-PV-01 D2; the trial merge detects renames natively (operator 2026-12-11) |
| PLAN-PV-10-git-core-snapshot-migration | staged, emit held on PLAN-PV-09 | `pm-provider-git` adopts the SNAPSHOT of `git-core`: SNAPSHOT dependency and its resolution, the repository part and the working-tree part onto the library behind the unchanged `GitOperations` facade, the commit with paths and the worktree digest stay, the project reads and PV-09 operations matched per operation (adopt, keep, contribute), generators and documents; depends on PLAN-PV-09; SNAPSHOT route A chosen by the operator and verified 2026-12-12 (a separate settings profile, repository id `sonatype-snapshots`); emit held on PLAN-PV-09 |
| PLAN-PV-20-git-fetch-at-a-pin-credential | staged, emit held on a prerequisite outside the repository | `fetchCommit` carries an optional credential bound by the caller to the source host, sent over `https` only (operator 2026-12-18, `handle-open` item 8, answer "2"); the library `git-document-repository` must first accept a credential on `GitFetchCommitInput` (owed outside, R23) |

## Sequencing and Surface Notes

- Order: PLAN-PV-01, then PLAN-PV-09 (a hard `Depends on`: PV-01 owns `resolveCommit`, the path rule and `NO_COMMON_ANCESTOR`; shared files `GitOperations`, `JGitOperations`, `GitOutcome`, the fixtures and the ADR directory; PV-09 merges `main` first and renumbers its ADRs after PV-01's). The workstream is module-disjoint from WS-02 and can run beside any plan of it, apart from PLAN-PV-10's shared files with PLAN-PV-05 (`pom.xml`, `CLAUDE.md`).
- PLAN-PV-10 follows PLAN-PV-09 (hard `Depends on`; nine shared files, weight 8.5): it deletes and rewrites the classes, contract tests and fixtures the earlier two plans extend, and its per-operation decision (deliverable 4) is read from the landed PV-09 code, where the library's `InCoreMerger`, `RepositoryReader.history` and `.changes` overlap the trial merge, the range log and the diff.
- PLAN-PV-01 unblocks (no emit hold) PLAN-AR-05 (the ignored-file count), PLAN-AR-10 (the side state), PLAN-AR-11 (the merge base of the baseline worktree) and PLAN-CL-49 (the change map's tree): each of those reads its operation from the contract after this plan has landed.
- PLAN-PV-20 (2026-12-18) shares only the `doc/Traceability.adoc` append with the WS-02 plans and works at `GitOperations.java`, `JGitOperations.java` and the tests of the fetch; its emit is held on the library change named in its spec.
- Surface overlap with other epics: none known. PLAN-CL-53 works in the same module at `CommitPaths` and the commit primitives, not at `GitOperations.java` or `JGitOperations.java`; the gate decides at emit.
