# WS-01: Git contract

epic: pm-mcp-core-providers

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-01-git-contract.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The git contract `GitOperations` of `pm-provider-git` and its native variant on JGit gain the three reads that the job-runtime and phase-workflow specifications name and that four planned plans of the other epics consume: the status with its ignored paths, the merge base and the tree at a revision. The workstream closes when the three operations are on the contract with tests and documentation; the CLI variant stays with the assembly.

## Scope

- In scope: `pm-providers/pm-provider-git` (`GitOperations`, `JGitOperations`, their tests, the module's developer guide and ADRs), the `git-local-budget` read-family list of the timeouts specification.
- Out of scope: the consumers and the ports through which `pm-core` and `pm-runtime` reach the operations (PLAN-AR-05, PLAN-AR-10, PLAN-AR-11 of `pm-mcp-core-architecture`, PLAN-CL-49 of `pm-mcp-core-closure`); the commit primitives of the module (PLAN-CL-53); the CI contract and the providers (WS-02); the CLI variant (`plan-marshall-mcp`).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-PV-01-git-status-merge-base-and-tree-listing | staged | `git.status` with the ignored listing, `git.merge-base` and the tree listing at a revision, native on JGit |

## Sequencing and Surface Notes

- One plan, no internal order. It has no prerequisite and is module-disjoint from WS-02; it can run beside any plan of the epic.
- It gates PLAN-AR-05 (the ignored-file count), PLAN-AR-10 (the side state), PLAN-AR-11 (the merge base of the baseline worktree) and PLAN-CL-49 (the change map's tree): each of those reads its operation from the contract after this plan has landed.
- Surface overlap with other epics: none known. PLAN-CL-53 works in the same module at `CommitPaths` and the commit primitives, not at `GitOperations.java` or `JGitOperations.java`; the gate decides at emit.
