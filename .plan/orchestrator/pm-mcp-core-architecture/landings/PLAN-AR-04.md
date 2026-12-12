# Landing Analysis: PLAN-AR-04 — Gate coverage facts, test-scope divergence and baseline verdict

epic: pm-mcp-core-architecture
workstream: WS-03
pr: #863 (merge commit 6fa4bed59fa686e67fd80a6cd7b4eb0046670839, on `main`)

> Landing record for one shipped plan. Written by `analyze` from the inbox message `rb-ar-04-gate-coverage-facts-001.md`, corroborated against git, the PR and the merged code. Profile: `default`.

## Deliverable Fidelity vs Spec

Corroborated first: PR #863 is `merged` with merge commit `6fa4bed5` (`ci pr view`), an ancestor of `origin/main`; `runbook_lane review-gate --pr-number 863` re-reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `review_body_findings_handled 0` — equal to the landing's numbers. `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version` (both `unknown`: the harness reports no token total and the lane did not measure the plugin version). Recorded as an Open Defect.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 gate scope and coverage facts | shipped-as-specified, with one premise gap | `GateScope`, `GateCoverage`, `GateFacts`, `GateFactsWriter`, `StructuralLimits`; `GateCoverageTest`, `GateFactsSchemaParityTest` (negative control); "undeclared, never an empty list" cannot be met under the closed schema (L1-4) |
| D2 test-scope divergence and `skipped_tests` | shipped-modified | `TestScopeDivergence`, `SkippedTest`, four parser changes; skipped tests are recorded per parser *label*, not "per module of the realized footprint" (L2-3); "detect and reject" is a verdict over a caller-built `Selection`, nothing derives the flags from an invocation |
| D3 baseline verdict engine and documentation | shipped-as-specified, with defects | `FailureFingerprint`, `BaselineVerdict`, `BaselineVerdictEngine`; ADRs `core-build/014`, `015`, `016`; spec and Traceability updated; fail-open and fail-closed gaps in layer 3 |
| Added, unplanned | — | `package-info.java` (+11 lines), `BuildLogBoundsTest` (+31 lines, new `RecordedSkips` nest) — **not named by the lane**; `EslintOutputParser`, `NpmErrorParser`, `TapOutputParser`, `TypeScriptOutputParser`, `ParsedBuildBuilderContractTest`, `GateFixtures` (named by the lane) |

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only. The orchestrator re-read at `file:line` the points recorded below as re-read; the rest are the leaf's readings, recorded as **unverified leads** and named as such.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for; one landing's read does not share context with another's.
- **Verdict:** layer 1 findings (4 premise gaps, 2 major); layer 2 findings (1 major, 6 minor); layer 3 findings (**4 major**, ~12 minor, 1 not shown by reading).

### Layer 1 — Specified

All eight `## Claim Labels` claims (six OBSERVED, two HYPOTHESIS) are corroborated and persisted by `corpus set-verdict` (`checked_at 6fa4bed5`, `blocking_count 0`). Claim 3 holds as to gate, fingerprint and baseline-verdict classes; the parent held two verdict-named types, `CoverageVerdict` and `RewriteVerdict`, which are coverage and rewrite types. Claim 4: all five originals exist in the sibling checkout, but `_test_scope_targets.py` has no port, fixture or PROVENANCE line.

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | D3 asks for a fingerprint "the same value as the failure envelope's"; the envelope's `kind` is a closed set (`build: compile\|test\|quality_gate\|arch_gate\|unparsed`) and its message is capped at 400 characters, while a `Diagnostic` has category names and an uncapped message. One function can be shared, but the two producers cannot yield one value for one failure until a later plan maps the kinds | checked (re-read) | refutes | `failure-envelope.schema.json:13-18`; `FailureFingerprint.java:58` |
| L1-2 | D2 asks for `skipped_tests` "per module of the realized footprint", but `ParsedBuild` has no module list at this plan; the spec's own Dependencies section puts the module list in PLAN-AR-10 | checked (leaf; consistent with the label finding re-read at `JestOutputParser.java:141-144`) | refutes | spec D2 |
| L1-3 | D3's `baseline_debt` ("main sources the plan did not change") and its fail-closed attribution say nothing about a coverage failure when the base is unobtainable, nor about a plan that deletes or relaxes tests in an unchanged module | checked (leaf; the engine behaviour re-read at `BaselineVerdictEngine.java:97-102`) | refutes | spec D3 |
| L1-4 | D1 "undeclared without a declared scope, never an empty list" cannot be expressed when every registered kind was attempted, and the Standing Constraints forbid a schema edit; the lane admits this | checked (leaf; lane narrative agrees) | refutes | `GateFacts.java:243` |
| L1-5 | The spec's Expected Surface omits the files the sixth `ParsedBuild` component forces (four parsers, `ParsedBuildBuilderContractTest`), plus `package-info.java`, `BuildLogBoundsTest`, `GateFixtures` — its own R19 surface is incomplete | checked (re-read: the files are in the merge diff) | refutes | `git diff --name-only 6fa4bed5^1 6fa4bed5` |
| L1-6 | Every "fails at `820d9a5c` with a failing run id" Done-when is run-only | not_shown_by_reading | none | spec Done-when |

**Layer 1 verdict:** findings — 5, plus 1 not shown by reading. L1-1 and L1-2 are major: they are spec premises that the code could not honour as written.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `GateScope.java:98`, `GateCoverage.java`, `GateFactsWriter.java` | `GateCoverageTest` (boundary verdict per fixture case, matched control), `GateFactsSchemaParityTest` (schema validation, non-vacuous negative control) | none | checked (leaf) |
| D2 | `MavenOutputParser.java:250`, `GradleOutputParser`, `JestOutputParser.java:141-144`, `PyprojectOutputParser.java:207-216`, `TestScopeDivergence.java:199` | `TestScopeDivergenceTest` and the parser suites | `GateScope` is consumed by no production code (L2-2) | checked (leaf), D2 shortfall re-read |
| D3 | `BaselineVerdictEngine.java:97-122`, `FailureFingerprint.java` | `BaselineVerdictEngineTest` | weak tests (L2-4) | checked (leaf) |

- **L2-1 (major):** D2 is not met as written: parsers record a *label* (pytest and Jest the first path segment, Gradle the last project-path segment), while `TestScopeDivergence.moduleForPath` derives the module as segment 1 under a test root. The two namespaces do not align, and the mapping is deferred to PLAN-AR-11 (the lane records it in its residue and ADR `core-build/015`). Re-read for Jest and pytest at `JestOutputParser.java:141-144` and `PyprojectOutputParser.java:213-216` (both take `segments[0]`).
- **L2-2 (minor, leaf):** `GateScope` has no production consumer; `GateFacts` takes no scope input; "declared vs undeclared" is decided only by a caller passing null sets to `Uncovered.split`.
- **L2-3 (minor, leaf):** "detect and reject" is met only for a caller-built `Selection`; nothing derives `skipTests`, `skipTestCompilation` or `testFilters` from an invocation. The repository's own build (Maven) records no skipped test, so the self-skip half of D2 is shown only for Gradle, Jest and pytest.
- **L2-4 (minor, leaf):** the "mixed" baseline case asserts counts only (1/1), so swapped lists would pass; `evaluate()` is never given a non-empty `coverageFailures`; no multiplicity, NFC or NBSP case; `FailureFingerprint.of(Diagnostic)` is never compared with the pinned digests.
- **L2-5 (minor, re-read):** the lane's surface-delta list omits `package-info.java` and `BuildLogBoundsTest`.
- **L2-6 (narrative contradicted, re-read):** the lane reports pre-commit rewrites of `DecisionPartReader`, `DecisionVote`, `DecisionEnvelopeReader` and seven Decision/Question tests (commit `d38e322d`); the merge diff (39 files) contains none of them. The rewrites are absent from this PR or already on the parent — the benign direction.
- **L2-7 (minor, re-read):** the lane reports "20 resolve cases ported"; the fixture holds **19** `resolve_cases` (plus 5 divergence-pair, 8 exclusion and 11 skipped-test cases).
- "No pre-existing assertion was removed or relaxed" holds for the diff (the only pre-existing tests touched are `ParsedBuildBuilderContractTest`, whose builder call gains `.skippedTests(...)`, and `BuildLogBoundsTest`, additions only) — leaf reading, not re-read.
- **Not shown by reading:** the failing base runs, the 6863/6868/7153/10616 test counts, Sonar 0 / 91.4 % new-code coverage, CI green on Linux. Not re-verified.

**Layer 2 verdict:** findings — 7 (1 major, 6 minor).

### Layer 3 — Correct

Sound by reading: the boundary verdict of `GateScope`; the writer's member order and schema shape; fingerprint determinism (NFC, `(?U)\s+` collapse, SHA-256, lower-case hex); immutability and fail-fast null handling; the exclusion truth table. The defects:

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `BaselineVerdictEngine.java:109-118` (re-read) | the base has one `cannot find symbol: class Bar` in `Foo.java`; the plan has it three times, at other lines, or at a worse severity | baseline membership is set containment on the fingerprint, with no multiplicity, line or severity: all of them are `baseline` and `planCaused` is empty, so a plan-introduced repeat of a base failure is accepted as `baseline_red` — fail-open on the property the engine exists to protect | **major** |
| L3-2 | `BaselineVerdictEngine.java:97-102` (re-read) | an unobtainable base plus a coverage failure in a module whose main sources are unchanged because the plan only removed or weakened its tests | the fail-closed branch still returns `baselineDebt(coverageFailures)` as non-blocking info, so a shortfall the plan caused is reported as debt although no base evidence exists | **major** |
| L3-3 | `FailureFingerprint.java:58` (re-read) | a stored envelope fingerprint compared with a diagnostic fingerprint for the same failure | `of(Diagnostic)` fixes class `build` and kind = the diagnostic's category name, so it can never equal an envelope fingerprint built with the envelope's closed kind; the ADR's "one function" holds, "the same value" does not; no test pins the intended mapping; safe direction (no match), but it silently defeats the envelope's baseline flag | **major** |
| L3-4 | `JestOutputParser.java:141-144`, `PyprojectOutputParser.java:213-216`, `SkippedTest.java:45-47` (re-read) | `PASS /abs/x.test.js` followed by `  ○ skipped t`, or `SKIPPED [1] /abs/test_x.py:3: r`: a leading-slash path | `moduleOf` returns `segments[0]`, which is the empty string, and `SkippedTest` throws `IllegalArgumentException` from `recorded()`: the whole parse is lost, which is exactly what `SkippedTest.recorded` was meant to prevent. A Gradle test name made only of a non-`\s` Unicode space is blank for `isBlank()` and throws the same way (leaf) | **major** |
| L3-5 | `FailureFingerprint.java:75` (leaf) | `of('build','a\nb','c','m')` and `of('build','a','b\nc','m')` | the line framing is not collision-free when class, kind or file contain a line feed; the Javadoc and ADR 016 say "no component can run into another" and rest on "producers' own single-line values", which nothing enforces | minor |
| L3-6 | `FailureFingerprint.java:28` (leaf) | a message with a duration, id, hash or absolute path | Javadoc overclaims "recognised however the tool worded it around a volatile detail"; only NFC and whitespace are normalised, so a volatile detail makes a base failure plan-caused (safe direction, wrong promise) | minor |
| L3-7 | `ParsedBuild.java:63-66` (re-read) | — | a five-argument public constructor kept only to delegate with `List.of()`; production uses the six-argument form, only `ParsedBuildTest` and `ParsedBuildBuilderContractTest` still call it: a backward-compatibility shim against CLAUDE.md "Pre-1.0: no deprecation cycles, no backward-compatibility shims", and it lets a producer forget the new component silently | minor |
| L3-8 | `GateFacts.java:243` (leaf) | an undeclared scope with every registered kind attempted | the writer emits three empty arrays, identical to a declared run with nothing uncovered; the lane accepts it | minor |
| L3-9 | `GateFacts.java:256` (leaf) | a dimension the invocation could run but the run did not attempt | appears in none of `not_at_this_scope`, `not_by_this_gate`, `degraded`; same as the original's `(gate_dimensions - could_run) - attempted`, against the class doc "a dimension absent from a run leaves no trace" | minor |
| L3-10 | `GateFacts.java:363` (re-read) | a side-state path of 1100 UTF-16 units made of 600 supplementary characters | `SideState.MAX_PATH` is compared with `path.length()` (UTF-16 units) while the schema's `maxLength` counts code points and `SkippedTest` counts code points; the constructor also throws instead of cutting, so a longer path loses the whole facts object; PLAN-AR-10 fills it from untrusted ignored file names | minor |
| L3-11 | `PyprojectOutputParser.java:119` (leaf) | `SKIPPED [3] x.py:7: r` | one record per line, the count N dropped; `-v` lines `x.py::t SKIPPED` not read; the reader runs for any log, not only pytest | minor |
| L3-12 | `GradleOutputParser.java:69`, `:137` (leaf) | `> Task :a:test FAILED`, `UP-TO-DATE`, `NO-SOURCE`, `FROM-CACHE`; task `cleanTest`; `--parallel` | those task headers do not update the context, contrary to "every task line updates it"; `cleanTest` counts as a test task; interleaved output can attribute a skip to the wrong module | minor |
| L3-13 | `TestScopeDivergence.java:238` (leaf) | the directory entry `marketplace/bundles/new-bundle/` | Java's `String.split('/')` drops trailing empty strings, Python's keeps them: 3 segments in Java, 4 in Python, so it lands in `unresolved`; safe direction, not the ported behaviour, not in the fixtures | minor |
| L3-14 | `TestScopeDivergence.java:237` (re-read) | — | private `moduleForPath` returns `@Nullable String`; CLAUDE.md: absence is `Optional<T>`, never a `@Nullable` return | minor |
| L3-15 | `GateCoverage.java:42` (leaf) | a run whose only checked kind is unregistered | derives `COMPLETE` (structural limit `UNKNOWN`), against the original's "treat its coverage as UNKNOWN, not as complete"; the fixture names the case deliberately | info |
| L3-16 | `BaselineVerdictEngine.java:79`, `GateFacts.java:78-83` (leaf) | a null listed element | Javadoc says `IllegalArgumentException`, `List.copyOf` throws `NullPointerException`; the explicit null checks after `List.copyOf` are dead | info |

**Layer 3 not shown by reading:** whether the real Maven or Gradle parsers print the worktree-absolute path in `Diagnostic.file` — if they do, the plan worktree and the baseline worktree (`.marshall/local/worktrees/baseline-…`) give different files and **every base failure becomes plan-caused**; this needs a run or a fixture of real logs (unverified lead, recorded as a Watch). Regex cost (Gradle `SKIPPED_TEST`, Jest `SUITE_HEADER`, pytest `SKIPPED_TEST`) is at worst quadratic and bounded by `BuildLogText.MAX_LINE_LENGTH`, which the leaf did not read. Whether the tests pass, the assertion-message scanner accepts every message, and Sonar 0 are run-shown only.

**Layer 3 verdict:** findings — 16 (4 major, 10 minor, 2 info), plus 1 not shown by reading.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | records of 4+ components carry `@Builder`; static-only classes are `@UtilityClass` | conforms | `GateFacts`, `Resolution`, `Selection`, `BaselineVerdict`, `ParsedBuild` carry `@Builder` (leaf) |
| CLAUDE.md § Code Standards | `Optional` is a return type; absence is never a `@Nullable` return | **deviates** | `TestScopeDivergence.java:237` (re-read) |
| CLAUDE.md § Dependencies | pre-1.0: no deprecation cycles, no backward-compatibility shims | **deviates** | `ParsedBuild.java:63-66` (re-read) |
| CLAUDE.md § Code Standards | never catch or throw generic `Exception` / `RuntimeException` / `Throwable` | conforms | only `IllegalArgumentException`, `NullPointerException`, `UncheckedIOException`, `IllegalStateException` thrown (leaf) |
| CLAUDE.md § Code Standards | `@NullMarked` package-info, every public type documented | conforms | no new package; ten new public types carry Javadoc (leaf) |
| CLAUDE.md § Code Standards | JUnit 5 only, `@DisplayName` / `@Nested`, no Mockito, no AAA comments, no new hand-written double | conforms | four new test classes (leaf) |
| CLAUDE.md § Code Standards | test data from `cui-test-generator`; a literal stays only where it is the contract | **deviates** | none of the four new test classes uses `Generators` or `@EnableGeneratorController`; literals such as `'boom'`, `'message'`, `'pm-core'`, `'x'.repeat(n)` are used (leaf) |
| CLAUDE.md § Code Standards | every assertion carries a message of 20 to 60 characters | not_shown_by_reading | sampled messages fit; the scanner is a run |
| CLAUDE.md § Code Standards | hand-written `equals`/`hashCode` needs a `ShouldHandleObjectContracts` test | conforms | none introduced (leaf) |
| junit-core | one test class per production class | **deviates** | `FailureFingerprint`, `StructuralLimits`, `GateScope`, `SkippedTest`, `GateFactsWriter` have no test class of their own (leaf) |
| CLAUDE.md § Dependencies | no dependency or plugin added; no schema edit; format versions stay 1 | conforms | the merge diff has no `pom.xml` and no schema file (leaf) |
| java-core review rules | an unmatched case must not fall through a fail-open path | **deviates** | `BaselineVerdictEngine.java:97-102`, `:109-118` (re-read) |

## Minors kept here (no deliverable)

Under the `default` profile minors and infos stay in the landing record and are not separately chased. The four major layer-3 defects and the two major premise/implementation gaps are not minors: they are reported to the operator in the turn this record was written (see Follow-Ups).

| Finding | Severity | File:line |
|---------|----------|-----------|
| L2-2 … L2-7 | minor | see Layer 2 |
| L3-5 … L3-14 | minor | see Layer 3 |
| L3-15, L3-16 | info | see Layer 3 |

## Metrics and Anomalies

- Tokens: `unknown` — the harness (`opencode`, `deepseek-v4.1-flash/high`, effort `high`) reports no total; `plugin_version` is also `unknown` (the sibling landing PLAN-AR-01 corrected its own to `0.1.2266` by revision 2; this one did not). Recorded as an Open Defect.
- Duration: not stated by the landing.
- Anomalies: the lane's report states pre-commit rewrites and a resolve-case count the merge diff does not bear out (L2-6, L2-7); the full-reactor `verify` hit the build tool's 300 s default and then a 540 s bound and continued with the per-module split; two operator questions (an unclean main checkout — "proceed, leave them"; reading `../plan-marshall` for the port — "allow"); no guard on this harness.

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `f2e14118`, ten inline findings and one review-body finding, all disposed (fixes in `efaedb9a`); `sourcery` (optional) refused — the diff exceeds its 150,000-character limit. Re-read of the review numbers: `unresolved_review_threads 0`, `review_body_findings_total 0`, `review_body_findings_handled 0` per `review-gate` (`merge_allowed: true`, `all_handled`), equal to the landing; `review_body_findings_handled` is **not re-verified** (the progress file's `finding:` lines were not re-read).
- CI/merge: merged through the merge queue as `6fa4bed5`; no rebase conflict reported.
- Sonar: the landing claims `sonar_open_new_issues: 0`, quality gate OK, 91.4 % new-code coverage after fixing five first-run smells; this analysis did not re-run the Sonar read — **not re-verified**.
- Parallelization: AR-01 and AR-04 ran together; no collision reported (their shared file is a declared append to `doc/Traceability.adoc`). Nothing to record.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `863`
- [x] row `landing` stamped `landings/PLAN-AR-04.md`
- [x] row `plan_marshall_plan_id` stamped `ar-04-gate-coverage-facts` (from the sender `rb-ar-04-gate-coverage-facts`)
- [x] eight claim verdicts persisted (`corroborated`) on the spec
- [x] epic.md narrative reconciled: Open Defects for the incomplete landing and the four major layer-3 defects and two refuted premises; Watch for the unverified absolute-path lead
- [x] resume anchor updated, `queue-view.md` regenerated and committed
- [x] inbox message archived, pair archived with `archive-plan`

## Follow-Ups

Routed per the `default` plan profile (`standards/plan-profiles/default.md`, § Handling leftovers): layer-3 defects are reported to the operator at once and never fixed inline; they become a staged fix-plan spec only on the operator's word. **Nothing here was staged.**

- **L3-1 to L3-4 (four major defects) and L1-1 / L2-1 (two refuted-premise gaps):** reported to the operator. PLAN-AR-10 and PLAN-AR-11 build on this code (AR-10 depends on AR-04; AR-11 on AR-04, AR-10, AR-09 and AR-05): the engine, the fingerprint and the skipped-test labels are their inputs, so the operator's choice is between a fix plan before AR-10 and AR-11 start, or folding the corrections into their specs. **Awaiting the operator's word.** Recorded in `epic.md` Open Defects.
- **L3-5 to L3-14, L2-2 to L2-7:** kept in this record.
- **Lane process note:** the `plugin_version` fact was left `unknown` where the sibling lane measured it.
