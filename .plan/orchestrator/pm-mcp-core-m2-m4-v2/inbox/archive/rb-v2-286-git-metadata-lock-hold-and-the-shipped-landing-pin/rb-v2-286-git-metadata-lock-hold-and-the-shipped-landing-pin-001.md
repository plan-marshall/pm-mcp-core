envelope_version=1
sender_type=plan
sender_id=rb-v2-286-git-metadata-lock-hold-and-the-shipped-landing-pin
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-10T01:23:00Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-286-git-metadata-lock-hold-and-the-shipped-landing-pin
epic=pm-mcp-core-m2-m4-v2
pr=#829
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing — PLAN-V2-286 (runbook lane)

Standing rules: revision r8 (2026-12-03), the revision log also carries r9 (2026-12-08, R22 point 3 amendment); rules bound here: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20.

## Deliverables

**D1 — a lock-not-taken hold ends without the operator; an interrupted wait is retried. Met.**

- (a) met. `GitMetadataGuard.recordLocked`/`advanceLocked` clear the hold at the next operation that obtains the lock and reads a consistent stored state (readable non-withheld or absent); a refused/withheld baseline keeps it. Test `GitMetadataGuardTest.shouldEndALockHoldByTheNextRecordThatObtainsTheLock` (order `test-first`), through `guard.verify` not `advance`. Failing at base `1ea5339` (red-test commit `b5c03142`): `pm-runtime/maven-2026-12-09-203113.log` — expected `Unchanged[]`, was `Changed[[unreadable]]`. Commit `d4b023fd`, refined `7512bfcc`.
- (b) met. `GitMetadataBaselineStore.awaitLock` raises `LockNotTakenException` (cause `InterruptedIOException`, interrupt flag preserved) from the wait itself; the guard retries it instead of the sticky `unwritten` hold; the catch no longer spans the action. Test `GitMetadataBaselineLockTest.shouldReportAnInterruptedWaitAsLockNotTaken` (order `test-first`) fails at base `1ea5339` (`pm-core/maven-2026-12-09-203050.log`: expected `LockNotTakenException`, was `UncheckedIOException`). Commit `d4b023fd`, refined `7512bfcc`.
- (c) **met by form** — the three controls hold: `shouldKeepALockHoldWhileTheLockStaysUntaken` (order `none`; discriminates a flag cleared where it runs without the lock), `shouldKeepALockHoldOverAnUnreadableStoredBaseline` (order `none`; guards the refused-baseline branch, which a write-based unconditional clear would break), `shouldReportATreeThatChangedWhileHeldAfterTheHoldEnds` (order `test-first`; fails at base `1ea5339` in `pm-runtime/maven-2026-12-09-203113.log`, expected `[.git/config]` was `[unreadable]`; discriminates a clear that re-blesses the baseline). The Done-when's literal "each able to fail when the clearing is made unconditional" is **not achievable through the public API** for controls 2 and 3: a refused/withheld state is only observable through `verify`, which refuses it independently of the flag, so a key-level unconditional clear is indistinguishable there. Reported as met by form, not by a discriminating failing run — a spec-side defect (see Residue/spec notes).
- (d) met. ADR `runtime-job/027`, `runtime-job.adoc` and package `runtime.job`'s `package-info` now say: the hold ends on a consistent read, a refused/withheld baseline keeps it, an interrupt is retried, and the 10 s bound is proved at the store level (`GitMetadataBaselineLockTest`), not at the guard level. Order `none`.

**D2 — the landing pin's shipment skip is the specification's reading; the defect is refuted. Met (branch c).**

- (a) met. Verify-first (progress note): the premise "a phase holds the shipped `finalize.*` steps only if merged" is refuted — an unmerged phase declares `finalize.push-barrier` itself (`PlanFixtures.unmergedLandingVersion:727-731`; step map `mergedLandingVariant:762-768`), and the specification declares `finalize.push-barrier` a `call` state of `phase-6-finalize` (`doc/specification/state-catalogue/04-plan-finalize-terminal.adoc:160-166`, pruned `plan_default` for `landing.main`/`landing.files`; `workflow-dsl/03-reference-excerpt.adoc:109-117`). `LandingStepComposition` refuses a state declared twice (`mergedStates`/`prunedStates`). Order `none`.
- (b)/(c) built as **(c)**: skip stays; Javadoc of `PlanInstanceComposer.mergedLandingVariant` and ADR `workflow-plan/021` say why, citing the specification (commit `21d800d5`, refined `28c52c94`). The pin is `PlanInstanceComposerTest.landingImmuneKeepsTheFactsWhenThePhaseHoldsOnlyTheShippedSteps` (order `mutation-after`): removing the shipped-skip guard makes it fail (`pm-workflow/maven-2026-12-09-204048.log`, expected the facts' digest, was the pinned shipped variant's digest); guard restored, suite green. The defect (landing 283 L3-1) is **refuted**: reading the shipped variant as merged would pin `landing.pull-request` for every unmerged plan whose phase holds `finalize.push-barrier`.
- (d) met. `PlanInstanceComposerTest.previousLandingVariantReadsComposedFiles` is unchanged. Order `none`.

## Personas and skills

- D1: persona-implementer (production) and persona-module-tester (tests); skills named: `pm-dev-java:java-core`, `java-null-safety`, `java-security`, `junit-core`, `pm-dev-java-cui:cui-testing`.
- D2: persona-implementer; skills named: `pm-dev-java:java-core`, `java-null-safety`, `junit-core`, `pm-dev-java-cui:cui-testing`.
- All six R20 skills read as standards (`java-core`, `java-null-safety`, `java-security`, `javadoc`, `junit-core`, `cui-testing`). No skill added for surface drift; no file outside the Expected Surface was touched.

## Hypotheses

- "An LLM spawn's `record` is the operation that runs while git jobs are refused" — **confirmed**: `SubprocessJobRunner.java:1362-1365` (record at LLM spawn) and `:602-607` (git pre-check refuses on `Changed`); `advanceGitMetadata` is gated behind a `SUCCEEDED` job (`:2022-2034`).
- "An interrupt of the lock wait ends as the sticky `unwritten` hold" — **confirmed**: `GitMetadataBaselineStore.java:179-181` threw `InterruptedIOException`, wrapped at `:139-140` to `UncheckedIOException`, caught by the guard as `unwritten` (`GitMetadataGuard:579-581`).
- D2 premise (55-60%): "the shipped variant is not supplied as a sub-unit and the phase declares the states itself" — **resolved from the specification, not from the assembly**: `state-catalogue/04:160-166` makes `finalize.push-barrier` the phase's own `call` state, which settles the skip without reading the assembly.

## Findings

- Self-review round 1: 2 majors (docs said "consistent read" while the code cleared after any normal action — fixed by tightening the code; D2 cited a fixture not the specification — fixed by citing the spec) + 2 minors (controls 2-3 not mutation-discriminating; broad interrupt catch) + 3 infos. Round 2: both majors resolved, no blocker/major. Round 3: `open items: none`. Commits `7512bfcc` (D1) and `21d800d5`, `2f4570f4` (D2/D1 docs).
- PR comments: coderabbit "No actionable comments were generated"; sourcery refused on quota (optional). No review threads, no review-body findings.

## Reviewers

- `coderabbit` (required, quota-limited, review_complete_after_handling): refused on quota twice (21:29:53Z, 23:10:45Z); obeys the 90-minute rule (not the notice's shorter ETA); re-triggered at 00:42:13Z and **reviewed** `2f4570f4` — `kind=reviewed`, `coveredCommitId=2f4570f4`, `sourceCommitId=2f4570f4`, "No actionable comments". Current head is the `origin/main` merge `fec48696`; the done exemption covers the later head, no re-trigger posted.
- `sourcery` (optional): refused on quota (10,000 lines/month, resumes 2026-12-21); does not gate.

## Operator questions

None asked. No free-text operator messages. The reviewer-quota policy forbids asking before steps 1-3 are spent, and the 90-minute wait yielded the review.

## Rule check

- **Incident (my own action):** four repository files were edited in the **main checkout** by mistake (the rule is: repository files only inside the worktree). Detected immediately (`git status --porcelain`), reverted by copying the pristine worktree copies back, main confirmed clean, and the changes re-applied inside the worktree. No content was lost; the rule was broken for one edit window and is reported here.
- **Guard:** `guard: none on this harness (unenforced)` — the resolve result reported `guard: none`, so `{guard_log}` enforces nothing and "all kept" is not claimed.
- **Restarts:** the server restarted once mid-run (during the first `-Ppre-commit` build); the lane text was re-read, state reconciled against git and the PR (HEAD `28c52c94`, clean tree), and the build continued.
- **Spec read:** `resolve` read `spec_source: ledger_worktree`; no `spec_differ` marker.
- **executor-skew:** `match` (executor 0.1.2266, lane 0.1.2266).
- **Builds:** all in-process (`build_server: down`, reason `unreachable`); no daemon job. One bound expiry: the first `-Ppre-commit` hit the client's default 300 s bound (tests 9571, 0 failed, no rewrites); re-run with `--timeout 900`/`1200`, green.
- **Docs-only:** `build-classify` answered `buildable` (CI delegates its footprint rule to a reusable workflow), so the full gate ran.

## Build server

- Preflight: `down (unreachable)` at setup (resolve also reported `build_server: down`). Every build: `in_process_fallback` (0 `daemon_longpoll`, 0 `deferred`). Fallbacks: `verify -Ppre-commit` at the first attempt returned `timeout` at the default 300 s bound; re-run with a raised `--timeout`, green. No `killed` job.

## Residue / spec notes (for the orchestrator's layer-1 read)

- **D1(c) spec clause unsatisfiable as written** for controls 2-3: "each able to fail when the clearing is made unconditional" cannot be shown through the public API, because a refused/withheld baseline is indistinguishable from the flag at the `verify` boundary. The three controls are jointly meaningful (control 1 vs a flag-only clear; controls 2-3 vs a write/rebaseline clear), and this is reported as met by form.
- **D2(a) spec text** said the premise "is not readable in this repository"; the specification (`state-catalogue/04:160-166`, `workflow-dsl/03:109-117`) does settle it, so the finding is refuted from the specification rather than deferred.
- The pre-existing `recordLocked` → `acceptedUnreadable` double read of the store is unchanged and out of this plan's scope.
