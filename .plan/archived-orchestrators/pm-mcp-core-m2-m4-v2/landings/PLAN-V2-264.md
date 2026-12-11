# Landing Analysis: PLAN-V2-264 — The remainder of PLAN-V2-161 and the immunity of the five other events (PARTIAL: 1 of 4 deliverables whole, 2 and 3 in part, 4 not started)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #749 (merge commit `55ca80ef1`, 2026-12-04)

> Landing record for one plan that shipped PARTIALLY, on the operator's explicit selection ("merge partial, then continue"). Written by the `analyze` verb (inbox scan, the sixty-fourth run, nineteenth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-264-remainder-of-161-groups-a-b-c-and-the-immunity-of-the-other-five-events-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under R22 (standing-rules r8) only a blocker, major, false claim or test that cannot fail leaves this record; the rest stays here. The unfinished work is restaged as PLAN-V2-265 (groups A and B and the closeout) and PLAN-V2-266 (group C).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the immunity of the seven events and the residue of the 263 landing | shipped-as-specified | answer (A) is enforced: `PlanInstanceComposer.landingImmuneFacts` (`:480`) pins on `LANDING_IMMUNE.contains(event)`, the same seven-event set that skips the landing check (`:171-173`); `PlanInstanceComposerTest.landingImmuneKeepsTheAdmittedVariant` (`:1846-1871`, seven literal event names) asserts the kept callee, the pinned digest and not the facts' digest, so dropping an event fails its case; `previousLandingVariantReadsComposedFiles` (`:1873`) fails with the composed-files loop removed; `ScenarioReplayRunnerTest.shouldSkipAnOccupiedId` fails without the skip loop; ADR `workflow-plan/021`, `09-plan-instance.adoc:128`, `workflow-plan.adoc:258-271`, the composer Javadoc and `PlanFacts.withBoundVariant` state the pin and both side effects and agree with the code (stale leftovers below) |
| D2 — group A: the engine, the validator and the DSL | **partial**: 54(j), 34(c) in part, 52(c), 79(a)-(f)(i)(j) delivered or recorded; 12(a) cut with its reason, 52(b) owed outside, 52(d) cut, 79(g)(h) not shown, 80(e) not measured | `PlanInstanceVersions.subUnit` (`:76`) filters on `PlanFacts.sha256(text).equals(digest)` with `PlanInstanceResourcesTest.mismatchedTextReadsEmpty`; `InputBindingTest` second-read refusal (79(b)); `WorkflowValidatorTest.shouldPassTwoReadersOnExclusiveBranches` is a positive control only (79(d)); `InputValidator:391` refuses a lone CR and admits CRLF (79(e), ADR `workflow-input/006`); ADR `workflow-verify/039` states the k=1 measurement (79(c)); the 12(a) reason holds (`CompiledInvariants.requireDominatorsOf` `:924` takes dominance over `reference.startingStates()`) |
| D3 — group B | **partial**: 51(d), 51(f), 40(c), 40(d), 40(e), 53(f), 40(g) delivered; 38(d)(e)(g)(h), 51(a)(b)(c)(e)(g), 53(c)(e)(g), 40(f) not started; **51(h), 53(d), 40(h) named nowhere** | `DiffSummary.java:187` names the unit and `DiffSummaryTest.unchangedNestedCeilingNamesItsUnit` would fail on the old text; `MachineSettingsStates.reverify` (`:369`) calls `requireRevision` first and `MachineSettingsStatesTest` expects no probe call; `OnboardingAspect` documented in `core-config.adoc:153`; `PlanAxisLevels` dead checks removed |
| D4 — group C | **not started** | `71(a)-(e)`, `78(a)-(g)`, `84(a)-(f)(h)(i)` |

The diff is 32 files, +507 -85. The files no Expected Surface entry names verbatim (`MachineConfigurationStore.java`, ADR `runtime-config/008`, `store-schemas/12-machine-stores.adoc`, `EffectiveConfigKeysSchemaParityTest.java`) are explained by 40(e), 53(f) and 52(c); no file is unexplained. No `pom.xml` is in the diff.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the 32-file diff through git objects against the spec and the lane's message; the orchestrator re-read the decisive points at the merge commit (`PlanInstanceComposer` `:165-176` and `:470-500`, `PlanInstanceVersions` `:70-84`, `CompositionInputs` `:26-32`, `PlanAxisLevels` `:148-160`, `runtime-config.adoc` ADR links, `workflow-engine.adoc:455-459`, the composer test `:1846-1880`, the spec's valve and deliverables), the review gate (`runbook_lane review-gate --pr-number 749`: 0 threads, 0 body findings, `all_handled`, merge allowed) and Sonar (plain HTTP, `pullRequest=749`: 0 open issues, quality gate OK). By reading: no build, no test run, no write. The failing-run log ids and the "mutation-after" claims are not shown by reading.

### Layer 1 — Specified

- L1-1 (major, mitigated by the operator's word): the spec lets a group be cut by the valve only (the plan's own file count above 90) and says deliverable 2 is worked first; the PR is 32 files and deliverables 2 to 4 are in part or not started. The lane did not meet the Done-when for deliverables 2 to 4; the operator selected "merge partial, then continue", which is the word the spec's own rule does not carry but the operator's word is the authority that merged it. The spec's Done-when is the measure for the remainder.
- L1-2 (minor): spec question 1 answer (A) says "keep the four texts as they are" while 1(a) and 1(b) require editing three of them in the same commit; the lane edited them.
- L1-3 (minor): the "no item silently dropped" rule is deviated from: 51(h), 53(d) and 40(h) appear in neither the met nor the not-started list (they were open in the 243 landing too).

### Layer 2 — Implemented

- L2-1 (minor): 34(c) is called met but the diff holds one test, for the optional and fallback forms; the default, added-input and reorder cases of the spec are neither added nor named.
- L2-2 (minor): the second 54(j) "fix" is a literal-to-constant swap with no behaviour change and no test (`WorkflowEngine.java:750`); "four leads read and recorded" (54(j)), "read and recorded" (79(j)) and "constants recorded, not deleted" (40(d)) leave no trace in the diff.
- L2-3 (minor): 52(c) is borne out only as a Javadoc paragraph on `EffectiveConfigKeysSchemaParityTest`; the classification of `base_branch`/`envelope_budget_tokens` and the `../pm-runtime` path note are not in the diff.
- L2-4 (minor): `ScenarioReplayRunnerTest.shouldWrapAboveTheUnsignedTop` pins natural long overflow, not a production guard, so no production line exists whose reversal fails it; `shouldPassTwoReadersOnExclusiveBranches` passes today (positive control).
- L2-5: `doc/Traceability.adoc` and `doc/ImplementationWatch.adoc` are untouched although items were implemented; the lane admits it as owed with the remainder (CLAUDE.md: a plan changes them in its own PR).
- L2-6: the lane's code-review self-review round was not dispatched (`self-review:budget-exhausted`, a stated rule break); the bots covered the diff.

### Layer 3 — Correct

- **No blocker, no major defect, and no new test that cannot fail apart from L2-4's two.** The immunity is correct where a version binds a landing call.
- L3-1 (minor, fail-open residue): `landingImmuneFacts` (`PlanInstanceComposer.java:479-486`) returns the caller's facts when `previous` is null or the previous version calls no landing variant; at an immune event the landing check is skipped too, so a variant the previous version could not keep (none bound) is taken unchecked. The Javadoc says so ("a version that binds no landing variant has none to keep"); `plan-instance-header.schema.json:23` and `09-plan-instance.adoc` do not carve the case out.
- L3-2 (minor): stale statements after the pin: `CompositionInputs.java:29` still says the digest is "over the plan facts read"; `PlanAxisLevels.validate` Javadoc (`:153`) still says "`null` for a level that records none" although the parameter is non-null; ADR `workflow-plan/021` keeps the 2026-12-01 bullet that lists only `outline` and `realized`, which reads as a contradiction if taken alone.
- L3-3 (minor): `PlanInstanceVersions.subUnit` now reads empty with no log record when the digest fails, so tampering reads as "names no unit".
- L3-4 (minor): `MachineSettingsStates.reverify` now throws `SettingsConflict` on a stale revision even when no probe would run (declined consent, no provider selected); ADR `runtime-config/008` describes only the probes-then-fail case; `requireRevision` has no direct unit test; ADR 008 is not linked from `runtime-config.adoc` (006 and 007 are).
- L3-5 (minor): `workflow-engine.adoc:457` says an optional input with `input_fallback` reads absent, true only with no binding context; a lone CR in a commit message accepted before is now refused (the intended 79(e) tightening, not noted as a behaviour change).

**Layer 3 verdict:** the shipped part is correct and the pin is enforced at all seven events; the plan is partial against its own Done-when, which the operator accepted. No blocker, no major beyond the unmet deliverables.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Dependencies | no dependency or plugin added | conforms | no `pom.xml` in the diff |
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms | the new messages are 21 to 53 characters |
| CLAUDE.md § Code Standards | generators; literals only as contract | deviates (minor) | `PlanInstanceResourcesTest` ("the text the digest names") and the commit bodies in `InputValidatorTest` are non-contract literals |
| CLAUDE.md § Code Standards | LogRecord asserted, `@Builder` at four components, `@NullMarked` | conforms | the diff adds no LogRecord, record or package |
| CLAUDE.md § Module Documentation | a plan changes specification, watch and traceability in its own PR | deviates | L2-5 |
| spec / R14 | Javadoc, guide, ADR and test of a changed rule agree in one commit | deviates (minor) | L3-2 |
| spec / R10 | a new test fails on the code it guards (log id) | not shown by reading | L2-4; 51(f) and 79(e) carry `order none` |
| spec | no item silently dropped; a group cut only by the valve | deviates | L1-1, L1-3 |
| lane | the self-review round runs before the PR | deviates | L2-6 |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's.
- Anomalies: four operator questions (the first selected (A); then "Continue group A", "Continue D3 then D4", "merge partial, then continue"); the lane skipped the self-review round; two bound expiries on the full `verify -Ppre-commit` and the full-reactor `package` (continued split, per module); two `ls` and one `wc -l` through the shell (stated rule breaks). No `264` branch or worktree exists after the merge and `main` has no commit beyond #748 and #749, so the "then continue" was not started.

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `f22be3e8b` (two minor findings fixed in `047c4da1f`); `sourcery` (optional) reviewed with six findings, fixed or answered; 14 threads resolved. Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `55ca80ef1`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=749` (issues 0, gate OK): equal.

## Reconciliation Actions

- [x] row `status` → `shipped` (partial); `pr` `749`; `landing` `landings/PLAN-V2-264.md`; `plan_marshall_plan_id` `v2-264-remainder-of-161-groups-a-b-c-and-the-immunity-of-the-other-five-events`
- [x] epic.md narrative reconciled
- [x] the unshipped work restaged as two new plans in WS-01: PLAN-V2-265 (group A cuts and gaps, group B items 38(d)(e)(g)(h), 51(a)(b)(c)(e)(g)(h), 53(c)(d)(e)(g), 40(f)(h), the closeout files and the stale statements L3-2 to L3-5) and PLAN-V2-266 (group C: 71, 78, 84); the split follows the two partial landings of the one-plan form (263, 264); the other minors stay in this record
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- PLAN-V2-265 (staged, WS-01, runbook, three deliverables) and PLAN-V2-266 (staged, WS-01, runbook, one deliverable): the remainder. No ask at refine.
- Owed outside to the assembly (`plan-marshall-mcp`): pin the facts at the seven events; any comparer of `plan_facts_digest` there must now compare the pinned facts.
