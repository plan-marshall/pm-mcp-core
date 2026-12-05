# PLAN-V2-265: The remainder of PLAN-V2-264 and 161, groups A and B (the gaps of the engine, the validator and the DSL; the scenario package, the explorer store and the status-schema enum) and the closeout of the 264 landing

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
origin: the three-layer analysis of the landing of PLAN-V2-264 (`landings/PLAN-V2-264.md`, #749 `55ca80ef1`, the orchestrator's analysis of 2026-12-05, a read-only leaf whose decisive points the orchestrator re-read at their lines). PLAN-V2-264 landed partially on the operator's word ("merge partial, then continue"): deliverable 1 whole, group A and group B in part, group C not started. Group C is staged apart as PLAN-V2-266 so that neither plan is the size that two lanes in a row did not finish.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-265-remainder-of-264-groups-a-and-b-and-the-closeout.md` and is queued as one row file, `queue/PLAN-V2-265.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names and the archived specs of PLAN-V2-161, PLAN-V2-243 and PLAN-V2-264 for the text of the numbered items.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r8`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message. Then read **the archived spec of PLAN-V2-161** (`plans/archive/PLAN-V2-161-workflow-engine-and-dsl-residue.md`), **the archived spec of PLAN-V2-264** (`plans/archive/PLAN-V2-264-remainder-of-161-groups-a-b-c-and-the-immunity-of-the-other-five-events.md`, once archived; until then `plans/PLAN-V2-264-*.md`) and **the landing records of PLAN-V2-243, PLAN-V2-263 and PLAN-V2-264** (`landings/PLAN-V2-243.md`, `landings/PLAN-V2-263.md`, `landings/PLAN-V2-264.md`, which say what is delivered, what is cut and what is left). The numbered items of PLAN-V2-161 (38, 40, 51, 53 and the group A items 12, 34, 52, 54, 79, 80), its Carried Open Items and its Re-Ground Records of 2026-11-23 to 2026-11-30 (BINDING over any older text of that spec) are the text of deliverables 1 and 2 below; this spec does not copy them.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10 (a new test fails on the code it guards: a failing run or a scratch mutation, by log id; the lane of PLAN-V2-264 reported `order none` on two items and cited none), R11 (an ADR number is read at the head of the directory), R12, R13, R14 (the Javadoc, the developer document, the ADR and the test of a changed rule agree in one commit), R16, R18, R19, R20.

Plan parameters: R06 — developer documentation `pm-workflow/doc/developer/`, `pm-core/doc/developer/` and `pm-runtime/doc/developer/` (the guide each change touches); ADR directories `pm-workflow/doc/adr/{package}/`, `pm-core/doc/adr/core-store/` and `pm-runtime/doc/adr/runtime-config/` (one ADR per design decision taken, a new number read at the head); layout WS-01. **Read the skills first (R20):** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java/skills/`, `cui-testing` of `pm-dev-java-cui`, and `ref-asciidoc` of `pm-documents`; say in the first progress note which you read. **Run the self-review round (`persona-code-reviewer`, up to three rounds) before the pull request: the lane of PLAN-V2-264 skipped it.** After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-264 made the immunity of all seven events true and delivered the part of groups A and B that its landing names. This plan (1) delivers the sub-items of group A that PLAN-V2-264 cut, did not show or left without a trace, (2) delivers group B's sub-items that PLAN-V2-264 did not start, and (3) closes out: the traceability and watch files the 264 pull request owed, and the statements the pin left stale. It adds no feature beyond those items. Group C (71, 78, 84) is PLAN-V2-266.

There is no ask at refine: the operator's selections stand (12(a): the guard selected on 2026-12-01; the five answers of PLAN-V2-161 and the answers (A) of PLAN-V2-243, 263 and 264).

## Deliverables

All references are read at `55ca80ef1` (`origin/main` after #749) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit. Items of the archived specs are cited by their letters; the text is theirs.

1. **The remainder, group A: the gaps of the engine, the validator and the DSL (tests first where a test is owed).** (a) **12(a)**, the INV-PLAN-1 entry-start guard: the operator selected it on 2026-12-01; PLAN-V2-243 and 264 cut it with a reason read as true (`CompiledInvariants.requireDominatorsOf`, `:924`, takes dominance over `reference.startingStates()`, and `phases.init` has `land -> phases.execute.land` and `adopt -> phases.finalize.adopt`, finalize has a re-entry, so no plan-phase state dominates every execute target) but recorded it only in a landing message. Build the dominance computation over the plan-reachable sub-graph, or record the cut in a document (an ADR of `workflow-verify`, the number read at the head, and the implementation watch) naming the operator's selection of 2026-12-01 and why it is cut: one of the two, not neither. (b) **34(c)** the INV-GEN-1 cases PLAN-V2-264 did not add (the default, an added input, the reorder; the optional and fallback forms are `AdditionalRulesTest.subWorkflowOptionalAndFallbackInputsMayBeOmitted`). (c) **52(b)** is owed to PLAN-V2-15's spec and is not this plan's (the orchestrator records it); **52(c)** the classification of `base_branch` and `envelope_budget_tokens` and the `../pm-runtime` path note, which the 264 diff did not carry (it carries only the `EffectiveConfigKeysSchemaParityTest` Javadoc); **52(d)** needs 52(a), a DSL decision outside this deliverable: record that and leave it. (d) **79(g)** (Windows-only path forms) and **79(h)** (a real JGit deletion measurement): do them where the spec of the item allows, else state in the landing message what is not shown by reading and why. (e) **80(e)** a crafted worst-case cycle unit and its measurement, or the statement that the lead stands in ADR `workflow-verify/043` and `/045`. (f) **The three claims of PLAN-V2-264 that left no trace:** the four leads of 54(j), the "read and recorded" of 79(j) and "the `MachineSettingsStates` constants recorded, not deleted" of 40(d): write each into the landing message or the package document where a reader finds it. Each item is delivered as its text says, or the landing message says which part is not and why; no item is silently dropped.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The remainder, group B: the scenario package, the explorer store and the status-schema enum.** The archived spec's items **38(d)(e)(g)(h)**, **51(a)(b)(c)(e)(g)(h)**, **53(c)(d)(e)(g)** and **40(f)(h)**. PLAN-V2-264 delivered 51(d), 51(f), 40(c), 40(d), 40(e), 53(f) and 40(g); 51(h), 53(d) and 40(h) were named by neither of its lists (open in the 243 landing), so they are owed here.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The closeout of the 264 landing (documents, Javadoc, one ADR).** (a) `doc/Traceability.adoc` and `doc/ImplementationWatch.adoc` (with `doc/implementation-watch/`) for the items PLAN-V2-264 and this plan implemented: what each is implemented by, verified by and documented in (CLAUDE.md: a plan changes them in its own pull request; the 264 pull request did not). (b) **The statements the pin left stale (R14):** `CompositionInputs.java:29` ("the SHA-256 over the plan facts read": say the digest is over the pinned facts at an immune event), the other texts that say the digest is over "the plan facts read" (`InstanceInputs`, `plan-instance-header.schema.json:23` and `09-plan-instance.adoc`) with the carve-out for a version that binds no landing variant (the facts' variant is used and the check is skipped there); the `PlanAxisLevels.validate` Javadoc (`:153`, "`null` for a level that records none" although the parameter is non-null); ADR `workflow-plan/021`'s 2026-12-01 bullet, which lists only `outline` and `realized` (mark it as history the 2026-12-03 and 2026-12-04 bullets supersede). (c) **ADR `runtime-config/008`** is not linked from `pm-runtime/doc/developer/runtime-config.adoc` (006 and 007 are) and describes only the probes-then-fail case: a stale revision now refuses even where no probe would run (declined consent, no provider selected); state it and add the link and a direct test of `MachineConfigurationStore.requireRevision`. (d) The sentence of `workflow-engine.adoc:457` that an optional input with `input_fallback` reads absent holds only where no binding context exists; with a context the configured value is bound and validated. (e) The lone-CR commit body that was accepted before 79(e) and is refused now: name the behaviour change in the guide.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:javadoc, pm-dev-java:junit-core
   - Persona: documenter

**Scope rationale (R-scope guard, recorded; R22):** three deliverables; deliverable 1 and 2 are the remainder of a plan the operator wanted whole and stay one unit with the closeout; the limit is code reviews and lane runs, not the count. **The valve counts the files the plan CHANGES, not the surface.** In its first progress note the outline lists the files this plan changes at the head, deliverable by deliverable, and states the count. If the count passes 90, deliverable 2 is cut into the next closeout (the cut is named in the landing message and the lane's inbox message, with the items left), never silently; if it passes 100, the same cut applies without exception. A deliverable is cut by this rule and by no other: a lane that stops with a deliverable unworked and no count above 90 has not met the Done-when, and deliverable 1 (the group the earlier lanes left unworked) is worked first.

**Done when:**
- Every item of deliverables 1 and 2 is delivered as its text says, or the landing message names the part not delivered and why; 12(a) is either computed or recorded in a document with the operator's selection named; 51(h), 53(d) and 40(h) are each named as met or cut.
- Every new test fails on the scratch mutation of the code it guards (a log id each, R10).
- The traceability and watch rows of the items of PLAN-V2-264 and of this plan are written in this pull request; no sentence of a changed Javadoc, ADR, specification or guide is stronger than the code or the tests (the statements of deliverable 3(b) agree with the pin).
- No behaviour changes outside the items (the existing cells hold, except the cells whose statement changes).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify`, `verify -Pcoverage` and, if `pm-runtime` or `pm-core` code changes, `verify -Pintegration-tests` of that module are green.
- The self-review round ran, or the landing message says why not.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a read that could not be made is not `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** There is no question to ask.
- **Not reopened:** the answers (A) of PLAN-V2-243's, 263's and 264's question 1 (the pin at all seven events), the eight ask-at-refine answers of PLAN-V2-161 and the operator's selection of 12(a) of 2026-12-01.
- **Not this plan's:** 52(b) (PLAN-V2-15's spec); the assembly units that declare `plan.aborted` or `epic.aborted` with an outcome id other than `aborted` (owner-register E36); the assembly's pinning of the facts at the seven events (`plan-marshall-mcp`).
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
- **Tests that can fail.** A new test fails on the code it guards; a test of a refusal asserts the reason, not only the type (`CLAUDE.md`, R20); a test of a pure positive control is named as one.

## Claim Labels

All lines read at `origin/main` `55ca80ef1` on 2026-12-05 (the leaf's reading of #749; the orchestrator re-read the decisive points at their lines).

- OBSERVED: the pin is enforced at all seven events (`PlanInstanceComposer.java:480`, `LANDING_IMMUNE` at `:171-173`); a version that binds no landing variant uses the facts' variant and skips the check (`:484-486`); `CompositionInputs.java:29` and `PlanAxisLevels.java:153` are stale; ADR `runtime-config/008` is not linked from `runtime-config.adoc` (which links 006 at `:156` and 007 at `:84`)
- OBSERVED: `MachineSettingsStates.reverify` (`pm-runtime/.../config/MachineSettingsStates.java:369`) calls `requireRevision` first; `PlanInstanceVersions.subUnit` (`:76`) filters on the digest; `InputValidator:391` refuses a lone CR and admits CRLF
- OBSERVED: `doc/Traceability.adoc` and `doc/ImplementationWatch.adoc` are untouched by #749
- Verify-first clause: if a merge since `55ca80ef1` settled a statement or an item, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- Lead-in: the surface of the remainder is the surface of the archived spec of PLAN-V2-161 for the items of deliverables 1 and 2 (re-read at the head, and drop what PLAN-V2-243, 263 and 264 settled), plus the closeout files.
- OBSERVED (deliverable 3): `doc/Traceability.adoc`, `doc/ImplementationWatch.adoc`, `doc/implementation-watch/`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionInputs.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanAxisLevels.java`, `pm-workflow/src/main/resources/de/planmarshall/workflow/plan/plan-instance-header.schema.json`, `doc/specification/workflow-dsl/09-plan-instance.adoc`, `pm-workflow/doc/adr/workflow-plan/021-the-landing-variant-is-checked-where-the-composition-binds-it.adoc`, `pm-workflow/doc/developer/workflow-engine.adoc`, `pm-runtime/doc/developer/runtime-config.adoc`, `pm-runtime/doc/adr/runtime-config/008-*.adoc`, `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationStore.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineSettingsStates.java`.
- OBSERVED (deliverable 1): `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/verify/AdditionalRulesTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/verify/WorkflowValidatorTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/verify/SlotDominanceCostTest.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`, `pm-workflow/doc/adr/workflow-verify/`, `pm-core/src/test/java/de/planmarshall/core/config/EffectiveConfigKeysSchemaParityTest.java`, `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTest.java`.
- OBSERVED (deliverable 2, from the archived spec of 161, read at the head): `pm-workflow/src/main/java/de/planmarshall/workflow/scenario/`, `pm-workflow/src/test/java/de/planmarshall/workflow/scenario/ScenarioReplayRunnerTest.java`, `pm-core/src/main/java/de/planmarshall/core/store/ExplorerStore.java`, `pm-core/src/test/java/de/planmarshall/core/store/ExplorerStoreTest.java`, `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`, `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java`, `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`, `pm-core/doc/developer/core-store.adoc`, `pm-core/doc/adr/core-store/073-the-explorer-store-prunes-on-every-write.adoc`, `doc/specification/store-schemas/14-plan-instance-waivers-questions.adoc`, `pm-core/src/main/java/de/planmarshall/core/config/CheckoutScripts.java`, `pm-core/src/test/java/de/planmarshall/core/config/CheckoutScriptsTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/PendingConsentTest.java`.
- HYPOTHESIS (edited only where the statement or item is found): the files the archived spec's items 12(a), 34(c), 38(d)(e)(g)(h), 40(f)(h), 51, 52(c)(d), 53(c)(d)(e)(g), 54(j), 79(g)(h)(j), 80(e) name, and the new ADR of `workflow-verify` (the number read at the head).

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-161 is merged, #698; PLAN-V2-243, #725; PLAN-V2-263, #739; PLAN-V2-264, #749).
- Overlaps with: the gate decides against the in-flight plans at emit. `doc/Traceability.adoc`, `WorkflowEngine.java` and `workflow-engine.adoc` are named by several plans; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-266 (group C: `WorkflowEngine.java`, `workflow-engine.adoc`, `Traceability.adoc`), PLAN-V2-260 (`WorkflowEngine.java` stamp sites), PLAN-V2-259 and PLAN-V2-261 (`core-store.adoc`, `core-profile.adoc`).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-265-remainder-of-264-groups-a-and-b-and-the-closeout.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
