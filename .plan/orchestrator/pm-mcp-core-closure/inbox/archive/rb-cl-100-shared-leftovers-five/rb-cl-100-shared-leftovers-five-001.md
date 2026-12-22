envelope_version=1
sender_type=plan
sender_id=rb-cl-100-shared-leftovers-five
epic=pm-mcp-core-closure
kind=landing
created=2026-12-22T03:56:09Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-100-shared-leftovers-five
epic=pm-mcp-core-closure
pr=#1157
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

## 1. Deliverables

Deliverable 1 — **A paused plan keeps contributing what it owes the operator, and the workspace-scope source is a register row** (1 of 1 fully met). The PR body's **Test evidence** section is where a later reader checks the order once the branch is gone.

- **A paused plan that holds one open decision contributes a decision count of 1, and the same plan with its pause record removed contributes the same** — met; `PlanNeedsOperatorTest.pausedPlanContributesLikeRunning`; `order: test-first`; failing run at `9bc67f434` (log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-213236.log`); base-sha run at `916b5fc7e` (log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-213519.log`); passed at `9e0fb2f5a` (log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-213631.log`); PR body Test evidence names it.
- **A project whose only plan is paused and which has one open workspace setup reports a setup count of 1** — met; `PlanNeedsOperatorTest.pausedPlanProjectReportsWorkspaceSetup`; `order: test-first`; failing run at `9bc67f434` and base-sha run at `916b5fc7e` (logs above); passed at `9e0fb2f5a`; PR body Test evidence names it.
- **A plan in the activity `PAUSING` contributes as a running plan does (matched control)** — met; `PlanNeedsOperatorTest.pausingPlanContributesLikeRunning`; `order: none`; passed at `916b5fc7e` and `9e0fb2f5a`; PR body Test evidence names it.
- **The status is read once per `contributions()` call (a test counts the reads on a recording source)** — met; `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall` (two calls, two reads of the recording `Records` source); `order: none`; passed at `14348432c` (log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-214658.log`) and at every later per-head run; PR body Test evidence names it.
- **A plan with an absent status contributes as a running plan and a plan with an unreadable status is reported unavailable by the composer** — met; `PlanNeedsOperatorTest.absentStatusContributesAsRunning`, `PlanNeedsOperatorTest.unreadableStatusIsReportedUnavailable`; `order: none`; passed at `916b5fc7e` and `9e0fb2f5a`; PR body Test evidence names it.
- **The test that stood for "a paused plan adds no item" now asserts the new rule against production code and fails when the early return is put back** — met; `PlanNeedsOperatorTest.pausedPlanContributesLikeRunning` builds `PlanNeedsOperator.storeRecords` and calls `contributions()`; `order: test-first`; failing run at `9bc67f434` and base-sha run at `916b5fc7e` whose code carries the early return (logs above); PR body Test evidence names it.
- **ADR `workflow-plan/041` no longer states the opposite of the lifecycle specification and the ADR number is unique in its directory** — met; ADR 041 amended and renamed to `pm-workflow/doc/adr/workflow-plan/041-the-workspace-setup-is-counted-once-and-a-paused-plan-keeps-contributing.adoc`, the only `041-` file there; `order: none`; PR body Test evidence names it.
- **`owed-outside.adoc` carries the workspace-scope source row** — met; `doc/plans/owed-outside.adoc` row "A workspace-scope `NeedsOperatorSource` that reports the project-owned workspace setups without a plan", owner `plan-marshall-mcp` (the assembly), package `process-and-overview`; `order: none`; PR body Test evidence names it.

Per-head tests against pushed heads (`module-tests` plus `test-compile` where invoked):

- `9e0fb2f5a`: `module-tests` `package -pl pm-workflow` green, 5390 tests (log `.../pm-workflow/maven-2026-12-21-213949.log`); `test-compile` green (log `.../maven-2026-12-21-213938.log`).
- `14348432c`: `module-tests` green, 5390 tests (log `.../maven-2026-12-21-214841.log`); `test-compile` green (log `.../maven-2026-12-21-214832.log`); targeted `PlanNeedsOperatorTest` 15 tests green (log `.../maven-2026-12-21-214658.log`).
- `2bcb4b2ef`: `module-tests` green, 5451 tests (log `.../maven-2026-12-22-011555.log`); `verify -Ppre-commit` and `verify -Pcoverage` (which compile tests) green, 5451 tests (logs `.../maven-2026-12-22-011652.log`, `.../maven-2026-12-22-011820.log`).
- `a9d3b4e47`: `module-tests` green, 5451 tests (log `.../maven-2026-12-22-030255.log`); `test-compile` green (log `.../maven-2026-12-22-030327.log`); targeted `PlanNeedsOperatorTest` 15 tests green (log `.../maven-2026-12-22-030155.log`).
- `649908ca3`: `module-tests` green, 5451 tests (log `.../pm-workflow/maven-2026-12-22-032340.log`); `test-compile` green (log `.../maven-2026-12-22-032414.log`); `quality-gate` green, 5451 tests (log `.../maven-2026-12-22-032425.log`); `verify -Pcoverage` green, 5451 tests (log `.../maven-2026-12-22-032542.log`).

## 2. Personas and skills

- Deliverable 1 declared `Persona: implementer`, and `Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc`; all six skills were loaded with their core standards before the work. Production work followed `implementer`, tests followed `junit-core`/`cui-testing`, documentation followed `javadoc`; the self-review sub-agent was instructed to load `persona-code-reviewer` and applied its adversarial lenses. `skills added`: none (no surface drift outside Expected Surface).
- Personas actually loaded through the skill tool: the six domain skills above; the persona skills `persona-implementer`, `persona-module-tester` and `persona-documenter` were not additionally loaded as separate skill files (reported in section 7).

## 3. Hypotheses

- Confirmed: the lifecycle rule "the plan's operator waits stay open and can be answered" (`doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc:21`, pause tests `:77`) governs the needs-operator summary too, while the Runtime & Interaction Model sentence "A paused plan is no kind ... shows by its activity" (documentation repository `origin/main` `doc/specification/runtime-model/01-processes-and-transport.adoc` § What Needs the Operator, `:394`) says only that a pause adds no kind of its own. Both head and documentation `origin/main` agree; no contradicting specification text found, so the orchestrator's ~75 % decision was implemented.

## 4. Findings

- **Self-review round 1** (`14348432c`): (1) ADR 041 Context inaccurately described the pre-PLAN-CL-99 test as building a `PlanFacts` for the rule PLAN-CL-99 added — paragraph corrected; (2) `contributionsReadStatusOncePerCall` counted only one seam read — test now calls `contributions()` twice and asserts two reads. Both fixed.
- **Self-review round 2**: both round-1 findings resolved; one low residual test-strength note (seam-level count vs a private internal status read inside `StoredRecords`) remained.
- **Self-review round 3**: **nothing open** — the residual was adjudicated as a preference, not a defect: one `status()` call in `StoredRecords.waiverRequests()`, `paused()` deleted, and a hand-written `Records` fake is forbidden by ADR 026. `self-review: clear`.
- **CodeRabbit review body at `2bcb4b2ef`** (two additional comments, both fixed in `a9d3b4e47`): (1) new tests used literal `Q-001`/`WR-0001`/`plan-fixture`/`project-fixture` — new tests now use generated identifiers and dynamic scope/work-space paths (`newProjectId`, `newQuestionId`, `newWaiverId`); (2) expected unavailable kinds in the unreadable-status test repeated `ownedKinds()` — now derived from `source.ownedKinds()`. (`review-gate` parsed 0 structured body findings from CodeRabbit's HTML inline-comments layout; both findings were still handled.)
- **CI**: early runs failed externally in untouched `pm-provider-git` (`NoClassDefFound org/eclipse/jgit/lib/RefStorageFormat` in CI's Maven cache) and once in `quarkus-alignment` (HTTP 429 fetching `quarkus-bom`); local targeted `GitStageAndCommitPrimitiveTest` passed 11 tests at `14348432c` (log `.../pm-provider-git/maven-2026-12-21-221051.log`), confirming the failure was not from this change. After merging main (which changed `pom.xml`) CI ran green on `2bcb4b2ef`, `a9d3b4e47`, and `649908ca3`.
- **Sonar**: 0 open new-code issues, quality gate `OK` at `649908ca3`; no findings to fix or dismiss.
- **PR comments**: CodeRabbit quota notices (three refusals, then review at `2bcb4b2ef`); Sourcery optional monthly-quota notice; no unresolved review threads.

## 5. Reviewers

| Reviewer | Role | Delivery | Head reviewed | Trigger and wait history |
|---|---|---|---|---|
| coderabbit | required | reviewed | `2bcb4b2ef` (formal review COMMENTED 2026-12-22T03:01:01Z; summary marker `kind=reviewed` covered `2bcb4b2ef`) | triggered `21:52Z` (refused quota), `23:30Z` (refused, next not before `01:00:37Z`), `01:04Z` (refused, next not before `02:34:30Z` after push-refusal `01:19:08Z`), waited with `wait-for-comments` to `02:56Z` then re-triggered → reviewed at `03:01Z`; `review_complete_after_handling=true`, qualifying review on record, later heads exempt (no re-trigger after `a9d3b4e47`/`649908ca3`). |
| sourcery | optional | refused | n/a | triggered `21:52Z`; refused monthly open-source allowance until 2027-01-01; optional, not re-triggered. |

Standing review authorization: not applicable to coderabbit (marked `review_complete_after_handling=true` with a qualifying review on record); its review covered `2bcb4b2ef`, every finding was handled in `a9d3b4e47`, and every later-head gate condition was re-read on `649908ca3`.

## 6. Operator questions

None asked. No free-text operator messages during the run.

## 7. Rule check

- **Guard:** `guard: none on this harness (unenforced)`. No guard log was used; no "all kept" or "no guard-log line" claim is made.
- **Spec read:** `spec_source: ledger_worktree`; no `spec_differ` marker (both copies did not differ). Executor-skew verdict: `match` (executor `0.1.2304`, lane `0.1.2304`), recorded and not asked about.
- **Standing rules read:** revision **s5 (2026-12-17)**, rules R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20; skills read: `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`.
- **Run actions and deviations (own count, not guard-log):**
  - Shell file operations issued: one `rm` deleting the base-evidence-owner marker of the removed detached base tree (no delete tool available); read-class shell commands `git ls-files --stage .plan` (checked base tree `.plan` tracking) and `git show` for historical file content; all content edits/reads otherwise used Read/Edit/Write. No `cat`/`ls`/`grep`/`find`/`head`/`sed` shell file reads, no `git grep`, no `python3 -c`, no `git checkout/restore/stash/rebase`, no force push, no `sleep`.
  - Persona skills `persona-implementer`, `persona-module-tester` and `persona-documenter` were not separately loaded through the skill tool; the six declared domain skills were loaded and the self-review sub-agent was instructed to load `persona-code-reviewer`.
  - `2bcb4b2ef` was tested with `module-tests` and `quality-gate`/`verify -Pcoverage` (which compile tests) but without a separate `test-compile` invocation.
  - Local `package -pl pm-core,pm-workflow` at `2bcb4b2ef` failed only in pre-existing environment-dependent `pm-core` `AsciidocLinkCheckerTest` (2 failures, documented by PLAN-CL-99); `pm-workflow` tests and CI were green.
  - No restarts, no killed sub-agent, no model switch, one sub-agent session reused for three self-review rounds; no operator questions.
  - Every build record: 28 routed builds, all `in_process_fallback` (`reason=unreachable`), recorded in the progress file; no build-server `killed` job and no launch-fault retry.

## 8. Build server

- Setup preflight: **down** (`reason: unreachable`); `build_server: down` in the resolve result too.
- Mechanics: **0 `daemon_longpoll`**, **28 `in_process_fallback`** (each build's stderr carried `[BUILD-SERVER] resolved build ... resolved=in_process, reason=unreachable, mechanism=in_process_fallback`).
- Fallbacks: every build fell back in-process because the daemon was unreachable; no `degraded` result, no `executor_absent_from_worktree` (worktree executor was `present` after setup and `build-routing` answered `auto`), no `launch-fault-retry`, no `killed` jobs.
- Runtime stamp: `resolve` at landing time returned `harness: opencode`, `model: deepseek-v4.1-flash/high`, `effort: high`, `plugin_version: unknown`, `executor_version: 0.1.2304`; no `runtime_stamp_reason` was carried.

## 9. Residue

- The workspace-scope `NeedsOperatorSource` for a project with no plan is recorded in `doc/plans/owed-outside.adoc` (owner `plan-marshall-mcp`, package `process-and-overview`).
- Pre-existing local environment-dependent `pm-core` `AsciidocLinkCheckerTest` (2 failures) remains on this host; CI is green.
- Optional Sourcery review is out of monthly open-source allowance until 2027-01-01; CodeRabbit review was obtained on `2bcb4b2ef`.
- Cleanup done: branch worktree removed with clean status, base-evidence worktree removed cleanly earlier, local/remote branch refs pruned, main checkout advanced by `switch-and-pull` to merge commit `292a351702232a00e5831a9982e23dbd93ca545e`; `cleanup_owed=false`.
