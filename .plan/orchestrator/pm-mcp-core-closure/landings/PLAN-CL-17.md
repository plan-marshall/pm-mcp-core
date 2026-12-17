# PLAN-CL-17 landing — plan holds

epic: pm-mcp-core-closure
workstream: WS-04
pr: #1008

PR #1008, merge commit `46c5c5340` (squash through the merge queue). Lane plan id: `rb-cl-17-plan-holds`. Eight deliverables (D1 to D5 specified, D6 to D8 appended by the
lane), all reported met. Review gate re-read: 0 unresolved threads, `merge_allowed` true — matches the landing. Sonar: the landing says 0 open at `524dbfb70`; the read is
`undecidable` (`head_revision_unavailable`, merged PR) with `analysis_revision` `524dbfb70`, the revision the lane cites: the 0 is the lane's claim, **not re-verified**. The
landing message was `complete: false` (`total_tokens`, `plugin_version`, a third key; `effort=unknown`; the `model` field carries two models), the R09 recurrence.

Analysis: one read-only level-3 leaf over the merged code (no build), then the orchestrator re-read the main findings at the merge commit.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 hold record and kinds | shipped-as-specified, one test missing | `Hold`, `HoldKind` and their tests trace; the control "paused plan carrying no hold" has no test in `HoldTest` (minor) |
| D2 acts | shipped-as-specified, with residuals | `recycle_worker` takes its generation id from the request, not bound to the presented hold; the re-offer budget is not enforced here (accepted residuals, named by the lane) |
| D3 | shipped-as-specified | acts of `condition`, `held`, `landing_failed` owed in-epic (named by the lane) |
| D4 cancel | shipped-modified | `HoldActs` hands a `PlanCancel` to a new abstract `ScopeEnd.cancelPlan`; `PlanEndActs` classifies under the end lock (safer than the spec's classify-then-hand). The Javadoc of `HoldActs:379` still says it calls `PlanOutcome#classify` (false claim, minor); `abandoned` through `cancelPlan` has no test |
| D5 integrity raisers | **shipped-partial** | the git raiser is wired (`SubprocessJobRunner:2158`); `store_tampered` is raised only by startup recovery (`JournalRollForwardStep`); the `enrolment_tampered` raiser is a `Consumer` seam every in-repo caller fills with a no-op (`EnrolmentCheck:215`). The lane names the enrolment wiring as owed to the assembly |
| D6 fail closed | shipped-as-specified | `StoredScopeIntegrityHold`, `StoredPlanPause` answer true on an unreadable status; the rewritten tests keep the missing-status control (leaf) |
| D7 | shipped-as-specified, by classification | the inventory test checks the `@HeldScopePolicy` annotation on every call; a call annotated CONTINUE that never asks the port still passes |
| D8 | shipped-as-specified | tests pin `from`, arguments and detail; the five mutation failing-run ids are in the narrative only |

Surface delta: 75 realized paths, 51 declared, 37 undeclared, 13 declared not touched. Undeclared and unexplained: eleven files of CL-93's config and catalogue work and
`runtime/config/*` (import and formatting rewrites by the pre-commit gate, no behaviour change; re-read for the CL-93 files at the merge commit), plus `ScopeEnd`, `EpicScopeEnd`,
`EngineStep` and ADR `doc/adr/035` (reworded to the classified sites). The squash merge hides whether the lane committed the rewrites separately.

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf (`orchestrator.analyze`) — reason: a full ship, 75 files, eight deliverables.
- **Verdict:** layer 1 findings (1 major, 1 info refuting); layer 2 findings (2 majors, 4 minors); layer 3 findings (6 minors); 0 blockers.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major) | The spec reduces the `store_tampered` raiser to the recovery-time locked reader; main's specification says every store read inside a transition verifies and raises. An out-of-band edit while the daemon runs raises nothing until the next restart. The narrative does not say so. | checked | refutes | `13-leases-integrity-testing.adoc:42`; callers of `ScopeIntegrity.verifyAll` and `IntegrityBreachRaise` are `JournalRollForwardStep` and the git path only (re-read: no other caller in the production sources) |
| L1-2 (info) | The spec header says five deliverables and its Done-when lists D1 to D5; D6 to D8 were appended. | checked | refutes | spec header |

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| D5 `enrolment_tampered` raiser is only a seam; every in-repo caller passes a no-op lambda (`EnrolmentCheck:215`, re-read; no production caller of `tamperRaise`) | checked, refutes — owed to the assembly (the lane's own residue) |
| D5 accept-edit of a store deleted out of band throws `IllegalArgumentException` out of `act()` (`HoldActs:590` calls `ScopeIntegrity.rebaseline`, which throws for a missing store, re-read at `ScopeIntegrity:219-231`); no test | checked, refutes — **placed** (CL-19 D5) |
| D4 deviation (above), D1 missing control, D7 by classification | checked (minors) |
| refused acts leave no `hold_acted` record while a budget-refused recycle is audited | checked, confirms the lane's own residual |

### Layer 3 — Correct

| Defect | File:line | Effect | Severity |
|--------|-----------|--------|----------|
| accept-edit of a deleted store | `HoldActs.java:590` | `act()` throws, the hold stays, only cancel remains | major (re-read) |
| unreadable status wedges every act | `HoldActs.java:939` | a scope that D6 holds closed has no hold object, so no act, cancel included | minor |
| accept-edit accepts whatever the file holds now | `HoldActs.java:571` | no staleness refusal (the git act has one) | minor |
| an unparseable `status.json` cannot take the breach | `IntegrityBreachRaise.java:142` | recovery stops, no hold exists | minor |
| a Mismatch in a scope without a status document raises nothing and reports nothing | `JournalRollForwardStep.java:169` | silent drop | minor |
| enrolment key absent or HMAC mismatch records the same digests as current | `EnrolmentCheck.java:164` | the operator shown identical facts; a locked keyring would hold every plan | minor |
| the two swallowed `plan.hold_released` failures log nothing | `HoldActs.java:488,505` | no signal | minor |

Not shown by reading: the lock order around `SubprocessJobRunner.raiseGitMetadataChanged`, and the in-memory release dedupe after one hour.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| Optional for absence, never a `@Nullable` return | deviates (minor) | `SubprocessJobRunner.java:2174` `currentGitCause` and `:2224` `hookMode` are private `@Nullable` returns |
| accurate Javadoc | deviates (minor) | `HoldActs:379` |
| dependency rules, `@Builder`, `@UtilityClass`, schema stability, ADRs, EasyMock, no dependency change | conforms (leaf) | |
| logging records, assertion-message lengths, test literals | not_shown_by_reading | |

## Minors kept here

All layer-3 minors above, the D1/D4/D7 minors, the two Optional deviations, the Javadoc link, and the accepted residuals (`recycle_worker` generation binding, refused-act audit asymmetry,
ADR `core-store/122` rollback compatibility) stay in this record. The deferred assembly adapters (`ScopeStepNow`, `StalledWorkerEnd`, `CurrentHold`, `EnrolmentRebaseline`,
`GitBaseline`, the `EnrolmentCheck` raiser, the `ConsultationService` integrity port) are already owed-outside rows.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `unknown`; two models in one `model` field. CI and Sonar claims not visible in a diff.

## Routing and Merge Behavior

`review-gate`: 0 unresolved, `merge_allowed` true (matches). `pr_state: merged`, `merge_commit_sha: 46c5c5340…`. Sonar: see above.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1008`; `landing` `landings/PLAN-CL-17.md`; `plan_marshall_plan_id` `rb-cl-17-plan-holds`
- [x] defect placed in PLAN-CL-19 (D5); layer-1 finding L1-1 recorded in epic.md Open Defects for the operator
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-19 (overdue hold, declares `start/Hold` and `StalledScopeDetector`) receives the deliverable for the accept-edit, unreadable-status, staleness, audit and Javadoc items. The
enrolment raiser is the assembly's. L1-1 (live-read verification of `store_tampered`) is a spec gap against main's specification: it needs the operator's word on whether it is staged
(it would sit in PLAN-CL-87, which declares `13-leases-integrity-testing.adoc`).
