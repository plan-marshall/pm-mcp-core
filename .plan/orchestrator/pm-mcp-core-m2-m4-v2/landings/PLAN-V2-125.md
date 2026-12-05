# Landing Analysis: PLAN-V2-125 — Test conformance of pm-core and pm-workflow (PARTIAL: pull request 1 of 4, Deliverables 1 and 2 of 6; 3, 4, 5 and 6 not started)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #762 (merge commit `f2753c00d`, 2026-12-05T19:08:49Z)

> Landing record for one plan that shipped PARTIALLY. The spec's Standing Constraints cut it into four pull requests (D1 and D2; D3; D4; D5 and D6) because CodeRabbit refuses a PR over 100 files; the lane delivered the first and stopped, although the operator had selected "Attempt all six deliverables this run" at its question. Written by the `analyze` verb (inbox scan, the sixty-fourth run, twenty-fourth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-125-test-conformance-core-and-workflow-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. The unfinished work is restaged as PLAN-V2-268 (D3 to D6).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the tests that lost what they pin get it back | shipped-as-specified in the code; **the Done-when's "exactly the restored test" evidence is not met** (the lane says so itself) | (a) `QuestionLogAnswerRevisionTest.java:67` `var future = 3;` with a boundary comment, `QualificationSettingsStoreTest.java:145` `current.revision() - 1`; (b) `AstNodeModelTest` `descendingTexts` (`:67-73`) feeds `entryBindingsAreCopied`, `entryBoundStates` (`:309-319`) and `statesKeepOrder`; `bindingsKeepOrder` unchanged (already `z, a, m`); (c) `WaiverDeclineTest.java:86-87` and `IntentFixtures.valid()` (`:52-66`) draw `CoreGenerators.punctuatedTexts`, and the new `assertEquals(rationale, …)` (`:114`) reads back through `WorkflowStatusCodec`; `AnswersTest` unchanged, no reader (the PR body states the reason); (d) `IntentFixtures.java:43-45` comment, `FindingTest.java:214-216` `integers(spanStart, 10)`, `LessonResolverTest` messages carry the shape |
| D2 — the value-equality contracts prove value equality | shipped-as-specified for four of the five classes; `LoadedProfileContractTest` **partial** | `RoleSetsContractTest`, `ProfileSetsContractTest`, `JsonNodeContractTest` (`:41-55`) build two instances in separate arrays or trees and assert equal, same hash, and two inequalities; `ScopeTransactionContractTest.shouldDistinguishOneComponent` (`:102-111`) over path, mode, content and absence flag; the `PendingTarget` Javadoc (`ScopeTransaction.java:126-128`) names the reason; `LoadedProfileContractTest.java:43-67` varies bytes and document only |
| D3 — one generator for the repeated expression, no draw before the seed | **not started** | the lane's message; `CoreGenerators` gained only `punctuatedTexts` (`:63`), the D1(c) generator |
| D4 — the statements, the literals, the `core/build` classification | **not started** | the lane's message |
| D5 — the parity tests PLAN-V2-123 does not touch | **not started** | the lane's message |
| D6 — the limits reader | **not started** | the lane's message |

The diff is 17 files, +333 -27. Every file is explained: `PunctuatedTextGenerator`, its test and the `CoreGenerators` factory by D1(c) (the spec points to a generator of D3, which a later pull request was to add); `LessonResolverTest` and `FindingTest` by D1(d); `core-store.adoc` is a sentence the spec asked for in its Parameters (R06). The only production change is Javadoc.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the merged diff through git objects at `f2753c00d` against the spec's Objective, Deliverables and Standing Constraints (staged in the scratchpad; the leaf opened no `.plan/` path). The orchestrator re-read every `checked` point below at its line at the merge commit (the files named in the tables; two of the leaf's lines were off by a few and are given here as re-read). No build, no test run, no write.

- **Dispatch:** one read-only leaf per landing — reason: reading 17 merged files against six deliverables is the depth the Dispatch Decision Rule names, and its reading must not share context with the analysis of 149 or 267 when they land.
- **Verdict:** layer 1 findings (two minors); layer 2 findings (one false statement in the PR body, one partial contract test, one weakly stated reason); layer 3 findings (one test that cannot fail, minors). No blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (minor) | D1(c) takes its generator "from Deliverable 3", and the Standing Constraints put D3 in a later pull request; the first PR had to create one itself, and D3 now adds its word generator beside an existing `punctuatedTexts` | checked | confirms | spec D1(c) and Standing Constraints; `CoreGenerators.java:63` |
| L1-2 (minor) | D2's Done-when says a scratch `equals` comparing "the content array by reference" must fail "the new tests"; for `PendingTarget` that mutant is caught by the old `shouldCompareContentByValue`, not by a new case | checked | confirms | `ScopeTransactionContractTest.java:53` |
| L1-3 (info) | the cited line numbers had drifted by about 40 (`AstNodeModelTest` 208/250/425/439 → 262/308/486/501); the premises are real and the spec says to re-read at the head | checked | confirms | spec; `AstNodeModelTest.java:262,308,486,501` |
| L1-4 (info) | the boundary premises are real: `integers(3, 100)` against current revision 2 passed a `current + 1` guard with probability 97/98; the one-behind write was hit with probability `1/revision` | checked | confirms | `QuestionLogAnswerRevisionTest.java:67`; `QualificationSettingsStoreTest.java:64,145` |

**Layer 1 verdict:** findings — 2 minors, 2 info.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a) | `QuestionLogAnswerRevisionTest.java:67`; `QualificationSettingsStoreTest.java:145` (the stale value is `>= 0` for any revision `>= 1`, and a document that exists refuses 0) | `otherRevisions`; the stale-revision test | none | checked |
| D1(b) | `AstNodeModelTest.java:67-73` (a `TreeSet` in reverse order of texts that end in a unique counter, so strictly descending and distinct) | the three order assertions fail for a copy that sorts ascending; a descending sort would pass (nobody proposes one) | none | checked |
| D1(c) | `WaiverDeclineTest.java:86-87,114`; `IntentFixtures.java:52-66`; `IntentRecordTest.java:74` compares the record read back through `IntentCodec` | both are real round trips; **no codec-drop run captured** (the lane says so) | none | checked |
| D1(d) | `IntentFixtures.java:43-45`; `FindingTest.java:214-216`; `LessonResolverTest.java:554,556` | none can fail by design (restorations); `integers(spanStart, 10)` is inclusive, so `spanStart = 10` is a valid draw | the `AT` comment states that the value is arbitrary, not **why it changed** from 2026-10-27, which D1(d) asked | checked |
| D2 (four classes) | see the table above | an identity `equals` fails the equal case in each; `JsonNodeContractTest` varies a one-member string object only | the lane's evidence runs (below) | checked |
| D2 `ScopeTransaction` | `ScopeTransactionContractTest.java:72-111` | one parameterised case per component; an `equals` ignoring one fails exactly its case | **the PR body names the test `shouldDistinguishEveryComponent`, which exists nowhere; the real name is `shouldDistinguishOneComponent`** (the lane's message has it right) | checked |
| D2 `LoadedProfile` | `LoadedProfileContractTest.java:43-67` | varies the bytes and the document; an `equals` ignoring `kind`, `state`, `harnessId` or `verificationRecord` passes | the Done-when's "one that ignores one component fails" is not met for this class | checked |

Claims of the lane's report against the diff: the three D2 mutation claims (identity `equals`, ignored `mode`, content by reference) are **not shown by reading**; the lane's own admissions (boundary and map-sort mutants fail a sibling test too, no codec-drop run, `order: none` for D1(d)) are borne out by the PR body table and are not contradicted. One leaf statement is refuted by the orchestrator: the leaf says the PR gives no reason for leaving `AnswersTest` unchanged; the PR body states it (no persisted or parsed reader, the spec's own carve-out), and `Answers.rows()` maps `AnswerFact::cells` with no codec.

**Layer 2 verdict:** findings — 1 false statement (the PR-body test name), 1 partial contract test (`LoadedProfile`), 1 unstated reason (`AT`).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `PunctuatedTextGeneratorTest.java:48` | `assertInstanceOf(String.class, new PunctuatedTextGenerator(5, 40).next())` | cannot fail: `next()` returns `String`. The only refusal case (`:62`, bounds 1 and 5) leaves the edge `max = 9` (accepted) against `max = 8` (refused) and the arms `minLength < 1` and `maxLength < minLength` untested; an off-by-one in `upper` shows with probability about 1/41 per run on the one `(20, 60)` draw | minor — routed into PLAN-V2-268 D3, because R22 sends a test that cannot fail out of this record |

No flaky or invalid draw: `descendingTexts` and the stale-revision pin are deterministic; the `ScopeTransactionContractTest` cases take their target from `getUnderTest()` and change it by a function, so no draw can make two targets equal; `PunctuatedTextGenerator.next()` always appends the eight-character punctuation (space, quote, `q`, quote, space, backslash, space, `ü`), so every draw carries the four characters, and the constructor refuses `max < 9` (`PunctuatedTextGenerator.java`, the constructor).

**Layer 3 not shown by reading:** the scratch-mutation results the PR body reports (six runs), the suite counts per class (9408 tests at `dbe4b39f`), and the green verify; reading shows only that each restored test would fail the mutants named.

**Layer 3 verdict:** findings — 1 minor.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters that say what is checked | conforms | the new messages read at 24 to 49 characters (e.g. `JsonNodeContractTest.java:49-55`); the concatenated ones have in-range literal parts |
| CLAUDE.md § Code Standards | a literal stays only where it is the contract and the test says so | **deviates (minor)** | `IntentFixtures.java:43-45` keeps a fixed instant whose comment says no contract depends on it (generating it was the alternative); the `"x"`, `"y"` and `0x01` flips carry contract comments |
| CLAUDE.md § Code Standards | JUnit 5, `@DisplayName`, no AAA comments, no Mockito/Hamcrest | conforms | the new tests carry `@DisplayName`; `shouldDistinguishOneComponent` is a four-variant `@ParameterizedTest` |
| CLAUDE.md § Generator Artifacts | a new generator lives in the module's artifact with its own test | conforms (test weak, L3-1) | `PunctuatedTextGenerator` under `testing/generators`, registered at `CoreGenerators.java:63`, used by pm-workflow in `WaiverDeclineTest.java:86` |
| CLAUDE.md § Code Standards | no `Random`, no unseeded static draw, no `Optional` parameter | conforms | all new draws sit inside test methods |
| CLAUDE.md § Code Standards | no production behaviour change | conforms | the only production edit is Javadoc on `ScopeTransaction.PendingTarget` |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 `IntentFixtures.AT` keeps a literal the comment calls non-contract and does not state why the value changed (D1(d) asked for the reason) | minor | `IntentFixtures.java:43-45` |
| M-2 `JsonNodeContractTest` exercises a one-member string object; the array, integer, decimal and bool arms of `JsonNode.equals` have no value case | minor | `JsonNodeContractTest.java:41-55` |
| M-3 `CoreGenerators.punctuatedTexts` says `@param minLength the shortest text the generator yields`, but the text is at least nine characters long for any `minLength < 9`; the class says so, the factory does not | minor | `CoreGenerators.java:58-63` |
| M-4 the `PendingTarget` Javadoc names a plan id (`PLAN-V2-86`), which ages, and the visibility decision has no ADR; the `core-store.adoc` sentence sits in the section "The Delete Mode of the Transaction Journal" although `PendingTarget` concerns every mode | info | `ScopeTransaction.java:126-128`; `core-store.adoc:369-371` |
| M-5 the `testing/generators` package Javadoc says "one `TypedGenerator` per domain type" and now also holds a text generator that takes parameters | info | `package-info.java:11-13` |
| M-6 `entryBoundStates` changed its value pattern from repair, review, repair to repair, repair, review so that the descending keys give a distinguishable result; it still proves dedup and order; `bindingsKeepOrder` was left unchanged and the diff does not record why | info | `AstNodeModelTest.java:309-319` |

## Metrics and Anomalies

- Tokens: unknown (the harness measured none).
- Duration: not reported.
- Anomalies: (1) **the message says `merge_state=open` and `steps … merge:open`, written at 19:17:53Z, nine minutes after the merge at 19:08:49Z** — an inaccurate fact (the PR was merged; `ci pr view` reads `merged`, merge sha equal); (2) **the operator's answer at the lane's own question was "Attempt all six deliverables this run"; the lane delivered two of six and reports D3 to D6 as "not attempted"** — the operator's word was not carried out and the message gives no reason beyond the four-PR cut it had asked about; (3) one routed `verify` on the merge head hit the build daemon's 333 s bound and the lane ran the split-form `module-tests` instead (green, 9411 tests); (4) the lane broke the shell rule once (a pipe and a redirect in a throwaway `maven help:evaluate`).

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `dbe4b39f` and produced no actionable comment; a later head hit its review limit ("Review limit reached", 18:08 to 19:00) and raised no obligation; Sourcery (optional) reviewed twice with seven inline threads, all resolved. The three numbers re-read at 2026-12-05T19:41Z through `runbook_lane review-gate --pr-number 762`: `unresolved_review_threads` 0, `review_body_findings_total` 0, `review_body_findings_handled` 0 — equal to the landing's. The latest record of the PR's comment listing (`updated_at` 19:00:38Z) is older than the merge, so no post-merge record explains or contradicts a number. `review_body_findings_handled` re-read from the progress file: no `finding:` line, so 0 of 0 holds. `merge_allowed: true`, `reason: all_handled`.
- CI/merge: merged through the merge queue as `f2753c00d`; later heads `0215c6292`, `707385c2b`, `e32dc71e5` (a merge of `main`).
- Sonar: the landing says `sonar_open_new_issues=0`; the re-read of `sonar_rest search --pr 762` returns 0 issues. Equal.
- Surface collisions: none reported; the delta was not measured (`surface_delta` `unmeasured`: no declared or realized paths were supplied).

## Reconciliation Actions

- [x] row `status` → `shipped` (partial) — `orchestrator queue --transition PLAN-V2-125 --status shipped`
- [x] row `pr` stamped `762`
- [x] row `landing` stamped `landings/PLAN-V2-125.md`
- [x] row `plan_marshall_plan_id` stamped `v2-125-test-conformance-core-and-workflow` (from the sender `rb-v2-125-test-conformance-core-and-workflow`)
- [x] epic.md: a Decision for this pass; the queue annotations name PLAN-V2-268
- [x] resume anchor updated; `queue-view.md` regenerated and committed

## Follow-Ups

Plan profile `default` (no pointer on the epic): a layer-3 defect is reported at once and becomes a plan on the operator's word only; minors stay in this record.

- **PLAN-V2-268 (staged, WS-11, runbook, four deliverables D3 to D6):** the remainder, a copy of the 125 spec with D1 and D2 marked landed, so the carried items, the claim labels and the re-ground records stay with the work. It also carries L3-1 (the repaired generator test, in D3) and the `LoadedProfile` gap (four inequality cases, in the D4 depth pass), the two findings R22 does not leave in a landing record. Why one more plan and not an append to an open one: no open staged plan carries the same surface (the 125 surface is the remainder's), and the remainder is a size a lane can finish in three pull requests.
- The incomplete landing message (`total_tokens`, `plugin_version` unknown) joins the standing recurrence entry; no new line.
