envelope_version=1
sender_type=plan
sender_id=rb-ar-04-gate-coverage-facts
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-12T06:48:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-04-gate-coverage-facts
epic=pm-mcp-core-architecture
pr=#863
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-AR-04 landing — gate facts, test-scope divergence, baseline verdict

Standing rules: s2 (2026-12-11), read at the start; rules R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20 bind and were followed (R12 not needed: no log record).

## 1. Deliverables

- **D1 — the gate scope and the coverage facts** — met. Tests: `GateCoverageTest` (boundary verdict, 6 fixture cases; structural limits; uncovered split; parity; scope), `GateFactsSchemaParityTest` (member order, required set, enums, bounds, SchemaValidation of the written object, non-vacuous negative control, JobRecord round-trip). Order `test-first`: failing run at base `820d9a5c` (`maven-2026-12-12-042752.log`, full path `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-12-042752.log`; no `GateFacts`/`GateScope`/`StructuralLimits` at that sha); passed at `ae92a544` (`maven-2026-12-12-042441.log`, 43 tests).
- **D2 — the test-scope divergence and the `skipped_tests` record** — met. Tests: `TestScopeDivergenceTest` (20 resolve cases ported from the original's suite, the divergence truth table, 8 exclusion cases incl. the matched control, the parser skip cases incl. Maven's answered absence) plus the Maven/Gradle/Jest/Pyproject parser suites. Order `test-first`: failing run at `820d9a5c` (`maven-2026-12-12-043206.log`; no `TestScopeDivergence`); passed at `e18b5cb4` (`maven-2026-12-12-043105.log`, 126 tests).
- **D3 — the baseline verdict engine and the documentation** — met. Test: `BaselineVerdictEngineTest` (fingerprint normalisation and three precomputed digests, all-baseline/mixed/none-baseline/unobtainable-base, the one-character control, the whitespace control, three debt cases). Order `test-first`: failing run at `820d9a5c` (`maven-2026-12-12-043733.log`; no `BaselineVerdict`/`BaselineVerdictEngine`); passed at `45987d04` (`maven-2026-12-12-043412.log`, 18 tests).
- Per-head test runs: `f2e14118` (6863 tests, `maven-2026-12-12-054142.log`), `efaedb9a` (6868, `maven-2026-12-12-061015.log`), the merge head `7ee1dce9` (pm-core 7153, `maven-2026-12-12-062416.log`; pm-workflow 10616, `maven-2026-12-12-062651.log`); pre-merge `verify -Pcoverage` and `-Pintegration-tests` green at `18ce1d9e`.

## 2. Personas and skills

- `persona-implementer` applied to all three deliverables (the spec's `Persona:` line).
- Domain skills read as standards (R20): `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` for D1/D2/D3, and `pm-documents:ref-asciidoc` for D3's documentation.
- Surface delta (R19, undeclared but touched): `EslintOutputParser`, `NpmErrorParser`, `TapOutputParser`, `TypeScriptOutputParser` (their `ParsedBuild.builder` call needs the new `skippedTests` component), `ParsedBuildBuilderContractTest`, the new test helper `GateFixtures`, and the pre-commit profile's import/format rewrites of `DecisionPartReader`, `DecisionVote`, seven Decision/Question tests and `DecisionEnvelopeReader`+test (committed as `d38e322d`). None is a spec surface change of behaviour.

## 3. Hypotheses

- "The original `_test_scope_divergence.py` classifies a scoped-versus-whole-tree outcome pair while the specification speaks of test filter flags and skipped-test properties" — confirmed (`_test_scope_divergence.py:271`, `03-parsers-and-gates.adoc:97`); both are carried and ADR `core-build/015` records the difference.
- "The normalized message of the fingerprint has no definition" — confirmed (`failure-envelope.schema.json:19`, `03-parsers-and-gates.adoc:141`); defined in ADR `core-build/016` and the specification (Unicode NFC, Unicode whitespace collapsed, trimmed; line-framed components, SHA-256, lower-case hex).

## 4. Findings

- Self-review round 1: 19 findings; F1–F9 and F11 fixed in `18ce1d9e`; F10 (the condense is a pointer append over the requirement text) accepted as the operator-level reading of R05; F12 (the resolver knows the marketplace layout, fail-closed elsewhere), F16 (parity table recorded, not re-derived), F17/F18 accepted/recorded.
- Self-review round 2: N1 (over-long skip values threw from a parser — fixed by `SkippedTest.recorded`, `bbda0dc0`), N2 (Gradle root task — fixed), N3 surface delta, N5 (AR-11 inherits the label→footprint mapping), N6 (UTF-16 unit — superseded by the code-point cut); N3/N5 recorded here.
- Self-review round 3: OPEN 0; P1 (nested Gradle path fixture) and P2 (guide sentence) added in `f2e14118`.
- PR review (CodeRabbit, review at `f2e14118`): 10 inline findings + 1 review-body finding, all disposed:
  - `anchor` — fixed `efaedb9a` (thread resolved).
  - `adr-014-links` / `adr-016-links` — fixed `efaedb9a`.
  - `coverage-overlap` — the caller contract documented (`BaselineInput`: a coverage failure is not also a diagnostic), `efaedb9a`.
  - `fingerprint-kind` — the definition clarified (the diagnostic's kind is its category; the envelope passes its closed kind), `efaedb9a`.
  - `gradle-spaces`, `gradle-task-boundary`, `jest-timing`, `pytest-optional-line`, `skip-code-points` — fixed `efaedb9a`, fixtures added.
  - review-body `undeclared-empty-uncovered` — answered: the schema cannot express the case without an edit the Standing Constraints forbid; `undeclared` is empty exactly when every registered kind was attempted, and the settlement reads the declared-scope fact from the gate definition.
- Sonar (PR 863, head `7ee1dce9`): the five first-run code smells were fixed in `7ad324cb` (duplicated literals, the ported regex suppression, two `assertThrows` lambdas, the `record` variable); the read at the merged head reports 0 open issues, quality gate OK (91.4% new-code coverage).

## 5. Reviewers

- `coderabbit` (required): reviewed `f2e14118`; the marker names that commit (`kind=reviewed`), its 10 findings are handled and its threads resolved, so the `review_complete_after_handling` exemption applies and no re-trigger was posted for the later heads. A re-trigger at `05:44` consumed the allowance; the post-`7ad324cb` notice reports the rate window (next review ~06:46) and the run ended without a new review. Standing authorization not needed beyond the done exemption.
- `sourcery` (optional): refused — the PR diff exceeds its 150,000-character limit; recorded, not gating.

## 6. Operator questions

1. Asked: the main checkout was not clean (two untracked `pm-provider-git` files of the sibling lane). Options: proceed and leave them / stop / delete. Selected: **proceed, leave both files** (recorded; nothing was deleted).
2. Asked: the spec requires reading `../plan-marshall` for the port, while the lane forbids reading outside the repository root. Options: allow / do not read. Selected: **allow reading `../plan-marshall`**.
No free-text operator messages. No question tool was unavailable.

## 7. Rule check

- `spec_source=ledger_worktree`, no `spec_differ`; `executor-skew` verdict `match` (0.1.2266/0.1.2266); guard `none` on this harness (unenforced), so nothing is claimed as "all kept".
- Deviations, all operator-approved or reported: reading the sibling checkout (question 2); the base-evidence copies were made with `cp`/`rm`/`mkdir` into the detached base tree and returned to its tracked state before each cleanliness check (no clone, no raw `git worktree add` into `.plan/temp`, no hand-run generator, no edit of a harness file in the base copy); the base tree and the plan worktree were removed with `git worktree remove` (never force).
- No pre-existing test assertion was removed or relaxed (the `d38e322d` rewrites are import/format plus `assertEquals(null, …)`→`assertNull(…)`).
- One rule bend recorded: the full-reactor `verify` hit the build tool's 300 s default and then a 540 s bound; the gate continued with the per-module split form (`pm-core`, `pm-workflow`), never a re-submitted bound.

## 8. Build server

- Setup preflight: `disabled` (project not registered — no daemon probe). Every build ran `in_process_fallback` (`build_server: disabled`); no launch-fault retry; no `killed` job; the two bound expiries of the full-reactor `verify` are the only fallbacks, and the per-module split replaced them.
- Host-dependent failures, identical at the base sha and outside this plan's surface: `DocumentationScanTest`, `MarshallPluginScanTest`, `BuildGuardsIT` (JUnit `@TempDir` is the non-canonical `/var/...` path on macOS), `JGitOperationsPathTest.commitsALinkThatReplacesATrackedDirectory` (pm-provider-git), and pm-runtime's `DecoyPlacementTest`/`IsolationStageTest`/`SubprocessJobRunnerTest.pidReuse`. CI (Linux) is green on the merged head.

## 9. Residue

- R05 condense: the Gate Honesty Verification items 2–4 keep their requirement prose and gained the pointer paragraphs rather than being reduced to one sentence; accepted as the operator-level reading, no follow-up.
- `parity_population` is the ported table of the sibling's Python gate (mypy/ruff/pytest/plugin-doctor); it is mandated by the spec's "ported expected values" and describes no PM-MCP Java gate yet. Spec-level observation for PLAN-AR-11/the next staging.
- PLAN-AR-11 inherits the mapping from the parser's skip label to the realized-footprint module (recorded in ADR `core-build/015`); it is named in the spec's Dependency section as AR-10 only, so the hand-off should name it.
- `uncovered` cannot distinguish an undeclared scope from a declared full run when every registered kind was attempted (the schema's closed shape); the settlement reads the declared-scope fact from the gate definition. Accepted, recorded in the PR reply.
- Base-evidence runs: the base tree at `820d9a5c` was removed after the last check; the failing-run logs stay under `.plan/local/plans/NO_PLAN/build-results/pm-core/` and the merge commit is `6fa4bed59fa686e67fd80a6cd7b4eb0046670839`.
