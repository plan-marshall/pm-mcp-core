# Landing Analysis: PLAN-V2-198 — the persisted git-metadata baseline (shipped at four of six: D1, D3, D4, D6 met; D2 and D5 "not met as written" for evidence reasons; one layer-3 blocker in the advance half, several majors)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #774 (merge commit `8b5916379`, 2026-12-06)

> Landing record, written by the `analyze` verb on 2026-12-07 (thirtieth pass) from the lane's landing message
> `rb-v2-198-git-baseline-decision-001` (a lead, not a fact; `total_tokens` and `plugin_version` unknown, so the
> landing-check reports it incomplete), the merged change `8b5916379`, the review numbers re-read through
> `runbook_lane review-gate --pr-number 774` (0 unresolved threads, 0 body findings, `merge_allowed: true`: equal to the
> landing) and one read-only three-layer leaf. The orchestrator re-read the digest scanner and the advance at the merge
> commit and ran `git config -f <scratch file> --list` on the same-line header text (below). Main has no later change to the
> guard, digest, runner, proxy or store files. The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`.
> No build, test or mutation run was repeated here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the decision and ADR `runtime-job/026` | met | operator choice "4" of 2026-11-28 recorded; commit `5c7703f2c` is the branch's first |
| D2 the implementation, test first | **partly** | the persistence half is sound and tested; the advance half has the defects of L3-1 and L3-2; the order is `mutation-after`; the "fails at 3ba79c4f" run is not produced; the PR body cites a test that does not exist (`shouldNotAdvanceAPartThePushCannotChange`; the file has `shouldNotAdvanceAConfigurationEntryOutsideTheBranchSections`, `GitMetadataGuardTest.java:378`); five new guard tests have no cited id |
| D3 the documents | **partly** | guide, specification part 02, `store-schemas/10`, PM-WATCH-JOB-48, Traceability, the package file and the ADR 019 note are present; the `git-metadata/` entry of `filesystem-layout/03-project-store.adoc` and a section of `core-store.adoc` are absent; the guide, the watch and ADR 026's Decision say "a worker's write between the pre-check and the advance stays a difference", which the code contradicts |
| D4 the three git-metadata points | met | matched fail-closed control for the tolerated stale record; the `PM_RUNTIME-153` assertion is still substring-style (minor) |
| D5 the PLAN-V2-149 closeout | partly | the CIDR cells share two log ids (as the lane says), Teredo has no matched public control, the `getHostName()` mutation at `DIRECT_CONNECTOR` is not reachable by `connectorIsHandedTheCheckedAddress` |
| D6 the colon-text lookup | met | the premise is refuted by the lane's run (no platform lookup for a colon text); the 130-line IPv6 parser (`WorkerEgressProxy.java:577-690`) stands as defence in depth and reads sound |

The lane's count (4 of 6 done) is the right order of magnitude; the analysis reads D2 and D3 as partly met on the code, not only on the evidence.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`).

### Layer 1 — Specified

- L1-1 (minor) the "fails at `3ba79c4f`" run is not produced (reported by the lane; not evidenced).
- L1-2 (minor) the PR body cites a test that does not exist; five new guard tests carry no log id.
- L1-3 (minor) layout entry and `core-store.adoc` section absent (D3).
- L1-4 (minor) Teredo has no matched public control (D5).
- L1-5 (minor) the spec's hypothesis that limiting the advance by the job's argv suffices is refuted by the code (L3-2).

### Layer 2 — Implemented

- L2-1 **major** no test fails when the per-project monitor is removed (`GitMetadataGuard.java:85`, `synchronized` at `:106`, `:168`, `:196`); the lane's answer to the bot's lost-update thread is untested.
- L2-2 **major** the `settled.fate() != Fate.SUCCEEDED` gate (`SubprocessJobRunner.java:1889`) has no test: removing it keeps every test green though D2 and ADR 026 name "ended succeeded" as the trigger.
- L2-3 (minor) untested branches: the advance when `current` is unreadable (`:204`), `acceptedUnreadable` (`:118-122`), an advance while held by `unwritten` (`:197`), `rebaseline` as the exit from a torn document.
- L2-4 **major** the negative controls cover a standalone `[core]` header, a rewritten part and a hook written by the job script; no test of a same-line header or of a new part inside the target worktree set.
- L2-5 (minor) `connectorIsHandedTheCheckedAddress` injects its own connector; the `lookups()` assertions of `colonTextIsNoLiteral` and `validLiteralStillParsed` cannot fail; `RecordingResolverProvider` is a new hand-written double outside ADR `doc/adr/026`'s closed list and its service file lands in the `pm-runtime:tests` JAR the assembly consumes whole.
- L2-6 (minor) the baseline schema parity compares constants only.
- L2-7 (minor) whitespace-only reindents of `CredentialLocationsTest` and `RoleAssignmentValueBuilderContractTest` are gate rewrites outside the plan.

### Layer 3 — Correct

- L3-1 **blocker (security, re-verified by the orchestrator)** `GitMetadataDigest.withoutBranchSections` (`:182-195`) matches a header with `SECTION` (`:95`, `^\s*\[([^\]]+)](.*)$`), takes `inBranch` from the first header of the line and drops every following line until the next line-leading header. Git parses the rest of the line: `git config -f <scratch> --list` on `[branch "x"] [core]` plus `fsmonitor = /tmp/evil` printed `core.fsmonitor=/tmp/evil` (orchestrator run, 2026-12-07). A worker that can write `.git/config` appends exactly that during a server `git push` job; the `#stable` part stays equal; `advancedConfigurationParts` (`GitMetadataGuard.java:234-247`) takes the whole file; `core.fsmonitor`, `core.hooksPath`, `core.sshCommand`, `credential.helper` and `remote.*.url` are blessed and the next server `git` job runs attacker code outside confinement. The same holds for each worktree's `config.worktree`. The include scanner of the same file does scan a line's remainder, so the inconsistency is inside the class. Where the confinement is absent (`guard: none`) the guard is the only defence.
- L3-2 **major** `advancedWorktreeParts` (`:220-231`) takes every name of the target set that is in `current` and not in the baseline; for a `worktree add` the new `.git/worktrees/<name>/{gitdir,commondir,config.worktree}` are all new, so a worker-written `commondir` or `config.worktree` is blessed and a later `git` run in that worktree reads the worker's config and hooks. The negative control protects only parts outside the set.
- L3-3 (minor to major) branch sections are blessed by design, including a `branch.<n>.remote` or `pushRemote` a worker writes in the window, which can redirect a later argument-less push.
- L3-4 **major (function, fail-closed)** `lastPath` (`SubprocessJobRunner.java:814-824`) takes the last non-dash argument as the worktree path; `worktree add -b <b> <path> <commit-ish>`, `--detach <path> HEAD`, `prune` and `move a b` target a wrong or no path, nothing advances and the false refusal persists for the common create form.
- L3-5 (minor to major) an operator-accepted readable baseline that holds the `unreadable` part is re-written `withheld` by any later successful push or worktree job (`:204-207`).
- L3-6 (minor) `write` (`:253-257`) and `stored` (`:269-275`) swallow the cause and the guard has no logger: a full disk or a torn document reads as `git_metadata_changed` (a security audit record and an integrity hold) and the operator cannot tell a fault from tampering.
- L3-7 (minor) `differences` skips any part named `*#stable` (`GitMetadataDigest.java:240`).
- L3-8 (minor) a stale `TARGET_MISSING` record leaves `commondir` and `config.worktree` undigested while stale; a later `worktree repair`, `move` or `add` that makes it live blesses what a worker prepared.
- L3-9 (minor) the monitor is per guard instance, keyed by `toAbsolutePath().normalize()` (not a real path) with an unbounded map; the cross-process gap is named by the lane. No lock-order problem found in the guard.
- Checked and sound: a torn, foreign or other-version document ends in `StoreRefusal` or `UncheckedIOException`, which become the unreadable verdict, and `verify` and `record` never rewrite it; the store write is an atomic rename with an owner-only file; the advance is gated on kind `GIT`, a git host-tool target and success, and a non-git job never advances; a baseline that is not readable is never advanced; the IPv6 parser (`WorkerEgressProxy.java:577-690`) and the CIDR cells match the code.

**Layer 3 verdict:** one blocker (the same-line header bypass, conditional on git's grammar until the orchestrator ran git: now confirmed), one major (the worktree set), one major in function, several minors. Reported to the operator at once; **staged on the operator's word ("New plan PLAN-V2-271 for 198's defects") as PLAN-V2-271**.

### Conformance to the Project's Own Rules

- Lane rule breaks it reports itself: self-review (step 5) not dispatched, one `sed -i` and one inline `python3` edit of a file where the file tools were prescribed, two harness output files outside the repository read. Not repeated in the epic.
- Sonar: the lane's head read is 0 (`d1fa59236`, after clearing ten findings in `82a6a8707`); the re-read after the merge is `undecidable` (merged pull request; analysis revision `d1fa59236` equals the lane's last stated head): **not re-verified**.
- CodeRabbit: fourteen threads handled, thirteen fixed and one fixed after a re-raise; Sourcery quota-blocked until 2026-12-21.

## Metrics and Anomalies

- `total_tokens` and `plugin_version` unknown (the landing-check lists both missing); `steps` shows `self-review:budget-exhausted`; the lane's build server was unreachable and every build ran in process.
- The lane's `spec_differ=true` (the main checkout's copy of the spec differs from the ledger copy it read) is the known lag of the main checkout.

## Routing and Merge Behavior

Merged through the merge queue as `8b5916379`; the review gate re-read is 0 and 0 with `merge_allowed: true`; the quota-limited required reviewer was handled by the done exemption.

## Reconciliation Actions

- [x] row PLAN-V2-198 transitioned to `shipped`, stamped `pr` 774, `landing`, `plan_marshall_plan_id` `rb-v2-198-git-baseline-decision` (the lane id of the message `sender_id`, matching the earlier by-pattern guess)
- [x] epic.md: the 198 landed entry, the 149 entry, the new Open Defects entry
- [x] message `rb-v2-198-git-baseline-decision-001` archived; pair archived
- [x] the layer-3 blocker and the majors reported to the operator; PLAN-V2-271 staged on the operator's word

## Follow-Ups

- PLAN-V2-271 carries L3-1 to L3-9, L1-2 to L1-4, L2-1 to L2-7 (five deliverables).
- Sonar at the merge head is not re-verified; the cross-process serialisation of two daemons is Deliverable 3(b) of PLAN-V2-271.
