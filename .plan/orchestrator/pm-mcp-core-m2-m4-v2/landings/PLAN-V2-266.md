# Landing Analysis: PLAN-V2-266 — the remainder of PLAN-V2-264, group C: the carried items 71, 78 and 84 (shipped; two documentation majors, residue staged in PLAN-V2-260 D13)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #764 (merge commit `4c7578b2e`, 2026-12-05T22:25:59Z; 26 files, +552 -62)

> Landing record, written by the `analyze` verb on 2026-12-05 (twenty-fifth pass, second act) from the lane's landing
> message `rb-v2-266-...-001` (a lead, not a fact; revision 1, amended 27 s after the first write), the merged diff at
> `4c7578b2e`, the review numbers re-read through `runbook_lane review-gate --pr-number 764` (0 unresolved threads, 0
> body findings, `merge_allowed: true`, equal to the landing) and one read-only three-layer leaf; the orchestrator re-read
> the two majors at their lines. The harness is `opencode` with `guard: none`; the mutation log ids and the build job ids
> were not re-run. The message is incomplete: `total_tokens` and `plugin_version` are `unknown`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| The carried items, 71(a)-(e) | shipped-as-specified; **71(d) named as not delivered and permitted** | the spec's Done-when allows "the landing message names the part not delivered and why"; the code order supports the reason: the raise returns `PrimitiveRun.Raised` (`WorkflowEngine.java:1661-1665`) before the merge into the result record (`:1667`), and the record is rebuilt on the next advance, so no test can observe the order. `ReasonConditionTest.clearedConditionRunsAgain` reads the history `[ENTERED, ENTERED, LEFT, ENTERED]`; `compositeJobRestsAfterTheClear` and `operatorLinkRestsAfterTheClear` assert rest, call counts and empty history; `PrimitiveRegistryTest` pins 32 and 33 characters |
| 78(a)-(g) | shipped-as-specified | `CommandId` Javadoc, `core-id.adoc`, identifier registry (a); `shouldCarryTheFrameCorrelation`, `shouldPersistNeitherCommandNorSettlement`, `shouldWriteNothingOnAFault` (b); `05-primitives.adoc` (c); the single `WIRE_NAME_GRAMMAR` on `PrimitiveOutcome` and `OutcomeReason` read by `PrimitiveRegistry` and `CommandSettlement` (d); (e) already settled on `main`; (g) correctly not edited |
| 84(a)-(f), (h), (i) | shipped-as-specified | revision `3`, the `realized` event, the "Amended by" notes of ADR `core-store/071` and `workflow-plan/008`, Traceability rows, `commit-boundary.adoc` (the matcher covers the hook family only, true: `ProtectedPaths` has `HOOK_DIRECTORIES` and `HOOK_FILES`), the sorted footprint digest (h); 84(g) correctly omitted (`CompositionRules` refuses `empty` and `unset` on `realized_footprint`) |

The diff is 26 files, far under the valve. The landing says five files outside the spec's Expected Surface; the diff has **nine** (it omits `OutcomeReason.java`, `ReasonPrimitives.java`, `CommandDispatchTest.java` and `ReasonFixtures.java`). Six Expected-Surface files are unchanged (`CommandSettlementTest`, `CompositionRule`, `CompositionRules`, `CompositionRequest`, `CompositionRulesTest`, `PlanInstanceComposerTest`).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`) — reason: reading merged code is the depth the Dispatch Decision Rule exists for.
- **Verdict:** layer 1 findings (1 evidence-form issue, 4 minors); layer 2 findings (2 majors, 5 minors); layer 3 findings (6 minors, no defect).
- **Orchestrator re-reads** (at `4c7578b2e`): `workflow-engine.adoc:209, 277-279`; `WorkflowStatusCodec.java:306` and `WorkflowStatus.java:224`; `PlanFacts.java:64, 199`; `CompositionRule.java:83, 108, 127, 149, 179`; the landing's mutation table; the review numbers; the diff size.

### Layer 1 — Specified

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L1-1 | The landing's mutation table cites `51e66fbd…` for four different tests and mutations (`refusesAnInvalidConditionKind`, `raisesPreconditionUnmet`, `shouldCarryTheFrameCorrelation`, `realizedFootprintDigestIgnoresOrder`) and `aa9ab078…` for four more: eight of eleven tests rest on two ids, so the ids are one combined scratch run, not "a log id each". The leaf judged each of the eleven tests by reading and found every one can fail on the mutation it names, so this is an evidence-form gap, not a test that cannot fail | checked as to the message; ids not verified; **minor** (R22: the tests can fail) | the message's table |
| L1-2 | The landing's "five extra files" is nine | checked, minor | `git diff --stat` against the spec's Expected Surface |
| L1-3 | ADR `core-spi/020` is not in the Traceability Documentation cell of the command and settlement rows (`:2967-2991`) nor in the Decisions list of `core-spi.adoc` (`:542-559`, stops at 018) | checked, minor (folded into PLAN-V2-260 D13 (d)) | the two lists |
| L1-4 | The guide `workflow-engine.adoc` cites "the landing" as the place that names the undelivered 71(d); a guide should not cite a landing message | checked, minor | the raise bullet |
| L1-5 | ADR `core-spi/017` records its amendment in Consequences, ADRs 071 and 008 in Status | checked, minor | the three files |

### Layer 2 — Implemented

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L2-1 | **`workflow-engine.adoc:277-279` says "no command id reaches the stored status or the history"** (`shouldPersistNeitherCommandNorSettlement`). A pushed frame's command id IS persisted: `WorkflowStatusCodec.java:306` writes `command_id` for each `call_stack` frame (`WorkflowStatus.java:224`). The test chains a unit with no call and its display name says "command id of a settlement"; the guide's paraphrase is stronger than the test | checked, **major** (a sentence stronger than the code), confidence 70 | the five lines |
| L2-2 | **The `PlanFacts` class Javadoc (`:64`) says "only `disjoint`, `equals` and `in` read" `realized_footprint` and "each treats absence as indeterminate".** `PlanFacts.text(REALIZED_FOOTPRINT_FACT)` answers `Optional.empty()` (`:199`) and `CompositionRule.Equals` and `In` read `facts.text` (`:83`, `:108`), so they never hold on this fact even when the footprint is present; only `disjoint` reads the list. The parser admits them, so they are dead rules. The archived spec's 84(d) text carried the same inaccuracy and the lane copied it | checked, **major** (a false statement in a Javadoc and the guide), confidence 60 | `PlanFacts.java:64, 199`, `CompositionRule.java:83, 108` |
| L2-3 | The guide says a composite job state "parks again" (`:209`), the test and the engine say it rests | checked, minor | `workflow-engine.adoc:209`, `WorkflowEngine.java:489-490` |
| L2-4 | "Each grammar is declared once" holds inside `core.spi`; the same pattern is also declared in `UnitFrontmatterReader.java:161, 164`, `WorkflowStatus.java:114` and the Javadoc text of `CommandSettlement` and `core-spi.adoc`; `PlanHistoryLine` has its own unbounded patterns (ADR 020 acknowledges that one); ADR 020's Consequences omit the others | checked, minor | the five places |
| L2-5 | The guide cites "(ADR 029)" for why a malformed request is a constructor refusal; ADR 029 gives no rationale and "a refused version is a value" belongs to ADR `workflow-plan/002`. The order-insensitive digest of 84(h) has no ADR text (ADR 029 `:48-50` still says "canonical JSON list") | checked, minor | ADR 029, the guide |
| L2-6 | `PlanFacts.digest()` Javadoc (`:313-316`) does not say the footprint is sorted; only `realizedFootprintDigest()` does | checked, minor | `PlanFacts.java` |
| L2-7 | The ADR numbers and files cited exist (`core-store/091`, `workflow-plan/029`, `workflow-verify/044`, `core-spi/020`); "every command id draws per primitive run" holds (`WorkflowEngine.java:1643`) | checked, info | — |

### Layer 3 — Correct

No defect. Minors: the sort in `PlanFacts.digest()` is a behaviour change beyond 84(h) that the landing discloses; the header digests are persisted, so a stored header over an unsorted footprint would now mismatch, but nothing in the repository compares `plan_facts_digest` across versions and no assembly composer of `realized` exists yet (leaf confidence 70 that it is benign); the grammar constants are public fields on the SPI interfaces (an enum implementing both would make `WIRE_NAME_GRAMMAR` ambiguous, none exists); `IDENTIFIER`, `WIRE_NAME` and `OUTCOME_WIRE_NAME` are three aliases of one pattern; no test covers a reordered footprint at the `CompositionRequest` level (only the digest equality); `realizedFootprintDigestIgnoresOrder` uses two literals without a contract comment; `ReasonPrimitives.switchedReasonWireName` and `ReasonFixtures.switchedConditionKind` are volatile static test state reset in `@AfterEach` (a lead; no parallel execution is configured). Every assertion message read is 20-60 characters; no test is a constructed-value assertion or a bare `assertThrows`. The 71(b) item offered "test it or convert it to a fault"; the landing pinned the escaping `IllegalArgumentException` and documented it, which the spec permits.

## Minors kept here (no deliverable)

L1-1 (the shared mutation ids), L1-2, L1-4, L1-5, L2-3 and L2-4 stay here under R22; L1-3, L2-1, L2-2, L2-5 and L2-6 are folded into the one deliverable of the staged PLAN-V2-260, D13. The layer-3 minors stay here.

## Conformance to the Project's Own Rules

- **R10** is met in substance (every test can fail on the named mutation) and not in form (two ids for eight tests). **R19**: nine extra files, five named. **R14**: the guide and Javadoc sentences of L2-1 and L2-2 are stronger than the code. No other break found; the lane's report lists shell file operations (`ls`, `wc`, `grep`, `date`) and one read outside the repository, nothing written through the shell.

## Metrics and Anomalies

- Review numbers 0/0/0 and Sonar `0`, quality gate `ok`, as the message says; one CodeRabbit rate-limit refusal resolved by the automatic review of the next head; one `quarkus-alignment` job failed on a Maven Central 404 independent of the diff and passed on the rerun; Sourcery refused on its monthly quota (optional).
- The message was amended 27 s after the first write (revision 1); the amendment was read as the current text.
- Tests per head grew 13 972 → 14 022; the lane ran two self-review rounds (round 1: three major and five minor statement defects, all fixed).

## Routing and Merge Behavior

Merged through the queue after `merge_allowed`; CodeRabbit (required) reviewed `48e35e4` (two minor inline findings, fixed) and `cc027ef8` (no actionable comments).

## Reconciliation Actions

- [x] Landing record written; review numbers re-read; the two majors re-read at their lines.
- [x] The residue staged as PLAN-V2-260 D13 (documents and Javadoc only; no behaviour change).
- [x] Row set to `shipped`, message archived, pair moved to `queue/archive/`, `plans/archive/`.
- [ ] Nothing pending with the operator.

## Follow-Ups

- PLAN-V2-260 D13 (staged, not emitted). PLAN-V2-259 D14 and PLAN-V2-266's former overlap with 259 (`PlanInstanceComposerTest`, `workflow-plan.adoc`) are gone: 266 has landed, so 259 reads what it left.
