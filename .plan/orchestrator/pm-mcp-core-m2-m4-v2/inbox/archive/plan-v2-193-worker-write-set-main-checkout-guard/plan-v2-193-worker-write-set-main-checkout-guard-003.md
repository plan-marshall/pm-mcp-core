envelope_version=1
sender_type=plan
sender_id=plan-v2-193-worker-write-set-main-checkout-guard
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-29T08:35:53Z

## What landed

plan-v2-193-worker-write-set-main-checkout-guard shipped as #653 (merged, queue merge commit dd9fc0abc32e303438aa7ce01df088b7dad95500).

```landing-facts
schema=landing-facts/1
plan_id=plan-v2-193-worker-write-set-main-checkout-guard
epic=pm-mcp-core-m2-m4-v2
pr=#653
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=45187194
total_wall_seconds=123265.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2184
executor_version=0.1.2184
steps=finalize-step-sync-baseline:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done,finalize-step-print-phase-breakdown:done,emit-landing:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
step.functional-review.deliverables_met=2
step.functional-review.deliverables_met_with_residuals=1
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=1
step.code-review.rules_cited=1
```

## Residue

- Code review took six rounds; the operator granted rounds four, five and six (spec passages that still stated the old unconditional system-temp rule: a45678, eb233c, 6ed2b2).
- The merge went through the merge queue; a rebase onto the base was started at the branch-cleanup gate and dropped at the operator's request (queue route chosen).
- The effort stamp was absent, so `effort` is recorded as `unknown`. The review-thread and review-body counts are `unknown` because no lifecycle step records them; the pre-merge barrier itself found 0 pending pr-comment findings and complete required-bot participation (coderabbit participated, sourcery optional and quota-refused).
- `sonar_open_new_issues=0` comes from the sonar-roundtrip count of new-code issues (confirmed); that step does not count hotspots.
- Ten files were changed that no deliverable listed (spec and doc passages fixed in review rounds four to six, plus the TMPDIR change the operator decided on); the retrospective report names them.
- Two advisories stand: the literal test data in `OptionalAbsenceContractsTest`, and the freshness gate's `scope_cross_check: required_coverage_unknown` caveat.
