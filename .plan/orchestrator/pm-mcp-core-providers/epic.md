# pm-mcp-core providers and git contract

epic: pm-mcp-core-providers

> Hand-written narrative only. START HERE and the Ordered Queue are generated into `queue-view.md`; nothing generated is pasted here. The ledger files are the machine authority.

## Vision

This epic builds the provider side of pm-mcp-core, all of it inside `pm-providers/*`:
- The operations of the git contract that the build chain and the change map need: `git.status` with ignored files, merge-base, tree listing and blame (PLAN-PV-01), and the trial merge, the diff hunks and the path-limited log (PLAN-PV-09).
- The CI contract operations of the package `ci-contract-finalize-operations`: the operation list, `ci.pr-observe`, merge/enqueue/queue membership, the refusal class and `ci.checks`.
- The Forgejo provider.
- The GitHub code-scanning analysis provider.
- The granted provider reads of `access-grants`.

It runs in parallel with the closure epic `pm-mcp-core-closure` and the architecture epic `pm-mcp-core-architecture`. The analysis, the old → new register and the operator's decision are in `../pm-mcp-core-closure/restructure/`. The epic is done when its packages' rows are `done`, or `blocked` on a named outside dependency, and its owed-outside items are placed in the closure epic's register.

## Queue annotations

- **Lane and land:** every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-NN-<slug>.md`). The ledger is landed before an emit. `parallelization_scope` is 2.
- **Gates for other epics.** Several plans of the sibling epics wait on plans here (R23), so these go first. A wait names the adapter that unblocks a consumer; it holds no emit (H1):
  - PLAN-PV-01 (the git contract operations) unblocks AR-05, AR-10 and AR-11, and CL-49. PLAN-PV-09 unblocks CL-43, CL-84 and CL-85; it depends on PLAN-PV-01 D2.
  - PLAN-PV-02 to 04 (the CI operations) unblock CL-12, CL-55 and CL-56, and AR-11. PLAN-PV-04 D5 adds `ci.pr-close` and `ci.cancel-run`, which CL-16 and CL-19 consume.
- **Order inside WS-02.** PV-02, then PV-03, then PV-04 (PV-03 and PV-04 never run together); PV-05, PV-06 and PV-07 follow PV-04; PV-08 follows PV-05 and PV-07.

## Decisions

- 2026-12-11 — **Providers grilling** (operator, rounds 1–2, auto-decide at 70% and over): 15 open questions answered as recommended; Q1 option B: the native trial merge of PLAN-PV-09 detects renames (post-processes the recursive merger's delete/modify conflicts with `RenameDetector`, 50% / limit 7000, no directory renames). Settled into the nine plans: PV-02 `author` required and ADR 005 amended for a shared observation table; PV-03 head-moved and not-mergeable are OK-valued, a follow-up read classifies an ambiguous refusal; PV-04 defines the closed `unsupported` answer, splits the conformance test and retires the package only after CL-18; PV-05 follows PV-04; PV-06 follows PV-04 and takes `security_events` read and write; PV-07 org grants omit `repositories`; PV-08 asks all three host probes and registers `ci_provider` through a spec constant, with no `pm-core` edit. Owed in the sibling epics: see the decision log of 2026-12-11.
- 2026-12-11 — **Closure grilling pass 3** (operator answer I4, `pm-mcp-core-closure/restructure/decisions-2026-12-10.md` § grilling pass 3): PLAN-PV-02 adds the pull request's `author` member (the forge login) and reports the login of the operator's credential (verify first whether `ci.whoami`'s `Identity` already serves it). Consumers: PLAN-CL-59 D3 and PLAN-CL-60 D5, which take both through ports and do not hold their emit on it. No new deliverable; PV-02 stays at 3.
- 2026-12-10 — **Epic created** as the providers part of the split of `pm-mcp-core-m2-m4-v2` (operator: "Main + providers + architecture"; scope 2, profile `default`). It carries PLAN-V2-298 and PLAN-V2-72 (7 old deliverables), plus new work: the git contract operations no package owned, github-code-scanning (security-audit-and-code-scanning T4) and the granted provider reads (access-grants T5). The standing rules are s1 (`standing-rules.md`, identical in the three epics).

## Open Defects

- None.

## Watches

- None. (The findings-contract half of the Forgejo provider was decided on 2026-12-11: it stays out; the contradicting line of `module-structure.adoc` is owed to the documentation repository.)
