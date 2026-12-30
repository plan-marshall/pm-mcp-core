# Landing Analysis: PLAN-CL-119 — the self-review step and the quality report

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1341 (`a7a6be85a`), #1369 (`e1cf2564b`), both merged on 2026-12-30

> Landing record for PLAN-CL-119, a `land-spec` run in two pull requests (message `-001` of `rb-cl-119-the-self-review-step-and-the-quality-report`). The message is a lead; what the orchestrator re-read is said below. Read at `e1cf2564b`.

## Corroborated against ground truth

- 95 and 59 files; +16234/−298 and +9534/−190. The check runs of both merge commits on `main` (Maven build with deploy, integration tests, Scorecard, SonarCloud) are green. plan-marshall-documentation #315 (`8bd7780`) is merged.
- `total_tokens` is unknown (not a defect). Test totals, coverage, the Sonar counts, the reviews and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 5 of 5. All five are built, each clause of the "Done when" has production code and a test. Nothing calls the two packages yet: the callers are registered in `owed-outside.adoc` for plan-marshall-mcp. So every finding below is latent.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the contract of a surfacer, the documents | met | `Surfacer`, `SurfacerReach`, `selfreview.asciidoc`; `SurfacerReachTest`, `CountProseDetectorTest`, `ClosedSetProseDetectorTest` |
| D2 the Java surfacer | met, with a hole (finding 4) | `selfreview.java`, `JavaTokens`; `RemovedGuardDetectorTest`, `JavaSurfacerTest` |
| D3 the round and its closing | met, with three holes (findings 1 to 3) | `SelfReviewRound`, `RoundClosing`, `RoundScope`, `SelfReviewRoundLog`; `SelfReviewRoundTest`, `RoundScopeTest` |
| D4 the report, its record and the quality chain | met | `QualityReportRecord` with codec and store, `QualityReportEngine`, `QualityChain`; `QualityReportCodecTest`, `QualityChainTest` |
| D5 reviews, usage, aspects, corpus | met, with two holes (findings 6 and 7) | `ReviewParticipationLog`, `ReviewRetrospective`, `UsageSection`, `CorpusFold`; their tests |

The two decisions the run took without asking are sound: coverage over all steps that file findings with `admitted` beside it, and a yield apart for each version of a producer.

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)

## Follow-Ups

- Findings 1 to 5, minors 1 to 3 and false statements 1, 2 and 4: **PLAN-CL-124 D5**.
- Findings 6 to 8, minor 4 and false statements 3 and 5: **PLAN-CL-124 D6**.
- Other minors: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** three read-only sub-agents: the two surfacers, the round, the quality report. The orchestrator re-read the lines of findings 1 to 8 and of the false statements; the minors are the sub-agents' reading.
- **Verdict:** layer 1: five false statements and one contradiction between two specification parts. Layer 2: no missing code. Layer 3: no blocker, eight majors, all latent until the assembly calls the packages.
- **Not read:** `ScopeTransaction` and its crash windows, most test bodies of `RemovedGuardDetectorTest`, the AsciiDoc rules against Asciidoctor, how many false `stale_count` candidates real documents give. No build and no test was run.

## Findings

1. **A round closes without knowing which verdicts it should have.** `RoundClosing.verdict()` judges the map it is handed (`RoundClosing.java:75-84`); it knows neither the expected tasks nor `code_readings`. Without the verdict of `review-requirement` a full round is `clean` and closes the step, and a test holds that (`SelfReviewRoundTest.java:139`, `:1034`). The map is keyed by the role, so with two code readings the second overwrites the first. Phase Workflows 04 asks for both roles and both readings.
2. **A blocking finding is passed over when no detector covered the change.** `SelfReviewRound.java:406-407` asks for the verdict only at coverage `reviewed`. A change of Python or JSON files alone in which a review task files a blocking finding is stored `not_covered`, and State Catalogue 04 sends that outcome on as done.
3. **The delta round misses a reference with a slash in front.** `ReferenceClosure.names` (`:123-129`) compares `"/" + name`; from `link:{spec}/store-schemas/03-x.adoc` or `getResource("/de/…")` the name begins with a slash already and never matches. The closing full round has no reference closure.
4. **An equal guard in a new member of the same name hides a removed one.** `GuardMatching.becameMember` (`:255-257`) asks for the name and the guard alone: `Foo.parse` deleted and an unrelated new `Bar.parse` with the same check give no candidate, and two test classes with one method name neither. ADR `workflow-selfreview/002` says that a move counts only where a call connects the two places.
5. **The search for a renamed test multiplies out.** `GuardMatching.java:238` asks every added guard without an early stop, and for a test method each pair compares the body and scans every member of the base; the round repeats it for every replayed version. The time is not shown by reading.
6. **A plan without a participation log reads as one no reviewer came to.** `ReviewParticipationLog.read()` answers no entries and `complete()` for an absent file, and a test holds it (`ReviewParticipationLogTest.java:184`). Phase Workflows 05 says `unassessable` for an absent file.
7. **A stale review makes the review deficit `clean`.** `ReviewRetrospective.java:68` counts `participated_stale` as reviewed for the deficit and the coverage. Store Schemas 03 says never clean, and Hypermedia Format 03 puts the state beside `absent` and `silent`.
8. **Six inputs cannot say that they were not read:** `codeReadings`, `Usage.reEntered`, `detectedDomains`, `Footprint.deliverables`, `Landing.landed` and the roster of `QualityInputs`. ADR `workflow-report/003` says such an input is a `StoreReading` with a reason. An unread one gives the reason `one_reading`, a phase `closed`, or an aspect that is not in the report.

## False statements

1. ADR `workflow-selfreview/002:73` (finding 4). ADR `workflow-selfreview/001:26` and `workflow-selfreview.adoc:24`: `seed` answers every place of the class; two detectors answer what `detect` does.
2. `Surfacer.java:55`: the symbols whose declaration differs. The Java surfacer answers a changed body too, as Domain Extensions 05 needs.
3. ADR `core-store/179:42`: the quality report reads the rounds. Nothing in `workflow.report` does.
4. Domain Extensions 05:70 lets only a blocking finding win over a task without a verdict; State Catalogue 04:109 lets every finding.
5. Phase Workflows 05: the engine runs over composition events and question records (:175), carries `records_scanned` and renders `none reachable` (:181), renders `not_derivable` for an empty ratio (:215); the code has none of these. The schema of the report (:547) knows one of the two reasons of a missing review section.

## Minors

1. A reason of an unsubmitted task outside the form of the record throws in `close()`, and no round is stored; the Javadoc names no form.
2. A changed file whose versions are missing brings no passage and no word, though ADR 003 says it brings its passages.
3. `null == name && strict` is read as a null check, its mirror image is not; a collection's `isEmpty` is called weaker than an `isBlank` of another subject.
4. A step whose only firing ended `waived` counts as one that ran; `QualityReportStore.read` takes the report of another plan.
5. The audit of a bypassed merge does not look at what a waiver covered.
6. One plan without a pull request marks the review instruments of a whole corpus `unmeasured`.
7. A consumer outside any symbol, such as an import, makes `tested` `not_derived`, so `none` is rare.
8. The count of the observations outside the surface and `not_scanned` reach no summary and no landing fact yet; `LandingEnvelopeCodec` takes any object as `review`.
9. An open string that ends in a backslash swallows the next line; the detectors are not tested with text that does not parse; no test runs several rounds with the log.
10. The specification does not say when a round of a pull request ends; a review asked for again within one round replaces the record of the earlier one (the run's own residue).
11. The valid report of the engine is shown by the strict codec and a parity test, not by a schema validator (said openly).

## Claims of the message found wrong

- None of weight. The unstable tests it names are carried: `JGitOperationsLeftoverTest` by PLAN-CL-127 D4, `BuildLogBoundsTest` by PLAN-CL-126.
