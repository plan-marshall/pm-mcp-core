envelope_version=1
sender_type=plan
sender_id=rb-cl-56-finalize-pre-merge-barrier
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T13:56:55Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-56-finalize-pre-merge-barrier
epic=pm-mcp-core-closure
pr=#1133
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Report

### 1. Deliverables

- **D1 — Predicate 1, zero unhandled findings, late-accept figures:** met. Tests `BarrierPredicatesTest` (one case per disposition/resolution, security and `security_guard_removed` never waived, facts listing, indeterminate store, resolution figures, late accept). order: **test-first**. Failing run at `820d9a5c` output `maven-2026-12-20-232534.log`; passing commit `7c5652a7f`, landed through PR head `edfdca611`. The PR body's **Test evidence** section records the same order.
- **D2 — Predicate 2, participation on HEAD, review state:** met. Tests `ReviewParticipationCodecTest` and `BarrierPredicatesTest` (`eachStateOfARecord`, `supersededRecordFails`, `authorMismatchNeverSatisfies`, `currencyModesWithCarrierlessBot`, `threeReviewStates`, `laterRoundSupersedesEarlierRound`, `mixedPullRequestsRefused`, `requiredBotFromEffectiveRecord`). order: **test-first**. Failing run at `820d9a5c` output `maven-2026-12-20-232609.log`; passing commit `37fd8f1bd`. PR body **Test evidence** has the order.
- **D3 — Waivable gates, waiver lookup, consumption:** met. Tests `WaiverLookupTest` and `BarrierEvaluatorTest`. order: **test-first**. Failing run at `820d9a5c` output `maven-2026-12-20-232628.log`; passing commit `46b3e1378`. PR body **Test evidence** has the order.
- **D4 — ADR number at landing:** met. Tests `AdrLandingNumbersTest` (free/updated numbers, clashes, reserved new numbers, qualified titles/mentions, per-link labels, directory scoping, numeric `adr_id` ambiguity, CRLF, root locale, unresolved prose). order: **test-first**. Failing run at `820d9a5c` output `maven-2026-12-20-232658.log`; passing commit `c38e4d593`. PR body **Test evidence** has the order.
- **D5 — Base-red outcomes and statements:** met. Tests `BarrierEvaluatorTest` (each outcome, baseline union/red/absent/cleared, commit-SHA offset control, incomplete read, indeterminate counter, operator paths incl. double-star). order: **test-first**. Failing run at `820d9a5c` output `maven-2026-12-20-232715.log`; passing commit `a4ed70eaf`. PR body **Test evidence** has the order.
- **Watch Done-when:** met; anchors updated/deleted per PR body; `PM-WATCH-PHASE-54` kept as owed; order: **none**.
- **Build Done-when:** met; quality-gate, coverage, integration, module-tests and test-compile green at every pushed head, final at `edfdca611`; order: **none**.
- **Sonar Done-when:** met; confirmed 0 open new-code issues and gate OK at `edfdca611`; order: **none**.
- Per-head test runs (`module-tests` / `test-compile`) were green at `85b4faa35`, `d09126650`, `d65b35cd8`, `2af93df81`, `f1b52e12a`, `dcbf32924`, `70899057b`, `947153806`, `43c9204f4`, `5d2e0b8e0`, and `edfdca611` (all pushed heads after merge/CI fixes).

### 2. Personas and skills

- Implementer persona applied for D1–D5; reviewer persona applied in the four self-review rounds and CodeRabbit triage.
- D1–D3 and D5 named `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `junit-core`, `pm-dev-java-cui:cui-testing`; D4 named the same without Lombok; D5 also named `pm-dev-java:javadoc` and `pm-documents:ref-asciidoc`. Skills added for surface drift: none.

### 3. Hypotheses

- ADR numbers recorded by the ADR author step: refuted for records, confirmed derivable from changed file paths (`NNN-slug.adoc`) — `AdrLandingNumbers` takes changed files alone.
- `BarrierEvaluator` joins predicates over values/ports without the findings store — confirmed (`BarrierEvaluator.java`, `BarrierPredicates.java`).
- `PLAN-CL-51` landed (`FindingLedger`, `FindingCodec`, `Finding`, `FindingRegistry`); `PLAN-CL-54`/`-93` registry reader landed; `PLAN-AR-11` `BaseResultSource` landed; `PLAN-PV-04` adapter over `ci.checks` remains owed outside this repository.

### 4. Findings

- **Self-review F1–F5, F7, F9–F12, docs:** fixed in `60ce3d405`; F6 (codec strict on nested members) accepted as intentional strictness; F8 boundary fixed, later directory ambiguity fixed in `00419f033` / `a1c052037`. Round 4 reported no open findings; operator selected “Fix minor (Recommended)” for the ADR directory conflict.
- **CodeRabbit inline thread findings (9):** all replied to and resolved, fixed in `2af93df81` (watch remainder, qualified ADR titles/mentions, reserve other new ADR numbers, `Locale.ROOT`, per-link label targets, unchanged-directory reference, numeric `adr_id` ambiguity, baseline worktree digest, git pathspec operator globs).
- **CodeRabbit additional findings (5):** `instantOrNull` Optional, distinct test finding IDs, EnumSet resolution keys, distinct generated fingerprints fixed in `2af93df81`; codec member-list derivation disposition: reason recorded (same pattern as `FindingCodec`, parity test pins schema, no runtime validator/build plugin added).
- **CodeRabbit architecture finding:** fixed in `2af93df81` (`Input.prNumber` selects the evaluated pull request; highest round only counts; mixed pull requests refused).
- **Sonar:** 53 open code smells at `2af93df81` fixed in `f1b52e12a`; 3 remaining at `f1b52e12a` fixed in `dcbf32924`; confirmed 0 open at `edfdca611`.
- **CI flakes during merge cycle:** `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` (twice) and `SettingsStageTest.oneMeasuredTimeoutDoesNotSettleASecondKey` failed on unrelated `pm-runtime`; CI rerun passed both; final CI green at `edfdca611`.

### 5. Reviewers

- **coderabbit (required, quota_limited=true, review_complete_after_handling=true):** triggered `@coderabbitai review` 2026-12-21 on `d09126650` (comment `7905117908`); submitted COMMENTED review at 07:48:40Z with covered commit `d09126650`; all 9 threads replied and resolved; later heads not re-triggered per `review_complete_after_handling` and qualifying review; final `review-gate` at `edfdca611`: `merge_allowed=true`, `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`.
- **sourcery (optional, quota_limited=true, review_complete_after_handling=false):** triggered `@sourcery-ai review` on `d09126650` (comment `7905123780`); refused because the PR exceeds its 2,500-line OSS limit; optional, not re-triggered.

### 6. Operator questions

- Question tool at self-review round 3: “Fix minor ADR directory conflict” — options included “Fix minor (Recommended)” and leave it; operator selected **“Fix minor (Recommended)”**; fixed in `a1c052037`. No other question-tool calls. No free-text operator messages.

### 7. Rule check

- Applicable standing rules: s5, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20; all kept.
- Guard: none on this harness (unenforced); no guard refusal.
- Spec read: `resolve` at setup and landing read `spec_source: ledger_worktree` (no `spec_differ`). `executor-skew`: `match` (executor `0.1.2304`, lane `0.1.2304`).
- No shell file-reading/writing operations were used for source files (source edits via edit/write tools); shell was used for git/build/CI/executor commands. No model or effort switch. `pr edit` was rejected once before preparing a `--for edit` body; corrected without source effect.

### 8. Build server

- Setup/landing resolve: `build_server: down`, reason `unreachable`. Mechanism: `in_process_fallback` for all 79 builds; every build degraded with reason `unreachable`. No killed jobs. `runtime_stamp_reason`: absent. Quality-gate/coverage/integration/module-tests/test-compile all green at final head `edfdca611` with `LC_MESSAGES=C` (host German locale's pre-existing `AsciidocLinkCheckerTest` localized `ENAMETOOLONG` message).

### 9. Residue

- Owed outside per `doc/plans/owed-outside.adoc`: `plan-marshall-mcp` wiring of `finalize.merge-barrier`, participation/landing writers and `waiver.lookup` writer, ADR renumbering commit/push, review-ingestion writer; `pm-mcp-clients` operator waive act; `PLAN-PV-04` `BaseResultSource` adapter over `ci.checks` is outside this repository's modules.
- Cleanup: worktree removed cleanly; local branch ref pruned (remote tracking ref already absent); main switch-and-pull to merge commit `2e4b02acc1a9c0c3fc7c4ce761d7349746358db5`; `cleanup_owed=false`.
