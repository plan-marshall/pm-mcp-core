envelope_version=1
sender_type=plan
sender_id=rb-cl-40-phase-sub-workflows-sanity-phase-and-land-lane
epic=pm-mcp-core-closure
kind=landing
created=2026-12-12T18:03:26Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-40-phase-sub-workflows-sanity-phase-and-land-lane
epic=pm-mcp-core-closure
pr=#873
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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

guard: none on this harness (unenforced)

# Landing — PLAN-CL-40 (runbook lane)

Standing rules: s2 (2026-12-11), read in full; rules the spec names: R02, R05, R06, R07, R08, R10, R11, R12, R13,
R14, R15, R19, R20. First Instruction honoured: the skills `java-core`, `java-null-safety`, `javadoc`, `junit-core`
and `cui-testing` were read as standards before the work, and the first progress note records it.

## Deliverables

- **D1 — the seventh phase: met.** `Phase.SANITY_CHECK` (unit `phase-sanity-check`, call state `phases.sanity-check`,
  state prefix `sanity`), `MetricsRow.Phase.PHASE_SANITY_CHECK`, `FindingPhase.PHASE_SANITY_CHECK`,
  `WorkflowStatus.PHASES`, the four schema enums, `Phase.ofStatePrefix`, and the engine's phase report.
  Tests `PhaseTest`, `MetricsSchemaParityTest.sanityCheckPhaseRoundTrip`,
  `FindingSchemaParityTest.phaseWireNames`, `WorkflowStatusCodecTest.sanityCheckPhaseRoundTrips`,
  `WorkflowEngineTest.reportsTheSanityCheckPhase`; order `mutation-after` — the failing output came from the code
  reverted to `820d9a5c` (`SeventhPhaseBaseEvidenceTest.seventhPhaseValue`, 7 assertions fail;
  `pm-workflow/maven-2026-12-12-134627.log`). The references store has no codec: its row is proven at the schema level
  (`UnreadSchemaFilesTest.unplannedChangePhaseEnum`, and the base probe's `referencesSchemaAdmitsThePhase` failed at
  `820d9a5c`), which the PR states as met by form. Commit `d37cba7b1`.
- **D2 — lanes as a choice of phases: met.** `LanePhases`, the phase pruning in `InstancePruner`, the wildcard binding
  over every call that declares the argument, the zero-budget admission and `composition-rules.json` revision `4`.
  Tests `DefaultPlanUnitTest` (called phases per lane, the carried phase, the adopt reentry route),
  `InstancePrunerTest` (pruned phases, the non-policy binding), `CompositionRuleEvaluatorTest.land`,
  `PlanInstanceComposerTest.land`, `LanePhasesTest`; order `mutation-after` for the phases and the zero budget (base
  `maven-2026-12-12-134627.log`; the binding test fails when the fix is reverted, `maven-2026-12-12-135456.log`).
  Held rows, reported as held and tested: the lane entries `refine.analyze`/`outline.light`/`outline.light-gate`,
  `land_lane`, `actions=[retry]`, the allocation/`*/fix`/`*/loop_back`/simplify prunes, the static and runtime depth
  refusal (`WorkflowValidatorTest`'s `call-graph-depth.pmwf`, `SubWorkflowExecutionTest`), the phase carried into a
  called sub-workflow (`CallGraphExpansion.phases()`), and the security audit's findings-only run through
  `actions=[retry]`. Commits `10dd9b4e1`, `515079018`, `2db412883`.
- **D3 — the derived `change_type` and the read-only refusal: met.** `ChangeTypeDerivation`,
  `OutlineChangeTypeDecision`, the `OutlineChangeTypeRecorder` port, `ChangeType.fromWireName`, and the
  `change_type_scope_disagreement` refusal. Tests `ChangeTypeDerivationTest` (each type, mixed sets in the priority
  order, read-only sets, a revision, the evidence order, the port), `OutlineCoverageTest` (the refusal per mutating
  intent with a `read` control); order `mutation-after` — the derivation's classes are absent at `820d9a5c`
  (`maven-2026-12-12-130731.log`) and the refusal fails there (`maven-2026-12-12-134627.log`). The record parts of
  Tasks 4 and 5 (`IntentAcceptance`'s seeded claims, `OutlineCodec`'s refusal of `scope_estimate`/`added_dependencies`,
  `PlanHistory`) hold at `820d9a5c` and stay green; no submission-level Task 4 gap remains (the `submit:outline` route
  is owed to `plan-marshall-mcp`). Commit `ac95159fd`.
- **D4 — the simplify step and the statements: met.** `SimplifyStepPlanTest` runs the step on a fixture plan end to end
  and in a `land` plan pruned; order `none` (the test is green at `820d9a5c` too, `maven-2026-12-12-130708.log`).
  The roster wiring is held (order 5, the review task without a write tool, the apply through
  `finalize.settle-commit`). The statements: the five developer guides, `core-store`/`core-findings`, the three ADRs,
  the `PM-WF-16`/`PM-IMPL-5` traceability lines, and the package file's truth. Commits `2568bbece`, `afa5a7529`.

Per-head test runs: pm-workflow 10,720 tests and pm-core 7,166 at `d37cba7b1`; the merged head `9d0d26abc` ran
`verify -Ppre-commit` (16,197 tests) and CI's build/integration workflows green. No Done-when is claimed beyond its
evidence; the PR's Test evidence section carries the orders for a later reader.

## Personas and skills

`persona-implementer` for all four deliverables (the spec's `Persona:` line). Declared skills per deliverable:
D1/D2 `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`; D3 adds `java-lombok`; D4 adds
`pm-documents:ref-asciidoc`. Skills added for surface drift: none (the `workflow.classification` and `workflow.unit`
packages were reached by the text and their guides were updated).

## Hypotheses

- D1's `OBSERVED` claims (six phase values, no sanity-check string, the specification's `phase-sanity-check` between
  execute and finalize): confirmed at the branch base.
- D3's `OBSERVED` claim (no derivation; `change_type_scope_disagreement` nowhere; `OutlineValidator` checks only three
  things): confirmed.
- D2's `OBSERVED` claim (the `land-lane` binding and prunes, no `fix_budget` rule): confirmed at revision `3`.
- D4's `HYPOTHESIS` (the simplify step's roster wiring is what is missing): **refuted** — the descriptor, the review
  task and the apply already hold (`SimplifyStep.java:67-96,101-108,161-181`); only the fixture-plan test and the
  statements were built.

## Findings

Self-review rounds (general agent with `persona-code-reviewer`): round 1 **blocker** — the land rule's `fix_budget`
binding reached policy calls only; fixed (`InstancePruner` binds every call that declares the argument) with a test.
Round 1 majors — false doc claims of the binding, the missing security-audit statement, stale "six phases"/"twelve
units" in several guides and Javadocs, and the D1/D3 evidence orders; all corrected. Round 2 — `workflow-unit`'s
corpus paragraph and five unit Javadocs still said six; the binding test lacked a failing-without-the-fix artifact
(mutation-after run added); ADR 030 misattributed the security-audit mechanism; `CompositionRules` overclaimed;
corrected. Round 3 — clear except two progress-record citations, corrected. No finding is open.

PR comments: CodeRabbit's inline **major** (adopt `reentry` to a pruned execute call) — fixed in `2db412883` (the adopt
finalize call routes `reentry` to `handed_back`; `DefaultPlanUnitTest.adoptLaneRoutesReentryToTheHandBack`), replied and
resolved. CodeRabbit's **minor** (the phase-prefix fallback ran for every scope) — fixed in `9d0d26abc` (plan scopes
only; `WorkflowEngineTest.nonPlanScopeIgnoresThePhasePrefix` fails pre-fix, `maven-2026-12-12-170640.log`), replied and
resolved. Review-body findings, each disposed: `outside-diff 1` (INV-SANITY-1 not enforced before the sanity check) —
`PLAN-CL-57` owns the sanity-check phase's invariant; the spec puts the finalize pipeline and the sanity-check steps
out of scope; `nitpick 1` (the settle route pinned by a constant) — the engine-driven route needs the assembly's
finalize unit states; this plan pins the descriptor's route. Sonar: 4 issues on the first head (two S6213 `record`
names, one S1192 literal, one S5778 test lambda), fixed in `cd7765443`; the read is 0 confirmed on every later head.

## Reviewers

- `coderabbitai` (required, quota-limited, review-complete-after-handling): reviewed `cd7765443` at 14:38 (1 inline
  major, disposed and resolved) and `b6da719cd` at 16:49 (1 inline minor, disposed and resolved). Trigger history:
  `@coderabbitai review` at 14:06, then 15:09/15:34/15:58 (rate-limited, 15 then 37 minutes), `@coderabbitai full review`
  at 15:59 and 16:38; the review at 16:49 followed. `review-gate` never credited the review: its in-process read
  returns `required_review_missing` and `review_body_findings_total: 0` while the provider surfaces carry the review and
  its marker. The operator authorized the merge at `9d0d26abc` naming that gap (see below).
- `sourcery` (optional): refused on its monthly quota (10,000 reviewed lines; resets 2026-12-21); optional, no gate.

## Operator questions

1. "PR #873 ... `review-gate` returns `required_review_missing` although the CodeRabbit review at `cd7765443` and its
   disposed findings are on record; how should I proceed?" — options {wait for CodeRabbit and retry (Recommended),
   stop and leave PR #873 open}; selected **"Wait for CodeRabbit and retry"**.
2. Round 2: "… CodeRabbit reviewed `b6da719cd`, the minor is fixed in `9d0d26abc`, and `review-gate` still returns
   `required_review_missing` because its read does not see the review surfaces; authorize the merge at `9d0d26abc` or
   stop?" — options {authorize the merge at `9d0d26abc` (named gap: reviewer `coderabbitai`, head `9d0d26abc`), stop
   and leave PR #873 open}; selected **"Authorize the merge at 9d0d26abc"**.

Free-text operator messages: none.

## Rule check

Guard: **none on this harness (unenforced)**. Self-reported shell file operations (the harness has no guard): read-class
`find`, `ls`, `grep`, `tail`, `sed -n` on `.plan` files and the worktree; `rm` of the base worktree's copied test files
and the removed worktree; `cp` of the plan's tests into the base worktree; `git show HEAD:<path> > <path>` to restore
four tracked files the base recipe had overwritten; and one **rule break**: `sed -i` to apply the "six→seven" sweep
instead of the edit tool (the remaining doc corrections used the edit tool). No `.plan/orchestrator` write was made by
the lane; the base worktree was created, used and removed (clean), and `plan-doctor`'s dangling-worktree report was the
owed cleanup, discharged.

Spec read: `spec_source=ledger_worktree`, no `spec_differ` marker. `executor-skew`: `match` (executor and lane text
0.1.2266). Re-read at the head of `main`: `origin/main` `cd9537259` at setup and `6519f6464` at the pre-merge check
(merged into the branch in `b6da719cd`); the base evidence stands at `820d9a5c`.

Assertions removed or relaxed, named: `CompositionRulesTest.shippedRulesRestricted` (relaxed for the zero-budget
exception) and `InstancePrunerTest.otherLaneGuardPrunesNothing` (removed; it asserted land/adopt prune no state, the
opposite of the built contract, and is replaced by exact per-lane assertions). The Escape's hand-written-doubles scan
baseline gained one `PrimitiveOutcome` fixture enum (`SanityOutcome`), which the standing constraint's letter touches;
it is a fixture enum, not a collaborator double.

## Build server

Setup preflight: `down` (`unreachable`). Every build ran in-process
(`mechanism=in_process_fallback`, `reason=unreachable`); no build was submitted, no build degraded differently and no
job was killed, so no fallback or retry is listed beyond that. Builds: two full `verify -Ppre-commit` runs before the
PR, one after each review fix and one after the main merge; `verify -Pcoverage` and
`verify -Pintegration-tests -pl pm-core -am` each once at the head before the merge. The `runtime_stamp_reason` was not
reported; `plugin_version` stayed `unknown`.

## Residue

Owed to `plan-marshall-mcp`: `plan.pmwf` with its seventh call state, the seven phase units, `phase-sanity-check.pmwf`
with its `fix_budget` call-site argument, the default `land.*` unit text with `fix_budget=0` and their drift test, the
`submit:refine`/`submit:outline` route that wires `OutlineChangeTypeRecorder` to `PLAN-CL-32`'s decision log, and the
lane entries' unit text and the drill-down diagram (with `pm-mcp-clients`). Owed to the specification owner (R05): the
read-only `store-schemas/03-findings-and-review-records.adoc:21` still says the light and deep lanes call all *six*
phases; the plan's spec marks that file read-only, so the correction is named in the PR instead. Residue of the lane
itself: the `review-gate` read gap (it does not see review surfaces in this environment) is reported here and in the
operator questions; it did not change the merge decision, which the operator made on the read surfaces of the head.
