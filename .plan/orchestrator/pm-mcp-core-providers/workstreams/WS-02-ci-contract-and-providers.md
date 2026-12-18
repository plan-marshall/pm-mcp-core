# WS-02: CI contract and providers

epic: pm-mcp-core-providers

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-02-ci-contract-and-providers.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The CI provider contract `CiProvider` of `pm-provider-ci` and its adapters for GitHub, GitLab and Forgejo gain the operations the finalize phase and the cross-repository reads call: the closed list of the operations, the pull-request observation, the head-bound merge and enqueue with the queue membership and the closed refusal class, the check read, the pull-request create, edit and lookup, the granted reads of an organisation and of a foreign repository, the Forgejo provider and the GitHub code scanning adapter. The workstream closes when each operation of the closed list has a method, a mapping per forge and a test, and the packages `ci-contract-finalize-operations`, `forgejo-provider` and the provider half of `access-grants` and `security-audit-and-code-scanning` are retired or name their remainder.

## Scope

- In scope: `pm-providers/pm-provider-ci`, `pm-provider-github`, `pm-provider-gitlab` and the new `pm-provider-forgejo`, with their guides and ADRs; the closed lists of providers where `forgejo` must stand; the configuration key `integrations.github-code-scanning`.
- Out of scope: the git contract (WS-01); the CI-wait record (PLAN-CL-18), the finalize states and the merge routing (PLAN-CL-54, PLAN-CL-55, PLAN-CL-56), the grant record and its check (PLAN-CL-69), the `Finding` members and the security calibration (PLAN-CL-51, PLAN-CL-58) of `pm-mcp-core-closure`; the assembly's wiring and the CLI variants (`plan-marshall-mcp`).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-PV-02-ci-operation-list-and-pr-observe | shipped (PR 858) | The closed list of the contract's operations with its guard test, `ci.pr-observe` on GitHub and GitLab, and the pull request's `author` |
| PLAN-PV-03-ci-merge-enqueue-and-refusals | shipped (PR 871) | `ci.merge` and `ci.enqueue` bound to the head, `ci.queue-membership`, the closed refusal class of twelve |
| PLAN-PV-04-ci-checks-and-remaining-operations | staged | `ci.checks` with completeness, `ci.pr-create` with the body edit, `ci.pr-find`, `ci.pr-close` and `ci.cancel-run`, the conformance guard with the closed `unsupported` answer, and the retirement of the package |
| PLAN-PV-11-ci-queue-state-and-refusal-corrections | staged | The fix plan for the defects the analyses of PV-02 and PV-03 found in the merged code: the queue state of a pull request that left the queue, GitLab's `behind` answer, the two mis-mapped refusal rows and the evidence statements; depends on PLAN-PV-03; runs before PLAN-PV-04, never beside it (operator 2026-12-12) |
| PLAN-PV-05-forgejo-provider | staged | The module `pm-provider-forgejo`: issue source, pull-request read, `ci.pr-observe` with `behind`, the host probe, the closed lists by evidence |
| PLAN-PV-06-github-code-scanning | staged | The adapter `github-code-scanning`: the configuration key, the reads, status and issues (rule id as `Finding.ruleId`; waits on PLAN-CL-51 D1), the dismissal |
| PLAN-PV-07-granted-provider-reads | staged | `ci.org-repos`, `ci.code-search`, `ci.repo-file`, `ci.labels` with completeness and the rate limit |
| PLAN-PV-08-provider-completeness | staged | Forgejo's merge, checks, create, find, close and granted reads, the `ci_provider` registration and derivation, the GitHub CLI variant `GhCommands` |
| PLAN-PV-17-forgejo-corrections | staged | The Forgejo create reads open pull requests only, a `409` merge answer is classified by the follow-up read, the three host probes are proven on their production factories |
| PLAN-PV-18-github-corrections | staged | Code scanning on an empty CI read, the close comment read and the `Link` guard, the observation document test and the permission record, the duplicate `core-config/014`, the dead close outcome |
| PLAN-PV-19-findings-responder-outcome | staged | `FindingResponder.respond` returns the provider-neutral `Transmission`; the adapter answers it and loses `Dismissal` and the public `transmit`; depends on PLAN-PV-18 |

## Sequencing and Surface Notes

- Hard order (`Depends on:`): PLAN-PV-02 first, then PLAN-PV-03, then PLAN-PV-04; PLAN-PV-05, PLAN-PV-06 and PLAN-PV-07 after PLAN-PV-04 (Forgejo answers the operations PV-03 and PV-04 add with PV-04's closed `unsupported` answer; code scanning reads the check completeness of `ci.checks`; the granted reads share the hot files); PLAN-PV-08 after PLAN-PV-05 and PLAN-PV-07 (and PLAN-PV-06, whose code-scanning reads its `GhCommands` vectors cover). PLAN-PV-06 also waits outside the epic on PLAN-CL-51 D1 (`Finding.ruleId`), which holds its emit (providers grilling Q1, 2026-12-11). Emit order with scope 2: PV-01 with PV-02, PV-03 with PV-09, PV-04 alone, then PV-05 and PV-07 one at a time, PV-06 after CL-51 D1, PV-08 last.
- PLAN-PV-11 (a fix plan, operator 2026-12-12) runs between PLAN-PV-03 and PLAN-PV-04 and never beside either: it edits the same provider classes, the refusal table and ADRs `provider-ci/014`, `016`, `017`; PLAN-PV-04 now names it in its dependencies.
- Hot shared files, which the disjointness gate will see: `CiProvider.java`, `GitHubCiProvider.java`, `GitLabCiProvider.java`, `GitHubClient.java`, `GitLabClient.java` and `GitHubOperation.java` are edited by PLAN-PV-02, PLAN-PV-03, PLAN-PV-04 and PLAN-PV-07, and the two GitHub files by PLAN-PV-06. The workstream is a chain on these files: with the epic's parallelization scope of 2 the useful pairs are one plan of this workstream beside PLAN-PV-01, or PLAN-PV-05 (a new module, disjoint except for bookkeeping) beside one CI plan; PLAN-PV-03 and PLAN-PV-04 must not run together; PLAN-PV-07 follows PLAN-PV-04 (a hard edge since 2026-12-11).
- Shared bookkeeping, treated as expected by R19: `doc/Traceability.adoc`, `doc/plans/README.adoc`, the ADR directory of `pm-provider-ci` (numbers renumbered against `origin/main`, R11).
- Package files: `doc/plans/ci-contract-finalize-operations.adoc` is edited by PLAN-PV-02 and PLAN-PV-04 and retired by PLAN-PV-04 only when PLAN-CL-18 (the CI-wait record) has landed; otherwise PLAN-PV-04 leaves its remainder and PLAN-CL-18 carries a conditional retirement line (owed in the closure epic).
- Operator decisions: the App permission for code scanning (`security_events` read and write, PLAN-PV-06) and the findings contract for Forgejo pull-request reviews (out, PLAN-PV-05) are settled. Open work without a plan: Forgejo's finalize operations and granted reads, the GitHub CLI variant, the registration and derivation of the `ci_provider` fact.
