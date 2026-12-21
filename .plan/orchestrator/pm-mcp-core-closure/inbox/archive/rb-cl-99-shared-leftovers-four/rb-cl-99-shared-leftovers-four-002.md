envelope_version=1
sender_type=plan
sender_id=rb-cl-99-shared-leftovers-four
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T17:38:08Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-99-shared-leftovers-four
epic=pm-mcp-core-closure
pr=#1138
merge_state=merged
cleanup_owed=false
deliverables_total=1
deliverables_done=1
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

Standing rules: s5 (2026-12-17), rule ids R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20.
Skills read: java-core, java-null-safety, java-lombok, junit-core, cui-testing, javadoc; persona implementer (deliverable declaration). Self-review persona: code-reviewer.

# PLAN-CL-99 landing — merged

PR #1138 merged by the merge queue as `916b5fc7e5897f461cff66c5b68aaec0043a062a` (PR head before enqueue `70b315ee2`; HEAD before the base merge `f6fd50379`). Deliverable 1 is met as written. The branch worktree was removed and its local and remote refs pruned; `switch-and-pull` on the main checkout refused because of unrelated unstaged changes in that checkout (see §9).

## 1. Deliverables

PR body's **Test evidence** section carries the same orders and artifacts (durable after the branch is gone).

- **D1 workspace setup count 3 not 4** — order `test-first`; met; `PlanNeedsOperatorTest.twoPlansWithOwnAndSharedSetupReportThree`; failing run `7a5d9a50e` log `.plan/local/plans/NO_PLAN/build-results/pm-workflow,pm-runtime/maven-2026-12-21-081759.log`; base-sha run `cb1013a73` log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-082205.log`; passed at final head `70b315ee2` log `.plan/local/plans/NO_PLAN/build-results/pm-workflow,pm-runtime/maven-2026-12-21-170515.log`; commits `d5227c7d5` (test), `d196efd01` (fix), `a0a625b34`, `ff2404206`, `70b315ee2`; PR body Test evidence names it.
- **D1 one plan reports 2 (matched control)** — order `none`; met; `PlanNeedsOperatorTest.onePlanWithOwnAndSharedSetupReportsTwo`; passed at `cb1013a73` (`.../pm-workflow/maven-2026-12-21-082205.log`) and `70b315ee2` (`.../pm-workflow,pm-runtime/maven-2026-12-21-170515.log`); PR body Test evidence names it.
- **D1 workspace setup only reports 1 (matched control)** — order `none`; met; `PlanNeedsOperatorTest.workspaceSetupOnlyReportsOne`; passed at `cb1013a73` and `70b315ee2` (same logs); PR body Test evidence names it.
- **D1 paused-plan test builds production source, asserts contributions and fails when paused handling removed** — order `test-first`; met; `PlanNeedsOperatorTest.pausedPlanContributesNothing`; failing run `7a5d9a50e` (`.../pm-workflow,pm-runtime/maven-2026-12-21-081759.log`); base-sha run `cb1013a73` (`.../pm-workflow/maven-2026-12-21-082205.log`); mutation-after removing the paused guard at `d196efd01` failed log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-083904.log`; passed at `70b315ee2` (`.../pm-workflow,pm-runtime/maven-2026-12-21-170515.log`); PR body Test evidence names it.
- **D1 two consecutive events published around a resume carry consecutive sequence numbers** — order `test-first`; met; `ScopeEventStreamTest.resetDoesNotConsumeSequenceNumber`; failing run `7a5d9a50e` log `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-21-081848.log`; base-sha run `cb1013a73` log `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-21-082253.log`; passed at `70b315ee2` (`.../pm-workflow,pm-runtime/maven-2026-12-21-170515.log`); PR body Test evidence names it.
- **D1 developer guides name the stated facts** — order `none`; met; `workflow-plan.adoc`, `core-service.adoc`, `runtime-web.adoc`, `ScopeEventStream`/`ScopeEvent` Javadoc, ADR workflow-plan/041 and runtime-web/003 read through `f6fd50379`/`70b315ee2`; PR body Test evidence names it.
- **D1 ADR number unique in its directory** — order `none`; met; `pm-workflow/doc/adr/workflow-plan/041-the-workspace-setup-is-counted-once-and-a-paused-plan-adds-no-item.adoc` and `pm-runtime/doc/adr/runtime-web/003-a-reset-does-not-advance-the-published-sequence.adoc` are next-free above `origin/main` at the time (040 and 002); PR body Test evidence names it.

Per-head test runs (pushed heads): `3d4db9c9d` module-tests green 9971 (`.../pm-workflow,pm-runtime/maven-2026-12-21-084650.log`), test-compile green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-085332.log`), coverage green (`.../pm-workflow,pm-runtime/maven-2026-12-21-085443.log`); `a0a625b34` module-tests green 9973 (`.../pm-workflow,pm-runtime/maven-2026-12-21-091248.log`), test-compile green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-091902.log`), coverage green (`.../pm-workflow,pm-runtime/maven-2026-12-21-092004.log`), quality-gate static green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-092553.log`); `ff2404206` module-tests green 9973 (`.../pm-workflow,pm-runtime/maven-2026-12-21-100250.log`), test-compile green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-102055.log`), coverage green (`.../pm-workflow,pm-runtime/maven-2026-12-21-100754.log`), CI green; `f6fd50379` module-tests green 9973 (`.../pm-workflow,pm-runtime/maven-2026-12-21-165058.log`), CI green; `70b315ee2` (merged base) module-tests green 10225 (`.../pm-workflow,pm-runtime/maven-2026-12-21-170515.log`), test-compile green (`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-171202.log`), coverage green 10225 (`.../pm-workflow,pm-runtime/maven-2026-12-21-171239.log`), CI green 20 checks. `464c17324` module-tests failed `AssertionMessageScanTest` (fixed `0dee69bc1`); `0dee69bc1` module-tests failed `CatchAuditAdrTest` (fixed `3d4db9c9d`); `3effa112b` intermediate pushed head superseded before local run.

## 2. Personas and skills

- Persona: `implementer` (the deliverable's Persona line) for implementation and tests; `code-reviewer` applied by the self-review sub-agent in both rounds.
- D1 named domain skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:javadoc` — all read (SKILL.md and core standards). No skill added for surface drift; surface additions `ScopeEvent.java`, `NeedsOperatorSource.java`, ADR core-service/002 are in already-loaded domains.

## 3. Hypotheses

- `PlanNeedsOperator` has no paused handling at all — **confirmed** at `PlanNeedsOperator.java` old `:52-68` (Records seam carried no activity/pause) and old `:148-166` (contributions had no `WorkflowStatus.Activity` reference); `WorkflowStatus.Activity.PAUSED` consumers were pause/stall/epic/report code, none there.
- OBSERVED claims verified: one setup list emitted as `Entry(SETUP, addresses.size(), addresses.getFirst())` old `:148-166`/`:183-192`; merge `Math::max` per address old `NeedsOperator.java:187-189`; vacuous `RunningWorkTest.pausedPlanAddsNoItem`; `ScopeEventStream.resetEvent` old `lastResetSeq = ++lastSeq`.

## 4. Findings

- Self-review round 1 (persona-code-reviewer sub-agent): evidence-path typo, `NeedsOperatorSource`/ADR core-service/002 one-entry-per-kind contract, reset zero sentinel and latest-reset wording, zero-only-for-reset guard, mismatched generated planId in one control — all fixed in `a0a625b34`; two residual observations recorded (paused rule suppresses shared workspace setup too; paused handling reachable through stored records only).
- Self-review round 2 (follow-up): nothing open; all Done-when grades met.
- CI: green on `a0a625b34`, `f6fd50379`, and merged head `70b315ee2` (20 checks; build 25/27, integration tests, SonarCloud pass). Local full `verify -Ppre-commit` with tests failed only pre-existing environment-dependent `AsciidocLinkCheckerTest` (2) and `BuildGuardsIT` (21) in untouched `pm-core` (logs `.../pm-core,pm-workflow,pm-runtime/maven-2026-12-21-082645.log`, `.../pm-workflow,pm-runtime/maven-2026-12-21-082953.log`).
- Sonar: 0 open issues at `ff2404206`, `f6fd50379` and `70b315ee2`; gate `OK` (new coverage 94.4%, duplication 0.0%, 0 hotspots); `sonar-gate` `merge_allowed: true`; earlier 3 `java:S3398` code smells on `PlanNeedsOperator` fixed in `ff2404206`.
- CodeRabbit review at `ff2404206` (2026-12-21T16:48:07Z, qualifying marker `final_review_risk_coverage` `kind=reviewed` covered `ff2404206`): architecture finding (trivial) — pause rule makes project-owned setup visibility depend on an unpaused plan; disposition: literal PLAN-CL-99 D1(c) "a paused plan adds no item" implemented, workspace-level source owed outside (`doc/plans/owed-outside.adoc`), residual ambiguity recorded in ADR workflow-plan/041, no code change. Inline additional comment (minor) — ADR runtime-web/003 eviction wording inaccurate; fixed in `f6fd50379` (reset again only when an event after the latest reset position is no longer retained; Javadoc aligned). `review-gate` at `70b315ee2`: `merge_allowed: true`, `all_handled`, unresolved 0, body findings total 0, handled 0.
- PR threads: none; Sourcery optional refused (too large at 308 files, then monthly free-line allowance exhausted until 2027-01-01).

## 5. Reviewers

- **coderabbit** (required, `quota_limited: true`, `review_complete_after_handling: true`): triggered 09:29 on `a0a625b34` (skipped: 308 files > 100), 09:51:45 `3effa112b`, 09:53:10 `ff2404206` (quota refusal 09:53:19Z); re-triggered after waits at 11:24:34Z (refusal 40 min), 12:55:56Z (refusal 13 min), escalated `@coderabbitai full review` 14:27:54Z (refusal 47 min), 15:59:13Z (refusal 16 min); operator asked retry at 16:42:24Z (quota+1 minute per operator) → **reviewed 2026-12-21T16:48:07Z on `ff2404206`**, qualifying marker `final_review_risk_coverage` `{"sourceCommitId":"ff2404206...","coveredCommitId":"ff2404206...","kind":"reviewed"}`. Because `review_complete_after_handling` is true and that qualifying review exists with its findings handled, it is the review at any head of this PR; no re-trigger was posted after `f6fd50379`/`70b315ee2`. Standing review authorization was not needed (no qualifying review existed while the quota refusals applied).
- **sourcery** (optional, quota-limited): triggered 09:32/09:51/09:53 and again on `70b315ee2`; refused (too large then monthly 10,000-line quota exhausted until 2027-01-01). Optional, did not gate merge; no qualifying review.

## 6. Operator questions

None asked via the question tool (no question-tool call). Free-text operator messages received:
- 2026-12-21T15:15:57Z: "retry code-rabbit" — waited to the 90-minute window and re-triggered at 15:59:13Z (refused on quota).
- 2026-12-21T16:42 local: "make it the quota + 1 minute (already passed?)" — re-triggered at 16:42:24Z (quota+1 minute); CodeRabbit then reviewed at 16:48:07Z.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`; no guard-log lines relied on, no guard refusals.
- `spec_source`: `ledger_worktree`; no `spec_differ` marker. `executor-skew`: `match` (executor `0.1.2304`, lane `0.1.2304`).
- Self-reported deviations: one build (first red run, log `.../pm-workflow,pm-runtime/maven-2026-12-21-081759.log`) ran with the shell in the worktree rather than main checkout; shell file operations instead of file tools (`ls` for ADR directories, `mkdir -p`/`cp`/`rm` for base-evidence copies/owner marker, `cp` for PR body slot); read sibling `../plan-marshall-documentation/doc/specification/runtime-model/01-processes-and-transport.adoc` once for the specification clause (no credentials/config read) and used web search once for Sonar rule `java:S3398`; `git add -u` staged the 292 gate-rewritten files at once for commit `464c17324` (later reverted in `3effa112b`); operator-directed re-trigger at quota+1 minute instead of the 90-minute rule at 16:42:24Z; base merge used `FETCH_HEAD` (the fetched `origin/main` tip) in `70b315ee2`; `switch-and-pull` refused on main's unrelated unstaged changes. No restarts, no killed sub-agents; self-review sub-agent dispatched twice (round 1 and round 2 follow-up), both read-only.

## 8. Build server

- Setup preflight: `down` (`reason: unreachable`, project registered).
- Builds: all resolved `requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback`; `daemon_longpoll: 0`, `in_process_fallback: 31`. Per-build entries (all fallback reason `unreachable`, no launch-fault retry): 081759 red targeted (`pm-workflow,pm-runtime`), 081848 red targeted (`pm-runtime`), 082205 base (`pm-workflow`), 082253 base (`pm-runtime`), 082416 targeted, 082448 targeted, 082645 full pre-commit (pm-core env failures), 082953 pre-commit (pm-core env failures), 083322 pre-commit static green, 083904 paused mutation (expected fail), 083951 module-tests (assertion message fail), 084105 module-tests (CatchAuditAdr fail), 084650 module-tests green, 085332 test-compile green, 085443 coverage green, 090950 targeted green, 091248 module-tests green, 091902 test-compile green, 092004 coverage green, 092553 pre-commit static green, 095221 targeted green, 100250 module-tests green, 100754 coverage green, 102055 test-compile green, 164944 module-tests compile fail (stale local pm-core snapshot from another install), 165019 install pm-core skip tests, 165058 module-tests green `f6fd50379`, 170445 install pm-core skip tests, 170515 module-tests green 10225 `70b315ee2`, 171202 test-compile green, 171239 coverage green 10225. Killed jobs: none. No `runtime_stamp_reason`; plugin version `unknown`.

## 9. Residue

PR #1138 merged as `916b5fc7e5897f461cff66c5b68aaec0043a062a` (`merge_state=merged`, queue settle). Cleanup: branch worktree `.plan/local/worktrees/cl-99-shared-leftovers-four` removed (clean status before removal), local and remote branch refs pruned; base-evidence worktree `...-base` was removed cleanly earlier; `switch-and-pull --base main` refused because the main checkout has unrelated unstaged changes (not this run's files) — main checkout remains at `3b75b3542` and was not moved by hand (`cleanup_owed=false`). Sourcery optional is monthly quota exhausted until 2027-01-01. Residual design observation: paused plan suppresses the shared workspace setup contribution too (literal spec reading, documented in ADR 041); workspace-level source remains owed outside. Full local `verify -Ppre-commit` cannot be green on this host due to pre-existing env-dependent `AsciidocLinkCheckerTest`/`BuildGuardsIT` in untouched `pm-core`; CI green on merged head. `landing-check` earlier reported `complete: false` for unknown `total_tokens` and `plugin_version` (runtime stamp reports them unknown).
