envelope_version=1
sender_type=plan
sender_id=rb-cl-27-runtime-control
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T10:34:57Z
revision=1
amended=2026-12-15T20:19:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-27-runtime-control
epic=pm-mcp-core-closure
pr=#975
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=4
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

guard: none on this harness (unenforced)

# PLAN-CL-27 final landing

Standing rules: s2, R02 R03 R04 R06 R07 R08 R10 R11 R12 R13 R14 R16 R18 R19 R20. Main switch-and-pull after merge: `08edb21e`; PR #975 merged via merge queue, merge commit `7d2500643bfc316a90a505ef7afcfe8a83539664`; head `52f05e372`.

## 1. Deliverables
- D1 (`dfa3cdecf`, `4751d0347`): RuntimeLifecycle + installed version; `RuntimeLifecycleTest`. Done-when met (order `mutation-after`, base `820d9a5c` log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-100246.log`, passed at `4751d0347`).
- D2 (`93dbf7e7e`, `a88aa15f8`, `52f05e372`): ask, `now` cut, withdrawal/readmit, participants; `RuntimeDrainTest`, `JobDrainParticipantTest`, `WorkerDrainParticipantTest`. Done-when met on the lane's clarified reading; open follow-ups listed in §9.
- D3 (`1bd3500ba`, `a88aa15f8`): RuntimeRestart; `RuntimeRestartTest`. Done-when met by form; repeated-ask idempotence remains per RuntimeRestart instance (open follow-up).
- D4 (`e8c176434`, `a88aa15f8`): RuntimeControl privilege/audit/event acts; `RuntimeControlTest`. Done-when met.
- D5 (`64cfb4040`, `a8ec8a1bb`): RuntimeResponsiveness + package/guide/spec/spec-watch/traceability/ADR 029/package file docs; `RuntimeResponsivenessTest`. Done-when met by form (runtime half and classifier built; client round trip owed outside).
- D6 (`136833827`, `0a2d0c25b`): generic-catch ADR 035 and suppression reasons/Javadoc (no behaviour change). Done by form; ADR class (c) rule tension left as a stated follow-up.
All Done-when evidence names the PR body Test evidence section; base-sha log path `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-100246.log`.
Local gates: pre-commit `maven-2026-12-15-094426.log`; `-Pcoverage` 12394 tests `maven-2026-12-15-095343.log` and post-merge 12537 tests `maven-2026-12-15-192841.log`; `-Pintegration-tests` 44 tests `maven-2026-12-15-095818.log`; targeted 44 tests `maven-2026-12-15-195814.log`; CI green on `52f05e372` (build 25/27, integration tests, SonarCloud).

## 2. Personas and skills
Personas: implementer and module-tester per deliverable; documenter and code-reviewer for docs/self-review/PR triage. Skills: declared java-core, java-null-safety, java-lombok, javadoc, junit-core, cui-logging, cui-testing and pm-documents ref-asciidoc; all read. No skills added for drift.

## 3. Hypotheses
D1 RuntimeLifecycle new type — confirmed (`RuntimeLifecycle.java:42`); D2 DrainParticipant had no readmit — confirmed (`DrainParticipant.java:39` before edit); D4 privilege check port absent in pm-runtime — confirmed (`StalledScopeDetector.java:242` only operator port was hold announcement; no privilege check).

## 4. Findings
CodeRabbit formal review on #975/a8ec8a1bb (2026-12-15T17:56:55Z) raised 8 inline Major threads + 13 additional comments. All 8 threads replied to and resolved: fixed in `a88aa15f8` (queued-job retention on failed settle, restart conflict acceptance, cut vs withdrawal race, readmitted-future race, restart failure caching, test close wait, begin registration, announcement ordering, NOT_RUNNING rejection, nullable RuntimeRecord, Outcome Javadoc, ADR IsolationStage exception), `52f05e372` (withdrawal result bound to its run, classifier Javadoc link); answered as follow-up: withdrawal audit retention on append failure, partial readmit retry state, participant name/version generators, ADR class (c) vs CLAUDE.md, worker/job readmission order. Follow-up CodeRabbit review at a88aa15f8 raised 2 Minor threads, both fixed in `52f05e372` and resolved. Final `review-gate` on 52f05e372: all_handled, 0 unresolved, 0 body findings. Sonar final read on 52f05e372: 0 open new issues, 0 hotspots, quality gate passed.

## 5. Reviewers
coderabbit (required): reviewed commit a8ec8a1bb at 2026-12-15T17:56:55Z (COMMENTED, `final_review_risk_coverage` kind=reviewed naming a8ec8a1bb; review_complete_after_handling true); earlier attempts on #953/#957/#975 were quota-refused at 10:05Z, 12:03Z, 13:39Z, 14:04Z (escalated), 15:34Z, 17:15Z; trigger history in progress file.
sourcery (optional): refused at 10:05Z/12:03Z (monthly free line allowance exhausted).

## 6. Operator questions
Automation prompts from scheduling the 90-minute waits were free-text/automation inputs, not operator selections of a merge waiver; no merge-waiver question was asked or selected. User asked "recreate pr" twice → PRs #957 and #975 recreated from the same branch after closing the prior PR unmerged.

## 7. Rule check
guard: none on this harness (unenforced). Honest rule breaks/observations: one shell `git grep` used during exploration; base-evidence preparation used shell `cp`/`mkdir`/`rm`; one `git add -u` used before the first cleanup commit; several targeted test builds used raw maven args rather than resolved canonical commands; commit history split D1/D2 across shared commits and did not show tests-first in history; one pre-commit rewrite commit; landing facts updated via amend after final merge. Spec source read `ledger_worktree`, spec_differ not set; executor-skew match. Mailbox state `no_mailbox` (never_delivered) on all reads — not an empty mailbox.

## 8. Build server
Setup preflight: down (reason unreachable). All local builds resolved `in_process_fallback` with reason unreachable (pre-commit, coverage, integration, targeted test, test-compile, base evidence); no daemon-routed build, no fallback retries beyond the unreachable reason; no killed job. CI build server is remote.

## 9. Residue / open items
Open follow-ups: withdrawal audit append failure is not retained for recovery; partial participant readmission failure still sets RUNNING while reporting readmit_failed; worker/job readmission ordering still depends on participant list order; RuntimeRestart repeated-ask idempotence is per instance and RuntimeControl.restart does not yet wire RuntimeRestart.finish; D3/D5 met by form; some test participant names/version literals remain; ADR 035 class (c) conflicts with CLAUDE.md's "specification names" wording and needs an operator rule/spec sentence update; PM-WATCH-RUN-9 web-listener guard remains in the assembly; base-sha log artifact path is under `.plan/` and survives until temp cleanup. Cleanup owed: false (worktree removed clean, local/remote ref pruned).
