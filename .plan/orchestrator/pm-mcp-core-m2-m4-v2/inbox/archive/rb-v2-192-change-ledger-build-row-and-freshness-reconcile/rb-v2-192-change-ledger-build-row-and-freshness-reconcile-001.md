envelope_version=1
sender_type=plan
sender_id=rb-v2-192-change-ledger-build-row-and-freshness-reconcile
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T20:07:05Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-192-change-ledger-build-row-and-freshness-reconcile
epic=pm-mcp-core-m2-m4-v2
pr=#745
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

guard: none on this harness (unenforced)

# PLAN-V2-192 — landing

PR #745, merge commit `3a5bfefe861ef6b166f89cafc867625c5b20ccb0`, base `main`. Standing rules: r8 (2026-12-03), rules R02, R05, R06, R08, R10, R11, R13, R14, R18, R19, R20 (R13 binds). Spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ`); executor-skew `match` (0.1.2235).

## 1. Deliverables

Three deliverables, all met.

| Done-when | Verdict | Test | Order | Failing run | Commit |
|---|---|---|---|---|---|
| a build row carries `head`, the dirty paths, the test files with their diff digests and the failed-test identities, and reads back equal — fails at `e451ed04` | met | `ChangeLedgerTest.buildRowDerivedFacts`, `ChangeLedgerSchemaParityTest.buildRowMembers` | mutation-after | write block of the codec reverted; `06d2018c1f684b26bf847a9674a6f402.log`, 4 failures (`file-only:head/dirty_paths/test_files/failed_tests`; `buildRowDerivedFacts` 5 failures) | `55d0e2a9` |
| a stored row with `criterion` or `red_tests`, and a stored status with `freshness_reconcile`, are refused and named — fails at `e451ed04` | met (qualified) | `DeletedMemberRefusalTest` (`criterion`, `red_tests`), `WorkflowStatusCodecTest.refusedAsUnreadable[2]` | mutation-after | `freshness_reconcile` re-accepted as retained; `329c99235f1a42a388372d635f847d85.log`, 1 failure ("Expected StoreRefusal to be thrown, but nothing was thrown"). The **status half is the red**; the row half is a regression pin — the strict codec already refused undeclared fields at `e451ed04`, so it was never red. | `5607138` |
| `ChangeLedgerSchemaParityTest` is an exact member match — fails at `e451ed04` | met | `ChangeLedgerSchemaParityTest.recordMembers`, `commitRowMembers`, `buildRowMembers` | mutation-after | same `06d2018c...` run, three failures (`expected: <[]> but was: <[file-only:head/dirty_paths/test_files/failed_tests]>`) | `55d0e2a9` |
| every other kind (`change`, `commit`, `job`, `task_diff`, `baseline_red`) and `Expect`/`ExpectResult` read/write unchanged — holds at `e451ed04` | met | `ChangeLedgerTest` (`roundTrip`, `baselineRedRow`, `taskDiffRow`, `unavailable`), `ChangeLedgerRecordBuilderContractTest` | none | green in `verify` (13,723 tests) | `55d0e2a9` |

The base worktree at `e451ed04` reported `executor_in_worktree: absent` (generation wrote nothing; copy-from-main disabled for that caller), so it was removed and the `fails at e451ed04` clauses were proved `mutation-after` — the failing output came from reverting the committed fix, which the Evidence rule accepts.

Builds: `verify -Ppre-commit` green; `verify` green at `bffa342c` (13,717), `8626eb64` (13,723), `6277dda8` (13,723) and the final merge head `0f3defe7` (13,723); `verify -Pcoverage` green (13,717); `verify -Pintegration-tests -pl pm-core -am` green; `verify -pl pm-core -am` green (6,018). CI green on every pushed head (`84f17da`, `cd578206`, `4eb7c36`, `82d06f33`, `81d2e826`, `8626eb64`, `6277dda8`, `0f3defe7`); the coverage and integration runs were taken before the final test-only commits, whose CI runs repeated build and integration-tests green.

## 2. Personas and skills

- D1/D2: `persona-implementer`; tests through `persona-module-tester`; D1 skills `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `pm-dev-java-cui:cui-testing`; D2 `java-core`, `java-lombok`, `cui-testing`.
- D3: `persona-documenter`; skills `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`.
- Self-review: `persona-code-reviewer` (two rounds).
- `skills added: none` — no surface drift into another module.
- R19 surface delta: `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusInstanceVersionTest.java` changed because removing the `FreshnessReconcile` component changed the `WorkflowStatus` constructor arity; mechanically forced, no assertion changed, not named by Deliverables 2 or the Expected Surface.

## 3. Hypotheses

- HYPOTHESIS: the wire names `head`, `dirty_paths`, `test_files`, `failed_tests` — confirmed; absent before, now named at `doc/specification/store-schemas/04-epic-and-change-ledger.adoc:156`.
- HYPOTHESIS: a `kind == build` conditional (`allOf`) is needed — refuted; `change-ledger-record.schema.json:14-27` holds only the `worktree_sha` and `kind=commit` rules, and the build-only members carry description-only text.
- Claim 1 (OBSERVED): `criterion`/`red_tests` in the schema but not in the record — corroborated at head (then deleted).
- Claim 2 (OBSERVED): `freshness_reconcile` occurrences — contradicted and rescoped: it sat in `FreshnessReconcile.java`, `WorkflowStatusCodec.java:105`, `status.schema.json:357`, three tests, `core-store.adoc`, ADR 089, `Traceability.adoc`, `provider-git-primitive.adoc:299`; not in `WorkflowStatus.java` or ADR 088.

## 4. Findings

- Self-review round 1: one major (Done-when 2's row half is a regression pin, not a first-red; the status half is the red) and minors (the `test_files` description and ADR 093 wrongly named the freshness gate; the `ChangeLedgerCommitRowTest` references were wrongly dropped; a stale display name; untested `readTestFile` arms; `-Ppre-commit` not yet run). All fixed; round 2 clear.
- PR review threads (Sourcery + CodeRabbit): 18 threads, all resolved. Fixed: blank-path/schema divergence, builder-contract values, generator bypass, duplicated required-member list (now `ChangeLedgerCodec.TEST_FILE_REQUIRED` checked against the schema), test-file refusal arms. Answered with stated reasons: (a) old status/ledger shapes are refused and not migrated — R13 and the Done-when require it, no tolerant reader; (b) the build-row writer and the gate derivation are explicitly out of scope (owner `build-parsers-and-gate-honesty`); (c) `head` is SHA-1 like every commit id, SHA-256 object format is unsupported; (d) two refusal variants stay one table.
- Sonar: 5 `java:S5778` new-code smells in the new test lambdas, fixed with scoped suppressions; 0 open at the merge head.

## 5. Reviewers

- `coderabbit` (required; quota-limited; `review_complete_after_handling`): reviewed on record (COMMENTED on the first head; re-reviewed after the rate limit reset); its 2 minor findings handled. Rate-limited at points (`CodeRabbit NEUTRAL/skipping`), exempt from re-trigger on later heads by the done exemption.
- `sourcery` (optional; quota-limited): re-reviewed each pushed head; every finding triaged — the fixable ones fixed, the design-boundary ones answered with reasons. Quota policy not engaged (no refusal).
- No reviewer was skipped; no PR was merged without coderabbit's qualifying review.

## 6. Operator questions

none asked. No question-tool call was made in this run; no free-text operator permission was used.

## 7. Rule check

guard: none on this harness (unenforced). Read `{guard_log}`: no guard line exists for this run because nothing was enforced.

Deviations, counted from the run's own actions (not from a guard log):
- The base worktree at `e451ed04` was created, reported `executor_in_worktree: absent`, and removed; the failing runs were `mutation-after`, not `test-first` at that sha.
- Read-class shell file operations: a few `ls` and `grep` calls during reconnaissance at the start (directory listing and branch-prefix search), before the lane's file-tool discipline tightened; the remaining reads used the file tools.
- One mistaken `noop` follow-up was sent to the self-review sub-agent while it ran; it joined the existing run and changed nothing.
- Restarts/killed sub-agents: none. Re-dispatches: the self-review sub-agent was given a round-2 follow-up (same session).
- Model/effort: one model and variant throughout (`deepseek-v4.1-flash/high`); no switch.
- `spec_source: ledger_worktree`; no `spec_differ`; executor-skew `match` (source install).

## 8. Build server

Setup preflight: `ready`. Every build ran `daemon_longpoll`; no `in_process_fallback`, no launch-fault retry, no killed job. Builds: 2 test-compile attempts (the first caught the `WorkflowStatusInstanceVersionTest` arity), targeted module-tests rounds, 2 mutation-red runs, 3 quality-gate runs (the first caught the two assertion-message violations, the second the S5778 suppression), and 4 full `verify` runs plus coverage and the pm-core integration/verify runs. Routing: `auto`, executor present in the worktree. `runtime_stamp_reason`: none carried; `plugin_version` is `unknown`.

## 9. Residue

Nothing open. The PR body still says "all green at `bffa342c`" for the spec builds; the later heads were re-verified (`verify` at `0f3defe7`, 13,723 tests) and this landing carries the accurate facts. The base worktree at `e451ed04` was removed; no `cleanup_owed`.
