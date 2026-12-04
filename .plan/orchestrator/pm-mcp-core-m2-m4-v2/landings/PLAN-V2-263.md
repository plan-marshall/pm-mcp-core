# Landing Analysis: PLAN-V2-263 — The remainder of PLAN-V2-243 and 161: the immunity of `outline` and `realized`, the sentences of the 243 landing and the three groups (PARTIAL: 2 of 5 deliverables)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #739 (merge commit `6aafa638b`, 2026-12-04)

> Landing record for one plan that shipped PARTIALLY. Written by the `analyze` verb (inbox scan, the sixty-fourth run, fifteenth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-263-remainder-of-243-and-161-immunity-of-outline-and-realized-and-the-groups-a-b-c-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under R22 (standing-rules r8) only a blocker, major, false claim or test that cannot fail leaves this record; the rest stays here. The unfinished deliverables are restaged as PLAN-V2-264.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the immunity of `outline` and `realized` | shipped-as-specified for the two events (answer (A)); the five other events open | `PlanInstanceComposer.landingImmuneFacts` (`:473-486`) pins the landing axis to the variant the previous version binds at `OUTLINE` and `REALIZED` (unchanged when `previous` is absent, for another event, or when the previous version binds no landing variant); `previousLandingVariant` (`:491-512`) reads the plan unit and then the composed files; `PlanFacts.withBoundVariant` (`:257-267`) sets `Level.PLAN` and the constructor refuses a non-variant; `PlanInstanceComposerTest.landingImmuneKeepsTheAdmittedVariant` (`:1846-1867`) fails with the comparison dropped (the call site rebinds to the facts' variant and `assertEquals("landing.main", landingCallee(next))` fails) and also guards the check skip; the Javadoc, ADR `workflow-plan/021`, `09-plan-instance.adoc:128` and `workflow-plan.adoc` agree for those two events; the composed-files branch has no test; L3-1 and L3-2 |
| D2 — the sentences and the unpinned fix | shipped-as-specified | (a) ADR `workflow-dsl/018` prints `input_default: "[a, b]"` (true: `WorkflowPrinter.java:128-131` special-cases only `[]`, `UnitFrontmatterReader.isPlain` `:1069` rejects a leading `[`; `WorkflowPrinterTest:288-299` asserts it), source order, the inline `call_value` (`01-grammar.adoc:148-149`); its Context and Source are inconsistent with the Decision (minor); (b) `CompositionRule.Empty` agrees with `Unset`, Javadoc only; (c) ADR `workflow-engine/015` inventory matches the State Catalogue (`start`/`start-epic` `abandoned` and `refused`, `project.abandoned`; `recipe.refused` is a sub-workflow end, `09:154-161`); (d) `workflow-engine.adoc:567-571` against `WorkflowStatus.java:144-151`; (e) `ScenarioFixtures.seedSequence` reduces with `compareUnsigned` (`:756-766`), `shouldContinueAboveAHighBitSeed` fails on the signed maximum; (f) `ExplorerStore.setFavourites` Javadoc only (the lambda move was #725), `staleRevisionBeforeTheEmptyEnrolledRefusal` fails if the guard moves back before `mutate`, `core-store.adoc` matches the code |
| D3 — group A: the engine, the validator and the DSL | **not shipped** ("left open", "not reached") | the spec lets the valve cut only deliverable 5 then 4 and only on a count of the plan's files; "not reached" is not a reason the spec allows (spec:38 asks for the part not done and why); skills "named but not loaded (not worked)" |
| D4 — group B: the scenario package, the explorer store and the status-schema enum | **not shipped** ("cut by the scope valve") | the valve's count is of THIS plan's files at the outline's head (spec:48); the lane cited the archived PLAN-V2-161 spec's 99 files and "the cap is passed", gave no count of the plan's files, and the pull request is 17 files; the claim is not shown by reading and is refuted as a justification by the spec's own definition |
| D5 — group C: the carried items | **not shipped** (same cut) | as D4 |

The lane's item table names every item of the archived spec as delivered, left open or cut, so nothing is silently dropped. Files outside the Expected Surface: `PlanFixtures.java` (declared by the lane under R19). The diff is 17 files, +397 -69.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the diff, the spec and the lane's message; the orchestrator re-read the decisive points at their lines (`09-plan-instance.adoc:128`, `InstancePruner.bindVariant:249-276`, the spec's valve at `:48` and the deliverables 3 to 5), the review gate (`runbook_lane review-gate --pr-number 739`: 0 threads, 0 body findings, `all_handled`, merge allowed) and Sonar (`pullRequest=739`: 0 issues, gate OK; one `java:S5778` at `3cb72d161` was fixed in `bca6758ef`/`bed3f68b7`). By reading: no build, no test run, no write.

### Layer 1 — Specified

- L1-1 (major, partly refutes the lane): the valve. Spec:48 cuts deliverable 5 and then 4 "if the count passes 90", the outline counting "the files of this plan at the head"; the landing never gives that count. The spec's Expected Surface lead-in does say the surface is the archived surface "copied, re-read at the head, and drop what PLAN-V2-243 settled" (a scratch extraction of the backticked paths of `:79-97` gives about 140 tokens), so a lane that counted the declared surface could pass 90; but the lane recorded no outline count and no dropped-item adjustment, cited the undropped archived 99 (below the "100, without exception" bound), and the plan it shipped is 17 files. The cut of D4 and D5 is defensible at most as a declared-surface count and is not shown; leaving D3 unworked has no basis in the spec at all. No operator word for a partial landing was given (the 243 landing was partial on the operator's word "merge now, remainder open").

### Layer 3 — Correct

- **L3-1 (major, open at five events): the immunity is stated at seven events and enforced at two.** `09-plan-instance.adoc:128` says the compositions that "cannot change" the variant (`outline`, `realized`, `plan`, `replan`, `waiver`, `empty_harvest`, `fallback`) "keep the variant the plan was admitted with"; `workflow-plan.adoc:258-261`, ADR `021:34,41-43` and the first paragraph of `PlanInstanceComposer` (`:154-157`, "carry no override … and adopt no configuration that could") say the same. #739 pins only `outline` and `realized`; `InstancePruner.bindVariant` (`:249-276`) still rebinds the axis call site to `facts.bound(LANDING)` unvalidated at `plan`, `replan`, `waiver`, `empty_harvest` and `fallback`: the fail-open path ADR 021 exists to close, at five events. Operator answer (A) of 2026-12-04 covered the two; the question for the other five is new.
- **L3-2 (minor in effect, undocumented behaviour change):** the header's `planFactsDigest` is now taken over the pinned facts at `outline` and `realized` (`PlanInstanceComposer.java:218-254`), not over the facts the caller supplied, while `plan-instance-header.schema.json:23` says "digest over the plan facts read" and the class Javadoc "the facts the composition read"; `withBoundVariant` sets `Level.PLAN`, so the `source_fact` of a `plan_default` prune record (`Level.sourceFact`, `PlanFacts.java:626-658`) moves to the plan level and a `DiffSummary` would show a version change that did not happen. Recorded only in the Javadoc of `withBoundVariant` and in a test.
- **L3-3 (test missing for added behaviour):** `ScenarioFixtures.nextFreeTaskId` (`:786-826`, skip an occupied id, wrap at the unsigned top; added to answer a CodeRabbit finding) is driven by no test, while the lane lists the seeded counter "now skips an occupied id" as met.
- Carried with L3-1 to L3-3 by PLAN-V2-264 deliverable 1.

### Minors kept here, no deliverable

- ADR `workflow-dsl/018`: the Context still says the reader admitted only `[]` while the reader already admitted the non-empty list at #698 (`c2cccb11f`, `enumListDefault`); Source and Consequences still credit "PLAN-V2-243, deliverable 3(a)" and the Date is 2026-12-03; "since before ADR 006" for the non-empty `call_value` is not shown (ADR 006:22 shows the EBNF with the non-empty list; the pre-006 grammar is not read).
- The item table's attributions are loose: 53(a) (the read-day window) was added by #698 (`c2cccb11f`), not by PLAN-V2-243; 80(a)-(d) "#556 and PLAN-V2-243": #698 carried ADR 021's 80(c) amendment and the cycle-ADR rename to 045, #556 only 041; 12(c), 34(g), 59 and the rest of the table need the archived spec and are not shown by reading (53(b) is confirmed as #725).
- `ScenarioReplayRunnerTest.workRecord` hand-writes role, entity, state and scope literals justified only by a Javadoc ("required fixture shape"); `PlanFixtures.landingRequest`/`landingComposer` build the call site by `String.replace` on the template, so a moved template turns the test into a null-state NPE; the public Javadoc `{@link}`s a package-private and a private member (`PlanInstanceComposer.java:86,162,205`, doclint effect not shown); the `ExplorerStore` exception message still says "would drop every favourite and act" where the guard keys on the requested favourites.
- Not shown by reading: the mutation and failing-run log ids (`dcd35ca8…`, `57bfdcf5…`, `96a9370f5`), the 9,269-test gate, CodeRabbit's quota behaviour (two refusals, then the escalated full review accepted at 16:35Z and `bed3f68b7` reviewed at 16:42Z; two minor findings fixed in `9b2add023`), a leftover tool-call markup scan, and whether the assembly pins the facts at the seven events.

**Layer 3 verdict:** no blocker and no test that cannot fail; the two shipped deliverables are correct for what they cover. The plan did not deliver its remainder: two groups were cut on a count the spec does not support and one was left unworked with no stated reason, and the immunity the specification states for seven events holds for two. The lane's "None open" is replaced by its own Residue ("D3 left open and D4/D5 cut"), which is honest, but its justification of the cut is refuted.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms | the new messages are 27 to 48 characters |
| CLAUDE.md § Code Standards | `@DisplayName`; no AAA comments; no new hand-written fake; no generic catch; Optional only as return | conforms | `previousLandingVariant` returns `Optional`; `previous` is `@Nullable` |
| CLAUDE.md § Code Standards | generators; literals only as contract | conforms (minor deviation) | the fixture literals above |
| spec scope rationale, R22 | a group is cut only by the valve, "never silently" | deviates | L1-1 |
| R14 | Javadoc, ADR, specification and guide agree in one commit | conforms for the two events; deviates for the other five | L3-1, L3-2 |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's.
- Anomalies: one operator question answered by selection (A); the persona-documenter and ref-documentation skills were not loaded for D2 (stated by the lane); a `tail -60` of a routed build's log file through the shell (a stated rule break).

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `bed3f68b7` after the escalated full review (two minor findings fixed, threads resolved); `sourcery` refused on its budget (optional). Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `6aafa638b`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=739` (issues 0, gate OK): equal.

## Reconciliation Actions

- [x] row `status` → `shipped` (partial); `pr` `739`; `landing` `landings/PLAN-V2-263.md`; `plan_marshall_plan_id` `v2-263-remainder-of-243-and-161-immunity-of-outline-and-realized-and-the-groups-a-b-c`
- [x] epic.md narrative reconciled
- [x] the unshipped deliverables 3 to 5 and the findings L3-1 to L3-3 restaged as the new PLAN-V2-264 (WS-01, four deliverables: the residue, then groups A, B, C; the valve now counts the files the plan changes); no other staged plan fits the three groups
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- PLAN-V2-264 (staged, WS-01, runbook): deliverable 1 (the five other events, the two side effects, the two missing tests), deliverables 2 to 4 (the remainder of the archived PLAN-V2-161). Ask at refine: how the immunity of the five other events is made true (recommendation A, confidence 70).
- Still open for the operator, unchanged: `store-schemas/02-workflow-state-store.adoc:129` (258), an ask at refine.
- Owed outside to the assembly (`plan-marshall-mcp`): pin the facts at `outline` and `realized` and, if the answer to question 1 of PLAN-V2-264 is (B), at the five other events.
