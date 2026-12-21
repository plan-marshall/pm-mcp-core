envelope_version=1
sender_type=plan
sender_id=rb-cl-98-shared-leftovers-three
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T01:22:56Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-98-shared-leftovers-three
epic=pm-mcp-core-closure
pr=#1130
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=1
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

Standing rules read: s5 (2026-12-17); rules R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20 applied. Spec source: ledger_worktree (no spec_differ). Executor skew: match (executor 0.1.2304, lane 0.1.2304). Skills read for the deliverables: pm-dev-java:java-core, java-null-safety, java-javadoc, java-security, java-lombok; pm-dev-java-cui:cui-logging, cui-http, cui-http-testing, cui-testing; pm-dev-java:junit-core; pm-documents:ref-asciidoc, ref-documentation.

# Landing Report: PLAN-CL-98 shared leftovers three (PR #1130, merged)

## 1. Deliverables

The PR body's Test evidence section is the surviving record once the branch is gone. Every deliverable's tests ran green in the final targeted/CI runs, but the Done-when clauses that require a failing run at a base SHA or one mutation per test were not captured; those clauses are reported not met as written / not evidenced, so only D3 counts as fully met.

- D1 speech: not met as written; tests for stderr removal (four paths), stalled provider body, consent-off and symlink refusal pass; `order: none` for the "fails at 4a85c8ef1" clauses (no base-SHA artifact captured); targeted green at head.
- D2 ssh-agent/providers: not met as written; socket/real `ssh -G`/byte-preservation tests pass; `order: none` for the one-mutation-per-test clause (no mutation-after artifacts); targeted green at head.
- D3 documents/shims: met; documents corrected, shims removed, callers compile, one `ProjectEnrolment` constructor remains; `order: none` (compile and document checks, no base-SHA failing artifact).
- D4 egress/read set: not met as written; egress/read-set/proxy/self-check/drain/refusal tests pass, including the record-mode 65th-host concurrency regression; `order: none` for the per-test mutation/base-SHA clauses; proxy-start-failure lease-release test not built.
- D5 register/profile: not met as written; register rows, drift-pin message, surrogate-bound tests and docs pass; `order: none` for the surrogate "fails at 4a85c8ef1" clause (the guard already existed at base).
- D6 timeline/ended work: not met as written; timeline identity/order, 101-tie history, hold-close stability and EndedWork cursor/tombstone tests pass; `order: none` for the "fails at 03cb0ef0d" clauses.
- D7 running work: not met as written; port read/refusal, empty-project, kind/null validation, order and register-row tests pass; `order: none` for the "fails at 03cb0ef0d" clauses.
- D8 operator/events/overdue: not met as written; scope/unavailable-kind aggregation, workspace setup once, synchronized event stream/close/reset, overdue own-cause fallback and retireVanished tests pass; `order: none` for the "fails at 03cb0ef0d" clauses.

Per-head runs recorded: local targeted suites green at 1bdc400b9, 2b880d0d9, fdd98691b (93 tests), d1436eb2a (297 tests including HandWrittenDoubleScanTest and AssertionMessageScanTest), 7be995027 (CatchAuditAdrTest) and 25bf55447 (44 tests); CI Maven/integration tests green at 1bdc400b9, 2b880d0d9 and 25bf55447 (earlier intermediate heads failed on the hand-written-double scan, CatchAuditAdr row and a transient Maven Central 429, then were fixed/re-run). Final CI at 25bf55447: build (25) and build (27) SUCCESS, integration-tests SUCCESS, SonarCloud Code Analysis SUCCESS.

## 2. Personas and skills

Implementer persona for D1, D2, D4, D5, D6, D7, D8; documenter persona for D3. Domain skills per deliverable were those named in the spec; `skills added: none` (no surface-drift addition). The list of loaded skills is in the header and in the progress file.

## 3. Hypotheses

- D1 whisper.cpp real local transcription run: not verified at head (owed outside per spec); no code claim changed.
- ScopeEventStream concurrent access: concurrent publish/resume tests pass; the harness-side wiring remains owed outside.

## 4. Findings

- Self-review (persona-code-reviewer, round 1): workspace setup contribution restored, NeedsOperator/PlanNeedsOperator/ScopeEventStream/OverdueActs/ADR docs corrected, record-mode pre-connect check tightened, ADR 035 catch rows re-derived, Sonar issues fixed. Residual open self-review items: exact per-source scope composition remains kind-filtered, `resume()` reset sequence behavior was not fully reworked, and the D4 lease-release-on-proxy-start-failure test was not built; self-review is therefore recorded budget-exhausted and those limits are also stated in section 9.
- CI findings: assertion-message violations fixed; CatchAuditAdrTest (ADR 035) lines re-derived twice; HandWrittenDoubleScanTest violations fixed by using EasyMock connectors; a transient Maven Central 429 failure was re-run to green. All three are reflected in commits fdd98691b, d1436eb2a, 7be995027 and 25bf55447.
- PR comments: CodeRabbit first review (assessment 6432897439, head 1bdc400b9, 15 inline threads) — all 15 fixed, replied and resolved in fdd98691b. CodeRabbit second review (6433266351, head fdd98691b, 2 inline threads plus review-body additional comments) — fixed in d1436eb2a; additional comments addressed by the same commit (generator-backed test data, EasyMock test doubles, ownership derivation, raw-span providers preservation with noncompact fixture, close-waits-handlers/runner snapshot, ProjectDetail project-local boundary, docs anchor/Javadoc wording, derived engine-socket set, valid/invalid proxy URL parameterization). The remaining old review-body unverified items (SpeechProviderClient same-origin redirect deadline question, runtime-job/036 wording question) are recorded here as unresolved/unverified rather than silently dropped.
- Sonar: after d1436eb2a the new-code read showed three issues (java:S6126, java:S7467, java:S3824); fixed in 25bf55447; final read at 25bf55447: 0 open new issues, quality gate ok; `review-gate` at 25bf55447: merge_allowed true (0 unresolved threads, 0 review-body findings).

## 5. Reviewers

- coderabbit (required): triggered 17:20Z, 18:51Z, 20:22Z and 21:53Z; refused on quota until the review arrived at 22:32:50Z on 1bdc400b9 (formal review, marker `final_review_risk_coverage` kind=reviewed coveredCommitId=1bdc400b9) and a second review at 23:53:37Z on fdd98691b. All findings handled; resolve marks `review_complete_after_handling=true`, so later heads required no re-trigger; the runbook gate confirms the qualifying review and clean threads. Current head at merge: 25bf55447.
- sourcery (optional): triggered 17:20:45Z; refused, monthly OSS quota exhausted until 2027-01-01.

## 6. Operator questions

None asked (no question-tool calls). Free-text operator messages: "re-create pr" (PR #1124 closed, PR #1130 opened from the same branch) and "rebase / resolve" (origin/main merged into the branch, OverdueWaitDetector conflict resolved).

## 7. Rule check

- guard: none on this harness (unenforced).
- spec read: spec_source=ledger_worktree; no spec_differ; executor-skew match.
- Rule breaks by this run: earlier shell use included an inline Python rewrite of ADR 035 rows and shell read/file commands contrary to the file-tool convention; later edits used the file tools. No guard refusal occurred (no guard log on this harness).
- Workflow rules: branches/worktrees removed only through the sanctioned prune/remove sequence; the main checkout was updated only through `git-workflow switch-and-pull`; merge went through the platform merge queue.

## 8. Build server

Setup preflight reported the build server down (unreachable); local builds used `in_process_fallback` (requested=auto, resolved=in_process, reason=unreachable). CI builds ran on GitHub Actions.

## 9. Residue

PR #1130 is merged (merge commit cb1013a73e7ceca9ee2e5121b05b7067f1a14dd4), worktree removed, local and remote feature branch pruned, main checked out at the merge commit; cleanup_owed=false. Remaining evidence limits: base-SHA failing artifacts and per-test mutation-after artifacts were not captured, the D4 proxy-start-failure lease-release test was not built, and the two unverified review-body items named in section 4 stay open as residual questions; no further code changes are outstanding from this lane.
