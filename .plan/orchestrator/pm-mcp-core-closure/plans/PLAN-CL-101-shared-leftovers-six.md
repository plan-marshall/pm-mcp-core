# PLAN-CL-101: The sixth shared leftover plan: the unwired record entry points with no owed row, the footprint tests without generators, and the status-read test that counts the wrong thing

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec
package: process-and-overview and plan-footprint (open items; the package rows stay `open` until their owed-outside rows land)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-CL-101-shared-leftovers-six.md` and is queued as one row file, `queue/PLAN-CL-101.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the successor of `PLAN-CL-100` as the epic's ONE shared leftover plan (operator rule of 2026-12-13): `PLAN-CL-87` and `PLAN-CL-100` shipped and their landings left majors that sit on no staged plan's location.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20, R24. (R10: every claim is proved by a test that fails first; R15: `pm-workflow` code; R24: a new entry point with no caller is a row of `owed-outside.adoc`.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-finalize.adoc` and `workflow-plan.adoc` only where a statement changes; no new ADR unless a design decision is taken (then the next free number of its directory at outline time, R11).
- R12 log message holders: none; no deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`; say in the first progress note which you read.

## Objective

Five deliverables, defects the `PLAN-CL-87` landing (`landings/PLAN-CL-87.md`, merge `a4aa8658c`) and the `PLAN-CL-100` landing (`landings/PLAN-CL-100.md`, merge `292a35170`) left in merged code and its register: the record store and writer entry points of `PLAN-CL-87` have no caller and no owed-outside row, the three footprint test classes use no generator although the repository rule demands one, and the test that stands for "the status is read once per `contributions()` call" counts a call of the `Records` seam and never observes a read of the status document. Later leftovers that fit no staged plan on a similar location are appended here (cap 8 for additions, 5 as staged: a further addition needs a new shared plan) until it is launched.

## Provenance

- Deliverable 1: the `PLAN-CL-87` landing, three-layer read at merge `a4aa8658c`, re-read by the orchestrator at that commit: `FootprintCaptureTest`, `FootprintResolverTest` and `FootprintReconciliationTest` (`pm-workflow/src/test/java/de/planmarshall/workflow/finalize/`) carry no `@EnableGeneratorController` and no `Generators.` call, and use literals such as `"a.java"` and `"a".repeat(40)` that are not a wire format, a code or a fixture path (CLAUDE.md, Code Standards: test data come from `cui-test-generator`; a literal stays only where it is the contract and the test says so). The `PLAN-CL-100` landing, re-read at merge `292a35170`: `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall` (`:386-415`) builds an EasyMock `Records` whose `waiverRequests()` increments a counter named `statusReads`; the status document is read inside the real `StoredRecords.waiverRequests()` through `status()` (`PlanNeedsOperator.java:124`, `:132-134`), which the mock never reaches, so the test passes at `916b5fc7e` and a second private read of the status would pass it too (the original defect of `PLAN-CL-99` was exactly such a second read, the removed `paused()`).
- Deliverable 2: the `PLAN-CL-87` landing, re-read at `a4aa8658c`: `doc/plans/owed-outside.adoc` carries rows for the Phase 4 unit text and routes, the git adapter and the capture triggers (`:1405-1417`) and for the `store_tampered` live read (`:1856-1858`), and none of them names a caller of `ReferencesRecord.deriveFootprint`, `ReferencesStore.write`, `ReferencesStore.persistCapture`, `ReferencesStore.snapshot`, `PlanTaskWriter.amend` or the amend route for task status changes; `git grep` at the merge finds no `src/main` caller of any of them outside the new classes.
- Deliverable 3: the `PLAN-CL-55` landing (`landings/PLAN-CL-55.md`, merge `3b6b39717`), re-read by the orchestrator at that commit: `MergeGateEntry.adopt` (`:326-338`) and `evaluate` (`:272-278`) append the decision-log record and return a record and write neither `base_branch` nor `overrides.json` nor `main_sha`, while the PLAN-CL-55 spec D4(b) and the Javadoc say they do; `MergeRefusalRouting.Decision` (`:178`) has no member that states a lease release, which spec D3 requires for a `not_mergeable` refusal and the first `checks_pending`; `doc/plans/finalize-pipeline-and-merge.adoc` says adoption is built.
- Deliverable 4: the `PLAN-CL-55` landing, re-read at `3b6b39717`: `PM-WATCH-PHASE-18`, `-45`, `-78`, `-79` and `-83` were deleted from `doc/implementation-watch/phase-workflows.adoc` although the PLAN-CL-55 Done-when allows a deletion only where a named test covers the guard; a search of `pm-workflow/src/test` finds no test of the 3-hour progress case, a `timed_out` wait recording no verdict, `enqueued_indeterminate`, `push_state_unknown` or the single-evaluator property (`-45` is covered by `MergeMutexTest.twoPlansAdmittedInFifoOrder`); ADR `workflow-finalize/010` hands the architecture guard to `plan-marshall-mcp` with no owed row. `pm-workflow` carries no ArchUnit, and adding it needs the operator.
- Deliverable 5: the `PLAN-CL-55` landing, re-read at `3b6b39717`: `MergeMutexTest.concurrentUpdatesAreNotLost` (`:319-340`) is three sequential calls; `released` is in `merge-queue.schema.json:40` and the codec but not in `13-leases-integrity-testing.adoc:27`, the codec Javadoc or ADR `core-store/144`; `CompositeWaitEvaluatorTest.matrixIsTotal` reads the retyped production switch and `CompositeWaitEvaluator.botStateTableEntries()` (`:621`) has no caller; `StepRecordSchemaParityTest` does not touch `Firing.Proposal.Disposition`.
- Owed outside: the assembly's wiring of the Phase 4 routes and the capture triggers (see `doc/plans/owed-outside.adoc`).

## Deliverables

Five deliverables (two as staged, D3 to D5 leftover additions of the `PLAN-CL-55` landing, the cap), tests first. Each re-reads its points at the head of `main` first and says in the progress note what it found. A part not built is said so in the landing message and the pull request. Every "Done when" below says "fails at `{sha}`" only for behaviour this plan introduces, and "holds at" for a preservation clause.

1. **The footprint tests draw their data from generators and the once-per-call test observes the status read (tests first, R10, R15, R20).** (a) Verify first, at the head of `main`: read the three footprint test classes, `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall`, `PlanNeedsOperator.StoredRecords` (`waiverRequests`, `status`, `planQuestions`) and the generators `pm-core:tests` and `pm-workflow` offer for paths and commit ids; say in the progress note what the head covers now and build only the rest. (b) The three footprint test classes carry `@EnableGeneratorController` and take paths, commit ids, counts and timestamps from generators (a new `TypedGenerator` in the module's generator package where none exists); a literal stays only where it is the contract (a porcelain line, a wire format) and the test says so in its display name or a one-line comment. (c) The once-per-call test counts reads of the real status: either through a `Records`-level status seam the production code reads once per call, or through a counting wrapper around the status read of `StoredRecords`; a test that adds a second status read to `contributions()` fails it. If the seam changes production code, a short ADR or a statement in `workflow-plan.adoc` says so. The display name and assertion messages say what is counted.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

2. **Every unwired record entry point is a row of the owed-outside register (R24).** `doc/plans/owed-outside.adoc` gains rows, one per unwired entry or one per group with the entries named, for `ReferencesRecord.deriveFootprint`, `ReferencesStore.write`, `ReferencesStore.persistCapture`, `ReferencesStore.snapshot`, `PlanTaskWriter.amend` and the amend route for task status changes, each with its recipient (the staged plans `PLAN-CL-43` and `PLAN-CL-47` where one names it, otherwise the assembly or a named later plan) and its package; the rows that still speak of `PLAN-CL-87` as staged or as a future deliverable (`owed-outside.adoc:597` and `:1661` say "staged", `:490` names its deliverable) say it shipped.
   - Skills: none
   - Persona: implementer
3. The merge gate writes the adopted base and the routing decision says when the lease is released (tests first, R10)
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. Every watch item PLAN-CL-55 deleted is covered by a named test or stays as a remainder (tests first, R10)
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. The concurrency claim, the merge-queue `released` member and the leftovers met by form are proved for real (tests first, R10)
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) the three footprint test classes enable the generator controller and no test of them builds a path, commit id or count from a bare literal that is not the contract (fails at `a4aa8658c`: none of the three carries `@EnableGeneratorController` or a `Generators.` call); the once-per-call test fails when `contributions()` is made to read the status document twice (fails at `292a35170`: the counter increments inside `waiverRequests()`, which the second read does not touch), and passes when it reads it once (matched control); (2) a search of `owed-outside.adoc` for each of the six entry points finds a row naming it with a recipient (fails at `a4aa8658c`: no row names any of them); no row in the register still calls `PLAN-CL-87` staged or its deliverable future; a retargeted pull request is adopted by writing the observed base as `base_branch` and re-stamping `main_sha` through one new port inside the adoption's transaction (fails at 3b6b39717: `MergeGateEntry.adopt` (`:326-338`) and `evaluate` (`:272-278`) only append the decision-log record and return a record, and `MergeGateEntryTest` at `:219-251` asserts the returned record and never the overrides); the retarget is logged once per adoption and not again on a re-entry that finds the base already written (fails at 3b6b39717: each call appends it); `MergeRefusalRouting.Decision` states whether the lease is released, true for a `not_mergeable` refusal and for the first `checks_pending` at a head (fails at 3b6b39717: `Decision` (`:178`) has no such member and `checksPending` (`:262-264`) returns `EVIDENCE_WAIT` without one); the adapter that implements the new port and the lease release is a row of `doc/plans/owed-outside.adoc` with its recipient, and `doc/plans/finalize-pipeline-and-merge.adoc` and `doc/Traceability.adoc` say adoption is a decision plus a port, not a write (fails at 3b6b39717: they say adoption is built); a refusal that is neither of the two leaves the lease held, and an unchanged base leaves the overrides byte-identical and writes nothing, now asserted on the overrides and not on the returned record (matched controls; hold at 3b6b39717); for each of `PM-WATCH-PHASE-18`, `-78`, `-79` and `-83` a search of `pm-workflow/src/test` finds a named test for every clause of the guard the watch text named, or the watch item is back in `doc/implementation-watch/phase-workflows.adoc` as a remainder naming exactly the clause no test covers; at least these are tests: a merge-queue wait that makes progress for three hours does not time out and one with none for the stall span does, a `timed_out` merge-queue wait records no verdict, an `enqueued_indeterminate` result enters the wait with the lease released, the `stepped_out` and `push_state_unknown` hand-back and the per-cause fixtures, and a property test over generated step records that the completeness evaluator has one decision path (fails at 3b6b39717: `CiWaitObservationTest` covers the 61-minute timeout, the 20-minute progress, the fallback and the boundary only, `CiWaitObservation.MergeQueueWait` (`:112`) has no verdict member and no test names `enqueued_indeterminate` or `push_state_unknown`; `git grep PHASE-79 pm-workflow/src/test` finds nothing); the first guard clause of `PM-WATCH-PHASE-18` (the `sync-baseline` step is a no-op when the base is already an ancestor) and the architecture guard of `PM-WATCH-PHASE-79` (no second evaluator) are either built where the dependency rules allow it or are watch remainders with an owed row, and `pm-workflow` gains no dependency or plugin without the operator's word (fails at 3b6b39717: both were deleted and ADR `workflow-finalize/010` hands the guard to `plan-marshall-mcp` with no owed row); `PM-WATCH-PHASE-45` stays deleted (matched control; hold at 3b6b39717, covered by `MergeMutexTest.twoPlansAdmittedInFifoOrder`); two threads that request the mutex at once both keep their queue position and neither update is lost (fails at 3b6b39717: `MergeMutexTest.concurrentUpdatesAreNotLost` (`:319-340`) calls `request` three times on one thread); the `released` member of an entry is stated in the normative store schema, the codec Javadoc and ADR `core-store/144`, with the design of an ineligible released entry named against the rejected alternative that drops the entry (fails at 3b6b39717: `merge-queue.schema.json:40` and `MergeQueueCodec.java:129,265` carry it, `13-leases-integrity-testing.adoc:27`, `MergeQueueCodec.java:47-49` and the ADR do not); the composite-wait matrix test takes its expected outcomes from a table that is not a copy of the production switch, and `CompositeWaitEvaluator.botStateTableEntries()` is either consumed by a test or deleted (fails at 3b6b39717: `matrixIsTotal` (`:422-447`) reads `expectedOutcome` (`:453-493`), a retyped production switch, and `botStateTableEntries()` (`:621`) has no caller); `StepRecordSchemaParityTest` asserts the `Firing.Proposal.Disposition` enum and the `h_rec` and `h_cur` patterns against the schema (fails at 3b6b39717: it touches neither `Firing.java:190` nor the patterns); the half of the currency decision that the finalize step writes as `skipBasis` is a row of `owed-outside.adoc` with its recipient, `CoreGenerators.mergeMutexHolders()` has a consumer or is deleted with its generator, and `doc/plans/finalize-pipeline-and-merge.adoc` no longer says the leftovers and test cleanups are built beyond what these tests prove (fails at 3b6b39717: it says they are built); the FIFO, heartbeat and reclaim tests are unchanged (matched control; hold at 3b6b39717).

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- Out of scope: the callers themselves (they are the recipients' plans), the routes and transport, and every wiring the register names as owed to the assembly.
- Owed outside: see Provenance.
- Orchestrator (2026-12-22, ~80 %): this plan is the sixth shared leftover plan, opened because `PLAN-CL-87` and `PLAN-CL-100` shipped and no staged plan sits on the location of these items; later leftovers that fit no staged plan on a similar location are appended here (cap 8 for additions, 5 as staged) until it is launched.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read from the `PLAN-CL-87` landing at `a4aa8658c` and the `PLAN-CL-100` landing at `292a35170` (2026-12-22) by read-only leaves and re-read by the orchestrator; the plan re-grounds each claim at its emit.

- OBSERVED: `FootprintCaptureTest`, `FootprintResolverTest` and `FootprintReconciliationTest` contain no `EnableGeneratorController` and no `Generators.` call.
- OBSERVED: `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall` increments its `statusReads` counter inside the mocked `Records.waiverRequests()`; the real status read is `PlanNeedsOperator.java:124` and `:132-134`.
- OBSERVED: `MergeGateEntry.adopt` and `evaluate` call `decisionLog.appendBaseRetarget` and write nothing else (`MergeGateEntry.java:272-278`, `:326-338`); `MergeRefusalRouting.Decision` has no release member (`:178`).
- OBSERVED: `git grep PHASE-79 pm-workflow/src/test` and a search for `enqueued_indeterminate` and `push_state_unknown` in `pm-workflow/src/test` find nothing at `3b6b39717`.
- OBSERVED: `MergeMutexTest.concurrentUpdatesAreNotLost` runs on one thread (`:319-340`); `CompositeWaitEvaluator.botStateTableEntries()` has no caller.
- OBSERVED: `owed-outside.adoc` has no row naming `deriveFootprint`, `persistCapture`, `PlanTaskWriter` or `ReferencesStore` (a search at `a4aa8658c` finds none).
- HYPOTHESIS: the callers of `ReferencesStore.write` and `snapshot` are the capture triggers and the re-gate named in the `PLAN-CL-43` and `PLAN-CL-47` specs — confirm in those specs at the head before naming them as recipients (verify-at-outline).

## Expected Surface

- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/FootprintCaptureTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/FootprintResolverTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/FootprintReconciliationTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanNeedsOperatorTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanNeedsOperator.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/MergeGateEntry.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/MergeRefusalRouting.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/AdoptionWritePort.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/MergeGateEntryTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/MergeRefusalRoutingTest.java`
- OBSERVED: `doc/plans/finalize-pipeline-and-merge.adoc`
- OBSERVED: `doc/implementation-watch/phase-workflows.adoc`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/CiWaitObservationTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/PhaseExitCompletenessTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/CiWaitObservation.java`
- OBSERVED: `pm-workflow/doc/adr/workflow-finalize/010-the-shared-phase-exit-completeness-evaluator.adoc`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/MergeMutexTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/MergeQueueCodec.java`
- OBSERVED: `pm-core/doc/adr/core-store/144-the-merge-mutex-is-a-machine-store.adoc`
- OBSERVED: `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/CompositeWaitEvaluatorTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/CompositeWaitEvaluator.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/StepRecordSchemaParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc` and `doc/Traceability.adoc` with every plan that closes a package; `PlanNeedsOperator.java` with nothing staged. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-101-shared-leftovers-six.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
