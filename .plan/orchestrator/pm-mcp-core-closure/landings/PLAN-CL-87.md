# Landing Analysis: PLAN-CL-87 — Phase 4 remainder and footprint record

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1153 (merged by the merge queue as a4aa8658ca072737b93e70ccb48545f4e442ae6c, 2026-12-21)

> Landing record for PLAN-CL-87, a runbook-lane run (sender `rb-cl-87-phase-4-remainder-and-footprint-record`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1153 merged: 65 files, +9015/-253, none of them import-order-only. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (recorded as unknown, not a defect). Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:clear`; lane: `deliverables_done=6` of 6 (the leaf reads D1, D4 and D5 as met and D2, D3 and D6 as partial).
- The leaf read git only; the 15,494-test claim, the failing runs at `5e1cef34e` (the lane's evidence is compile-error logs, which prove only that the classes were absent), CI and Sonar were not verified.
- **Root `pom.xml`:** one added property, `version.jgit` = `8.0.0.202612020050-r`, with its comment, overriding the parent's 7.8.1 because the external `git-document-repository` snapshot moved to JGit 8 and broke `pm-provider-git` in CI. The lane records an operator answer ("Override JGit to 8.0.0"). No dependency or plugin was added and no enforcer rule touched. Watch: the comment's removal condition ("until the parent releases JGit 8") differs from the ask of issue #36 (drop the pin and take JGit transitively); every consumer of the `SNAPSHOT` now gets JGit 8, and the native-image metadata for JGit 8 is verified only by the `plan-marshall-mcp` native build.

## Surface delta (declared 54, realized 65)

Declared and not realized (15), none breaks a Done-when clause: the three specification files and the log-message docs (no `LogRecord` was added), `references.schema.json`, `TaskCostEstimator`, `PlanInstanceComposer`, `IntegrityBreachRaise` and `ScopeIntegrity` (D6 is documentation-only under option 3 of the operator decision of 2026-12-18), the two `NNN` ADR placeholders (numbered core-store/141 and /142), `phase-4-plan.pmwf` (owed with the unit text), and `OutlineValidatorTest` (the dry-run is tested in `TaskDerivationTest.DryRun` instead). Added (26): owed-outside rows, ADRs core-store/141-143, core-spi/025, workflow-finalize/016-017, the developer guides, package-info files, `PlanTaskCodec`, `PlanTaskWriter` (PLAN-CL-46 left no writer), the generated-builder lists (growth by 6 and 1 is the mechanism of `GeneratedBuilderContractTest`, not a regression), and the `derivation_depends_on` record member across `PlanTaskRecord`, the codec, `task-record.schema.json`, ADR 143 and three envelope tests (design weight the spec did not authorise; m1).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 task graph validator and writer | shipped | Kahn order with the id tie-break (`TaskGraphValidator.java:191-228`), cycle path and self-dependency (`:167-189`), unresolved and removed or infeasible dependencies refused (`:137-161`), writer refusal stages nothing (`PlanTaskWriter.java:53-100`); a terminal dependent is exempt from the removed check, documented in spec 02 |
| D2 task derivation and dry-run | partial | order, verbatim gloss and derived-then-declared commands hold (`TaskDerivationTest:182-255`); M1 and M2; the lane's "OutlineValidatorTest/OutlineCoverageTest" evidence is overstated (both build `new OutlineValidator()`, which skips the dry-run) |
| D3 Phase 4 logic | shipped as pure functions | method order and pruning (`TaskDescriptionSubmission.java:176-201`), `revise` and the loop-back budget (`TaskRevision.java:171-245`), `PlanQGateVerdict`; the `plan` event composition is named not built (m5) |
| D4 references record, codec, store | shipped, two weaknesses | codec lists match the schema, parity test, `UnreadSchemaFilesTest` baseline falls; M4 and M5 |
| D5 port, capture, resolver, reconciliation | shipped as value logic | `FootprintCapture.java:114-180`, `FootprintResolver.java:102-135` (a failed live capture never falls back, by design), `FootprintReconciliation.java:251-322`; triggers and adapter reported owed; spec condensation not done (m6) |
| D6 `store_tampered` | shipped under option 3 | spec 13:42 corrected to what is built; owed row at `owed-outside.adoc:1856-1858` with no owning plan (m7) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `a4aa8658c`; every major was re-read by the orchestrator at the merge (M3 demoted, see below).
- **Verdict:** **0 blockers, 6 majors, 9 minors.** No fail-open path other than M1 was found; the three catches of `NullPointerException`, `IllegalArgumentException` and `ArithmeticException` translate into refusals, none catches `Exception`.

### Majors

- **M1 (layer 3, re-read) the `VerificationDerivation` port drops the unverified paths.** `VerificationDerivation.Derived(List<String> commands)` (`VerificationDerivation.java:50`) against `VerificationPlan.unverified`, whose contract is "reported as unverified, never as passed"; `TaskDerivation.planTask` (`:228-242`) fails only when the list is empty and the deliverable declares a command. A deliverable whose paths are only partly claimed silently loses the rest. Placed as **PLAN-CL-44 D6(a)**.
- **M2 (layer 2, re-read) the rule that an implementation, module_testing or integration_testing task needs a command and a criterion is enforced for the command only.** `PlanQGateVerdict.hasVerificationCoverage` (`:129-132`) checks commands; `PlanTaskRecord` has no criterion minimum; `PlanQGateVerdictTest:186` asserts a task with a command and no criterion is accepted. Placed as **PLAN-CL-44 D6(b)** (CL-44 now at 6).
- **M4 (layers 2 and 3, re-read) `declared_files` immutability rests on a caller-supplied flag, and the re-derive entry replaces the whole record.** `ReferencesStore.write(…, GateState)` (`:132-139`) lets `BEFORE_OUTLINE_GATE` after the gate bypass the check; `rederiveDeclaredFiles` (`:161-173`) writes `next` whole and uses `origin` only in a message, so `captured_changes`, `unplanned_changes` and the realized members are unguarded. Placed as **PLAN-CL-43 D8(a)**.
- **M5 (layer 3, re-read) `deriveFootprint` throws on a protected path in an outline.** `OutlineFootprint` (`ReferencesRecord.java:444-456`) throws `IllegalArgumentException`, while `initial` (`:512-524`) silently filters protected paths; a legitimate edit of `.github/workflows/**` makes the footprint underivable by an unchecked exception. Placed as **PLAN-CL-43 D8(b)** (CL-43 now at 8, the cap for additions).
- **M6 (layer 2, re-read) six record entry points have no caller and no owed-outside row.** `ReferencesRecord.deriveFootprint`, `ReferencesStore.write`, `persistCapture`, `snapshot`, `PlanTaskWriter.amend` and the amend route for task status changes; a search of the register finds none. Placed as **PLAN-CL-101 D2** (a new sixth shared leftover plan).
- **M7 (rule, re-read) the footprint tests use no generator.** `FootprintCaptureTest`, `FootprintResolverTest` and `FootprintReconciliationTest` carry no `@EnableGeneratorController` and no `Generators.` call; `TaskDerivationTest` uses literal glosses. Placed as **PLAN-CL-101 D1(b)**.

### Minors (kept in the record)

- m1 the `derivation_depends_on` schema change breaks the spec's "`task-record.schema.json` read, not changed"; it went through R13 and ADR core-store/143 but the landing does not report it as a deviation and no R07 word is recorded; ratify or record.
- m2 `FootprintCapture` takes `head` and `capturedAt` from the caller and the port has no head read, so the size's `head` can differ from the commit the diff measured.
- m3 owed rows duplicate older ones; `owed-outside.adoc:597` and `:1661` still say "staged `PLAN-CL-87`" and `:490` names it as a deliverable (fixed in PLAN-CL-101 D2 as part of the register work).
- m4 `EnvelopeEntity.java:531` calls `PlanTaskCodec.write` directly, a second write path beside `PlanTaskWriter` that skips the graph guard (it only sets the envelope id, so no cycle can result).
- m5 the `plan` event composition and `PlanInstanceComposer` taking the task list have no owner beyond the Traceability pointer at PM-WF-14 and the Javadoc; name it in PLAN-CL-44 D3.
- m6 D5(d) asked for condensed watch items; the lane only pointed.
- m7 the D6 "operator decision on raising without reading" is named not built and not recorded; the live-read owed row names no plan.
- m8 residue: map-era Javadoc on `ChangeSize` member constants; `LOOP_BACK_BUDGET` (`TaskRevision.java:62`) unused by `loopBackOutline`; `deriveAfterLoopBack` does not null-check `variant` and `skills` up front; a removed task without a verification command blocks the Q-Gate; for plans derived via `deriveFootprint` the read-only references always read as derived-only (confirm the spec intends it); EasyMock mocks of the three footprint tests are replayed and never `verify()`-ed.
- m9 (demoted from the leaf's M3) `OutlineValidator.validateDerivation` (`:205-220`) reports a `PreconditionUnmet` as a `RULE_TASK_DERIVATION` violation with the text `precondition_unmet aspect=… reason=…`, not under its own rule id, and `new OutlineValidator()` (`:95-97`) skips the dry-run; the second is the documented purpose of that constructor, the first is distinct in its message and covered at derive level (`TaskDerivationTest:268`); give the precondition its own rule id and a validator-level test when the outline.gate evaluation is built.
