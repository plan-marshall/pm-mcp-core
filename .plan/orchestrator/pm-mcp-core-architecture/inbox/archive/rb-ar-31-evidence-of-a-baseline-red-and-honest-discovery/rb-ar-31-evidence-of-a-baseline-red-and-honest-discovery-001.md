envelope_version=1
sender_type=plan
sender_id=rb-ar-31-evidence-of-a-baseline-red-and-honest-discovery
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-25T01:06:55Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-31-evidence-of-a-baseline-red-and-honest-discovery
epic=pm-mcp-core-architecture
pr=#1230
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

Merge commit `fba056c533a15ff93aac58cc20efe0c65c985638`; last branch head `65d5a47fe`. 49 files.

## 1. Standing rules

Standing rules: s6, R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24. Executor 0.1.2304, lane 0.1.2312 (8 apart, tolerated).

## 2. Deliverables (all in #1230)

1. **A base failure explains a red only where it names what failed: met.** `BuildToolLines.namesWhatFailed`, `ParsedBuild.everyFailureFiled`, `GradleFailureEvidence`. 5 of 93 tests of `ChangeLedgerRowStepTest` failed at the base (log `maven-2026-12-24-202506.log`). Per parser family: pytest, ESLint and TypeScript always file a place; Jest files `<suite> › <test>` without a file when the log has no FAIL header, added to the rule; TAP and npm have no form that names a test or a package.
2. **A run whose tests were filtered out is not stamped fresh: met.** `GateInput.selection`, `TEST_GATES`, `GateFacts.derive`. 35 of 131 tests failed without the check, one of them for a fixture fault (log `maven-2026-12-24-204331.log`).
3. **An unread dependency tree never reads as no dependencies: met,** Maven and Gradle.
4. **The key of a discovery job covers the build logic: met.** Deliverables 2(d), 3 and 4 together: 42 of 181 pm-core tests failed at the base (log `maven-2026-12-24-202936.log`), 20 of them in `DiscoveryJobKeyTest`.
5. **Documents and one unused method: met.** 5(c) is documented, not changed: a test that fails at two lines counts twice.

Builds at `65d5a47fe` on macOS: `verify -Ppre-commit --fail-at-end` rewrote nothing; `verify -Pcoverage --fail-at-end` met the coverage checks of the nine modules that reached them. Both end red on macOS for the four known tests only (`UnitPlacementTest` 3, `EpicWorktreeTest.deletedWorktreeRecreated`); pm-core 11060 and pm-runtime 5586 tests without a failure. Both integration-test builds green. CI on Linux green.

## 3. Hypotheses

- Gradle prints `N: Task failed with an exception.` for several failed tasks: **confirmed** by a run of Gradle 9.8.1.
- Maven prints a download line between the banner and the root line: **confirmed** by a run of Maven 3.9.16 with a cold repository.
- Premise of 1(g), "the Maven parser files every `[ERROR]` line": **false in one case.** The deduplication drops an error that shares category, place and the first 100 characters with an earlier one. The member is therefore `false` for a cut log and where such an error with other words was dropped.

## 4. Findings

- Self-review by a fresh agent: 12 findings. Fixed: the dropped Maven error, a branch after an empty line, Gradle configuration names with `_` or `-`, a short assertion message, stale texts, unused lambda parameters. The rest is stated as a limit, named below, or deliberate (no commit trailer). 7 new test cases failed before the fixes (log `maven-2026-12-24-211234.log`).
- CodeRabbit: 3 inline findings, all fixed, one after a justified follow-up. 7 body findings, my own count; `review-gate` reports 0. One fixed (Traceability); six answered without a change: old ledger rows and old cached results (3 findings; `plan-marshall-mcp` at `9a9086c` calls none of these classes), `quality-gate` not among the test gates, the gate list repeated in a test, and Gradle metadata not kept for an unreported module (the closed shape of 3(c)).
- Sourcery did not review: its free quota is used up until 2027-01-01. It is optional.
- `sonar_open_issues`: 0 at the merged head, quality gate OK, coverage on new code 97.4 %. The first analysis had 2 (S9358, S3398); both fixed.
- The merge queue dropped the pull request once: run 51695357647 failed on `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` alone, the flaky test the spec names. Enqueued again with the same head, merged. The open #1229 removes that test method.

## 5. Decisions taken without asking

- No `Co-Authored-By` trailer on commits: an instruction of the session's harness forbids attribution lines and overrides `CLAUDE.md`.
- The six other parsers leave `everyFailureFiled` `false`. The member is asked only where a baseline error explains the red; coverage debt keeps its rule.
- A scope counts as stated only where the row names that one module; any other scope is a divergence.
- `test` stays among the gates as the spec says, but the closed `gate_kind` set of the ledger holds no `test`, so such a run has no row before or after this plan.
- Maven: a foreign line inside a tree that is no branch is a diagnostic only; an unreadable branch at any depth makes the module unreported. Gradle: `unspecified` and a cut after the dependency report keep the project reported.
- Key: a literal with `$` or a backslash and an absolute path count as an expression.
- The schema text of `proof_source` is unchanged, because it is still true.
- The commit no reviewer saw: `65d5a47fe`, two sentences in the specification and in ADR core-discovery/005. The conflict of the last merge of `main` was in the line numbers of ADR 035 only and is in the head CodeRabbit reviewed.
- Two extra worktrees for parallel builds, removed. Builds ran with `--fail-at-end` and an explicit `--timeout`, because the first runs stopped at the known macOS failures or ran past the learned bound.
- Touched without being named in the spec: `03-module-discovery.adoc`, `core-buildsystem.adoc`, `DiagnosticCollector`, the new `GradleFailureEvidence` with its test, `GateCoverageTest`, `MavenOutputParserTest`, `TestCountSummariesTest`.
- Test classes above 400 lines, reported and not split: `ChangeLedgerRowStepTest` 2456, `DiscoveryJobFactsTest` 647, `BuildSystemEdgeResolversTest` 597, `BaselineRedRowTest` 553, `DiscoveryJobKeyTest` 529, `GradleDiscoveryOutputParserTest` 503, `MavenDiscoveryOutputParserTest` 428, `BuildToolLinesTest` 415.

## 6. Questions asked

None.

## 7. Residue

- **`quality-gate` is not asked for its test selection.** 2(a) names five gates. `quality-gate` maps to `verify -Ppre-commit` and to Gradle's `check`, which run tests, so a filtered run of it can still be stamped as a fresh `quality-gate` row.
- npm and pyproject gates never get a `baseline_red` row, because their parsers leave the member `false` (follows from 1(c)).
- A Gradle test task whose worker crashes after its count line, beside an old failing test, may still count as the base's failure. Suspected from reading, not reproduced.
- The key does not cover: an `includeBuild` in a script the settings apply, a build included from outside the project root, and a resource of a build included by an expression.
- A test of the same name that fails in another module counts as the base's failure, because the line names no module.
- Plugins and source sets of a Gradle project with an unreadable dependency report are not kept.
- Runbook: see the points told to the user at the end of the run (known macOS failures against "all green", parallel builds, a `main` that moves faster than the gates).
