# PLAN-CL-71 landing — the host-resident surface inventory and the `tools.idioms` span

PR #928, merge commit `62aaa8838` (2026-12-14). Lane plan id: `rb-cl-71-host-resident-surface-inventory`. Harness `opencode`, model
`deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read the claimed majors at the merge commit (ADR
`core-profile/025:32-34,44-49`, `SurfaceBound.java:22-24,71-76,169-182`, `SurfaceBoundTest.java:34-60`, `git grep DescriptionShapeRule`
over `pm-core/src/main`, and the diffs of `02-placeholders.adoc` and `harness-profiles.adoc`). Build, coverage, Sonar and the
"failing at base" log claims were not re-run.

## Verdict

The calculator, the derived bounds, the named-runtimes record and the `tools.idioms` span with its refusals are implemented and
tested; the package file is gone and its tails are in `owed-outside.adoc`. The documents that describe the derived bounds say more than
the code does, and the shape rule is not held where the shape bound is enforced. 0 blockers, 3 majors, 20 minors. D1 and D4 are met;
D2 and D3 are partly met.

## Majors, placed in a staged plan (PLAN-CL-02, now 5 deliverables)

- M1: ADR `core-profile/025` ("Bound the length by the maximum") says four times the median "still admits the whole measured set".
  The test fixture is the PM-WATCH-CLIENT-3 population (median 119, maximum 721, `SurfaceBoundTest.java:42-45`), the derived maximum is
  `roundUp16(4*119) = 480`, and `check()` refuses every description over it (`TOO_LONG`), including the measured outliers.
  `acceptsTheFixtureSetAtTheBound` draws lengths only from the derived range, so it cannot show it. Placed: **PLAN-CL-02 deliverable 5**.
- M2: ADR 025 (Decision, `:32-34`) and `core-profile.adoc` say `derive` computes the bounds from the distribution's `count`, `mean`,
  `median`, `maximum`, largest-share, `maximumLines` and `controlCharacters`; `derive` reads `median()`, `maximumLines()` and
  `controlCharacters()` only (`SurfaceBound.java:73-76`); the rest is validated and recorded. Placed: **PLAN-CL-02 deliverable 5**.
- M3: `DescriptionShapeRule` is documented as the rule "a description is held to"; no type of `pm-core` main refers to it, and
  `SurfaceBound`, `ShapeBound` and `Derivation` can be built with no runtimes or models named. D3 is met literally for a type that is
  not connected to the bound that is enforced. Placed: **PLAN-CL-02 deliverable 5** (the choice between connecting it and rewording
  the documents is the operator's, at the outline).

## Surface

Undeclared files touched, named by the landing: `generated-builder-refusal-exceptions.txt` and
`doc/implementation-watch/domain-extensions.adoc`. The `02-placeholders.adoc` Derived Bounds bullet still reads "a build-time test
enforces the bound" while that test over the served set is owed to `plan-marshall-mcp`; the PM-WATCH-CLIENT-3 state line is honest
("partly covered"), so the spec condensing is a minor.

## Minors (kept in this record only)

- `SurfaceBound` Javadoc "a bound is never a chosen number": the factor 4, the quarter minimum and the rounding to 16 are chosen.
- The `SurfaceBound` constructor does not check that the bounds match the derivation; any non-blank rule strings pass.
- Nothing computes a `SurfaceDistribution` from a `ResidentSurface`; it is hand-typed. `ResidentSurface.Kind` has no kind for the
  `pm_skills` catalogue entries the specification calls resident.
- `ResidentSurfaceTest.measuresTheResidentSubset` rebuilds the implementation's switch for its expectation;
  `DescriptionShapeRuleTest` compares `statement()` to the same constant; `leavesATemplateWithoutAnIdiomSpanUnchanged` compares to a
  constant, not before and after.
- `HarnessProfileRenderer.unclosed()` gives an unterminated `{{#idiomatic` the reason `MALFORMED_IDIOM_SECTION`.
- No test covers an `idioms` block present while the span's name is absent from it; no idiom-specific digest test for Invariant 2.
- `rendersAnIdiomNameOutsideTheOldGrammar` names a grammar that no longer exists; `02-placeholders.adoc` lists ADRs 022-024 but not 026.
- `ResidentSurface` Javadoc says the renderer "measures the rendered bytes"; it digests them. `core-profile.adoc` says the minimum is "a
  quarter of the median" without the integer rounding. `SurfaceBound.check` lets `\n` and `\r` pass the control-character check; the
  Javadoc does not say which characters count. The `largestShare` boundary 1.0 is untested.
- The `ProfileValidator` rule change (a rewrite without `replacement` validates and is refused at render) is named in the landing and
  tested; `01-profile-schema.adoc` and the validator Javadoc were not shown to say so.
- Owed outside, in `owed-outside.adoc`: the served-set measurement and the PM-MIG-5 baseline, the build-time bound test over the served
  set, the PM-TEST-6 measurement of PM-WATCH-CLIENT-1/-2, the enumeration for PM-WATCH-CLIENT-6/-EXT-23, and the idiom span's use in the
  canonical templates.
- The lane read the ledger-worktree spec (`spec_differ=true`); it asked the operator one question (CodeRabbit quota wait) and the
  operator chose to wait.
