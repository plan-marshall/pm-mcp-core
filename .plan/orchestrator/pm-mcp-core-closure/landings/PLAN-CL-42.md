# Landing Analysis: PLAN-CL-42 — Initial lane router, clarification bounds and refine evidence class

epic: pm-mcp-core-closure
workstream: WS-03-planning-phases
pr: #1112 (merged by the merge queue as eb2efe46bc7be37dfca21e752b4868f9b1c84e2a, 2026-12-20)

> Landing record for PLAN-CL-42, a runbook-lane run (sender `rb-cl-42-initial-lane-router`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1112 merged; the merge is 50 files. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version`. Open Defect of the lane.
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `steps` all `done`, `self-review:clear`. `deliverables_done=5` of 5. Review numbers (0 unresolved, Sonar 0 open) are the lane's own, **not re-verified**.

## Surface delta (declared 30, realized 50)

`expansion_detected`: 27 added, 7 declared paths not in the merge. **None of the omissions matters:** the two log-message listings (no `LogRecord` was added), three read-only entries (`02-planning-lanes-phases-3-4.adoc`, `01-job-budgets-and-waits.adoc`, `status.schema.json`, which stays byte-stable as required), and two ADR placeholders realized as ADR 132 (core-store) and ADR 037 (workflow-plan).

Added (27): 18 are pre-commit style rewrites of files from merged `main` (eight in `workflow/unit` and `workflow/verify`, ten in tests; the lane says commit `4051bb420` isolates them, which the squash hides), 7 are forced or true scope (`state-catalogue/02-plan-phases-1-3.adoc`, core-store ADRs 100 and 104, `workflow-engine.adoc`, three status-test fixtures forced by the new typed member), 2 are the realized ADRs.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 router and `lane_route` | shipped (pure logic) | `LaneRouter.java:147-228`, `LaneRoute`, scan bounds, audit append through `AuditSink`; `LaneRouterTest` one case per signal and bound. Nothing calls it |
| D2 clarification bound and first pass | shipped (pure logic) | `RefineSubmission.route` refuses more than 4 parts, opens the round at any score, sets `low_confidence_manual_review` below 95 |
| D3 builder-check overflow | shipped (pure logic) | `BuilderCheck.route`: first 4 questions to the round, the rest kept, everything kept once the relaunch is spent |
| D4 outline-review revisions | shipped, **partial** | typed member, codec and `LoopBackBudget.outlineReviewRevision` met; the `outline.route-review` charge is not built here |
| D5 evidence class and statements | shipped, **partial** | `IntentAcceptance.evidenceClass` derives the class and `RefineSubmission` refuses a submitted one; "shown in `facts`" is not wired; the watch item was deleted as if it were |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`), reading at `eb2efe46b`: no build, no test run, no write.
- **Verdict:** layer 1 sound (minor and info issues); layer 2 partial; layer 3 defects, **no blocker, no wrong routing at any boundary of the pure logic**. The orchestrator **re-read** the `git grep` of the new entry points in `src/main` (none outside the defining files), the ADR directory (two files numbered 132), the absence of `PM-WATCH-PHASE-68` at the merge, and `IntentAcceptance.java:95-135`. The remaining points are the leaf's reading.

### Layer 1 — Specified

- **L1-1** D4's deliverable text says the parity test is `@Disabled`, the corrected claim bullets say it is enabled with `OWED_MEMBERS=[outline_review_revisions]`; the `:84-89` pin is stale. The implementer resolved it by re-reading at head.
- **L1-2** Expected Surface misses the state-catalogue sentences, ADRs 100 and 104, `workflow-engine.adoc` and the three forced fixtures (27 of 50 files undeclared).
- **L1-3** S1 ("no pre-specified source and the request is not concrete") implies S5 ("not concrete"), so S1 never changes the route; the fixed token pattern also matches URLs and `read/write.Then`; whether over-long lines count toward the 50000-character stop is unsaid. All are the spec's own choice, followed by the code.

### Layer 2 — Implemented

- **L2-1 (major) Watch item `PM-WATCH-PHASE-68` was deleted without a covering test.** Re-read. The spec allowed deletion "where a named test covers their guard". The guard needs a `submit:refine` run that renders `evidence_class` in `facts`; only the pure functions are tested, nothing renders the fact and ADR 132 lines 49-50 say that wiring is owed. The only reminder of the hazard is gone from `doc/implementation-watch/phase-workflows.adoc`. **Placed:** PLAN-CL-82 deliverable 7 restores the item. `PM-WATCH-PHASE-109` is kept, correctly, but its pointer in the `BuilderCheck` Javadoc was dropped.
- **L2-2 (minor)** ADR core-store 132 duplicates the existing 132 (job-record budget key); R11 asks for the next free number (133). ADR workflow-plan 037 is unique.
- **L2-3 (minor)** The landing message says `LaneRoute.auditEvent()` "writes through `AuditSink`"; it only builds the event, the write is `LaneRouter.java:174-179`. D4 and D5 are called "met" in the deliverable lines although the charge and the rendering are owed (correct under Residue).
- **L2-4 (minor)** `IntentAcceptance.evidenceClass` is tested only inside `RefineSubmissionTest`.

### Layer 3 — Correct

- **L3-1 (major, disclosed) None of the new entry points has a production caller.** Re-read: `LaneRouter`, `RefineSubmission.route`, `BuilderCheck.route`, `IntentAcceptance.evidenceClass` / `evidenceClassFact` and `LoopBackBudget.outlineReviewRevision` are used by tests only. The plan discloses "owed to plan-marshall-mcp", but `owed-outside.adoc:427-432` names only the unit text and routes. **Placed:** PLAN-CL-82 deliverable 7 appends the wiring row.
- **L3-2 (minor)** `AnsweredPart(planId, channel)` carries no question class or round marker, so `evidenceClass` flips to `operator_answered` for any `web` or `cli` answer of the same plan; the spec's restriction to this plan's clarification round rests on the caller (`IntentAcceptance.java:97-112`). `RefineSubmission.route` takes no pass kind, so a Q-Gate remediation pass could open a round at relaunch 0 (Javadoc only). `outlineReviewRevision` takes no lane input. `builder_open_questions` has two element types (`List<Question>` and `List<DecisionPart>`). `refine_relaunch_count` is an untyped bare `int`.
- **L3-3 (minor)** `LaneRoute.java:168` builds the audit record with `new AuditEvent(...)`, against the `AuditEvent` Javadoc that every record is built by its event's factory.
- Not shown by reading: two bound-test gaps (a path reference straddling the 50000 cut; the cut across several `texts` pieces), both implemented and correct by reading.

### Conformance

Deviates: R11 ADR numbering (132), `AuditEvent` factory rule (`LaneRoute.java:168`), the spec's watch-deletion condition. Conforms: `Optional` only as return, `@Builder` on `Input` (5) and `Scores` (6), `@UtilityClass`, no logger added so no `LogRecord`, EasyMock, Generators, no POM or schema change, Traceability rows PM-WF-10 and PM-WF-11.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`.

## Routing

L2-1 and L3-1 become **PLAN-CL-82 deliverable 7** (same `phase-workflows` watch file and `owed-outside.adoc`; CL-82 now has 7). Minors stay here.

## Reconciliation actions

Row stamped (`pr 1112`, this landing, `rb-cl-42-initial-lane-router`), `shipped`, archived; inbox message archived; `epic.md` Open Defect entry written. Dependants of CL-42 (PLAN-CL-44) are now admitted on that side.
