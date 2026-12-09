# Landing Analysis: PLAN-V2-279 — closeouts of 261, 260 and 203, and the heartbeat episode (shipped: D1, D2 and D4 met, D3 partly, D5 deferred by the operator; no layer-3 major, no blocker)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #811 (merge commit `061a12a6`, squash through the merge queue, 2026-12-09)

> Landing record, written by the `analyze` verb on 2026-12-09 (thirty-seventh pass) from the lane's landing message
> `rb-v2-279-closeouts-of-203-260-261-and-the-heartbeat-episode-001` (`merge_state=merged`, `deliverables_done=4` of `5`;
> a lead, not a fact; `total_tokens` and `plugin_version` unknown), the merged change `061a12a6` (48 files, +520 −276)
> and one read-only three-layer leaf (`execution-context-level-3`). PR #811 was read as merged with that merge commit
> through `git log origin/main`. The orchestrator re-read, at `061a12a6`: `ChangeSize.java:44-50` (the record components
> lost their indentation: `@Nullable String head,` and its three siblings now start in column 0; the diff against `66f3c5bf`
> shows only these four lines), `StageRunner.java:188-200` (two `//` comment lines and the bare
> `// cui-rewrite:disable InvalidExceptionUsageRecipe` comment sit after `return observation;`, before
> `catch (RuntimeException e)`; no `@SuppressWarnings`), `Heartbeat.java:86,126,167-171` (`touch()` raises `episodes`,
> `stamps()` is its own counter), `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:64` ("an episode
> ends with its next stamp") and `doc/implementation-watch/runtime-lifecycle.adoc:128` ("the next stamp ends the episode").
> The mutation runs and their log ids, the 14,562-test count, the CodeRabbit threads and the 99 call sites of the wrapper
> sweep were not re-read; no build, test or mutation was repeated. The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`, build server `down` (every build in process).

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1 | met | the two vacuous-test claims of the 261 landing were refuted by the lane's mutation runs (`SessionLogTest.java:80` and `HarnessListingsTest.enrolmentWithoutCandidateTakesItsIdPlace` discriminate by reading); `ProfileWorkerEligibilityTest` replaces the vacuous shipped-profile test with the non-shipped control `aClaimedProfileWithoutEnvAndNotRunSettingsIsEligible`; the Javadoc and one specification line are corrected |
| 2 | met | the guide, ADR 020 and 021, the age texts, `PM_RUNTIME-156` and its regenerated listing (the template matches `doc/log-messages/pm-runtime.adoc` byte for byte), `PeriodicSweep`'s two containments and the `scheduledRun`, `check()`, watch-loop and two-touch cells |
| 3 | **partly** | `Heartbeat.touch()` raises `episodes` (`Heartbeat.java:167-171`), `stamps()` counts stamps alone, `dumpsAgainAfterATouch` has its no-touch control; missing: the `check()` and `late()` Javadoc the spec names, the two-project sweep sequence (one heartbeat is driven directly), and the specification sentences the change falsifies (L1-2, L2-1) |
| 4 | met | the READMEs, the package-info and `provider-ci.adoc`; the four generator-test cells; the wrapper sweep of 21 helpers (1 `word()` and 20 `name()`, `lower()`, `hostName()`, `directory()`) whose bodies were exactly `lowerCaseWords(3, 12).next()`; the 13 `word()` wrappers that draw another range stay (not counted by the leaf) |
| 5 | not met, deferred | the operator selected "Ship D1–D4, stage D5 separately" on 2026-12-09; nothing of it is in the diff but `StageRunner`'s comment (D5(g), half-advanced, see L3-1) |

## Three-Layer Analysis

Read by one read-only leaf; the orchestrator re-read the points named in the header, and every other `checked` point
stands as the leaf's own reading (an unverified lead where not re-read). The leaf read the diff `66f3c5bf..061a12a6`,
wrote nothing and ran no build.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (one major, minors); layer 2 findings (minors); layer 3 findings (one minor, infos); no layer-3 major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major, spec defect) | the Standing Constraints say "one production change, named (`toBuilder` on `ProjectEnrolment` only); no other production file changes" while D3 (and D1(b), D2(b), D2(e)) change production code; `toBuilder` and "Carried Open Items 2" are leftovers of PLAN-V2-141 with no referent here | checked | confirms the message | spec Standing Constraints against the diff of `Heartbeat`, `RuntimeLogMessages`, `RuntimeSelfWatch` |
| L1-2 (major, spec defect) | the Expected Surface and R10 allow one line of `01-profile-schema.adoc` and no other specification edit, so D3 could not correct the sentences it falsifies | checked | confirms | `01-startup-recovery-drain.adoc:64` (re-read), `implementation-watch/runtime-lifecycle.adoc:128` (re-read) |
| L1-3 (minor) | the per-module test-count diff, the retention table and the ADR 024 baseline are carried from 141 and cannot be met; the landing reports totals (14,504 to 14,562) | checked | confirms | the message |
| L1-4 (minor) | the spec said `SessionLogTest.manyBlankLinesAreSkipped` and `HarnessListingsTest` "pass on the old code"; both discriminate | checked | refutes the spec | `SessionLogTest.java:80`, `HarnessListingsTest.enrolmentWithoutCandidateTakesItsIdPlace` |
| L1-5 (minor) | the Objective says four closeouts, the title omits 275, D5 was appended later; "14 wrappers" against 1 matching | not shown by reading (the 13 remaining wrappers were not read) | neutral | the spec |

**Layer 1 verdict:** findings — 2 major spec defects (the spec is archived with this landing), 3 minor

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `ProfileWorkerEligibility.java:226-228` | the control and the env arm of `ProfileWorkerEligibilityTest`; `SessionLogTest`, `HarnessListingsTest` | none | checked |
| 2 | `RuntimeSelfWatch`, `PeriodicSweep.java:212,243`, `RuntimeLogMessages` | `scheduledRun` and `check()` arms with an escaping unnamed exception, the two-touch cell, the sink and observer cells of `StalledScopeDetectorTest` | none | checked |
| 3 | `Heartbeat.java:86,126,167-171` | `dumpsAgainAfterATouch`, `touchKeepsTheGapAnchor` | `check()`/`late()` Javadoc absent; the two-project sweep sequence is not run | checked (partly met) |
| 4 | the generator tests and the swept helpers | `VersionGeneratorTest`, `ForgeNameGeneratorTest`, `CommitIdGeneratorTest` | the 99 sites and 13 kept wrappers not counted | partly checked |

Files no deliverable explains: `ChangeSize.java:46-49` (production: the record components lost their indentation; re-read, a
gate rewrite), `ChangeSizeTest.java` (imports moved, an indentation change, `throws IOException` became
`throws Exception` near `:335`), `ChangeSizeSchemaParityTest.java` (one import moved). None is in the landing's surface
delta; the memory rule says a gate rewrite outside the plan's scope goes in its own cleanup commit.
**Correction of 2026-12-09 (landing of PLAN-V2-284):** the column-0 record components of `ChangeSize.java:46-49` are not a regression; they are the canonical output of the pre-commit gate (`OrderImports`, `AutoFormat`, `AnnotationNewlineFormat`), which re-applied that shape after PLAN-V2-284 restored the older text. The repair this analysis staged (D3 of PLAN-V2-284) was unmeetable; nothing is left to do for these three files (`landings/PLAN-V2-284.md`).

- **L2-1 (minor, documentation)** after D3, `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:64` still says "an episode ends with its next stamp" and `doc/implementation-watch/runtime-lifecycle.adoc:128` "the next stamp ends the episode"; both are false (re-read). The lead's third sentence, `timeouts/02-runtime-leases-operator-web.adoc:83` ("the age of the last heartbeat"), is ambiguous and still true, so the message overstates it.
- **L2-2 (minor)** ADR 020 attributes the touch decision to "the operator's answer to question 1, reading A", while question 1 (A) elsewhere in the plan is the watchdog containment answer; the labels may be conflated (not shown by reading).

**Layer 2 verdict:** findings — minors only

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `StageRunner.java:192-198` (re-read) | the first generic `catch (RuntimeException e)` of the stage runner | the new text is comments, not the `@SuppressWarnings` with its reason that CLAUDE.md requires; the comment calls itself "the stated suppression", and the landing's "carries the stated suppression" is false; the second catch in `PendingJob.finish()` is untouched; the D5(f) criterion still fails | minor |
| L3-2 | `Heartbeat.touch`, `PeriodicSweep.java:212,243` | a sweep run whose steps each exceed the 60 s threshold | one full-stack WARN dump per slow step, the cost ADR 020 names; a healthy sweep produces no dump storm (a touch resets the age to 0 and `check()` returns empty) | info |
| L3-3 | `Heartbeat.check()`/`reported()` | a touch between `check()` and `reported()` | safe: `reported()` marks the captured episode; `long` counters cannot overflow | info |
| L3-4 | `SvgSanitiser.java:32-39`, `:117-130` | a DOCTYPE in a declared non-ASCII encoding | the new Javadoc depends on JDK StAX behaviour the leaf could not verify by reading; the DTD guard is kept | info |
| L3-5 | `RuntimeSelfWatch(Ticker, Consumer, Duration)` | a tick of 0 | busy loop; package-private test seam authorised by D2(e) | info |

No layer-3 major or blocker was found by reading; nothing is reported to the operator as a defect, and nothing is staged on a layer-3 word.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md | a last-resort catch carries `@SuppressWarnings` with its reason | deviates (minor): L3-1 |
| CLAUDE.md | assertion messages 20-60 characters, no Mockito, generated test data | conforms in the new tests (leaf); `ChangeSizeTest` `throws Exception` is a generic throws in test code (minor) |
| CLAUDE.md | gate rewrites outside the scope in their own cleanup commit (memory) | deviates (minor): the three `ChangeSize` files |
| lane rules | no `git grep`; self-review before the PR | deviates, by the lane's own account: `git grep` four times, self-review dispatched after the PR was opened (not visible in the code) |
| spec R10 | tests first, failing run reported | not shown by reading (run ids not re-read) |

## Metrics and Anomalies

Sonar 0 open new-code issues on the merging head (one `java:S1845` BLOCKER on an earlier head, fixed in `23ea9616`), 0
unresolved review threads; CodeRabbit refused on quota four times and reviewed once, incrementally a second time (by the
message, not re-read). `build / build (25)` failed once on `DecoyPlacementTest.aChangedCanaryFileIsNeverRemoved`, a
seed-dependent canary collision that D5(g) names, evidence that strengthens the deferred plan. The executor ran 0.1.2266
against a registry pin of 0.1.2252; the lane regenerated at the skew question. Build server `down`, every build in
process. The row's `lane` is `runbook`, the sender `rb-v2-279-…`.

## Routing and Reconciliation

- Row `PLAN-V2-279`: `running` to `shipped`; `pr` #811; `landing` `landings/PLAN-V2-279.md`; `plan_marshall_plan_id` `v2-279-closeouts-of-203-260-261-and-the-heartbeat-episode` (the sender's lane name).
- **Residue, staged** (the operator's selection of 2026-12-09, and the rule that leftovers go into a staged plan): D5 of this plan in full (the 275 closeout), plus L1-2/L2-1 (the two false specification sentences and the `check()` and `late()` Javadoc), L3-1 (the `@SuppressWarnings` on `StageRunner`'s catches) and the three `ChangeSize` gate-rewrite files. 276 already holds five deliverables (the hard cap), so the residue is a new plan, `PLAN-V2-284`, which `PLAN-V2-276` waits on because it wires the placement the closeout hardens.
- The remaining minors and infos stay in this record (L1-1, L1-3 to L1-5, L2-2, L3-2 to L3-5, the `ChangeSizeTest` `throws Exception`).
- Collision: none predicted, none observed; the executor-skew question is recorded above.
