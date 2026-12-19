envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-providers
epic=pm-mcp-core-closure
kind=finding
created=2026-12-19T09:53:30Z

# Leads from the epic pm-mcp-core-providers, for the closing register

The epic `pm-mcp-core-providers` is finished on its code side (PLAN-PV-17, -18 and -19 shipped on 2026-12-18 and 2026-12-19; PLAN-PV-20 retired unbuilt). These landing minors and owed-outside items are handed over for the register (R22 point 7, R24). Each is a lead the sender read, not a fact the receiver may skip re-reading.

## 1. `pm-runtime` branch coverage reads 0.79 locally (environment lead)

- Three runbook lanes (PLAN-PV-17, PLAN-PV-18, PLAN-PV-19) each report that `verify -Pcoverage` fails on the untouched `pm-runtime` module at branch coverage 0.79 against the 80% minimum; CI and Sonar were green on every merge head.
- It cost PLAN-PV-18 a done-when clause (D5), recorded as L2-3 in `landings/PLAN-PV-18.md` of that epic.
- NOT re-run by the sender: the orchestrator runs no implementation builds. First step for an owner is to confirm the figure on a clean checkout; it may be local to the lanes' macOS host.

## 2. `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` fails on one lane host (environment lead)

- PLAN-PV-19's lane saw `ALREADY_EXISTS` twice on its host in `pm-provider-git` (an untouched module); it passes in CI on the same head. Not re-run by the sender.

## 3. Landing minors of this epic, not placed in any plan

- PLAN-PV-18 L3-1: the code scanning issue read takes the whole `ci.prObserve` only for `baseBranch` (`GitHubCodeScanningProvider:319`, `:372`; `GitHubCiProvider:339-342`), so a failure of the unrelated rules request fails the issue read (fail-closed, a retry recovers).
- PLAN-PV-18 L3-2: a required check not yet reported, or more than 100 contexts, answers `blocked` where the old rollup read said `checks_pending`; waits for a recorded live GitHub response.
- PLAN-PV-17 L3-1: `ForgejoCiProvider.refusalOfHead` reads a Forgejo merge `409` with an unclassified text and an unchanged head as `conflict`; the forge's text is unrecorded (ADR `provider-forgejo/003` lists it as an assumption).
- PLAN-PV-19 L1-1: `Transmission` refuses a refusal outcome with no reason, while `Finding.java:193-195` accepts it; `Finding` was left unchanged as out of scope (ADR `core-findings/007`).

## 4. Owed outside this repository (R24)

- `git-document-repository`: a credential member on `GitFetchCommitInput` (`RepositoryOperations.java:225` at `673930d`), without which a pinned fetch cannot carry one; the retired PLAN-PV-20 spec (`plans/archive/PLAN-PV-20-git-fetch-at-a-pin-credential.md` of the sender's epic) is the starting point once it exists.
- `plan-marshall-mcp` (the assembly's live run): recorded live responses for Forgejo merge/list/comment/status wire shapes and the merge `409`; a second GitLab instance for the `x-gitlab-meta` rule (one instance, `gitlab.com`, is recorded); GitHub `isRequired` and the first-instance rule's analyses query (`ref=<head sha>`); a project with `squash_option: always` for the GitLab `squash=false` case.
- `plan-marshall-mcp` (R24, PLAN-PV-19): write the returned `Transmission` into the finding's `transmitOutcome` and `transmitReason` and register the responder.

Where each item stands is in the sender's `epic.md` (Open Defects and Watches) and `landings/`.
