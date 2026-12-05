envelope_version=1
sender_type=plan
sender_id=plan-v2-261-closeout-147-168-evaluator-stripper
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-05T14:28:15Z

## What landed

plan-v2-261-closeout-147-168-evaluator-stripper shipped as #754 (merged).

```landing-facts
schema=landing-facts/1
plan_id=plan-v2-261-closeout-147-168-evaluator-stripper
epic=pm-mcp-core-m2-m4-v2
pr=#754
merge_state=merged
cleanup_owed=false
deliverables_total=9
deliverables_done=9
total_tokens=31796978
total_wall_seconds=58422.0
harness=claude
model=claude-sonnet-5-5
effort=unknown
plugin_version=0.1.2235
executor_version=0.1.2235
steps=finalize-step-sync-baseline:done,functional-review:done,code-review:done,architecture-refresh:done,pre-push-quality-gate:done,push:done,create-pr:done,ci-verify:done,automatic-review:done,sonar-roundtrip:done,branch-cleanup:done,finalize-step-preference-emitter:done,plan-marshall:plan-retrospective:done,record-metrics:done,finalize-step-print-phase-breakdown:done
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=0
step.functional-review.deliverables_met=4
step.functional-review.deliverables_met_with_residuals=5
step.functional-review.deliverables_not_met=0
step.functional-review.criteria_unevidenced=0
step.code-review.blocking_count=0
step.code-review.advisory_count=5
step.code-review.rules_cited=5
```

## Residue

- The `steps` list ends at `finalize-step-print-phase-breakdown`: `emit-landing` and `archive-plan` had not recorded yet when this message was written. `effort` is `unknown` because the plan carries no effort stamp and the runtime-stamp refresh answered `model_unknown`. The three review-thread counts are `unknown`: no finalize step records them yet. Pull request 754 ended with every comment answered (10 responded, 0 untransmitted, 0 deferred).
- Review outcome: the functional review and the code review both ended clean (0 blocking; 8 and 5 advisory), each with an accepted separate verification. CodeRabbit participated; Sourcery refused on size (2204 changed lines over its 150000 diff-character cap). SonarCloud: 0 new issues, quality gate passed. 18 CI checks green. Merged through the merge queue as c189c2c30471069058deceb7becff38d2b6ed270.
- Residue for the staged plan PLAN-V2-148 (verification-runner work), not yet filed: (1) explicit evidence that an outside tool is absent, so a class with no outside call attempted can be recorded as enforced instead of not_run (CodeRabbit finding d4e82a, accepted as designed per outline answer Q1=A and ADR core-profile/018); (2) a declared resume form must be measured before the record may pass; today a hold-only measurement passes by documented design (finding bdf502).
- Carried items for D9(c): e, f and q, plus the sweep leftovers in ADR 003, ADR 006 and `runtime-launch.adoc`; the ask-at-refine answers are in the plan's decision log.
- Behaviour change to expect: `SvgSanitiser` now refuses some SVGs (an undecodable encoding is refused with `icon_not_svg_or_png`; a quoted style string ends at a line break). This is intended and documented. D9 outline correction: `HarnessList` sorts by harness id.
- Evidence limits: the author claims "fails on the old code" for the lock mutation and the scratch grammar were partly not re-run, and the TASK-19 guard test could not be shown failing without a production change. Doc line numbers in Traceability and ADR 012/013 are approximate. The freshness gate coverage was unaudited and the pm-runtime package run reported `analyses_examined: unknown`. Three documentation paths were unresolved in the divergence check and were covered by the whole-tree run.
- Process signals: the shared build daemon was stale, so builds ran in process and a queued job (20a25b05691447e480158614b6784ac8) may still run later. The retrospective found the execute-exit check accepted a pm-core verify while the two handed-back builds (whole-tree quality gate, pm-runtime verify) had not run; both were run before the merge. The retrospective filed three candidate lessons to this epic. The 14-hour pause in 5-execute came from the weekly API limit. `marshal.json` is stale (run /marshall-steward).
