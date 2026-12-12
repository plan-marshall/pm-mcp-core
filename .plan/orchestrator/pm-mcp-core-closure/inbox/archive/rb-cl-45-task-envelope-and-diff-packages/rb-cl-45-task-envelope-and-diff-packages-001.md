envelope_version=1
sender_type=plan
sender_id=rb-cl-45-task-envelope-and-diff-packages
epic=pm-mcp-core-closure
kind=landing
created=2026-12-12T08:12:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-45-task-envelope-and-diff-packages
epic=pm-mcp-core-closure
pr=#857
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

guard: none on this harness (unenforced)

# Landing — PLAN-CL-45, the `task-envelope-execution` and `task-diff-record` packages

Standing rules: **s2 (2026-12-11)**, rule ids **R01, R05, R07, R08, R19**.

## 1. Deliverables

| Deliverable | Verdict | Order | Test/artifact | Commit |
|---|---|---|---|---|
| D1 `doc/plans/task-envelope-execution.adoc` | **met** | `none` | document; five tasks each naming its section; `MetricsRow.YieldReason` (four values) and `metrics.schema.json:61` read | a6dec8e8f, tightened at a9b57916c |
| D2 `doc/plans/task-diff-record.adoc` | **met** | `none` | document; five tasks; the three open points named without being papered over | 5ad0fbd71, tightened at a9b57916c and 52c777ac3 |
| D3 the index, the `own-calls` cell, the dependent rows, Traceability | **met** | `none` | documents; `asciidoc verify-links` 23/23 in each new file; the auto-id and sibling-repo flags are the same shape the `doc/plans/re-planning.adoc` control reports | b9fdd72b2, tightened at a9b57916c |

Plan-level Done-whens:

- **Re-read at the head of `main`: met.** `main` was `7ef8c0490` (#855), newer than the drafting read `d9f4aa11`; `doc/Traceability.adoc` and `model-work/06` changed since drafting and were re-read; nothing a merge settled had to be dropped.
- **D1/D2 shape, sections named, no invented behaviour: met.** Every task ends in its section's link; the load-bearing claims were checked against the sections; the one self-review wording error ("creates a plan task") was corrected to "yields a plan task".
- **D3 rows, cells, links: met.** Both rows exist `open` at Milestone 9; the `own-calls` placeholder is replaced; three dependent waits were added and three files read and left; the Traceability `PM-WF-14` remainder names both packages.
- **The seven carried open items: met.** Items 2, 4, 5 (route) answered by specification or operator decision; items 3, 6, 7 named as open points in task (4)/the pull request body; item 1 answered by the plan's Standing Constraint (the Phase 5 remainder is `PLAN-CL-83`, operator-delegated 2026-12-10). The mapping is in the pull request body.
- **Build: met.** `verify -Ppre-commit` green at the pre-merge head (log `maven-2026-12-11-220745.log`, 15,537 tests); the non-mutating canonical `verify` green at each later head (`maven-2026-12-12-041821.log`, 15,679; `maven-2026-12-12-062928.log`, 15,860). The rewrites the pre-commit profile produced are committed on `main` (they were carried by #858/#860/#861) and identical in this branch.
- **Sonar: not measurable on the merged head; merged on the operator's selection.** The open-finding read at the last analysed head `52c777ac3` was a measured `0` (0 issues, 0 hotspots). The final head `3202926a0` is documentation-only, so the project's CI skips the build and Sonar never analysed it: the read is `undecidable` (`stale_analysis`), `sonar-stale-delta` refused to carry it forward (`rule_unreadable`, the CI delegates its footprint rule to a reusable workflow), and the gate-status API still returns the stale 66.7% `new_coverage` ERROR. The operator selected "Merge on the recorded evidence" twice (at `a3414d7f3` and again after the base advanced).

## 2. Personas and skills

- Production code: none. Unit/module tests: none. Documentation: `persona-documenter` applied to D1–D3.
- Domain skills per deliverable: `pm-documents:ref-asciidoc`, `pm-documents:ref-documentation` (D1, D2); D3 declared none.
- Skills added for surface drift: none.
- Self-review: `persona-code-reviewer`, two rounds.

## 3. Hypotheses

- **No package row outside the six named needs the two packages: confirmed.** Every other `envelope`/`yield_reason`/`infeasible_pending`/`unplanned change` match in `doc/plans/*.adoc` is the question envelope, the landing/review envelope, the build failure envelope or the stream envelope; `process-and-overview` leaves the envelope to `pm-api`.
- **The roadmap line reads as quoted: confirmed.** `plan-marshall-documentation` `origin/main` `c7f4686`, `doc/roadmap.adoc:617` and `:622`.

## 4. Findings

- **Self-review round 1** (10 findings: 1 major, 5 minor, 4 info). Fixed: the `change_attribution` consumer is now an open point instead of a claimed answer; the `site`-with-line granularity is named; "creates a plan task" → "yields a plan task"; two index parentheticals tightened; the rewrite commit's non-formatting rewrites described and its 18 files listed. Accepted with a note: the `PM-WF-14` vs `PM-WF-11`/`PM-IMPL-7` trace (D3 requires both packages in `PM-WF-14`); the Milestone 4 packages waiting on a Milestone 9 one; the 18 undeclared files (Done-when 5 authorises them; the Expected Surface is a hint).
- **Self-review round 2**: two cosmetic items; both fixed in 52c777ac3 (quoted paraphrases removed) and in the pull request body (test total 15,537 = 15,501 run + 36 skipped). Verdict: ready to open the PR.
- **CI finding — `quarkus-alignment`**: first run failed on a Maven Central HTTP 429 fetching the Quarkus BOM; passed on re-run. Infrastructure, no code cause.
- **CI finding — Sonar `new_coverage` 66.7%**: the first explanation (the pre-commit rewrites) was challenged by the operator and re-checked against the Sonar line data: the four uncovered new lines were exactly the rewritten `catch (UncheckedIOException _)` and `Optional.empty()` accessor lines. The real fix was that `main` had meanwhile merged the same rewrites (#858/#860/#861), so the branch was restored to them and `main` merged; the PR became four `.adoc` files with no Java delta and the CI classified it docs-only. No code or test was changed for it.

## 5. Reviewers

| Reviewer | Required | State | Head | Notes |
|---|---|---|---|---|
| coderabbit | yes | reviewed | 52c777ac3 | qualifying review, no actionable findings, `review_complete_after_handling`; later heads needed no re-trigger |
| sourcery | no | refused on quota, later reviewed | — | "used all 10,000 reviewed lines this month"; optional, no gate |

`review-gate` at the merge head: `merge_allowed: true`, 0 unresolved threads, 0 body findings.

## 6. Operator questions

1. "PR #857 is green on every check except the Sonar quality gate … How should I proceed?" — options: merge on the red gate / drop the rewrite commit / stop. Selected: free-text **"analyze the real reason and fix it. Your explanation (rewrite) does not sound correct."**
2. "The coverage cause is fixed and the PR is now documentation-only, but Sonar cannot produce a fresh read … How should I proceed?" — options: merge on the recorded evidence / stop. Selected: **"Merge on the recorded evidence"**.
3. "The head moved after your selection … Merge on the recorded evidence at 3202926a0?" — options: merge / stop. Selected: **"Merge on the recorded evidence"**.

## 7. Rule check

- `guard: none` on this harness (unenforced). No guard refusal exists to count.
- `executor-skew`: `match` (executor 0.1.2266 = lane 0.1.2266 at the start; `resolve` later read executor 0.1.2268).
- Spec read: `spec_source=ledger_worktree`, no `spec_differ` marker.
- Every build ran through `plan-marshall:build-maven:maven`; every CI action through `plan-marshall:tools-integration-ci:ci`; no raw `gh`, no `python3 -c`, no shell file operations for reading.
- The pre-commit profile was invoked with `--command-args "verify -Ppre-commit"` on the plan's Done-when wording; it is source-mutating, and that mutation is what tripped Sonar. The later heads used the resolved non-mutating canonical `verify`.
- The base was merged twice (`08aaecb8a`, then `378f42a3a`), each merge commit carrying the trailer; the lane's reach rule was applied and the operator re-selected at the second head.

## 8. Build server

- Setup preflight: `down` (`unreachable`); the resolve result agreed. Every build resolved `in_process` with mechanism `in_process_fallback` (7 builds, including the 341 s bound expiry on the first). No `killed` job. No build was applied to the server.
- `runtime_stamp_reason`: none.

## 9. Residue

- The Sonar quality gate was never computed for the final docs-only head; the merge rests on the operator's selection. A later code-touching change to these files will get a fresh analysis.
- The four open specification points (`task-diff-record`) and the seven-item mapping are in the pull request body; the code plans `PLAN-CL-46`/`PLAN-CL-47` consume the package files.
