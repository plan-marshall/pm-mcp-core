envelope_version=1
sender_type=plan
sender_id=rb-ar-39-what-the-parsers-and-the-scan-miss
epic=pm-mcp-core-architecture
kind=landing
created=2027-01-01T01:29:52Z

## Landing facts

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-39-what-the-parsers-and-the-scan-miss
epic=pm-mcp-core-architecture
pr=#1375
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: s8 (2026-12-30), R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

## 1. Deliverables

PR #1375 merged in `6f4d80d7c8e7f4a8698d2a4b880f8dc3b79d3cd8`.

- **D1 — A red of ruff has a located finding in its full form** — **met**; order `test-first`. Tests: `PyprojectOutputParserTest.recordedRuffFullFormatYieldsLocatedFindings` and `PyprojectOutputParserTest.conciseRuffArgumentsLeaveLocatedFindings` (renamed from `shippedRuffArgumentsLeaveLocatedFindings` when main's PLAN-AR-37 landed). Failing run: commit `e1cf2564b`, output identifier `1a9207def8f64236a652aaa72e915bd1.log` (assertions at `PyprojectOutputParserTest.java:335` and `:358`). Commit `39f6a423c`. PR body Test evidence carries the same line.
- **D2 — A suite that never ran is not examined** — **met**; order `test-first`. Tests: `JestOutputParserTest.failHeaderWithoutExecutedTestsIsNotExamined[10,11]`, `ChangeLedgerRowStepTest.consoleBeforeSuiteFailureIsNoBaselineRed`. Failing run: commit `39f6a423c` with the D2 tests added before the fix; output identifiers `ea0b8f43bda94713a24c9aa4de77b44a.log` (`JestOutputParserTest.java:542`) and `8df357de87654ad7aa8672c893c30ef9.log` (`ChangeLedgerRowStepTest.java:2512`). Commit `6c2ac4fb5`. PR body Test evidence carries the same line.
- **D3 — The documents name what the chain rule does not see** — **met**; order `none` (documentation). Guide `core-build.adoc`, ADR `core-build/017`, specification `03-parsers-and-gates.adoc` item 4 with guide anchor `the-chain-rule`. Commit `ccb4ab0c7`. PR body Test evidence.
- **D4 — The scan finds the two forms it misses** — **met**; order `test-first`. Tests: `DocumentReadsTest.reportsAReader[4]` and `[5]`, plus the limit neighbour `Files.walk(root.resolve("doc"))`. Failing run: commit `39f6a423c` with the D4 tests added before the fix; output identifier `a4dd2277ea854b79bd433d8a8f5409d9.log` (`DocumentReadsTest.java:97`). Commit `fb73b28ee`. The `resolve("doc")` form was counted before deciding: made a hit, the scan of today would report **7 findings in 3 classes** (`CrossRefResolversTest` 4, `ChangeMapTest` 2, `AdrFilesTest` 1); `DocumentReadsTest`'s own neighbour fixture is covered by its existing exception. It stays a named limit in the `DocumentReads` Javadoc; ADR 016 records the count. PR body Test evidence.
- **D5 — The guides say what the schema pins and the CI list check now** — **met**; order `none` (documentation). `core-config.adoc`, ADR `workflow-model/005`, `store-schemas.adoc`, `provider-ci.adoc`; commit `71090078e`. PR body Test evidence.

Per-head test runs: `39f6a423c` scoped `PyprojectOutputParserTest` (40 pass); `6c2ac4fb5` scoped `JestOutputParserTest,ChangeLedgerRowStepTest` (223 pass); `fb73b28ee` scoped `DocumentReadsTest` (45 pass); `71090078e` quality-gate, test-compile and module-tests; `4915d1009` quality-gate, test-compile, module-tests, coverage and both integration-test runs; `9ac12d5ae`, `27dc702cd`, `2a025ab0b`, `27a80dc70` quality-gate (and CI build) at each pushed head; `27a80dc70` also test-compile, module-tests, coverage, both integration-test runs and CI green.

## 2. Personas and skills

- Implementer persona (`persona-implementer`) for D1, D2 and D4; documenter persona (`persona-documenter`) for D3 and D5; code-reviewer persona (`persona-code-reviewer`) for all self-review rounds and review triage.
- Declared skills loaded before work: D1, D2 and D4 named `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; D3 and D5 named `pm-documents:ref-asciidoc`. Skills added for surface drift: none. Global skills declared: none.

## 3. Hypotheses

- D1 OBSERVED (ruff concise-only) — **confirmed** at `PyprojectOutputParser.java:93-99` before the change; the parser now reads both forms.
- D2 HYPOTHESIS (Jest prints console output in front of `Test suite failed to run`) — **refuted** by a recorded Jest 30.5.2 probe on 2026-12-30: console output was printed before the `FAIL` header, not inside the suite block; the case remains a unit fixture of `JestOutputParserTest` and `ChangeLedgerRowStepTest`.
- D4 OBSERVED (`DocumentReads.DOCUMENTS` names neither root document) — **confirmed** at `DocumentReads.java:74-75` before the change.
- D5 OBSERVED (three guides describe the old schema-pin/State-Catalogue/CI-list checks) — **confirmed** at the cited lines before the change.

## 4. Findings

- Self-review round 1: `core-buildsystem.adoc` false sentence about the two ruff tests; ADR `README.adoc` index missing PLAN-AR-39 amendment — fixed in `8256fca74`.
- Self-review round 2: nothing open.
- Self-review round 3 (after main merge): stale `PyprojectOutputParserTest` Javadoc/`@DisplayName`; stale `Traceability.adoc` concise-only claim; stale `domain-extensions.adoc` watch Remaining — fixed in `27dc702cd`; pre-commit rewrite of `AdditionalRulesTest.java` committed in `1ba95a70c`.
- CodeRabbit review 1 (15:04 UTC): three inline threads (Jest output-only summary fallback; `RUFF_FULL_DETECT` crossing newlines; provider-ci runtime-guard attribution) and one body finding (`core-config.adoc` pin scope) — all fixed in `4915d1009`, threads replied and resolved, body disposition recorded.
- CodeRabbit review 2 (16:17 UTC): one inline finding (ruff full location needs its title before recording a module) — fixed in `2a025ab0b`, thread replied and resolved.
- SonarCloud first read at `27dc702cd`: 3 new issues (`java:S8786` twice and `java:S135`, all in `PyprojectOutputParser`) — fixed in `4915d1009` (stated-reason suppressions, no nested `continue`); read at `27a80dc70`: 0 confirmed, gate OK.
- CI failures outside the branch: `workflow-core` 0.1.0-SNAPSHOT API mismatch (fixed by merging main, which carried the workflow updates); one flaky pre-existing `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` (passed on rerun and in the final CI).
- Final pre-commit rewrite of `PyprojectOutputParser` indentation committed as `27a80dc70` and re-verified.

## 5. Reviewers

- **coderabbit (required, `quota_limited`, `review_complete_after_handling`)**: reviewed `9ac12d5ae` and `4915d1009` (COMMENTED); quota refusals recorded at 23:36, 01:09, 02:49, 04:21, 06:02, 07:41, 09:22 UTC with all mandated 90-minute waits and the escalated trigger posted once; qualifying reviews exist on record, every finding handled and every thread resolved. Highest head reviewed: `4915d1009`; merge head `27a80dc70`; authorization applied by `review_complete_after_handling` with qualifying review on record, and `review-gate --required-reviewer coderabbit` returned `merge_allowed: true`, `all_handled`.
- **sourcery (optional, `quota_limited`)**: triggered 23:36 UTC; refused on the monthly free line allowance; optional.

## 6. Operator questions

- One question-tool call: "PR #1375 is blocked by an external dependency change: de.cuioss:workflow-core:0.1.0-SNAPSHOT changed its API in pm-workflow (latest local build fails to compile pm-workflow; GitHub CI fails in PlanUnitReaderTest/PlanWordsTest with the same mismatch), and no pm-workflow production file is changed by this plan. How should I proceed?" Options: "Stop and write open landing", "Keep waiting and retrying". Selected: "should be fixed by now, re-check". Free-text operator messages: none.

## 7. Rule check

- guard: none on this harness (unenforced). No guard log line can be claimed as enforcement; the run's own actions are reported instead: no guard refusals were recorded.
- Rule deviations by this run's own actions: early exploration used shell `grep`/`find`/`ls`/`head` and chained commands (instead of file tools and one command per call); `uvx ruff@0.17.8` and `npx jest@30.5.2` were run directly to record the required ruff logs and confirm the Jest hypothesis (not via the executor/build map); the executor was regenerated with `generate_executor generate --force` after the mid-run executor-skew (the prescribed remedy, writing `.plan/execute-script.py`). All other script calls went through `python3 .plan/execute-script.py`.
- No restarts; no killed sub-agent; three self-review sub-agent dispatches (rounds 1–3) with findings fixed as above; repeated build retries after queue timeouts are listed in section 8.
- Spec read: `spec_source: ledger_worktree`; `spec_differ` was not carried (copies agree). Executor skew: initial `match` (0.1.2360/0.1.2360), mid-run `skew` (executor 0.1.2360, lane 0.1.2371), regenerated to 0.1.2371, final `match` (0.1.2371/0.1.2371).
- Main moved twice during the run; both merges were made in the worktree with the resolved commit trailer and re-verified.

## 8. Build server

- Setup preflight: `ready` (project enrolled). Mechanism: every routed build ran `daemon_longpoll` (40 build invocations recorded in this run); `in_process_fallback`: 0; `degraded` fallbacks: none; `launch-fault-retry`: none; killed jobs: none.
- Bound-expiry retries: `verify -Ppre-commit` at `71090078e` expired at the 588s bound (3715 tests passed, 0 failed) and was completed by the split form (`quality-gate`, `test-compile`, `module-tests`); at `4915d1009` and `2a025ab0b` it expired at 1800s/2400s with all tests passed and was retried with a raised or no-parallel bound; flaky `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` failed once locally and once in CI and passed on retry. External `workflow-core` SNAPSHOT mismatch failed coverage/pre-commit before main's workflow fixes were merged.
- `runtime_stamp_reason` was not carried by resolve; `plugin_version` is `unknown`.

## 9. Residue

- Sonar `quality_gate_status=ok`, `sonar_open_new_issues=0` at merge head `27a80dc70`.
- Optional reviewer Sourcery refused on its monthly free quota; no required reviewer was skipped.
- No base worktree remained on disk; `cleanup_owed=false`. Worktree removed, branch refs pruned, main checkout updated to `6f4d80d7c8e7f4a8698d2a4b880f8dc3b79d3cd8`.
