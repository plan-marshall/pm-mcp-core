envelope_version=1
sender_type=plan
sender_id=rb-ar-35-a-gate-is-judged-by-the-command-that-ran
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-29T16:04:39Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-35-a-gate-is-judged-by-the-command-that-ran
epic=pm-mcp-core-architecture
pr=#1333
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

# PLAN-AR-35: a gate is judged by the command that ran

Merged as `4b2c0ac2b` (#1333) on 2026-12-29. Executor 0.1.2350, lane 0.1.2358: a distance of 8 in the last number, so the run went on.

## Standing rules

Read completely: revision s6 (2026-12-22). Applied: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.

## Deliverables

All four are met as written, in one pull request, #1333.

1. **Scope and build system.** `ChangeLedgerRowStep.populationProblem` lets the scope decide only for the build system of the budget key, read in one place, `BuildOutputParser.buildSystem`. The three cases of (c) failed at the base. `passingGateScopedToAnotherModuleIsNotFresh` (d) is a pin: it passed at the base.
2. **A chain that stopped.** New class `NpmCommandChain`, asked by `NpmTool.readsTheWholeRun`. The cases of (c) failed at the base; the controls are pins.
3. **Jest console output and warnings.** `JestOutputParser` files none of the three blocks; the titles stand once, in `JestFailureEvidence`. The passing log is recorded with Jest 30.5.2.
4. **Documents.** (a) to (h) are done. The plan has its own entry in `doc/Traceability.adoc`.

A second pull request, **#1331** (`e2f091888`), repaired `main` first: the documentation change #1328 had added the build verb `prepare` to the specification and not to the code. The user chose "Add the verb to the code" and approved the merge.

## Hypotheses

- npm 12 prints the command line in a readable form: **confirmed** by a run. npm 12.2.3 prints `npm notice run eslint . && tsc --noEmit`; npm 8.19.4, 9.9.4, 10.2.0, 10.9.11 and 11.21.3 print `> eslint . && tsc --noEmit`.
- Jest prints `● Console` below the header of a passing suite in a run of several suites: **confirmed** by a run with Jest 30.5.2.

Every OBSERVED claim held when read again at `271e64539`.

## Findings

- CodeRabbit reviewed #1333 five times: 7 threads and 1 finding in a review body. One thread (`&&` in quotes) was declined and withdrawn by the reviewer; everything else is fixed. The last two reviews had no finding. The figures of `review-gate` agree with my own count once the body finding has its disposition (`675b6c807`).
- Three readings by fresh agents found further holes in the chain rule before the reviewer did.
- `sonar_open_issues`: 0 at the merged head `35581b18b`; quality gate OK, coverage of new code 99.5 %. Four issues of an earlier head were fixed in `c53caf866`.
- Builds at `35581b18b`: `verify -Ppre-commit,coverage` with 32165 tests, no failure, nothing rewritten; integration tests of `pm-core` (21) and `pm-runtime` (42, 2 skipped) green.
- `main` broke a second time during the run, by #1335, again documentation only (`TimeGroupSpecificationTest`). The session of PLAN-CL-118 repaired it with #1337.

## Decisions taken without asking

- The chain rule is stricter than the minimum of 2(a), always in the direction "a failure is the plan's":
  - every command line of the log counts, those of nested scripts and of other workspaces included;
  - the last link has to run the tool, not only name it. In front of it may stand variables, `npx`, `node`, `cross-env` and a closed list of the options of each;
  - no evidence where a further line stands beside the chain, where any command line joins commands with `;`, `|`, `||` or `&`, or where any command but the last link writes into a file or a variable;
  - a `&&` in quotes counts as a chain, because `sh -c "jest && tsc"` does chain.
  - The cost: some harmless scripts lose a true `baseline_red` row, for example `yarn jest`, `react-scripts test` and `npx -- jest`.
- A failing test that is itself named `Console` stays filed. Where the first line of its message is the call alone (`console.log`), the block reads as console output; the log then gives no evidence, so nothing is excused by it.
- ADR `core-build/019` names one exception: a command of another build system whose scope names another module was refused by its scope before and is now read by its log. A label that happens to match can then stamp the row.
- Commits no reviewer saw: only the merge of `main` `35581b18b`, whose one conflict was the wording of `03-parsers-and-gates.adoc`. It passed every gate. The merge queue put #1334 in front; the two share no code file, and the queue built the combined state.

## Questions asked

- How to repair the broken `main` after #1328: "Add the verb to the code".
- Whether to merge #1331: "yes".

## Residue

- **Specification and code differ since #1339.** Job Runtime 03 lists as gates that claim tests `module-tests`, `verify`, `coverage`, `integration-tests` and `e2e`. `BuildLogParsers.TEST_VERBS` holds `test`, `module-tests`, `verify`, `coverage` and `integration-tests`. So an `e2e` gate is judged as one without tests. Not built here, because it is outside the spec.
- `JestOutputParser.PendingFailState` counts `● Console` as an executed test: a suite that logs and then fails to run counts as examined.
- With `AI_AGENT` set, Jest 30.5.2 uses its agent reporter and prints no `PASS` header, so the population of such a run is unknown.
- `● Multiple configurations found:` of Jest is still filed as a failure, and so is the older console form of Jest up to version 24.
- What the chain rule does not see (named in the guide or the ADR): `npm --silent`, npm 12 with a log level below `notice`, `pretest` and `run-s`, `yarn`, `concurrently`, `node --run`, and a tool under another name in an earlier link. npm 12 prints an identical command line only once.
- Sourcery (optional) reviewed nothing: its monthly line limit was used up.
- Missing in the runbook: a documentation-only pull request skips the tests that read the specification; this broke `main` twice in this run. The hourly CodeRabbit limit was shared by three sessions, which cost several hours of waiting.
