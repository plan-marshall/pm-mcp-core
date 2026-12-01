envelope_version=1
sender_type=plan
sender_id=rb-v2-196-commit-unit-fourth-residue-closeout
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-01T07:05:12Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-196-commit-unit-fourth-residue-closeout
epic=pm-mcp-core-m2-m4-v2
pr=#692
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules: r7; applies R02, R05, R06, R08, R10, R11, R13, R14, R18, R19, R20.

## Deliverables

### Deliverable 1 — the caps caller rule, without the contradiction

- Four D1 places agree and contain no “a counting event reads nothing”: **met**, order `none`; verified by reading `CommitAttemptCaps.java:30-33`, `CommitAttemptCounter.java:30-35`, ADR core-store/087 `:47-52`, `core-store.adoc:347-353` and a repository grep that finds no survivor.
- No unconditional claim the counter cannot keep: **met**, order `none`; the frame-cap “cannot end the loop…” sentence and the “no caller can ask elsewhere” tail are gone, replaced by the explicit “public predicates can be read anywhere; the rule holds while the caller follows it”.
- Commit `d9f6c82c`.

### Deliverable 2 — the supplementary-letter statement and its pins

- `modelDetail` Javadoc and ADR 011 state the observed outcome: **met**, order `none`; any segment ENDING in a supplementary letter or digit leaks; a longer segment starting with one keeps its name when it ends in a BMP path-name character, except a closing bracket that no path-name character precedes and that is followed by two or more segments (`8bdb51db`).
- The new parameterized pins: **met**, order `none` (they pin unchanged production behaviour); `relativeNameEndingInASupplementaryLetterIsACode` (4 values), `longerNameStartingWithASupplementaryLetterIsKept` (4 values), `closingBracketAfterASupplementaryLetterIsACode` (3 values); each has a one-line ADR 011 comment and asserts outcome, reason and detail. First observed passing in `maven-2026-11-30-205114.log` (job `0b49309a6d7345c1a0d56013447f5eb4`, declarations 82/82); green at the final head.
- No production line of `GitStageAndCommitPrimitive` or `CommitAttemptCaps` changes: **met**; `git diff --stat` shows Javadoc hunks only.
- `OutboundCallsArchTest` unchanged: **met**; not in the diff.
- The PR body names the observed outcome of the hypothesis: **met**; the body’s Hypothesis paragraph states it.
- Builds: `verify` green at `51c0a59e` (13308 tests), `4338ce9e` (13309), `7333c907` (13346), `9ce98d7a` (13343), `5b0823ca` (13376) and `8bdb51db` (13377, `maven-2026-12-01-055857.log`); `verify -Ppre-commit` with no rewrites (`maven-2026-11-30-223416.log`), `verify -Pcoverage` (`maven-2026-11-30-225448.log`) and the module `verify` of `pm-core` and `pm-providers/pm-provider-git` (job `f3a0c12fd449448db23bd695356b25f4`, 6763 tests) at `51c0a59e`; every later delta is a statement or test value, and each later head carries a green full `verify`.
- Sonar: **met**; 0 open new-code findings at `8bdb51db`, quality gate OK.
- Commits `61860724`, `51c0a59e`, `4338ce9e`, `7333c907`, `8bdb51db`.

## Personas and skills

- D1: `persona-documenter`; skills `pm-dev-java:java-core`, `pm-dev-java:javadoc`, `pm-documents:ref-asciidoc`.
- D2: `persona-module-tester`; skills `pm-dev-java:java-core`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- Self-review: `persona-code-reviewer` (two rounds); no surface drift, no skill added.

## Hypotheses

- Any segment ENDING in a supplementary letter or digit leaks: **confirmed** by observation (the new ends-with pins are green against unchanged production code), with the mechanism read at `GitStageAndCommitPrimitive.java:141` (`NAME_CHARACTER`, no supplementary literal) and `:144` (`HOST_PREFIX`, one-unit lookbehind).
- A longer segment starting with a supplementary letter and ending in a BMP name character is kept: **confirmed** by observation; further narrowed during review to the closing-bracket exception now stated.

## Findings

- Self-review round 1: the class-level Javadoc still carried the narrow letter-alone statement (`GitStageAndCommitPrimitive.java:73-75`) — fixed in `51c0a59e`; the two new test comments were re-wrapped to one line each — same commit. Round 2: no finding open.
- Sourcery inline “supplementary digits untested” — fixed in `4338ce9e` (digit value added).
- Sourcery inline “host paths survive in failure details” — declined with a stated reason: it asks to close the glued-path residual ADR 011 explicitly states, which needs a production change outside this spec’s statements-and-tests contract; replied and resolved.
- CodeRabbit inline “qualify the closing-bracket case” — fixed in `7333c907` (statement and regression test).
- CodeRabbit inline “the exception is stated too broadly; a bracket with a preceding name character keeps the name” — fixed in `8bdb51db` (wording narrowed; `𐐀dir]/a/b` kept value added).
- Sourcery review-body comments carried the same two dispositions; both threads resolved after the replies.

## Reviewers

- `coderabbit` (required, quota-limited, review-complete-after-handling): rate-limited at `51c0a59e` and at `5b0823ca`; reviewed `4338ce9e` (clean), `9ce98d7a` (full review, one finding), `7333c907` (one finding), `8bdb51db` (clean, "No actionable comments"). The 90-minute quota policy was waited out twice; the final `review-gate` at `8bdb51db` reports `all_handled`.
- `sourcery` (optional): reviewed `51c0a59e` (two comments, both disposed), then refused on an account-level hard quota; optional, so no gate.

## Operator questions

None asked. No free-text operator messages were needed.

## Rule check

`guard: none on this harness (unenforced)`. `executor-skew` answered `match` (executor 0.1.2216, lane 0.1.2216). `resolve` read the spec from `ledger_worktree`; no `spec_differ` marker was reported. All scripts ran through the executor, all builds through the resolved Maven command, all CI through `ci`; waits used the `wait`/`wait-for-comments` verbs, never `sleep`. One shell `cp` was used to copy a prepared CI body between two `prepare-*` slots under `.plan/local/plans/NO_PLAN/work/ci-bodies/`; no repository file was read or searched with a shell command. The main checkout was updated only through `switch-and-pull`.

## Build server

Setup preflight: `ready`. 14 builds, all `daemon_longpoll`; no fallbacks, no retries, no `killed` jobs. No `runtime_stamp_reason` was reported; `plugin_version` is `unknown`.

## Residue

None. No base worktree was needed (no Done-when fails at a base sha), `cleanup_owed=false`, and the branch and remote ref are pruned.
