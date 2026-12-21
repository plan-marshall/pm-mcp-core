# Landing Analysis: PLAN-CL-56 — Finalize pre-merge barrier, waiver lookup, ADR numbers and outcomes

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1133 (merged by the merge queue as 2e4b02acc1a9c0c3fc7c4ce761d7349746358db5, 2026-12-21)

> Landing record for PLAN-CL-56, a runbook-lane run (sender `rb-cl-56-finalize-pre-merge-barrier`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1133 merged. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane). Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:clear`; lane: `deliverables_done=5` of 5; Sonar 0 open new issues, gate ok; CodeRabbit nine threads and five body findings handled; the lane built with the build server down (79 in-process builds).
- The leaf read git only (no build, no test run); the test-first run logs `maven-2026-12-20-*.log`, CI and Sonar state were not verified by the leaf.

## Surface delta (declared 29, realized 324)

**The realized count is noise.** 291 of the 324 files carry nothing but a repo-wide import-order rewrite of the quality gate (a doubled blank line and `lombok`/`org` imports moved ahead of the project imports). 33 files are substantive. Declared and not realized (six), all explained: `doc/log-messages/pm-core.adoc` and `pm-workflow.adoc` (no new class logs), `store-schemas/14-plan-instance-waivers-questions.adoc` and `WaiverConsumptionLog.java` (read-only; ADR `core-store/140` says `WaiverLookup` computes the consumption record and the assembly appends it), `WorkflowGenerators.java` (dropped), and the two `NNN` ADR placeholders (numbered 011 and 015). Added: ADR 018 (codec count), ADR 035 (a line pin moved by the import rewrite), `ReviewParticipationRecordGenerator`, and three builder-exception baselines.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 predicate 1, zero unhandled findings, late accept | shipped | security and `security_guard_removed` never waived (`BarrierPredicates.java:738-742,790-793`; `WaiverLookup.java:243-245`); `BarrierPredicatesTest` has a case per disposition |
| D2 predicate 2, participation on HEAD, review state | shipped | an older-HEAD record never satisfies (`:621-634`), an author mismatch never satisfies (`:588-589`); the "highest round only" rule is an addition that only ADR 015 records (m2) |
| D3 waivable gates, lookup, consumption | shipped | the plan's "already consumed" case does not exist: the store schema (`store-schemas/14`, `met` and `raise`, plan-scoped reuse) has no consumed state, so `WaiverLookupTest` cannot test it; the landing message does not say so (m1) |
| D4 ADR number at landing | shipped | clash logic tested (base clash, clash among new ADRs, reserved slots, no base commit); the commit and push are owed outside |
| D5 base-red outcomes and statements | shipped | the operator-path matcher is defective (M1) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `2e4b02acc`; the major was re-read by the orchestrator at the merge commit.
- **Verdict:** **0 blockers, 1 major, 15 minors.** Every traced test calls production code and can fail (m5 is the only near-tautology). The barrier refuses on every indeterminate, absent or unreadable input it reads (findings store, CI read without `COMPLETE`, no participation record, unanswered roster, mixed pull requests, malformed input). `BarrierEvaluator` and `AdrLandingNumbers.confirm` have no production caller; that is the assembly's.

### Major (layer 3, with a layer-2 test gap)

- **M1 (re-read at the merge)** `BarrierEvaluator.matchesGitPathspecGlob` (`:439-443`) and `compileOperatorGlob` (`:455-567`) quote every character into a regex that must match the WHOLE path. An operator path `pm-core/secret` or `pm-core/secret/` never matches `pm-core/secret/X.java`, so a footprint inside the operator's directory passes the barrier instead of `pass_hand_back` with `operator_path`. Spec phase-workflows 05 (`:299`) and ADR `workflow-finalize/015` point 2 say "git pathspec glob semantics", under which a named directory matches as a prefix. A slash-less glob matches the basename (`:441`). `BarrierEvaluatorTest.java:219,239,252` test only `**` forms; the roughly 110-line translator has no test for `*`, `?`, a bracket class, an escape or the directory form. Placed as **PLAN-CL-55 deliverable 7**.

### Minors (kept in the record)

- **L1:** m1 (above, D3); m2 the highest-round rule (`BarrierPredicates.java:560-583`) is conservative and can false-fail, spec 06 (`:168-172`) has no such rule; m3 a plan-scoped `findings:<class>` waiver auto-covers later findings: schema-correct but uneasy beside the hazard text of `PM-WATCH-PHASE-70`, no ADR argues it.
- **L2:** m4 `BarrierOutcome.operatorPathsMatched` carries the paths only, spec 05 (`:303`) wants each path with its glob (in PLAN-CL-55 D7(d)); m5 the `unreviewed_by_waiver` leg of `BarrierPredicatesTest.threeReviewStates` (`:700-735`) only exercises the `ReviewState` factory (the real path is covered in `BarrierEvaluatorTest` and `WaiverLookupTest`); m6 the glob translator has no test beyond `**` (in PLAN-CL-55 D7(c)); m7 `doc/plans/owed-outside.adoc` has no explicit row for the `waiver.lookup` consumption-append primitive or for the caller of `BarrierEvaluator` and `AdrLandingNumbers.confirm` (the landing message says it does); m8 `WorkflowGenerators` was not extended, four test classes redeclare private `head()`, `instant()` and `met()` factories.
- **L3:** m9 `BarrierEvaluator.java:272-275` ignores a non-admitted lookup silently and Predicate 1 decides coverage with its own copy of the waiver fold (`BarrierPredicates.java:775-808` against `WaiverLookup.java:74-79`): they agree today; m10 consumptions are returned on failing outcomes (`:250,317,358`) while spec 06 (`:215`) says the record names what let a merge through, no ADR argues this; m11 duplicate `@param botKind` (`BarrierPredicates.java:330-331`); m12 a `BaseResultSource.read` exception propagates out of `evaluate` (`:382`) and an empty but `COMPLETE` check list passes (`:335-342`); m13 `ReviewParticipationCodec.java:206` catches `NullPointerException` and the nested `Evidence` and `Refusal` constructor exceptions (`:229,260`) lack the codec's message prefix; m14 "last line wins" in `currentRecords` depends on list order and ignores `observedAt`, the order contract is not stated.
- **m15 the import rewrite is unstable:** before the merge `main` put project imports ahead of `lombok` and `org` (`StepCompletion.java` at `5fed614d8`); the gate moved `lombok` and `org` first, adds a doubled blank line even where no `lombok` import exists (`ArgSource.java`), and left some files alone (`WaiverRecord.java`). It moved a line-pinned reference (`doc/adr/035`, `RoleGrader.java:188` to `:190`). Whether the next gate run flips it back is not shown by reading; the churn touches the top of 290 files that PLAN-CL-38, -99 and -41 may also touch. Watch it when those plans land (a gate rewrite belongs in its own commit, not in a plan's PR).
