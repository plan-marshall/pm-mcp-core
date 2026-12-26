envelope_version=1
sender_type=plan
sender_id=rb-ar-32-completeness-evidence-for-every-build-system
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-26T14:19:03Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-32-completeness-evidence-for-every-build-system
epic=pm-mcp-core-architecture
pr=#1247
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=3
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=10
review_body_findings_handled=10
sonar_open_new_issues=0
```

## Standing rules

Revision s6, 2026-12-22: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24. R12 and R13 held: no log record, schema, format version, dependency or `pom.xml` changed.

## Deliverables

One pull request, #1247, merge commit `25dbf1c4eebce0bb5cac1883e991ec06fa8c270a`.

1. Two Maven modules that fail in one goal: done.
2. ESLint, TypeScript, Jest by count: done except 2(g) for ESLint and TypeScript. Their logs name no examined module (ADR `core-build/019`, by design), so `ChangeLedgerRowStep` withholds the row before it reads `everyFailureFiled`. The operator decided on 2026-12-25 to set the member and pin the limit. `redWithoutAnExaminedPopulationIsNoBaselineRed` pins it. Counted as not fully met, so `deliverables_done=3`.
3. pytest, mypy, ruff by count: done.
4. Maven tree in other characters, and the documents: done, with an own entry in `doc/Traceability.adoc`.

## Hypotheses

- HYP 1, the tokens of the dependency plugin: confirmed by a run of 3.11.0 with `extended` and `whitespace`.
- HYP 2, each error on an `[ERROR]` line of its own: confirmed by a recorded log and a probe with two modules.
- A premise of the spec is false: a failing test does not always have its own line. `failsafe:verify` started alone prints none, so the second of two goal lines could hide a module. `MavenFailureEvidence` now asks for the failing count line of each project.

## Findings

- `sonar_open_issues`: 0, quality gate OK, coverage of new code 95.7 % at the last read before the merge.
- CodeRabbit (required) reviewed the code up to `1c943d33f`. Everything after it is merges of `main`; its status names `7a6cc1cf2` as reviewed with no files to review, and the later merges were not sent to it. Own count of findings in review bodies: 10, all answered. `review-gate` reported 0 of them.
- CodeRabbit agrees with four accepted limits but does not mark them as addressed; their threads are resolved.
- Sourcery (optional) gave no review: its allowance was used up.
- GitHub's checks failed on every pull request on 2026-12-25 through the git-core SNAPSHOT build 79 (cuioss/git-document-repository#234). #1241 fixed it on `main`.
- The merged head `6ea517fa8` has no full local build, by the operator's word (Questions asked, 3). At that head the GitHub checks were green (Java 25 and 27, integration tests, Sonar).
- The last full local run was `verify -Ppre-commit,coverage --fail-at-end` at `259fb9fc4` (`default/maven-2026-12-26-124208.log`): every module ran, nothing was rewritten, and five tests failed: the four known macOS ones and `JobConfinementComposerTest.aCyclicLinkEndsTheResolution` (Residue). Both integration-test builds were green there (`pm-core/maven-2026-12-26-131918.log`, `pm-runtime/maven-2026-12-26-132244.log`). Afterwards only `main` was merged (#1264, #1272).
- Coverage: met in every module that reached the check. `pm-runtime` did not reach it at `259fb9fc4`; it passed at `1c943d33f` (`default/maven-2026-12-25-205037.log`) with the same code of this plan. `pm-workflow` and `pm-provider-git` cannot reach it on macOS; the GitHub checks are the evidence.

## Decisions taken without asking

- The pull request was opened before the local gate was green, so that the checks ran beside it. It was enqueued on the GitHub checks, by the operator's word (Questions asked, 3).
- The marker of a second npm tool is decided in the parser, through the new enum `NpmTool` that `BuildLogParsers` dispatches with.
- Coverage and integration tests ran in a second detached worktree at the same commit. It is removed.
- Executor 0.1.2304 against lane 0.1.2312, a distance of 8. Build server `disabled`, routing `auto`.
- The full builds of about ten sessions on this machine were put in order by message.
- The gate and the coverage build ran as one command, `verify -Ppre-commit,coverage --fail-at-end`: the coverage profile only adds JaCoCo.
- The two integration-test builds ran beside other builds of this plan, in the second worktree.

## Questions asked

1. 2(g) for ESLint and TypeScript. Answer: "Member only, pin the limit".
2. The git-core SNAPSHOT that stopped every pull request. Answer: "It is fixed on main. Re-check".
3. How to merge after a fifth test failed on macOS three times and `main` had moved again. Answer, 2026-12-26: "Merge on GitHub checks": no further full local build, also if `main` moves again.

## Residue

For a follow-up plan:

- The examined population of ESLint and TypeScript, without which 2(g) stays open.
- Discovery facts recorded before this change are reused until a descriptor, the template or the environment changes. The key is part of a stored form. CodeRabbit raised it twice.
- Two Jest runs in one log that fail different tests of one file leave the member `false`, as does a failing test whose text repeats Jest's own words.
- Line 80 of `03-parsers-and-gates.adoc`, on the capture of changed lines, is owed elsewhere and was not touched.
- The Jest `FAIL` header keeps the time of the suite in the file name; Gradle's parser does not receive the cut; coloured `tsc` output can miss the raw marker; the older test helper `inputBuilder` still names a Lombok builder.

Limits that can leave a failure unseen:

- a tool the parsers have no form for;
- a compile error Maven prints without a file (`-Werror`), which reads alike in every module;
- a parallel Maven build whose logging configuration hides the line about its threads;
- two goals of one project and one plugin, because the log names no report set;
- a mypy or ruff run killed between an error another run stated too and its summary;
- a pytest run killed without a word right after captured output that itself ends like a run.

Limits on the safe side: a captured pytest banner counts as a session, a run that states only skips proves nothing, ruff is read in its `concise` format only, and the recorded ESLint log stays `false` for its row `15:1`.

The forms of pylint, pyright and Prettier come from their documentation and were not produced by a run.

A test on `main` that fails on macOS only, for a follow-up: `JobConfinementComposerTest.aCyclicLinkEndsTheResolution` (#1262) builds the target of a symbolic link from 60 copies of `"loop-" + words().next()`. From 12 letters on the target is longer than the 1,024 characters macOS allows. The words have 1 to 16 letters, so about 3 of 10 local runs fail. `shortWords()` (2 to 10 letters) would do. Seen in three runs, the limit checked with links of 11, 12 and 15 letters. The tests of the same class that read paths below `/home` go through the macOS automounter and can take many minutes when it is slow.

Tests with a wall-clock limit that failed on the loaded machine and pass alone: the two flood tests of `DiagnosticCollectorRedactionTest` (120 s) and four of `AsciidocFormatterTest` (2 s). `SpeechProviderClientTest.stalledBodyTimesOut` (300 ms) failed once on GitHub under Java 27 and passed on the one rerun.

What the runbook got wrong or misses:

- The list of tests that fail on macOS is closed at four. A new one on `main` leaves no way to a green gate, whatever the plan does.
- `--timeout 3600` for the full gate is too low beside other sessions: the first gate was lost after 60 minutes. Later ones took 35 to 52.
- Gate 6 repeats all builds for every move of `main` outside the ledger, also for documents and workflow files. `main` moved about once an hour and a round takes as long: the pull request was ready on 2026-12-25 at 21:52 and full local rounds followed until 2026-12-26, 14:49, one of them lost to the load, without catching up with `main`. The operator ended it.
- The gate and the coverage build can be one command; that saves 35 to 60 minutes a round.
- An agreed build order needs a rule for a session that stops answering: the machine stood idle from about 03:50 to 10:50 because the next session was interrupted. A background command that watches the processes is better than waiting for a message.
- Each round of CodeRabbit costs about an hour of its limit, and each fix a new gate. Three gates were stopped for a new head.
- A trigger sent two seconds before the limit ended was refused; read the time the refusal names.
