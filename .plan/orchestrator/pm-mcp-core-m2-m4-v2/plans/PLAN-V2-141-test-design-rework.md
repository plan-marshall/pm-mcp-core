# PLAN-V2-141: Rework the test design in steps: the kept findings of ADR 025, the shared fixtures, the builder check, and the retention table PLAN-V2-140 left empty

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the three-layer analysis of PLAN-V2-140 (`history.md#PLAN-V2-140`, layer 2 "D4 narrow" and "D6 narrow"), the merged pull request #403 (`91a131f9`), ADR `doc/adr/025-test-design-layering-base-classes-and-fixtures.adoc` (findings F1 to F14, the target design S1 to S9, § Leads for the Operator) and ADR `doc/adr/024-verify-duration-measured-and-cut.adoc`, and the operator's request of 2026-11-12 to cut the verify time "across all modules, quality must not fall, no test duplication, eventually rework the test design"
lane: runbook
> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-141-test-design-rework.md` and is queued as one row file, `queue/PLAN-V2-141.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below, and a rule that is not named here does not apply. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R11, R17, R18, R19, R20. (R01: no work package covers this plan; R03, R04: no HTTP; R09: no confinement; R10: no specification part is edited; R12: no message is added; R13: no stored format changes; R14, R15, R16: test code, with one named exception, no protocol, DSL or runtime behaviour changes. R05 because the retention table and the deleted tests may leave a requirement without a verifier: `doc/Traceability.adoc` is read per touched requirement. R11 because Deliverable 1 and, if the operator decides so, Deliverable 3 amend or add an ADR.)

Plan parameters (the values the rules ask for):

- R06 — developer documentation: the guides of the packages whose tests change (`pm-core/doc/developer/core-store.adoc`, `pm-runtime/doc/developer/runtime-question.adoc` and the guides the outline finds by searching `*.adoc` for the names of the moved fixtures); ADR directory `doc/adr/` (amend ADR 012 only if Deliverable 3 is decided; otherwise a new ADR with the next free number at `origin/main`, 026 at `62bf986d`; 020 is a gap, do not fill it).
- R12 — none (no message).

**Read the skills first (R20).** `cui-testing`, `junit-core`, `java-core`, `java-lombok`, `java-null-safety` and `javadoc` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read. R20 applies to every test line this plan touches.

## Objective

PLAN-V2-140 measured the verify time and cut it (the pre-commit gate from 650 s to about 235 s, the coverage lane from 1278 s to 123 s, by one setting of the root POM), audited the test design module by module and recorded the result in ADR 025, but it changed three test classes only. Everything else it found it kept, with a reason, or put to the operator as a lead; its retention table is empty (`doc/adr/024-...adoc` lines 663-668 and ADR 025 lines 461-466 read "none"), so the operator's two other conditions, **no test duplication** and **quality must not fall**, were never exercised. This plan takes the kept findings up, one finding per deliverable, and for every removed, merged or moved test fills the retention table: the removed test, the retained test, the assertions that carry the behaviour, and a break-the-code run that shows the retained test fails when the behaviour breaks (a mutation in the production line, reverted). A finding that the reading of the code does not support is closed again with its evidence, not forced.

Targets, from ADR 025: the layers and lanes of § target-lanes, the structure of § needed-structure, the fixture rules S2, S4 and S7. The time target is not a goal of this plan: the 600 s was met by PLAN-V2-140; the goal is the design and the retention table, and the measured time after the plan is reported (the median of three idle `verify -Ppre-commit` runs, as ADR 024 § The Final Measurement) so that a regression is visible.

## Deliverables

Five deliverables, one commit each, in this order; the cut line, if the outline wants one, is Deliverable 4. Each reads the finding's row in ADR 025 first and says in the progress note what it found at the head.

1. **The scope read and the retention table opened (order 1).** Re-read findings F1, F5, F7 and the structure rule S7 of ADR 025 at the head of `origin/main` (the tree moved after the ADR's snapshot: the ADR counts 18 and 2 `*SchemaParityTest` classes where the tree has 21 and 3, and 55 `*RecordsTest` in `pm-workflow` where it has 56) and list, per finding, the classes it moves, with the line counts; write the retention table (`Removed test | Retained test | Assertions carrying the behaviour | Break-the-code evidence`) in the pull request body and in the new ADR, one row per deletion or merge, **before** the first deletion; the rows are filled as the deliverables land. Done when: the list and the empty-by-design table exist before any test is removed, and the ADR has its number.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The generator-based builder check (F1).** The 79 `*BuilderContractTest` classes of `pm-core`, the 44 `*RecordsTest` of `pm-runtime` and the 56 of `pm-workflow` repeat one check per record by hand. Replace the population by one generator-driven check per module that finds the records with a builder by reflection (a closed list: the records of four or more components, CLAUDE.md Code Standards) and proves builder-equals-canonical-constructor for every component, so that a record with a builder and no check cannot exist. Each hand-written class goes only if the generated check carries every assertion it carried (the retention table row names the assertions, and the break-the-code run drops a component from one builder). Test order: the generated check first, then the deletions.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The shared fixtures (F7, S2, S4).** One home for the enrolment composition (`JobEnrolmentFixture` and its twins), the git layout of a worktree and the fixtures that more than one test class of a module repeats, sized per stage. **Ask-at-refine:** whether `pm-core:tests` publishes fixtures beside its generators (a change of ADR 012 and of CLAUDE.md § Generator Artifacts, the operator's decision); the alternative is one fixture class per module in its own test tree, which needs no decision. See Carried Open Items.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The `@Nested` form of the question-log and project-resolution tests (F5, S7).** Merge the classes of one unit into `@Nested` classes where ADR 025 F5 names them, and take the `TestBases` temp directory of the remaining classes to `@TempDir` (S7: 8 integration tests, 4 unit classes and the fixture still use `TestBases`, ADR 025 F10; the three `QuestionLogRecordReader*Test` classes were done by PLAN-V2-140). A class that needs a Unix-domain socket path stays on `TestBases` (a `@TempDir` path may exceed the socket path limit; ADR 025 F10 gives the reason). No test is removed by the merge; the method count of each module is the same before and after unless a retention row says otherwise.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The result (R05, R06).** The final measurement as in ADR 024 (three idle runs of `verify -Ppre-commit` and one `verify -Pcoverage`, the host load per run, the module times), the coverage per module against the baseline of ADR 024 (no module below its figure), the test counts before and after with every difference explained (PLAN-V2-140's runs 4 and 6 differ by 39 tests that nobody explained), the retention table complete, the ADR (amended or new) and the guides.
6. The closeout of the PLAN-V2-261 landing: three tests that cannot fail, and the sentences stronger than the check (tests, Javadoc and one specification line; no behaviour change)
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
7. The closeout of the PLAN-V2-260 landing: the sentences stronger than the code, and the tests that cannot fail on the decision they name (documents, Javadoc, one log text, one schema description and tests; no production behaviour change)
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
8. A second hang in one sweep is dumped: Heartbeat.touch() opens a new episode (the operator's decision of 2026-12-06 on the PLAN-V2-260 landing; a behaviour change with its tests)
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** Deliverables 1 to 8; the retention table lists every removed, merged or moved test with its break-the-code evidence and is not "none" unless the reading closed every finding without a deletion (then the ADR says so with the evidence); no module is below its coverage baseline (`verify -Pcoverage` per module, the figures in the pull request body); the test count before and after is explained row by row; `verify -Ppre-commit` is not slower than the final measurement of ADR 024 (about 235 s) by more than the run-to-run variance; the guide lines that name a moved fixture are changed. Deliverable 6: Re-read first at the head of main (the analysis read c189c2c30, #754, landings/PLAN-V2-261.md; the points below are the landing's findings and were not re-read by the orchestrator; drop what a merge since then settled and name the commit). (a) SessionLogTest.manyBlankLinesAreSkipped (SessionLogTest.java:80) fails on a scratch mutation that stops skipping blank lines (it gives the same result on the old code today); ProfileWorkerEligibilityTest.aShippedProfileWithEnvAndNotRunSettingsIsEligible (ProfileWorkerEligibilityTest.java:478) is changed so it can fail on a change to envDeclared: a profile that is NOT shipped reaches the envDeclared branch (ProfileWorkerEligibility.java:226 returns eligible first for a shipped profile), with its matched control; HarnessListingsTest.java:123 fails on a scratch mutation of the code it is meant to guard (it passes on the old code today). Each cell has a failing run or a scratch-mutation log id. (b) The class Javadoc of PngSanitiser (:24, :43) and SvgSanitiser (:32) says what the check does and no more (ADR 012 calls the old sentence stronger than the check); the IsolationEvaluation Javadoc at :66 (no caller chooses the count) says that the guard of PM-WATCH-CLIENT-19 is off by omission; doc/specification/harness-profiles/01-profile-schema.adoc:301 is amended beside the D1 acceptance of PLAN-V2-261. No production behaviour changes. The minors of the landing (requireDecodable at SvgSanitiser.java:155 blind to an ASCII start naming another encoding; a transient UncheckedIOException on the icon index read quarantines it and recover() deletes every icon, IconStore.java:288; the sweep deleting a regular .svg or .png, IconStore.java:331) stay in the landing record under R22 and are not this deliverable's Deliverable 7: Re-read first at the head of main (the analysis read 810728790, #775, landings/PLAN-V2-260.md; the points below were re-read by the orchestrator at those lines except where stated; drop what a merge since then settled and name the commit). (a) The guide sentence at runtime-start.adoc:651-652 ("a report that throws is logged as PM_RUNTIME-157 ... so a hung heartbeat is never left unreported") says what the code does after Q1 (A): RuntimeSelfWatch.check (:218) contains IllegalStateException, IllegalArgumentException and UncheckedIOException only, any other RuntimeException ends the watchdog thread (nothing in this repository calls start() again), and the Q1 (A) answer is recorded in the guide and in ADR runtime-start/021 and 020, which record none today. (b) Heartbeat.age() counts from the last touch (Heartbeat.java:178), but Snapshot.age, the PM_RUNTIME-156 text "was last stamped %s ms ago" (RuntimeLogMessages.java, the template and the holder Javadoc; not re-read) and the late() Javadoc say the last stamp: the texts say what the figure is, the listing doc/log-messages/pm-runtime.adoc is regenerated by its test, and the guide's "age of its last stamp" (runtime-start.adoc:653) agrees. (c) touch() does not raise the episode counter (Heartbeat.java:161-166, check() :137 returns empty when dumpedEpisodes == episodes), so a second hang in one episode (project A blocks, is dumped, finishes and touches; project B then blocks) is reported late by late() but dumped no second time; ADR 020's consequences and the guide (:668, "a blocked project is dumped") say so for the first hang per episode only. The decision whether touch() should open a new episode is NOT this deliverable's: it is Deliverable 8 (the operator's answer of 2026-12-06), and (c) states the rule that Deliverable 8 sets. (d) The class Javadoc of PeriodicSweep (:45) says what sweep() does: a step is contained for every Throwable through CompletableFuture.supplyAsync(...).exceptionally (:247-250, pre-existing), while the scheduled run (scheduledRun) is contained for the three named exceptions only. (e) Tests, each with a failing run or a scratch mutation reported by its log id (R10): scheduledRun and RuntimeSelfWatch.check each with IllegalArgumentException and UncheckedIOException (contained and logged) and an unnamed RuntimeException that escapes (a mutation widening the catch back to Throwable fails it); the watch() loop's call to check() is pinned without a 30 s tick (a Ticker or seam, no sleep); the project-level touch (PeriodicSweep.java:212) and the step-level touch (:243) are each pinned by a fixture with two steps (dropping either alone fails it); shouldConstructWithThePublicConvenienceConstructors pins the SINK of the three-argument detector, not only its observer (a constructor passing a no-op sink fails it). (f) The description of details in audit-record.schema.json (:23) no longer says "a machine-level record carries os_principal only", which 12-machine-stores.adoc:308-309 now contradicts in the rendered section. No production behaviour changes. The minors of the landing (the symlink entry that passes the writer's allow side, JobConfinementComposer.java:444-484; the @Nullable return of watchdogThread(); the test-only seam RuntimeSelfWatch(Ticker, Consumer) and lastObservationFailed(); the gate rewrites in WorkerEgressProxy and five test files; the "60 s residual" message on a 600 assertion; the unchecked mutation log ids of 7(a) and 7(b)) stay in the landing record under R22 and are not this deliverable's. Deliverable 8: Re-read first at the head of main (the analysis read 810728790, #775, landings/PLAN-V2-260.md; Heartbeat.java:137 returns empty when dumpedEpisodes == episodes and touch() at :161-166 does not raise the episode counter; drop what a merge since then settled and name the commit). The operator chose on 2026-12-06 (handle-open, proposal 1): touch() raises the episode counter, so a project or step boundary of a sweep run ends the episode, and a second hang after a touch is dumped. (a) Heartbeat.touch() ends the episode as stamp() does, while the gap statistics stay the cadence of the scheduled stamps (touchKeepsTheGapAnchor keeps passing); the Javadoc of touch(), check() and late() say it. (b) A test of the sequence the lead named: project A blocks past the threshold and is dumped, A finishes and touches, project B blocks past the threshold: exactly one second dump, with its matched control (no touch between the two hangs: no second dump, the episode rule of the guide); it fails on the old code (a scratch mutation of the added counter step, with its log id). (c) The guide (runtime-start.adoc, the Episode rule and the sentence around :668 'a blocked project is dumped') and ADR runtime-start/020 say that a touch ends the episode and name the cost: a sweep that hangs repeatedly writes one dump per hang; Deliverable 7(c) of this plan is brought to this decision in the same commit (its statement of 'first hang per episode only' is dropped, not kept beside the change). No other behaviour of a healthy heartbeat changes; no new LogRecord. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **Quality must not fall.** No assertion is weakened to make a merge fit; a test that is removed is removed only with its retention row and a break-the-code run; the per-module coverage of ADR 024 is a floor (80 % per module is the repository's minimum, the baseline of ADR 024 is the plan's).
- **No test duplication.** The plan removes duplication it proves (the retention table), it does not add any; a hand-written class kept beside a generated check that carries its assertions is a defect.
- **The guard is the diff of the test counts.** Per module: the method count before and after, with every difference named.
- **No new hand-written double.** Doubles are EasyMock (CLAUDE.md Code Standards); the existing hand-written doubles are PLAN-V2-136's.
- **One production change, named:** `toBuilder` on `ProjectEnrolment` only if the operator decides it (Carried Open Items 2); no other production file changes.
- **No dependency or plugin is added**, and `pom.xml` is not edited (the `reuseForks` override of PLAN-V2-140 stays as it is).
- **Static state.** The classes of one module share a JVM since #403 (`pom.xml:173-186`); a fixture this plan shares must not hold mutable static state, and every default it changes (locale, system property, JUL handler) is restored in both arms.
- **Where the project analyses its pull requests with Sonar** (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

All claims read at `62bf986d` (`origin/main`) through the landing analysis of PLAN-V2-140; the outline re-reads each before it acts.

- OBSERVED: the retention tables of ADR 024 and ADR 025 are empty ("none"): `doc/adr/024-verify-duration-measured-and-cut.adoc` lines 663-668, `doc/adr/025-test-design-layering-base-classes-and-fixtures.adoc` lines 461-466.
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: doc/adr/024:664 and doc/adr/025:465 still read 4+|none; neither ADR changed since 91a131f90
- OBSERVED: PLAN-V2-140 changed `LspClientTest.java`, `QuestionLogRecordReaderBoundaryTest.java`, `QuestionLogRecordReaderReadTest.java`, `QuestionLogRecordReaderTest.java` and `pom.xml` (+14 lines: `reuseForks` true in the root `pluginManagement`), no test was removed or merged, the method counts of the three question-log classes are 5, 20 and 9 before and after.
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: git show --stat 91a131f90 lists LspClientTest, 3 QuestionLogRecordReader*Test, pom.xml only; @Test counts identical before and after
- OBSERVED: The repository holds 81 `*BuilderContractTest` in `pm-core`, 43 `*RecordsTest` in `pm-runtime` (plus `ProviderDefaultBuilderContractTest`) and 57 in `pm-workflow`; ADR 025 still says 79, 44 and 55. (re-scoped at 4e0ee0cfb)
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: HEAD: 81 pm-core *BuilderContractTest (re-read by count), 43 pm-runtime *RecordsTest plus ProviderDefaultBuilderContractTest, 57 pm-workflow *RecordsTest; ADR 025:71,78,136-138
- OBSERVED: ADR 025 § Leads for the Operator names four leads: fixtures in `pm-core:tests` (a change of ADR 012), `toBuilder` on `ProjectEnrolment`, the fakes statement of ADR 012 (PLAN-V2-136 owns it), and the follow-up for F1, F5 and F7.
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: doc/adr/025:482-492 Leads for the Operator names fixtures in pm-core:tests and toBuilder on ProjectEnrolment; four leads
- HYPOTHESIS: the generated builder check can find every record with a builder by reflection without a hand-kept list; verify-first: count the records with `@Builder` in `src/main` of the module and compare it with the count of the hand-written classes; a record the reflection misses (a nested record, a generic one) is a finding of the first deliverable.
  - verdict: unverifiable | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Design hypothesis; reading cannot show reflection finds nested or generic records; needs a reflective run
- HYPOTHESIS: a `@TempDir` path stays under the Unix-domain socket path limit (108 bytes) for the classes that open no socket; the three question-log classes prove it for those three (ADR 025 F10).
  - verdict: unverifiable | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: QuestionLogRecordReader tests use @TempDir; the 108-byte socket limit depends on java.io.tmpdir at run time

## Expected Surface

Declared by directory at the staging; the first deliverable replaces each directory by the class list it finds (R19), with full repo-relative paths:

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/` — the `*BuilderContractTest` classes and the fixtures of `core.store`, `core.role`, `core.config`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/` — the `*RecordsTest` classes, `JobEnrolmentFixture`, the `TestBases` users, the question-log and project-resolution tests
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/` — the `*RecordsTest` classes
- OBSERVED: `doc/adr/025-test-design-layering-base-classes-and-fixtures.adoc` — read, amended only in the lines this plan makes false (the counts, the leads); history stays
- HYPOTHESIS: `doc/adr/034-the-test-design-follows-the-layers-and-the-retention-table.adoc` — one new ADR (or an amendment of `doc/adr/012-generator-artifacts.adoc` if the operator decides the fixtures in `pm-core:tests`)
- OBSERVED: `pm-core/doc/developer/core-store.adoc`, `pm-runtime/doc/developer/runtime-question.adoc` — the guide lines that name a moved fixture
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java` — `toBuilder`, only if Carried Open Items 2 is decided

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`, `doc/Traceability.adoc`. No `pom.xml`.

- OBSERVED (cleanup 2026-11-19, understated surface; the files the Deliverables name and the surface did not): `pm-core/src/test/resources/hand-written-doubles.txt`, `pm-runtime/src/test/resources/hand-written-doubles.txt`, `pm-workflow/src/test/resources/hand-written-doubles.txt`.
- OBSERVED (understated, added by the cleanup re-ground of 2026-11-23 at `origin/main` `8c7eac6f`): `doc/adr/012-generator-artifacts.adoc`, `CLAUDE.md`, `pm-core/pom.xml`, `pm-runtime/pom.xml`, `pm-runtime/doc/developer/runtime-job.adoc`, `pm-runtime/doc/developer/runtime-start.adoc`, `pm-runtime/README.adoc`, `doc/adr/README.adoc`.
- OBSERVED (added 2026-11-23 for carried item 98, PLAN-V2-175 landing, at `origin/main` `7259b039`): `doc/adr/README.adoc` (line 34; it is also edited for the new ADR row, so the "Not surface" line above does not apply to it) and `doc/adr/007-specifications-of-the-engine-in-this-repository.adoc` (the Status sentence, line 6).

- OBSERVED (understated, added by the cleanup re-ground of 2026-11-25 at `origin/main` `3ba79c4f`; each path checked to exist): `pm-core/src/test/java/de/planmarshall/core/testing/HandWrittenDoubleScanTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/testing/HandWrittenDoubleScanTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/testing/HandWrittenDoubleScanTest.java`, `pm-core/src/test/java/de/planmarshall/core/guard/NullMarkedPackagesTest.java`, `doc/adr/024-verify-duration-measured-and-cut.adoc`, `doc/adr/026-the-kept-hand-written-test-doubles-are-a-closed-list.adoc`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/SessionLogTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ProfileWorkerEligibilityTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/launch/HarnessListingsTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/icon/PngSanitiser.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/icon/SvgSanitiser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/stage/IsolationEvaluation.java`
- OBSERVED: `doc/specification/harness-profiles/01-profile-schema.adoc`
- OBSERVED: `pm-runtime/doc/adr/runtime-start/020-the-sweep-period-is-derived-with-a-tick-between-runs.adoc`
- OBSERVED: `pm-runtime/doc/adr/runtime-start/021-the-watchdog-runs-on-a-thread-of-its-own.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/Heartbeat.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/PeriodicSweep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeSelfWatch.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`
- OBSERVED: `doc/log-messages/pm-runtime.adoc`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/PeriodicSweepTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeSelfWatchTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorTest.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/audit-record.schema.json`

## Dependencies and Sequencing

- Depends on: PLAN-V2-140, PLAN-V2-268, PLAN-V2-126
- Dependency note (2026-12-05, analyze of the landing of PLAN-V2-125): PLAN-V2-125 landed only its Deliverables 1 and 2 (#762); its Deliverables 3 to 6, the sweeps of the same test trees this plan reads, are PLAN-V2-268, so the bullet above names 268 where it named 125.
- Dependency notes (the previous wording of the bullet above, moved here because the bullet is machine-read): PLAN-V2-140 (shipped, #403, `91a131f9`), and **runs after PLAN-V2-125 and 126** (PLAN-V2-136 is shipped, #411 `6aa55a56` and #416 `df666305`: that predecessor is met): they edit the same test trees (136 converts the hand-written doubles of `core.store`, `engine`, `scenario`, `model`, `task`, `lock`, `start`, `worker`; 125 and 126 conform the assertion messages, draws and statements of the classes this plan merges), and a merge of classes under them would conflict on every class; a class a conformance plan has just rewritten is merged once, not twice.
- Also after PLAN-V2-101 to 105 (assertion messages: the merged `@Nested` classes carry the messages those plans give) and PLAN-V2-137 (the builder residue: the records this plan's generated check iterates).
- Overlaps at file level are decided by the disjointness gate at emit from the Expected Surface (every plan of WS-11 touches the same test trees; the gate prompts, and the order above answers it).
- Not here: the doubles (PLAN-V2-136), the assertion messages and draws of untouched lines (101 to 105, 125, 126), the parent POM's `reuseForks=false` and the forked `pre-commit` lifecycles (the repository `pm-mcp-parent`, an operator lead of PLAN-V2-140 with no plan here), the `ProbeBudget` clock seam (PLAN-V2-156 item 19).

## Carried Open Items

Ask-at-refine, one at a time, each with a recommendation (R07):

1. **Does `pm-core:tests` publish fixtures (Deliverable 3)?** One home for the enrolment composition, the git layout of a worktree and the shared fixtures needs `pm-core:tests` to carry fixtures beside its generators; that changes ADR 012 and the CLAUDE.md section "Generator Artifacts" (a decision of the operator, `doc/adr/025` § Leads for the Operator). Options: publish, or one fixture class per module in its own test tree (twins stay, one per module). Recommendation: one fixture class per module and no publication now, about 60%; the twins are two classes, the artifact change is a repository-wide decision, and the saving of publishing is one class.
2. **`toBuilder` on `ProjectEnrolment` (Deliverable 3).** It lets `JobEnrolmentFixture` change one component without repeating the fifteen-component constructor (ADR 025 F7); it is a production change of `pm-core` for the sake of a test. Options: add it, or keep the constructor call in the fixture. Recommendation: add it, about 65%, because the record already has `@Builder` and the fixture is the only caller that needs a changed copy; if the operator refuses, the fixture keeps its constructor call and the finding is closed with that reason.
3. **How far Deliverable 2 goes.** Replace the hand-written classes only where the generated check carries every assertion they carried, or all of them. Recommendation: only where the retention table can name the assertions (the first option), about 80%; a builder class that tests something the generated check cannot (a validation in the compact constructor) stays and is named in the table.

**Carried 2026-11-23 from the landing analysis of PLAN-V2-175 (`history.md#PLAN-V2-175`, item 98; a documentation nit, placed here because this plan edits the ADR index `doc/adr/README.adoc` for its new ADR, lines 53-56).** (a) `doc/adr/README.adoc:34` lists ADR 007 as "amended by ADR 016, by ADR 027, and by the documentation's local link check (no `links.yml` workflow)": add the removal of the pre-merge links-check requirement of 2026-11-23 (PLAN-V2-175, #582) that ADR 007's Status (line 6) records. (b) The Status sentence of ADR 007 (line 6) is now one long sentence with inconsistent list items ("by ADR 016, by the setup of the documentation, which has no CI: ..., and by the removal ..."): split it into a list; wording only. Both are edits of the index and of one ADR's Status, with no behaviour; read `origin/main` first and drop them if a merge settled them. Recorded, not fixed: the stale `source-sha256` of `.opencode/rules/plan-marshall-standing-rules.md:4` (a bridge re-emission refreshes it).

**Ordering decision of 2026-11-14 (issues pass Q3, operator answer 1):** this plan's Deliverable 2 owns the 68 `java:S5778` issues that SonarCloud reports in the `*BuilderContractTest` classes of `pm-core` (45 classes; they are about to be replaced by the generated check, so no edit of them is made to silence the rule): PLAN-V2-156 item 10 (a) to (d) wait for this plan and are cut to what survives its retention table. The count of open issues of `main` therefore stays at about 70 until this plan lands; the gate does not depend on it. State the number of `java:S5778` issues before and after in the pull request body.

**Carried 2026-11-14 from the landing analysis of PR #416 (`landings/PR-416.md`; the scan of the hand-written doubles is a test-design matter).** The assembly check of `runtime.test.AuditSinkDoubles` is done (no reference on `plan-marshall-mcp` `origin/main`). **To add to Deliverable 3 or as its own deliverable (the outline decides, a ruling for the retention table):** (a) **classify the baselines** `hand-written-doubles.txt` of `pm-core`, `pm-workflow` and `pm-runtime`: they hold 81, 81 and 91 entries and 89 of the first 162 are stateless `*Outcome` and `*Reason` enums (for example `pm-core/src/test/java/de/planmarshall/core/spi/TestPrimitives.java:438`) that are data, not doubles: separate the closed-list entries (K1 to K9, F1 to F3), the data types (excluded by a scan rule or listed as data) and the conversion debt, so that "until PLAN-V2-125 and 126 convert it" is true; (b) **widen the scan** (doubles of JDK, third-party and `pm-api` types such as `ScriptedRandom`, test-local supertypes such as `TestPrimitives.Capped extends Fixed`, returned and argument lambdas, the enclosing class in the entry identity, and K1 `FakeBus` and K3 `FakePmExec`, which implement no production type); (c) **find the repository root like `pm-core/src/test/java/de/planmarshall/core/guard/NullMarkedPackagesTest.java` does** (the three scan tests read `Path.of("src/test/java")` relative to the working directory and fail from the reactor root or an IDE) and **share one parser** (the three copies of `HandWrittenDoubleScanTest` are 516 to 518 lines each: a helper in `pm-core:tests`, an ADR 012 question that item 1 of the Carried Open Items already asks); (d) `pm-runtime:tests` has no includes and now publishes `HandWrittenDoubleScanTest` and `hand-written-doubles.txt` to the assembly: exclude them or say why not; (e) align the `CLAUDE.md` sentence with what the test demands (the test demands a baseline line, the sentence says the ADR is amended).

## Re-ground record (cleanup 2026-11-17, BINDING over any contradicting older text of this spec)

Written by `pm-mcp-core-m2-m4-v2/cleanup`, measured against `main` at `3d453e6c`. The verdicts are stamped on the claims above (`checked_at: 3d453e6c`). Where this section and an older text of this spec differ, this section is the later reading; the outline re-reads every cited line at `main` before it relies on it. The evidence is the re-ground leaf's one-line reading, not a re-derivation.

- The HYPOTHESIS ADR number 026 is taken (ADR 026 is the closed list of hand-written doubles; 027 and 028 exist too): the new ADR takes the next free number at the time of the outline.

## Re-ground record (cleanup 2026-11-19 at `e2ae8627`, BINDING over any contradicting older text of this spec)

Written by `pm-mcp-core-m2-m4-v2/cleanup` from the verdicts of a read-only leaf over this spec (its statements are not re-read here; the executing plan re-reads each at its outline). Since the first pass (`d506e818`) #484, #490, #494, #495, #496, #503, #504, #506, #511 and #512 merged. Where this section and an older text of this spec differ, this section is the later reading.

- pm-workflow `*RecordsTest` is 57 (`PolicyCallRecordsTest`, #503), not 56; pm-core 79 and pm-runtime 44 hold; ADR 025 `:78,137` still say 55; the pm-workflow hand-written-doubles baseline lost one line (#503). ADR number 026 is taken (027 and 028 too).
- Understated: the three `src/test/resources/hand-written-doubles.txt`, `CLAUDE.md` (Carried item (e), Open Item 1), `HandWrittenDoubleScanTest` (x3). Twelve files overlap the running PLAN-V2-15: emit after 15 lands.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-141-test-design-rework.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.

## Re-Ground Record of 2026-11-23 (cleanup)

Read by a read-only leaf at `origin/main` `8c7eac6faa00b26d0e11f0307c768d85e4fd044b`; the orchestrator did not re-read each point (the verdicts above carry the producer `pm-mcp-core-m2-m4-v2/cleanup`). The outline re-reads every line it acts on. Where this record and an older statement of the spec disagree, this record wins; the older text is kept as the audit record.

- Counts at the head: pm-core 80 `*BuilderContractTest` (the new one is `profile/HarnessVerificationBuilderContractTest`, #552) not 79; pm-workflow 57 `*RecordsTest` not 56; pm-runtime 44 plus `config/ProviderDefaultBuilderContractTest`; `*SchemaParityTest` 27 pm-core, 4 pm-runtime, 1 pm-provider-git (ADR 025 says 18 and 2); ADR 025 :71,78,93-94,136-138,158 still carry 79, 55, 18, 2. Hand-written-double baselines: pm-core 85, pm-workflow 91, pm-runtime 89 non-comment lines (spec 81, 81, 91).
- The new ADR number is NOT 026 (taken by `026-the-kept-hand-written-test-doubles-are-a-closed-list.adoc`; 027 to 033 exist): the next free number is 034, indexed in `doc/adr/README.adoc` (lines 53-56).
- D4: seven integration tests use `TestBases` (`BoundedVerificationKilledRuntimeIT`, `JobRecoveryKilledRuntimeIT`, `ProjectRecoveryKilledRuntimeIT`, `RecoveryStepsKilledRuntimeIT`, `RelayVersionCheckKilledRuntimeIT`, `RuntimeDrainKilledRuntimeIT`, `StartupColdStartIT`); `PeriodicSweepKilledRuntimeIT` already uses `@TempDir` (:73). `JobEnrolmentFixture` is referenced by 12 test classes (ADR 025 F7 says 9); its four `with*` helpers :192, 201, 210, 233.
- The hand-written doubles are now PLAN-V2-125 and 126's (PLAN-V2-136 merged, #411). `pm-core:tests` already publishes a non-generator helper package (`de/planmarshall/core/testing/assertions/**`, `pm-core/pom.xml:144-149`): a precedent for the helper share, and the reason the constraint "`pom.xml` is not edited" conflicts with Carried Open Item 1 and item (d) (`pm-runtime/pom.xml:147-153` test-jar execution): both POMs are now in the surface and the constraint is the operator's to lift or keep.
- Surface corrections: `ProjectEnrolment` is `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java` (`@Builder` :73, 15 components, no `toBuilder`), not `.../config/`; `pm-core/doc/developer/core-store.adoc` names none of the fixtures; `runtime-job.adoc:416` names `JobEnrolmentFixture`, `runtime-start.adoc:557` and `pm-runtime/README.adoc:59-69` name `TestBases`. `reuseForks` override now `pom.xml:175-184`. Lombok `@Builder` has SOURCE retention: a static `builder()` is the only reflective discriminator.

## Re-Ground Record of 2026-11-25 (cleanup, BINDING over any contradicting older text of this spec)

Read by a read-only leaf at `origin/main` `3ba79c4f96dab1f6954cbaf2b5a7a145f8d4556e` after #594, #598, #599, #603 to #606, #609, #612 and #613; the orchestrator persisted every verdict through `corpus set-verdict` (producer `pm-mcp-core-m2-m4-v2/cleanup`; contradicted claims are re-scoped by this record). The outline re-reads every line it acts on. Where this record and an older statement differ, this record wins.

- Contradicted and absorbed: (2) the repository holds 80 `*BuilderContractTest` in pm-core (new `HarnessVerificationBuilderContractTest`), 57 `*RecordsTest` in pm-workflow and 44 in pm-runtime plus `ProviderDefaultBuilderContractTest`; ADR 025 `:71`, `:78`, `:136-137`, `:158` still say 79, 55, 18 and 2.
- Surface: the Expected Surface now lists `HandWrittenDoubleScanTest` of the three modules, `NullMarkedPackagesTest`, ADR 024 and ADR 026 (the retention table of ADR 024 `:664` and the baselines of ADR 026 are what the Done-when fills). The "Not surface (R19)" line still names `doc/adr/README.adoc` although two later bullets put it on the surface (new ADR row, `:34` amendment): the later bullets win.
- Sequencing: 126 D1 merged (#612), 125 has not landed (hand-written-double baselines unchanged at 85 pm-core, 89 pm-runtime, 91 pm-workflow); PLAN-V2-136 and 140 are shipped. Carried item 98 (README.adoc:34 still ends "no links.yml workflow"; ADR 007:6 is one long sentence) is not settled by any merge and stays open. ADR 034 is still the next free `doc/adr/` number.

## Re-Ground Record of 2026-11-27 (cleanup, head 115d5987)

Binding, like every earlier record: where a claim above and this record disagree, the record is what is true at the head; the claim bullets are not rewritten. Read by read-only leaves (R21) from the head `origin/main` 115d5987; each contradicted claim is absorbed here (`rescoped: yes`).

- Claim 2: At head: 80 pm-core *BuilderContractTest (HarnessVerificationBuilderContractTest new, #552), 57 pm-workflow *RecordsTest, 44 pm-runtime *RecordsTest plus config/ProviderDefaultBuilderContractTest; spec says 79 and 56. ADR 025 :71,:78,:136-137 still say 79 and 55.

## Re-Ground Record of 2026-11-28 (cleanup, forty-seventh run, at `0a47c6ca`, BINDING over any contradicting older text of this spec)

- Counts unchanged from the 2026-11-27 re-check: 80 `*BuilderContractTest` in `pm-core`, 57 `*RecordsTest` in `pm-workflow`, 44 in `pm-runtime`; ADRs 024, 025 and 026 are present and the next free ADR number of `doc/adr` is 034. #645, #648, #650, #651 and #654 touch nothing this spec claims.
- **Carried here (operator pass of 2026-11-28, the standing rule "leftovers go into a staged plan"):** the other 68 baseline entries of `pm-runtime/src/test/resources/hand-written-doubles.txt` that PLAN-V2-217 leaves (it deletes 21 named ones) and the sentence of `CLAUDE.md` that still says "until PLAN-V2-125 and PLAN-V2-126 convert it" although PLAN-V2-126 shipped only its first deliverable: classify each remaining entry (convert, keep with its reason in the closed list of ADR `doc/adr/026`, or delete) and correct the sentence in this plan's own pull request. Re-count the baseline at the head before editing.

## Re-Ground Record of 2026-11-29 (cleanup, forty-ninth run, at `e3a62554`, BINDING over any contradicting older text of this spec)

Read by read-only leaves (R21) from the head; each contradicted claim is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- Claim 2: At head: 80 pm-core *BuilderContractTest (spec says 79), 57 pm-workflow *RecordsTest (spec 56; ADR 025 :78 says 55), 44 pm-runtime *RecordsTest (holds) plus config/ProviderDefaultBuilderContractTest; ADR 025 :71,:136 still say 79.

## Re-Ground Record of 2026-11-30 (cleanup, fifty-fifth run, at `3fbf2389`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf (R21) from the head; each contradicted claim above is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- idx 2: at the head pm-core has 81 *BuilderContractTest (not 79; +AwaitingBoundsBuilderContractTest, #675), pm-workflow 57 *RecordsTest (not 56; ADR 025 :78 and :137 still say 55, :71 and :136 say 79), pm-runtime 44 *RecordsTest plus config/ProviderDefaultBuilderContractTest. A lane must use 81/57/44 and not rely on the ADR figures. Also: ADR 012:105 says PLAN-V2-136 completed the fakes replacement (the lead's 'owns it' is stale).

## Re-Ground Record of 2026-12-04 (cleanup, sixty-fourth run, at `c5f1627a5`, BINDING over any contradicting older text of this spec)

One claim was contradicted by the head: the builder-test counts. HEAD has 81 `*BuilderContractTest` classes in `pm-core` (not 79), 57 `*RecordsTest` in `pm-workflow` (not 56) and 44 in `pm-runtime`, plus `config/ProviderDefaultBuilderContractTest`; this matches the re-ground record of 2026-11-30, while ADR 025 still says 79 and 55. The outline re-reads the counts before it uses them. The gloss "PLAN-V2-136 owns it" under the leads of ADR 025 is stale: ADR 012:121 says PLAN-V2-136 completed the replacement.

## Re-ground record (2026-12-05, cleanup, HEAD `4e0ee0cfb`, BINDING over any contradicting older text of this spec)

- Claim 2 corrected: the repository holds 81 `*BuilderContractTest` in `pm-core`, 43 `*RecordsTest` in `pm-runtime` and 57 in `pm-workflow`; ADR 025 still says 79, 44 and 55. The `Depends on:` bullet now names PLAN-V2-125 and PLAN-V2-126 (both staged), so the dependency test blocks this spec until they ship.
