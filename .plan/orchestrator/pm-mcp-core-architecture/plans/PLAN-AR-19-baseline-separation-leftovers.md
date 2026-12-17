# PLAN-AR-19: Baseline separation, second round: the fail-closed attribution, the diagnostic paths, the settlement seam and the closed package

epic: pm-mcp-core-architecture
workstream: WS-03-build-gates-and-settlement
lane: runbook
package: build-parsers-and-gate-honesty (closed by PLAN-AR-11; this plan touches no package row of `doc/plans/README.adoc` except where deliverable 5(b) corrects what the close left)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-19-baseline-separation-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

**The failing-at-base evidence is part of every Done-when.** PLAN-AR-11 landed with `deliverables_done=0` because no failing run at the base was ever captured for any clause. This plan captures it for each code claim: before the fix, the new test is run at the head of `main` (a detached base worktree or the plan worktree before the production change) and its failing run id is recorded in the pull request's Test evidence section; a clause without that run is reported not met.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` and `pm-runtime/doc/developer/runtime-job.adoc` (both exist, extended); ADR directories `pm-core/doc/adr/core-build/`, `pm-core/doc/adr/core-store/` and `pm-runtime/doc/adr/runtime-job/` (next free number of each at outline time, R11; ADR core-build/022 and runtime-job settlement records are extended where they hold the decision).
- R12: a new log record only where deliverable 4 needs one; it takes the next free `PM_RUNTIME` identifier of its level and is documented in `doc/LogMessages.adoc`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-11 (`79a69ce83`, #1026); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-11 (`landings/PLAN-AR-11.md`) found: a half-created baseline worktree that can never be decided, a `baseline_red` row stamped for a red that no baseline error explains, a module scope that is open by default, file-less diagnostics that never match across worktrees, a settlement step no production code registers or feeds, nine dead ADR links, and the tests and documents the plan said it fixed and did not.

## Provenance

- `landings/PLAN-AR-11.md` of this epic (the drain of 2026-12-17, PR #1026, merge `79a69ce83`), three-layer analysis by one read-only leaf; every `checked` point below was re-read by the orchestrator at the merge commit or is recorded in the landing on the leaf's word. Points this plan does not take stay in that record.
- Staged by the orchestrator under standing rule R22 point 3 (revision s3): no staged plan holds `core.build` or `runtime.job` (PLAN-AR-11 was the one and has landed), so one specialised leftover plan; none asked. Five deliverables, the cap of a plan staged from scratch.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first, says in the progress note what it found, and captures its failing run at the head.

1. **A baseline worktree whose merge base cannot be read is decided, and the evaluation takes the run verdict (tests first, R10; PLAN-AR-11 landing L3-5, L3-6, D2 gaps).**
   - Done when: (a) `BaselineWorktrees.observe` (`BaselineWorktrees.java:101-108`) builds `new Observation(true, port.mergeBaseAt(path), ...)`, and the `Observation` constructor (`BaselineWorktreePlan.java:96-103`) throws `IllegalArgumentException` for a present tree with a null or blank merge base although the `Port` Javadoc (`:65-68`) says `mergeBaseAt` answers null for an unreadable one, so a half-created or corrupt tree can never be replaced or removed; the decision table maps an existing tree with an unreadable merge base to REPLACE (or REMOVE where the plan is no longer active), a test per case through the `Port` fails at the head with the exception, and a matched control keeps a readable tree as it is; (b) the branches the lane's tests never reach each have a test that fails when the branch is removed: `apply(REMOVE)` (`BaselineWorktrees.java:~154`, the test is titled "remove removes" and exercises only REPLACE), the decision that finds an old tree under another path (`BaselineWorktreePlan.java:122-130`), and `observe` for an absent tree; (c) `classifyRun` (`BaselineWorktreePlan.java:216`) has no caller outside tests and `BaselineWorktrees.evaluate` (`:176-194`) takes no `RunVerdict`, so "a dirtying job is never accepted" is a pure function nobody has to call: `evaluate` takes the verdict and applies it, or `classifyRun` is removed and its rule stated where it is applied; a timed-out or killed clean base run is stated as accepted or refused, with a test; `Result.commit` and `Result.check` are compared with the request; (d) the `PLAN_ID` pattern (`BaselineWorktreePlan.java:47`) and the `Port.existingMergeBase(planId)` contract are stated so that a prefix scan cannot match another plan's tree (`ab` against `ab-cd`), with a test. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A `baseline_red` row needs a baseline error that explains it, and the module scope is closed by default (tests first, R10; PLAN-AR-11 landing L3-1, L3-2, L3-14).**
   - Done when: (a) `ChangeLedgerRowStep.java:356-377` stamps a `baseline_red` row for a `FAILED` gate whose parsed diagnostics are all baseline matches (deprecation or javadoc warnings) while the real failing error is not parsed as a diagnostic: only measured test failures are guarded (`:372`); a `baseline_red` row requires at least one error-severity, non-summary baseline diagnostic that the red is attributed to, otherwise the red is a plan-caused failed row; the predicate is one method used by the step and `BaselineRedRow.fromVerdict` (`:149-152`), not two copies; a test with a warnings-only baseline and an unparsed error fails at the head, with a matched control for an error-severity baseline; (b) `FreshnessGate.covers` (`FreshnessGate.java:278-281`) answers `true` when `explicitScope` is false, and `Input.requiredModules` is nullable, so a caller that leaves it unset lets a `-pl` run satisfy the whole footprint: the scope fails closed when the footprint is unknown (`requiredModules` is mandatory, or a missing entry for a notation means the whole tree is required), and the reverse direction (a newer module-scoped success hiding an older whole-tree success for a wider footprint, answered `MISSING_MODULE_BUILD`) is stated as the intended fail-closed answer in the guide with a test; (c) a coverage failure in a module the plan did not change is accepted as baseline debt without base evidence and a debt-only red now stamps `baseline_red` with merge base, base commit and proof source (`BaselineVerdictEngine`, inherited design): the guide states what such a row certifies, and a test pins that a debt-only red names the proof it rests on; (d) the step-level baseline-debt-only red, the "already stamped" suppression for a `baseline_red` row and for a module-scoped red row are each a test (the lane admits the first as `budget-exhausted`). Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Diagnostic paths: a file-less diagnostic and the roots in a message match across worktrees, and a path outside the root is said so (tests first, R10; PLAN-AR-11 landing L3-4, L3-4b, L3-9).**
   - Done when: (a) `DiagnosticPaths.relativize` (`DiagnosticPaths.java:47-80`) replaces only the diagnostic's own `file` text and returns a file-less diagnostic unchanged (`:60-62,89`), so a message that carries the worktree root never matches the same diagnostic from the other worktree and the base failure reads plan-caused; every occurrence of the worktree root in a message is relativised as well, with a test of two roots and one fingerprint, a matched control for a message without a root, and a control that a root-prefix sibling (`/work/plan-x` beside `/work/plan`) is kept; (b) the `pathOutsideRoot` flag is dropped (`ChangeLedgerRowStep.java:425,430` take `.diagnostic()` only), so the rule of `03-parsers-and-gates.adoc:107` ("a path outside the root is kept absolute and says so") never reaches the gate facts or the report: it is carried into the gate facts, with a test; (c) a `file` carrying a NUL character makes `Path.of` throw `InvalidPathException` (`:72`), which `stampByFate` (`:235`) turns into a `Failed` outcome with no failed row for a red gate: the helper keeps such a path verbatim and a test pins it; (d) the limits that remain (symlink and real-path spellings, drive-letter case, `./x` relative files kept verbatim) are stated in the guide as a miss in the safe direction; (e) `moduleDirectories` (`ChangeLedgerRowStep.java:276-277`) is built from the footprint's `modulePath` alone, so a Gradle coordinate (`:a:b`) or a module outside the footprint records its build output as side state: the directory is derived through the registry's module-path rule, with a test per build system. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The settlement step is registered through the real seam, an adapter has an owner, and no failure loses the red row (tests first, R10, R24; PLAN-AR-11 landing L1-5, L1-6, L3-3, L3-11, L3-12).**
   - Done when: (a) `ChangeLedgerRowStep` has no production caller (a `git grep` at the merge commit finds none outside its own file) and reads a pre-parsed `ParsedBuild` from `GateInputs.forJob` (`ChangeLedgerRowStep.java:99-153,211`), which no class implements; the owed outside (R24) is written down once, in `doc/plans/owed-outside.adoc` and the developer guide: the `GateInputs` adapter (parsed build, footprint, coverage records and their mtime, changed lines, the ignored-path listing, base diagnostics, `baseCommit`), the registration of the step, the failure-gathering wiring, the `changed_lines` capture at job start, and the port implementations, each with its owner (`plan-marshall-mcp` or the provider plan that carries it); the item is a row of that file, not a sentence; (b) a test registers the real step through `JobSettlement.of(store, lock, Map.of(CHANGE_LEDGER_ROW, step))` (the seam the spec names) and settles a red and a green job; it fails at the head because no such test exists; (c) `ledgerRows()` (`ChangeLedgerRowStep.java:459-476`) reads outside the ledger lock and silently skips `JsonlStoreFile.Rejected` entries (`:462`): the read happens inside the append transaction so two concurrent settlements for the same gate, tree and head stamp once, and an unreadable ledger tail is reported (a refused row or a degraded outcome), not read as a partial view; a two-thread test fails at the head; (d) an exception outside the three named types (an adapter `NullPointerException`, an `InternalFaultException`, the lock manager; `:209-225`) escapes the step and records no failed `build` row for a red run: a red run records its failed row on every failure path, with a test per path; (e) `JobSettlement.settle` (`:219-231`) skips every later non-cleanup step after an earlier step failed and does not report the skipped steps: the report names each skipped step, and the guide states that a failed earlier step withholds the gate evidence and why (`WORKER_QUEUE_TASK`, `METRICS_ROW`), with a test. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The closed package, its links and the pins are what the landing said they were (tests first, R10; PLAN-AR-11 landing L1-2, L1-3, L1-4, L1-8, L3-7, L3-8, L3-10, L3-13 and the package close).**
   - Done when: (a) the nine links to the deleted package file `build-parsers-and-gate-honesty.adoc` are replaced by a reference that resolves (the archived or closed-package record the project keeps): ADR core-build/004 (`:54`), 006 (`:82`), 014 (`:64`), 015 (`:77`), 016 (`:71`), 018 (`:84`), core-store/117 (`:53`) and runtime-job/015 (`:94`), 016 (`:68`), found by a `git grep` of the file name at the head; a check (an existing link check or a test that scans the ADR tree for a link to a path that does not exist) fails at the head and passes after; (b) the package row was set to `done` while the package's own tasks and `implementation-watch/job-runtime.adoc` still named work as owed (runtime failure gathering, the `changed_lines` capture, the adapter, the registration, `git.status`): the README row and the watch say what is owed and to whom, each owed item has its row in `doc/plans/owed-outside.adoc` (deliverable 4(a)), and the close is annotated, not reopened; (c) `ChangeLedgerTest` and `ChangeLedgerSchemaParityTest` pin `modules`: its refusal on a kind that is not a build row or `baseline_red`, blank and duplicate entries, and the schema's else-branch, each failing at the head (no test names `modules`); the pattern parity test compares the schema's `head` and `diff_digest` patterns to the Java patterns and to the `allOf` copies (`job-record.schema.json:31,60`), not to hard-coded literals; (d) `GradleOutputParser`'s skipped-test module label (`:264`) keeps the last project segment while ADR core-build/019 now says the skipped-test context reads the same rule as the failure label: code and ADR say the same thing, with a test on a nested Gradle project (`:subprojects:app-core:test`); (e) the uncovered-changes join (`ChangeLedgerRowStep.java:270-275`, `UncoveredChanges.java:342-347`) answers an unclaimed source file as degraded, consistent with `FreshnessGate`, and the competing-path scan is linear in the changed paths, with a test of `docs/README.md` beside `README.md`; (f) the literal `"module-tests"` (`ChangeLedgerRowStep.java:292`) is read from the registry, and `isTestCountSummary` (`:451`, the prefix `"Tests run:"`) is a rule of the parser registry, not a Maven-only string, with a test for a Gradle and an npm summary line; (g) the spec premise of PLAN-AR-11 D5(b) was false (`BuildTimingsStoreTest.java:134,146` already tested `clearEscalation` at the base): the guide records that only the documentation changed, and no duplicate test is added. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-11.md`: the spec contradictions of the archived PLAN-AR-11 (L1-1 stale line numbers, L1-7 D8 bundling, L1-9 the inconsistent base shas), the surface drift of 25 undeclared files, `D2`'s lambda doubles for `BaseResultSource` (the closed list of ADR 026 is read at the outline; a conversion to EasyMock is taken only where it is free), `FreshnessGateTest` module-name literals, the order in which `BuildRowMembers` and `JobRecoveryStep` changed without a test in the diff (the leaf's read; a test is added where deliverable 4 touches them), and the lane report's unverifiable counts.
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp` and the provider plans: the items of deliverable 4(a), each carried by a row of `doc/plans/owed-outside.adoc`.
- Out of scope: the real-repository lifecycle test of the baseline worktree (owed to PLAN-PV-01 or the assembly, `pm-core` has no JGit), the gate step that reads the degraded verdict, and the closure epic's plans that rewrite `JobSettlement.java` (see Sequencing).
- Operator decisions owed (R07): none. Settled by the orchestrator: none beyond the placement.
- ADR rule (R11): ADR core-build/022 and the settlement records are extended where they hold the decision; a new ADR only for a new decision (the fail-closed module scope of deliverable 2(b), the one-transaction ledger read of 4(c)), numbered at outline against `origin/main`.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs per module, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green (the lane of PLAN-AR-11 never ran the coverage and integration profiles locally).
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`. A Sonar exception chosen by the operator for an earlier head does not cover new logic.

## Claim Labels

- OBSERVED: `BaselineWorktrees.observe` passes `port.mergeBaseAt(path)` to an `Observation` constructor that throws for a present tree with a null or blank merge base (`BaselineWorktrees.java:101-108`, `BaselineWorktreePlan.java:96-103`).
  - verdict: corroborated | checked_at: 79a69ce8396900ba1ab429777e940031b6b0611f | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: observe at BaselineWorktrees.java:101-108 and Observation constructor at BaselineWorktreePlan.java:96-103, read at 79a69ce83
- OBSERVED: `FreshnessGate.covers` returns `true` when `explicitScope` is false (`FreshnessGate.java:278-281`).
  - verdict: corroborated | checked_at: 79a69ce8396900ba1ab429777e940031b6b0611f | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: covers at FreshnessGate.java:278-281 returns true when explicitScope is false, read at 79a69ce83
- OBSERVED: `ChangeLedgerRowStep` has no production caller at the merge commit; the `baseline_red` branch requires no error-severity explanation for a `FAILED` gate whose diagnostics are all baseline matches (`ChangeLedgerRowStep.java:356-377`).
  - verdict: corroborated | checked_at: 79a69ce8396900ba1ab429777e940031b6b0611f | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: no production caller of ChangeLedgerRowStep (git grep at 79a69ce83); baseline_red branch at ChangeLedgerRowStep.java:356-377
- HYPOTHESIS: a parser can yield fate `FAILED` with a warnings-only diagnostic list while the real error is unparsed — confirm or refute at `FailureGathering` and the Maven and Gradle parsers (verify-at-outline); if refuted, deliverable 2(a) reduces to the shared predicate and its test.
- HYPOTHESIS: the real `ModuleInput.modulePath` of a Gradle module is a coordinate (`:a:b`), as the fixture of `FootprintLabelsTest` writes it — confirm or refute at the footprint source (verify-at-outline); if refuted, deliverable 3(e) reduces to a test.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/build/BaselineWorktrees.java`
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineWorktreePlan.java`
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java`
- `pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java`
- `pm-core/src/main/java/de/planmarshall/core/build/DiagnosticPaths.java`
- `pm-core/src/main/java/de/planmarshall/core/build/UncoveredChanges.java`
- `pm-core/src/main/java/de/planmarshall/core/build/GateFacts.java`
- `pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobSettlement.java`
- `pm-core/src/test/java/de/planmarshall/core/build/BaselineWorktreePlanTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/FreshnessGateTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/DiagnosticPathsTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/UncoveredChangesTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/GradleOutputParserTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerSchemaParityTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobSettlementTest.java`
- `pm-core/doc/adr/core-build/004-the-unparsed-excerpt-is-bounded-redacted-and-diagnostic-free.adoc`
- `pm-core/doc/adr/core-build/006-the-redactor-shapes-and-the-npm-diagnostic-redaction.adoc`
- `pm-core/doc/adr/core-build/014-the-gate-facts-are-typed-and-written-as-the-schema-states.adoc`
- `pm-core/doc/adr/core-build/015-the-parsed-build-carries-the-skipped-tests.adoc`
- `pm-core/doc/adr/core-build/016-the-failure-fingerprint-normalises-the-message-once.adoc`
- `pm-core/doc/adr/core-build/018-the-skipped-test-record-drops-an-unlabelled-line-and-the-parsers-derive-one-module.adoc`
- `pm-core/doc/adr/core-store/117-the-failure-envelope-codec-and-evidence-directory.adoc`
- `pm-core/doc/adr/core-build/019-the-examined-population-and-the-artifact-pattern-table.adoc`
- `pm-core/doc/adr/core-build/022-the-baseline-proof-sources-and-the-fail-closed-attribution.adoc`
- `pm-runtime/doc/adr/runtime-job/015-the-parser-seam-carries-the-job-and-settlement-replacements.adoc`
- `pm-runtime/doc/adr/runtime-job/016-the-npm-passing-summary-is-the-success-marker.adoc`
- `pm-core/doc/developer/core-build.adoc` [append]
- `pm-runtime/doc/developer/runtime-job.adoc` [append]
- `doc/specification/job-runtime/03-parsers-and-gates.adoc` [append]
- `doc/implementation-watch/job-runtime.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]

The nine ADRs whose links are replaced are `core-build/004, 006, 014, 015, 016, 018`, `core-store/117` and `runtime-job/015, 016`; the outline confirms the list with a `git grep` of the file name at the head and adds any further record it finds (R19 allows the touch: a link replacement in an existing record). Fixture documents live below `pm-core/src/test/resources/` and `pm-runtime/src/test/resources/` and are written for the test.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-11 has landed (#1026). The closure epic's PLAN-CL-04, PLAN-CL-27, PLAN-CL-51 and PLAN-CL-55 d5 also rewrite `JobSettlement.java` or its Javadoc: the overlap prompt at emit decides the order; a rebase on the closure plan that lands first is the lane's step. PLAN-AR-15 (running) appends to `core-build.adoc`, `Traceability.adoc` and the watch files: appends on both sides.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-19-baseline-separation-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
