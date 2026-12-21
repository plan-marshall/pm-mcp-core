envelope_version=1
sender_type=plan
sender_id=rb-cl-41-remediation-units
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T15:06:39Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-41-remediation-units
epic=pm-mcp-core-closure
pr=#1139
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

## Deliverables

- D1 — met; order: none; test `RemediationPolicyContractTest`; failing base 820d9a5c output `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-090346.log`; commit `c2f3725e0`; waiver-wait 2026-12-15 changes tested in the same suite, fixture and statement updates included. The PR body's Test evidence section is where a later reader checks the order once the branch is gone.
- D2 — met; order: none; tests `EvidenceGatheringTest`; failing base 820d9a5c output `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-090444.log`; commit `281bc59a7`. The PR body's Test evidence section is the later check of the order.
- D3 — met; order: none; tests `RemediationOfferTest`, `RemediationChoiceTest`, `LoopBackBudgetTest`; failing base 820d9a5c output `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-090427.log`; commit `c443e1c61`. The PR body's Test evidence section is the later check of the order.
- D4 — met; order: none; test `RemediationCallSitesTest`; failing base 820d9a5c output `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-090427.log`; commit `da7575c49`; statements, watch items and plan file updated. The PR body's Test evidence section is the later check of the order.
- D5 — met; order: none; tests `LoopBackBudgetTest`, `WorkflowStatusCodecTest`, `PolicyCounterSchemaParityTest`; failing base origin/main 7a5d9a50e output `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-workflow/maven-2026-12-21-090727.log`; commit `bed86be14` and schema pin `ccc6f76bf`. The PR body's Test evidence section is the later check of the order.
- D6 — met; order: none; test `SecurityCalibrationTest`; failing base origin/main 7a5d9a50e output `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-workflow/maven-2026-12-21-090802.log`; commit `e50264a26`; the PLAN-CL-96 D6 register row in `owed-outside.adoc` updated. The PR body's Test evidence section is the later check of the order.
- Build/test heads: local `verify -Ppre-commit -pl pm-core,pm-workflow -am` green on pushed head `7dd868ff4` (15295 tests, `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-workflow/maven-2026-12-21-143415.log`); earlier per-head local gates: `verify -Ppre-commit` 15096 tests at `5fc426043` (maven-2026-12-21-100036.log), `verify -Pcoverage` 15096 tests at `5fc426043` (maven-2026-12-21-100537.log), `verify -Pintegration-tests -pl pm-core -am` 21 tests at `5fc426043` (maven-2026-12-21-100756.log); CI build, integration tests and Sonar green on final head `7dd868ff4`; merged as `874ed1c038944ed58971e4dd60546ad3fb9fc917`.
- Owed outside (not built here): six default unit files, triage skills, drift tests and the waiver-wait row (`plan-marshall-mcp`); evidence-gather job registration and the fill of `CheckResults` and the other inputs from provider reads (`plan-marshall-mcp`); findings write seam (`PLAN-CL-51`), Q-Gate calls (`PLAN-CL-44`), Phase 5 routing and fix allocation (`PLAN-CL-88`), finalize wait region/barrier/merge (`PLAN-CL-54` to `-57`), unit loader (`PLAN-CL-62`/`-63`), build class and failure envelope (`PLAN-AR-09`), land-lane `actions=[retry]` (`PLAN-CL-40`).

## Personas and skills

- Deliverables D1–D6: persona `implementer`. Skills named by the spec: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D4 and D5 additionally `pm-documents:ref-asciidoc`. The skills were read at setup and loaded progressively; no skills were added for surface drift.

## Hypotheses

- D1: the closed action/outcome vocabulary lived as verifier string sets and test fixtures — confirmed (`RemediationInvariants.java`, `remediation-qgate-findings.pmwf`); `RemediationClass` holds finding classes, not actions.
- D1: `RemediationInvariants` already enforced the waiver wait — partially refuted: composite check held, entry accepted `exhausted_wait`/self and declined/cancelled were missing; fixed and tested.
- D2: gathering logic is a pure function over job inputs, registration is the assembly's — confirmed (`EvidenceGathering`, `ScreeningVerdicts`).
- D2: failure-envelope reader landed in `core.store` — confirmed (`FailureEnvelope`, `FailureEnvelopeCodec`, `EvidenceDirectory`).
- D3: named primitives are verifier constants with no implementation in `workflow.primitive` — confirmed (`WorkflowValidator.CHECK_BUDGETS`, `RemediationInvariants.OFFER_ACTIONS`); `RemediationOffer` builds the runtime logic.
- D4: effective-ceiling resolution belongs to plan-instance composition — corroborated (`CompositionRules`, `PolicyCall`, `RemediationCallSites`).
- D5: a round was counted only in `policy_counters.<class>.fix_used` — confirmed (`policy-counter.schema.json`, `WorkflowStatus`, `WorkflowStatusCodec`); round records added in place.

## Findings

- Self-review round 1: fail-open offered-action check/bindable actions — fixed in `281d12490`; CI cancelled/pending ignored — fixed (infra envelope); waivable true for merge/security — fixed; decision record `several_offered`/confidence/choose test — fixed; `policyFix` validation order, `CheckResult.kind` closed, `ConflictedPath.baseCommit` surfaced, false docs/watch/README statements — fixed.
- Self-review round 2: no-verdict kinds recorded in spec and base commit test — fixed in `8ad17a756`; the generic fixture's declared action enum and per-class route admission were rejected as over-constraint conflicting with the land-lane `actions=[retry]` composition contract pinned by `PlanInstanceComposerTest`; the shipped call-site defaults now validate against `RemediationAction.admittedBy` in `RemediationCallSites`.
- CI: build 25 failed once on Sonar quality gate with 21 open new-code findings (`maven-2026-12-21-093625` / PR CI); all 21 were fixed in `dc83613b4` and `d487cdf23`, then 4 remaining nullability/literal findings fixed in `d487cdf23`; Sonar open new issues `0` on the final heads.
- CodeRabbit: 9 inline threads handled (`owed-outside` table placement, schema nonblank rule, schema-vs-codec parity test, `additionalProperties`, wait-events anchor, requirements link, class-table handling reason, merge call bindings, baseline source scoping) — 8 fixed in `a4003b060`, 1 handled by class-table validation in `RemediationCallSites`; 3 later threads (`workflow-engine` list derivation, `BaseVerdict` copied sets, message redaction) — fixed in `26f2ccc42`; 1 final thread (`appendChoose` documentation) — fixed in `05d3a5663`. Aggregate review-body finding `unclassified-1` disposed as `a4003b060`.
- Sourcery: refused the initial 352-file PR as too large; optional reviewer, no further review on later heads.
- Review gate on the merged head: unresolved review threads `0`, review-body findings total `1`, handled `1`, `merge_allowed: true`.

## Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling=true`): reviewed head `d487cdf23` with a qualifying formal review; later heads raised no obligation and no re-trigger was posted; all inline/body findings handled and threads answered/resolved. Standing authorization not needed; no refusal on the final review path. Earlier rate-limit refusal at 2026-12-21T10:10:23Z was superseded by the qualifying review on `d487cdf23` and later comments.
- `sourcery` (optional): refused the initial 352-file head as too large; skipped/silent on later heads.

## Operator questions

- none asked (no question-tool call made); no free-text operator messages.

## Rule check

- guard: none on this harness (unenforced). No guard-log line is claimed.
- Own actions: file inspections and diff/stat checks used shell utilities (including `grep`, `cat`, `sed`, `sha256sum`) and git/build commands were run through the sanctioned build router; several local pre-commit rewrite passes were reversed for unrelated existing workflow sources to keep the PR under the reviewer file limit while the plan's own files kept the canonical shape; no operator messages or model switches; one self-review sub-agent dispatch, no restart or kill; base merges were performed with the required commit trailer; all builds were routed through `plan-marshall:build-maven:maven`.
