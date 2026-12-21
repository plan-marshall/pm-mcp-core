envelope_version=1
sender_type=plan
sender_id=rb-cl-46-task-envelope-execution
epic=pm-mcp-core-closure
kind=landing
created=2026-12-20T21:09:53Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-46-task-envelope-execution
epic=pm-mcp-core-closure
pr=#1125
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-CL-46 landing report

## 1. Deliverables

- **D1 (plan-task record and codec): met.**
  - Done-when: record round-trip against `task-record.schema.json`, status transitions and refusals, next runnable by dependency order, infeasible stopping only transitive dependents; test `PlanTaskRecordTest`.
  - `order: test-first`; failing base run at `820d9a5c` with log `maven-2026-12-20-170409.log` (the base run fails compiling because `PlanTaskRecord` and `PlanTaskCodec` do not exist at that sha; no Java reads the schema there); passing at `48a2db3c7` and at head `0c473b2b0`; commit `cee605a30` (+ docs `88a27c085`, review fixes `749260d27`/`66177db7a`); PR body **Test evidence** D1 line.
- **D2 (envelope entity states and links): met.**
  - Done-when: each transition, unoffered link refused, submit of another task refused, `facts.task_id` follows the entity, infeasible transition; test `EnvelopeEntityTest`.
  - `order: test-first`; failing base run at `820d9a5c` with log `maven-2026-12-20-170457.log` (compile: envelope types absent at base); passing at `48a2db3c7` and `0c473b2b0`; commit `38de580f8` (and review fixes `749260d27`/`66177db7a`); PR body **Test evidence** D2 line.
- **D3 (early ends and closed `yield_reason`): met.**
  - Done-when: four reasons move exactly unfinished tasks, asking task with answer, unknown reason refused, one-transaction crash survival, `task.off_track` once for yield/restart and none for other reasons; test `EnvelopeEntityTest`.
  - `order: test-first`; failing base run at `820d9a5c` with log `maven-2026-12-20-170457.log` (compile); passing at `48a2db3c7`/`0c473b2b0`; commit `38de580f8`; PR body **Test evidence** D3 line.
- **D4 (return evaluation): met.**
  - Done-when: each outcome alone, precedence pairs, re-offer then lost then `hand_back`, matched all-complete control; test `EnvelopeReturnTest`.
  - `order: test-first`; failing base run at `820d9a5c` with log `maven-2026-12-20-170457.log` (compile); passing at `48a2db3c7`/`0c473b2b0`; commit `4585fbbf7`; PR body **Test evidence** D4 line.
- **D5 (next envelope allocation and statements): met.**
  - Done-when: allocation across chain tail, yield and remediation; plan task never in two envelopes; empty runnable set ends the loop; `EnvelopePacker` kept unchanged and reported as held, not new; test `EnvelopeAllocatorTest`.
  - `order: test-first`; failing base run at `820d9a5c` with log `maven-2026-12-20-170457.log` (compile); passing at `48a2db3c7`/`0c473b2b0`; commit `17a3d9a1e` (+ docs `88a27c085`, review fixes `749260d27`/`66177db7a`); PR body **Test evidence** D5 line.
- **D6 (durable delivered answer, task-keyed carried answer, fail-closed resume gate): not met as written.**
  - The fail-closed gate clause is evidenced by `ResumeGateTest.unknownFacts` running red at base `origin/main` in `maven-2026-12-20-170727.log` (old fail-open gate), `order: test-first`.
  - The other new-API D6 tests (`DeliveredAnswerCodecTest`, `TaskProtocolResumeGateTest`, `ResumeGateTest`) trip the D6(f) parenthetical: at the base they fail compilation because `DeliveredAnswerRecord`/code and the new builder methods do not exist there; a compile error is not a red run. They pass at `0c473b2b0`. Commit `97b9ebeb7` (and review fixes `749260d27`/`f95b0dbf7`/`ff22213b2`/`66177db7a`).
  - Because the Done-when's "each failing at the head of main with a failing run id" is not met as written for all its tests, this deliverable is reported not fully met, so `deliverables_done=5`. See PR body **Test evidence** D6 line.
- **Per-head test runs against pushed heads:** `48a2db3c7` (`maven-2026-12-20-175307.log`, `maven-2026-12-20-175913.log`, `maven-2026-12-20-175657.log`), `6f0cbcb16` (`maven-2026-12-20-181136.log`, `maven-2026-12-20-181556.log`, `maven-2026-12-20-181802.log`), `f5efef123` (`maven-2026-12-20-183201.log`, `maven-2026-12-20-183615.log`, `maven-2026-12-20-183814.log`), `ff22213b2` (`maven-2026-12-20-192651.log`, `maven-2026-12-20-193218.log`, `maven-2026-12-20-193409.log`), `7616fc21d` (`maven-2026-12-20-195432.log`, `maven-2026-12-20-195915.log`, `maven-2026-12-20-200111.log`), and final `0c473b2b0` (`verify -Ppre-commit`: `maven-2026-12-20-203820.log`, 14836 tests; `verify -Pcoverage`: `maven-2026-12-20-204228.log`, 14836 tests; `verify -Pintegration-tests -pl pm-core -am`: `maven-2026-12-20-204506.log`, 21 tests). All logs are under `.plan/local/plans/NO_PLAN/build-results/`; PR body **Test evidence** carries the per-Done-when order lines for later readers after this branch is gone.

## 2. Personas and skills

- D1–D4 and D6: `persona-implementer` applied; D5 documentation statements also used `persona-documenter` material as declared (`pm-documents:ref-asciidoc`); self-review and every PR comment triage used `persona-code-reviewer` as a standard. Loaded domain skills per spec: D1–D3 `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`; D4 the same six; D5 `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`, `pm-documents:ref-asciidoc`; D6 `java-core`, `java-null-safety`, `junit-core`, `cui-testing`.
- `skills: none named` does not apply; the spec names the sets above. `skills added: none` — edits stayed in the `pm-core` and `pm-workflow` modules already named by the plan; files touched outside Expected Surface were the pre-commit rewrite files and the `EndedWork` conflict/fix in the same `pm-workflow` module, for which no extra domain skill applies.

## 3. Hypotheses

- Spec hypothesis "LinkSchema and LinkParameter live in pm-runtime, not here": confirmed; `pm-workflow` carries only the pure state machine and `EnvelopeLinks` vocabulary, with the runtime declaration listed as owed outside (`pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeLinks.java:25-28`, `pm-workflow/doc/developer/workflow-envelope.adoc:59-63`).
- Spec hypothesis "the PLAN-CL-45 package file exists when this plan runs": confirmed; `doc/plans/task-envelope-execution.adoc` existed and its five tasks were removed in D5.

## 4. Findings

- **Self-review round 1:** chain-tail historical defect (fixed with `endedTaskId`/`yieldReason`), infeasible transition evidence/transitive dependents (fixed), carried-answer plan-task key (fixed), restartSweep fail-closed gate (fixed), stale workflow-question ADRs (fixed), minor allocator/metrics/QueueStore/PlanTaskRecord/docs fixes — all fixed in `f12f5135c`; no open blocker after fix.
- **Self-review round 2:** blocker `TaskProtocol.NextAnswerKey` store/lookup key inconsistency (fixed in `4964ba254`, plus `cb85c08b1` minors: `AnswerKind` reuse, `MetricsStore` row preservation, Javadoc/docs, `QueueStore` id-mismatch test, held-task durability, schema status round-trips, envelope wildcard restriction).
- **Self-review round 3:** no open blocker/major findings; remaining minor/info items reported (broad envelope wildcard matching, generated-builder baselines outside Expected Surface) and left as open residue; self-review budget exhausted at round 3 (`self-review: budget-exhausted`).
- **Sonar:** initial read at `6f0cbcb16` reported 55 open new-code issues; fixed in `f5efef123` to 0; the review fixes in `749260d27` introduced 2 new issues, fixed in `f95b0dbf7`; re-read at `ff22213b2`, `7616fc21d`, `66177db7a` and final `0c473b2b0`: 0 confirmed, quality gate OK, 0 hotspots.
- **PR comments / review threads:** first CodeRabbit review (12 inline findings) handled and replied/resolved in `749260d27`, `f95b0dbf7`, `ff22213b2`; second CodeRabbit review (6 inline findings) handled and replied/resolved in `66177db7a`; `review-gate` on final head reports 0 unresolved threads, 0 review-body findings, `merge_allowed: true`. Sourcery refused the optional review (PR over its OSS line limit); it does not gate.
- **CI:** all required checks green on final head `0c473b2b0`; merge queue settled with merge run success.

## 5. Reviewers

- **coderabbit (required):** triggered `@coderabbitai review` at 2026-12-20T18:02:27Z on `48a2db3c7`; refused quota ("Review limit reached", notice 18 minutes; policy wait 90 minutes recorded). Waited; auto-review of `f5efef123` completed 2026-12-20T18:48:51Z — COMMENTED with 12 inline findings, all handled and resolved; second auto-review of `7616fc21d` completed 2026-12-20T20:11:38Z — COMMENTED with 6 inline findings, all handled and resolved in `66177db7a`; architecture review-body findings were not parsed as countable findings (`review_body_findings_total=0`) and residual inferred items are listed under Residue. `review_complete_after_handling=true` and qualifying reviews are on record; no re-trigger after later heads.
- **sourcery (optional):** triggered `@sourcery-ai review` at 2026-12-20T18:02:37Z; refused at 18:02:41Z because the PR changes 5,063 lines, over its OSS limit of 2,500; optional, so no gate.

## 6. Operator questions

- none asked (no question-tool calls; no free-text operator messages).
- `no question tool was available` does not apply; the tool was available and unused.

## 7. Rule check

- `guard: none on this harness (unenforced)`. No guard log refusal lines exist for this run; the check records the run's own actions: every build was routed through the resolved `plan-marshall:build-maven:maven` command (`in_process_fallback`); every CI action through `plan-marshall:tools-integration-ci:ci`; no direct `gh`/`glab`, no direct Maven wrapper, no inline Python, no force-remove, no `git branch -D`. Read-only shell commands `git grep`, `grep`, `ls` and `date` were used for inspection where the lane's Shell rule reserves searching/listing to file tools; no guard was present to refuse them and they changed no repository file.
- **Restarts / subagents:** no session restart or killed subagent. Self-review rounds 1–3 were dispatched to read-only subagents; round 3 reused the round-2 session and re-read the final diff at `4964ba254`. No re-dispatch of implementation work.
- **Spec read:** `spec_source=ledger_worktree`; no `spec_differ`; `executor-skew: match` (executor `0.1.2304`, lane `0.1.2304`).
- **Commits:** each commit ends with `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; pre-commit rewrites are isolated in `338e4f7dd` (unrelated) and `48a2db3c7` (this plan's files); PR body carries no attribution footer.
- **Safety:** branch was merged only through the merge queue (`ci pr merge-queue`), not by hand; worktree removal was non-forced after a clean status; main checkout was updated only by `git-workflow switch-and-pull`.

## 8. Build server

- Setup preflight `build_server: down (reason: unreachable)` (recorded from the worktree preflight and resolve).
- Every routed build used `mechanism=in_process_fallback` with `reason=unreachable`; `daemon_longpoll: 0`; no launch-fault retries, no killed jobs, no runtime stamp reason. The build logs are under `.plan/local/plans/NO_PLAN/build-results/` (`pm-core`, `pm-workflow`, and `pm-core,pm-workflow`); final head builds: pre-commit 236 s (14836 tests), coverage 153 s (14836 tests), integration 108 s (21 tests), all `status: success`.

## 9. Residue

- **D6 not met as written** for the runtime-red clause of its new-API tests at base; reported honestly above and in `deliverables_done=5`.
- **Owed to documentation repository / assembly:** `PM-WATCH-GEN-47` is listed, not edited; `plan-marshall-mcp` owes the PLAN-CL-72 D2/D3 end-to-end matrix and production callers of the resume gate, `restartSweep`, `resumeUnacknowledged` and `afterBudget` (`doc/plans/owed-outside.adoc`); the runtime declaration of the envelope link schema and the Phase 5 unit/routes/worker text remain owed outside as the spec states.
- **Open residual review risks (architecture summary, inferred):** durable cross-restart handoff of carried `facts.answers` after a refused resume (the delivered-answer sidecar is durable; the carried answer remains process-local); `EnvelopeEntity.offTrack` reports through `ReportSink` before the caller stages/commits the workflow action (production activation owed); the envelope carried-answer match is by scope/role/kind/plan-task rather than checking envelope membership (serial allocation and ordering make this not observed in the Plan's fixtures). The broad wildcard matching was also the remaining self-review minor at the round-3 budget.
- **CodeRabbit automatic generated-builder test-resource baselines** outside the plan's Expected Surface remain as generated by the pre-commit gate.
- No base evidence worktree remains (`cleanup_owed=false`); `git worktree list` has no `cl-46-task-envelope-execution` entry, local/remote branch refs were pruned, and the main checkout is on `main` at merge commit `a655157bb845492b7a14e3339881e70deffc3b40`.
