envelope_version=1
sender_type=plan
sender_id=rb-ar-42-a-red-run-ends-an-older-green
epic=pm-mcp-core-architecture
kind=landing
created=2027-01-02T17:08:01Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-42-a-red-run-ends-an-older-green
epic=pm-mcp-core-architecture
pr=#1399
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# Landing: PLAN-AR-42, a red run ends an older green

Merged as `2d1f599e2` (#1399, 35 files) through the merge queue, from head `adec44848`. Outside the ledger, the merge commit holds the same tree as that head.

The runs of the merge commit on `main` are green: Maven Build (53326029342, with the deploy of the snapshot), Integration Tests (53326029308), Scorecard (53326029256).

## Standing rules

Standing rules: s8 (2026-12-30), R01 R02 R05 R06 R07 R08 R10 R11 R13 R14 R18 R19 R20 R23 R24.

- R18: `sonar_open_issues` = 0 at `adec44848`, quality gate OK, coverage of new code 96 %.
- R11: no new ADR. ADR `core-build/019`, `020` and `026` are amended, `core-build/023` and `runtime-job/033` corrected, the rows of `doc/adr/035` re-derived.

## Deliverables

All in #1399.

1. **A later red ends an older green** (`251a21ac0`). `FreshnessGate.coveringRows` picks the rows for the gate and for `GateRows`; trees are compared afterwards. `FreshnessVerdict` names each missing job with gate, build system and modules. At the merge base 20 test cases of the four classes failed.
2. **A row of the whole tree needs a whole run** (`b1b3619d6`, `cfccf5864`, `53fc6e683`). No row after a test selection, no `baseline_red` after a run that may have stopped early, no row for an unstated scope.
3. **Only rows of ruff are read as ruff's** (`de0769c99`, `cfccf5864`, `53fc6e683`, `adec44848`).
4. **Documents and two tests** (`ecf9b6401`, `3c508c5fb`). Each of the two tests failed with the code it covers taken out.

Gate at the head: `verify -Ppre-commit,coverage` green, 35,360 tests, no file rewritten; integration tests green, 24 for `pm-core` and 66 for `pm-runtime`.

## Hypotheses

The spec has no HYPOTHESIS. Its OBSERVED claims were read again at `d18a5bb92` and hold. Two questions it left open:

- 1(c), does a caller need the `expect: red` build rows in `GateRows`: no. No code here writes such a build row, and no caller needs it, so both readers leave it out.
- 2, can a red run that stopped early get a row of the whole tree: yes, it could. Closed for a Maven reactor with a `SKIPPED` project, for every failed Gradle build and for a pytest run with the banner of an early end.

## Findings

- Gate 2, one fresh agent, three readings (at `ecf9b6401`, `cfccf5864`, `53fc6e683`). The first two found defects, which were fixed; the third found wording only.
- CodeRabbit, two reviews. At `da519f334`: 4 threads and 2 findings in the body; 5 fixed in `adec44848`, 1 declined (the modules of a failed row, see Residue). At `adec44848`: 1 minor finding in the body, answered and kept as a limit. `review-gate` counts the same 3 body findings.
- CodeRabbit's answer in one of the four threads was an error message of its own and not a verdict on the fix. Its later review of `adec44848` raised nothing there.
- Sourcery (optional) did not review: its monthly line quota is used up.
- Sonar: 1 finding at the first read (`java:S1117` in a test), fixed in `b1496e8ef`. `sonar_open_issues` = 0 and the gate is OK at the head.

## Decisions taken without asking

- A single later row must cover all modules of the red run. Two green rows that cover them together do not end the red, as the spec says "a later green row".
- Mypy rows are guarded like those of ruff: a traceback line with `error:` filed one.
- `ParsedBuild.mayHaveStoppedEarly` carries the early end. It is asked only for a failed run.
- The scope question is asked for every footprint, not only where the run's build system has no module in it.
- Changed beyond the expected surface: `GradleOutputParser`, `MavenOutputParser`, `ParsedBuild`, `PythonFailureEvidence`, the tests `GradleOutputParserTest`, `MavenOutputParserTest`, `ParsedBuildBuilderContractTest`, `DeliverableBuildFateTest`, `ExecuteTestData`, and `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`.
- `main` was merged once into the branch (`da519f334`, for #1391), and every gate passed again after it. The move by #1401 was the ledger alone and was not merged.
- CodeRabbit reviewed the last code commit. The reading agent of gate 2 did not read `adec44848`.
- I cancelled builds of my own only: two gate builds whose head had changed (`d185d624`, `39fd55b5`) and one integration build left over from a stopped loop.
- `switch-and-pull` was skipped: the main checkout is on the branch of another session (`feature/cl-124-…`).

## Questions asked

None.

## Residue

Limits of the merged code:

- **Scoped runs get no row yet.** Until the adapter (R24) fills `derived.modules()`, a scoped Maven or Gradle quality gate leaves no row. The entry in `owed-outside.adoc` says so.
- The failed row of such a run claims the whole tree. CodeRabbit asked for the module instead; declined, because it fails closed and the adapter supplies the modules.
- **A finding can be lost with `ruff -q`.** A ruff or mypy row whose path itself starts like a quoted line (a folder named `1 + package`, `- package` or `E   package`) is refused, as 3(b) demands for these forms. With ruff's count the log then proves nothing. Without the count, a pytest failure of the same log that the baseline explains can still become `baseline_red`. This limit stands in the pull request, not in an ADR or a guide.
- An early end without a trace in the log is not seen: npm chains with hidden command lines, a Python script that chains tools, a Maven reactor resumed with `-rf`. ADR `core-build/019` names them.
- Any failed Gradle build over a footprint without a Gradle module gets no proof, also with `--continue`.
- A later green row of another tree, standing in the place of a red row or a proof, keeps the gate stale.
- `latestGateRow` still counts `expect: red` rows; nothing writes one.
- `owesRow` can write a second failed row for a job.

For a follow-up:

- PLAN-CL-127 changes the same class (`ChangeLedgerRowStep`) in its second pull request, which starts after #1402. Its session confirmed that it adapts to `uncoveredPopulation` there and re-derives the rows of `doc/adr/035`.

What the runbook missed:

- CodeRabbit's limit of one review per hour for the whole account cost about 50 minutes: the trigger at 13:09Z was refused, the review came at 14:08Z. The runbook names the limit, but no way to see beforehand whether another session has used the hour.
- The build server works through the builds of one directory in turn and shares its slots with other sessions. At the final head the two integration builds ran 6 minutes together and waited 52.
