# Landing Analysis: PLAN-V2-261 — Closeout of 147 and 168: the evaluator and the style stripper

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #754 (https://github.com/plan-marshall/pm-mcp-core/pull/754), merged through the merge queue as `c189c2c30471069058deceb7becff38d2b6ed270`

> Landing record for one shipped plan, written on 2026-12-05 (sixty-fourth run, twenty-third pass) from inbox message `plan-v2-261-closeout-147-168-evaluator-stripper-004.md`. The message is a lead; the PR state, the merge commit and the diff were read back, and the merged code was read on three layers.

## Deliverable Fidelity vs Spec

The lane reports 9 of 9 deliverables done; its functional review rates 4 met and 5 met with residuals, 0 not met. The diff is 57 files, +1844/-360, in `pm-core` (profile, id), `pm-runtime` (icon, launch, worker), ADRs, developer documents, Traceability and the profile-schema specification; no `pom.xml`, no new dependency. The leaf traced the deliverables below; D5, D7 and D8 were not traced one by one by this reading and stand on the lane's own report (recorded, not corroborated).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 usage accumulation keeps each figure's own highest | shipped-as-specified | `UsageTurns.java:150-160` (`increase` against `highest`); `UsageTurnsTest.aDipAndRecoverCountsOnlyTheIncrease` gives 10,15,0,7 on the old code. The spec rule `01-profile-schema.adoc:301` was left unamended beside the accepted "a line without usage makes the next unmeasured" (L1-6) |
| D2(a) classes: an unattempted outside call is `not_run` | shipped-as-specified | `ClassesEvaluation.java:97-99`; `StageEvaluationsTest.anUnattemptedOutsideCallIsNotRun` |
| D2(b) isolation: four observations become record fields | shipped-as-modified | `IsolationEvaluation.java:64-70`; the run count became the boolean `instructionFileFallback`, still caller-supplied (L2-3) |
| D3(a) a not-run optional stage with no resume form is eligible | shipped-as-specified | `ProfileWorkerEligibility.java:332-340`; `aNotRunOptionalStageIsEligible` carries a resumability object |
| D3(b) env rule on non-shipped profiles | shipped-as-modified | the premise is moot for shipped profiles (`ProfileWorkerEligibility.java:226`); its test cannot fail (L2-8) |
| D4(a)(c)(d) candidate assembler, Optional returns, shared limit helper | shipped-as-specified | `CandidateAssembler.java:125,158`; `LimitsEvaluation.java:64` |
| D6 icon sanitiser | shipped-as-modified | refusal paths shipped; the Javadoc of `PngSanitiser` was not corrected, two test inputs miss the spec's exact case (L2-6, L2-7, L2-9) |
| D9(b) harness list order | shipped-as-modified | the premise is false (`HarnessList.java:27,67` already sorts); the change is Javadoc only and its test passes on the old code (L1-4, L2-12) |
| D5, D7, D8 | not traced by this reading | the lane's report only |

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface, 49 tool uses, no write), and the orchestrator re-read the production points below at `c189c2c30` before writing them. The reading is by reading, no build, no test run, no write.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and the diff is 57 files. The spec and the landing narrative reached the leaf as copies outside the ledger tree, so the leaf opened no `.plan/` path.
- **Verdict:** layer 1 findings (6, none a blocker); layer 2 findings (6 minors); layer 3 findings (6 minors, 2 not shown by reading); no blocker and no major on any layer.
- **Re-read by the orchestrator at `file:line`:** `VerificationStages.java:123-132`, `ProfileWorkerEligibility.java:226,332-340`, `IsolationEvaluation.java:64-70`, `ClassesEvaluation.java:92-104`, `HarnessList.java:27,67`, `UsageTurns.java:150-160`, `IconStore.java:331` (and the diff hunk `dot <= 0` to `dot < 0`), `IconStore.java:284-290`, `PngSanitiser.java:22-26`, `SvgSanitiser.java:150-170`, `ResumabilityEvaluation.java:58-68`, `ProfileWorkerEligibilityTest.java:476-484`, `IconSanitiserTest.java:332-348`. **Not re-read, recorded as unverified leads:** the test-level claims `SessionLogTest.java:80`, `HarnessListingsTest.java:123` and the `StageEvaluationsTest`, `CandidateAssemblerTest` and `UsageTurnsTest` pass/fail claims (they rest on running the old code, which a reading cannot do).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | D5(d) says twelve stages depend on launch; the table holds eleven | checked | refutes | `VerificationStages.java:125-131` (re-read) |
| L1-2 | Q1's "hold or resume non-null" would make every validated profile declare a form; the landing reads `hold == true` or `resume` non-null | checked | refutes | `ProfileWorkerEligibility.java:332-340` (re-read) |
| L1-3 | D2(b) offers the run count "from the draft's declaration"; the draft declares no fallback | checked | refutes | `IsolationEvaluation.java:64-70` (re-read) |
| L1-4 | D9(b) says an enrolment without a candidate is appended at the end; the constructor already sorts | checked | refutes | `HarnessList.java:27,67` (re-read) |
| L1-5 | D3(b) says most profiles are refused by the env rule; shipped profiles return eligible first | checked | refutes | `ProfileWorkerEligibility.java:226` (re-read) |
| L1-6 | D1 accepts "a line without usage makes the next unmeasured", against the rule "increase over the highest value seen before" | checked | refutes | `UsageTurns.java:156` (re-read); `01-profile-schema.adoc:301` unamended |

The spec was a running spec, not a staged one, so no corpus verdict is persisted for these claims (`corpus set-verdict` addresses claims of staged specs). **Layer 1 verdict:** findings — 6.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `UsageTurns.java:64` | `aDipAndRecoverCountsOnlyTheIncrease` (fails on old code) | `SessionLogTest.manyBlankLinesAreSkipped` gives the same result on the old split code: it cannot fail on the allocation change (L2-1, not re-read) | checked |
| D2(a) | `ClassesEvaluation.java:97` | `anUnattemptedOutsideCallIsNotRun` | none | checked |
| D2(b) | `IsolationEvaluation.java:149` | the Observation test with a matched `clean()` control | the int became a boolean, so the "three-run guard of PM-WATCH-CLIENT-19" is disabled by omission, and the Javadoc "no caller chooses the count" overstates (L2-3) | checked |
| D3(a) | `ProfileWorkerEligibility.java:336` | `aNotRunOptionalStageIsEligible` | none | checked |
| D3(b) | `ProfileWorkerEligibility.java:226` | `aShippedProfileWithEnvAndNotRunSettingsIsEligible` cannot fail on any change to `envDeclared`, because the gate returns first (L2-8, re-read) | none | checked |
| D4(a)(c)(d) | `CandidateAssembler.java:125,158`; `LimitsEvaluation.java:64` | nine-trial and unconfined tests | none | checked |
| D6(a) | `IconSanitiserTest.java:334` | the case lacks the `;` of the spec's exact input, so the case where a parser reads `position:fixed` is not pinned (L2-6, re-read) | none | checked |
| D6(d) | `PngSanitiser.java:24,43` | none | ADR 012 calls the sentence stronger than the check (R14); the Javadoc kept it (L2-9, re-read) | checked |
| D6(e) | `IconSanitiserTest.java:344` | asserts only that a fragment `url(` is kept after U+0130 and U+0131; no case that an external `url(http...)` is still refused (L2-7, re-read) | none | checked |
| sweep | `IconStore.java:331` | documented in the Javadoc and ADR 013 | `dot <= 0` became `dot < 0`, so a regular `.svg` or `.png` is now deleted; absent from the narrative's behaviour-change list (L2-10, re-read) | checked |
| D9(b) | `HarnessListingsTest.java:123` | passes on the old code, a pin and no regression test (L2-11, not re-read) | none | checked |

**Layer 2 verdict:** findings — 6 minors (L2-1, L2-3, L2-6 to L2-9, L2-10).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ClassesEvaluation.java:97` | `insideTools={}`, `outsideTools={}`, `outsideCallSucceeded=false` | the status is `NOT_RUN` before the inside check, so a missing inside tool reads `not_run` instead of `failed` with `inside_tool_absent`; an absent outside tool cannot be recorded as enforced (the lane's residue 1) | minor |
| L3-2 | `IsolationEvaluation.java:66` | a builder that omits `decoyEndpointRequested`, `canaryVariablePresent`, `decoyMemoryNoteKnown` or `memoryFileWritten` | each defaults to `false` and counts as observed absent; ADR 018 "an isolation that did not observe all eight absent is not measured" is stronger than the type can express | minor |
| L3-3 | `SvgSanitiser.java:155-165` | an ASCII start that names another encoding (ADR 012:55 names Cp037), or an EBCDIC start | `requireDecodable` refuses only UTF-32 marks and a NUL in the first four bytes, so the DOCTYPE scan is blind to it; the class Javadoc `:32` omits the bound | minor |
| L3-4 | `IconStore.java:284-290` | a transient `UncheckedIOException` on the index read | the index is quarantined and `recover()` then deletes every icon file; ADR 013 does not name this trigger | minor |
| L3-5 | `ResumabilityEvaluation.java:63` | a profile that declares a resume form and a hold-only measurement | passes with the resume form not measured (the lane's residue 2, documented) | minor |
| L3-6 | (conformance) | — | the Javadoc, ADR and test of a changed rule disagree in `PngSanitiser.java:24,43` and `SvgSanitiser.java:32`, against the Done-when "agree in one commit" | minor |

**Layer 3 not shown by reading:** L3-7 — ADR 012:55-58 and ADR 013:87 state that a DOCTYPE in a declared-encoding document is refused by the reader's DTD event; what StAX does with `SUPPORT_DTD=false` needs a run. L3-8 — `IconStore.isHttpsUrl` refusal of `https://@host` and the `%40` forms rests on the JDK `URI` returning an empty userinfo and a null host; the test name says measured, the reading cannot show it.

**Layer 3 verdict:** findings — 6 minors; not shown by reading — 2. No blocker, no major, so nothing is reported as urgent.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `@NullMarked` per production package | conforms | no package-info touched |
| CLAUDE.md Code Standards | Optional returns; Optional never a parameter | conforms | `toolSetOf`, `evaluationOf`, `codeOf`, `costIncrease`, `higherCost`, `resultPointer` return Optional |
| CLAUDE.md Code Standards | record of four or more components carries `@Builder` | conforms | `IsolationEvaluation.java:64` |
| CLAUDE.md Code Standards | no generic catch or throw | conforms | no catch added |
| CLAUDE.md Code Standards | CuiLogger with LogRecord holders | conforms | no logging added |
| CLAUDE.md Code Standards | JUnit 5 only, no new hand-written fake | conforms | real lock manager, TempDir, builders |
| CLAUDE.md Code Standards | generator data, a literal only as the contract | conforms | 10,25,5,12 and U+0130/U+0131 carry a display name or comment |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | not_shown_by_reading | sampled messages in range; the scanner needs a run |
| CLAUDE.md Dependency Rules | no `pom.xml` change | conforms | 57 files, none a POM |
| Spec Done-when and R14 | ADR, Javadoc and test of a changed rule agree in one commit | deviates | `PngSanitiser.java:24,43`, `SvgSanitiser.java:32` |

## Minors kept here (no deliverable)

The default plan profile keeps minors and infos in the landing record. Two of them are, by the standing rule R22 of this epic, "tests that cannot fail" and "false claims", and are carried to an Open Defect instead (see Follow-Ups).

| Finding | Severity | File:line |
|---------|----------|-----------|
| L1-1, L1-2, L1-3, L1-4, L1-5 (spec premises refuted, no code effect) | minor / info | see Layer 1 |
| L2-3, L2-6, L2-7, L2-10, L2-11 | minor / info | see Layer 2 |
| L3-1, L3-2, L3-3, L3-4, L3-5 | minor | see Layer 3 |

## Metrics and Anomalies

- Tokens: 31,796,978 (model `claude-sonnet-5-5`, harness `claude`, plugin and executor `0.1.2235`)
- Duration: 58,422 s wall; a 14-hour pause in 5-execute came from the weekly API limit
- Anomalies: `effort` is `unknown` (no effort stamp; the runtime-stamp refresh answered `model_unknown`); the shared build daemon was stale, so builds ran in process and a queued job (`20a25b05691447e480158614b6784ac8`) may still run later; the execute-exit freshness check accepted a pm-core verify while the two handed-back builds (the whole-tree quality gate and the pm-runtime verify) had not run, and both were run before the merge (forwarded as candidate lesson to plan-marshall); `marshal.json` is stale (run /marshall-steward); the lane's "fails on the old code" claims for the lock mutation and the scratch grammar were partly not re-run, and the TASK-19 guard test could not be shown failing without a production change

## Routing and Merge Behavior

- Review: CodeRabbit participated; Sourcery refused on size (2204 changed lines over its 150000 diff-character cap). 10 comments responded, 0 untransmitted, 0 deferred. The three review numbers the landing carried as `unknown` were re-read through `runbook_lane review-gate --pr-number 754` on 2026-12-05T15:23:48Z, after the merge: `unresolved_review_threads` 0, `review_body_findings_total` 0, `review_body_findings_handled` 0. `unknown` is no claim, so there is no difference to classify; the handled count is **not re-verified** (the run's `finding:` lines were not read).
- CI/merge: 18 checks green, merged through the merge queue as `c189c2c30` (`gh pr view` read: `state: merged`, same merge commit). The commit is on `origin/main` (`git log` lists it with #754).
- Sonar: the landing says `sonar_open_new_issues=0`; the re-read of PR 754 returned `count_status: undecidable` (`head_revision_unavailable`, the PR being merged), so the figure is **not re-verified**, and no anomaly is claimed.
- Collisions: none recorded.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-V2-261 --status shipped`
- [x] row `pr` stamped — `754`
- [x] row `landing` stamped — `landings/PLAN-V2-261.md`
- [x] row `plan_marshall_plan_id` stamped — `plan-v2-261-closeout-147-168-evaluator-stripper`
- [x] epic.md narrative reconciled (Queue annotations, Open Defect for the incomplete landing and the residue)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

Routed under the default plan profile (`standards/plan-profiles/default.md`, Handling leftovers): no follow-up becomes a spec without the operator's word.

- The lane's two residues (the outside-tool-absent evidence, and a declared resume form that must be measured before the record may pass) belong to the staged PLAN-V2-148 (the verification runner); noted as a Queue annotation on 148, not folded, because 148 re-grounds first.
- The rest (L2-1, L2-8, L2-6/7 test pins; L2-9 and L3-6 false claims in Javadoc; L3-3 and L3-4 ADR statements; the spec rule at `01-profile-schema.adoc:301`) are recorded as one Open Defect in `epic.md` for the next leftovers plan; no plan is staged.
- The three candidate lessons of this plan went to plan-marshall's `lessons-routing` inbox (`pm-mcp-core-m2-m4-410` to `-412`).
- The landing message is incomplete (`effort`, `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled`): recorded as an Open Defect.
