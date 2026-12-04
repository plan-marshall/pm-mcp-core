envelope_version=1
sender_type=plan
sender_id=rb-v2-263-remainder-of-243-and-161-immunity-of-outline-and-realized-and-the-groups-a-b-c
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T17:31:42Z

# Landing — PLAN-V2-263 (runbook lane)

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-263-remainder-of-243-and-161-immunity-of-outline-and-realized-and-the-groups-a-b-c
epic=pm-mcp-core-m2-m4-v2
pr=#739
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=2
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
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: **r8**; R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20.
Question 1 (ask-at-refine, R07): the operator selected **(A) enforce the immunity in the composer**.

## Deliverables

### D1 — the immunity of `outline` and `realized` — **MET**

- The Javadoc of `LANDING_IMMUNE`, ADR `workflow-plan/021`, `09-plan-instance.adoc:128` and `workflow-plan.adoc` agree with the code in one commit (R14). Met.
- The test composes both events with facts binding a different variant and fails on the scratch mutation that drops the comparison. Met, order `mutation-after`; `PlanInstanceComposerTest.landingImmuneKeepsTheAdmittedVariant`; failing run `40e289f0a` + scratch mutation, job log `dcd35ca8b4c044c3b6055a1f22671d0f` (`expected landing.main, was landing.pull-request`, both events); passed at `3cb72d161`. The admitted variant is `landing.main` and the later facts bind `landing.pull-request`, so the test distinguishes the previous version's variant from the template literal; it also asserts the header's plan-facts digest is the pinned facts' one.
- Commits: `4b64973b7`, `40e289f0a`, `3cb72d161`.

### D2 — the sentences and the unpinned fix — **MET**

- (a) ADR `workflow-dsl/018`: the printed double-quoted spelling, source order, the inline `call_value` rule and the PLAN-V2-161 provenance; `WorkflowPrinterTest` asserts the printed spelling. Met.
- (b) `CompositionRule.Empty` agrees with `Unset` that the no-realized-footprint invariant is the caller's outside the parser. Met.
- (c) ADR `workflow-engine/015`: completed the scope-end inventory (`start-epic.abandoned`/`refused`, `project.abandoned`) and said the end-phase claim is read from the State Catalogue, not the units; the recipe unit's terminal is a sub-workflow end, not a scope end (CodeRabbit's correction). Met.
- (d) `workflow-engine.adoc`: the entry-id scope sentence holds only for plan- and epic-typed statuses. Met.
- (e) `ScenarioFixtures.QueueTasks`: the seed uses the unsigned maximum and `create` skips an id the queue already holds; `ScenarioReplayRunnerTest.shouldContinueAboveAHighBitSeed`. Met, order `mutation-after`; failing run `96a9370f5` + scratch mutation, job log `57bfdcf5e10849848779682612f5596c` (`expected qt-8000000000000001, was qt-0000000000000006`).
- (f) `ExplorerStore.setFavourites`: the guard keys on the requested favourites, the `SettingsConflict` precedence is stated, and `core-store.adoc` and `ExplorerStoreTest.staleRevisionBeforeTheEmptyEnrolledRefusal` agree. Met, order `none` (the precedence is existing behaviour).
- Commits: `96a9370f5`, `40e289f0a`, `3cb72d161`, `bca6758ef`, `bed3f68b7`, `9b2add023`.

### D3 — the remainder, group A — **LEFT OPEN**

Not reached in this run. Items 12(a), 54(j), the rest of 34(c), 52(b)(c)(d), 79(a)-(j), 80(e). This is a deviation from the plan's Done-when; the item-by-item outcome is below.

### D4 — the remainder, group B — **CUT (scope valve)**

Items 38(d)(e)(g)(h), 51(a)-(h), 53(c)-(g), 40(c)-(h). Cut by the spec's scope valve: the archived PLAN-V2-161 spec is 99 files; this closeout adds its own files; the 100-file pull-request cap is passed.

### D5 — the remainder, group C — **CUT (scope valve)**

Items 71(a)-(e), 78(a)-(g), 84(a)-(f)(h)(i).

## Item outcome table (archived PLAN-V2-161)

| Item | Outcome |
|------|---------|
| 12(a) | left open (D3) — the INV-PLAN-1 entry-start guard was not built; the operator selected it on 2026-12-01; the 243 re-ground's substantive reason stands (`requireDominatorsOf` takes dominance over every starting state, so no plan-phase state dominates every execute target) |
| 12(b) | delivered earlier (the validator pin of the abort terminals; one of the eight ask-at-refine answers of PLAN-V2-161, not reopened) |
| 12(c) | delivered by #556 (`1339e53f`) |
| 34(a)(b)(d)(e)(f) | delivered earlier (PLAN-V2-243); not this plan's remainder |
| 34(c) rest (Rule 6 cases, restored assertion) | left open (D3) |
| 34(g) | delivered by PLAN-V2-243 |
| 38(a) | settled by #556 |
| 38(d)(e)(g)(h) | cut by the scope valve (D4) |
| 40(c)-(h) | cut by the scope valve (D4) |
| 47 | cut by PLAN-V2-243 (its test-first clause is unmeetable as written) |
| 51(a)-(h) | cut by the scope valve (D4) |
| 52(a) | decided/implemented earlier (the `config_key` first segment restricted to three stems; one of the eight answers, not reopened) |
| 52(b) | cut/owed to PLAN-V2-15's spec in the ledger (the 243 landing cut it; not verifiable here) |
| 52(c)(d) | left open (D3) |
| 53(a) | delivered by PLAN-V2-243 (the read-day window) |
| 53(b) | delivered by PLAN-V2-243 (the `setFavourites` lock/read) |
| 53(c)-(g) | cut by the scope valve (D4) |
| 54(a)-(c)(f)-(i) | delivered or classified earlier (PLAN-V2-243 landing) |
| 54(j) | left open (D3) |
| 59 | delivered by #536/#541 |
| 71(a)-(e) | cut by the scope valve (D5) |
| 78(a)-(g) | cut by the scope valve (D5) |
| 79(a)-(j) | left open (D3) |
| 80(a)-(d) | delivered earlier (#556 and PLAN-V2-243) |
| 80(e) | left open (D3) |
| 83 | delivered by PLAN-V2-243 |
| 84(a)-(f)(h)(i) | cut by the scope valve (D5) |
| 84(g) | delivered by PLAN-V2-243 |

## Personas and skills

- D1: persona `implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc` — loaded.
- D2: persona `documenter`; skills `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`, `pm-documents:ref-documentation`, `pm-dev-java:junit-core`. `ref-asciidoc`, `javadoc` and `junit-core` were loaded; `persona-documenter` and `ref-documentation` were not loaded as separate skills (a rule deviation: the documenter work used the loaded skills and the reviewer lenses).
- D3-D5: skills named but not loaded (not worked).
- Surface delta: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanFixtures.java` (the landing-axis fixture) is edited though the spec's Expected Surface does not name it; recorded per R19. `skills added: none`.

## Hypotheses

- "The assembly pins the facts at `outline` and `realized`" (owed-outside `plan-marshall-mcp`): not shown by reading in this repository. The enforcement no longer rests on it.
- "No shipped unit persists an end phase for a non-aborted terminal": not shown by reading in this repository; the shipped units are the assembly's. ADR `workflow-engine/015` now says the claim is read from the State Catalogue text, not from a read of the units.

## Findings

Self-review rounds (persona-code-reviewer, sub-agent):
- Round 1: M1 plan-facts digest was pre-pin → fixed; M2 inventory missed `project.abandoned` → fixed; M3 printer test weaker than the ADR → fixed; M4 D1 test could not tell the previous variant from the template literal → fixed; L2 no-call-site case unnamed → fixed; L3 `mostUsed` idle-window sentence → fixed; L6 spelling → fixed. L1 (plan-level provenance) accepted as documented behaviour; L4 (seed-test literals) fixed; L5 (`PlanFixtures.java`) recorded.
- Round 2: N1 wording "plan unit" vs composed files → fixed; N2 digest assertion untested → fixed; N3 fixture comment/instant → fixed.
- Round 3: clear; L1 confirmed not a defect; no new defects.

CI: no findings. Sonar: `java:S5778` on `ExplorerStoreTest` (1 confirmed at `3cb72d161`) → fixed in `bca6758ef`/`bed3f68b7`; 0 confirmed at `bed3f68b7`, `9b2add023`, `bac35e254`.

PR review (CodeRabbit, at `bed3f68b7`): two Minor findings, both fixed in `9b2add023`:
- `finding: coderabbit inline c8ac5fa5 — 9b2add023` (the recipe unit's terminal is a sub-workflow end, removed from the scope-end inventory)
- `finding: coderabbit inline d713bd22 — 9b2add023` (the seeded counter now skips an occupied id at the unsigned top)

## Reviewers

- `coderabbit` (required; `quota_limited`; `review_complete_after_handling`): triggered 14:06Z and 14:18Z on `bca6758ef` — refused (rate limited); waited 90 minutes; re-triggered 15:49Z — refused; posted the escalated `@coderabbitai full review` at 16:35Z — accepted; reviewed `bed3f68b7` at 16:42Z (COMMENTED; the summary's `final_review_risk_coverage` names `bed3f68b7`, `kind=reviewed`). Both findings handled; the exemption applies, so no re-trigger after `9b2add023`/`bac35e254`.
- `sourcery` (optional; `quota_limited`): refused on its own budget (250,000 diff characters) — not gating.

## Operator questions

1. Asked: "How should the immunity be made true?" — options (A) enforce in the composer, (B) state in the sentences; selected **(A) Enforce it in the composer (spec-recommended)**.
   No other question was asked; no free-text operator message was received.

## Rule check

- guard: none on this harness (unenforced). The run's own actions are checked: scripts through the executor, builds through the build map, CI through `ci`, no `gh`/`glab`, no `git grep`, no `sleep`, one command per call, temp files under `.plan/temp/`, no edit under `.plan/orchestrator/`.
- One rule break: a `tail -60` of a routed build's log file (a shell file-read; the lane sanctions opening the `log_file`, but it should have been the Read tool).
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker. `executor-skew`: `match` (executor 0.1.2235, lane 0.1.2235).
- The `persona-documenter`/`ref-documentation` skills were not loaded for D2 (see Personas).

## Build server

- Setup preflight: `ready`. Every build was routed to the daemon (`daemon_longpoll`); no `in_process_fallback`, no launch-fault retry, no killed job. Some builds queued behind the worktree's own lock; none were backgrounded. The final merged-head gate is `verify -Ppre-commit -pl pm-core,pm-workflow -am` (9269 tests); earlier per-module gates: `verify -pl pm-workflow -am` (9248), `verify -pl pm-core` (6005).

## Residue

- D3 left open and D4/D5 cut, as above. The next closeout needs no re-analysis of the 243-classified items; the table names every item.
- `plugin_version` and `total_tokens` are `unknown` (the resolve reports no plugin version; no token counter is available).
