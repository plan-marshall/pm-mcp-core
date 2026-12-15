envelope_version=1
sender_type=plan
sender_id=rb-cl-08-epic-next-work-and-toggle
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T00:50:58Z

# Landing: PLAN-CL-08 (runbook lane)

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-08-epic-next-work-and-toggle
epic=pm-mcp-core-closure
pr=#943
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules: s2 (2026-12-11); read and applied R01, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20 (R02 Java 25, R18 Sonar also applied). Guard: `none on this harness (unenforced)`. Spec read: `spec_source=ledger_worktree`, `spec_differ=true` (the main-checkout copy differs from the ledger-worktree copy that was read). Executor skew verdict: `match` (executor 0.1.2266, lane 0.1.2266; later resolve reported executor_version 0.1.2268).

## 1. Deliverables

- **D1 — met.** `EpicSettingsSource`, `EpicSettings`, `EpicSettingsActs` (bounds enforced, audited header writes through `EpicHeaderStore.update`, ended-epic refusal, `operator_action`). Test `EpicSettingsActsTest`. Order `mutation-after`: failing run commit `4f03584889a79c514e0e3d7213e6c6dff4f508ee` log `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-14-224009.log` (classes absent at base; drafting sha `d9f4aa11` likewise had no class); passed at `b279e9a61` / merged `f475d851` with pre-commit log `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-15-002617.log`.
- **D2 — not met as written.** Launchability and admission are implemented and tested (`EpicAdmissionTest`: each launchable rule and negative, overlap naming the running plan and admission after it ended, unresolved footprint declared-surface fallback with resolved control, limit 0, duplicate positions tolerated/reported/ordered by plan_id, paused row counting toward scope, `EpicNextWorkTest` overlap report once). Missing as written: a direct test that overlap waits and admits "in both modes and through _next plan_"; report emission is synchronous inside `EpicNextWork.run` rather than a post-commit callback seam. Order `mutation-after`: failing run commit `4f035848` log `.../maven-2026-12-14-224009.log`; passed logs above.
- **D3 — met.** `EpicNextWork` outcome order pinned, operator request queue in order, handed-in predicates, settings_changed/idle, auto on starts up to scope never twice, auto off reports newly launchable once, next plan per-row answers, ended-epic refusal, confirmed over-scope start with scope unchanged and audit naming it, archive flag starts nothing while archive outcomes (including ledger_unlanded) still select. Test `EpicNextWorkTest`. Order `mutation-after`: failing run commit `4f035848` log `.../maven-2026-12-14-224009.log`; passed logs above.
- **D4 — not met as written.** `EpicToldPort`, `PlanFollow`, `EpicPlanFollow` table and completeness test, row moves, orchestrated inbox records, detached/not-orchestrated nothing, `released` changes no row, pausing/paused count scope, `revised` and `settings_changed` callable, and calls added in `PlanActivityActs` (pause/start), `PlanEndActs` (cancel/abandon) and `PlanSettingsChange.change`. Test evidence `EpicPlanFollowTest`, `PlanActivityActsTest`, `PlanEndActsTest`. Not met as written: the follow calls run after the plan act's transaction commit (not inside it), there is no transaction parameter on the follow port, fail-closed follow failure is not converted to a durable retry intent, and deferred engine-side `PAUSED` at a pause point has no follow seam (CodeRabbit threads replied with stated reasons; no test per act proves row move and inbox append inside the act's transaction). Order `mutation-after`: failing run commit `4f035848` log `.../maven-2026-12-14-224009.log`; passed logs above.
- **D5 — met.** `EpicRowSourceRead`: `row_unknown` (missing, other-epic store), `row_not_launchable` (held, prerequisite not shipped, unvisited landing, unanalysed landing, pending re-cut, locked, non-staged), `spec_unreadable` (unreadable, absent), refusals store nothing; bound returns plan id, section content, anchor and stores `epic-row.md` of kind `epic_row` plus manifest through `PendingEntryStore.replaceSources` in the caller's transaction; held row with reason `claim_section_unreadable` still refuses. Test `EpicRowSourceReadTest`. Order `mutation-after`: failing run commit `4f035848` log `.../maven-2026-12-14-224009.log`; passed logs above.
- **PM-WF-15 documentation PR — not built/opened here.** The required `plan-marshall-documentation` pull request dropping "and the model slots" from PM-WF-15 is left owed to the documentation repository; reported open, not merged.
- **Build — green for touched modules.** `verify -Ppre-commit -pl pm-workflow -am` green after the merge at `f475d851` (11973 tests, log `.../pm-workflow/maven-2026-12-15-002617.log`); `verify -Pcoverage -pl pm-workflow -am` green before review fixes (log `.../pm-workflow/maven-2026-12-14-224555.log`, 91%+ new-code coverage on Sonar); CI build (25)/(27), integration tests, dependency review and Sonar all green on PR head `ef6f8baa3`. A full-repo module-tests run had 3 unrelated environment-dependent `pm-provider-git` SSH-signing failures (log `.../default/maven-2026-12-14-223519.log`), not caused by this diff.
- **Sonar — met.** Read at PR head `ef6f8baa3`: `count_status: confirmed`, 0 open new-code issues, 0 hotspots, quality gate `OK` (new coverage 90.8%, duplication 1.5%).

## 2. Personas and skills

- Persona `persona-implementer` applied for production code; `persona-module-tester` for tests; `persona-code-reviewer` for self-review and CodeRabbit thread triage. The sub-agent loaded `persona-code-reviewer` as a standard.
- Skills read before work: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `javadoc`, `pm-dev-java-cui:cui-testing`, `cui-logging`. Each deliverable's declared `Skills:` set is the same six tools (`java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`) and `Persona: implementer`.
- Surface delta (undeclared): `PlanFollow.java`, ADR `workflow-epic/006`, `pm-workflow/src/test/resources/generated-builder-refusal-exceptions.txt`, and the follow overload in `PlanSettingsChange.java`; skills added: none (same domain skills).

## 3. Hypotheses

- EpicSettingsSource/defaults keys: confirmed (`EffectiveConfigKeys.java:161-164`, defaults in `local-config.schema.json:134-143`; `EpicHeader.withSettings` at `EpicHeader.java:108`; `EpicHeaderStore.update` at `EpicHeaderStore.java:146`).
- Wait reason `lock` caller-supplied: confirmed from specification (reason named, no primitive; `EpicLaunchability.Facts.lockedPlanIds`).
- Footprint answer shape as value input: confirmed as value port (`EpicAdmission.Footprint` resolved/unresolvedFootprint).
- Outcome predicates handed in as values: confirmed (`EpicNextWork` predicate map; no edges).
- Outcome table single owner: confirmed (`EpicPlanFollow` exhaustive switch; completeness test).
- Parse state as value input: confirmed (`EpicLaunchability.ClaimSectionState`, `EpicRowSourceRead`).

## 4. Findings

- Self-review round 1 (sub-agent): blockers fixed in commits `23d790a2f` and `b279e9a61`: missing `epic-row.md` file write, archive outcomes reachable while archiving + nextPlan archive guard, held-row unreadable exemption, settings-act bounds, pausing/paused overlap comparison, auto-off launchable report scope, draining activity, bounded inbox summary, terminal-row overwrite guard, pause cleanup order, docs false statements. Left open: durable in-transaction/post-commit follow intent for plan acts and settings, deferred engine `PAUSED` follow seam, synchronous `ReportSink` calls before caller commit, several minor test-quality/parameterization suggestions.
- CodeRabbit review at `0241daa46` (qualifying review): 7 inline threads, all replied and resolved: `EpicNextWork` selection consumption (fixed `b279e9a61`), `LEDGER_UNLANDED` archive outcome (fixed `b279e9a61`), bounded summary (fixed `b279e9a61`), `EpicRowSourceRead` held exemption (fixed `b279e9a61`); `PlanSettingsChange` post-commit follow, deferred `PAUSED` pause-point delivery and follow-failure retry/cleanup (stated reasons: owned by plan-act transaction/engine follow-up; recorded open). `review-gate` on merge head: `merge_allowed: true`, 0 unresolved threads, 0 body findings. Sourcery refused on diff-size limit (>150 000 characters; optional reviewer).

## 5. Reviewers

- `coderabbit` (required, quota_limited=true, review_complete_after_handling=true): triggered `@coderabbitai review` at 22:03 on `23d790a2f`; reviewed head `0241daa46` with marker `final_review_risk_coverage` (`sourceCommitId=coveredCommitId=0241daa46`, `kind=reviewed`, merge risk high); 7 threads handled/replied/resolved; no re-trigger after later heads (done exemption verified by `review-gate --required-reviewer coderabbit`, merge_allowed true). Review coverage comment updated for `0241daa46`; later heads `37a1664f2`, `b279e9a61`, merge `ef6f8baa3` carry the same handled table, findings cleared and clean review-gate.
- `sourcery` (optional, quota_limited=true): triggered `@sourcery-ai review`; refused "larger than the review limit of 150,000 diff characters" (size quota, no qualifying review); optional, did not gate merge.

## 6. Operator questions

None asked; no question-tool call was made. Free-text operator messages: none beyond the initial task instruction.

## 7. Rule check

- `guard: none on this harness (unenforced)` — no guard log line exists and none is claimed.
- Own rule breaks: two shell `grep` commands were used for file inspection (instead of the Grep tool) — one while counting `createMock` uses and one checking the removed `PM-WATCH-DISP-59` anchor. Base-sha evidence used the sanctioned detached worktree, copied the five test files with `cp`, removed them and the owner marker with `rm`, and removed the worktree with `git worktree remove` (no force).
- No `git restore`, `git stash`, `git checkout --`, rebase, force push, `gh`/`glab`, direct build wrappers, or inline Python. Builds used `maven run` through the executor (targeted `-pl pm-workflow -am` per the spec's per-module instruction). Temporary files only under `.plan/temp/` and the CI body slot.
- Restarts/killed sub-agents/re-dispatch: one self-review sub-agent dispatched; no restart, no killed agent, no re-dispatch. One sequential build-server retry not needed; no launch-fault or killed job.
- Spec read facts: `spec_source=ledger_worktree`, `spec_differ=true`. Executor skew: `match` verdict recorded at start; later resolves reported `0.1.2268` and `executor_in_worktree: absent` after cleanup.

## 8. Build server

- Setup preflight: `down` with reason `unreachable` (registered=true). Every build resolved in-process fallback: `[BUILD-SERVER] resolved build (requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback)`. Count: 16 build invocations, all `in_process_fallback`; fallbacks were the default `auto` routing degrading with reason `unreachable`, no launch-fault retry, no `directory_busy`, no killed job. No `runtime_stamp_reason` was supplied by resolve; `plugin_version=unknown`.

## 9. Residue

- Owed outside: the `PUT …/auto` and `PUT …/settings` routes, epic resource/actions, report registrations and `epic.pmwf`/`source-epic-row` unit text to `plan-marshall-mcp`; the `plan-marshall-documentation` PR correcting PM-WF-15; `PLAN-CL-59` `EpicSettingsStore` implements the port when it lands; `PLAN-CL-77` calls `onRevision`.
- Open follow-ups from review: durable post-commit follow intent for plan acts/settings, deferred pause-point `PAUSED` follow in the engine, post-commit report emission seam for `EpicNextWork`, and minor test parameterization/generator suggestions.
- Base evidence worktree removed and clean; branch local/remote ref pruned; main checkout pulled to merge commit `f475d85198f26372e66fcac75df8a88b30f75f7d`; no cleanup owed.
