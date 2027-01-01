envelope_version=1
sender_type=plan
sender_id=rb-kit-20-a-registered-item-is-refused-when-it-changed
epic=pm-mcp-core-kit
kind=landing
created=2027-01-01T04:46:22Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-20-a-registered-item-is-refused-when-it-changed
epic=pm-mcp-core-kit
pr=#1374
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing report PLAN-KIT-20 (rb-kit-20-a-registered-item-is-refused-when-it-changed)

Merge: PR #1374 merged through the merge queue at `f0d884d3f508c65ed8d0683ab5189f1315ea4f6b` (merge group run 53087864583 success). Worktree removed, branch and remote ref pruned, main switched and pulled to the merge commit. The last pushed PR head was `61e0de7294e941f20e73e1db29ca4ae907cf102b`.

## 1. Deliverables

All six Done-whens are met; the PR body's **Test evidence** section carries the red/green order for each. Build/test runs on pushed heads: D1–D6 failing/passing commits as below; scoped `module-tests` runs on `545035b6a` (job 6b6234d005b14d3cb6b36fc5118273bb), `4be0aa2c6` (job ac666530ceaf45da9a263068e3fc658c), and the full 61e0de729 gates (`c3c95010e1dc4c98adfd9a9149d36755` quality-gate, `b98d2aa40ca1498887ea517c2724c6fd` verify, `ca41c5cd6cd24561aa9a58afd04afc7b` coverage, `d838f62b1aa64b5fb1d3d87eca9e4904` integration-tests).

- D1: met; tests `KitRegistryStoreTest` (`secondRefusalLeavesRevision`, `refusalKeepsTheOtherWritersEntry`, `refusalLosesTheNewPin`, `replacingItemStaysValid`) and `KitIntakeReAddTest`; order `test-first`; failing run commit `f14db3f8c` log `75fbb965cb5c470692f2a8dcab227424`; passed at `3a0154e51`.
- D2: met; tests `KitSkillReadTest`; order `test-first`; failing run commit `78a8258b4` log `bcb71309cba74a1e9b9cc47917f6bcd6`; passed at `44bb864e6`.
- D3: met; tests `KitToolComparisonTest`, `AuditEventTest.kitToolsChanged`; order `test-first`; failing run commit `54d17edcd` log `2f6d1a797603498aa734e8ec3b166015`; passed at `5200bd8eb`.
- D4: met; tests `InstallationDigestTest`, `UpstreamProgramPinTest`, `KitProgramRefusalTest`, `UpstreamRefusalTest`; order `test-first`; failing run commit `7a0bfcaf1` log `9d4bb74ac06c4f3d85f8cb228e1df6f3`; passed at `eeaf29b89`.
- D5: met; tests `KitNeedsOperatorTest`, `NeedsOperatorTest.kitRefusedCountsForMachineAndProject`, `NeedsOperatorSourceTest`; order `test-first`; failing run commit `53bc7206e` log `337808feeb1149a28e84a379d87fe5a0`; passed at `0cff32e6a`.
- D6: met; tests `UpstreamServerRegistryTest.leaderOutlivingSigkillIsFailed`, `exitingLeaderIsTerminated`; order `test-first`; failing run commit `73ffccb87` log `4d00954d4a254823afdae64ea7d9af10`; passed at `f00e12d8b`.

## 2. Personas and skills

- D1, D2, D3, D5: persona `persona-implementer`; D4: `persona-security-expert`; D6: `persona-implementer`.
- Skills named by the spec per deliverable: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:java-security` (D4 adds the security persona; D5 names the same minus lombok/javadoc as the spec lists). No skills were added for surface drift.

## 3. Hypotheses

- D3 confirmed: audit record factory only needs `AuditEvent` and no schema change because `event` is a free string, `pm-core/src/main/resources/de/planmarshall/core/store/audit-record.schema.json:18`.
- D1, D2, D4, D5, D6: no HYPOTHESIS in the spec (n/a).

## 4. Findings

- Self-review rounds 1–3: findings fixed in `419b7668b`, `7d8bdd7d4`, `0a40be882`, `599495e0a`, `bc873a272`, `74deb9349`; open: none.
- CodeRabbit first review: 11 inline threads and 3 review-body findings `outside-diff-1`, `additional-1`, `additional-2` fixed/disposed in `cd39ef5a9` and follow-ups in `2b8b2b9e1`; all threads replied with commit or reason and resolved.
- CodeRabbit later reviews: 5 findings on `0750e33d0` fixed in `850328dbb` (intent reconciliation, `Files.notExists`, source predicate, bounded child reads, restored fixture bytes); follow-up on readmission fixed in `545035b6a`; 6 findings fixed in `2f0e3f5f6`, `9a4f99ddd`, `641f03895`, `4be0aa2c6`, `273b88920` (refused override rollback, metadata errors, duplicate offered tools, promotion retry test, two-server failure test, import rewrites); all inline threads replied and resolved; final `review-gate`: 0 unresolved, 3 body findings handled, `merge_allowed: true`.
- Sonar: 28 findings from early analysis fixed; final read at `61e0de729` confirmed 0 open issues, 0 hotspots, quality gate OK (new coverage 83.8, duplication 0.0, ratings OK).
- CI: early pm-workflow snapshot/dependency failures on base resolved by main; one integration test run had a transient central.sonatype.com timeout and was rerun; final CI on `61e0de729` all checks SUCCESS (Maven Build both JDKs, Integration Tests, SonarCloud, Dependency Review, CodeRabbit skipped).
- PR comments: Sourcery refused (PR over 2,500 lines, optional skipped); CodeRabbit threads all resolved; no open finding.

## 5. Reviewers

- `coderabbit` (required, `quota_limited: true`, `review_complete_after_handling: true`): qualifying review on record covering `74deb9349` (marker `kind=reviewed`); triggered 2026-12-30T22:57Z, reviewed 2026-12-30T23:09Z; quota refusal at 00:10Z noted but no re-trigger obligation because the qualifying review exists; subsequent findings reviewed at `0750e33d0` and `61e0de729` and all handled; final heads reviewed/acknowledged, all threads resolved.
- `sourcery` (optional, `quota_limited: true`): refused at 2026-12-30T22:58Z because PR exceeds 2,500-line Open Source limit; skipped.

## 6. Operator questions

- One question asked when the merge gate was blocked by both the unrelated pm-workflow CI failures and a CodeRabbit thread-concern wording issue; options: "Stop blocked and report" / "Wait and retry"; free-text answer selected: "main is fixed now, continue". Free-text operator messages: "main is fixed now, continue".

## 7. Rule check

- `guard: none on this harness (unenforced)`; no guard log line was available/applicable at `.plan/temp/guard.log`.
- The run issued shell read/file operations outside the executor (`grep`, `sed`, `awk`, `cat`, `ls`, `find`, `head`, `tail`, `python3` read snippets, `git` commands) and used the delegated executor scripts for CI/Sonar/orchestrator/runbook operations; both are recorded here rather than as guarded refusals.
- Spec read at setup and landing: `spec_source: ledger_worktree`, `spec_differ: true` (main-checkout copy differed). `executor-skew`: `match` at re-read (`0.1.2360`/`0.1.2360` at setup, updated executor `0.1.2371`/`0.1.2371` later; final executor version `0.1.2371`).
- Every routed build used the default `auto` routing and resolved `daemon_longpoll`; no fallback remains. A few queued builds were cancelled while a stale worktree snapshot could have changed the result; no fallback was used.
- Commits carry `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; no PR body attribution footer was added.

## 8. Build server

- Setup preflight: `ready`; routing: all run builds used `daemon_longpoll` (`requested=auto, resolved=routed`), `in_process_fallback: 0`; no launch-fault retries. One early full package run exceeded its supervisory bound at 846s and was followed by scoped builds. Familiar killed/cancelled queued jobs during the long queue are recorded in the run progress file; all final gates on `61e0de729` completed successfully: quality-gate `c3c95010e1dc4c98adfd9a9149d36755`, verify `b98d2aa40ca1498887ea517c2724c6fd`, coverage `ca41c5cd6cd24561aa9a58afd04afc7b`, integration-tests `d838f62b1aa64b5fb1d3d87eca9e4904`. No `runtime_stamp_reason` was returned.

## 9. Residue

- Owed outside (documented in `doc/plans/owed-outside.adoc`): the relay's `KitToolComparison` call and `upstream_unavailable` end of running calls, the caller that serves `skill://pm/ext/`, and the operator act for `kit_refused` (`plan-marshall-mcp`).
- No worktree or branch cleanup remains (`cleanup_owed=false`); main checkout is on `f0d884d3f508c65ed8d0683ab5189f1315ea4f6b`.
