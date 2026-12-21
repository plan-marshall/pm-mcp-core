# Landing Analysis: PLAN-CL-38 — Quorum roles, calibration and corrections

epic: pm-mcp-core-closure
workstream: WS-06
pr: #1141 (merged by the merge queue as a552a5aea642e508068028c8b10d936eeedb3142, 2026-12-21)

> Landing record for PLAN-CL-38, a runbook-lane run (sender `rb-cl-38-quorum-roles-calibration-and-corrections`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1141 merged: 36 files, all substantive (the gate's rewrite of other files went into its own PR #1144). `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane). Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:clear`; lane: `deliverables_done=5` of 5.
- The leaf read git only; the lane's red and green logs, coverage, Sonar and the ADR 011 mutation claim were not verified.

## Surface delta (declared 31, realized 36)

Declared and not realized (six), all explained: `ShippedRoles.java` and `ConstantBaseline.java` (read only), `NoneFitsAndLater.java` (the D5(c) fix landed in the test and ADR 011 under the option the spec recommends; production is untouched), and the three `NNN` ADR placeholders (numbered core-role/013, workflow-decision/009 and /010, plus 011 for D5(d)). Added and explained: `decision-engine.adoc` (a dangling link), `CalibrationHarness` (the port of ADR 013), `AdjudicationUnit` (a default overload so the gate and the check share one role resolution), `DecisionLogs` and `ProjectDecisionLogs` (the D4 log port), two builder-exception baselines.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 reader project-else-shipped, a refused shipped record names its file, default-table bounds test | shipped | |
| D2 calibration run through the ports | shipped | minors 5 and 6 |
| D3 validity at every check | shipped | the margin convention matches `QualificationCheck.java:208`; the level is bounds-checked at every check |
| D4 live corrections, statements, ADRs 009/010/013, guides, Traceability, package row `done`, `PM-WATCH-DISP-69` deleted | shipped | `LiveCorrectionsTest` covers the guard of the deleted watch; the wiring gap is M1 |
| D5 (the PLAN-CL-37 leftovers) | shipped | (a) verify, (b) `AdjudicationRecord.java:296-301` passes `revisits` only at `index == 0`: a set whose first question agrees appends no correction, a first that differs appends exactly one, both differ appends exactly one; `AdjudicationRecordTest.revisitJudgedOncePerSet` runs the real `write` and counts `CORRECTED` lines; (c) `NoneFitsAndLaterTest` seeds a real decision log through `AdjudicationRecord.write`, asserts its bytes unchanged for `later` and the quorum revision, and `assertThrows` replaces the swallowed exception; (d) ADR 011 |

**The two majors of PLAN-CL-37 are closed:** L3-1 (a revisit applied to every question of a set) is fixed in code and test; L3-2 is fixed by the letter in the test, production still never touches the decision log (the option the spec recommended), and the missing caller of `NoneFitsAndLater.recordOutcome` stays registered owed at `owed-outside.adoc:1290`.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `a552a5aea`; the one major was re-read by the orchestrator at the merge.
- **Verdict:** **0 blockers, 1 major, 10 minors.** No fail-open path found: a missing, stale, digest-mismatched, below-baseline, above-level, no-auto-decision, unresolved-role, unreadable-record or incomplete-log case all refuse. No injection through the corpus port or the harness. The only residual fail-open surface is `CalibrationGate.NONE`.

### Major

- **M1 (layer 2, with a layer 1 share) the new entry points are unwired and not registered owed (re-read).** `CalibrationCheck` (the real `CalibrationGate`), `QuorumCalibrationRun.calibrate` with the `CalibrationCorpus` and `CalibrationHarness` adapters, and `DecisionLogs.project` have no `src/main` caller. `doc/plans/owed-outside.adoc:452-456` names only the roles, records, the consent prompt, the verbs, the clients and the corpus export, and the diff did not touch that file; the docs mention the wiring only in prose (`workflow-decision.adoc:178`, ADR `core-role/013` Consequences). Until the assembly installs `CalibrationCheck`, the only gate is `AdjudicationUnit.java:179` `CalibrationGate.NONE`, which answers CALIBRATED. Placed in **PLAN-CL-88 deliverable 6** (extended in place; CL-88 stays at 6), which already registers the owed rows of the PLAN-CL-41 entry points.

### Minors (kept in the record)

1. `AdjudicationRecord.addCorrection` dedup is unreachable and untested (`:413-416`, `:444-449`); the `index == 0` gating (`:300`) does the real work, so removing the dedup fails no test.
2. `Request` does not enforce that the first declaration is the set's first question (`:96-114` against `:242`, `:287-290`); a reordered list silently skips the revisit comparison.
3. A refused shipped record throws `IllegalStateException` (`DecisionCalibrationReader.java:107-124`) but `CalibrationCheck.java:102` catches only `StoreRefusal | UncheckedIOException`, so the fault escapes the gate; the `StoreRefusal` arm and the shipped arm have no gate test.
4. `ProjectDecisionLogs.java:131-137` hand-builds the archived `JournalScope` with a hard-coded layout; the spec named `PlanLocation`, which exists.
5. `CalibrationHarness.Offered` passes the whole `ImportedItem`, target answer included, to the port; nothing in the port Javadoc or ADR 013 says an adapter must hide it from the voter.
6. `QuorumCalibrationRun.constantBaseline` (`:476-489`) duplicates `ConstantBaseline.of`; equivalent today.
7. `NoneFitsAndLater.recordOutcome`'s `decisionLog` parameter is only null-checked; the test pins the incidental "no target" `IllegalStateException` of `commit`.
8. Stale bookkeeping: the spec header says "Four deliverables"; the `owed-outside.adoc` package column (`:276,444,450,456,836`) still names the now-done package; the CL-38 Traceability blocks do not cite `AdjudicationRecordTest` or `NoneFitsAndLaterTest`.
9. Any refused line or torn tail in any plan, archive, epic or workspace decision log (read lock-free) makes every quorum question of the project `calibration_failed`: fail-closed by design, but unbounded and possibly transient.
10. `CalibrationCheck.corpusRevision` is a constructor-fixed string (`:47`, `:62`), so "read at every check" does not hold for the corpus revision; correct only if the assembly builds the check per resolution or the shipped revision is constant per release.

Not verified by the leaf: any build or test result and the lane's logs; the `DecisionCalibrationRecordCodec` bounds on `agreedOption` and `itemId`; `QuorumRule.decide` on a missing ballot; the scope placement of `corrected` lines written by the PLAN-CL-34, -37 and -43 producers; whether `RoleConfig` or the qualification digest can be null or blank; whether a corpus item's option count can exceed the `DecisionPart` limits; `DecisionLog.read` under a pending journal; symlink handling in `ProjectDecisionLogs`; ArchUnit and generator conformance of the new classes.
