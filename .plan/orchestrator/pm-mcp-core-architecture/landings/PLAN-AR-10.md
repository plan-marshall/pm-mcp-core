# Landing Analysis: PLAN-AR-10 — The examined population and the untracked side state of a gate

epic: pm-mcp-core-architecture
workstream: WS-03
pr: #904 (merge commit 916879e4df01b680734182c16d0edf7a00bdf5b9, on `main`)

> Landing record for one shipped plan. Written by `analyze` from the inbox message `rb-ar-10-gate-population-and-side-state-001.md`, corroborated against git, the PR and the merged code. Profile: `default`. The three-layer reading was done by one read-only `execution-context-level-3` leaf (by reading only, no run); the orchestrator re-read every point below at its line in the merged tree before it was written here. Token numbers and the plugin version are not checked (operator, 2026-12-13).

## Deliverable Fidelity vs Spec

Corroborated first: PR #904 is `merged` with merge commit `916879e4` (`ci pr view`); `runbook_lane review-gate --pr-number 904` reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `merge_allowed true`; `ci checks wait` reads `final_status success` (build, integration tests, SonarCloud). `inbox landing-check` is `complete: false` for the two ignored keys only.

Surface delta: 19 declared, 26 realized (`git show --stat 916879e4`: +1908 / -31). Four realized files are not in the Expected Surface and each is explained: `package-info.java` (the new types, R05), `GradleOutputParserTest` (pins the outcome-suffixed task line, see L2-4), `SkippedTestTest` (pins `moduleOf("/x.js")`, D3(c)) and ADR `core-build/018` (its amendment records the same correction). No pom, no schema, no `GateFacts` change.

| Deliverable | Verdict | Evidence |
|---|---|---|
| D1 examined population | met in form, not in substance | `ExaminedPopulation` (`Measured` or `Unknown`), `PopulationCheck` (`PASS`, `MISSING_MODULES`, `UNKNOWN`) and a module list on `ParsedBuild` exist and the four Done-when cases hold with their matched controls. What the parsers call "examined" is weaker than the Done-when says: see L3-1 to L3-4 |
| D2 side state, table, documentation | met in form, with one gap | `SideStateFilter` gives 100 paths with total 150, drops `.marshall/**`, keeps the worker fixture; every table entry is pinned. The condense of items 1 and 5 was not done (L2-2) and the table drops more than it should (L3-5) |
| D3 (a) severity-first match | met | `mostSeverePlanDiagnosticConsumesTheBase` fails when the sort at `BaselineVerdictEngine.java:167` is removed: the WARNING then consumes the base ERROR |
| D3 (b) surrogate bound | met, test only | production already cut by code point (`FailureFingerprint.java:118`, `offsetByCodePoints`); the landing adds the test, which fails under a char-based cut |
| D3 (c) `moduleOf("/x.js")` | met for the case, false in its reason | the code now answers `root`; the sentence that this is the label `moduleForPath` uses is false (L1-1, L2-1) |
| D3 (d) "parsed to the end" sentence | met | `core-build.adoc:702-708` reworded |

Evidence orders as the lane states them: `test-first` for D1, D2 and D3(c); `mutation-after` for D3(a) and (b); `none` for D3(d). The failing run ids are narrated, not shown by the diff.

## Three-Layer Analysis

Verdict line: no blocker; layer 1 carries one refutation, layer 2 one false claim, layer 3 five majors that all say the same thing in different places: the check can be passed or failed for reasons that are not the examined population. 17 minors stay here.

### Layer 1 — Specified

- **L1-1 (major, refutes; re-read at `TestScopeDivergence.java:237-248` and `SkippedTest.java:84-116`).** Spec D3(c): "the choice is the label alignment with `TestScopeDivergence.moduleForPath`". `moduleForPath` reads the segment after `marketplace/bundles/` or after a test root and answers none otherwise; `moduleOf` reads the first segment. `test/foo/x.py` is `foo` for the one and `test` for the other. The premise is false and the landing built on it.
- **L1-2 (minor, confirms).** Spec D1 asks matched controls over npm. The npm, TypeScript, ESLint and TAP parsers carry no module and are `Unknown` by design; the landing substituted Jest. ADR 019 states the four as `Unknown`.
- **L1-3 (major, refutes).** The spec gives no contract for how a parser label meets a footprint module (Maven: the POM `<name>`; Gradle: the last project segment; Jest and pytest: the first segment of a test path). "A complete population passes" is shown with identical literals only; for most families `PASS` is not reachable through a real mapping. ADR 019 leaves the mapping to the caller (PLAN-AR-11).

### Layer 2 — Implemented

- **L2-1 (major, false claim; re-read at `SkippedTest.java:93-96`).** Three texts say the label is the one `moduleForPath` uses: the `SkippedTest.moduleOf` Javadoc, the class Javadoc of `SkippedTestTest`, and ADR 018's amendment. The diff changed `/x.js` to `root` and aligned nothing.
- **L2-2 (minor).** The condense of § Gate Honesty Verification items 1 and 5 is not done: `03-parsers-and-gates.adoc:88-94` gains one continuation paragraph with links under each item and the item text is unchanged. The narrative reports D2 as "met as written".
- **L2-3 (minor).** `IgnoredPathSource` has no consumer and no test; `SideStateFilter.filter` takes a `List<String>`. The seam is a type for PLAN-AR-11's settlement, dead until then. The ADR line "the seam is tested with values" is not borne out.
- **L2-4 (minor).** `GradleOutputParser` now accepts an outcome suffix on a task line and excludes `cleanTest`, which changes the skipped-test context. It is pinned by `outcomeSuffixedTaskLineNamesItsModule` and no deliverable names it.
- **L2-5 (info).** D3(a) and (b) bear out as the narrative says, with the caveat that (b) is a test for code that was already right.

### Layer 3 — Correct

- **L3-1 (major; `MavenOutputParser.java:270-320`, builtProject `:370-382`).** Every project that prints `[INFO] Building <name>` or a non-`SKIPPED` reactor row is named, whatever the goals were. `mvn clean`, `mvn validate` or `mvn package -DskipTests` therefore gives a `Measured` population and a `PASS`, with nothing compiled or tested. The matched controls cover `SKIPPED` rows only.
- **L3-2 (major; `GradleOutputParser.java:84, 152-178`).** `TASK_WITH_OUTCOME` reads no outcome, so `:b:test NO-SOURCE`, `:b:test SKIPPED` and `:b:compileJava NO-SOURCE` name `b`. ADR 019 states the outcome as irrelevant while the Maven parser refuses the same fact. A compile task alone counts, so `-x test` covers `b`; `:a:core` and `:b:core` collapse to `core`.
- **L3-3 (major; `PyprojectOutputParser.java:170-200, 236-255`).** The population is built from negative evidence: mypy and ruff findings and pytest `FAILED`, `ERROR` and `SKIPPED` lines. A module whose tests passed is MISSING while one that failed is covered, a fully passing run is always `UNKNOWN`, and a ruff finding marks a source module examined with no test run.
- **L3-4 (major; `JestOutputParser.java:118-135`).** Jest and pytest label the location of the test file, not the module under test. A suite under `tests/unit/` for a footprint module `src` is MISSING; `packages/a` and `packages/b` both give `packages`. A `FAIL` header of a suite that did not execute a test counts.
- **L3-5 (major; `ArtifactPatternTable.java:20-60`).** `matches` drops a path when any segment, the file name included, equals an entry, at any depth. A worker-created, ignored `docs/build/local.cfg` or `src/main/dist/seed.json` is never recorded, which is the hiding the table's own Javadoc says it avoids. `Target/` and `Node_Modules/` on a case-insensitive file system are recorded as noise.
- **L3-6 (not shown by reading).** Whether the full build (compiler `failOnWarning`, Sonar, the 80 % coverage minimum) passes at the merged head; the narrative and the checks say it does.

## Minors kept here (no deliverable)

- `MavenOutputParser.java:306`: the reactor-row scan accepts any `[INFO] <text> ... <token>` line, so `[INFO] Loading ... done` names `Loading`; a lifecycle name containing `/` is dropped.
- `SkippedTest.java:104`: `./x.js` is `.`, `../x/y` is `..`, a Windows path is `root`, an absolute path is its first directory; none matches a footprint module (fail closed), none is pinned.
- `SideStateFilter.java:89`: `sub/.marshall/x` is kept and `/.marshall/x` is kept, unpinned either way; the filter does not sort, so a source in set order gives a different first 100 per run.
- `SideStateFilter.java:63`: two paths longer than 1024 characters that share the prefix are counted twice and recorded as two identical strings; `distinctLongPathsStayDistinct` cannot show that.
- `PopulationCheck.java:114`: a footprint label is not trimmed while `Measured` trims its own; an empty footprint with a `Measured` population is `PASS`. Both untested.
- `ParsedBuild.java:99`: a null `examinedPopulation` is coerced to `Unknown` while the Javadoc says never null and the component is non-null under `@NullMarked`.
- ADR 019, the Decision section: the Jest and pyproject bullets are listed twice (lines 58-70, with and without the root rule) and `{@code}` Javadoc markup is used in AsciiDoc.
- `ArtifactPatternTableTest`: every entry is derived from the table itself, so adding `tmp`, `out` or `logs` passes; no negative pin.
- `PopulationCheckTest`: survives three one-line mutations (the Gradle compile prefix, the pyproject ruff modules, either Maven source) because a second source also names the module.
- Test data in `SideStateFilterTest`, `ArtifactPatternTableTest` and `PopulationCheckTest` are literals where the rule asks for the generator; `coverageIsUnchanged` is near tautological.
- The Jest suite-path and display-name grammar (the two declined review findings) stays a pre-existing limitation of PLAN-AR-04's parser: a spaced suite path fails closed to `Unknown`.
- Two fixture provenance citations (`baseline-verdict-cases.json:3`, `test-scope-divergence-cases.json:9`) point a few lines earlier after the specification condense; no test reads them.
- Commit `2cee6fd2` is labelled `(D2)` and was produced while verifying D3.

## Conformance to the Project's Own Rules

Conforms: Javadoc on every public type, `package-info.java`, no generic catch or throw, `@Builder` and `@UtilityClass` use, no hand-written fake, no pom edit, assertion messages inside 20 to 60 characters (a scan, multi-line messages not exhaustive). Deviates: the null coercion in `ParsedBuild` against the `@NullMarked` rule, and literal test data outside a stated contract. The lane reports one forbidden inline interpreter call (`python3 -c`, to test a symlink), the single rule break of its own run.

## Metrics and Anomalies

Two CI flakes re-run and passed: `GeneratedBuilderContractTest.recordsOfFourOrMoreComponents()[51]` (untouched `pm-runtime`) and `quarkus-alignment` on an HTTP 429 from Maven Central. CodeRabbit was quota-limited for hours and reviewed five batches (26 findings: 24 fixed, 2 declined with a reason); Sourcery refused on quota. Every build of the run (about eighty) ran `in_process_fallback`; the build server was not enrolled. Two runs hit the learned bound (`verify -Ppre-commit` 1120 s, `verify` 861 s) and passed on a re-run with `--timeout 1800`.

## Routing and Merge Behavior

Merged through the merge queue as #904 (`916879e4`). The lane's base tree `ar-02-build-map-and-derive-verification-base` that the narrative names belongs to PLAN-AR-02, not to this run.

## Reconciliation Actions

- Row `PLAN-AR-10` to `shipped` with `pr` 904 and this landing; inbox message and row and spec archived.
- Leftovers placed under R22 point 3, none asked: PLAN-AR-09 deliverable 5 (a module counts as examined only on evidence: L3-1 to L3-4 and the mutation-sensitive tests) and deliverable 6 (the label contract, the false `moduleForPath` claim in three places, the footprint trim and the null coercion; L1-1, L1-3, L2-1); PLAN-AR-11 deliverable 6 (the pattern table and its pins: L3-5, the order of the first 100, the nested `.marshall`). Both plans are staged and now hold six deliverables.
- Design decisions put to the operator at those plans' outlines: who maps a parser label to a footprint module (AR-09 d6(b)) and whether `build` and `dist` are anchored or stay at any depth (AR-11 d6(a)).
- `corpus cross-check` re-run after the appends.

## Follow-Ups

- PLAN-AR-11's settlement is the first consumer of `IgnoredPathSource`, `PopulationCheck` and `ExaminedPopulation`; until it lands the check is a pure library no job calls.
- The assembly owes the `git.status --ignored` call behind the seam (PLAN-PV-01, providers epic).
