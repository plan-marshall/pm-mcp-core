# Landing Analysis: PLAN-CL-68 — Lesson lifecycle maintenance, retention sweep, operator acts and the stalled population

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
pr: #1132 (merged by the merge queue as 498a7fee207d5fc121282e7a0e999150e02c1117, 2026-12-21)

> Landing record for PLAN-CL-68, a runbook-lane run (sender `rb-cl-68-lesson-lifecycle-maintenance-and-acts`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1132 merged; the merge is 41 files. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane).
- Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:clear`. Lane: `deliverables_done=4` of 5. The leaf's reading: **all five are shipped**; the lane's "not done" is the unreachable "fails at `83d41e9e2`" clause of D5 (the behaviour was already there), reported honestly. Sonar, the failing-first runs and the "two `AsciidocLinkCheckerTest` failures are environment-dependent" claim are the lane's own, **not re-verified**.

## Surface delta (declared 27, realized 41)

`expansion_detected`: 18 added, 4 declared paths not in the merge. **None of the omissions matters:** `LessonCodec.java` (a blank body already decodes as readable, `LessonStore.java:866-868`), `LessonResolution.java` (read only), `UpstreamRelease.java` (D5(c) was already satisfied at the base, and ADR `core-store/136` says so), `PeriodicSweep.java` (steps are a constructor-injected list; the registration in the assembly is an owed-outside row).

Added (18): additive `ScopeIntegrity.rebaseline(..., expectedCurrent, owed)` overload (the old overload delegates unchanged), additive `AuditEvent` members, six `LessonStore` members widened from private to package-private (no logic change), builder baselines, `PeriodicSweepTest` and `SweepRunTest` (new step), ADRs `core-store/136-139` and `runtime-start/035` (new; **numbers unique**, the older duplicates 104, 121, 126, 127, 131, 132 and 133 are untouched), edits to ADRs 067, 079, 133, 134, one specification file, `owed-outside.adoc`, `start-from-clients.adoc` and one `Traceability.adoc` hunk. **No gate rewrite of a foreign file changed behaviour.**

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 maintenance submits (merge, supersede, retire, routing) | shipped | `LessonMaintenance.merge` `:260-323` checks all before staging; `supersede` `:339-371`; `retire` `:394-420` refuses merged and superseded; `runRouting` `:447-476` is a no-op on unchanged input |
| D2 retention sweep of retired lesson bodies | shipped | `RetiredLessonBodiesSweep` selection `:224-238`; the boundary is tested at N-1 s, N and N+1 s (`…SweepTest.java:197-236`); one journaled transaction per removal |
| D3 operator acts (`accept-edit`, retire-unreadable, release-stale-claim) | shipped | `acceptEdit` `:176-205` compares the confirmed digest under the lock and writes the `lesson_rebaselined` audit record; `retireUnreadable` `:227-301` keeps the original bytes verbatim and refuses non-UTF-8 |
| D4 `stalled_lessons` population | shipped | `StalledLessons.population` `:129-159`: `RESOLVED`, `ROOT_ABSENT`, `ROOT_UNREADABLE` discriminator |
| D5 recurrence of an `upstream_pending` lesson and the releasable duplicate pair | shipped | `ArchConstraintRecurrence.matches` `:251-255` accepts active or upstream_pending, never retired; the duplicate refusal names the other lesson and retired ones are excluded (`UpstreamRelease.java:174`); one ADR (`136`) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`), reading at `498a7fee2`. **No major**, so no re-read was owed.
- **Verdict:** layer 1 consistent (two stale rationale clauses); layer 2 shipped; layer 3 no major (10 minor). **No blocker**; the new classes have no production caller yet.

### Layer 1

- **L1-1 (minor)** D5's Done-when "fails at `83d41e9e2`: both stay refused" is false: `UpstreamRelease.java:174` is byte-identical at both commits. D4's "`claims()` returns unreadable ids unseparated" is also false at the base (`LessonStore.Claims(claimed, unreadable)` exists).
- **L1-2 (minor)** D5 keys the match on (component, rule); code, ADR 134 and the `store-schemas/10` Recurrence text key on the **rule alone** (see L3-5).

### Layer 3 — minor findings

- **L3-1** `StalledLessons.java:162-196`: the unlocked `store.list()` can return a tampered lesson as `FOUND`/`DIGEST_UNVERIFIED`; `entryOf` never checks integrity and the `StoreTampered` arm (`:194`) is dead for `list()`; a tampered unreadable lesson is labelled `PRESENT_UNREADABLE` yet `retireUnreadable` (`:256-261`) refuses it as `store_tampered`.
- **L3-2** `LessonStore.endClaimApplied` `:583-594` against the sweep: a retired lesson whose body was swept resolves `EmptyShell`, so a repeated plan-end recovery returns `Unavailable(empty_shell)` rather than the idempotent `Retired` its Javadoc promises. With the default `retired_lesson_bodies_days = 0` (`CleanupSettings.java:89`) the window is one sweep period.
- **L3-3** `LessonOperatorActs.releaseStaleClaim` `:315-335` releases the claim of any found lesson for the given plan and never checks the plan has ended (`StalledLessons.planEnded` exists); the wiring must gate it.
- **L3-4** `LessonOperatorActs.java:298,:327` log INFO at staging time, before the caller commits.
- **L3-5** `ArchConstraintRecurrence.java:251-255` keys on the rule alone: an add for another component with the same rule reinforces component A's `upstream_pending` lesson and creates none. Already so for active lessons; **needs a spec decision, not a code fix here**.
- **L3-6** `RetiredLessonBodiesSweep.list` `:115-123` returns an empty list on a refusal (a bare zero), while `run` reports failed; one candidate's fault aborts the rest (`:155-158`).
- **L3-7** `StalledLessons.raw` `:217` decodes lossily; the screening of the bytes is owed outside.
- **L3-8** `LessonMaintenance.runRouting` `:459-486` identifies a delta by (key, id); a key change on the same id is not reported.
- **L3-9** `PeriodicSweep.java` class Javadoc "nothing is removed by time" is stale beside the retention steps.
- **L3-10** `StalledLessons.planEnded` `:198-210`: an absent plan status counts as ended; an invalid plan id counts as not ended; untested.
- **Unverified:** the deleted watch items PM-WATCH-STORE-14, -16 and -34: not every guard clause was confirmed to be asserted by a test.

### Done-when clauses without an asserting test

D2 "never touches a claimed lesson" is tested on an active lesson only (the retired-and-claimed branch `:231` is untested); D2's default of 0 days is untested; D4 has no tampered-lesson-with-a-claim test; D5's "fails at base" cannot be shown (mutation-after only).

### Conformance

Deviates: R10 for the clauses above. Conforms: refusal paths stage nothing, the acts are idempotent, the sweep is journaled, ADR numbers unique, no dependency change.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`.

## Routing

No major, so no deliverable is staged. The minors stay in this record; L3-5 (the match key: rule alone or component and rule) is the one that needs the operator's call and goes to `handle-open`.
