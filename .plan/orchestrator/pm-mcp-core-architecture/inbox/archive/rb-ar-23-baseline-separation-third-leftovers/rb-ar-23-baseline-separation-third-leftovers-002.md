envelope_version=1
sender_type=plan
sender_id=rb-ar-23-baseline-separation-third-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-22T12:26:42Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-23-baseline-separation-third-leftovers
epic=pm-mcp-core-architecture
pr=#1158
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```
guard: none on this harness (unenforced)

## Deliverables

1. Fail-closed baseline verdict and measured red cause — met; tests-first evidence at c7ae01734 (`maven-2026-12-21-213445.log`, `maven-2026-12-21-213611.log`), passed at 8649c5cc6; PR body Test evidence names the lines.
2. Baseline worktree port enforced — met; tests-first evidence at 8649c5cc6 (`maven-2026-12-21-214025.log`), passed at 97dca420a.
3. Module directories and diagnostic paths — implemented; tests-first evidence for the side-state, Gradle factory and relative-root claims at 97dca420a (`maven-2026-12-21-214544.log`), passed at d35cf3db0; the quote-scan linearity test was not captured failing at head (order none).
4. Settlement report, refusal scoping, causes and test summaries — implemented; tests passed at afa32d9f9 and after review fixes (4ed951817, 40a71f19e); the failing-at-head run ids for these claims were not separately captured (order none), so the deliverable is not fully evidenced as written.
5. Link check, stale names, pins and test hygiene — implemented; tests passed at d4c8a2b1f/e09ba6236; order none (pin/hygiene tests), so not fully evidenced as written for the failing-run clause.

## Personas and skills

persona-implementer applied for all deliverables; declared skills loaded: java-core, java-null-safety, java-lombok, javadoc, junit-core, cui-testing, cui-logging, ref-asciidoc; no surface drift.

## Hypotheses

- Failed METRICS_ROW/WORKER_QUEUE_TASK skipped CHANGE_LEDGER_ROW — confirmed (JobSettlement.settle) and fixed per operator decision.
- A refused ledger line blocked every green stamp — confirmed (ChangeLedgerRowStep.snapshot) and fixed by naming all refused lines.

## Findings

CodeRabbit reviewed e09ba6236, d125c8143, 7738466f3 and d02985583; every inline thread was answered and resolved (fixes in c9dae4625, 4ed951817, 40a71f19e; one kept with a stated reason). Review body findings were dispositioned with reasons in the progress file. Sonar findings (5 then 1 then 0) were fixed; final read confirmed 0 open issues and gate OK. No unresolved review threads on the merge head.

## Reviewers

- coderabbit (required, review_complete_after_handling): reviewed e09ba6236, d125c8143, 7738466f3 and d02985583; qualifying review on record; review-gate merge_allowed true with 0 threads and 0 body findings.
- sourcery (optional): quota exhausted, skipped.

## Operator questions

1. Asked at 2026-12-21T22:53Z: CI red in pm-provider-git (JGit snapshot dependency) and Sonar undecidable on PR #1158. Options: Stop and report blocked; Re-run CI and retry Sonar; Merge on recorded evidence. Free-text answer: "wait for 90 minutes and then rebase on main and continue". Recorded; the lane's sanctioned base integration is a merge of origin/main, not a rebase.
2. Free-text message at 2026-12-22: "main is fixed. rebase and continue" — main was merged into the branch (merge commits d125c8143, 7738466f3, d88fd8505) per the lane's merge-only rule.

## Rule check

guard: none on this harness (unenforced). spec_source ledger_worktree; no spec_differ. executor-skew verdict match (0.1.2304). Build server disabled; all builds in_process_fallback. Self-review sub-agent round was not run before the first stop (external blocker) and not resumed; reported as budget-exhausted. Local `verify -Ppre-commit` passed all 10,029 pm-core tests; the three pm-workflow UnitPlacementTest failures are the macOS /var vs /private/var symlink environment issue. CI on merge head d88fd8505 and the merge queue run were green; Sonar read confirmed 0 open issues; review-gate clean.

## Build server

build_server: disabled (project not registered). Builds ran in_process_fallback. No killed jobs.

## Residue

Self-review sub-agent round, the Traceability append, the D3 linearity evidence order and the D4/D5 failing-at-head evidence orders remain open. Cleanup complete: worktree removed, branch and remote ref pruned, main checkout pulled to merge commit df0043ad61a0cbe1f1f8d62865170739d6e2fa20.
