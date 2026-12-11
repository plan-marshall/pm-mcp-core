# pm-mcp-core providers and git contract

epic: pm-mcp-core-providers

> Hand-written narrative only. START HERE and the Ordered Queue are generated into `queue-view.md`; nothing generated is pasted here. The ledger files are the machine authority.

## Vision

This epic builds the provider side of pm-mcp-core, all of it inside `pm-providers/*`:
- The operations of the git contract that the build chain and the change map need: `git.status` with ignored files, merge-base, and tree listing.
- The CI contract operations of the package `ci-contract-finalize-operations`: the operation list, `ci.pr-observe`, merge/enqueue/queue membership, the refusal class and `ci.checks`.
- The Forgejo provider.
- The GitHub code-scanning analysis provider.
- The granted provider reads of `access-grants`.

It runs in parallel with the closure epic `pm-mcp-core-closure` and the architecture epic `pm-mcp-core-architecture`. The analysis, the old → new register and the operator's decision are in `../pm-mcp-core-closure/restructure/`. The epic is done when its packages' rows are `done`, or `blocked` on a named outside dependency, and its owed-outside items are placed in the closure epic's register.

## Queue annotations

- **Lane and land:** every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-NN-<slug>.md`). The ledger is landed before an emit. `parallelization_scope` is 2.
- **Gates for other epics.** Several plans of the sibling epics wait on plans here (R23), so these go first:
  - PLAN-PV-01 (the git contract operations) gates AR-05, AR-10 and AR-11, and CL-49.
  - PLAN-PV-02 to 04 (the CI operations) gate CL-12, CL-55 and CL-56, and AR-11.

## Decisions

- 2026-12-11 — **Closure grilling pass 3** (operator answer I4, `pm-mcp-core-closure/restructure/decisions-2026-12-10.md` § grilling pass 3): PLAN-PV-02 adds the pull request's `author` member (the forge login) and reports the login of the operator's credential (verify first whether `ci.whoami`'s `Identity` already serves it). Consumers: PLAN-CL-59 D3 and PLAN-CL-60 D5, which take both through ports and do not hold their emit on it. No new deliverable; PV-02 stays at 3.
- 2026-12-10 — **Epic created** as the providers part of the split of `pm-mcp-core-m2-m4-v2` (operator: "Main + providers + architecture"; scope 2, profile `default`). It carries PLAN-V2-298 and PLAN-V2-72 (7 old deliverables), plus new work: the git contract operations no package owned, github-code-scanning (security-audit-and-code-scanning T4) and the granted provider reads (access-grants T5). The standing rules are s1 (`standing-rules.md`, identical in the three epics).

## Open Defects

- None.

## Watches

- The findings-contract half of the Forgejo provider has no reference implementation in any provider here. PLAN-PV-05 decides at its outline whether that half belongs here or to the assembly.
