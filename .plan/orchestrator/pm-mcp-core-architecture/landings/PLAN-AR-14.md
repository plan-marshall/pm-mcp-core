# Landing Analysis: PLAN-AR-14 — The counted baseline match, the envelope's fingerprint kind and the skipped-test label

epic: pm-mcp-core-architecture
workstream: WS-03
pr: #893 (merge commit fd12d28100182fbb253702d0132c5b64eefd5809, on `main`)

> Landing record for one shipped plan. Written by `analyze` from the inbox message `rb-ar-14-baseline-and-skipped-test-fixes-001.md`, corroborated against git, the PR and the merged code. Profile: `default`. The three-layer reading was done by one read-only leaf; the points marked verified were re-read by the orchestrator at the merge commit.

## Deliverable Fidelity vs Spec

Corroborated first: PR #893 is `merged` with merge commit `fd12d281` (`ci pr queue-state`: merge-group run `49114262862` concluded `success`); `runbook_lane review-gate --pr-number 893` reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `merge_allowed true`, which equals the landing facts. The facts say 2 of 3 deliverables done: D1 and D2 met, D3 "not met as written" — the lane's own grading, which the analysis confirms below (the criterion is wrong, the code is right). `landing-check`: `complete: false`, missing `total_tokens` and `plugin_version` (both `unknown`), the same harness gap as AR-01, AR-04, AR-05 and AR-12; folded into the existing Open Defect.

Surface delta: declared 18 (10 observed, 8 hypothesis), realized 22 files (`git show --stat fd12d281`). 17 of the 18 were touched; `Category.java` was not, which the spec allowed. Undeclared (5): `BaselineVerdictMatchTest.java` (new, 145 lines), `TestScopeDivergenceTest.java`, ADR `core-build/018` (new; the spec declared one new ADR, the plan wrote two), ADR 015 (edited) and `Severity.java` (Javadoc only). The landing names only `TestScopeDivergenceTest`; the rest are minor and read from the diff.

| Deliverable | Verdict | Evidence |
|---|---|---|
| D1 counted match and fail-closed coverage attribution | met | `BaselineVerdictEngine.evaluate` consumes base occurrences per fingerprint with severity as a floor; the fail-closed branch returns an empty `baselineDebt` and the new `planCausedCoverageFailures`; five tests exist and assert contents. Two test gaps below (C1). |
| D2 envelope's kind and message bound | met | `FailureFingerprint.kindOf` is a `default`-less switch over 15 categories (5 compile, 1 test, 7 quality_gate, 2 unparsed, none arch_gate); the parameterised test, the above-bound test and the cut-before-normalise test exist and discriminate. The premise the table rests on has no source in this repository (L1-2). |
| D3 skipped-test label | partly (the criterion is wrong) | Jest and pytest met and test-first; `SkippedTest.moduleOf` is shared by both. The Gradle Done-when named a trigger that cannot occur; the lane covered the real shape (a Unicode-space project segment). |

## Three-Layer Analysis

### Layer 1 — Specified

- **L1-1 (major, verified): the D3 Gradle Done-when is wrong, and for a stronger reason than the landing gives.** It names a skipped test whose NAME is a single non-breaking space. `String.isBlank` uses `Character.isWhitespace`, which excludes U+00A0, U+2007 and U+202F, so an NBSP is not blank in any position (name, class prefix or module); the landing refutes it only through the `class + " > " + name` prefix, which is true but incomplete. `GradleOutputParserTest.aNonBreakingSpaceNameIsRecorded` would pass at the base for either reason and pins no defect. The reachable blank is a project segment of a character that is whitespace but not ASCII `\s` (U+2000 to U+200A except U+2007, U+1680, U+2028/2029, U+205F, U+3000), read at `GradleOutputParser.java:105-125` and `SkippedTest.recorded`; reach is crafted logs only. The corrected Done-when, kept here because the spec archives with this landing: "a Gradle log with a project segment of U+2000 followed by a `X > t SKIPPED` line fails at `6fa4bed5` with `IllegalArgumentException`; after the change that one skip is dropped and diagnostics, counts and other skips are intact; NBSP, U+2007 and U+202F are not blank and are recorded as ordinary labels."
- **L1-2 (major, verified as a gap): "one failure has one fingerprint on both sides" has no source in this repository.** `03-parsers-and-gates.adoc:131` lists only the closed kind set and `failure-envelope.schema.json` has only `maxLength` 400 and "normalized message". Four things are the lane's decisions that nothing here can check against the envelope producer: the category-to-kind table, cut-then-normalise as a rule producers must follow (ADR 017), the unit of the bound (code points here, whatever the producer cuts by), and the redaction order (the `Diagnostic` message is already redacted and cut to 500). Debatable entries: `NPM_ERROR` and `IMPORT_ERROR` as `compile`, `TEST_COLLECTION_ERROR` and `OPENREWRITE_INFO` as `quality_gate`. `FailureFingerprintTest` compares two functions of the same class, so a disagreeing producer passes. **Placed under R22 s3 in PLAN-AR-09 deliverable 4** (that plan builds the envelope and the `build` gathering).
- L1-3 (minor, verified): the spec counts `Category` as fourteen constants and names the range `COMPILATION_ERROR` through `TEST_COLLECTION_ERROR`; it held 15 at `6fa4bed5` (`IMPORT_ERROR` at `Category.java:68`, untouched since). The landing's "IMPORT_ERROR arrived after `6fa4bed5`" is false (info; the enum came with #285).
- L1-4 (info, verified): the label-to-module mapping (the AR-04 L1-1/L2-1 items) stays open as the spec said: `SkippedTest.moduleOf` gives the first path segment (Jest, pytest) or the last Gradle project segment, while `TestScopeDivergence.moduleForPath` (`:237-246`) derives `marketplace/bundles/X` and `test/X` to `X`. Absolute paths now yield labels like `Users` or `abs` that no footprint module matches. PLAN-AR-11 inherits it, and PLAN-AR-10 deliverable 3(c) pins the one path shape that is visibly wrong.

### Layer 2 — Implemented

- Met as the table says. Landing claims the diff bears out: the CodeRabbit fix (`recorded` cuts to 512 code points first, then checks blank), the Sonar S135 fix (`consume` is one helper), the 15-constant count and the kind distribution.
- **L2-1 (minor, verified; a test that cannot fail):** removing the most-severe-first sort in `occurrencesOnTheBase` (`BaselineVerdictEngine.java:166-168`) changes no test result. Every mixed-severity plan list is matched against a WARNING base, so the floor filters the ERROR anyway, and the JSON cases are ERROR only. A plan `[WARNING, ERROR]` against a base `[ERROR]` would make the unsorted engine spend the ERROR occurrence on the WARNING and mark the ERROR plan-caused: the property the Javadoc claims is untested. Placed in PLAN-AR-10 deliverable 3(a).
- **L2-2 (minor, verified; a test that cannot fail):** the bound is documented as code points and the code uses `offsetByCodePoints`, but no test puts a supplementary character at the 400th code point; "never splits a surrogate pair" is untested. Placed in PLAN-AR-10 deliverable 3(b).
- L2-3 (minor): the PR body says "each to the most restrictive unused occurrence"; the code takes the most severe sufficient one. Harmless, since later items are never more demanding; the sort carries the invariant. A lane misstatement, stated once here.

### Layer 3 — Correct

- **L3-1 (minor, verified; a false Javadoc claim): `SkippedTest.moduleOf("/x.js")` answers `x.js`**, the file name as the module, although its Javadoc (`SkippedTest.java:93-103`) says a path without another segment to name is `root`. A backslash path stays `root`; `./x` gives `.`. Both match the pre-change behaviour. No test covers `/x.js`. Placed in PLAN-AR-10 deliverable 3(c).
- L3-2 (minor, verified): fail-open by design in the 400-to-500 window — two diagnostics that differ only past 400 code points share one fingerprint, so a new failure whose first 400 code points equal a base failure's (same file and kind) is excused as baseline. ADR 017 states it. Stays here.
- L3-3 (info, verified): the same module given as both `mainSourcesChanged=true` and `false` yields a plan-caused entry and a debt entry, contradicting "never both"; only contradictory input reaches it, and `planCausedCoverageFailures` keeps duplicates where debt dedups per module.
- L3-4 (info, verified): a Gradle skip with a blank module is dropped silently, with no fact or count; ADR 018 chose that over a `root` fallback.
- No vacuous tests were found in the three parser tests and `bothParsersDeriveOneModule`.

### Documentation

- **F1 (minor, verified; a false claim): `core-build.adoc` says a log the schema accepts is always parsed to the end.** `recorded` removes one throw path only; other throwing constructors remain (`Diagnostic`, the `TestCounts` checks). Placed in PLAN-AR-10 deliverable 3(d).
- The two ADRs, the supersession notes of ADR 015 and 016, `03-parsers-and-gates.adoc:108` and the Traceability rows are consistent with the code. ADR 016's body lines 34-35 still read "uses the category name" but carry the inline "Superseded" note.

## Conformance to the Project's Own Rules

R10 test-first is evidenced per deliverable with failing run ids; the one honest exception (the new accessor's red state is a compile error) is stated. R20: `BaselineVerdictMatchTest` and `FailureFingerprintTest` use literals (`"pm-core"`, `"cannot find symbol: class Bar"`) and no `cui-test-generator` while their Javadoc says "the message text is the contract"; `CoverageFailure("pm-core", …)` is not a contract literal (minor, stays here). `guard: none on this harness (unenforced)`, so nothing was enforced by a hook.

## Minors kept here (no deliverable)

L1-3, L2-3, L3-2, L3-3, L3-4, the R20 literals, the omitted surface-delta names, and the lane's reviewer history (CodeRabbit reviewed after its own quota reset, Sourcery refused twice on quota and is optional).

## Metrics and Anomalies

`total_tokens` and `plugin_version` `unknown` (harness `opencode`, model `deepseek-v4.1-flash/high`). 28 builds, all `in_process_fallback` (the build server is not enrolled); three bound expiries named in the message and re-run at longer bounds.

## Routing and Merge Behavior

Merged through the merge queue as `fd12d281`. CodeRabbit required and reviewed `960f342a`, one minor inline finding fixed in `a9b04242`; Sonar `0` on each pushed head after the S135 fix.

## Reconciliation Actions

- Row PLAN-AR-14 → `shipped`, `pr` 893, `landing` `landings/PLAN-AR-14.md`, `plan_marshall_plan_id` `ar-14-baseline-and-skipped-test-fixes`; inbox message archived; row and spec archived.
- Leftovers placed under R22 s3 (no new plan): L1-2 → PLAN-AR-09 deliverable 4 (3 to 4); L2-1, L2-2, L3-1 and F1 → PLAN-AR-10 deliverable 3 (2 to 3). `corpus cross-check` after: PLAN-AR-09 2.5 (unchanged, its prompt flag was already set), PLAN-AR-10 1.5, no new gate overlap; `corpus dependencies` and `corpus surfaces` parse every spec.
- Staged specs that cite lines in files this merge changed (re-read at the head of `main` by their First Instruction): PLAN-AR-09 (3 files), PLAN-AR-10 (6), PLAN-AR-11 (3).

## Follow-Ups

- PLAN-AR-11 inherits the label alignment (L1-4). The envelope producer in `plan-marshall-mcp` must follow the table and the cut-then-normalise rule once PLAN-AR-09 states them (owed outside, R24).
- The earlier Open Defect "PLAN-AR-04 major defects" closes with this landing: L3-1 (counted match), L3-2 (fail-closed debt), L3-3 (fingerprint kind) and L3-4 (leading-slash module) are fixed and evidenced; L1-1/L2-1 stay PLAN-AR-11's.
