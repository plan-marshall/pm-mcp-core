envelope_version=1
sender_type=plan
sender_id=rb-cl-27-runtime-control
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T10:34:57Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-27-runtime-control
epic=pm-mcp-core-closure
pr=#953
merge_state=open
cleanup_owed=false
deliverables_total=6
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:open,merge:open
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=8
step.sonar-roundtrip.open_issue_rules=java:S1612,java:S6213,java:S6878,java:S7467
```

guard: none on this harness (unenforced)

# PLAN-CL-27 landing (stopped before merge, blocked)

Standing rules: s2, R02 R03 R04 R06 R07 R08 R10 R11 R12 R13 R14 R16 R18 R19 R20.

Branch `feature/cl-27-runtime-control`, PR #953, head `a8ec8a1bb`. CI was green on `0a2d0c25b` (Sonar gate passed); a Sonar-cleanup commit `a8ec8a1bb` was pushed, so CI and Sonar are pending for the current head and not yet read green.

Blocked on the required reviewer: CodeRabbit is rate-limited ("Review limit reached", 6 comments, no formal review) and `review-gate --required-reviewer coderabbit` answers `required_review_missing`. Per §6 step 7 the quota policy has not been spent (90-minute wait and escalated trigger not done), so no operator permission to merge was asked or obtained. Sonar open-findings read on `0a2d0c25b` was 8 (after the first cleanup commit); the remaining 8 were fixed in `a8ec8a1bb` and need a fresh read. The quality gate passed on `0a2d0c25b` (SonarCloud gate SUCCESS).

Deliverables: D1 lifecycle/version (commit dfa3cdecf, 4751d0347), D2 drain/ask/withdraw (93dbf7e7e), D3 restart (1bd3500ba; open self-review item: idempotence is per RuntimeRestart instance and its IOException path is lossy), D4 operator acts (e8c176434), D5 responsiveness/docs (64cfb4040), D6 ADR/suppression reasons (136833827), plus fixes 0a2d0c25b and a8ec8a1bb. Base-sha evidence used detached worktree `cl-27-runtime-control-base` at `820d9a5c`, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-100246.log`; base tree removed cleanly. Local gates: pre-commit (`maven-2026-12-15-094426.log`), `-Pcoverage` 12394 tests (`maven-2026-12-15-095343.log`), `-Pintegration-tests` 44 tests (`maven-2026-12-15-095818.log`), targeted tests through `maven-2026-12-15-103357.log`.

Self-review subagent findings: fixed the withdrawal race, the old-drain cleanup race, the lifecycle race/state, the S3776/S3077/S2637/S1192/S6213/S6878/S7467/S1612/S125/S2147/S1130 Sonar findings, and stale ADR/spec/guide statements (035 lines, cutNow phase, DrainParticipant row, RuntimeLifecycle Javadoc). Still open from self-review: interrupted awaitQuiet helper is not joined before later phases; RuntimeRestart idempotence is per instance and lossy on IOException; PM-WATCH-RUN-9 has no web-listener test in this repository (assembly owed); "tasks offered again" for stop now and "no second successor from a repeated operator ask" are not directly proven by a named test; commit history splits D1/D2 loosely and does not show tests-first.

Rule check: guard none (unenforced). One `git grep` via shell (forbidden file search) and base-evidence preparation used shell `cp`/`mkdir`/`rm`; one `git add -u`; targeted test commands used raw maven args rather than resolved canonical build commands; one pre-commit rewrite commit. Spec source `ledger_worktree`, spec_differ not set; executor-skew match. Operator questions: none asked. Mailbox: state `no_mailbox`, never_delivered on all three reads.
