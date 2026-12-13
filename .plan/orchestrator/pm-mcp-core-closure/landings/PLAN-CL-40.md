# Landing Analysis: PLAN-CL-40 — The phase sub-workflows: the seventh phase, the lanes as a choice of phases, the derived change type

epic: pm-mcp-core-closure
workstream: WS-07
pr: #873 (merge commit `1ba875a43`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message
> `rb-cl-40-phase-sub-workflows-sanity-phase-and-land-lane-001.md` (revision 0) after the claims were checked against
> git, the CI abstraction and the merged files. `landing-check`: `complete: false` — `total_tokens` and `plugin_version`
> are `unknown` in the lane's facts, so those two figures are not measured here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — `sanity-check` is a phase of the engine and every store that admits a phase | shipped-as-specified | `Phase.SANITY_CHECK`, `MetricsRow.Phase`, `FindingPhase`, `WorkflowStatus.PHASES`, the four schema enums (`status:63`, `metrics:39`, `finding-record:43`, `references:39`) gain the one value; parity or round-trip tests exist for each store; the config key `workflow.plan.phase-sanity-check` was rightly not added. The references store has no codec; its row is met by form. |
| D2 — the lanes as a choice of phases, the land lane's `land.*` sub-workflow | shipped-as-specified, one premise partly wrong | `LanePhases` (land prunes refine, outline, plan; adopt those plus execute and sanity-check), phase pruning in `InstancePruner`, the wildcard binding over every call that declares the argument, the zero-budget admission and `composition-rules.json` revision 4. The held rows are reported as held. |
| D3 — the server-derived `change_type` and the read-only refusal | shipped-modified | `ChangeTypeDerivation`, `OutlineChangeTypeDecision`, the `OutlineChangeTypeRecorder` port, `ChangeType.fromWireName`, the `change_type_scope_disagreement` refusal. The refusal per mutating intent is shown for `write-new` and `delete` only; `write-replace` has no test (L2-3). Nothing calls `ChangeTypeDerivation.append` in this merge; the acceptance wiring is owed to the assembly. |
| D4 — the simplify step's fixture-plan test and the statements | shipped-modified | the HYPOTHESIS that the roster wiring was missing was refuted by the lane and only the fixture-plan test and the statements were built; the test is weaker than "end to end" says (L2-4). Six developer guides were changed where the narrative says five. |

Surface delta (`landing-check`, declared 43 / realized 61, `expansion_detected`): 33 paths outside the declaration were
changed and 15 declared paths were left alone. The additions are the production and test classes of the three packages
the deliverables reach (`classification`, `unit`, `plan`, `engine`), six developer guides, three ADRs
(`workflow-ast/005`, `workflow-plan/030` and `031`), `WorkflowStatus.java`, `ValidationFixtures.java`,
`PlanFixtures.java`, `UnreadSchemaFilesTest.java` and `composition-rules.json`. The spec's declaration under-counted a
change that reaches the `workflow.classification` and `workflow.unit` packages by the text of D2 and D3; no collision with
a running plan is on record, so no spec is corrected under the same-act rule, but the declaration of every staged plan
that lists `WorkflowStatus.java` (declared by `PLAN-CL-14`, `-16`, `-17`, `-18`, `-19`, `-32`, `-41`, `-42`, `-43`, `-54`,
`-83` and `-88`) was predicted against a base that has since changed; the re-gate reads their overlaps afresh.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, target resolved from `orchestrator.analyze`), by reading only:
no build, no test run, no write; 61 files, so the leaf read the production code and the tests that carry the Done-whens.
The orchestrator re-read at `1ba875a43`: `InstancePruner.java:340-352`, `CompositionRules.java:360-368` and `:399-407`,
`OutlineValidator.java:148-168`, the test names of `OutlineCoverageTest.java`, `SimplifyStepPlanTest.java:55-70`,
`hand-written-doubles.txt:68-72` and the merge's file list for ADR 026. Points not re-read are unverified leads. The test
counts (10,720, 7,166, 16,197), run ids and CI per head are the lane's, `not_shown_by_reading`.

- **Verdict:** layer 1 — 2 minor, 1 info; layer 2 — 5 minor, 3 info; layer 3 — 2 minor (one `not_shown_by_reading`),
  3 info. No blocker, no major.

### Layer 1 — Specified

- **L1-1 (minor, lead):** D2(b) says the rule that runs `security-audit` findings-only is still to build; the
  specification's own row says a land plan is findings-only through the existing `actions=[retry]` binding. The lane
  reported the row as held and ADR 030 says so.
- **L1-2 (minor, lead):** `store-schemas/03-findings-and-review-records.adoc:21` says the light and deep lanes call "all
  six" phases while its intro says seven; the plan marked the file read-only, so the contradiction ships. The lane owes it
  to the specification owner under R05.
- **L1-3 (info):** premises and Done-whens agree with `main` for `adopt` (`LanePhases` prunes the sanity check there).

### Layer 2 — Implemented

- **L2-1 (minor, checked by the leaf):** `SeventhPhaseBaseEvidenceTest` is explained by no deliverable and is not in the
  Expected Surface: it is base-commit scaffolding ("at the base commit … at the head every assertion holds"), mirrors
  checks `PhaseTest`, `DefaultPlanUnitTest` and `OutlineCoverageTest` carry, asserts a mirrored cardinality
  (`assertEquals(7, …)`, `:67`) and spells `change_type_scope_disagreement` as a literal.
- **L2-2 (minor, checked by the leaf):** the narrative names two relaxed assertions
  (`CompositionRulesTest.shippedRulesRestricted`, `otherLaneGuardPrunesNothing`) and omits a third: the adopt-prune test in
  `InstancePrunerTest` changed from `assertEquals(List.of(adopt), pruned.pruned())` to a list filtered by reason. The spec
  says no assertion is weakened; the change is justified (phase prunes are now listed too) but unnamed.
- **L2-3 (minor, checked):** `OutlineValidator.readOnlyScope` refuses `write-new`, `write-replace` and `delete` on a
  read-only deliverable and admits `write-conditional` (`:148-168`); `OutlineCoverageTest` has tests for `WRITE_NEW`
  with a `READ` control and for `DELETE` on an analysis deliverable, and none for `WRITE_REPLACE` or the admitted
  `write-conditional` case, so deleting the `WRITE_REPLACE` branch leaves every test green. The spec asks for "the refusal
  per mutating intent with a read control".
- **L2-4 (minor, checked for the call shape, the helpers not re-read):** D4's "runs the step end to end" is overstated:
  `SimplifyStepPlanTest` calls the static helpers `reviewFacts`, `recordProposals` and `apply` in sequence and never drives
  the engine or the finalize states; `:67` compares `SimplifyStep.SETTLE_STATE` with `applied.settleState()`, which the
  leaf reads as returning the same constant (`SimplifyStep.java:222-223`), so it cannot fail; `:61` compares
  `SIMPLIFY_ORDER` with the order of the test fixture `PlanFixtures.FINALIZE_STEPS`, not the production roster. The
  land-prune test can fail. The lane itself says this test is green at the base.
- **L2-5 (minor, lead):** the Traceability rows the spec asks for under `PM-WF-16` and `PM-IMPL-5`: the seventh-phase block
  is under `PM-WF-16`; the derived-`change_type` block (`Traceability.adoc:3884-3895`) sits under `PM-EXT-6`, where ADR 031
  names `PM-WF-11` and `PM-IMPL-5`; there is no row for the simplify fixture-plan test.
- **L2-6 (info, checked):** the baseline `hand-written-doubles.txt` gains `InvariantFixtures#SanityOutcome#1`
  (`:70`) and no ADR 026 file is in the merge, though CLAUDE.md says a new hand-written double needs the ADR amended; the
  lane admits it "touches the letter".
- **L2-7 (info):** `doc/plans/README.adoc [append]` is declared and not in the diff; the narrative's "five developer
  guides" is six (`ast`, `classification`, `finalize`, `plan`, `unit`, `verify`).
- **L2-8 (info, checked by the leaf):** D1's stores, the three ADRs and the unchanged `CallGraphExpansion`,
  `LaneEntryIds`, `SimplifyStep` and `EffectiveConfigKeys` hold.

### Layer 3 — Correct

- **L3-1 (minor, checked at `:347`):** `InstancePruner` records only a policy call in the header's `policy_calls`
  (`:347-349`); the sanity-check call's `fix_budget=0` appears only in the rewritten state's `paramBindings` with no
  provenance entry, while the class Javadoc (`:42`) claims it "names every effect with its provenance". A reader of the
  header cannot see that the rule zeroed the sanity-check budget.
- **L3-2 (minor, `zero()` re-read, the parameter set not):** `CompositionRules.zero()` lets a rule lower any parameter in
  `CompiledInvariants.remediationBudgetParameters()` to the integer literal `0` (`:360-366`, `:399-406`), while the class
  Javadoc says the invariants stay the authority over every budget a rule may not lower to zero. Whether a zero
  `waiver_wait_seconds` means "no wait" or "unbounded" is not shown by reading; only `fix_budget` is shipped.
- **L3-3 (info):** `ChangeTypeDerivation` hard-codes the priority order that `ChangeType.priorityOrder()` also holds; an
  outline with no deliverables derives `VERIFICATION`; nothing in this merge calls `append`.
- **L3-4 (info, checked by the leaf):** the engine's phase-prefix fallback now runs for plan scopes only; the guard is
  correct (stack frame, then call state, then the plan-only prefix), but `nonPlanScopeIgnoresThePhasePrefix` would pass
  vacuously against the base.
- **L3-5 (info, checked by the leaf):** lane pruning reads correct: land prunes refine, outline and plan; adopt adds
  execute and sanity-check; entry states are never pruned; deep and light prune nothing; land binds `actions=[retry]`, so
  no `fix_requested` reaches the pruned `outline.rework` path. No defect found.

### Conformance to the Project's Own Rules

The leaf reports 6 of 9 rules conforming (assertion messages 29–55 characters, EasyMock only, no generic catch,
`@UtilityClass` and `@Builder`, `Optional` and `@Nullable`, schemas byte-stable except the one enum value) and three
deviations: the new hand-written double without an ADR 026 amendment (confirmed by the merge's file list), test data
literals in `SimplifyStepPlanTest` (`new/Copy.java`, `old/Library.java`) and `SeventhPhaseBaseEvidenceTest` that no comment
marks as contracts, and a mirrored enum cardinality in `SeventhPhaseBaseEvidenceTest.java:67` (`junit-core`).

## Minors kept here (no deliverable)

All findings stay in this record under the default plan profile; no follow-up becomes a spec without the operator's word.
Carry-forward by name: L1-2 and L2-5 (specification and traceability corrections) and L2-6 (ADR 026) belong to a plan of
this repository that touches those files; `PLAN-CL-42` (the router) and `PLAN-CL-54`, `-57` (the sanity-check phase's
steps) build on the seventh phase and the lane pruning and should read L3-1 and L3-2.

## Metrics and Anomalies

- Lane harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2268`; `total_tokens` and
  `plugin_version` `unknown`.
- Review gate (`runbook_lane review-gate --pr-number 873`): 0 unresolved threads, 0 body findings, `merge_allowed: true`.
  Sonar: 0 open new-code issues and quality gate `ok` per the lane (not re-read).
- The largest landing of the wave (61 files) and the widest surface expansion (+33 / -15 against the declaration).

## Routing and Merge Behavior

PR #873 merged as `1ba875a43` through the merge queue; the merged head `9d0d26abc` ran `verify -Ppre-commit` per the lane
and CI's build and integration workflows green. No operator question was asked.

## Reconciliation Actions

- [x] queue row `PLAN-CL-40` → `shipped`; `pr` 873; `landing` `landings/PLAN-CL-40.md`;
  `plan_marshall_plan_id` `cl-40-phase-sub-workflows-sanity-phase-and-land-lane`.
- [x] inbox message archived; row and spec archived with `archive-plan`.
- [x] `PLAN-CL-75`'s dependency on `PLAN-CL-40` is now satisfied (see the re-gate).

## Follow-Ups

None staged. Open for the operator's word: whether L1-2, L2-5 and L2-6 become deliverables of a staged plan that touches
those files.
