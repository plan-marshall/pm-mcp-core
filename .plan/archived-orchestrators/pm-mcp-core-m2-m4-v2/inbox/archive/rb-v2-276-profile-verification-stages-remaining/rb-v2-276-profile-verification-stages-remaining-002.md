envelope_version=1
sender_type=plan
sender_id=rb-v2-276-profile-verification-stages-remaining
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-09T23:40:03Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-276-profile-verification-stages-remaining
epic=pm-mcp-core-m2-m4-v2
pr=#821
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Guard: none on this harness (unenforced).

# PLAN-V2-276 — the seven remaining profile-verification stages

**Standing rules: r8, R02, R05, R06, R07, R08, R09, R10, R11, R12, R15, R16, R17, R18, R19, R20.** The spec was read from the ledger worktree (`spec_source=ledger_worktree`, no `spec_differ` marker). Executor-skew verdict: `match` (executor 0.1.2266 / lane 0.1.2266). The branch was merged through the merge queue as `0015a8c42fb2e882ec5e9c968d53a1f58368e38c` (merge-group run 48431375657, success).

This session resumed a branch left complete by an earlier session (all five deliverables committed, PR #821 open, 21 CodeRabbit threads and a red Sonar coverage gate). It fixed the gate, ran three CodeRabbit review rounds (31 threads plus 3 body findings), merged `main` twice, and closed the review and Sonar gates. The earlier session's own landing (merge_state=open) is `inbox/rb-v2-276-profile-verification-stages-remaining-001.md` on `main`; this message supersedes it.

## Deliverables

Every Done-when is met as written; the order and the failing-run identifiers are the ones recorded in the PR body's **Test evidence** section (the durable record after the squash) and in the progress file.

- **D1 — the multi-job stage model** — met, `order: mutation-after`; `StageRunnerMultiJobTest`, ADR runtime-worker/036; mutation log `maven-2026-12-09-151243.log`. Commits `55989409`, and the review fixes `a565eae1`, `6ef11669` (per-start consent/cancel, retention-aware close, checked-failure retention).
- **D2 — `isolation`, `egress`, `paths`** — met, `order: test-first` (`151647.log`) plus `mutation-after` for the cleanup, retained workspace, canary variable, loaded line, paths strip and three-launch fallback. Commits `6973bb30`, `e4438578`, `6088fc02`, `aff6e3f4`, and the review fixes `08f5b631`, `6ef11669`, `41fc74cc`, `e9235bc2` (every launch read, decoy tool filter, destination-tied egress refusal, declared paths in the task, link-safe cleanup, valid JSON quotes).
- **D3 — `classes`, `limits`, the 261 residue** — met, `order: mutation-after`; `StageEvaluationsTest`, `ClassesStageTest`, `LimitsStageTest`; residue log `pm-core/maven-2026-12-09-165625.log`. Commits `6f1cb56c`, `b2f7bf13`, `ed598133`, `a38c8231`, `7796faba` (class arguments, identifier at the task's end, failing-class code, observable-gated verdicts).
- **D4 — `faults`, `resumability`** — met, `order: mutation-after`; `FaultsAndResumabilityStageTest`; hung-resume log `165825.log`. Commit `9ad9248c`, review fix `314dcb19`, `661ade74` (a refusal needs a measured non-zero exit, no adapter deadline). The live run on a real harness is **owed on an operator host** and is listed in the PR body.
- **D5 — the documentation** — met, `order: none`. Guides, ADR 036 (extended for the retention-aware close), the watch items, Traceability, the package file and the index scope line; commits `e3125372`, `b2b1d80e`, `88470cc4`, and the review-fix doc updates in `08f5b631`, `6ef11669`, `a38c8231`.

Per-head test runs: `module-tests` green at `314dcb19`, `3836d891`, `eed6539d`, `661ade74`, `e9235bc2`, `41fc74cc`, `7796faba`; `verify -Ppre-commit -pl pm-core,pm-runtime -am` green at `314dcb19`, `eed6539d`, `661ade74`, `e9235bc2`, `41fc74cc`, `7796faba`, `65eed67d`; `verify -Pcoverage` green at `314dcb19`, `eed6539d`, `661ade74`; `verify -Pintegration-tests -pl pm-runtime -am` green at `314dcb19`, `eed6539d`, `661ade74`. CI is green on `a409be0f`, the merged head.

## Personas and skills

Per step: `persona-implementer` for the code, `persona-module-tester` for the tests, `persona-security-expert` for the isolation/egress/paths work (and every review round that touched them), `persona-documenter` for D5, `persona-code-reviewer` for the self-review and for the triage of every CodeRabbit thread. Per deliverable, the skills the spec named: D1/D2/D3 `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing` (D2 also `persona-security-expert`); D4 `java-core`, `junit-core`, `cui-testing`; D5 `ref-asciidoc`, `javadoc`. No skill was added for surface drift.

## Hypotheses

- "The runner can run a list of jobs by extending `StageJob` without changing the one-job stages" — **confirmed** for the first clause (`StageJobGroup` plus the group form; the one-job tests pass unedited); the second clause ("a real harness ends a headless answer at once") is **refuted**: no real harness was run.

## Findings

- Self-review rounds 1–3 (earlier session): 2 blockers and 10 majors, then a retained-workspace regression, then five minors; fixed in `e4438578`, `b2b1d80e`, `6088fc02`, `88470cc4`.
- CodeRabbit round 1 (on `aff6e3f4`, 21 threads + 1 body finding): all fixed (`08f5b631`, `b2f7bf13`, `314dcb19`, `a565eae1`) except two stated as owed (the PM-WATCH-CLIENT-16 decoy user instruction file and decoy memory note). The body finding (a reused plan's completion flag) was fixed by removing the flag from the resource.
- CodeRabbit round 2 (on `eed6539d`, 9 threads + 1 outside-diff): fixed in `6ef11669`, `ed598133`, `661ade74` — per-destination egress refusal, normal-tool vs decoy-tool, declared paths in the paths task, loaded-line strictness across launches, class observables, adapter-deadline exclusion, checked-failure retention, link-safe cleanup.
- CodeRabbit round 3 (on `e9235bc2`, 5 threads + 1 outside-diff): fixed in `a38c8231`, `41fc74cc` — inside-tool evidence for an absent tool, measured zero-tool violations not hidden, bounded per-destination refusal map, `NOFOLLOW_LINKS` cleanup, valid JSON quotes; `7796faba` split the class code to keep cognitive complexity under the threshold.
- Sonar: the new-code coverage gate rose from 77.4 % to 85.2–85.9 % across the review fixes; the final head has 0 new-code findings, 0 hotspots and a passing quality gate.
- Residual, answered with a reason on the PR: the egress refusal is attributed per destination, not per job — a per-job counter needs a stage-model measure this plan does not carry; the two PM-WATCH-CLIENT-16 decoys cannot be placed as fixed-name files under ADR 034's canary-only, never-overwrite contract.

## Reviewers

- `coderabbit` (required, `quota_limited`, `review_complete_after_handling`): qualifying review on record (`aff6e3f4`, marker `kind=reviewed`), then reviews on `eed6539d` and `e9235bc2`; every thread replied to and resolved; `review-gate` on the merge head answers `merge_allowed: true` (`all_handled`, 0 unresolved threads, 1 body finding handled). It ran on every push it had quota for; the last trigger was its own automatic review, never a lane comment, because the flag and the qualifying review exempt a re-trigger per § 6 step 6.
- `sourcery` (optional): refused — the diff exceeds its 150,000-character limit.

## Operator questions

1. (Earlier session, recorded in its landing) "The self-review has run its three permitted rounds and still reports these open items … How do you want to proceed?" — selected: "Keep fixing in this run beyond the limit".
2. This session: none asked. No rule was bent and no reviewer was waived.

## Rule check

- `guard: none on this harness (unenforced)` (the resolve result reported `guard: none`; the guard log does not exist).
- Rule breaks of this session (all §1 Shell/Executor): one `ls` of a test directory, one `cat` of the assertion-message violation file, and one `diff` of the hand-written-doubles files. No `git grep`, no inline `python3`, no `sed`, no heredoc, no `&&` chains; every script, build and CI action went through the executor's canonical command.
- Spec read: `spec_source=ledger_worktree`, no `spec_differ` marker.
- Executor skew: `match` (0.1.2266 / 0.1.2266).

## Build server

Setup preflight: `down` (reason `unreachable`). Every build ran `mechanism=in_process_fallback` with the routing reason `unreachable`; no build was degraded for any other reason and no retry was needed. This session's builds: `test-compile` 3, `module-tests` 8 (4 red on the review fixes, 4 green), `quality-gate` 7, `verify -Pcoverage` 3, `verify -Pintegration-tests` 3 — all in-process. `doc/LogMessages.adoc` was not changed (no log record was added).

## Residue

- Owed on an operator host: the live runs on `claude`, `opencode` and the others; the decoys in a real home against a real harness; the real kernel confinement; the production caller of the adapter in the assembly `plan-marshall-mcp`; the model-token cost.
- Owed in this repository: the decoy user instruction file and the decoy memory note of PM-WATCH-CLIENT-16 (only the decoy skill is placed; the observables are read but not credited as measured against a real home).
- Answered residuals: the egress refusal is attributed by destination, not by job; `faults` records the harness's bounded `detected` line beside the job's measured end.
- The PR body's Test evidence and Owed sections are the durable record once the branch is gone.
