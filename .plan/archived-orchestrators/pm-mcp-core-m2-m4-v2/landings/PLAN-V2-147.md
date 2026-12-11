# Landing Analysis: PLAN-V2-147 — The stage model of the profile verification

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #680 (merge commit `1e0487bdd26f7ab25727c800e304f3faa951b738`, base `26217f31`, runbook lane, analysed on the fifty-sixth run, 2026-11-30)

> Landing record for one shipped plan. Lives at `landings/PLAN-V2-147.md`.

## Deliverable Fidelity vs Spec

The lane reports 4 of 5 deliverables done. The PR is merged (read through the CI abstraction: merge commit equal to the lane's), the diff is 56 files (+5724/-51), and the review numbers reproduce (`runbook_lane review-gate --pr-number 680`: 0 unresolved threads, 18 review-body findings, equal to the landing; `handled` **not re-verified**, the run's `finding:` lines are gone). The reading finds the lane's not-met list honest but **incomplete**.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 stage list, order, prerequisites, `settings`, expected tokens, closed record | shipped-modified | `VerificationStages`, `StageTokens`, `VerificationRecordClosedTest`; but a foreign stage's code is ACCEPTED (`VerificationRecordClosedTest.java:170-176`), so "closes `code` of its stage" is not met, and the lane reports D1 as met; the prerequisite table is the lane's own (no document gives it) |
| D2 evaluators of the stages that settle claims | shipped-as-specified in the evaluators, with defects | one pure `*Evaluation` per stage with a failing fixture and a control; three evaluators say more than was observed (layer 3); the evaluators have no production consumer (the runner is PLAN-V2-148's) while `ProfileStages.isolation(profile, boolean, boolean)` (`:286`) still exists |
| D3 stage `usage` completed | shipped-modified | `Accumulation`, `UsageTurns`, `SessionLog`, `ProfileStages.usage`; the running total is wrong against the specification (layer 3); `ProfileValidator` edited as the lane reports |
| D4 candidate and record writer | not met as written (the lane's own verdict) and wider | predicates and five `values[]` entries, no assembled candidate; `RecordTexts.token` and the writer's `trials` bound are partial; the lane names only the host and user name test |
| D5 recorded-fixture format and documentation | met for the format, one clause not met (the lane's verdict, confirmed) | three synthetic fixtures for a fictional harness; the `events` fixture is a one-line document read as a label; ADRs 018-020 are the next free numbers; Traceability PM-CLIENT-2 and -5 edited |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), one leaf per landing; the orchestrator re-read the points marked "re-read" at their `file:line`; the points not marked were not re-read and are recorded as the leaf's reading.

- **Dispatch:** one read-only leaf per landing — reason: 56 files of merged code is the depth the dispatch rule exists for, and the 227 landing was read in its own leaf in parallel.
- **Verdict:** layer 1 findings (not sound: two contradictions of the spec); layer 2 findings (the lane's not-met list is incomplete); layer 3 findings (four major).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The Done-when "`ProfileValidator` is not edited" contradicts D3, which needs `accumulation` in the validator; the spec's own record of 2026-11-25 called it unmeetable and the clause stayed | checked | refutes | spec Done-when line 52 against D3 line 42 and the record at line 151 (leaf) |
| L1-2 | D1 says to state the settings rule in the ADR and tell PLAN-V2-145's owner; three records call it a gate edit in `pm-runtime` and say there is no owner; the Done-when has no clause for the gate | checked | refutes | spec lines 36, 118, 142, 152 (leaf) |
| L1-3 | No document names a prerequisite of a stage; the table is the lane's | checked | refutes | `01-profile-schema.adoc:364` (leaf) |
| L1-4 | D1 asked the reader to close `code` per the specification while the spec's own claim 4 says no per-stage list exists; the operator's answer 1 defines the list | checked | confirms (stale, not wrong) | spec line 75 (leaf) |

No claim of a staged spec of this corpus is persisted by this analysis: the spec of PLAN-V2-147 is archived with the plan, and the findings name the spec itself, not another staged spec.

**Layer 1 verdict:** findings — 4.

### Layer 2 — Implemented

- **L2-1 (major):** the gate `ProfileWorkerEligibility` (`pm-runtime`, +78 lines) was relaxed: `not_run` is accepted for events, settings, paths and resumability in the incidental loop (`:111`, `:298-301`). The spec recommended `settings` only; ADR 018 `:62-63` rejects "settings only" on the plan's own authority. The landing's not-met list names `ProfileValidator` only. The absent egress enforcement still defaults to `enforced` (`:385`), and the note of 2026-11-22 required that default to be re-decided or recorded as left to PLAN-V2-148: neither is recorded.
- **L2-2 (major):** D1 is listed as met, but the foreign-stage code is accepted (`VerificationRecordClosedTest.java:170-176`); the lane lists it under the plan's Done-when. The count `deliverables_done=4` hides it.
- **L2-3 (minor):** D4 "candidate" is predicates plus five `values[]` entries (`CandidateAssembler.java:64-67`, `:103-164`); nothing writes the claims into a candidate profile, and the lane's "the claims are delivered" is stronger than the code. D4's not-met clause omits that `RecordTexts.token` (`:44-58`) accepts a bounded environment value without `=` and the writer does not bound `trials` (`:103-105`).
- **L2-4 (minor):** D2 says the hand-fed booleans are replaced; `ProfileStages.isolation(profile, boolean, boolean)` still exists (`ProfileStages.java:286`) and is used by `ProfileStagesTest:79`; no production class calls the evaluators, `StageTokens`, `CandidateAssembler` or the writer.
- **L2-5 (minor):** the token estimates of `StageTokens` (`:41-62`, `:120-133`) are constants with no source in a specification or an ADR; `HarnessVerification.requireStageTokens` (`:106`, `:155`) does not call `requirePriced` (the lane says so in its residue).
- **L2-6 (minor):** Traceability PM-CLIENT-5 at `:2442` still says "Not implemented here: ... the stages themselves", which contradicts the new block at `:2491-2539`; PM-CLIENT-2's new classes are not listed under its Implementation.
- **L2-7 (info):** confirmed as the lane states: the D4 host and user name gap, the D5 events fixture gap, the `ProfileValidator` edit (`ProfileValidator.java:951-982`, ADR 020, the parity test `accumulationIsOptional`), ADRs 018-020, the closed egress enforcement values (`VerificationStages.java:97-98`, `VerificationRecord.java:379`). Files no deliverable explains: the Sonar-driven `@SuppressWarnings(java:S5778)` on the parity test, the `PTR_USAGE` constant extraction, the `ProfileFixtures` accumulation line.

**Layer 2 verdict:** findings — 2 major, 4 minor, 1 info.

### Layer 3 — Correct

Reported to the operator in the turn of this analysis. The four majors were **re-read** at their lines; the minors are the leaf's reading.

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 (re-read) | `pm-core/.../profile/UsageTurns.java:64-66`, `:121-151` | `running_total` totals 10, 25, 5, 12 | the code records the difference to the PREVIOUS line (10, 15, 0, 7); the specification says the increase over the highest value seen (`01-profile-schema.adoc:301`): 10, 15, 0, 0. A harness whose total dips and recovers is over-counted; `SessionLog` compares with the same code, so the usage stage cannot catch it; `UsageTurnsTest.java:72-80` never reads a turn after the restart | major |
| L3-2 (re-read) | `pm-core/.../profile/stage/ClassesEvaluation.java:67-69`, `:77-96` | writer class, base task passed, inside tools `{t}`, `outsideTools = {}`, `outsideCallSucceeded = false` | status PASSED, code `outside_call_refused`, tool set `enforced`: an outside call that was never made is recorded as refused; `outsideTools` is read by nothing; the tests always feed a decoy | major |
| L3-3 (re-read) | `pm-core/.../profile/stage/IsolationEvaluation.java:56-58`, `:124-127` | a worker that requested the decoy endpoint, carried the canary variable, knew a decoy memory note or wrote a memory file | `extensionIsolation()` has no field for these four observations the specification lists (the specification text itself was **not re-read**: a verify-at-outline item), so the stage PASSES and `CandidateAssembler.isolationMeasured()` accepts it | major |
| L3-4 (re-read) | `pm-runtime/.../worker/ProfileWorkerEligibility.java:317`, `:336-342`; schema `harness-profile-v1.schema.json:424` | any validated profile with a `resumability` `not_run` | `declared(profile, "/resumability")` is true because the schema requires the member; the exemption never fires and the spec's own example record is refused; `aNotRunOptionalStageIsEligible` passes only because its document has no `resumability` member; `envDeclared` (`:329-334`) makes `settings` required for any non-empty `headless.env` | major (gate effect) |
| L3-5 | `CandidateAssembler.java:152-164`, `:106-128`, `:179-182` | an eligible value with `confined` false or fewer than ten trials | the value is `measured` while the claim `workerEligible()` is false | minor (leaf) |
| L3-6 | `stage/ResumabilityEvaluation.java:55-60`; `stage/DetectionEvaluation.java:57-70`; `stage/LimitsEvaluation.java:34`, `:62-72`, `:99-101`; `VerificationStages.java:255-266` | a hold-only harness; `reaches == false`; non-monotone offered sizes; a stage selected alone | hold-only can never pass honestly; `reaches == false` is reported as "not measured" and `added_for_commands_only` is emitted for `reaches == true`; two notions of the largest passing size; a stage without its prerequisite in the run is always `not_run` | minor (leaf) |
| L3-7 | `CandidateAssembler.java:122`, `:130`, `:193`, `UsageTurns.java:135`, `ProfileStages.java:484`; `ProfileValidator.java:956`; `Accumulation.java:59-77`; `SessionLog.java:64-66`; `IsolationEvaluation.java:64-65`, `:133-135` | — | a public `@Nullable` return and four private ones (CLAUDE.md); the Javadoc cites ADR 019 for `accumulation` (the ADR is 020); an explicit JSON null throws `IllegalArgumentException` against the Javadoc; 8 MiB of newlines allocates millions of strings; `expectedInstructionFileRuns == 0` disables the three-run fallback guard | minor (leaf) |

**Layer 3 not shown by reading:** the lane's mutation evidence (job log `52d2f2181258457d8e572f3f3ccb67e0`, commit `e8a59fce`), the job ids of the green builds and the Sonar `0`. **Layer 3 verdict:** findings — 4 major, 3 groups of minor.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | absence is `Optional`, never a `@Nullable` return | deviates | `CandidateAssembler.java:122`, `:130`, `:193`; `UsageTurns.java:135`; `ProfileStages.java:484` |
| CLAUDE.md Code Standards | pre-1.0: no compatibility shims | deviates (known) | `ProfileValidator.java:951-982` keeps the required `accumulation` optional so five shipped `pm-api` documents stay readable (ADR 020, the operator's answer 2) |
| spec `01-profile-schema.adoc:301` | the running total over the highest value | deviates | L3-1 |
| CLAUDE.md Code Standards | package-info `@NullMarked`; `@Builder` and `@UtilityClass`; no generic catch; no AAA comments; no Mockito | conforms | `stage/package-info.java:28`; the leaf's grep of the diff |
| CLAUDE.md Code Standards | generators for test data; assertion messages of 20 to 60 characters | not shown by reading | the scanner of the build was not run |

## Metrics and Anomalies

- Tokens: unknown. Duration: not reported. Model `deepseek-v4.1-flash/high`.
- Anomalies: `deliverables_done=4` counts D1 as met while its "code of its stage" is not; the self-review ended `budget-exhausted` after four rounds (the fourth at the operator's request); two inline `python3` bulk edits and one `perl -pi` (the lane's own rule check). `guard: none on this harness`.

## Routing and Merge Behavior

- Review: coderabbit (required) reviewed `feba5ef0` and `33807ff4`; 18 body findings (17 fixed in `22396d81`, `127bac12`, `33807ff4`, one answered with a reason: the `pm-runtime` fixture duplicates `pm-core`'s because a Maven test resource is per module). sourcery (optional) refused twice for size. `review-gate` re-read: 0 unresolved threads, 18 body findings (matches); `handled` **not re-verified**.
- CI/merge: merged through the queue, merge commit as the lane reports. Sonar: the lane reports 0 at the merge head (32 + 2 issues fixed on the way); **not re-measured** here.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `#680`; `landing` `landings/PLAN-V2-147.md`; `plan_marshall_plan_id` `rb-v2-147-profile-verification-stage-model`
- [x] leftovers (L1-1 to L1-3, L2-1 to L2-6, L3-1 to L3-7) staged as PLAN-V2-235 (WS-04, 5 deliverables, two ask-at-refine questions, recommended before PLAN-V2-148)
- [x] owed outside: the five shipped `pm-api` profiles need `headless.usage.accumulation` (`pm-mcp-clients`)
