envelope_version=1
sender_type=plan
sender_id=rb-v2-191-declaration-bounds-and-review-cap-removals
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-29T05:44:25Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-191-declaration-bounds-and-review-cap-removals
epic=pm-mcp-core-m2-m4-v2
pr=#659
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2184
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules read: **r7 (2026-11-10)**; applied rule ids: R02, R05, R06, R08, R10, R11, R13, R14, R18, R19, R20. Plan parameters: R06 developer documentation `pm-workflow/doc/developer/workflow-verify.adoc`; ADR directory `pm-workflow/doc/adr/workflow-verify/` (002 and 007 amended with a stamp); layout WS-02.

## 1. Deliverables

All four deliverables are met; every Done-when is met as written. The "fails at `e451ed04`" clauses carry the `mutation-after` order: the detached base worktree route answered `executor_in_worktree: absent` and was removed per the lane's rule, so the failing output was taken from reverting the committed fix on a temporary local branch (`mutation/v2-191-evidence`, commit `3fc712e0`), which is not part of the pull request. No `test-first` run was captured.

- **D1 — the re-planning record.** Met. `RemovedSchemaMembersTest.triggerKindsAreGone` pins the trigger kinds to `infeasible|merge_conflict|ceiling` and names both removed kinds as absent; order `mutation-after`, failing run `3fc712e0` (job `bb962c4e24ff40f2bfef1f2ee7e6a225`, `maven-2026-11-29-021111.log`). `status.schema.json:308` names no kind (confirmed); `register-item.schema.json:30` keeps the epic-watch `base_advanced`. Commits `2900830b`, `9dd3d142`.
- **D2 — the declaration bounds.** Met. `DeclarationBoundsTest.refusingCases` refuses `base_overlap_min_files`, `kind_domain_choice` and `kind_sibling_collision` as unknown; order `mutation-after`, failing run `3fc712e0` (job `32b798a71e2f476a9e60baa38a5ed3df`). The kept declarations (`replan_budget`, `conflict_min_files`, `prerequisite_wait_seconds`, `vote_wait_seconds`, `max_false_auto_percent`, `kind_recipe_candidate`, `kind_outline_review`) hold their bounds (order `none`, holds). Commit `cae6b692`.
- **D3 — Rule 9 region entries.** Met. `WorkflowValidatorTest.concurrentWaitOpensAFiring` and `reviewCapCheckOpensNoFiring` prove `finalize.concurrent-wait` opens a firing and `finalize.review-cap-check` does not; order `mutation-after`, failing run `3fc712e0` (job `32b798a71e2f476a9e60baa38a5ed3df`). The refused fixture and its inline control are renamed; the guide and ADRs 002/007 are amended. Commit `59190035`.
- **D4 — the question class `init`.** Met. `WorkflowParserTest.removedQuestionClassInit` (order `mutation-after`, job `32b798a71e2f476a9e60baa38a5ed3df`), `QuestionRecordCodecTest.removedQuestionClassInit` (order `mutation-after`, job `bb962c4e24ff40f2bfef1f2ee7e6a225`) and `RegistriesAndRecordsTest` (order `mutation-after`, job `32b798a71e2f476a9e60baa38a5ed3df`) refuse the removed class; `CompiledInvariantsTest` INV-INIT-1 passes over `init.options` (order `none`, holds at the head after D4). INV-INIT-1 now requires `init.options` present and checks its transitions return to `init.classify` regardless of the state form. Commits `adafcad7`, `59b4256a`, `547ed830`, `e20263b9`.
- **Gates.** `verify -Ppre-commit` and `verify -Pcoverage` are green at the merge head `e20263b9` (13080 tests each); the full `verify` was green at `7d5e4964` (13076 tests). The `-pl pm-core,pm-workflow -am` clause is covered by the full verify (the spec allows a targeted run where a full verify exceeds the host budget). Commit `7d5e4964` is the pre-commit recipe's own indentation rewrite of two `pm-runtime` files, committed per CLAUDE.md.

## 2. Personas and skills

- `persona-implementer` for all four deliverables; `persona-code-reviewer` for both self-review rounds.
- D1/D2: `pm-dev-java:java-core`, `pm-dev-java-cui:cui-testing`. D3/D4 additionally `pm-documents:ref-asciidoc`.
- Skills added: none. Surface additions (R19, undeclared existing files): `RemovedSchemaMembersTest` (D1 control), `CompiledInvariantsTest` and `InvariantFixtures` (D4 mutation rename), and the two `pm-runtime` files the pre-commit recipe rewrote.

## 3. Hypotheses

- `status.schema.json:308` names no removed trigger kind — confirmed; the file is unchanged.
- The claimed line anchors of the schema, declarations and region entries — confirmed at the head.
- The reviewer's claim that `init.options` is an operator-wait link state, not a question — confirmed by `workflow-dsl/01-grammar.adoc:260` (a state whose body is `link` clauses is an operator wait) and the state catalogue `operator_wait`; the invariant check is type-agnostic and therefore fires on the shipped link state, while the fixture keeps a question form as the spec's D4 text describes.
- The `replan-record` evidence/measurement prose named the removed kinds — confirmed and reworded.

## 4. Findings

- **Self-review round 1:** 1 blocking (the `QuestionWait` filter made INV-INIT-1 dead for the shipped link-based operator wait), 4 should-fix, 6 nit. Fixed: type-agnostic check plus `requirePresent(OPTIONS)`; merged `origin/main`; added the D1 schema test; captured the mutation-after evidence; ADR stamps now name the plan. One reviewed fixture correction (`547ed830` → `e20263b9`): a link-based fixture broke the unit loader's skill resolution, so the fixture returned to the question form.
- **Self-review round 2:** 0 blocking, 2 should-fix (evidence reporting and the assembly companion check, addressed in this report), 6 nit (not blocking; the temporary branch and the pre-commit rewrites are named here).
- **CI:** green on `e20263b9` (both Maven shards, integration tests; SonarCloud analysis passed). PR comments contained only rate-limit notices, the Sonar report and trigger commands — no review findings.
- **Sonar:** 0 open new-code findings (confirmed), quality gate OK, 100% coverage on new code, 0 hotpots.

## 5. Reviewers

- **coderabbit** (required; quota-limited; review-complete-after-handling): refused on quota at 03:02Z, re-triggered after the 90-minute window at 04:52Z, review completed at 05:23Z covering `e20263b9` (marker `kind=reviewed`, `coveredCommitId=e20263b9`), "No actionable comments were generated", merge risk Minimal. `review-gate` reported `merge_allowed: true`, `all_handled`, 0 unresolved threads, 0 body findings.
- **sourcery** (optional; quota-limited): refused on its budget (next window ~1d11h); optional and non-gating, so the merge proceeded without it.

## 6. Operator questions

None asked. No question-tool call was made in the run; no free-text operator message steered it.

## 7. Rule check

- **guard: none on this harness (unenforced).** The resolve result reported `guard: none`; no guard log line can be read for this run, and none is claimed.
- `spec_source: ledger_worktree`; no `spec_differ` marker was reported.
- `executor-skew: match` (executor 0.1.2183, lane 0.1.2183).
- Tools: every script through `plan-marshall:*`; every build through the resolved `maven` canonical; every CI action through `ci`; git only for staging, commits, pushes, the merge and the worktree removal; files read and edited with the file tools. One discarded scoped `-Dtest` run answered `test_selector_matched_nothing` and was not used as evidence. No shell file reads, no `git grep`, no `sleep`.
- Sub-agents and retries: two self-review dispatches (round 1 and round 2); the temporary mutation branch and its build are the only extra build beyond the gates; the coverage gate and the `-Ppre-commit` gate each retried once after the environment-dependent `pm-runtime` `LspClientTest` fixture-server timeout (2s).

## 8. Build server

Setup preflight `ready`. Every gate build ran routed (`mechanism: daemon_longpoll`); no build fell back in-process and no launch fault occurred. The one non-gate job (the scoped `-Dtest` probe) failed as `test_selector_matched_nothing` and is discarded. The `-Ppre-commit` and `-Pcoverage` gates each saw one environment-dependent `pm-runtime` `LspClientTest.stubborn`/`timeout` failure (2s fixture-server initialize) and passed on retry; `pm-runtime` is untouched by this plan. No `killed` job. `runtime_stamp_reason`: none; the stamp is measured (`harness=opencode`, `model=deepseek-v4.1-flash/high`, `effort=high`, `plugin_version=unknown`).

## 9. Residue

- **Companion owed to `plan-marshall-mcp`:** this repository's code no longer parses `question init`; the shipped `phase-1-init.pmwf` lives in the assembly repository, outside this working tree, so its use of `init.options` could not be confirmed here. It must be checked there before the next deploy.
- The local, unpushed branch `mutation/v2-191-evidence` remains (the lane forbids `git branch -D`; `-d` refuses because the mutation commit is unmerged). It is not part of the pull request.
- The optional `sourcery` review was not obtained (its hard quota); coderabbit, the required reviewer, reviewed the merge head.
- D1's negative control pins the schema enum structurally rather than validating a JSON document, because this repository holds no JSON-Schema validator; it is the same form the neighbouring `RemovedSchemaMembersTest` cases use.
