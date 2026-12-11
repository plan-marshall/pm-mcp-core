# Landing Analysis: PLAN-V2-268 — the remainder of 125 (shipped partly: D1, D2, D5 met; D3, D4 and D6 partly; four layer-3 majors)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #762, #769, #776, #780, #781, #785, #790, #801 (D3), #787 (D4), #795 (D5, D6), #802 (the D2 residue); the last merge is `b170aeb0` (#802), 2026-12-08

> Landing record, written by the `analyze` verb on 2026-12-08 (thirty-fifth pass) from the lane's landing message
> `rb-v2-268-remainder-of-125-generators-statements-parity-limits-001` (a lead, not a fact; `total_tokens` and
> `plugin_version` unknown), two earlier mid-flight readings (thirtieth and thirty-second pass) and one read-only
> three-layer leaf (`execution-context-level-3`) over `origin/main`. The orchestrator re-read `LimitProperties.decodedKey`
> (twice), the providers of `FindingTest` (`:68`, `:133`, `:141`) and `WorkerStateCodecTest` (`:60`, `:162`), the
> `UnitFixtures.reseed()` site (`:64`, `:80`), the absence of any `reseed()` call in `DefaultUnitLoaderTest` and
> `ProjectStepBindingTest`, and the origin of `UnitLimits` (`7d1720c8`, #321). The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`. No build, test or mutation run was repeated; the PR bodies, the mutation log
> ids and the per-class table were not re-read. Sonar at the merged heads is the lane's `0` and is not re-verified.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 tests that lost what they pin | **met** | landed in #762 by PLAN-V2-125, not re-read |
| D2 value-equality contracts | **met** | `LoadedProfileContractTest.shouldDistinguishOneComponent` (`:73-109`, #802) holds the four cases (harness id, set, state, record), each different by construction (re-read in the diff); the record case compares null with present only, so an `equals` that tests presence alone passes it |
| D3 one generator, no draw before the seed | **partly** | (a), (b) met: no `lower*` helper is left and both new generators have tests; the lane's counts reproduce (226 lines in 63 files in pm-core, 16 in 10 in pm-workflow). (c) met for the hub statics, **not** for the providers and consumers (F1, F1b, F2), and the counting command misses about 34 continuation lines and the helper draws of `WorkerStateCodecTest:70-71` (F7) |
| D4 true statements, labelled literals, classified `core/build` tests | **partly** | (b) the named controllers are resolved, but 18 classes in pm-core and pm-workflow still carry a controller with no draw (none among the spec's 13); (a) **not met**: 95 files still say "every datum" (50 pm-core, 45 pm-workflow) and `EnrolmentCodecTest:59` keeps the blanket over the budget literals the spec names; (e) the per-class table covers touched classes only |
| D5 parity tests that can fail | **met** | `AuditSchemaParityTest.rejectsWhatTheCodecCannotWrite` covers the three rejections on the record schema only, not head or index; `MetricsSchemaParityTest` has the `workerIdleRow` members, required, enumerations and controls; the mutation runs were not checked |
| D6 the limits reader reports what it says and its constants can fail | **partly** | (c) met (`exceedsByteLimit` is extracted and its test fails when the second disjunct is mutated); (d) met with overstatements; (a) **not met** (F5); (b) half met: value and overflow, **not a key** (F3) |

The lane's "D4 and D6 not met as written" is **true**; its "D3 met" is **overstated** (F1, F1b, F2); its finding C is **refuted** (below).

## Findings

**Layer 3 (majors):**
- **F3 (re-read, high):** `LimitProperties.decodedKey` (`:158-172`) calls `Integer.parseInt(raw.substring(index + 2, index + 6), 16)` without the guard `consumedByEscape` has: `key\u00ZZ` throws `NumberFormatException`, a truncated `key\u00` throws `StringIndexOutOfBoundsException`, both out of `read`, not the promised `IllegalStateException` naming resource and key. Every fixture puts the fault in the value. (The lane's finding A.)
- **F1 (re-read, high on the defect, medium on whether the suite is red today):** the `@MethodSource` providers `FindingTest.sourceFamilies()` and `headRequiringSources()` build from statics assigned only in `reseedFixtures()` (`@BeforeEach`, `:68`) and do not reseed at their start; a provider runs when the template is expanded, before that invocation's `@BeforeEach`. The suite is green by accident of JUnit's method-hash order (the leaf computed it; no run). A single-test run sees null members, and the provider data come from the previous test's seed, so a `@GeneratorSeed` replay cannot reproduce them, which is what D3(c) was written to end. The lane's "the providers reseed first" is false for this class.
- **F1b (re-read provider, high):** `WorkerStateCodecTest.variants()` (`:162`, used by `RoundTrip.roundTrip` `:227`) reads `ROLE`, `CONNECTED_AT`, `SKILL_URI` and others with no reseed; `new DeliveredSkill(SKILL_URI, …)` does `requireNonNull(uri)` (`WorkerState.java:366`), so the provider throws if the statics are unset. `QuestionRecordCodecTest.everyEvent` and `JudgeCheckTest.recordsOfEveryReason` do reseed; these two were missed.
- **F2 (re-read, high):** `DefaultUnitLoaderTest` (`writeUnits`) and `ProjectStepBindingTest` (`writeProject`) read `UnitFixtures.PROJECT_AUTHOR`, assigned only by `UnitFixtures.reseed()`, which only `ProjectUnitLoaderTest:82` calls; run alone the fixture author is the literal "null" (a string concatenation does not throw, so the tests stay green). `ShippedRolesTest:73` calls `RoleFixtures.valid()` without a reseed (minor, medium).
- **F5 (high):** the D6(a) constant tests (`UnitFrontmatterReaderTest:1026-1054`, `ProjectUnitLoaderTest:106-119`) compare `MAX_*` with the seam's output for the same resource: a constant hard-coded to today's value passes both, and the lane's own run shows 250 tests green. A test that can fail loads the class through a child-first `URLClassLoader` that defines `LimitProperties` itself (a parent-first loader finds the shipped resource); `ShippedRolesTest:75` already builds a `URLClassLoader` with a null parent.

**Layer 2 (minors):** `core-config.adoc:51-52` is false twice (the test proves the seam, not the constant; a malformed escape in a key is not refused with the key named), and `config/package-info.java` repeats the second; `workflow-dsl.adoc:28-30` is unchanged since #321 and omits overflow and a malformed escape; `pm-workflow/.../testing/generators/package-info.java:12-15` still says "one `TypedGenerator` per workflow type" (finding F); the `MetricsSchemaParityTest` class Javadoc (`:38-42`) describes only the task row (finding H).

**Layer 3 minors / weak tests:** F6 `LimitPropertiesTest.aValueAboveTheIntRangeFails` passes its own arguments to `intRanged`, and `aMalformedEscapeFails` (`:85-97`) asserts only strings a non-numeric refusal also carries (finding G, narrower than the lane says); F7 the counting command undercounts (every counted line has a reason comment; no hidden constant found in a sample of ten); F8 the 18 dead controllers; `ChangeLedgerSchemaParityTest:175-190` asserts `contains` (finding J); double blank lines in two import blocks (finding K).

**The lane's findings:** A, B, D, E, F, G, H, J, K confirmed (G narrower); I literal but harmless (the shipped `.properties` are untouched, only test fixtures and the unrelated pm-runtime `self-watch.properties` changed). **C is refuted:** `UnitLimits` is in the tree since #321 (`7d1720c8`) and no PLAN-V2-268 pull request touches it, so there was no new public type and no R07 breach; the lane's rule-check deviation (4) should be struck. New to the lane's list: F1, F1b, F2, F6, F7, F8, the 95-file count, the refutation of C.

## Process notes

Ten pull requests against the spec's three, the lane's reason is CodeRabbit's 100-file cap and its hourly quota (one pull request closed and re-created twice); the self-review ran once at the end, after the merges (`budget-exhausted`), so its findings could not be fixed in the plan's own pull requests.

## Reviewers

CodeRabbit required (reviewed every merged head after waits; the final gate passed without a bend); Sourcery refused (monthly allowance), not gating.
