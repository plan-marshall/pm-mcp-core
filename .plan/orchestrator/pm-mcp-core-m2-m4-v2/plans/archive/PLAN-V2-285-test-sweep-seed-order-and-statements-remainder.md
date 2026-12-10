# PLAN-V2-285: What PLAN-V2-277 left of the test sweep: the seed order that is guarded and not only called, and the statements and controllers of the "every datum" sweep

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the landing of PLAN-V2-277 (#815, `3be70470`, 2026-12-09; record `landings/PLAN-V2-277.md`), which merged with D1 and D2 met, D3 partly (a and b built by form, c and d not built), D4 not built and D5 partly; the lane's own landing message and the three-layer analysis of 2026-12-09
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-285-test-sweep-seed-order-and-statements-remainder.md` and is queued as one row file, `queue/PLAN-V2-285.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (PLAN-V2-268 read `r8`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R14, R15, R17, R18, R19, R20. (R10: the guard of Deliverable 1 is a test, tests first; R14 because the sweep edits tests of `core.store`; R15 because it edits `pm-workflow` tests.)

Plan parameters:

- R06 developer documentation: none beyond the statements Deliverable 2 corrects; no ADR is expected (renumbered against `origin/main` if one is taken, R11); layout: workstream WS-11.
- R12: none (no log message is added).
- **Read the skills first (R20).** `cui-testing`, `junit-core`, `java-core`, `java-lombok`, `java-null-safety` and `javadoc` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read. Read R20 as "the test can fail for the thing it names", not as "the test calls `Generators`".


## Objective

PLAN-V2-277 shipped its first two deliverables (the limits key escape is refused with the diagnostic, and the limit constants fail their tests) and left the rest of its sweep. This plan is that rest, in two deliverables. (1) **The draws that run before a seed are called away, not guarded.** The lane added a `reseed()` at the start of the providers `FindingTest.sourceFamilies()`, `headRequiringSources()` and `requiredMembers()` and `WorkerStateCodecTest.variants()`, and a reseed in three loader tests; the analysis found that this only prevents the null pointer: the provider draws its arguments from one seed and the consumer's `@BeforeEach` then redraws the statics the test reads from another, so the arguments and the statics are no longer one draw and a replay does not reproduce the provider's values; `DefaultUnitLoaderTest` asserts nothing about the author the reseed writes, so its reseed can be removed with the suite staying green (the lane measured exactly that); the build guard (the old D3(c)) and the complete recount of class-load draws (the old D3(d); the lane's line-based search finds hundreds, not about 34) were not built. (2) **The old Deliverable 4 was not built at all:** the 95 files (118 by the cleanup's re-ground) that say "every datum", the generator controllers without a draw (18 by the landing, 30 by a crude count), the per-class table. **No behaviour change; every suite that passes today passes with the same test count per class, except the tests this plan adds.**

## Deliverables

Two deliverables, one pull request each (CodeRabbit refuses a pull request over 100 files; Deliverable 2 is cut by module if it exceeds that), one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **A draw before a seed is ended and guarded, not only called away (landing F1, F1b, F2, F7; tests first, R10).** (a) The providers `FindingTest.sourceFamilies()`, `headRequiringSources()` and `requiredMembers()` and `WorkerStateCodecTest.variants()` (and every provider of a converted hub that builds a fixture) share one draw with their consumer: today the provider calls `reseed()` and the consumer's `@BeforeEach` reseeds again, so the arguments the provider yields and the statics the test reads are two draws; either the provider yields only discriminators (a name, an enum value) and the test builds the fixture from the reseeded statics, or the consumer does not redraw what the provider drew. (b) `DefaultUnitLoaderTest` and `ProjectStepBindingTest` assert the author the written unit carries (`UnitFixtures.PROJECT_AUTHOR`), so removing their reseed fails them; `ShippedRolesTest` is read first (its only `RoleFixtures` use may be a keyword refusal the reseed cannot change). (c) A guard that fails when a hub static is read before a reseed: a test per hub that reads each static of a class whose reseed has not run and fails when one is unset, or a provider-order test that runs the provider alone; the outline picks the one that can fail. (d) The count of class-load draws is redone with the Grep tool and a pattern that sees continuation lines and helper-based draws (the lane's line-based search found hundreds, not the ~34 the spec named), every hit carries its one-line reason or moves into the seed; the pattern and the before and after counts are in the pull request body.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The statements are true and the controllers are used (landing F10, B, F8, D4(a), D4(e); R20).** (a) Each of the 95 files that say "every datum" gets a statement that names what is the contract in that class (a wire format, a reason code, a schema string, a golden value) and nothing else, or its drawn data; `EnrolmentCodecTest:59` and its budget map (`canonicalOrder`, `:216-218`) are the named case: the budget keys are wire-shaped, the values `60L` and `900L` are not. (b) The 18 classes with an `@EnableGeneratorController` and no draw either draw their data or lose the controller; the outline lists them (pm-core: `BuildLogTextSurrogateBoundTest`, `DiagnosticCollectorRedactionTest`, `EffectiveConfigKeysSchemaParityTest`, `EffectiveConfigKeysTest`, `RoleNameSingleDefinitionTest`, `HarnessIdTest`, `IdentifierSpecificationParityTest`, `RoleNameTest`, `DeletedMemberRefusalTest`, `LessonCodecControlCharacterTest`; pm-workflow: `ComposedUnitRecordsTest`, `CompositionChecksTest`, `InstancePrunerRecordsTest`, `PlanInstanceResourcesTest`, `ProjectOnboardingStartTest`, `ProductRegistriesTest`, `ProductRegistriesWiringTest`, `VerificationContextRecordsTest`, `UnitInterfaceChecksTest`; re-count first, the leaf's two counts differ). (c) The per-class table of the pull request covers every class of both test trees the plan touches, not the touched classes of the earlier plan only, with the failing scratch mutation per restored test.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the analysis read `3be70470`, `landings/PLAN-V2-277.md`; the orchestrator re-read `FindingTest.java:130-162` and `WorkerStateCodecTest.java:160-172`: the providers call `reseed()` and the consumer `@BeforeEach` reseeds again; drop what a merge since then settled and name the commit).
- D1: (a) a provider and its consumer share one draw: the arguments the provider yields and the statics the test reads after its `@BeforeEach` are the same values, shown by a test that fails when the consumer reseeds after the provider (a scratch mutation with its log id), or the provider yields only discriminators and the test builds its fixture from the statics. (b) `DefaultUnitLoaderTest` and `ProjectStepBindingTest` assert the author the written unit carries, so `-Dtest=DefaultUnitLoaderTest` alone fails when its reseed is removed (a failing run id; this clause is the old "Test order" clause, which the lane showed unmeetable as written because the test asserted nothing about the author); `ShippedRolesTest` is read first: if the only `RoleFixtures` use is `refusesAReservedKeyword` and the reseed cannot change its result, the progress note says so and no reseed is added. (c) a guard that fails when a hub static is read before a reseed: a test per hub that reads each static of a class whose reseed has not run and fails when one is unset, the outline picks the one that can fail. (d) the recount of class-load draws is done with the Grep tool over `pm-core/src/test` and `pm-workflow/src/test` with a pattern that sees continuation lines and helper-based draws (`WorkerStateCodecTest` `DIGEST` and `HEAD` are already in `reseed()`), every hit carries its one-line reason or moves into the seed; the pattern and the before and after counts are in the pull request body.
- D2: the Grep tool over `pm-core` and `pm-workflow` finds "every datum" only in a class whose statement names its contract (the count is re-read first: 95, 118 or another), the generator controllers without a draw are used or removed (the list is re-counted first), and the per-class table covers every class the plan touched, with the failing scratch mutation per restored test; `EnrolmentCodecTest:59` and its budget map are the named case.
- **No claim that outruns the evidence:** a Done-when met by form (a controller, a one-line statement, a `reseed()` call) and not by a failing scratch mutation is reported as met by form.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone, see PLAN-V2-284 Deliverable 3), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` are green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **Quality must not fall.** No assertion is weakened to make a merge fit; a test that is removed is removed only with its retention row and a break-the-code run.
- **No new hand-written double.** Doubles are EasyMock (CLAUDE.md Code Standards); no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone:** a double blank line in an import block or an indentation the gate enforces stays (the lane of PLAN-V2-277 and of PLAN-V2-284 both found the gate reverts such a cleanup).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

All points are the findings of the landing analysis of PLAN-V2-277, read at `3be70470`; the outline re-reads each before it acts.

- OBSERVED: `FindingTest.java:138-150` and `WorkerStateCodecTest.java:165-170` call `reseed()` at the start of the provider (re-read by the orchestrator at `3be70470`), and the consumer `@BeforeEach` reseeds again (the leaf's reading, not re-read).
- HYPOTHESIS: the provider's arguments and the statics the test reads after the consumer's `@BeforeEach` come from different draws, so a replay does not reproduce the provider's values; confirm or refute at `FindingTest.java:68-69` and `:138-160` (verify-at-outline).
- OBSERVED: `DefaultUnitLoaderTest` stays green with its `@BeforeEach` reseed removed (the lane's measurement, `maven-2026-12-09-064721.log`, not re-run).
- HYPOTHESIS: "every datum" appears in 95 test files at the head (the lane's count) while the cleanup's re-ground counted 118 and a pattern is needed that sees both; confirm or refute with the Grep tool (verify-at-outline).
- HYPOTHESIS: 18 test classes carry a generator controller and draw nothing (30 by a crude count); confirm or refute per class (verify-at-outline).
- Verify-first clause: the outline reads the hubs named, `UnitFixtures` and `RoleFixtures` at the head of `main` before it chooses the shape of Deliverable 1's guard.

## Expected Surface

Declared by file where named; the classes of the sweep are named per class by the outline (`pm-core/src/test/java/`, `pm-workflow/src/test/java/`).

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/findings/FindingTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/WorkerStateCodecTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/QuestionRecordCodecTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/EnrolmentCodecTest.java`, `pm-core/src/test/java/de/planmarshall/core/profile/LoadedProfileContractTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/ShippedRolesTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/RoleFixtures.java`.
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitFixtures.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/unit/DefaultUnitLoaderTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/unit/ProjectStepBindingTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/package-info.java`.
- OBSERVED: the schema parity tests `AuditSchemaParityTest`, `MetricsSchemaParityTest`, `ChangeLedgerSchemaParityTest` and the test classes of the "every datum" sweep and the 18 controller classes, named per class by the outline (`pm-core/src/test/java/`, `pm-workflow/src/test/java/`); `IdentifierGeneratorTest`, `TaskProtocolReOfferTest` for the separate cleanup commit.

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`. No `pom.xml`, no shipped `.properties` or `.schema.json` change.

## Dependencies and Sequencing

- Depends on: PLAN-V2-277
- PLAN-V2-277 is shipped (#815). PLAN-V2-141 (staged, held) shares about 18 files with this plan's surface and waits for it.
- Overlaps at class level, decided by the gate at emit: PLAN-V2-141 and any running plan that edits a test class of the sweep.
- Not here: the pm-runtime and provider test classes (PLAN-V2-126 family), the assertion messages (PLAN-V2-101, 102, 103), the limits constants and key escape (shipped by PLAN-V2-277).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-285-test-sweep-seed-order-and-statements-remainder.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
