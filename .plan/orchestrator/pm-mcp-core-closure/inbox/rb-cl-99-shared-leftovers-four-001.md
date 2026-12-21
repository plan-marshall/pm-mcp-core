envelope_version=1
sender_type=plan
sender_id=rb-cl-99-shared-leftovers-four
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T14:30:11Z
revision=1
amended=2026-12-21T16:08:37Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-99-shared-leftovers-four
epic=pm-mcp-core-closure
pr=#1138
merge_state=open
cleanup_owed=false
deliverables_total=1
deliverables_done=1
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:blocked,merge:open
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: s5 (2026-12-17), rule ids R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20.
Skills read: java-core, java-null-safety, java-lombok, junit-core, cui-testing, javadoc; persona implementer (deliverable declaration). Self-review persona: code-reviewer.

# PLAN-CL-99 landing — open, not merged (blocked on the required reviewer)

PR #1138 is open at head `ff2404206` with green CI and Sonar, but the required reviewer CodeRabbit refused on its review quota four times (see §5). Merge was not attempted; no merge commit exists. The honest state follows.

## 1. Deliverables

PR body's **Test evidence** section carries the same orders and artifacts (durable after the branch is gone).

- **D1 workspace setup count 3 not 4** — order `test-first`; met; `PlanNeedsOperatorTest.twoPlansWithOwnAndSharedSetupReportThree`; failing run `7a5d9a50e` log `.plan/local/plans/NO_PLAN/build-results/pm-workflow,pm-runtime/maven-2026-12-21-081759.log`; base-sha run `cb1013a73` log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-082205.log`; passed at `ff2404206` log `.plan/local/plans/NO_PLAN/build-results/pm-workflow,pm-runtime/maven-2026-12-21-100250.log`; commit `d196efd01` (fix), `d5227c7d5` (test), `a0a625b34`, `ff2404206`.
- **D1 one plan reports 2 (matched control)** — order `none`; met; `PlanNeedsOperatorTest.onePlanWithOwnAndSharedSetupReportsTwo`; passed at `cb1013a73` (`.../pm-workflow/maven-2026-12-21-082205.log`) and `ff2404206` (`.../pm-workflow,pm-runtime/maven-2026-12-21-100250.log`); PR body Test evidence names it.
- **D1 workspace setup only reports 1 (matched control)** — order `none`; met; `PlanNeedsOperatorTest.workspaceSetupOnlyReportsOne`; passed at `cb1013a73` and `ff2404206` (same logs); PR body Test evidence names it.
- **D1 paused-plan test builds production source, asserts contributions and fails when paused handling removed** — order `test-first`; met; `PlanNeedsOperatorTest.pausedPlanContributesNothing`; failing run `7a5d9a50e` (`.../pm-workflow,pm-runtime/maven-2026-12-21-081759.log`); base-sha run `cb1013a73` (`.../pm-workflow/maven-2026-12-21-082205.log`); mutation-after removing the paused guard at `d196efd01` failed log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-083904.log`; passed at `ff2404206` (`.../pm-workflow,pm-runtime/maven-2026-12-21-100250.log`); PR body Test evidence names it.
- **D1 two consecutive events published around a resume carry consecutive sequence numbers** — order `test-first`; met; `ScopeEventStreamTest.resetDoesNotConsumeSequenceNumber`; failing run `7a5d9a50e` log `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-21-081848.log`; base-sha run `cb1013a73` log `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-21-082253.log`; passed at `ff2404206` (`.../pm-workflow,pm-runtime/maven-2026-12-21-100250.log`); PR body Test evidence names it.
- **D1 developer guides name the stated facts** — order `none`; met; `workflow-plan.adoc`, `core-service.adoc`, `runtime-web.adoc`, `ScopeEventStream`/`ScopeEvent` Javadoc, ADR workflow-plan/041 and runtime-web/003 read at `ff2404206`; PR body Test evidence names it.
- **D1 ADR number unique in its directory** — order `none`; met; `pm-workflow/doc/adr/workflow-plan/041-the-workspace-setup-is-counted-once-and-a-paused-plan-adds-no-item.adoc` and `pm-runtime/doc/adr/runtime-web/003-a-reset-does-not-advance-the-published-sequence.adoc` are next-free above `origin/main` (040 and 002); PR body Test evidence names it.

Per-head test runs (pushed heads): `3d4db9c9d` module-tests green 9971 (`.../pm-workflow,pm-runtime/maven-2026-12-21-084650.log`), test-compile green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-085332.log`), coverage green (`.../pm-workflow,pm-runtime/maven-2026-12-21-085443.log`); `a0a625b34` module-tests green 9973 (`.../pm-workflow,pm-runtime/maven-2026-12-21-091248.log`), test-compile green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-091902.log`), coverage green (`.../pm-workflow,pm-runtime/maven-2026-12-21-092004.log`), quality-gate static green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-092553.log`); `ff2404206` module-tests green 9973 (`.../pm-workflow,pm-runtime/maven-2026-12-21-100250.log`), test-compile green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-102055.log`), coverage green (`.../pm-workflow,pm-runtime/maven-2026-12-21-100754.log`), CI green (20 checks success, SonarCloud Code Analysis pass); `464c17324` module-tests failed `AssertionMessageScanTest` (1 message length, fixed in `0dee69bc1`), `0dee69bc1` module-tests failed `CatchAuditAdrTest` (RoleGrader row drift from the pre-commit rewrite, fixed in `3d4db9c9d`). `3effa112b` was an intermediate pushed head superseded by `ff2404206` before a local run at that exact head.

## 2. Personas and skills

- Persona: `implementer` (the deliverable's Persona line) for the implementation and tests; `code-reviewer` applied by the self-review sub-agent in both rounds.
- D1 named domain skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:javadoc` — all read (SKILL.md and core standards). No skill added for surface drift; surface additions were `ScopeEvent.java`, `NeedsOperatorSource.java` and ADR core-service/002, all in already-loaded `pm-dev-java`/`javadoc` domains.

## 3. Hypotheses

- `PlanNeedsOperator` has no paused handling at all — **confirmed** at `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanNeedsOperator.java` (old `:52-68` `Records` seam carries no activity/pause; old `:148-166` `contributions` no `WorkflowStatus.Activity` reference); `WorkflowStatus.Activity.PAUSED` consumers were `PlanActivityActs`, `StoredPlanPause`, `WorkflowEngine`, `StalledScopeDetector`, `EpicPlanFollow`, `PlanCompletionReport`, none in `PlanNeedsOperator`.
- OBSERVED claims checked at head: plan setups and workspace setups grouped in one list and reported as `Entry(SETUP, addresses.size(), addresses.getFirst())` (`PlanNeedsOperator.java:148-166`, `:183-192`); merge `Math::max` per address (`NeedsOperator.java:187-189`); `RunningWorkTest.pausedPlanAddsNoItem` built `PlanFacts` with `EMPTY` needs-operator and no production call; `ScopeEventStream.resetEvent` did `lastResetSeq = ++lastSeq`.

## 4. Findings

- Self-review round 1 (persona-code-reviewer sub-agent): reported (1) progress evidence path typo for `081759.log` — fixed; (2) `NeedsOperatorSource` Javadoc and ADR core-service/002 said one entry per kind, false with two setup entries — updated; (3) `lastResetSeq = 0` conflated no reset with reset at 0 and ADR 003 over-claimed resume from old reset ids — sentinel `-1` added, ADR states latest reset id only, guard test added; (4) `ScopeEvent` permitted sequence 0 for any event — restricted to `reset`, guard test added; (5) `workspaceSetupOnlyReportsOne` used two different generated plan ids — fixed; (6) paused plan also suppresses the workspace setup contribution (literal "adds no item" reading; no code change, noted as residual ambiguity); (7) paused handling reachable through `storeRecords` only (no change); (8) rewrite commit also carried three equivalent `assertTrue(!x)` to `assertFalse(x)` conversions in `RetiredLessonBodiesSweepTest` (noted). Fixed in `a0a625b34`.
- Self-review round 2 (follow-up): **nothing open**; all Done-when grades met.
- CI: green at `a0a625b34`; after revert/helper-move head `ff2404206` also green (20 checks, build 25/27, integration tests, SonarCloud pass). Full local `verify -Ppre-commit` with tests failed only the pre-existing environment-dependent `AsciidocLinkCheckerTest` (2 message assertions) and `BuildGuardsIT` (21 cases) in untouched `pm-core`; logs `.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-082645.log` and `.../pm-workflow,pm-runtime/maven-2026-12-21-082953.log`.
- Sonar: earlier analysis at `a0a625b34` reported 3 `java:S3398` minor code smells in `PlanNeedsOperator.java` (three private static helpers used only by the nested `StoredRecords`) — fixed in `ff2404206` by moving the helpers into `StoredRecords`. Final read at `ff2404206`: confirmed 0 open issues, 0 hotspots; `sonar-gate` `merge_allowed: true` (`no_open_issues`); quality gate `OK` (new coverage 94.4%, duplication 0.0%, hotspots reviewed 100%).
- PR comments: no review findings were posted by CodeRabbit (review skipped/rate-limited) or Sourcery (too large/monthly quota); Sonar comment reports 3 new issues at old head, now fixed and 0 at head. No unresolved review threads; `review-gate` at `ff2404206`: unresolved 0, body findings total 0, handled 0, `merge_allowed: false` reason `required_review_missing` (coderabbit).
- Mail: no mailbox (`mailbox_state: no_mailbox`, `delivery_state: never_delivered`; not treated as an empty mailbox).

## 5. Reviewers

- **coderabbit** (required, `quota_limited: true`, `review_complete_after_handling: true`): triggered `@coderabbitai review` at 09:29-local on `a0a625b34`; review skipped because 308 files > 100-file limit; after reverting the 292-file rewrite, re-triggered 09:51:45 on `3effa112b` and 09:53:10 on `ff2404206` → rate-limit refusal at `2026-12-21T09:53:19Z` ("Review limit reached ... next included review available in 53 minutes"); waited 3500s (90-min rule satisfied before next trigger at `2026-12-21T11:24:34Z`) → refusal at `11:24:34Z` ("... 40 minutes"); waited 4900s; re-triggered at `2026-12-21T12:55:56Z` → refusal at `12:55:56Z` ("... 13 minutes"); waited 4920s; posted escalated trigger `@coderabbitai full review` at `2026-12-21T14:27:54Z` → refusal at `14:27:54Z` ("... 47 minutes"); operator asked retry; waited 2560s; re-triggered `@coderabbitai review` at `2026-12-21T15:59:13Z` → refusal at `15:59:13Z` ("... 16 minutes"). Five refusals, no qualifying review exists on record, so the standing review authorization does not apply; next trigger is not before `2026-12-21T17:29:13Z` (90 min after the fifth refusal). Review state on the current head: **refused (quota)**; no head reviewed.
- **sourcery** (optional, `quota_limited: true`, `review_complete_after_handling: false`): triggered 09:29/09:51/09:53; refused ("too large" at 308 files, then "You've used all 10,000 of your free open source reviewed lines for this month", next allowance 2027-01-01). Optional, does not gate merge; no qualifying review.

## 6. Operator questions

None asked in this run (no question-tool call). No free-text operator message was received. The quota policy was not put to the operator because its waits/retries were not exhausted to step 3.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`; no guard-log lines exist for relying on (guard not enforced), no guard refusals.
- `spec_source`: `ledger_worktree`; no `spec_differ` marker. `executor-skew`: `match` (executor `0.1.2304`, lane `0.1.2304`).
- Self-reported rule deviations by this run (no guard recorded them):
  - One build (the first red targeted run, log `.../pm-workflow,pm-runtime/maven-2026-12-21-081759.log`) ran with the shell in the worktree rather than the main checkout.
  - Shell file operations instead of file tools: `ls` to list the ADR directories; `mkdir -p`, `cp` and `rm` to save/restore the base-evidence test copies and remove the owner marker; `cp` to copy the PR body to the edit slot.
  - Read the sibling `../plan-marshall-documentation/doc/specification/runtime-model/01-processes-and-transport.adoc` once for the specification clause; no credentials or config outside the repository were read. Used web search once to identify Sonar rule `java:S3398`.
  - `git add -u` staged all remaining pre-commit-rewritten files at once for the rewrite commit (later reverted).
  - No restarts, no killed sub-agents; the self-review sub-agent was dispatched twice (round 1 and follow-up round 2) and re-read the updated diff in round 2; both kept the read-only rule.
- Specification read recorded: `ledger_worktree`, `spec_differ` absent.
- `executor-skew` verdict recorded: `match`.

## 8. Build server

- Setup preflight: `down` (`reason: unreachable`, project registered).
- Builds: every build resolved `requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback`; `daemon_longpoll: 0`, `in_process_fallback: 24`. Per-build entries (all fallback reason `unreachable`, no degraded/launch-fault retry): 081759 red targeted (`pm-workflow,pm-runtime`), 081848 red targeted (`pm-runtime`), 082205 base (`pm-workflow`), 082253 base (`pm-runtime`), 082416 targeted `pm-workflow`, 082448 targeted `pm-runtime`, 082645 full pre-commit (pm-core env failures), 082953 pre-commit (pm-core env failures), 083322 pre-commit static green, 083904 paused mutation (expected fail), 083951 module-tests (assertion message fail), 084105 module-tests (CatchAuditAdr fail), 084650 module-tests green, 085332 test-compile green, 085443 coverage green, 090950 targeted green, 091248 module-tests green, 091902 test-compile green, 092004 coverage green, 092553 pre-commit static green, 095221 targeted green, 100250 module-tests green, 100754 coverage green, 102055 test-compile green. Killed jobs: none. No `runtime_stamp_reason`; plugin version reported `unknown`.

## 9. Residue

PR #1138 is open at `ff2404206` and not merged: the required CodeRabbit review is refused on quota five times and no qualifying review exists; re-trigger not before `2026-12-21T17:29:13Z`; Sourcery (optional) is out of monthly free lines until 2027-01-01. The worktree `.plan/local/worktrees/cl-99-shared-leftovers-four` remains on disk for the PR; base worktree `cl-99-shared-leftovers-four-base` was removed cleanly (`cleanup_owed=false`). Residual observations not fixed: paused plan suppresses the shared workspace setup contribution too (literal spec reading, documented in ADR 041); paused handling is reachable through `storedRecords` only; full local `verify -Ppre-commit` cannot be green on this host because of pre-existing `AsciidocLinkCheckerTest`/`BuildGuardsIT` environment failures in untouched `pm-core`. No merge was attempted.
