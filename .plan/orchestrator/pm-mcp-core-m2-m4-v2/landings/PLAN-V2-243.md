# Landing Analysis: PLAN-V2-243 — The closeout and the remainder of PLAN-V2-161: the cells that cannot fail, the landing check, the false statements, and the items the lane did not reach

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #725 (merge commit `6fe9547542fb4babb22b40459ff355b9638658df`, 2026-12-04)

> Landing record for one PARTIALLY shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, eleventh pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-243-closeout-and-remainder-of-161-workflow-engine-and-dsl-residue-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). `deliverables_done=3` of 6: deliverables 1 to 3 are on `main`, deliverables 4 to 6 were not reached; the operator selected "merge now, remainder open" after authorising the lane to deliver the remainder. The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the cells that cannot fail | shipped-as-specified (the mutation log ids are the lane's, not shown by reading) | all seven cells can fail on the code they guard: `refusedStartReturnsTheRefusal` through `committedStep` (`store.read().isEmpty()` fails if the refused path calls `persisted`), `PlanInstanceStoreTest` commits with `recordAttempt` so `readVersion(1)` fails if a refused version is written, `refusesADefaultOutsideALongEnumType` fails if `echo()` is removed, `shouldPersistTheStepOutThroughTheTransactionalOverload` fails if the overload does not persist, `countsTheWindowBackFromTheReadDay` (the tie-break of `mostUsed` makes the ignore-`today` mutation fail one assertion), `abort-terminal-not-terminal.pmwf` (line-20 expectation matches `state plan.aborted`), the `ConfigKeyRegistryTest` generator; caveat: the "only the composition log line was committed" half of 1(a) pins a line the test's own EasyMock answer appends, so it proves the transaction commits and not that production writes the line (`PlanInstanceStoreTest` covers `recordAttempt`) |
| D2 — the landed defects | shipped-as-modified (a fix without a test; the answer to question 1 rests on a premise the code does not bear out) | `LANDING_IMMUNE` + Javadoc + ADR 021 (see Layer 3, major); `setFavourites` lock placement and test; `composeStart` returns `Optional<Map<String,String>>`; INV-REM-1 message and specification; ADR 045 heading and the citing test; `Long.parseUnsignedLong` (fed to a signed `max()`, no test); `Unset`/`Empty` contract only for `Unset` |
| D3 — the false statements | shipped-as-modified (new false sentences in the corrections) | ADR `workflow-dsl/018` (printer spelling, rule name, provenance), ADR `workflow-engine/015` (inventory), `workflow-engine.adoc:565-573` (entry scope), `CompositionRule.Empty` Javadoc; see Layer 3 |
| D4 — group A (engine, validator, DSL) | **not met** | delivered: 34(c) partly (INV-GEN-1 cases for the optional form, the default, the fallback, an added input, `refusesReorderedInputs`, eight reader refusal rows: tests of existing behaviour, no production change), 83 (a guide paragraph), 34(g) and 84(g) (already on `main`: `EffectiveConfigKey.stems()`, `CompositionRules.java:310-325`; whether the lane delivered or observed them is not shown); cut or left with reasons: 12(a) cut (justified in substance, see remainder), 54(d) left, 54(e) and 54(i) recorded, 54(j) left, 52(b) owed to PLAN-V2-15's spec, 52(c)(d), 79(a)-(j), 80(e) not reached |
| D5 — group B | **not met** | not started: 38(d)(e)(g)(h), 51(a)-(h), 53(c)-(g), 40(c)-(h) |
| D6 — group C | **not met** | not started: 71(a)-(e), 78(a)-(g), 84(a)-(f)(h)(i) |

Files outside the Expected Surface: none; all 29 files map to D1, D2, D3 or the parts of D4 delivered (`CompiledInvariantsTest`, the reader rows, the item-83 paragraph). The landing message does not name 38(a) (settled by #556) and `84(g)`/`EffectiveConfigKey.stems()` as the spec requires and lumps 38 and the unreached items as "left"; it says 12(c) was "settled by #556" while this diff itself adds the ADR 028 entry to the `workflow-engine.adoc` Decisions list.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the 29-file diff, the spec and the landing message; the orchestrator re-read the decisive claim at its lines (`PlanInstanceComposer.java:72-90,148-177`, ADR 021 `:40-50`) and re-read the review gate (`review-gate --pr-number 725`: 0 threads, 0 body findings, merge allowed) and Sonar (`pullRequest=725`: 0 issues). By reading: no build, no test run, no write; the archived PLAN-V2-161 spec was not read by the leaf, so the per-item delivery inside D4 to D6 is a reading of "no diff touches the named surface".

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity |
|---------|-------|---------|----------|
| L1-1 | The spec labels "`outline` and `realized` do not bind the `LANDING` axis" a HYPOTHESIS; the lane reports it "confirmed" because `PlanInstanceComposer.java:165` reads `facts.bound(Axis.LANDING)` for every event and the composer reads no store; that reading shows the opposite: the composition binds the axis from the supplied facts at every event, outline and realized included, so option (A)'s premise "a composition that cannot change the variant" rests on what the assembly supplies and was not confirmed | checked | refutes |
| L1-2 | D4 to D6 are not self-sufficient (the item text lives in the archived PLAN-V2-161 spec), and the scope valve covers only a file-count cut; "merge now, remainder open" is a third path the spec does not define | checked | confirms |
| L1-3 | The spec requires the landing message to name 38(a) and 84(g)/`stems()`; it does not (12(a) was selected by the operator on 2026-12-01 and cut by the lane without naming that selection) | checked | confirms |
| L1-4 | Item 47's "test first" clause is unmeetable as written only in the sense the spec states: ADR 015 keys the phase on the outcome id and `WorkflowEngine.java:885` is `ABORTED_OUTCOME.equals(outcome.id())`; a test could still pin "ends `completed`" for those terminals (none exists), so "no test can pin the opposite" is rhetorical, the cut stands | checked | confirms |

### Layer 2 — Implemented

D1 to D3 are borne out (table). Weaker than the lane's message: the derived landing cases follow the production set, so only the literal pin guards the decision (see L3); 34(c) adds tests of existing behaviour; `workflow-verify.adoc:128` still lists only the targeting rules of `ABORT_TERMINAL_TARGETING` and says nothing of the outcome-id pin (`WorkflowValidator.java:1424-1442`), which is not in this diff.

### Layer 3 — Correct

**The one defect a caller can reach (MAJOR, reported to the operator at once, not fixed inline):** `LANDING_IMMUNE` (`PlanInstanceComposer.java:154-164`) skips the landing check for `outline` and `realized` on the reason that both "read the bound variant the plan was admitted with (`facts.bound(Axis.LANDING)`), and the composer reads no store, so neither can change it". `compose` takes `request.facts()`; `PlanFacts.bound(Axis.LANDING)` (`PlanFacts.java:224-232`) binds plan level, else project, else machine, else shipped; `InstancePruner.bindVariant` (`:249-276`) rebinds the plan unit's axis call site to that variant at EVERY event. So whatever variant the supplied facts bind at `outline` or `realized` is composed into the new version unchecked; the composer never compares it with `request.previous()`, although the previous version carries the admitted variant (the plan unit calls it, the header lists the others as `plan_default` prunes). A caller whose facts carry a changed project- or machine-level variant gets an unvalidated rebinding: the fail-open path ADR 021 exists to close, re-opened for two events (under the 2026-12-01 form it was refused). Whether the assembly supplies facts pinned to the version in force is not visible in this repository (**owed outside**, `plan-marshall-mcp`). The same untrue sentence stands in ADR `workflow-plan/021` (amendment of 2026-12-03, `:43-48`), `doc/specification/workflow-dsl/09-plan-instance.adoc:128` ("keep the variant the plan was admitted with") and `workflow-plan.adoc:255-263`; the limitation is stated nowhere. The lane's reason for leaving the CodeRabbit major open ("the version persists no landing variant") is only half true: the version persists it as the call target of the axis site, so the composer could enforce immunity from `previous`. The operator's decision (skip the check for those two events) is carried out as decided; the defect is that the reason is not true of the code. The test pins "not refused", not "keeps the variant": `landingImmuneSetIsTheDecision` (`PlanInstanceComposerTest.java:1830`) mirrors the set literally, and `laterCompositionSkipsLanding` (`:1803`) and `everyBindingEventIsChecked` (`:1815`) draw their cases from the set and its complement, so a mutant that drops `OUTLINE` from the set moves it into the checked cases and still passes; no test composes `outline` or `realized` with facts binding a variant different from the previous version's.

Other defects and false claims (re-read by the leaf, minor unless marked; the first four are carried):
- ADR `workflow-dsl/018:33`: "`WorkflowPrinter` writes the non-empty default back as `[a, B]`"; `WorkflowPrinter.java:128-131` special-cases only the empty list, a non-empty one goes through `field()`, `scalar()` and `isPlain` (`UnitFrontmatterReader.java:1069`, false for a leading `[`), so it prints `input_default: "[a, B]"` double-quoted; the reader accepts both. The ADR also names an `enum_list` rule that does not exist (`01-grammar.adoc:148-149` is inline), says "since ADR 006" (006 added `[]` to the existing non-empty form), says "in the declared order" (the reader keeps source order), and attributes the decision to the operator "(question put at PLAN-V2-243's outline)" while the spec lists it among the eight answers of PLAN-V2-161 and the lane's three operator questions contain none (the reader and printer behaviour was on `main` from #698). **Carried** (false claims).
- `CompositionRule.java:116-117` `Empty` Javadoc "Never built for the realized footprint" is stronger than the code (no constructor check); the `Unset` Javadoc (`:136-141`) correctly says the invariant is the caller's. **Carried.**
- ADR `workflow-engine/015:39-47` names the three terminals as "the ones the product's units name"; State Catalogue `09:475` also declares `start-epic.abandoned` and `start-epic.refused`, and `09:161` a `terminal refused failure` of the recipe unit, all ending `completed` by the same rule; "no unit of this repository persists an entry's end phase" rests on the specification text and not on a read of the units (the lane reports its hypothesis "not shown by reading", the ADR asserts it flatly). **Carried.**
- `workflow-engine.adoc:565-573`: "passes the entry id as the scope it starts" holds only for a plan- or epic-typed status (`WorkflowStatus` constructor `:148-157` refuses a non-null `scope_id` for the workspace scope). **Carried.**
- `ScenarioFixtures.java:756-759`: `Long.parseUnsignedLong(...,16)` fed to a signed `mapToLong(...).max()`: a seeded id with the high bit set compares negative, so `sequence` can start below existing ids; no test pins the fix. **Carried** (a fix without a test).
- `ExplorerStore.java:227-246`: the empty-enrolled refusal moved into the `mutate` lambda, so a stale revision with an empty enrolled set beside a favourite now raises `SettingsConflict`; the `@throws` text states no precedence; the guard keys on the REQUESTED favourites while the Javadoc says it "would drop the operator's stored favourites and activity"; `core-store.adoc:2966-2990` and its "Tested by" list were not updated for the rule or the read-day window. **Carried.**
- `ExplorerStoreTest.java:307`: `LocalDate.parse("2026-12-03")` is an unmarked literal; `UnitFrontmatterReaderTest` uses `"value" + index` (said to be contract only for the echo bound).
- The lane's "12(c) settled by #556" while this diff adds the ADR 028 entry; the landing message omits 38(a)'s commit and `84(g)`.

**Layer 3 not shown by reading:** the builds, the mutation runs and their log ids (`159f00b7…`, `d6866749…`, `0a50ccbd…`; one id shared by four tests, as the lane says), the 54(d) thread half, 54(i)'s PR body, 52(b) (the ledger), and whether the assembly pins the facts.

### Remainder (the carried items still open; the archived PLAN-V2-161 spec gives their text)

| Item | Deliverable | State | Note |
|------|-------------|-------|------|
| 12(a) | 4 | cut | justified in substance: `phases.init` has `land -> phases.execute.land` and `adopt -> phases.finalize.adopt`, finalize has a re-entry, and `requireDominatorsOf` (`CompiledInvariants.java:924-951`) takes dominance over every starting state, so no plan-phase state dominates every execute target; unjustified in procedure (the operator's selection of 2026-12-01 is not named) |
| 54(d) | 4 | left | the `CompositionChecksTest` half was done in #698; the thread half's reason ("adds no review value") is not shown by reading |
| 54(e) | 4 | recorded | `InstanceComposition.recordKept` (`:89`) has no caller, implementation or test here; Traceability `:303` says "Not implemented yet"; justified for the caller half |
| 54(i) | 4 | recorded | a merged PR body; not shown by reading |
| 54(j) | 4 | left | partially read |
| 34(c) | 4 | partial | the rest is open |
| 52(b) | 4 | cut | owed to PLAN-V2-15's spec in the ledger; unverifiable here |
| 52(c), 52(d), 79(a)-(j), 80(e) | 4 | not reached | no diff touches their surfaces |
| 38(d)(e)(g)(h), 51(a)-(h), 53(c)-(g), 40(c)-(h) | 5 | not started | 53(b)'s "read under the lock" half is delivered in `setFavourites` and untested |
| 71(a)-(e), 78(a)-(g), 84(a)-(f)(h)(i) | 6 | not started | |
| 38(a), 34(g), 83, 84(g) | 3 and 4 | delivered or settled | 38(a) by #556, the commit is not named in the landing message |

**All of it is staged as PLAN-V2-263** (WS-01, five deliverables: the immunity, the carried false sentences and the unpinned fix, and the three remainder groups): no staged plan fits (PLAN-V2-262 is the closeout of the controls and the landing subject, a different surface), and the remainder is unmet deliverables of an operator-approved plan, not residue.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | scripted over every added message |
| CLAUDE.md § Code Standards | generators; literals only where the contract and said | partial | `ConfigKeyRegistryTest` now draws; `"2026-12-03"` and `"value" + index` unmarked |
| CLAUDE.md § Code Standards | no AAA comments; `@DisplayName`; no new hand-written fake (the hand-written `uncommittedStep` helper was removed); Optional only as a return type; no generic catch | conforms | |
| CLAUDE.md § Code Standards | no sentence stronger than the code | **deviates** | the immunity claim in the Javadoc, ADR 021, `09-plan-instance.adoc:128`, `workflow-plan.adoc:255-263`; ADR 018's printer sentence and "in the declared order"; `CompositionRule.Empty`; ADR 015's inventory |
| spec Done-when | the landing message names every archived item as met, cut or left | **deviates** | 38(a) and 84(g)/`stems()` not named; 52(c)(d), 79, 80(e), 38/40/51/53/71/78/84 lumped as "left" |
| R14 | Javadoc, guide, ADR and test of a changed rule agree | partial | `workflow-verify.adoc:128`, `core-store.adoc:2966-2990` |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 (the lane started on 0.1.2228 skew, regenerated on the operator's word).
- Duration: six routed builds (two waited 389 s and 1017 s in the queue), none killed; Sonar found 4 issues at `3d913df7` (S6126 x2, S5778, S3415), all fixed, 0 open at `02ec1da0`.
- Anomalies: **the lane ended by the operator's selection "merge now, remainder open"** after he had authorised it to deliver the remainder; the mailbox read `no_mailbox` / `never_delivered` three times (not read as "no mail"); the pre-commit rewrite of `SubWorkflowExecutionTest.java` is carried in the open PR #734 (see the 234 landing).

## Routing and Merge Behavior

- Review: `coderabbit` (required): reviewed `3d913df7` with 1 major, 6 minor and 1 nitpick, re-checked green on `02ec1da0`; the minors and the nitpick fixed in `95be5f51`; **the major ("outline/realized immunity cannot be enforced because the version persists no landing variant") was answered, not fixed, and is open as a finding in substance** (see Layer 3); `sourcery` refused on its own budget. Re-read: 0 unresolved threads, 0 body findings, merge allowed (the thread was replied to and resolved).
- CI/merge: merged through the merge queue as `6fe95475`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=725` (issues 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped` (partial: 3 of 6 deliverables); `pr` `725`; `landing` `landings/PLAN-V2-243.md`; `plan_marshall_plan_id` `v2-243-closeout-and-remainder-of-161-workflow-engine-and-dsl-residue`
- [x] epic.md narrative reconciled; the major reported to the operator at once
- [x] the remainder and the carried false claims staged as PLAN-V2-263 (WS-01, five deliverables, one ask-at-refine question, recommendation A, confidence 60); every minor stays in this record
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- PLAN-V2-263: the immunity (code or sentences), the carried sentences, the unpinned fix, and groups A, B, C.
- Owed outside, `plan-marshall-mcp`: the facts at `outline` and `realized` must be pinned to the version in force until the composer enforces it; the assembly's units that declare `plan.aborted` or `epic.aborted` with another outcome id (owner-register E36, as before).
