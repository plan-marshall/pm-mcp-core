# pm-mcp-core providers and git contract

epic: pm-mcp-core-providers

> Hand-written narrative only. START HERE and the Ordered Queue are generated into `queue-view.md`; nothing generated is pasted here. The ledger files are the machine authority.

## Vision

This epic builds the provider side of pm-mcp-core, all of it inside `pm-providers/*`:
- The operations of the git contract that the build chain and the change map need: `git.status` with ignored files, merge-base, tree listing and blame (PLAN-PV-01), and the trial merge, the diff hunks, the path-limited log, the capture snapshot commit and the capture ref write (PLAN-PV-09, five operations).
- The CI contract operations of the package `ci-contract-finalize-operations`: the operation list, `ci.pr-observe`, merge/enqueue/queue membership, the refusal class and `ci.checks`.
- The Forgejo provider.
- The GitHub code-scanning analysis provider.
- The granted provider reads of `access-grants`.

It runs in parallel with the closure epic `pm-mcp-core-closure` and the architecture epic `pm-mcp-core-architecture`. The analysis, the old → new register and the operator's decision are in `../pm-mcp-core-closure/restructure/`. The epic is done when its packages' rows are `done`, or `blocked` on a named outside dependency, and its owed-outside items are placed in the closure epic's register.

## Queue annotations

- **Lane and land:** every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-NN-<slug>.md`). The ledger is landed before an emit. `parallelization_scope` is 2.
- **Gates for other epics.** Several plans of the sibling epics wait on plans here (R23), so these go first. A wait names the adapter that unblocks a consumer; it holds no emit (H1):
  - PLAN-PV-01 (the git contract operations) unblocks AR-05, AR-10 and AR-11, and CL-49. PLAN-PV-09 unblocks CL-43, CL-84 and CL-85, and its D4 (the capture snapshot and ref) unblocks the adapter of CL-82 D3's port (a wait that holds no emit); it depends on PLAN-PV-01 D2, which owns `resolveCommit`, the path rule and `NO_COMMON_ANCESTOR`.
  - PLAN-PV-02 to 04 (the CI operations) unblock CL-12, CL-55 and CL-56, and AR-11. PLAN-PV-04 D5 adds `ci.pr-close` and `ci.cancel-run`, which CL-16 and CL-19 consume.
- **Order inside WS-02.** PV-02, then PV-03, then PV-04 (PV-03 and PV-04 never run together); PV-05, PV-06 and PV-07 follow PV-04; PV-08 follows PV-05 and PV-07 (and PV-06, whose code-scanning reads its `GhCommands` vectors cover). PV-06 additionally waits outside the epic on PLAN-CL-51 D1 (the `Finding.ruleId` member), and that wait holds its emit.
- **Emit order (scope 2, providers grilling 2026-12-11):** PV-01 with PV-02; then PV-03 with PV-09; then PV-04 alone; then PV-05 and PV-07 one at a time (or PV-05 beside one CI plan); PV-06 only after PLAN-CL-51 D1 has landed; PV-08 last. PV-03 and PV-04 never pair.

## Decisions

- 2026-12-11 — **Providers grilling, round 3** (operator, answers `Q1: a, Q2: A`; auto-decide at 70% and over): (Q1) PLAN-PV-06 carries the code-scanning rule id as `Finding.ruleId = "<tool>/<rule>"` (PLAN-CL-51 D1 adds the member) and leaves `providerRef.issueKey` as the alert number; this replaces the earlier `providerRef` carrier, which has no slot for a rule id, and PLAN-CL-51 D1 becomes a wait outside this epic that holds PV-06's emit. (Q2) PLAN-PV-08 stays one plan of five deliverables, no split. Decided without asking: the four Open Defects below are folded into the plans; PV-05 and PV-08 name PV-04's deliverables as D4 (`ci.pr-close`, `ci.cancel-run`) and D5(b) (the closed `unsupported` answer); the stale `820d9a5c` and `d9f4aa11` hashes in PV-02 to PV-08 are now `5e1cef34`; PV-04's conditional retirement of the package stays; the emit order above. **Status 2026-12-11 (later):** CL-16, CL-19 and CL-56 now say deliverable 4 (done in the closure epic); the rest (CL-18's conditional retirement line with its surface entries, and CL-43 and CL-85 naming PLAN-PV-09 as a non-holding wait) was applied to those three closure specs on the operator's word (uncommitted in the closure tree); the inbox finding `providers-orchestrator-001.md` that carried it is archived. Nothing of the sibling wording is owed any more. Originally owed in the sibling epics (not edited here): CL-16 and CL-19 (and the `PLAN-PV-04 deliverable 5` wording of CL-56 line 31) call `ci.pr-close` and `ci.cancel-run` "PV-04 deliverable 5", it is deliverable 4; CL-19's line that no provider plan names a cancel-run; CL-18 gets PV-04's conditional retirement line (its "each deletes only its own task" stays true only for PV-02 and PV-03); CL-43 and CL-85 do not name PV-09 under `Waits outside this epic`, and CL-82 D3 names PV-09 D4 only as an owed adapter.
- 2026-12-11 — **Providers grilling** (operator, rounds 1–2, auto-decide at 70% and over): 15 open questions answered as recommended; Q1 option B: the native trial merge of PLAN-PV-09 detects renames (post-processes the recursive merger's delete/modify conflicts with `RenameDetector`, 50% / limit 7000, no directory renames). Settled into the nine plans: PV-02 `author` required and ADR 005 amended for a shared observation table; PV-03 head-moved and not-mergeable are OK-valued, a follow-up read classifies an ambiguous refusal; PV-04 defines the closed `unsupported` answer, splits the conformance test and retires the package only after CL-18; PV-05 follows PV-04; PV-06 follows PV-04 and takes `security_events` read and write; PV-07 org grants omit `repositories`; PV-08 asks all three host probes and registers `ci_provider` through a spec constant, with no `pm-core` edit. Owed in the sibling epics: see the decision log of 2026-12-11.
- 2026-12-11 — **Closure grilling pass 3** (operator answer I4, `pm-mcp-core-closure/restructure/decisions-2026-12-10.md` § grilling pass 3): PLAN-PV-02 adds the pull request's `author` member (the forge login) and reports the login of the operator's credential (verify first whether `ci.whoami`'s `Identity` already serves it). Consumers: PLAN-CL-59 D3 and PLAN-CL-60 D5, which take both through ports and do not hold their emit on it. No new deliverable; PV-02 stays at 3.
- 2026-12-10 — **Epic created** as the providers part of the split of `pm-mcp-core-m2-m4-v2` (operator: "Main + providers + architecture"; scope 2, profile `default`). It carries PLAN-V2-298 and PLAN-V2-72 (7 old deliverables), plus new work: the git contract operations no package owned, github-code-scanning (security-audit-and-code-scanning T4) and the granted provider reads (access-grants T5). The standing rules are s1 (`standing-rules.md`, identical in the three epics).

## Open Defects

- 2026-12-11 — **Pass-4 read-only audit** (orchestrator `analyze`, commit `34da4f75a`; each point below re-read at its line). The pass holds: the dependency graphs are acyclic, every providers spec has one leading `- Depends on:` bullet and at most 5 deliverables, and of 40 groups of citations checked against `main` none was wrong except one off-by-one line (classes the plans create were not counted as errors). **FOLDED into the plans on 2026-12-11 (providers grilling round 3, uncommitted): all four points below are applied (PV-09 owner wording and the five operations with their five ADRs, the PV-01 first-lander wording, the hashes, the PV-06 citation); the list is kept as the record.** The sibling-epic wording (CL-43, CL-85) stays owed in the closure epic.
  - PV-09:69 says PLAN-CL-82 D3 and PLAN-CL-87 D4 "call deliverable 4's operations". CL-82 D3 takes `snapshot_sha` as a value and writes the ref through a `pm-core` port, and the adapter over D4's operation is owed to the assembly (CL-82, G-7); CL-87 D4 calls no git operation. PV-09:144 ("each names this plan under `Waits outside this epic`") is untrue for CL-43 (`none`) and CL-85 (`none that holds the emit`).
  - PV-09:33 ("all four operations"), :47 ("three operations (with the snapshot)") and :126-130 (no ADR for D4) disagree; there are five operations. This `epic.md` and WS-01 do not name D4 or CL-82 as a consumer.
  - PV-01:38, :51 and :75 allow PV-09 to land first and carry `resolveCommit`, but PV-09 depends on PV-01 and reuses it.
  - PV-02 to PV-08 still cite `820d9a5c` as the head they fail at; PV-01 and PV-09 moved to `5e1cef34`. PV-06:92 cites `FindingSchemaParityTest.java:143`; the quoted text is at `:144`.

## Watches

- None. (The findings-contract half of the Forgejo provider was decided on 2026-12-11: it stays out; the contradicting line of `module-structure.adoc` is owed to the documentation repository.)
