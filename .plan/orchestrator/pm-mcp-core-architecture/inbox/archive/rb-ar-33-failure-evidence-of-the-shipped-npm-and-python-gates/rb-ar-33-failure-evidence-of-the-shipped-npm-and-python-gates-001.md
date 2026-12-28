envelope_version=1
sender_type=plan
sender_id=rb-ar-33-failure-evidence-of-the-shipped-npm-and-python-gates
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-28T18:08:49Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-33-failure-evidence-of-the-shipped-npm-and-python-gates
epic=pm-mcp-core-architecture
pr=#1308
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=9
review_body_findings_handled=9
sonar_open_new_issues=0
```

## Standing rules

Revision s6, 2026-12-22: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24. No dependency, plugin, `pom.xml`, schema or log record changed; no new hand-written test double. Over the 400-line budget of `junit-core`, both before this plan too: `ChangeLedgerRowStepTest` (3032 lines), `BuildOutputParserTest` (947).

## Deliverables

One pull request, #1308, merge commit `9b1dc6f8f8733b938250aac8f84c94192b2782c6`, 39 files. The body of the pull request proves each "Done when". Tests first: 42 of 1537 tests failed on the unchanged main code (`pm-core` 22, `pm-runtime` 20).

1. A run that broke off gives no evidence: done.
2. A red of the shipped npm module test keeps its evidence: done. New class `NpmScriptFailure`.
3. The shipped Python quality gate prints what the parser reads: done.
4. The documents say what the evidence covers: done.
5. The scope of the command decides the population of a gate without tests: done.
6. A clean ruff or mypy run is a success: done, with 6(c) stricter than written (see Decisions).
7. Small open points: done. The premise of 7(e) is not confirmed (see Hypotheses).

Files changed outside the Expected Surface: `NpmScriptFailure.java` (new), `CutLogFileTest.java` (new), `NpmErrorParser.java`, `GradleFailureEvidenceTest.java`, the ported fixture `pyproject-mypy-clean.txt`, ADR `core-build/011`.

## Hypotheses

- npm 10, 11 and 12 print the block of a failed workspace script under the npm prefix: confirmed by recorded runs of 10.9.11, 11.21.3 and 12.2.3. npm 8.19.4, 9.9.4 and 10.2.0 print an older form, which is read too.
- ruff prints another format than `concise` by default, and the option keeps the count line: confirmed with ruff 0.17.8.
- The passing lines of ruff and mypy, and ruff's warning without Python files: confirmed with ruff 0.17.8 and mypy 2.5.0.
- 7(e), that `ci:checks` is no wait key: NOT confirmed. Timeouts & Budgets § Job Budgets names `ci:checks` as its example of `<kind>:<operation>`, and `JobRecord.BUDGET_KEY_PATTERN` accepts it. The Javadoc of `SeededWaitBudget` keeps the key and says which one it is.

## Findings

- `sonar_open_issues`: 0 at the merged head 28cf9e99b, quality gate OK, coverage of new code 94.6 %, duplication 1.3 %. None dismissed.
- CodeRabbit (required) reviewed 98b713f7e, be898a600, 4388d175d, 914d171bc, d20589e0d, 1f969f76b and the final head 28cf9e99b, the last without a finding. No commit went unreviewed. Inline: 10, of which 9 fixed and 1 declined. In review bodies, own count 9, the same as the gate: 5 fixed, 4 kept (the stopped xdist run, which 1(b) asks for; the scope of an unscoped command, 5(a) and 5(d); two proposals to generate or reference a list a document states).
- One body finding of the first review (a sentence of `doc/Traceability.adoc` that deliverable 5 had made false) was overlooked until the review gate listed it; fixed in 28cf9e99b.
- Sourcery (optional) gave no review: its monthly allowance is used up.
- Two reviews by fresh agents: the diff against every "Done when", and the marker rules after the third round of CodeRabbit.
- Local builds at the final head: `verify -Ppre-commit,coverage --fail-at-end` ran every module and rewrote nothing; `pm-core` 12480 and `pm-runtime` 8413 tests green. Failing on macOS only: the four tests `land-spec` lists, and `CreateScopeMovedDocumentsTest.completes` and `.stoppedAndReconciled` (`pm-workflow`; "The untracked original should be deleted", temporary directory behind the link `/var`). All six pass in the checks of the pull request. Integration tests: `pm-core` 21, `pm-runtime` 56, green.
- The integration-tests check failed once at be898a600 on an HTTP 429 of Maven Central and passed on its one rerun.
- Runs on `main`: the queue merged #1308 and #1323 (PLAN-KIT-15) together, so they ran at 92e3b0558, which holds both. Maven Build (Java 25 and 27, `SNAPSHOT` deployed), Integration Tests and Scorecard are green.

## Decisions taken without asking

- 6(c) is stricter than written. The spec lists three things that take the marker of a clean check away. Three reviews each found a further line, and a local review a dozen more, because the words with which a log says that a tool failed or never started are an open set. The line of ruff or mypy is now a marker only in a log that holds such lines and nothing else, that was read whole, and in which no line was shortened at the line bound. Price: a command of the project's own that chains tools, or a ruff that warns about its settings, stays `indeterminate` at exit 0, as before.
- Pytest's passing summary stays the marker it was at the base, under every verb (6(b), "as before").
- The rule of deliverable 5 holds for every gate that is not a test gate, so also for `compile` and `install`. Scope and modules are compared by path as they stand; a path with a leading or trailing blank is not decided by the command.
- A `Test Suites:` line whose failed, skipped and passed suites do not add up to its total, or in another form, gives no evidence.
- The row of the `GateInputs` adapter keeps the sentence of 5(f) and adds that every other module of the footprint is handed over with its own family; it also names which parsers take the cut.
- Merges of `main` into the branch, all without a conflict: 85f4eab1b, e7774d16d, 8e6ef3ce8, edfb3e734, 18404bcd3, cc11e22e4. The final head was built and tested locally as a whole.

## Questions asked

- One, on 2026-12-28: CodeRabbit's hourly limit is shared with other open pull requests; wait for its review of the final head, or merge without it? Answer of the operator: keep waiting.

## Residue

- FALSE STATEMENT ON MAIN, mine: `core-build.adoc:1219` says that the form `npm notice run <package>@<version> <script>` is one a review reported for npm 12 and no run here has shown. The Javadoc at `NpmScriptFailure.java:85` and the comment at `JestFailureEvidenceTest.java:219` call it reported by a review, which is true but no longer the best evidence. The run of npm 12.2.3 recorded for this plan on 2026-12-27 prints it, and so does the source of that version. The code is right; the wording needs a correction. The thread and the body of #1308 are corrected.
- Pytest's passing summary is a marker also beside a tool that never started, in a command that chains tools (`===== 1 passed =====`, then `No module named mypy`). Older than this plan. The list in `PythonFailureEvidence` cannot be reused for it: it matches lines of passing runs, for example pip's `ERROR:` note of its resolver.
- One script that runs Jest and then a tool without a known form leaves a single npm block; the evidence is kept (named in the guide).
- `CreateScopeMovedDocumentsTest` (two tests) fails on macOS and is not on the list of `land-spec`. Its repair is the operator's decision.
- `DiagnosticCollectorRedactionTest` passed its bound of 120 s twice on the loaded machine (`hostileUrlFloodThroughTheDiagnosticConstructor`, `hostileUrlFloodThroughTheStoredSeam`) and was green in every full build and in CI. Not touched by this plan.
- What the runbook missed: a deny-list as an answer to a review finding was extended three times before the rule was turned round; local gate builds were started before the review and the Sonar read of the same head, and six were stopped for it; a review body read through a script that shortened it hid a finding; the Sonar read answers `head_revision_unavailable` when the branch was pushed from another worktree and the local branch lags.
