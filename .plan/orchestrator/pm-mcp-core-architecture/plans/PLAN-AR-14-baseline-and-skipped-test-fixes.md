# PLAN-AR-14: Correct the baseline verdict engine, the diagnostic fingerprint and the skipped-test module of PLAN-AR-04

epic: pm-mcp-core-architecture
workstream: WS-03-gate-honesty-and-build-chain
lane: runbook
package: build-parsers-and-gate-honesty (correction of task 1)

> Staged fix-plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-14-baseline-and-skipped-test-fixes.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R10 binds in particular: `JobRecordSchemaParityTest` reads `job-record.schema.json`; that file stays byte-stable here.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-build/` (next free number at outline time, R11; at `6fa4bed5` the next free is 017, and PLAN-AR-09, -10 and -11 take numbers there after this plan).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Correct four defects the analysis of the landed PLAN-AR-04 (PR #863, merge commit `6fa4bed59fa686e67fd80a6cd7b4eb0046670839`) found in the pure baseline verdict engine, the failure fingerprint and the skipped-test record. The baseline engine accepts a plan-introduced repeat of a base failure as baseline and reports a plan-caused coverage shortfall as baseline debt when the base is unobtainable; the fingerprint of a build diagnostic can never equal the fingerprint of the failure envelope for the same failure; and a leading-slash path in a Jest or pytest log loses the whole parse. PLAN-AR-09, -10 and -11 build on exactly this code, so the corrections land before them; no new capability ships here, and the label-to-footprint-module mapping stays PLAN-AR-11's.

## Provenance

- The landing analysis `landings/PLAN-AR-04.md` of this epic: layer-3 defects L3-1, L3-2, L3-3 and L3-4 (each re-read at the line by the orchestrator), with the premise gaps L1-1 and L2-1 as context.
- The operator's word of 2026-12-12 ("stage the fix plan"): the four majors become this plan; the layer-3 minors and infos of that landing stay in its record and are not chased here.
- PLAN-V2-55 D1 (the verdict engine) and PLAN-V2-37 D3 (the skipped-test record) of the package `build-parsers-and-gate-honesty`.

## Deliverables

1. The baseline verdict engine attributes a plan diagnostic to the baseline only while the base run holds an occurrence of that fingerprint the plan's diagnostics have not already used, and the fail-closed verdict (base unobtainable or unparsed) reports no baseline debt, drops no coverage failure and attributes every one of them to the plan. Defects L3-1 and L3-2.
   - Done-when: a test with a base holding one diagnostic and a plan holding the same fingerprint three times (at other lines, and once with a worse severity) fails at `6fa4bed5` because all three are baseline, and passes after the change with one baseline and two plan-caused; the existing single-occurrence and mixed cases hold at `6fa4bed5` (preservation); a test with `baseDiagnostics == null` and a coverage failure in a module whose main sources the plan did not touch fails at `6fa4bed5` because the verdict lists it as `baselineDebt`, and passes after the change with no debt and the failure attributed to the plan; the mixed-case test asserts the contents of the baseline and the plan-caused lists, not only their sizes; a test pairs the verdict's facts with the counts it reports.
   - Skills: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`
   - Persona: implementer
2. The fingerprint of a build diagnostic is the value the failure envelope's `fingerprint` carries for the same failure: a total mapping from every `Category` to the envelope's closed build kind (`compile`, `test`, `quality_gate`, `arch_gate`, `unparsed`), stated once in `core.build`, and the same message treatment the envelope applies (its 400-character bound), so one failure has one fingerprint on both sides. Defect L3-3.
   - Done-when: a parameterised test over every `Category` constant fails at `6fa4bed5` because `FailureFingerprint.of(Diagnostic)` uses the category's own name where the envelope's kind set holds none of those names (new behaviour), and passes after the change; a test that adds a `Category` constant without a mapping fails the build (non-vacuous: the test enumerates `Category.values()`); a test computes the envelope-side value from `of(String, String, String, String)` with the envelope's kind and compares it with `of(Diagnostic)` for the same failure, for a message above the bound and for an absent file; the pinned digests of the existing fingerprint test keep their values (preservation: holds at `6fa4bed5` for the four-argument function).
   - Skills: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`
   - Persona: implementer
3. A skipped test whose log path is absolute, or whose Gradle test name consists only of Unicode space, never loses the parse: the Jest and pytest parsers derive a module that `SkippedTest` accepts for a path with a leading separator, and no parser lets `SkippedTest.recorded` throw for input the log can contain. Defect L3-4.
   - Done-when: a Jest log with `PASS /abs/x.test.js` and a skipped test, a pytest log with `SKIPPED [1] /abs/test_x.py:3: reason`, and a Gradle log whose skipped test name is a single non-breaking space each fail at `6fa4bed5` with an `IllegalArgumentException` from the parse (new behaviour), and pass after the change with the rest of the build result intact (diagnostics, counts, the other skipped tests); every existing skipped-test case of the three parsers holds at `6fa4bed5` (preservation); the two parsers share one module derivation, so the two cases cannot diverge again.
   - Skills: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`
   - Persona: implementer

## Standing Constraints

- Out of scope: the label-to-footprint-module mapping (L1-1 and L2-1 of the landing; PLAN-AR-11 owns it and inherits the corrected engine), the examined population and the side state (PLAN-AR-10), the proof sources, the baseline worktree and the settlement step (PLAN-AR-11), the layer-3 minors and infos of `landings/PLAN-AR-04.md` (the five-argument `ParsedBuild` constructor, the `@Nullable` `moduleForPath`, the side-state path length, the line-framing collision, the pytest skip count, the Gradle task headers), and any change of `job-record.schema.json` or `failure-envelope.schema.json`.
- The corrected behaviour is stated once in the ADR and the developer documentation of `core.build`; the specification sentence at `03-parsers-and-gates.adoc:105` ("a build diagnostic's kind is its category name … the definition and the normalisation are one") is corrected to the mapping, in this plan's pull request, because it states what deliverable 2 changes.
- Operator decisions owed (R07): none expected. Two shapes are the outline's to settle against the code and recorded in the ADR: whether the severity and the line take part in the baseline match (the landing recommends a severity that is worse than the base's is plan-caused, the line stays out of the fingerprint because lines shift), and where the fail-closed verdict carries the plan-caused coverage failures (a field of `BaselineVerdict`, or the caller's own list). Neither changes a schema.
- ADR rule (R11): next free number at outline time, renumbered against `origin/main` before finalize; never assume a number.
- Format versions stay 1 (R13); no dependency or plugin added; `pom.xml` and `*.schema.json` files are not edited; no new hand-written test double; no backward-compatibility shim (pre-1.0).
- Test data come from `cui-test-generator`; a literal stays only where it is the contract (a wire format, a kind of the envelope, a fixture log) and the test says so.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`. An open Sonar finding is fixed in a pushed commit, or dismissed only on the operator's selection; the lane never records a dismissal of its own.

## Claim Labels

- OBSERVED: baseline membership is set containment on the fingerprint: the base's fingerprints go into a `LinkedHashSet` and a plan diagnostic is baseline when the set contains its fingerprint, with no count, line or severity — read at `pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdictEngine.java:109-118` § `evaluate`
- OBSERVED: the fail-closed branch (`baseDiagnostics() == null`) still returns `baselineDebt(input.coverageFailures())` as non-blocking debt and carries no plan-caused coverage failure — read at `BaselineVerdictEngine.java:97-102` § `evaluate`, `:135-148` § `baselineDebt`
- OBSERVED: `FailureFingerprint.of(Diagnostic)` fixes the class `build` and uses `diagnostic.categoryName()` as the kind — read at `pm-core/src/main/java/de/planmarshall/core/build/FailureFingerprint.java:58` § `of(Diagnostic)`
- OBSERVED: the failure envelope's build kinds are the closed set `compile|test|quality_gate|arch_gate|unparsed` and its message is bounded at 400 characters — read at `failure-envelope.schema.json:13-18` § `kind`, `message`
- OBSERVED: `Category` holds fourteen constants (`COMPILATION_ERROR` through `TEST_COLLECTION_ERROR`), none of which is a member of the envelope's kind set — read at `pm-core/src/main/java/de/planmarshall/core/build/Category.java:26-65`
- OBSERVED: `JestOutputParser.moduleOf` and `PyprojectOutputParser.moduleOf` take the first segment of `path.split("/")`, which is the empty string for a leading slash, and `SkippedTest`'s compact constructor throws `IllegalArgumentException` for a blank module — read at `JestOutputParser.java:141-144`, `PyprojectOutputParser.java:213-216`, `SkippedTest.java:45-47`
- OBSERVED: the existing tests assert the sizes of the mixed case only, never a non-empty `coverageFailures` input, and never a repeat of one fingerprint — read at `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictEngineTest.java` (landing layer-2 finding L2-4, leaf reading, not re-read by the orchestrator)
- HYPOTHESIS: the Gradle parser can hand `SkippedTest` a blank test name or module for a name made only of a non-`\s` Unicode space, which `isBlank()` treats as blank — confirm or refute at `pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java` § skipped-test reader (verify-at-outline; the landing's leaf reading, not re-read)
- HYPOTHESIS: every `Category` constant maps to exactly one of the five build kinds, with the lint, type and test-collection constants mapping by their gate (`quality_gate`), the compilation and dependency constants to `compile`, the test failure to `test`, and `UNRECOGNIZED` and `OTHER` to `unparsed` — confirm or refute at `Category.java` and the failure envelope's definition in `03-parsers-and-gates.adoc` (verify-at-outline; an `arch_gate` kind has no category and is a producer's)
- HYPOTHESIS: whether severity takes part in the baseline match is settled by what `Diagnostic` carries — confirm or refute at `Diagnostic.java` § components and the landing's L3-1 (verify-at-outline)
- Verify-first clause: re-read each OBSERVED claim at the head of `main` before scoping; a claim a later plan (PLAN-AR-05, -12) changed is re-scoped, never assumed. The expected surface is HYPOTHESIS where marked; sweep it against the tree before the outline commits to it.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdictEngine.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/FailureFingerprint.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/JestOutputParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/PyprojectOutputParser.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/BaselineVerdictEngineTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/JestOutputParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/PyprojectOutputParserTest.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/BaselineVerdict.java` (a field for the plan-caused coverage failures, if the outline chooses the verdict over the caller)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/GradleOutputParser.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/SkippedTest.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/Category.java` (only if the mapping lives on the constant)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/build/GradleOutputParserTest.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/build/FailureFingerprintTest.java` (new)
- OBSERVED: `pm-core/doc/developer/core-build.adoc`
- OBSERVED: `pm-core/doc/adr/core-build/016-the-failure-fingerprint-normalises-the-message-once.adoc`
- HYPOTHESIS: `pm-core/doc/adr/core-build/NNN-the-baseline-match-counts-occurrences-and-the-fingerprint-kind-is-the-envelopes.adoc` (new; the number is taken at outline time)
- HYPOTHESIS: `doc/specification/job-runtime/03-parsers-and-gates.adoc` (the sentence at line 105 and the fingerprint definition at line 147)
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-AR-05 (running) at `doc/specification/job-runtime/03-parsers-and-gates.adoc` and `doc/Traceability.adoc`; PLAN-AR-10 and PLAN-AR-09 at the same two documents. PLAN-AR-09, PLAN-AR-10 and PLAN-AR-11 declare this plan as a dependency, so they start after it lands; emit this plan only when PLAN-AR-05 has landed or the operator answers the overlap question.
- Adjacent to: `pm-core/src/main/java/de/planmarshall/core/build/TestScopeDivergence.java` and `GateFacts.java` (the landing's minors L3-13 and L3-14, L3-10) stay untouched; PLAN-AR-11's label-to-module mapping sits next to `SkippedTest` and `TestScopeDivergence` and inherits the corrected module derivation.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-14-baseline-and-skipped-test-fixes.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
