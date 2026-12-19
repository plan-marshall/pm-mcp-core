# Landing Analysis: PLAN-PV-19 — the findings responder answers its transmission

epic: pm-mcp-core-providers
workstream: WS-02
pr: #1088 (https://github.com/plan-marshall/pm-mcp-core/pull/1088), merged at `406755b4df357ee972ffe064b33ba8f64120fd36`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-19-findings-responder-outcome-001.md` (the final report of the runbook lane, `merge_state=merged`), after
> verifying its claims against git and the merged tree. The message is a lead, not a fact. PLAN-PV-19 is the fix plan of
> the design question L1-1 / L3-2 of `landings/PLAN-PV-06.md` (operator, `handle-open` run 3, item 2): two deliverables,
> the only plan of the epic that edits `pm-core` production code.

## Deliverable Fidelity vs Spec

Corroborated: `406755b4d feat(findings): return the transmission from FindingResponder (#1088)` is on `main`; 13 files
(+374/-83). Production files: `FindingResponder`, the new `Transmission`, `package-info` (`pm-core`) and
`GitHubCodeScanningProvider` (`git diff --name-only`, *re-read*); no POM. Lane `runbook`; `guard: none on this harness
(unenforced)`. `deliverables_done=2` of 2.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the contract answers a transmission | shipped | `Transmission(TransmitOutcome outcome, @Nullable TransmitReason reason)` in `de.planmarshall.core.findings`, a two-way invariant (a reason exactly when the outcome is neither `SENT` nor `PENDING`); `FindingResponder.respond` returns it. |
| D2 the adapter answers it; `Dismissal` and the public `transmit` are gone | shipped | `GitHubCodeScanningProvider.respond` returns the `Transmission` on every path (`git diff`, *re-read*: each `new Dismissal(...)` became `new Transmission(...)`); the record `Dismissal` and the public `transmit` are deleted; `transmitReason(Result)` never answers `null`, so no refusal can throw. |
| Done-when | met by form | the base-run criterion is shown by a test-compile failure at `bde9e5ff9` in the message; not re-run here. |
| build, review, Sonar | reported met | CI green at the merge head `fc1fe556e`, Sonar 0 issues; the messages' numbers. |

## Three-Layer Analysis

Layer 3 was read by the orchestrator (no leaf): `Transmission`, `FindingResponder` and the whole adapter diff at `406755b4d`.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | minor (premise) | the spec's hypothesis that `Transmission` can state the `Finding` invariant unchanged was refuted by the lane: `Finding.java:193-195` refuses a reason only for `PENDING`/`SENT` and accepts a refusal with no reason, while `Transmission` refuses both directions (as the Done-when required). The two records now differ on a refusal without a reason; `Finding` was left unchanged (out of scope). Recorded in ADR `core-findings/007`. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | info | the diff has no file beyond the declared surface that the spec did not allow for (13 files, the spec's two modules plus docs and tests). |
| L2-2 | minor, process | the lane reports a killed first `module-tests` build (`execution_failed`, `pm-runtime` fork exit 143) and says it did not ask the operator before later builds re-ran the reactor and did not tag a launch-fault retry. No code consequence. |
| L2-3 | info | local `verify` on the merged head `fc1fe556e` failed twice in `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` (an untouched module), and `verify -Pcoverage` failed on `pm-runtime` at 0.79; CI is green on the same head. Recorded as environment leads in `epic.md`. |

### Layer 3 — Correct

None found. Checked: every refusal path of the adapter returns a `Transmission` with a non-null reason for a
non-`SENT`/`PENDING` outcome (`NOT_SENT` and `SKIPPED_NO_ADDRESS` each with a reason), so the new constructor cannot throw
on a refusal; the only caller of `respond` was the test; `Dismissal` and `transmit` have no user left.

## Conformance

Rules R02-R08, R10-R12, R18-R20, R22, R24 reported kept; no deviation found in the diffs read.

## Metrics

13 files (+374/-83); 2 deliverables; CodeRabbit refused its review three times on quota and reviewed on the fourth try
(one body finding, fixed); Sonar 0.

## Routing

- Owed outside (R24): the assembly writes the returned `Transmission` into the finding's `transmitOutcome` and
  `transmitReason` members and registers the responder.

## Reconciliation

- [x] Queue row `PLAN-PV-19` `running` -> `shipped`, `pr` 1088, `landing` `landings/PLAN-PV-19.md`, `plan_marshall_plan_id`
  `rb-pv-19-findings-responder-outcome`.
- [x] `epic.md` as for PLAN-PV-17 (the Decisions entry covers both).
- [x] Inbox message archived, then `archive-plan PLAN-PV-19` last.

## Follow-Ups

- None placed.
