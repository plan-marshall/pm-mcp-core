# Landing Analysis: PLAN-V2-285 — the seed order and the statement sweep (shipped: D1 partly, D2 met in scope; six providers keep the redraw, no layer-3 defect)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #823 (merge commit `e8816715`, Deliverable 1) and #828 (merge commit `ec735c2d`, Deliverable 2), both squash through the merge queue, 2026-12-10

> Landing record, written by the `analyze` verb on 2026-12-10 (thirty-ninth pass) from the lane's landing message
> `rb-v2-285-test-sweep-seed-order-and-statements-remainder-001` (`merge_state=merged`, `deliverables_done=1` of `2`, the
> lane counting only the fully met deliverable; a lead, not a fact; `total_tokens` and `plugin_version` unknown,
> `self-review: clear`, sonar 0 new issues, 0 unresolved threads), both merged changes and one read-only three-layer leaf
> (`general-purpose`, read-only brief; it ran no build). PRs #823 and #828 were read as merged through the `ci`
> abstraction; `review-gate` re-read for both: 0 threads, 0 body findings, `merge_allowed: true`. PR #820 of this plan was
> closed unmerged on the operator's word and #823 opened from the same branch (the lane's own record). The orchestrator
> re-read, at `origin/main`: `RoleValidationTableTest.java:66-76` (the provider `refusals()` still calls
> `RoleFixtures.reseed()` and builds fixtures eagerly), `DefaultUnitLoaderTest.java:154-164` (`writtenAuthor` compares
> `UnitFixtures.PROJECT_AUTHOR` with the author read back from units written from the same static) and
> `UnitFixtures.java:100-108` (`requireSeeded()` tests `PROJECT_AUTHOR == null` only). The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`, build server `down`.

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1(a) provider and consumer share one draw | partly | the converted providers are fixed; six providers in four files keep the redraw and eager build (L2-1) |
| 1(b) the author the written unit carries | met by form | the assertion compares a static with itself; what fails when the reseed is removed is `requireSeeded()`, and only in a fresh JVM (L2-2) |
| 1(c) a guard per hub | partly | guards for three hubs (`FindingTest`, `WorkerStateCodecTest`, `UnitFixtures`); none for `RoleFixtures`, `QualificationFixtures`, `ValidationFixtures`, `QuestionRecordCodecTest`, `TaskFixtures` (L2-3) |
| 1(d) recount of class-load draws | met | 271 draws in static initialisers of pm-core and pm-workflow against the lane's 269, none without a comment on the same line or the line above (the text of each reason not verified) |
| 2(a) the statements name their contract | met by form | 96 "every datum" classes before, 62 after: 34 rewritten, as the lane says; of eight statements checked, five confirmed, two contradicted (L2-4), one not borne (L2-5); three untrue statements stand (L2-6) |
| 2(b) the draw-free controllers | met in scope | tree-wide at `ec735c2d`: pm-core 280, pm-workflow 125, pm-runtime 251, providers 65 classes carry the controller; pm-core, pm-workflow and the providers have none that draws nothing (four draw only through the hub `QualificationFixtures.reseed()`, so their controller is used); the lane's "crude 30" is not reproduced; six classes in pm-runtime carry it without a draw, outside this spec's scope |
| 2(c) the per-class table | not shown by reading | the table lives in the PR bodies, not in the repository |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing, a fresh context.
- **Verdict:** layer 1 findings (the spec's "crude 30" and one clause that holds only in a fresh JVM); layer 2 findings (two majors, minors); layer 3 not applicable by the diff (both landings change test files only; the production rules do not apply). The orchestrator re-read the three points named above; the leaf's counts stand as its own.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (minor, spec defect) | D2(b) names 18 classes and a crude 30; tree-wide the in-scope count is 0, the six draw-free controller classes are in pm-runtime, which the spec excludes (the PLAN-V2-126 family) | checked | refutes | leaf, `git grep` at `ec735c2d` |
| L1-2 (minor, spec defect) | D1(b) "removing the reseed fails with `-Dtest` alone" holds only in a fresh JVM: `reuseForks=true` (`pm-workflow/pom.xml:182`) lets a `PROJECT_AUTHOR` left by an earlier class survive in a module run | checked | confirms | `UnitFixtures:100-108` |
| L1-3 (minor, spec defect) | D2(a) "only in a class whose statement names its contract" is checkable by form, not by truth | checked | confirms | leaf |

**Layer 1 verdict:** findings — three minor spec defects (the spec is archived with this landing)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1(a) | `FindingTest`, `WorkerStateCodecTest`, `QuestionRecordCodecTest`, `RoleArtifactValidatorTest` | `providersDrawNothing` compares `HEAD`, `FINDING_ID` and `SUMMARY` before and after, so a re-added `reseed()` fails it | six providers keep the redraw (L2-1) | checked |
| 1(b) | `DefaultUnitLoaderTest.writtenAuthor`, `ProjectStepBindingTest.agreeingTriple` | `unseededHubRefused` (`:306-312`) can fail | the author assertion is tautological (L2-2) | checked |
| 1(c) | `requireSeeded()` | as 1(a) | three hubs only (L2-3) | checked |
| 2(a) | the rewritten statements | `EnrolmentCodecTest.canonicalOrder` takes its budgets from the golden `FULL` document in a reverse-ordered map, so the writer's sorting is observable and the test can fail | the stray write to `.plan/local/git-placeholder-ignore` is in neither merge diff | checked |

- **L2-1 (major):** `RoleValidationTableTest.java:71-73`, `JudgeCheckTest.java:172-174`, `QualificationRecordCodecTest.java:166-168` and `:206-208`, `RoleDigestTest.java:60-62` and `:113-115`: the provider still calls `RoleFixtures.reseed()` or builds the fixture eagerly, the pattern D1(a) names ("every provider of a converted hub that builds a fixture"). The comment at `RoleValidationTableTest:72` even states it ("the provider runs before any test setup"). `RoleDigestTest`'s arguments are lazy lambdas, so only the provider draw sits outside the seed. The arguments of these providers come from a draw other than the consumer's seed.
- **L2-2 (major):** `DefaultUnitLoaderTest.writtenAuthor` compares `UnitFixtures.PROJECT_AUTHOR` with the author read back from units written from that same static, so the equality holds for any stale or constant value; what fails when the reseed is removed is `requireSeeded()` (`UnitFixtures:102-106`), not the assertion, and it is called only from `writeUnits` (`:203`). Other consumers read `RESERVED_AUTHOR`, `OTHER_PERSON`, `OTHER_PERSON_AUTHOR` and `PROJECT_AUTHOR_LINE` unguarded (`ProjectUnitLoaderTest:199,217,247,271`), and a stale value from an earlier class passes (L1-2).
- L2-3 (minor): D1(c) is met for three hubs; `RoleFixtures`, `QualificationFixtures`, `ValidationFixtures`, `QuestionRecordCodecTest` and `TaskFixtures` have no guard.
- L2-4 (minor): `RecordedQualificationTest:50` calls the agreement levels arbitrary inputs; the test depends on their relations (85 qualifies at 80 and not at 90, gap 5 against 9). `TaskProtocolInterleavingTest:40` names a "re-offer budget" the class does not hold (it asserts `LOST` and `ATTEMPTS_SPENT`); its listed invariants do match.
- L2-5 (minor): `DiagnosticCollectorRedactionTest:35-40` keeps the controller, but its only draw is the class-load `SECRET`, which runs before the controller seeds; D2(b) is met by form there. `EnrolmentCodecTest:461` still draws `CoreGenerators.projectEnrolments().next()` with no controller, and its new statement at `:59-60` does not say so.
- L2-6 (minor): three "every datum" statements stand and are not true: `CommandDispatchFixtures.java:46` (the class draws job and question ids, `:314,:326`), `ShippedRolesTest.java:34` (`RoleFixtures.valid()` draws harness and model, `:79`) and `OutlineCoverageTest.java:30` (`ValidationFixtures.reseed()` in its `@BeforeEach`). The lane's "the remaining 62 read true" does not hold for these.
- L2-7 (minor): `RoleArtifactValidatorTest.offTrackThresholds()` (`:211-218`) derives its cases from `signal.compiledThreshold() + 1.0` and `floor() - 0.5` instead of the earlier literals, so a changed compiled threshold no longer fails it (whether another test pins them is not shown); the lane's `RoleArtifactValidatorTest` re-indent is a gate rewrite of 92 lines.

**Layer 2 verdict:** findings — two majors (L2-1, L2-2), minors

### Layer 3 — Correct

Both landings change files under `src/test` only; no production rule applies and no runtime defect is possible. Weak points are L2-2 (the stale-static hole of `requireSeeded()`), the production-derived bounds (L2-7) and the unseeded draws (L2-5). The hub statics are unsynchronised; no parallel execution is configured, so no thread risk today.

**Layer 3 not shown by reading:** the assertion-message scanner and the per-class table (the PR bodies are not in the repository).

**Layer 3 verdict:** clean (test-only landing)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | assertion messages 20-60 characters | conforms | the added assert lines, mechanically |
| CLAUDE.md Code Standards | no Mockito/Hamcrest, no new hand-written double, no AAA comments | conforms | the diffs add records, enums and static helpers, no fakes |
| CLAUDE.md Code Standards | test data from `cui-test-generator`, no `Random` | deviates (minor) | `DiagnosticCollectorRedactionTest:40` class-load draw, `EnrolmentCodecTest:461` unseeded draw, `TaskProtocolInterleavingTest` `new Random(seed)` fuzz driver (old) |
| statement rule of this plan | "every datum" is true | deviates (minor) | L2-6 |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1: L2-3, the five hubs without a guard | minor | `RoleFixtures`, `QualificationFixtures`, `ValidationFixtures`, `QuestionRecordCodecTest`, `TaskFixtures` |
| M-2: L2-4 to L2-7 | minor | per the Layer 2 list |
| M-3: the six pm-runtime classes with a controller and no draw | minor | `RecordedUsageEvaluationTest`, `BootTimeTickerTest`, `SleepSpanObserverTest`, `WarmServingTest`, `WorkerDrainParticipantTest`, `WorkerSupervisorLaunchTest` (the PLAN-V2-126 family) |
| M-4: `requireSeeded()` catches an unset hub, not a stale value; the lane's proposed per-invocation token and a scanner test over `src/test/java` for a controller without a draw | info | `UnitFixtures:102-106` |

## Metrics and Anomalies

- Tokens: unknown (the tracked defect). Duration: two pull requests over 2026-12-09 and 2026-12-10, four CodeRabbit quota refusals on #820, then #823 recreated at the operator's word.
- Anomalies: the closed #820; a `quarkus-alignment` 429 on #828, rerun green; a stray write under `.plan/local/` by the lane, corrected in the same step; one commit of #823 bundles four concerns (not repairable without a force-push, which the lane forbids).

## Routing and Merge Behavior

- Review: CodeRabbit reviewed `cb284ea0` (#823) and `d3ef6dfe` (#828), 7 minor findings, all fixed or answered; Sourcery refused (quota until 2026-12-21). `review-gate` re-read for both: 0 threads, 0 body findings, equal to the landing.
- CI/merge: #823 merged as `e8816715`, #828 as `ec735c2d`. Sonar: 0 open at the heads the lane read (`337fd1ae`, `24d2a1bd`, `0e4f835a`); not re-read against the merge heads.

## Reconciliation Actions

- Queue row `PLAN-V2-285`: `running` to `shipped`, `pr` `#828`, `landing` `landings/PLAN-V2-285.md`, `plan_marshall_plan_id` `rb-v2-285-test-sweep-seed-order-and-statements-remainder`.
- `epic.md`: the 283 annotation of the seed order is closed in part; L2-1 and L2-2 are carried as an Open Defect entry (below), not fixed here.
- The inbox message consumed and archived, then the pair archived.

## Follow-Ups

- L2-1 and L2-2 are layer-2 majors; per the plan profile they are named here and become a spec only on the operator's word. The smallest sound fix: convert the six providers to lazy arguments and add the five missing guards, and make `writtenAuthor` compare against a value the reseed draws independently of the static it reads back.
- Interaction with the plan that ran beside it: PLAN-V2-141 (held on the operator's word until this plan and 276 landed) reads these test trees; the statements, controllers and hubs it re-reads are the ones this landing changed, so its Re-ground record of 2026-12-09 is to be re-read at its outline.
