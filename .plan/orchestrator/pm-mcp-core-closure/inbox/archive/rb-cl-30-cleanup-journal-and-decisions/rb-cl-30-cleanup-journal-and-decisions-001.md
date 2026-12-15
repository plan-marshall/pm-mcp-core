envelope_version=1
sender_type=plan
sender_id=rb-cl-30-cleanup-journal-and-decisions
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T04:03:23Z

guard: none on this harness (unenforced)

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-30-cleanup-journal-and-decisions
epic=pm-mcp-core-closure
pr=#939
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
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

## Deliverables

All eight deliverables of the ledger-worktree spec (`spec_source=ledger_worktree`, `spec_differ=true`; merge of origin/main `f475d8519` at `49366fc17`) are met. Per-Done-when evidence and the base-failing run identifiers are in the PR #939 body's **Test evidence** section.

- D1 — met as written; order `test-first`; tests `CleanupEventCodecTest`, `CleanupEventSchemaParityTest`, `CleanupJournalTest`, `LockKeyTest`, `LockOrderTest`; failing run base `820d9a5c` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-212623.log`; commit `eaa1488e6` (with later review/self-review commits through `f58ea02b1`).
- D2 — met (normal second decision returns the first and appends nothing; the stopped-write repair extension restores missing kept events and is documented in ADR core-store/115, the guide and 12-machine-stores); order `test-first`; `CleanupDecisionsTest`; failing run base `820d9a5c` log `maven-2026-12-14-212623.log`; commit `097329c29`.
- D3 — met as written; order `test-first`; `RecurringWaiversTest`; failing run base `820d9a5c` log `maven-2026-12-14-212623.log`; commit `5c947a319`; later review commit `0e41b851f` adds project-scoped waiver identity to `AuditEvent` and `RecurringWaivers`.
- D4 — met as written; order `test-first`; `StoreResidueSweepTest` (`planAndEpicJobsKept`, `queueTaskStillListedByPlanKept`, `queueTaskStillListedByEpicKept`, `machineScopeRecordsRemoved`, `workspaceJobRecordRemovedWithOneAuditRecord`, `failingAuditSinkLeavesRecordsPresent`, `failingAuditSinkLeavesJobRecordPresent`); failing run head of main `a41cc6848` log `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-14-204821.log`; commit `83fba2a04`.
- D5 — met as written; order `test-first`; `SweepRunTest.applyRemovesExactlyListedItems`; failing run head of main `a41cc6848` log `maven-2026-12-14-204821.log`; commit `d76edd086`.
- D6 — met as written; order `test-first` for `DiskUseTest.symlinkedStore`/`unreadableParent` and `SweepRunTest.unmeasuredSizeIsUnavailable`, which failed at head of main `a41cc6848` in log `maven-2026-12-14-204821.log`; `applyCallsRetirementOnceAndMeasures` verifies the real `DiskUse` on the fixed head (it passed at base and is not claimed as base-failing); port `last()` and `MetricsRecorder` change verified by the final head gates; commit `d76edd086`.
- D7 — met as written; order `test-first`; `StoreResidueSweepTest.decisionLogWithoutId`, `idlessLineKeepsItsFactsDigest`, `retainedDecisionDigestsReachFixedPoint` and `FilesystemResidueSweepTest.excludesTheAuditIndexByName`; failing run head of main `a41cc6848` log `maven-2026-12-14-204821.log`; commit `83fba2a04`.
- D8 — met by form (documentation-only); order `none`; Javadoc, `SweepStep`, ADR runtime-start/027, ADR runtime-start/028 and runtime-start guide; commit `be0b50160`.
- Per-head test runs against pushed heads: `718a2f5db` targeted module-tests 363 tests; `05ae28627` targeted module-tests 26 tests; `952ec16be`, `0e41b851f`, `2b0958d69` and final `f58ea02b1` carried `verify -Ppre-commit`, `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` (final logs: `maven-2026-12-15-033254.log`, `maven-2026-12-15-033846.log`, `pm-core/maven-2026-12-15-034252.log`; final head 12,354 tests and 21 integration tests); test-compile is covered by those gates.
- Final head `f58ea02b1`: CI green (20 checks including build 25/27, integration-tests, SonarCloud Code Analysis, dependency-review); Sonar confirmed 0 open new-code issues and 0 hotspots, quality gate OK (new-code coverage 90.5%, duplication 0.6%); review-gate `merge_allowed=true`, `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`, reason `all_handled`.

## Personas and Skills

- Production code: `persona-implementer`; module/integration tests: `persona-module-tester` and `persona-integration-tester`; documentation: `persona-documenter` standards; every self-review round and PR triage: `persona-code-reviewer` as standards only.
- D1–D3 declared skills: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, plus `pm-documents:ref-asciidoc` for D1. D4–D8: `skills: none named`.
- Skills added for surface drift: none.

## Hypotheses

- D1 hypothesis: the job state names (`open`, `postponed`, `deleting`, `done`) are derived only from events — confirmed; `cleanup-event.schema.json` has no state member and the fold derives all four.
- D2/D3 carry no separate hypothesis in the spec; their tests build on the D1 fold and audit log.
- Re-read at main head: base reads at `820d9a5c` (D1–D3) and `a41cc6848` (D4–D7); merged origin/main `07c95b240` and later `f475d8519` (`49366fc17`), which also moved the cleanup ADR to core-store/115 to clear the 112 collision.

## Findings

- Self-review round 1 found ADR 112 collision (renamed 115), D5 selection/guard drift, duplicated pending-entry selectors, released-set/Failure-Modes/report documentation errors, weakened SweepRunTest assertions, missing job failing-sink/exact-count/EPIC tests, and D6 progress overclaim; fixed in `b6c495103`, `54aa3f324`, `8693ce08e`, `952ec16be`.
- Self-review round 2 confirmed those resolved and fixed remaining low documentation/test nits and evidence at `952ec16be`; no findings left open.
- CodeRabbit review on `05ae28627` (2026-12-15T01:00:27Z): 27 findings; 25 fixed in `6de1604b5`, schema-table derivation reasoned (byte-stable schema plus parity-test convention), project identity finding later implemented in `0e41b851f`; both threads replied and resolved.
- CodeRabbit review on `74f510108` (2026-12-15T02:27:19Z): 14 findings; release ordering/whole-list release, length bounds, job opening, empty-fold failure, project identity, pending-entry paths, Optional parameter, fixed-point digests, generated fixtures, enum-derived steps and job-age window fixed in `952ec16be`, `0e41b851f`, `f58ea02b1`; schema-table derivation reasoned; all 13 threads replied and resolved.
- CodeRabbit review on `2b0958d69` (2026-12-15T03:27:21Z): 3 findings; effective decision-kept population input, symlinked rotated-log reading and generated orphan job id fixed in `f58ea02b1`; all 3 threads replied and resolved.
- Sonar findings introduced by review fixes were fixed in `777e8d180`/`2b0958d69` and final read at `f58ea02b1` is 0 confirmed, hotspots 0, gate OK.
- CI flake `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` failed once on an unrelated run and passed on rerun; `SweepRunTest` generated job age was fixed in `952ec16be` so it is always past the five-day task-record window.
- `review-gate` on the merge head: `all_handled`, zero unresolved threads and zero review-body findings; PR #939 merged through the merge queue at `be09b84455f5ace97f1d66e2f1b83dcfe7503bed`.

## Reviewers

- CodeRabbit (required, `quota_limited=true`, `review_complete_after_handling=true`): triggered at 21:27:14Z on `718a2f5db`, refused on quota; re-triggered after 90 minutes at 22:58:00Z on `05ae28627`, refused; escalated trigger at 23:08:17Z, refused; re-triggered at 00:42:38Z on `05ae28627`, qualifying review COMMENTED at 01:00:27Z; later auto-reviews on `74f510108` (02:27:19Z) and `2b0958d69` (03:27:21Z) were fully handled; all findings handled and all threads resolved; schema-table derivation declined with stated reason. Later heads required no trigger because the qualifying review is on record.
- Sourcery (optional, size quota): triggered at 21:27:24Z, refused because diff exceeds 150,000 characters; non-gating.
- Merge authorization: every required reviewer condition satisfied; `review-gate` clean on final head `f58ea02b1`.

## Operator Questions

none asked.

## Rule Check

- `guard: none on this harness (unenforced)`; no guard refusals recorded; guard log not relied on for an "all kept" claim.
- Rule breaks owned by this run: extensive shell read/search and redirect/chaining operations (`grep`, `sed`, `cat`, `ls`, `head`, `wc`, `&&`, `>` into `.plan/temp` or work logs) were used instead of file tools/one command per call; all repository edits were inside the plan worktree and all `.plan/` writes were under `.plan/temp/` or prepared CI slots; no plan/orchestrator ledger file was edited.
- Spec read facts: `spec_source=ledger_worktree`, `spec_differ=true`; `executor-skew` at setup was `match` (executor 0.1.2266, lane 0.1.2266); landing resolve reports `executor_version=0.1.2268`, `plugin_version=unknown`, no `runtime_stamp_reason`.
- No killed sub-agents; the self-review sub-agent was re-dispatched once for round 2 and returned no open findings. No operator message or model switch.

## Build Server

- Setup preflight: `down` (`unreachable`); every build routed `in_process_fallback` (`mechanism=in_process_fallback`), no `daemon_longpoll` build; fallbacks: every build was in_process because the daemon was unreachable, with no launch-fault retries; killed jobs: none. Build gates ran at `6de1604b5`, `b6c495103`, `952ec16be`, `0e41b851f`, `2b0958d69` and final `f58ea02b1`; all passed except one unrelated `pm-core` `BuildLogBoundsTest` flake that passed on rerun.

## Residue

None left open: `cleanup_owed=false`; the plan worktree was removed, local and remote branch pruned, main switched and pulled to the merge commit; no base worktree remains; no open review thread; no mailbox item.
