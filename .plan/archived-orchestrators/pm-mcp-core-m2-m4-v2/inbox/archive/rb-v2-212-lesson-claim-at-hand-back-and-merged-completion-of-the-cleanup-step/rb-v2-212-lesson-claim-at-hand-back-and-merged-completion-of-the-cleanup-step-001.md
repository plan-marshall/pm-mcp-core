envelope_version=1
sender_type=plan
sender_id=rb-v2-212-lesson-claim-at-hand-back-and-merged-completion-of-the-cleanup-step
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-29T01:03:39Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-212-lesson-claim-at-hand-back-and-merged-completion-of-the-cleanup-step
epic=pm-mcp-core-m2-m4-v2
pr=#657
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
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

Standing rules: r7 (2026-11-10), R02, R05, R06, R08, R10, R11, R13, R14, R18, R19, R20 (R12: no log message was added).

PLAN-V2-212 landed as PR #657, merge commit `c3ce90f5f4a46dc4591e14d5cc6cdd9764442c67`. A plan that ended `handed_back` now has its lesson retired `applied` when the epic queue observes its pull request merged, and `INV-FIN-6` holds `merged` and `pr_merged` alike.

# Report

## 1. Deliverables

**D1 — The failing tests first (R10). met.** Commits `bb1a7b26`, `c8f14c67`, `a09b1d34`, `257b8b04`.
- Done-when 1a (an unclaimed lesson is retired `applied`, the same plan's claim acts as before, another plan's claim still refuses) — `test-first`. `LessonClaimTest.afterRelease`, `otherStates(State)[1]`, `otherStatesByB(State)[1]`; failing run `bb1a7b26`, job `a1b272e72bb646da93eb8c2ea0983bf7`, build log `pm-core/maven-2026-11-28-192434.log` (49 run, 3 failed, `Unavailable` instead of `Retired`); green at `fc52ac08` (job `13417e0554084a5f801d9be7e889dd98`). A `mutation-after` run at `c8f14c67` reverted the guard and reproduced the same three failures (job `ec025b1436a94efc86f78df04d6358a8`); restored afterwards, `git status --porcelain` empty.
- Done-when 1b (a `pr_merged` transition that skips the cleanup is reported; one that completes it passes beside `merged`; an edge into a delivery terminal outside `finalize.archive-plan` is still reported) — `mutation-after`. `CompiledInvariantsTest.prMergedWithoutTheCleanupIsReported`; reverting the widening at `c8f14c67` gave 142 run / 1 failed (job `d78093ff1ccb435d859e7388bd3b5ed5`); green with the widening. `prMergedWithTheCleanupPasses` and `deliveryTerminalOutsideTheArchivePlan` are green throughout.
- Done-when 2 (a lesson claimed by another plan is still refused) — green at `fc52ac08` and `b85fc3b2`.
- Done-when 3 (no other behaviour changes) — the other lesson ends and the other invariants keep their tests; the module run is green.
- Done-when 4 (`verify -Ppre-commit` and `verify -pl pm-core,pm-workflow -am` green) — `verify -Ppre-commit -pl pm-core,pm-workflow -am` green at `fc52ac08` (job `f32d5f6838cb421190625b0cf13c1882`); full `verify` green at `fc52ac08` (job `8a4cf094de1447d7a1885ec046ee84b6`), at the merge head `b85fc3b2` (job `0cda2b5fe8974deda95add34519a185e`, after one flake in `pm-runtime` `LspClientTest.timeout`/`stubborn` in a module this plan does not touch, passing on the re-run) and green again on the same head through CI.
- Done-when 5 (the open Sonar issues are fixed or dismissed) — one measured finding, fixed; final read `0` at `b85fc3b2`.
Per-head test runs on pushed heads: `257b8b04` scoped `verify` (job `f313e7f86466443190f7c75c1dc2182e`), `b85fc3b2` full `verify` (job `0cda2b5fe8974deda95add34519a185e`) and CI `build` (run `46205814396`).

**D2 — The changes. met.** Commit `1fdabee4`. `LessonStore.endClaimApplied` acts on an unclaimed lesson and on the plan's own claim, refuses another plan's claim and a retired lesson, and its Javadoc and class comment say so; `FinalizeInvariants` holds `INV-FIN-6` over `MERGE_OUTCOMES = {merged, pr_merged}` and names the outcome in its message. Decision recorded: the specification names the gate-entry outcome `pr_merged` (`workflow-dsl/03:314,319`; `state-catalogue/07:41`), so the invariant was widened rather than the outcome renamed.

**D3 — The documents. met.** Commits `468cb52e`, `fc52ac08`. `core-store.adoc` states the unclaimed end; `workflow-verify.adoc` states INV-FIN-6 over both outcomes other than `finalize.archive-plan`; ADR core-store/076 carries its stamp; the two specification sentences the change proved wrong (`store-schemas/10:83`, `workflow-dsl/04:246`) were corrected (R05).

## 2. Personas and skills

- D1: `persona-module-tester`; declared skills `pm-dev-java:junit-core`, `pm-dev-java:java-core`, `pm-dev-java-cui:cui-testing` (read).
- D2: `persona-implementer`; declared skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc` (read).
- D3: `persona-documenter`; declared skills `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc` (read).
- Self-review: `persona-code-reviewer` (two rounds).
- skills added: none. The diff also touches `UnitFixtures`, `ProjectUnitLoaderTest`, `plan-template-fixture.pmwf` (mutation anchors and Rule 2 after `pr_merged`) and the two specification parts (R05 correction); no domain skill beyond those above applies.

## 3. Hypotheses

- `LessonStore.endClaimApplied` refuses an unclaimed lesson — **confirmed**, `LessonStore.java:559-561` at the base (now `:563-566`).
- The specification completes `default:branch-cleanup` `done` on the gate-entry outcome `pr_merged` and does not rename it `merged` — **confirmed**, `doc/specification/workflow-dsl/03-reference-excerpt.adoc:314,319` and `state-catalogue/07-plan-finalize-merge-post-run.adoc:41`.
- The release at a hand-back is the lesson store's existing `release` and the epic queue's pass calls it — **confirmed**, `LessonStore.java:504` (`release`) and `doc/plans/epic-auto.adoc:21,36`.
- Verify-first: `store-schemas/10-job-and-lesson-records.adoc:82` authorizes the retire-`applied` end "provided the lesson is unclaimed or still claimed by that plan" — the guard was allowed to change; line 83 was corrected in the same PR.

## 4. Findings

- Self-review round 1: F1 the `store-schemas/10:83` sentence was false for the unclaimed end — fixed; F2 `workflow-verify.adoc` said the completions run "off" `finalize.archive-plan` (reversed) — fixed; F3 the `workflow-dsl/04` INV-FIN-6 row omitted `pr_merged` — fixed; F4 the fixture puts `pr_merged` on the shared `test.merge` primitive rather than a dedicated gate-entry enum — declined: a new outcome enum would enter the ADR 026 hand-written-double baseline, which needs that ADR amended; names and the fixture comment were aligned, and the guard is outcome-based; F5 the unclaimed assertions did not prove the verdict — fixed.
- Self-review round 2: F1, F2, F4, F5 closed; F3 residual (the row also names `local_only` and `pass_hand_back`, which the check does not enforce — pre-existing) remains out of scope and is named in §9.
- Sonar: `AaIkQoseFOi3gF4oPlTu` (`java:S6126`, `CompiledInvariantsTest:214`) — fixed in `257b8b04` (one named constant).
- CI: no finding; the first merge-head `verify` failed in `pm-runtime` `LspClientTest.timeout`/`stubborn` (not a touched module; the same classes passed on this head at `fc52ac08`), re-run green.
- PR comments: seven issue comments, none a finding — two Sourcery quota notices, the CodeRabbit trigger, the CodeRabbit summary ("No actionable comments were generated"), the CodeRabbit "already reviewed" reply, and the SonarQube quality-gate pass.

## 5. Reviewers

| Reviewer | Required | Result | Head | History |
|---|---|---|---|---|
| coderabbit | yes (`quota_limited`, `review_complete_after_handling`) | reviewed | `fc52ac08` | triggered `@coderabbitai review` at 22:06; marker `final_review_risk_coverage` names `sourceCommitId`/`coveredCommitId` `fc52ac08`, `kind=reviewed`, "No actionable comments"; the exemption holds for the later heads, so no re-trigger after `257b8b04`/`b85fc3b2` |
| sourcery | no (`quota_limited`) | refused | — | triggered at 22:06; refused on its 250,000-character budget ("request another review in 1 day and 16 hours"); optional, no merge gate |

Standing review authorization: not needed — the required reviewer's own qualifying review is on record and every finding of it is handled.

## 6. Operator questions

none asked.

## 7. Rule check

guard: none on this harness (unenforced). The run's own breaks: two shell `ls` calls at the very start, when the file tools would not list the hidden `.plan` tree (`.plan` and `.plan/orchestrator`); no secret, config or environment file was read. All other reads used the file tools; every script ran through `python3 .plan/execute-script.py` (relative form, shell in the main checkout); every build used the resolved `maven` canonical; every CI call used `plan-marshall:tools-integration-ci:ci`; no `&&`, pipe, command substitution, heredoc or `sleep`; temp files only under `.plan/temp/` and the `ci` body slots; no edit outside the worktree; no `git stash`/`restore`/`checkout --`/`rebase`/forced push.

- `executor-skew`: `match`, executor and lane `0.1.2183` (the landing-time resolve reports executor `0.1.2184`).
- Spec read: `spec_source: ledger_worktree`; no `spec_differ` marker.
- Restarts/killed sub-agents: none; the self-review sub-agent was dispatched twice on the same session (rounds 1 and 2).
- Model switches: none (`deepseek-v4.1-flash/high` throughout).

## 8. Build server

Preflight at setup: `ready` (`registered: true`). Every build this run used the default routing: 14 builds, all `mechanism=daemon_longpoll` (job logs under the daemon's job-log directory), 0 `in_process_fallback`, 0 launch-fault retries, 0 killed jobs. No `runtime_stamp_reason` was carried.

## 9. Residue

- F3 residual: the `INV-FIN-6` row at `doc/specification/workflow-dsl/04-ast-node-model.adoc:246` also names `local_only` and `pass_hand_back`, which the check does not enforce. Pre-existing spec/code drift, out of this plan's scope; a follow-up plan is owed to the orchestrator.
- The out-of-scope observations of the self-review: `INV-FIN-5` still keys on `merged` only, and the name-keyed INV-FIN-6 would also catch `finalize.open-pr`'s `merged` route; both pre-date this diff and are named for a follow-up.
- The detached base worktree at `bc5c761d` reported `executor_in_worktree: absent`, so per the lane it was removed as not-evidence and no base-tree run was taken; the `test-first` evidence is the failing run at `bb1a7b26`, whose two production files are identical to `939578b6`/`bc5c761d`. `cleanup_owed=false`; the tree is gone.
- Sourcery's quota refusal is recorded above; it is optional.
