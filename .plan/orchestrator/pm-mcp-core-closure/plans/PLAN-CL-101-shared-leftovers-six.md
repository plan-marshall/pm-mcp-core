# PLAN-CL-101: The sixth shared leftover plan: the unwired record entry points with no owed row, the footprint tests without generators, and the status-read test that counts the wrong thing

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: process-and-overview and plan-footprint (open items; the package rows stay `open` until their owed-outside rows land)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-101-shared-leftovers-six.md` and is queued as one row file, `queue/PLAN-CL-101.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the successor of `PLAN-CL-100` as the epic's ONE shared leftover plan (operator rule of 2026-12-13): `PLAN-CL-87` and `PLAN-CL-100` shipped and their landings left majors that sit on no staged plan's location.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20, R24. (R10: every claim is proved by a test that fails first; R15: `pm-workflow` code; R24: a new entry point with no caller is a row of `owed-outside.adoc`.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-finalize.adoc` and `workflow-plan.adoc` only where a statement changes; no new ADR unless a design decision is taken (then the next free number of its directory at outline time, R11).
- R12 log message holders: none; no deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`; say in the first progress note which you read.

## Objective

Two deliverables, three defects the `PLAN-CL-87` landing (`landings/PLAN-CL-87.md`, merge `a4aa8658c`) and the `PLAN-CL-100` landing (`landings/PLAN-CL-100.md`, merge `292a35170`) left in merged code and its register: the record store and writer entry points of `PLAN-CL-87` have no caller and no owed-outside row, the three footprint test classes use no generator although the repository rule demands one, and the test that stands for "the status is read once per `contributions()` call" counts a call of the `Records` seam and never observes a read of the status document. Later leftovers that fit no staged plan on a similar location are appended here (cap 8 for additions, 5 as staged: a further addition needs a new shared plan) until it is launched.

## Provenance

- Deliverable 1: the `PLAN-CL-87` landing, three-layer read at merge `a4aa8658c`, re-read by the orchestrator at that commit: `FootprintCaptureTest`, `FootprintResolverTest` and `FootprintReconciliationTest` (`pm-workflow/src/test/java/de/planmarshall/workflow/finalize/`) carry no `@EnableGeneratorController` and no `Generators.` call, and use literals such as `"a.java"` and `"a".repeat(40)` that are not a wire format, a code or a fixture path (CLAUDE.md, Code Standards: test data come from `cui-test-generator`; a literal stays only where it is the contract and the test says so). The `PLAN-CL-100` landing, re-read at merge `292a35170`: `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall` (`:386-415`) builds an EasyMock `Records` whose `waiverRequests()` increments a counter named `statusReads`; the status document is read inside the real `StoredRecords.waiverRequests()` through `status()` (`PlanNeedsOperator.java:124`, `:132-134`), which the mock never reaches, so the test passes at `916b5fc7e` and a second private read of the status would pass it too (the original defect of `PLAN-CL-99` was exactly such a second read, the removed `paused()`).
- Deliverable 2: the `PLAN-CL-87` landing, re-read at `a4aa8658c`: `doc/plans/owed-outside.adoc` carries rows for the Phase 4 unit text and routes, the git adapter and the capture triggers (`:1405-1417`) and for the `store_tampered` live read (`:1856-1858`), and none of them names a caller of `ReferencesRecord.deriveFootprint`, `ReferencesStore.write`, `ReferencesStore.persistCapture`, `ReferencesStore.snapshot`, `PlanTaskWriter.amend` or the amend route for task status changes; `git grep` at the merge finds no `src/main` caller of any of them outside the new classes.
- Owed outside: the assembly's wiring of the Phase 4 routes and the capture triggers (see `doc/plans/owed-outside.adoc`).

## Deliverables

Two deliverables, tests first. Each re-reads its points at the head of `main` first and says in the progress note what it found. A part not built is said so in the landing message and the pull request. Every "Done when" below says "fails at `{sha}`" only for behaviour this plan introduces, and "holds at" for a preservation clause.

1. **The footprint tests draw their data from generators and the once-per-call test observes the status read (tests first, R10, R15, R20).** (a) Verify first, at the head of `main`: read the three footprint test classes, `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall`, `PlanNeedsOperator.StoredRecords` (`waiverRequests`, `status`, `planQuestions`) and the generators `pm-core:tests` and `pm-workflow` offer for paths and commit ids; say in the progress note what the head covers now and build only the rest. (b) The three footprint test classes carry `@EnableGeneratorController` and take paths, commit ids, counts and timestamps from generators (a new `TypedGenerator` in the module's generator package where none exists); a literal stays only where it is the contract (a porcelain line, a wire format) and the test says so in its display name or a one-line comment. (c) The once-per-call test counts reads of the real status: either through a `Records`-level status seam the production code reads once per call, or through a counting wrapper around the status read of `StoredRecords`; a test that adds a second status read to `contributions()` fails it. If the seam changes production code, a short ADR or a statement in `workflow-plan.adoc` says so. The display name and assertion messages say what is counted.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

2. **Every unwired record entry point is a row of the owed-outside register (R24).** `doc/plans/owed-outside.adoc` gains rows, one per unwired entry or one per group with the entries named, for `ReferencesRecord.deriveFootprint`, `ReferencesStore.write`, `ReferencesStore.persistCapture`, `ReferencesStore.snapshot`, `PlanTaskWriter.amend` and the amend route for task status changes, each with its recipient (the staged plans `PLAN-CL-43` and `PLAN-CL-47` where one names it, otherwise the assembly or a named later plan) and its package; the rows that still speak of `PLAN-CL-87` as staged or as a future deliverable (`owed-outside.adoc:597` and `:1661` say "staged", `:490` names its deliverable) say it shipped.
   - Skills: none
   - Persona: implementer

**Done when:** (1) the three footprint test classes enable the generator controller and no test of them builds a path, commit id or count from a bare literal that is not the contract (fails at `a4aa8658c`: none of the three carries `@EnableGeneratorController` or a `Generators.` call); the once-per-call test fails when `contributions()` is made to read the status document twice (fails at `292a35170`: the counter increments inside `waiverRequests()`, which the second read does not touch), and passes when it reads it once (matched control); (2) a search of `owed-outside.adoc` for each of the six entry points finds a row naming it with a recipient (fails at `a4aa8658c`: no row names any of them); no row in the register still calls `PLAN-CL-87` staged or its deliverable future.

## Standing Constraints

- Out of scope: the callers themselves (they are the recipients' plans), the routes and transport, and every wiring the register names as owed to the assembly.
- Owed outside: see Provenance.
- Orchestrator (2026-12-22, ~80 %): this plan is the sixth shared leftover plan, opened because `PLAN-CL-87` and `PLAN-CL-100` shipped and no staged plan sits on the location of these items; later leftovers that fit no staged plan on a similar location are appended here (cap 8 for additions, 5 as staged) until it is launched.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read from the `PLAN-CL-87` landing at `a4aa8658c` and the `PLAN-CL-100` landing at `292a35170` (2026-12-22) by read-only leaves and re-read by the orchestrator; the plan re-grounds each claim at its emit.

- OBSERVED: `FootprintCaptureTest`, `FootprintResolverTest` and `FootprintReconciliationTest` contain no `EnableGeneratorController` and no `Generators.` call.
- OBSERVED: `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall` increments its `statusReads` counter inside the mocked `Records.waiverRequests()`; the real status read is `PlanNeedsOperator.java:124` and `:132-134`.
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

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc` and `doc/Traceability.adoc` with every plan that closes a package; `PlanNeedsOperator.java` with nothing staged. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-101-shared-leftovers-six.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
