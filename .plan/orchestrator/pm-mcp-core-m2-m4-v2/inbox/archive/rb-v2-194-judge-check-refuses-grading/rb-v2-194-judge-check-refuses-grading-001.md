envelope_version=1
sender_type=plan
sender_id=rb-v2-194-judge-check-refuses-grading
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-29T05:35:02Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-194-judge-check-refuses-grading
epic=pm-mcp-core-m2-m4-v2
pr=#658
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2184
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```
guard: none on this harness (unenforced)

# Landing — PLAN-V2-194 (a failed or verdict-less judge check refuses the grading with `judge_unfit`)

Standing rules: r7 (2026-11-10), read in full at the session start; rule ids as the spec names them: R02, R05, R06, R08,
R10, R11, R13, R14, R18, R19, R20. Spec copy read: `spec_source: ledger_worktree`, `spec_differ` not reported.
Executor skew: `match` (executor 0.1.2183, lane 0.1.2183). Merge commit: `b46b9ed52390418a9c3eeb9c2a5405de0334cab9`.
The operator's decision of 2026-11-28 (a verdict-less check refuses; the caller runs it; no inline rerun) was
implemented as given and changed Deliverable 2's design after the first green build.

## 1. Deliverables

**D1 — the record: `failed` can no longer be written** — met.
- `judge_check` enum `["passed"]` in the schema, description states the refusal; `JudgeCheckResult.FAILED` removed.
- `QualificationRecordCodecTest.failedJudgeCheckIsRefused` replaces the failed-check round trip: a stored
  `"judge_check":"failed"` is refused whole, naming the member and the codec's `undeclared value 'failed'`.
- Order `test-first`: written in `9452e0c4`, run on the unfixed code, failed with "Expected StoreRefusal to be thrown,
  but nothing was thrown" (log `c241f3802e274409bc13349e7cb09273.log`); schema+enum in one commit `ed7bdc62`.
- The two parity tests move with both sides; `QualificationSchemaParityTest` (which carries the enum assertion, not the
  spec-named `QualificationRecordSchemaParityTest`) passes unchanged.

**D2 — the refusal** — met.
- `GradingOutcome.Refused.JUDGE_UNFIT`; `RoleGrader.judgeCheck` refuses a current check record that does not pass
  (failed or verdict-less) and measures only an absent or stale record; `JudgeCheck.Record.hasVerdict()`/`current()`
  carry the distinction and the binding once.
- Done-when 1 (failed check refuses `judge_unfit`, no record): `RoleGraderTest.judgeUnfit` — order `mutation-after`;
  failing run at `057c66f9` with the refusal reverted (log `bca602c8105f4166a3b78b3d0b32a162.log`).
- Done-when 2 (a check without a verdict refuses until the check is run again): `judgeCheckWithoutVerdict` and
  `judgeCheckLiftedByANewCheck` — order `test-first`; written in `7d5914f2` and run against the unchanged code, where
  the inline rerun graded and both failed (log `b143707caaf1437e89377b22792e3216.log`).
- Done-when 3 (a stored `judge_check: failed` is refused and named): as D1's control, order `test-first`.
- Done-when 4 (no `judge/` topic proceeds; a passed check records `passed`): `judgeCheckAbsent`,
  `judgeCheckAbsentDespiteAStoredPass`, `judgeCheckReused` — order `none`, a matched control; green at the head.
- The `-D` bases: the spec's "fails at `e451ed04`" clause is proved by a `test-first` run at the branch head against
  the unfixed code, NOT at `e451ed04` itself — see the base-tree blocker under Rule check.

**D3 — documentation** — met.
`core-role.adoc`, `workflow-model.adoc` (whose step list now matches the code: topics, check, offering), the new ADR
`core-role/008` (R11 re-checked against `origin/main` before the merge: 008 was free), the `Traceability` row, and the
watch item's `Guard` (R05; its implemented `Remaining` clause dropped).

Per-head test runs (`module-tests`, i.e. `package`): `cb588871` (13072 tests), `a0dc72bd` (13072), `940c6401`,
`2f0639ef`, `a0fd00e6`, `1ecde389`, `859f8b09` (merge head) — all green; one re-run at `859f8b09` after
`DiagnosticCollectorRedactionTest` (a 120 s flood test, untouched code) timed out under load.

## 2. Personas and skills

- D1: `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java-cui:cui-testing`.
- D2: `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`,
  `pm-dev-java-cui:cui-testing`.
- D3: `persona-documenter`; skills `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`.
- Self-review rounds: `persona-code-reviewer`. Skills added for surface drift: none (the touched `PlantedCnItemTest`,
  `GraderFixtures` and `JudgeCheck` belong to D2's declared kind).

## 3. Hypotheses

- OBSERVED claims of the spec (wiring, the four refusal codes, the target specification text, the codec test): all
  corroborated by reading at the branch head (line numbers as cited).
- HYPOTHESIS "the runtime adapters pass a `Refused` reason through unchanged": confirmed —
  `QualificationService.grade` delegates at `:87-89`; `WorkerGradingHarness` has no `GradingOutcome`/`Refused` reference.
- HYPOTHESIS "no-verdict means the denial is lifted by a later run of the check, not by an inline rerun": confirmed by
  the operator's decision of 2026-11-28, and implemented that way.
- Unverifiable claim (the ADR's future-tense statement): the ADR was written; the no-verdict choice is in it.

## 4. Findings

Self-review round 1 (11): D1 stored-failure branch untested, D2 refusal detail unasserted, D3 `JudgeChecks` Javadoc,
D4 `RoleGrader` class Javadoc, D5 ADR "before any record", D6 watch guard, D7 workflow-model order, D9 Traceability
placement — fixed in `940c6401`; D8 (duplicate currency predicate), D10 (formatter rewrites), D11 (ADR style) rejected
with reasons.
Self-review round 2 (8): F1 the Traceability link was duplicated (D9 not actually fixed), F2 stale-record rerun
untested, F3 predicate duplication, F4 ADR over-claim, F5 guide inventory, F6 reflow, F7 count wording — fixed in
`8aa360ed`; F8 informational.
Self-review round 3 (4): the ADR/guides' "writes nothing" over-claim (a refused grading does write the check record),
the codec assertion that could pass on the file name, the workflow-model step order, the over-specific detail —
fixed in `9e1e48e7`. **No fourth round was run** (round limit), so no round reported "nothing open":
`self-review: budget-exhausted`, though every finding listed above is fixed and no finding is open.
Sonar findings at the PR (3, all on `RoleGrader`: `S6878` ×2 record patterns, `S6213` the restricted identifier
`record`): fixed in `a0fd00e6`; re-read 0 at `1ecde389` and at the merge head.
CodeRabbit finding (1, minor, `workflow-model.adoc:106`): the judge-topic condition now opens the bullet — fixed in
`1ecde389`, thread replied to and resolved; `review-gate` `all_handled`.

## 5. Reviewers

- `coderabbit` (required): refused on quota at 2026-11-29T01:13:12Z / 01:13:26Z (no review); at 02:57:20Z it posted a
  formal review and a marker-bearing summary covering `a0fd00e6` (`final_review_risk_coverage`:
  `sourceCommitId`=`coveredCommitId`=`a0fd00e6…`, `kind=reviewed`), Merge Risk Low. Its one finding was fixed and the
  thread resolved. The resolve flag marks it `review_complete_after_handling`, so the later heads (`1ecde389`,
  `859f8b09`) raised no obligation and no re-trigger was posted; the merge gate's review read on `859f8b09` is clean.
- `sourcery` (optional): refused — its own budget of 250,000 diff characters for 7 days is spent; next request
  2026-11-30T16:28Z. Optional, so it does not gate.

## 6. Operator questions

None asked with the question tool. One free-text operator message: the decision of 2026-11-28 that a check without a
verdict refuses the grading and is not rerun by the grading; it was implemented as given (with the reason reused from
the specification and the gap recorded).

## 7. Rule check

- `guard: none on this harness (unenforced)` — no pre-tool-use guard exists here, so nothing was enforced and the
  guard log carries no line for this run. The run's own shell operations were all build, git, executor and CI calls;
  no shell file listing, reading, grepping or temp redirect was issued (file tools were used throughout).
- **Base-sha evidence unavailable.** `worktree-create --detach --base e451ed04` answered `executor_in_worktree:
  absent` ("generation exited 0 but wrote nothing new …; copy-from-main is disabled for this caller"); the reuse
  answered the same. An absent slot is not evidence, so the tree was removed clean and the fail-at-base clauses are
  proved by `test-first` at the branch head and by `mutation-after` instead. This is the one criterion not met as
  written ("fails at `e451ed04`"); the behaviour claimed is proved.
- **Deviation, reported:** once I started editing the worktree while an earlier `verify -Ppre-commit` job was still
  running (after abandoning its wait). That job's result was discarded rather than used, and the tree was rebuilt and
  re-tested from a clean state afterwards. No other build overlapped an edit.
- Sub-agents: three self-review dispatches (rounds 1-3), each read-only, each report-only; one of them was followed up
  with a second and third round on the same session.
- Spec read: `ledger_worktree`, no `spec_differ`. Executor skew: `match`, recorded above. No rule was bent, and no
  guard refusal occurred.

## 8. Build server

Setup preflight: `ready`. Every build of the run was submitted with the default routing and resolved `routed` /
`mechanism=daemon_longpoll` (30 builds in all, none degraded, none `in_process_fallback`, no launch-fault retry). The
machine was saturated by concurrent sessions: queue waits of 10-30 minutes were common, one pre-commit job expired at
the 1168 s supervisory bound while queued (`timeout_source: explicit`, `timeout_used_seconds: 1168`) and was re-run
with the bound raised to 2400 s — no re-submission of the same bound. No job was `killed`. `runtime_stamp_reason` was
not reported; `plugin_version` is `unknown` (the runtime seam returns none on this harness).

## 9. Residue

- **Specification gap (recorded, not invented around).** § Judge Instrument Check says a verdict-less check "refuses it
  until the check is run again" and names neither who runs it nor a distinct reason code. The grading now refuses and
  reuses `judge_unfit`; nothing in this repository runs the check for an unchanged judge configuration, so the escape
  today is a changed judge configuration or corpus revision (which makes the stored record stale). ADR `core-role/008`
  states this.
- **`pm-api` (other repository)** may mirror the `judge_check` values or enumerate the refusal reasons; nothing in this
  repository enumerates them outside `GradingOutcome`.
- **Environment:** `pm-runtime`'s `LspClientTest` (2 s LSP init) and `pm-core`'s `DiagnosticCollectorRedactionTest`
  (120 s flood) time out intermittently under the load of concurrent build sessions in this checkout; both are
  untouched by this plan and green on other heads and in CI.
