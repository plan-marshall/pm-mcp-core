# PLAN-V2-266: The remainder of PLAN-V2-264 and 161, group C: the carried items 71, 78 and 84

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
origin: the three-layer analysis of the landing of PLAN-V2-264 (`landings/PLAN-V2-264.md`, #749 `55ca80ef1`, the orchestrator's analysis of 2026-12-05). PLAN-V2-264 landed partially on the operator's word ("merge partial, then continue"); its deliverable 4 (group C) was not started. Groups A and B and the closeout are PLAN-V2-265; group C is staged apart so that the two plans are each a size a lane finishes (PLAN-V2-263 and 264 each ended partial with all three groups in one plan).
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-266-remainder-of-264-group-c-the-carried-items.md` and is queued as one row file, `queue/PLAN-V2-266.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names and the archived specs of PLAN-V2-161 and PLAN-V2-264 for the text of the numbered items.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r8`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message. Then read **the archived spec of PLAN-V2-161** (`plans/archive/PLAN-V2-161-workflow-engine-and-dsl-residue.md`) and **the landing records of PLAN-V2-243, PLAN-V2-263 and PLAN-V2-264** (`landings/`). The carried items 71, 78 and 84 of PLAN-V2-161, its Carried Open Items and its Re-Ground Records of 2026-11-23 to 2026-11-30 (BINDING over any older text of that spec) are the text of the deliverable below; this spec does not copy them.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10 (a new test fails on the code it guards: a failing run or a scratch mutation, by log id), R11 (an ADR number is read at the head of the directory), R12, R13, R14, R16, R18, R19, R20.

Plan parameters: R06 — developer documentation `pm-workflow/doc/developer/` and `pm-core/doc/developer/` (the guide each change touches); ADR directories `pm-workflow/doc/adr/{package}/` and `pm-core/doc/adr/core-store/` (one ADR per design decision taken, a new number read at the head); layout WS-01. **Read the skills first (R20):** `java-core`, `junit-core` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java/skills/`, `cui-testing` of `pm-dev-java-cui`, and `ref-asciidoc` of `pm-documents`; say in the first progress note which you read. **Run the self-review round (`persona-code-reviewer`, up to three rounds) before the pull request: the lane of PLAN-V2-264 skipped it.** After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

Deliver the carried items of the archived PLAN-V2-161 that no lane reached: 71(a) to (e), 78(a) to (g) and 84(a) to (f)(h)(i) (84(g) is delivered by PLAN-V2-243). It adds no feature beyond those items. There is no ask at refine: the answers of PLAN-V2-161 stand.

## Deliverables

All references are read at `55ca80ef1` (`origin/main` after #749) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit. Items of the archived specs are cited by their letters; the text is theirs.

1. **The carried items.** (a) **71(a)-(e)**: the engine's reason-condition cases (`WorkflowEngine.java`, `ReasonConditionTest.java`, `PrimitiveRegistryTest.java`, `workflow-engine.adoc`). (b) **78(a)-(g)**: the command-settlement and command-id items (`CommandSettlement.java`, `CommandId.java`, `CommandSettlementTest.java`, `core-id.adoc`, `doc/specification/identifiers/01-general-rules-and-registry.adoc`, `doc/specification/workflow-dsl/05-primitives.adoc`, `workflow-engine.adoc`, `doc/Traceability.adoc`). (c) **84(a)-(f), 84(h), 84(i)**: the composition-rule and plan-facts items (`PlanFacts.java`, `CompositionRule.java`, `CompositionRules.java`, `CompositionRequest.java`, `CompositionRulesTest.java`, `CompositionRuleEvaluatorTest.java`, `PlanInstanceComposerTest.java`, ADR `workflow-plan/008` and `/029`, `core-store/071`, `workflow-plan.adoc`, `workflow-engine.adoc`, `doc/plans/commit-boundary.adoc`, `doc/Traceability.adoc`). Each item is delivered as its text says, or the landing message names the part not delivered and why; no item is silently dropped (the lane of PLAN-V2-264 dropped three in its table). Write the traceability and watch rows for the items implemented in this pull request.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Scope rationale (R-scope guard, recorded; R22):** one deliverable of three lettered groups (about twenty sub-items), each a small, mostly test-and-document change; the limit is code reviews and lane runs, not the count. **The valve counts the files the plan CHANGES, not the surface.** In its first progress note the outline lists the files this plan changes at the head and states the count; if it passes 90 the cut is named in the landing message, with the items left, never silently; if it passes 100, the same cut applies without exception. A group of items is cut by this rule and by no other.

**Done when:**
- Every item above is delivered as its text says, or the landing message names the part not delivered and why.
- Every new test fails on the scratch mutation of the code it guards (a log id each, R10).
- No sentence of a changed Javadoc, ADR, specification or guide is stronger than the code or the tests; no behaviour changes outside the items.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify`, `verify -Pcoverage` are green.
- The self-review round ran, or the landing message says why not.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a read that could not be made is not `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** There is no question to ask.
- **Not reopened:** the eight ask-at-refine answers of PLAN-V2-161.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
- **Tests that can fail.** A new test fails on the code it guards; a test of a refusal asserts the reason, not only the type (`CLAUDE.md`, R20).

## Claim Labels

- HYPOTHESIS: the surface below is the surface of the archived spec's carried items 71, 78 and 84 (read by the analysis leaves at `aab5ccdb`, `aaa7c002` and `cf7b34b6` on 2026-11-21 and 2026-11-28); nothing of it was read at `55ca80ef1` by this ledger, because PLAN-V2-264 did not start the group.
  - verdict: corroborated | checked_at: 4e0ee0cfb9ff301dab16d7061ee78d405db1b58a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: All 23 files of the Expected Surface exist at HEAD; git log 55ca80ef1..HEAD shows no commit touching them except Traceability rows of #747, #748, #754; the item text itself was not read
- Verify-first clause: if a merge since then settled an item, the deliverable shrinks to what is left; say so in the landing message.
  - verdict: unverifiable | checked_at: 4e0ee0cfb9ff301dab16d7061ee78d405db1b58a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Process clause; no merge since 55ca80ef1 (#747 #748 #754) changed WorkflowEngine, CommandSettlement, CommandId, PlanFacts, CompositionRule(s), CompositionRequest or their guides and tests, so nothing visible is settled

## Expected Surface

- HYPOTHESIS (carried item 71): `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/engine/ReasonConditionTest.java`, `pm-core/src/test/java/de/planmarshall/core/spi/PrimitiveRegistryTest.java`, `pm-workflow/doc/developer/workflow-engine.adoc`.
- HYPOTHESIS (carried item 78): `doc/Traceability.adoc`, `doc/specification/identifiers/01-general-rules-and-registry.adoc`, `doc/specification/workflow-dsl/05-primitives.adoc`, `pm-core/doc/developer/core-id.adoc`, `pm-core/src/main/java/de/planmarshall/core/spi/CommandSettlement.java`, `pm-core/src/main/java/de/planmarshall/core/id/CommandId.java`, `pm-core/src/test/java/de/planmarshall/core/spi/CommandSettlementTest.java`, `pm-workflow/doc/developer/workflow-engine.adoc`.
- HYPOTHESIS (carried item 84): `doc/Traceability.adoc`, `doc/plans/commit-boundary.adoc`, `pm-core/doc/adr/core-store/071-the-protected-path-matcher-is-a-pure-core-class.adoc`, `pm-workflow/doc/adr/workflow-plan/008-rule-family-targets-derived.adoc`, `pm-workflow/doc/adr/workflow-plan/029-the-composition-reads-the-realized-change.adoc`, `pm-workflow/doc/developer/workflow-plan.adoc`, `pm-workflow/doc/developer/workflow-engine.adoc`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanFacts.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRule.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRules.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRequest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/plan/CompositionRulesTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/plan/CompositionRuleEvaluatorTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`.

## Dependencies and Sequencing

- Depends on: none
- Dependency notes (the previous wording of the bullet above, moved here because the bullet is machine-read): none (PLAN-V2-161 is merged, #698; PLAN-V2-264 is merged, #749).
- Overlaps with: the gate decides against the in-flight plans at emit. `doc/Traceability.adoc`, `WorkflowEngine.java` and `workflow-engine.adoc` are named by PLAN-V2-265 and others; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-265 (groups A and B and the closeout), PLAN-V2-260.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-266-remainder-of-264-group-c-the-carried-items.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
