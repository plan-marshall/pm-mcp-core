# Landing Analysis: PLAN-V2-161 — The workflow engine and DSL residue (a PARTIAL landing)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #698 (squash-merged as `c2cccb11`, runbook lane, plan `rb-v2-161-workflow-engine-and-dsl-residue`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-12-02 (sixty-third run) after the claims of the inbox message `rb-v2-161-workflow-engine-and-dsl-residue-001.md` were checked against git, the pull request, the lane's progress file and the code. **The lane delivered a part of the work package and says so** (`deliverables_done=0` of 5, the Residue list names what is open); the part it delivered is reconciled here, the rest is staged as PLAN-V2-243.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The engine's composition entry points (item 54) | partly met: 54(a)(b)(c)(f)(g)(h) delivered, 54(d)(e)(i)(j) open; **two of the delivered cells cannot fail** | `WorkflowEngine.java:355-367,852-873,775-807,1478`; `InstanceVersionEngineTest` refused-start and fallback cells; `PlanInstanceStoreTest`. 54(a) "no plan status was written" and 54(f) "nothing was written for a version without its mark" cannot fail (layer 2, below); the transactional `stepOut` has no test |
| D2 The end phase (items 47, 12b) | partly met: the validator pin of the two abort terminals (`plan.aborted`, `epic.aborted`) and the 12(c) guide lines delivered; **12(a) not met** (the lane tried and reverted it, confirmed: the diff touches neither `PlanInvariants`, `CompiledInvariants` nor `requireDominatorsOf`) | `WorkflowValidator.java:87,1424-1428`, `abort-terminal-outcome.pmwf`, `WorkflowValidatorTest`. The pin does not reach `start.abandoned`, `start.refused` or the onboarding `abandoned`, which still end `completed` (`WorkflowEngine.java:877`); that is ADR `workflow-engine/015`, which the spec's "Test first" clause for item 47 contradicts |
| D3 Rule 6, the DSL, the null domains (items 34, 52, 79, 80, 83) | partly met: 34(a)(b)(d)(e)(f), 52(a), 80(a)(b)(c)(d) delivered; 34(c)(g), 52(b)(c)(d), 79(a)-(j), 80(e), 83 open; **34(a) has no test, and 34(d) leaves four statements false** | `UnitFrontmatterReader.java:813`, `RemediationInvariants.java:207-208`, `ConfigKeyRegistry.java:44-51`, `WorkflowParser.java:873-876`, `PlanInstanceComposer.java:157-162`, ADR `workflow-plan/021` amendment of 2026-12-01 |
| D4 The scenario package (items 38, 51) | partly met: 38(b)(c)(f); 38(d)(e)(g)(h), 51(a)-(h) open | `ScenarioFixtures.java:756-759`, ADR statements, `package-info` |
| D5 The explorer store and the status-schema enum (items 53, 40) | partly met: 53(a)(b), 40(a)(b); 53(c)-(g), 40(c)-(h) open | `ExplorerStore.java:93-99,226-229`, `ExplorerStoreTest`, `OnboardRunSchemaParityTest` |
| Carried items 59, 71, 78, 83, 84 | 59 settled by #536/#541 (the lane's statement); 71, 78, 83, 84(a)-(f)(h)(i) open | the lane's Residue |
| Done-when (no behaviour change outside the spec, gates, Sonar) | the lane's statement; Sonar re-read by this analysis (below) | |

The 58 changed files lie inside the spec's Expected Surface. Three files no deliverable names: `CompositionRules.java` and `CompositionRulesTest.java` (item 84(g), `unset`/`empty` on `realized_footprint` refused at parse time: correct, asserted with the reason, named in the PR body but not in the lane's report, which lists item 84 as "not done"), and `EffectiveConfigKey.stems()` in `pm-core` (a new public method for 52(a), not named in the report).

**Residue the report does not carry (the lane's list is incomplete):** the `doc/Traceability.adoc` PM-WF-16 rows of 12(c) and the Decisions list of `workflow-engine.adoc` (still ends at ADR 027, ADR `workflow-engine/028` is missing); 38(a) is settled by #556 but the report names neither it nor the commit; item 47's "read whether any unit persists the phase" is not evidenced and its "Test first" clause is neither met nor declared unmet; 54(d) is "answered here" in the report and "not met" in the list (the `CompositionChecksTest` half is done, the PR-thread half belongs to another PR).

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the landing against the merged code (`git show c2cccb11:…`, `git diff c2cccb11^ c2cccb11`), no build, no test, no write. The orchestrator re-read at their lines the decisive points recorded here as `checked`: `PlanInstanceComposer.java:152-169` with its diff and ADR `workflow-plan/021` (the landing check), `InstanceVersionEngineTest.java:286-294,539-549` (the uncommitted step), `PlanInstanceStoreTest.java:235-250` (the never-committed transaction), `UnitFrontmatterReader.java:808-816` (the `echo()` of 34(a)), `WorkflowValidator.java:1447` (the joined line), `WorkflowEngine.java:1566` (the `@Nullable` return) and `ADR workflow-verify/045` with `UnitGraphCycleScaleTest.java:275` (the renumber).

**Layer 3 — one defect a caller can reach, reported to the operator at once (L3-1):**
- **L3-1 (major, design):** the landing check (`PlanInstanceComposer.java:157-169`, 80(c)) now runs for every event outside `LANDING_IMMUNE` (`waiver`, `replan`, `plan`, `empty_harvest`, `fallback`), that is for `start`, `outline`, `realized`, `override` and `config_adopted`. The spec asked for the check at `override` and `config_adopted`, the two events that bind a landing variant; the orchestrator's own recommendation in the spec skipped "the events that cannot change the landing variant" and named `outcome`. The code also checks the two **server-driven events of a running plan**, `outline` and `realized`, against the project as it is now. The check tests the bound variant, so a plan admitted at its start on an unprotected base branch is refused its `outline` or `realized` composition once the branch has become protected, with `invariant_failed` and the version in force staying. That is the case the ADR's own amendment of 2026-11-21 removed ("a fact of the project that changed under the plan blocked work the plan had already been admitted to do"); the amendment of 2026-12-01 names `outline` and `realized` among the checked events without saying why they bind the axis. Only the `override` and `config_adopted` refusals are tested; no test pins `outline`, `realized`, `plan` or `empty_harvest`. Whether `outline` and `realized` can bind the landing variant is the question the closeout answers (ask-at-refine 1 of PLAN-V2-243).
- L3-2 (minor): `INV-REM-1` requires `required, call-bound` for `retry_budget` and `fix_budget` only; `waiver_wait_seconds` sits beside them in `BUDGET_CAPS` (`RemediationInvariants.java:106`) but may still be optional or defaulted, and the new message calls "the budgets" required (`:207-208`).
- L3-3 (minor): `ExplorerStore.setFavourites` refuses an empty enrolled set with a bare `IllegalArgumentException` (`:226-229`), so after the last project is un-enrolled the stale favourites and acts cannot be pruned through this path; the caller-supplied set is still read outside the lock, the first half of 53(b); the test asserts the type only.
- L3-4 (minor, rules): `composeStart` changed from `void` to a private `@Nullable Map` return (`WorkflowEngine.java:1566`), which `CLAUDE.md` forbids; the checked-in formatting of `WorkflowValidator.java:1447` carries the signature and the first statement of `checkReservedTargets` on one line (`checked`).
- Minor, test fixture: `ScenarioFixtures.java:756-759` seeds with `Integer.parseInt(<16 hex digits>, 16)`; a production-sized `QueueTaskId` would throw `NumberFormatException` there (test-only, not reachable today).
- Info, confirmed without defect: the refused `start` is returned as a value and no status is written (`WorkflowEngine.java:355-367`); the transactional `unwindToFallback` judges the version in force (`:852-873`); `START` at an entry is ignored (`:1478`); the config-key first segment (`WorkflowParser.java:873-876`); `ConfigKeyRegistry` refuses a key that differs from `value.key()`; the non-empty enum-list default is bounded per element and by `fits()`; the explorer window counts from the read day.

**Layer 2 (six gaps; the lane's "order none: no failing run was captured" is a skipped standing constraint, "a new test fails on the code it guards"):**
- **L2-1 (major):** 54(a) "no plan status was written" (`InstanceVersionEngineTest.java:548`) cannot fail: the refused-start cell runs through `uncommittedStep` (`:287-294`), which closes the transaction without committing, so a `persisted(...)` that only stages the write is never seen.
- **L2-2 (major):** 54(f) "nothing was written for a version without its mark" (`PlanInstanceStoreTest.java:247-248`) cannot fail: `recordComposed` stages through `transaction.create` and the transaction is never committed, so `readVersion(1)` is empty whatever the refusals staged. The report counts 54(f) as met.
- **L2-3 (major):** 34(a) wraps the type text in `echo()` (`UnitFrontmatterReader.java:813`) and adds no test; removing `echo()` again fails nothing.
- **L2-4 (major):** the transactional `stepOut` overloads (`WorkflowEngine.java:775-807`) have no test; only `unwindToFallback` is covered although the Done-when asks "a test per entry point".
- L2-5 (minor): the explorer window tests exercise `Activity.actsInWindow` only; `Snapshot.mostUsed(limit, today)`, the spec's named consumer, is called with a fixed day on fresh data, so ignoring `today` there survives; the day-29/day-30 boundary is untested.
- L2-6 (minor): `outline`, `realized`, `plan` and `empty_harvest` landing-check membership is untested; the `outcome == null` branch of the abort pin (`WorkflowValidator.java:1428`) is untested.
- The mutation arguments of the delivered cells that DO fail (54(a) refusal as a value, 54(g), both 54(b) cells, the 12(b) abort pin, 34(b), 34(d), 52(a), 80(b), 80(c), 40(a), 53(a), 53(b), 34(f)) were read by the leaf and hold.

**Layer 1 / documents (the plan's own statements):**
- **L1-1:** the 34(d) decision (a non-empty enum-list default) leaves `workflow-dsl.adoc:216-217` ("`[]` is the one bracket form") and `workflow-ast.adoc:172` false, `workflow-dsl/01-grammar.adoc:302` says "`[]` of the type", and no ADR records the decision; the guide, the specification and an ADR were not edited (`CLAUDE.md`: a plan writes the guide and one ADR per decision).
- **L1-2:** `doc/specification/workflow-dsl/09-plan-instance.adoc:128` says the landing variant is validated "at the project's choice in its setup and at a plan's start"; the check now also runs at four more events; the specification was not changed in the plan's own pull request.
- **L1-3:** the renumber 041→045 of the cap ADR is a pure rename: the heading still reads "ADR workflow-verify 041" (two ADRs carry the title 041) and `UnitGraphCycleScaleTest.java:275` still cites it.
- **L1-4:** the spec's item 47 recommendation ("derive the phase from the terminal's class") contradicts ADR `workflow-engine/015` (the operator's decision of 2026-11-09), so its "Test first" clause was never satisfiable as written; the validator pin was the compatible option.
- Not shown by reading: assembly units that declare `plan.aborted` or `epic.aborted` with an outcome id other than `aborted`, which the pin now refuses (owner-register E36); whether any shipped unit persists the end phase; whether the lane's local builds matched CI beyond the one `CoverageItemTest` flake.

**Conformance:** deviates at `CLAUDE.md` "absence is `Optional`" (`WorkflowEngine.java:1566`), "formatting clean" (`WorkflowValidator.java:1447`), "a plan writes the developer documentation of the packages it changes" (L1-1), and the plan's standing constraint "a new test fails on the code it guards" (L2-1 to L2-4). Conforms at `@UtilityClass`, assertion message lengths (21-55), test data from generators (contract literals marked; the key literals of `ConfigKeyRegistryTest` carry no contract note), no new hand-written fake, `pm-workflow` depends on `pm-core` alone, 58 files and no `pom` change.

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27). `plugin_version` is `unknown` too.
- Harness and model: `opencode`, `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2216` (executor skew `match`). `deliverables_done=0` of 5 (the lane's count: no deliverable is met as written).
- Builds: all routed `daemon_longpoll`, no fallback, no killed job; the daemon was shared and the waits ran 25 s to 1229 s. Local `verify` green at `a23f6e48` (13442 tests), `76f76961` and the merged head `11a39e4a`.
- Anomalies: (1) a partial plan: the lane opened a partial PR on the operator's selection ("open a partial PR") after "continue the whole plan now"; (2) the self-review sub-agent was **not run** (`self-review:not-run`), recorded as a skipped step; (3) one pre-existing flake, `CoverageItemTest.freezesTheMissedMethods` (`Generators.nonEmptyStrings()` yielding a blank name), passed on rerun; (4) CodeRabbit refused on its quota six times (13:20Z to 20:02Z), accepted at 21:33Z; Sourcery refused on a three-day quota (optional); (5) rule breaks the lane reports: one `sed` read, a temp file under `/tmp/opencode/`, one commit created with the wrong trailer domain and amended before the push.

## Routing and Merge Behavior

- Review: CodeRabbit (required, `review_complete_after_handling`) reviewed `52e81f85` with 11 threads and 3 body findings, all answered and resolved (2 body findings fixed in `76f76961`, 1 answered with a reason), then auto-reviewed the merged head `11a39e4a` (SUCCESS). The landing's numbers `unresolved_review_threads=0`, `review_body_findings_total=3`, `review_body_findings_handled=3`. Re-read on 2026-12-02 16:25Z: `review-gate` answers `unresolved_review_threads: 0`, `review_body_findings_total: 3` (agree), `review_body_findings_handled: 0` and `merge_allowed: false`. The handled count is the one number the provider cannot reproduce (a disposition lives in the lane's run, and the progress file has no `finding:` line, only the sentence "reversed body findings 3/3" at the gate read before the merge), so it is **not re-verified, never recorded as a difference**; the present `merge_allowed: false` is `undecidable` under the re-read rule (no gate-read time was retained).
- CI/merge: PR #698 `state: merged`, `merge_commit_sha c2cccb11f2f917f4dfb9e72ef46630a7df8c4f43`, head branch `fix/v2-161-workflow-engine-and-dsl-residue`, base `main`; `origin/main` had moved by 7 commits and was merged into the branch (`11a39e4a`); verify green on the merged head.
- Sonar (re-read by plain HTTP, `pullRequest=698`): `0` open issues, quality gate `OK`; the landing's `sonar_open_new_issues=0` agrees (6 findings on `a23f6e48` were fixed in `52e81f85`).
- Completeness: `landing-check` is `complete: false` with `missing_keys: total_tokens, plugin_version` (the recurring E27 pair), recorded in `epic.md` as an Open Defect; the landing is reconciled as far as its facts go.

## Reconciliation Actions

- [x] row `status` → `shipped` (the row was `running`, recorded on the operator's word)
- [x] row `pr` stamped `#698`
- [x] row `landing` stamped `landings/PLAN-V2-161.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-161-workflow-engine-and-dsl-residue` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and the layer-3 reading, queue annotation for PLAN-V2-243, the Decisions line
- [x] owner-register row E36 (the assembly's units under the new abort-terminal pin)
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-161-workflow-engine-and-dsl-residue-001.md` archived, then the pair of PLAN-V2-161 archived

## Follow-Ups

- L1-1 to L1-4, L2-1 to L2-6, L3-1 to L3-4 and the report's incomplete residue list, together with every item the lane left open: staged as **PLAN-V2-243** (WS-01, runbook, 6 deliverables: the closeout of the landed code, then the open items in four groups; one ask-at-refine: the events of the landing check, A skip `outline` and `realized` (rec) or B keep and state why, confidence 60). The operator wanted PLAN-V2-161 whole; the lane cut it itself at its PR cap, so the remainder is the same work and the scope rationale is recorded in the spec.
- Owed outside this repository: owner-register E36 (assembly units that declare `plan.aborted` or `epic.aborted` with an outcome id other than `aborted` are now refused by the validator).
- Reported to the operator at once: L3-1 (the landing check also refuses the server-driven `outline` and `realized` compositions of a running plan once its base branch became protected).
