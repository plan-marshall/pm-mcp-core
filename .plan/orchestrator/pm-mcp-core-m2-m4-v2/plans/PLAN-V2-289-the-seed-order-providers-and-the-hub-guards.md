# PLAN-V2-289: The two layer-2 majors of PLAN-V2-285: six providers keep the redraw, and the author assertion and the hub guards cannot fail

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the landing of PLAN-V2-285 (#823 `e8816715` and #828 `ec735c2d`, 2026-12-10; record `landings/PLAN-V2-285.md`, findings L2-1 and L2-2 with L1-2 and L2-3). Two layer-2 majors of a test-only landing, reported in the turn the orchestrator recorded them; staged on the operator's word of 2026-12-10 ("as recommended", continue and emit).
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-289-the-seed-order-providers-and-the-hub-guards.md` and is queued as one row file, `queue/PLAN-V2-289.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every guard is proved by a run in which it fails when its subject is broken; R12: no log record expected.)

Plan parameters:

- R06 developer documentation: no module documentation changes; the statements of the touched test classes are the documentation; layout: workstream WS-11.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Two layer-2 majors and the findings that share their files, one deliverable each. The landing is test-only; no production code changes. **(1) Six providers of four classes keep the redraw and the eager fixture build that PLAN-V2-285 D1(a) named.** `RoleValidationTableTest.java:71-73` (`refusals()` calls `RoleFixtures.reseed()` and builds `RoleFixtures.valid().artifact()`, `enrolled()` and `catalogue()` eagerly; its own comment says "the provider runs before any test setup"), `JudgeCheckTest.java:172-174` (`recordsOfEveryReason`), `QualificationRecordCodecTest.java:166-168` and `:206-208`, and `RoleDigestTest.java:60-62` and `:113-115` (whose arguments are lazy lambdas, so only the provider's draw sits outside the seed): the provider arguments come from a draw other than the consumer's seed, which is the defect D1(a) of PLAN-V2-285 was written to remove. **(2) The author assertion and the hub guards cannot fail on the mistake they are written for.** `DefaultUnitLoaderTest.writtenAuthor` (`:154-164`) compares `UnitFixtures.PROJECT_AUTHOR` with the author read back from units written from that same static, so the equality holds for any stale or constant value; what fails when the reseed is removed is `requireSeeded()` (`UnitFixtures.java:100-108`), which tests `PROJECT_AUTHOR == null` only, is called only from `writeUnits` (`:203`), and is blind to a stale value left by an earlier class in a reused JVM (`reuseForks=true`, `pm-workflow/pom.xml:182`), so the clause of D1(b) holds only in a fresh JVM; other consumers read `RESERVED_AUTHOR`, `OTHER_PERSON`, `OTHER_PERSON_AUTHOR` and `PROJECT_AUTHOR_LINE` unguarded (`ProjectUnitLoaderTest:199,217,247,271`). D1(c) ("a guard per hub") is met for three hubs (`FindingTest`, `WorkerStateCodecTest`, `UnitFixtures`); `RoleFixtures`, `QualificationFixtures`, `ValidationFixtures`, `QuestionRecordCodecTest` and `TaskFixtures` have none. **No change outside these tests and their hubs' test-side helpers; no production file is edited; every suite that passes today passes with the same test count per class, except the tests this plan adds.**

## Deliverables

Two deliverables, one pull request each, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **A provider draws nothing before the seed (landing 285 L2-1; tests first, R10).** (a) Verify first, at the head of `main`: for each of the six providers say whether its arguments can be made lazy (a supplier or an enum the test body resolves after `@BeforeEach`), and re-count the providers of both test trees that call a hub's `reseed()` or build a hub fixture eagerly (`git grep` for `The provider runs before` and for a `reseed()` inside a `static Stream<Arguments>`), naming the count and the commit. (b) Every provider found is converted so it draws nothing before the consumer's seed and builds no fixture eagerly; a provider that cannot be made lazy says why in a one-line comment the scan accepts. (c) A guard per provider class fails at the head and after a mutation that re-adds the reseed (`providersDrawNothing`, the shape of `FindingTest`, comparing the hub's values before and after the provider call), shown by a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **The author assertion compares an independent value and every hub has a guard that can fail (landing 285 L2-2, L2-3 and L1-2; tests first, R10).** (a) `writtenAuthor` and `ProjectStepBindingTest.agreeingTriple` compare the author read back with a value the reseed draws independently of the static the units were written from, or with the units' text, so a stale or constant static fails them (a test that fails at the head when the static is stale). (b) `requireSeeded()` of `UnitFixtures` detects a stale value of any hub field, not only an unset one (for example a per-reseed token compared in the writer and the readers), and every consumer that reads a hub field goes through it, so the clause "removing the reseed fails" holds in a module run as well as in a fresh JVM; a test calls the hub with a stale value and expects the refusal. (c) A guard of the shape of `unseededHubRefused` exists for `RoleFixtures`, `QualificationFixtures`, `ValidationFixtures`, `QuestionRecordCodecTest` and `TaskFixtures`, each failing when its hub is read before its reseed, shown by a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:**
- Re-read first at the head of `main` (the analysis read `ec735c2d`; drop what a merge since then settled and name the commit).
- D1: (a) the verify-first note names the count of providers and the commit; (b) no provider of either test tree calls a hub's `reseed()` or builds a hub fixture before the consumer's seed, except the ones that say why; (c) each converted class has a guard that fails when the reseed is re-added, with a failing run id.
- D2: (a) a stale or constant static fails `writtenAuthor` (a test that fails at the head); (b) `requireSeeded()` refuses a stale value and every hub reader goes through it, so the clause holds in a module run; (c) each of the five hubs has a guard that fails when it is read before its reseed.
- **No claim that outruns the evidence:** a guard that cannot fail on the mistake it names (an assertion on a value read from the same static, a guard that only trips on an unset hub) is reported as met by form.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core,pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **Test files only.** No production file is edited, no assertion is weakened, no test is deleted; a statement of a touched class stays true to the class.
- **A guard is a test that can fail.** Each new guard is run once against a scratch mutation (the reseed re-added, the static stale) and the failing run id is recorded; the mutation is not committed.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Residue Carried (not deliverables; the minors of the landing)

Fixed in the same pull request only where the file is already open for D1 or D2 and the change is one line with its test; otherwise left in the landing record `landings/PLAN-V2-285.md`.

- 285 L2-4 (two statements misnamed: `RecordedQualificationTest:50` calls the agreement levels arbitrary, `TaskProtocolInterleavingTest:40` names a re-offer budget the class does not hold), L2-5 (`DiagnosticCollectorRedactionTest:35-40` keeps the controller for a class-load draw, `EnrolmentCodecTest:461` draws with no controller), L2-6 (three untrue "every datum" statements: `CommandDispatchFixtures.java:46`, `ShippedRolesTest.java:34`, `OutlineCoverageTest.java:30`), L2-7 (`RoleArtifactValidatorTest.offTrackThresholds()` derives its cases from production).
- The six `pm-runtime` classes with a controller and no draw (`RecordedUsageEvaluationTest`, `BootTimeTickerTest`, `SleepSpanObserverTest`, `WarmServingTest`, `WorkerDrainParticipantTest`, `WorkerSupervisorLaunchTest`) belong to the `pm-runtime` family PLAN-V2-126 covered.

## Claim Labels

All points are the findings of the landing analysis of PLAN-V2-285; the outline re-reads each before it acts. The orchestrator re-read `RoleValidationTableTest:66-76`, `DefaultUnitLoaderTest:154-164` and `UnitFixtures:100-108` at `origin/main` on 2026-12-10.

- OBSERVED: `RoleValidationTableTest.refusals()` still calls `RoleFixtures.reseed()` and builds fixtures eagerly, with the comment "The provider runs before any test setup, so it draws the fixture values itself" (`:71-76`); the other five providers were found by the analysis' search for that sentence and are named above.
- OBSERVED: `DefaultUnitLoaderTest.writtenAuthor` compares `UnitFixtures.PROJECT_AUTHOR` with the author of units written from that static (`:154-164`); `requireSeeded()` tests `PROJECT_AUTHOR == null` only (`UnitFixtures.java:102-106`).
- HYPOTHESIS: the six providers can be made lazy without changing a display name or a test count; the outline reads each (verify-at-outline).
- HYPOTHESIS: a per-reseed token (or the hub's own draw sequence) can detect a stale value without a second static; the outline picks the shape.
- HYPOTHESIS: `reuseForks=true` is still set at `pm-workflow/pom.xml:182` (verify-at-outline).
- Verify-first clause: the outline re-counts the providers and the hubs at the head of `main` before it converts them; a refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/role/RoleValidationTableTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/qualification/JudgeCheckTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationRecordCodecTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/RoleDigestTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/RoleFixtures.java`, `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationFixtures.java`, `pm-core/src/test/java/de/planmarshall/core/spi/validation/ValidationFixtures.java`, `pm-core/src/test/java/de/planmarshall/core/store/QuestionRecordCodecTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskFixtures.java`.
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/DefaultUnitLoaderTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitFixtures.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/unit/ProjectUnitLoaderTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/unit/ProjectStepBindingTest.java`.

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`. No production file, no `pom.xml`, no shipped `.properties` or `.schema.json` change. The residue classes are touched only for the one-line items above.

## Dependencies and Sequencing

- Depends on: PLAN-V2-285
- PLAN-V2-285 is shipped (#823, #828). The plan overlaps PLAN-V2-141 on the test trees of `pm-core` and `pm-workflow`: the gate decides at emit, and the operator decides the overlap prompt.
- Not here: the `pm-runtime` controller classes (PLAN-V2-126 family), the production-derived bounds of `RoleArtifactValidatorTest` (a minor of the landing record).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-289-the-seed-order-providers-and-the-hub-guards.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
