envelope_version=1
sender_type=plan
sender_id=rb-ar-23-baseline-separation-third-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-21T22:54:02Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-23-baseline-separation-third-leftovers
epic=pm-mcp-core-architecture
pr=#1158
merge_state=open
cleanup_owed=false
deliverables_total=5
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:blocked
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```
guard: none on this harness (unenforced)

## Deliverables

1. Fail-closed baseline verdict and measured red cause — met; tests-first evidence captured at c7ae01734 (`maven-2026-12-21-213445.log`, `maven-2026-12-21-213611.log`), passed at 8649c5cc6; PR body Test evidence names the lines.
2. Baseline worktree port enforced — met; tests-first evidence captured at 8649c5cc6 (`maven-2026-12-21-214025.log`), passed at 97dca420a.
3. Module directories and diagnostic paths — met except the linearity test was not captured failing at head (pin test; order none); tests-first evidence for the other claims at 97dca420a (`maven-2026-12-21-214544.log`), passed at d35cf3db0.
4. Settlement report, refusal scoping, causes and test summaries — implemented; tests passed at afa32d9f9; the failing-at-head run ids were not separately captured (order none), reported as not evidenced for that clause.
5. Link check, stale names, pins and test hygiene — implemented; tests passed at d4c8a2b1f/e09ba6236; order none (pin/hygiene tests).

## Personas and skills

persona-implementer applied for all deliverables; declared skills loaded: java-core, java-null-safety, java-lombok, javadoc, junit-core, cui-testing, cui-logging, ref-asciidoc; no surface drift.

## Hypotheses

- Failed METRICS_ROW/WORKER_QUEUE_TASK skipped CHANGE_LEDGER_ROW — confirmed (JobSettlement.settle) and fixed per operator decision.
- A refused ledger line blocked every green stamp — confirmed (ChangeLedgerRowStep.snapshot) and fixed by naming all refused lines.

## Findings

CodeRabbit inline threads resolved (2 fixed in c9dae4625, 1 kept with reason); outside-diff and additional comments fixed or dispositioned with reasons in the progress file. No unresolved review threads.

## Reviewers

- coderabbit (required, review_complete_after_handling): reviewed e09ba6236, head reviewed e09ba6236; current head c9dae4625 adds only docs/test fixes; review-gate merge_allowed true with 0 threads and 0 body findings.
- sourcery (optional): quota exhausted, skipped.

## Operator questions

1. Asked: CI red in pm-provider-git (JGit snapshot dependency) and Sonar undecidable on PR #1158. Options: Stop and report blocked; Re-run CI and retry Sonar; Merge on recorded evidence. Free-text answer: "wait for 90 minutes and then rebase on main and continue". Recorded; the lane's sanctioned base integration is a merge of origin/main, not a rebase.

## Rule check

guard: none on this harness (unenforced). spec_source ledger_worktree; no spec_differ. executor-skew verdict match (0.1.2304). Build server disabled; all builds in_process_fallback. External blockers: CI red in untouched pm-provider-git due to missing JGit snapshot; Sonar read undecidable (analysis_revision_unavailable). Local pm-workflow UnitPlacementTest failures are the macOS /var vs /private/var symlink issue.

## Build server

build_server: disabled (project not registered). Builds ran in_process_fallback. No killed jobs.

## Residue

PR #1158 remains open pending CI/Sonar on a rebuilt head; next action not before 2026-12-22T00:23:45Z. Self-review sub-agent round was not run before stopping on the external blocker; traceability append and the D3/D4 evidence-order gaps remain open.
