# Landing Analysis: PLAN-V2-283 — watch cuts, 265 closeout, landing pin, parser vocabulary and question-log scope (shipped: D12, D13, D15 and D16 met, D14 partly; one major in the landing pin; no blocker)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #812 (merge commit `22de2da5`, squash, 2026-12-09)

> Landing record, written by the `analyze` verb on 2026-12-09 (thirty-seventh pass) from the lane's landing message
> `rb-v2-283-watch-cuts-265-closeout-landing-pin-parser-vocabulary-and-question-log-scope-001` (`merge_state=merged`,
> `deliverables_done=5` of `5`; a lead, not a fact; `total_tokens` and `plugin_version` unknown), the merged change
> `22de2da5` and one read-only three-layer leaf (`execution-context-level-3`). PR #812 was read as merged with that
> merge commit through the CI abstraction. The orchestrator re-read, at `origin/main`:
> `PlanInstanceComposer.java:525-548` (`mergedLandingVariant` skips the shipped variant `landing.pull-request` through
> `definition.id().equals(shipped)`, with the Javadoc reason "its step states are the phase's own, so an unmerged phase
> would look like a merge of it"), `LandingStepComposition.java:140-200` (`mergedStates` and `prunedElement` throw "declared
> twice" when the phase already declares a step state a supplied variant declares; `stepStates` is a new public method
> whose Javadoc has `@param` and `@return` and no main description), `PlanFacts.java:535` (`LANDING` ships
> `landing.pull-request` as its default) and `StageRunner.java:192-196` (a bare `// cui-rewrite:disable
> InvalidExceptionUsageRecipe` comment after `return observation;`, before `catch (RuntimeException e)`). The mutation
> runs and their log ids, the 14,549-test count and the review numbers of the message were not re-read; no build, test or
> mutation was repeated. The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`. The sender is a runbook
> lane (`rb-v2-283-…`) although the row's `lane` is `plan-marshall`.

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 12 | met | `doc/implementation-watch/model-work.adoc:586-592`: the matched control (`WorkerVectorCheckTest` template shapes, `ShippedProfilesTest`) is restored and the pointer names only what ADR `runtime-launch/014` and § Launch Contract hold; (b) nothing was restored, as the narrative says; the Done-when "below the limit the header names" is vacuous because the header now names none (the watch is 90,924 bytes) |
| 13 | met | `CheckoutScriptsTest` (four tests, each sensitive to a different branch of `requireRegularFile`/`digest`), `SetupRunDerivationTest:111-126` (two cases, each fails when its branch is reverted), `03-q-gate-and-execute.adoc`, `04-ast-node-model.adoc`, `workflow-scenario.adoc` and ADR `workflow-verify/047` (no amendment stamp, unlike ADR `workflow-plan/021` for the same plan) |
| 14 | **partly** | the pin finds a variant merged without a call only for a NON-shipped variant (`landing.main`, `landing.files`, project-owned); the shipped default is skipped — see L3-1; `landingImmunePinsAVariantMergedWithoutACall` fails at the old head and the called-variant control is unchanged |
| 15 | met | `WorkflowParser.java:147-154` derives the set from `QuestionRecord.QuestionClass.wireName()`; `init` is still refused; the test builds its expectation from the same enum, so it fails against a hard-coded set with an extra member but not against a second spelling with exactly the enum's members |
| 16 | met, (a) dropped as settled | (a) the entry-first order is the standing not-reopened decision (ADR `core-store/092`) and the refusal sits at `JournalScope.plan/epic` and `LockKey.plan/epic` (`#804`); no creation site exists here (the assembly's E31); (b) `JobLog` states the three comparisons once in `readWhole(long)`, but the sentence that the second `size()` is asked before the completeness of the content is now stated nowhere in Javadoc |

`StageRunner.java` is touched with no deliverable behind it (the squash dropped the isolation of the gate-rewrite
commit; the line is a bare `cui-rewrite:disable` comment, and the catch itself is already carried by PLAN-V2-279
Deliverable 5(f)).

## Three-Layer Analysis

Read by one read-only leaf per landing; the orchestrator re-read the points named in the header, and every other
`checked` point stands as the leaf's own reading (an unverified lead where not re-read). The leaf read the diff
`2a79f3b1..22de2da5`, wrote nothing and ran no build.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (minors); layer 2 findings (one major, minors); layer 3 findings (one major, minors, one not shown by reading).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (minor) | D12's Done-when "the file is below the limit the header names" is vacuous once 12(c) lets the header name none; the header now writes the operator's "100,000-byte ceiling of 2026-12-04" into the repository while saying it is not a repository text | checked | refutes | `model-work.adoc:14` |
| L1-2 (minor) | D16(a) asks for a test that fails when the entry-first order is restored while the spec's own Standing Constraints say the order is not reopened (ADR `core-store/092`); the two cannot both be done; the lane dropped (a) as settled | checked | confirms | `QuestionLogRecordReader.java:175-196`, `JournalScopeTest.entryFormRefused`, `LockKeyTest.entryFormIsReservedForAnEntry` |

**Layer 1 verdict:** findings — 2 minor (spec defects; the spec is archived with this landing)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 12 | `model-work.adoc` | none (documentation) | none | checked |
| 13 | `CheckoutScripts.java:133,189` | the four `CheckoutScriptsTest` cases, `SetupRunDerivationTest:111-126` | none | checked |
| 14 | `PlanInstanceComposer.java:497-548`, `LandingStepComposition.java:190-197` | `PlanInstanceComposerTest:1943-1961` (fails at the old head) and `:1965` | the shipped-variant exclusion is pinned on a fixture shape (`PlanFixtures.unmergedLandingVersion`, `:727-741`) that declares the shipped variant's own `finalize.push-barrier`, which the merge would refuse as "declared twice" — a shape the merge cannot produce | checked |
| 15 | `WorkflowParser.java:147-154` | `WorkflowParserTest:905-912` | none | checked |
| 16 | `JobLog.java:221-228` | existing | none | checked |

Files no deliverable explains: `StageRunner.java:195` (above). The one-argument `previousLandingVariant(PlanInstance)`
overload (`PlanInstanceComposer.java:497-499`) has no production caller and reads no merged variant, so it answers
differently from the pin production uses; CLAUDE.md says pre-1.0 has no shims. The narrative's failing-run ids cannot be
shown by reading.

**Layer 2 verdict:** findings — 1 major (D14 as above), 3 minor

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `PlanInstanceComposer.java:530-545` (re-read), `LandingStepComposition.java:147-149,178-181` (re-read), `PlanFacts.java:535` (re-read) | A plan merged with the SHIPPED default variant (`landing.pull-request`), then a changed project or machine variant at any of the seven immune events | `mergedLandingVariant` returns `Optional.empty()` for the shipped variant, so the pin falls back to the facts' variant and the landing axis can rebind: ADR 021's immunity stays inert for the default case once the merge is wired. The skip's stated premise ("an unmerged phase would look like a merge of it") contradicts the merge's own refusals, which throw when the phase already declares a step state of any supplied variant, so a phase holds the variant's `finalize.*` steps only if it was merged — **unless** the shipped variant is never supplied as a sub-unit and the assembly's real `phase-6-finalize` declares those states itself, which is not readable in this repository | major (leaf 55-60%; the orchestrator re-read the code and the refusals, not the premise about the assembly) |
| L3-2 | `CheckoutScripts.java:53-57` | the class Javadoc writes `NoSuchFileException` with markdown backticks in a `/** */` | renders literally; the rest of the file uses `{@code}` | minor |
| L3-3 | `JobLog.java:221-228,264-270` | the removed channel-level text stated the ordering of the second `size()` | the ordering contract is now stated nowhere in Javadoc; the code still behaves that way | minor |
| L3-4 | `LandingStepComposition.java:190-197` (re-read) | a public method whose Javadoc has no main description | CLAUDE.md "every public type documented" | minor |
| L3-5 | `CheckoutScriptsTest.java:175-188` | if the first refusal were removed the FIFO open blocks in a native call `assertTimeoutPreemptively` cannot interrupt | the test fails by timeout but leaves the thread blocked until the JVM exits | not shown by reading (a run) |
| L3-6 | `StageRunner.java:195` (re-read) | `catch (RuntimeException e)` under a bare `cui-rewrite:disable` comment | CLAUDE.md: a last-resort handler carries `@SuppressWarnings` with its reason; the catch is PLAN-V2-279 Deliverable 5(f)'s | minor (carried) |

**Layer 3 not shown by reading:** L3-5. **Layer 3 verdict:** findings — 1 major, 4 minor, 1 not shown by reading; no blocker.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md | Assertion messages 20-60 characters, no Mockito (EasyMock for `SecureDirectoryStream` and friends), `Optional` returns, no POM change, 18 files, documentation in the plan's PR | conforms |
| CLAUDE.md | Test data from `cui-test-generator`; a literal stays only where it is the contract | deviates (minor): `run.sh`, `scripts/fifo.sh`, `/dev/null` and the `PlanFixtures` texts are fixture paths and unit texts not marked as such |
| CLAUDE.md | Every public type documented; a last-resort catch carries `@SuppressWarnings` with its reason | deviates (minor): L3-2, L3-4 and L3-6 |
| spec R10 | Tests first for every behaviour pin, failing run reported | not shown by reading (run ids not re-read) |

## Metrics and Anomalies

Sonar 0 open new-code issues and zero review findings by the message (not re-read). #812 rebased over #813 (`2a79f3b1`),
which rewrote the `PM-WATCH-DISP-85` Guard and fixed the residual, so deliverable 12 shrank to the matched control and the
provenance; the merge conflict was resolved accordingly. The lane ran through the runbook lane although the row says
`plan-marshall`.

## Routing and Reconciliation

- Row `PLAN-V2-283`: `running` to `shipped`; `pr` #812; `landing` `landings/PLAN-V2-283.md`; `plan_marshall_plan_id` `v2-283-watch-cuts-265-closeout-landing-pin-parser-vocabulary-and-question-log-scope` (the sender's lane name).
- **L3-1 is a layer-3 major, reported to the operator in the same turn it is recorded and not fixed inline.** It is entered as an Open Defect in `epic.md`; it becomes a staged fix-plan only on the operator's word.
- The minors and infos stay in this record. L3-6 is already PLAN-V2-279 Deliverable 5(f)'s.
- Collision: none predicted, none observed; the #813 rebase is recorded above.
