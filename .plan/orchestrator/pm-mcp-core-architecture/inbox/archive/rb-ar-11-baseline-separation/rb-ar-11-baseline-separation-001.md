envelope_version=1
sender_type=plan
sender_id=rb-ar-11-baseline-separation
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-17T05:52:32Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-11-baseline-separation
epic=pm-mcp-core-architecture
pr=#1026
merge_state=open
cleanup_owed=false
deliverables_total=8
deliverables_done=0
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:open,merge:blocked
unresolved_review_threads=20
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

guard: none on this harness (unenforced)

# Runbook landing report — PLAN-AR-11 baseline separation

## 1. Deliverables

All eight deliverables were implemented and committed (D1–D8, plus self-review fixes and documentation commits). The
build at HEAD `aae833abd` passed `verify` (18,990 tests) and `verify -Ppre-commit` (18,990 tests).

Base-sha evidence required by the Done-when clauses ("fails at 820d9a5c / head of main with a failing run id") was
**not captured**: no base worktree runs exist and no failing run artifacts were produced. Those clauses are reported
**not met as written / not evidenced** with `order: none`, so `deliverables_done` is 0. The full per-Done-when evidence
table, order and test names are in the PR body (#1026) Test evidence section.

Per-head test runs: `verify` green at `aae833abd` (18,990 tests), `verify -Ppre-commit` green at `aae833abd`
(18,990 tests); earlier targeted runs of all changed test classes green during development.

Self-review: round 1 found substantive code issues (module scope omitted from stamped rows, REMOVE path leak, relative
diagnostic path flag, stale docs); fixed in commit `4afecd559`. Round 2 confirmed those fixes and left open minor/doc
items (historical ADR links to the deleted package file, a test for the baseline-debt-only branch, optional Javadoc
drift); some were fixed in `aae833abd`. Open items remain, reported as **self-review: budget-exhausted**.

## 2. Personas and skills

Applied `persona-implementer` (production code), `persona-module-tester`/`persona-code-reviewer` standards review; read
per spec R20: java-core, java-null-safety, java-lombok, javadoc, junit-core, cui-testing, ref-asciidoc.
Domain skills: per deliverable as declared in the spec.
Surface drift: `FreshnessVerdict`, `JobRecordStore`, `ChangeLedgerRowStepTest` resources,
`generated-builder-refusal-exceptions.txt`, `ConfigFileKindPinTest`, `ChangeLedgerRecordBuilderContractTest`,
`JacocoReportParserTest`, `RecordingLockManager` public for cross-package test, `workflow-dsl/06-reusable-sub-workflows.adoc`,
20 unrelated pre-commit rewrites (chore commit), and deletion of `doc/plans/build-parsers-and-gate-honesty.adoc` for the
package close.

## 3. Hypotheses

- Baseline worktree real-repository lifecycle test cannot live in `pm-core` (no JGit): confirmed — solution uses a port
  double (`BaselineWorktrees.Port`, EasyMock) and states the real test owed to PLAN-PV-01/assembly (`BaselineWorktrees.java`,
  `BaselineWorktreePlanTest`).
- Existing `FreshnessGate`/`BaseResultSource` absent at `820d9a5c`: confirmed by spec claims and code history; base run
  not evidenced.

## 4. Findings

- Self-review round 1: 9 findings, 5 fixed in `4afecd559` (module scope stamped, REMOVE path uses existing tree,
  relative DiagnosticPaths, plan-caused/baseline-debt report identities, stale Javadoc/docs), 4 left open (baseline-debt
  only branch lacking test/decision, residual report-only recording, dead historical package links, schema cannot
  express same-path-different-digest rule).
- Round 2: remaining docs drift mostly fixed in `aae833abd`; dead links in historical ADRs (001–006,014–016,018,117 and
  runtime-job 015/016) remain open because the package file was deleted for closure.
- PR #1026 CodeRabbit review: 20 inline threads opened, all **unresolved and unhandled** (several majors: baseline-debt-only
  red has no freshness row; module scope not preserved in baseline-red rows and duplicate suppression; failed clean
  baseline build `accepted=false`; newer failed module row hidden by older whole-tree success; diagnostic path
  normalization; ambiguity key set; ArtifactPatternTable derived-set drift). No thread replies or dispositions posted.
- Sourcery: quota refusal on PR size (>150,000 diff characters); optional reviewer.

## 5. Reviewers

- coderabbit (required, quota_limited=true, review_complete_after_handling=true): triggered `@coderabbitai review` at
  2026-12-17T05:34:40Z; review received at head `aae833abd` with 20 unresolved inline threads and review body.
  Findings not handled; merge not attempted.
- sourcery (optional): triggered `@sourcery-ai review`; refused `hard_quota` (size >150,000 diff characters), eta not
  given.

## 6. Operator questions

none asked.

## 7. Rule check

guard: none on this harness (unenforced). Pre-commit rewrites produced a separate chore commit with 20 unrelated files
(reviewed diff; formatting/import cleanup). `spec_source` from resolve: `ledger_worktree`; no `spec_differ` reported.
executor-skew verdict: match (executor 0.1.2266, lane 0.1.2266). Self-review persona rule: subagent reported read-only;
no shell file-listing/file reading used by lane aside from allowed git status/diff commands.

## 8. Build server

Setup preflight: `disabled` (project not registered — no daemon probe). Every build ran in-process via the default
routing; mechanism `in_process_fallback` for every run; no fallbacks or launch-fault retries. `killed` jobs: none.
`final verify` at `aae833abd`: green, 18,990 tests, log
`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-17-052348.log`.

## 9. Residue

- Merge gate **blocked**: Sonar read at PR #1026 returned `undecidable` (`analysis_revision_unavailable`, never 0); 20
  unresolved CodeRabbit threads/findings unhandled; base-sha evidence absent; self-review open minors; dead package
  links in historical ADRs; no coverage/integration-test profile runs (`verify -Pcoverage`, `verify -Pintegration-tests`)
  executed in this session.
- PR #1026 remains open on `feature/ar-11-baseline-separation` at `aae833abd`.

Standing rules: s4 (2026-12-14): R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R19, R20.
