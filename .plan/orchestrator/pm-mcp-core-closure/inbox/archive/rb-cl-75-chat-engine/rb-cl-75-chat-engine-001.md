envelope_version=1
sender_type=plan
sender_id=rb-cl-75-chat-engine
epic=pm-mcp-core-closure
kind=landing
created=2026-12-14T21:16:59Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-75-chat-engine
epic=pm-mcp-core-closure
pr=#930
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing: PLAN-CL-75 chat engine

PR #930 merged through the merge queue (`merge_commit_sha=9e7d36fe22c37aabd1f0b229b7e8dec6cde3002d`, merge-group run 49392647055 success). The head before the merge was 0293c4f7b.

## Deliverables

1. **The subject and the routing — met.** `ChatRoutingTest` (test-first, order `test-first`): failing at base 820d9a5c in `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-14-145816.log`; committed as 6995ff21a. The table test covers every subject and the matched unqualified/qualified control; the three disabled reasons are tested. Test evidence is recorded in the PR body's Test evidence section.
2. **The chat identity and the one-open-chat rule — met.** `ChatIdTest`, `ChatRecordStoreTest`, `ChatRecordSchemaParityTest` (order `test-first`): failing at base 820d9a5c in `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-14-150752.log`; committed as 6ed5c1b55. Grammar edge cases, unique minting, QuestionRecord.ChatReference refusals, second-open answering, one record per subject at the stated location, schema round-trip and parity are covered. Test evidence is in the PR body's Test evidence section.
3. **The chat states as primitives — met.** `ChatPrimitivesTest` (order `test-first`): failing at base 820d9a5c in `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-14-151215.log`; committed as 2125a99e1. Registration, closed outcomes and every outcome from a fixture (including the apply finding) are covered. Test evidence is in the PR body's Test evidence section.
4. **The unit contract called or hosted — met.** `ChatUnitContractTest` (order `test-first`): failing at base 820d9a5c in `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-14-152138.log`; committed as 56e543ac9. Called phase, hosted state/subject-position isolation, second hosted-chat refusal, designable-unit refusal, exact designable axis membership, declared exit interface and `chat-reply` read_only class are covered. Test evidence is in the PR body's Test evidence section.

Per-head verification evidence: pre-commit green at cfd3a8f86 (`maven-2026-12-14-182513.log`, 11654 tests), 9ab59350c (`maven-2026-12-14-193453.log`, 11796 tests), 1aad944f7 (`maven-2026-12-14-201451.log`, 11796 tests) and final merge head 0293c4f7b (`maven-2026-12-14-204640.log`, 11796 tests); coverage green at 0293c4f7b (`maven-2026-12-14-210040.log`, 11796 tests); pm-core integration tests green at 0293c4f7b (`maven-2026-12-14-210251.log`, 21 tests). Targeted test runs were green at cfd3a8f86 (`maven-2026-12-14-182418.log`, 456 tests), 9ab59350c (`maven-2026-12-14-193411.log`, 459 tests) and 1aad944f7 (`maven-2026-12-14-195949.log`, 22 tests).

## Personas and skills

Persona `persona-implementer` applied to all four deliverables. Skills read at setup: `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core`, `cui-testing`, `javadoc`, `ref-asciidoc`. Deliverable 1 named java-core, java-null-safety, java-lombok, junit-core, cui-testing, javadoc; deliverable 2 those plus ref-asciidoc; deliverable 3 java-core, java-null-safety, java-lombok, junit-core, cui-testing; deliverable 4 java-core, java-null-safety, junit-core, cui-testing, javadoc. No skills were added for surface drift beyond the named set.

## Hypotheses

- `workflow.chat` is the new package: confirmed (new `ChatSubject`, `ChatRouting`, `ChatUnitContract` in `pm-workflow/src/main/java/de/planmarshall/workflow/chat/`).
- The hosted-instance rule extends to chat without an engine change: confirmed by `ChatUnitContract.HostedChats` and its tests against the existing engine model (`ChatUnitContract.java:172-243`).
- The identifiers belong in `core.id`: confirmed (`ChatId`, `TurnId` in `pm-core/src/main/java/de/planmarshall/core/id/`).
- No store-schema section defined the chat record at the base: confirmed; the new `store-schemas/19-chat-records.adoc` and schema were added.
- The `chat-reply` task-kind carrier did not exist: confirmed; `RoleUse.DECLARED_CLASSES` carries it.
- The specification's routing seam exists: confirmed (`ModelCaller` and `QualificationLookup`).

## Findings

Self-review rounds 1–3: findings were fixed in 0a9d91bde, ebdb8d105 and the final rounds; round 3 reported no open findings. PR review findings from CodeRabbit's two reviews (5 inline + 21 additional in the first, 6 inline + 1 additional in the second) were all dispositioned: all were fixed in cfd3a8f86 or 9ab59350c except two declined as out of PLAN-CL-75 scope (the PLAN-CL-79 chat-worker/advisory-set refusal and the PLAN-CL-77/78 proposal payload), with the reasons posted in the threads. Threads were replied to and resolved. Sonar: 27 initial code smells and the 6.2% duplication were cleared in 0508e4a39/9226949e2; the three later test/store findings were cleared in 805a1719d and the FileLock S1481 finding in 1aad944f7. Final read at 0293c4f7b: 0 open issues, quality gate OK, coverage 85.5%, duplication 0.6%.

## Reviewers

- `coderabbit` (required, quota-limited, review_complete_after_handling): first trigger 16:19Z refused on quota (account limit, next included review in 35 minutes); waited 90 minutes per policy, re-triggered 17:59Z, review obtained at 9226949e2 (18:13Z) and a second review at 44bb2f5b0 (19:30Z). Every finding was handled; the qualifying review is on record; final head 0293c4f7b passed `review-gate` with `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`.
- `sourcery` (optional): triggered 16:19Z, refused because the PR exceeds its 150,000 diff-character review limit.

## Operator questions

none asked.

## Rule check

- `guard: none on this harness (unenforced)`; there was no guard log to read.
- `spec_source=ledger_worktree`, `spec_differ=true` (the ledger worktree spec was read; the main-checkout copy differed).
- `executor-skew`: match at setup (executor 0.1.2266, lane 0.1.2266); resolve re-run at landing reports executor 0.1.2268, plugin_version unknown.
- Own deviations recorded: read-only shell inspection (`rg`, `sed`, `ls`, `find`) and one `python3 -` helper were used outside the file tools; `rm -f` deleted the base-evidence owner marker; every build was routed through the executor script (no chained commands); no operator message or model switch occurred.
- Standing rules read: revision s2 (2026-12-11), rules R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.

## Build server

Setup preflight: `down (unreachable)`. Every build used `in_process_fallback` with reason `unreachable`; no `daemon_longpoll` build was used and no job was killed. The two local gate builds that hit the daemon supervisory bound were not used as evidence (targeted/coverage/integration runs replaced them); all listed gate evidence is from in-process fallback builds.

## Residue

None open. Both the active worktree and the base-evidence worktree were removed with `git worktree remove` after clean status checks; local and remote `feature/cl-75-chat-engine` refs were pruned; the main checkout is on `main` at merge commit 9e7d36fe22c37aabd1f0b229b7e8dec6cde3002d. The two review findings declined as out-of-scope remain later-plan work: PLAN-CL-79 (chat-worker advisory-set refusal) and PLAN-CL-77/78 (proposal window/payload). Sourcery's optional review remains refused on size.
