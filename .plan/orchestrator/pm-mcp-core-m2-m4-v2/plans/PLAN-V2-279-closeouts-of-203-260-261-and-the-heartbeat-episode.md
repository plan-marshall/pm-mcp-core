# PLAN-V2-279: The closeouts of the landings of PLAN-V2-261, PLAN-V2-260 and PLAN-V2-203, and the heartbeat episode

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: PLAN-V2-141 Deliverables 6 to 9, cut from it on 2026-12-08 (standing rules r9, at most five deliverables); the three-layer analyses of PLAN-V2-261 (`landings/PLAN-V2-261.md`), PLAN-V2-260 (`landings/PLAN-V2-260.md`) and PLAN-V2-203 (`landings/PLAN-V2-203.md`) and the operator's decision of 2026-12-06 on the heartbeat episode
lane: runbook
> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-279-closeouts-of-203-260-261-and-the-heartbeat-episode.md` and is queued as one row file, `queue/PLAN-V2-279.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.


## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below, and a rule that is not named here does not apply. Say in your first progress note that you read them, with their revision (`r9`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R11, R17, R18, R19, R20. (R01: no work package covers this plan; R03, R04: no HTTP; R09: no confinement; R10: no specification part is edited, except one line of `01-profile-schema.adoc`; R12: no message is added; R13: no stored format changes; R14, R15, R16: tests, documents and one named behaviour change, no protocol or DSL change.)

Plan parameters (the values the rules ask for):

- R06 — developer documentation: the guides of the packages the deliverables name (`pm-runtime/doc/developer/runtime-start.adoc`, the READMEs of `pm-runtime`, `pm-provider-ci`, `pm-provider-git`, `provider-ci.adoc`); ADR directory `pm-runtime/doc/adr/runtime-start/` (ADRs 020 and 021 are amended, no new number needed).
- R12 — none (no message).

**Read the skills first (R20).** `cui-testing`, `junit-core`, `java-core`, `java-lombok`, `java-null-safety` and `javadoc` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read. R20 applies to every test line this plan touches.

## Objective

PLAN-V2-141 held, beside its own five deliverables, four closeouts that the analyses of three landings appended to it. They are cut here into a plan of their own, so that the test-design plan keeps its size and these four, which are findings of landed code (tests that cannot fail, sentences stronger than the code, one behaviour change the operator decided), run on their own. The deliverables are those of 141's 6 to 9, in the same order, numbered 1 to 4: the closeout of PLAN-V2-261 (tests that cannot fail and sentences stronger than the check), the closeout of PLAN-V2-260 (the sentences stronger than the code and the tests that cannot fail), the second hang in one sweep (`Heartbeat.touch()` opens a new episode, the operator's decision of 2026-12-06) and the closeout of PLAN-V2-203 (the developer documentation and generator tests that cannot fail). Each deliverable's Done-when below is the paragraph it had in PLAN-V2-141, with the numbers shifted.

## Deliverables

Four deliverables, one commit each, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. The closeout of the PLAN-V2-261 landing: three tests that cannot fail, and the sentences stronger than the check (tests, Javadoc and one specification line; no behaviour change)
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. The closeout of the PLAN-V2-260 landing: the sentences stronger than the code, and the tests that cannot fail on the decision they name (documents, Javadoc, one log text, one schema description and tests; no production behaviour change)
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. A second hang in one sweep is dumped: Heartbeat.touch() opens a new episode (the operator's decision of 2026-12-06 on the PLAN-V2-260 landing; a behaviour change with its tests)
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. The closeout of the PLAN-V2-203 landing: the developer documentation of the new generators and the generator tests that cannot fail on the property they name (documents and tests; no production behaviour change)
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** Deliverables 1 to 4. Deliverable 1: Re-read first at the head of main (the analysis read c189c2c30, #754, landings/PLAN-V2-261.md; the points below are the landing's findings and were not re-read by the orchestrator; drop what a merge since then settled and name the commit). (a) SessionLogTest.manyBlankLinesAreSkipped (SessionLogTest.java:80) fails on a scratch mutation that stops skipping blank lines (it gives the same result on the old code today); ProfileWorkerEligibilityTest.aShippedProfileWithEnvAndNotRunSettingsIsEligible (ProfileWorkerEligibilityTest.java:478) is changed so it can fail on a change to envDeclared: a profile that is NOT shipped reaches the envDeclared branch (ProfileWorkerEligibility.java:226 returns eligible first for a shipped profile), with its matched control; HarnessListingsTest.java:123 fails on a scratch mutation of the code it is meant to guard (it passes on the old code today). Each cell has a failing run or a scratch-mutation log id. (b) The class Javadoc of PngSanitiser (:24, :43) and SvgSanitiser (:32) says what the check does and no more (ADR 012 calls the old sentence stronger than the check); the IsolationEvaluation Javadoc at :66 (no caller chooses the count) says that the guard of PM-WATCH-CLIENT-19 is off by omission; doc/specification/harness-profiles/01-profile-schema.adoc:301 is amended beside the acceptance of Deliverable 1 of PLAN-V2-261. No production behaviour changes. The minors of the landing (requireDecodable at SvgSanitiser.java:155 blind to an ASCII start naming another encoding; a transient UncheckedIOException on the icon index read quarantines it and recover() deletes every icon, IconStore.java:288; the sweep deleting a regular .svg or .png, IconStore.java:331) stay in the landing record under R22 and are not this deliverable's Deliverable 2: Re-read first at the head of main (the analysis read 810728790, #775, landings/PLAN-V2-260.md; the points below were re-read by the orchestrator at those lines except where stated; drop what a merge since then settled and name the commit). (a) The guide sentence at runtime-start.adoc:651-652 ("a report that throws is logged as PM_RUNTIME-157 ... so a hung heartbeat is never left unreported") says what the code does after Q1 (A): RuntimeSelfWatch.check (:218) contains IllegalStateException, IllegalArgumentException and UncheckedIOException only, any other RuntimeException ends the watchdog thread (nothing in this repository calls start() again), and the Q1 (A) answer is recorded in the guide and in ADR runtime-start/021 and 020, which record none today. (b) Heartbeat.age() counts from the last touch (Heartbeat.java:178), but Snapshot.age, the PM_RUNTIME-156 text "was last stamped %s ms ago" (RuntimeLogMessages.java, the template and the holder Javadoc; not re-read) and the late() Javadoc say the last stamp: the texts say what the figure is, the listing doc/log-messages/pm-runtime.adoc is regenerated by its test, and the guide's "age of its last stamp" (runtime-start.adoc:653) agrees. (c) touch() does not raise the episode counter (Heartbeat.java:161-166, check() :137 returns empty when dumpedEpisodes == episodes), so a second hang in one episode (project A blocks, is dumped, finishes and touches; project B then blocks) is reported late by late() but dumped no second time; ADR 020's consequences and the guide (:668, "a blocked project is dumped") say so for the first hang per episode only. The decision whether touch() should open a new episode is NOT this deliverable's: it is Deliverable 3 (the operator's answer of 2026-12-06), and (c) states the rule that Deliverable 3 sets. (d) The class Javadoc of PeriodicSweep (:45) says what sweep() does: a step is contained for every Throwable through CompletableFuture.supplyAsync(...).exceptionally (:247-250, pre-existing), while the scheduled run (scheduledRun) is contained for the three named exceptions only. (e) Tests, each with a failing run or a scratch mutation reported by its log id (R10): scheduledRun and RuntimeSelfWatch.check each with IllegalArgumentException and UncheckedIOException (contained and logged) and an unnamed RuntimeException that escapes (a mutation widening the catch back to Throwable fails it); the watch() loop's call to check() is pinned without a 30 s tick (a Ticker or seam, no sleep); the project-level touch (PeriodicSweep.java:212) and the step-level touch (:243) are each pinned by a fixture with two steps (dropping either alone fails it); shouldConstructWithThePublicConvenienceConstructors pins the SINK of the three-argument detector, not only its observer (a constructor passing a no-op sink fails it). (f) The description of details in audit-record.schema.json (:23) no longer says "a machine-level record carries os_principal only", which 12-machine-stores.adoc:308-309 now contradicts in the rendered section. No production behaviour changes. The minors of the landing (the symlink entry that passes the writer's allow side, JobConfinementComposer.java:444-484; the @Nullable return of watchdogThread(); the test-only seam RuntimeSelfWatch(Ticker, Consumer) and lastObservationFailed(); the gate rewrites in WorkerEgressProxy and five test files; the "60 s residual" message on a 600 assertion; the unchecked mutation log ids of 7(a) and 7(b)) stay in the landing record under R22 and are not this deliverable's. Deliverable 3: Re-read first at the head of main (the analysis read 810728790, #775, landings/PLAN-V2-260.md; Heartbeat.java:137 returns empty when dumpedEpisodes == episodes and touch() at :161-166 does not raise the episode counter; drop what a merge since then settled and name the commit). The operator chose on 2026-12-06 (handle-open, proposal 1): touch() raises the episode counter, so a project or step boundary of a sweep run ends the episode, and a second hang after a touch is dumped. (a) Heartbeat.touch() ends the episode as stamp() does, while the gap statistics stay the cadence of the scheduled stamps (touchKeepsTheGapAnchor keeps passing); the Javadoc of touch(), check() and late() say it. (b) A test of the sequence the lead named: project A blocks past the threshold and is dumped, A finishes and touches, project B blocks past the threshold: exactly one second dump, with its matched control (no touch between the two hangs: no second dump, the episode rule of the guide); it fails on the old code (a scratch mutation of the added counter step, with its log id). (c) The guide (runtime-start.adoc, the Episode rule and the sentence around :668 'a blocked project is dumped') and ADR runtime-start/020 say that a touch ends the episode and name the cost: a sweep that hangs repeatedly writes one dump per hang; Deliverable 2(c) of this plan is brought to this decision in the same commit (its statement of 'first hang per episode only' is dropped, not kept beside the change). No other behaviour of a healthy heartbeat changes; no new LogRecord. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready. Deliverable 4: Re-read first at the head of main (the analysis read c8006f49b and 5a7d087d1, #792 and #793, landings/PLAN-V2-203.md; the points below are the leaf's reading and were not re-read by the orchestrator; drop what a merge since then settled and name the commit). (a) the developer documentation the 203 plan changed but did not write: pm-runtime/README.adoc:62 and testing/generators/package-info.java:13 say "the eleven factory methods" (RuntimeGenerators has twelve, versions() is missing from the README list); pm-provider-ci/README.adoc:26-30 and provider-ci.adoc:256-257 still say pm-provider-ci:tests holds only the RepositoryRef generator and the adapters "may consume" it; pm-provider-git/README.adoc:35-37 lists neither commitIds() nor repositoryNames(); the new ADR provider-ci/012 is not in provider-ci.adoc:292-298. (b) VersionGeneratorTest.shouldStayInsideTheSupportedRange (:47) compares against the constant under test and the :36 regex accepts a leading zero (\d{1,2}); ForgeNameGeneratorTest asserts the 3 to 12 bound on one draw (:53), its first test name says "never name the target" but asserts only lower case (:35); CommitIdGeneratorTest has no case that fails on a narrowed hex alphabet; each fails under its scratch mutation, one log id per cell. (c) The 14 delegating private word() wrappers and about 22 private name()/lower() helpers that return CoreGenerators.lowerCaseWords(3, 12).next() are replaced by the artifact call or the operator says delegating wrappers count as gone.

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

All points are the findings of the three landing analyses named above, read at the heads those analyses name; the outline re-reads each before it acts.

- OBSERVED: `Heartbeat.touch()` (`Heartbeat.java:161-166`) does not raise the episode counter and `check()` (`:137`) returns empty when `dumpedEpisodes == episodes` (the analysis of PLAN-V2-260, re-read by the orchestrator).
  - verdict: corroborated | checked_at: 15ff3718ab20c06c44cd11908a8dbef423b874fa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Heartbeat.java:136-137 check() and :161-166 touch() never raises episodes
- OBSERVED: `ProfileWorkerEligibility.java:226` returns eligible first for a shipped profile; `SessionLogTest.manyBlankLinesAreSkipped` (`:80`) gives the same result on the old code (the analysis of PLAN-V2-261, not re-read by the orchestrator).
  - verdict: corroborated | checked_at: 15ff3718ab20c06c44cd11908a8dbef423b874fa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: ProfileWorkerEligibility.java:226 returns eligible for a shipped profile (file is in pm-runtime worker); SessionLogTest.java:80 manyBlankLinesAreSkipped
- OBSERVED: `RuntimeGenerators` has twelve factory methods while `pm-runtime/README.adoc:62` and `testing/generators/package-info.java:13` say eleven (the analysis of PLAN-V2-203, the leaf's reading).
  - verdict: corroborated | checked_at: 15ff3718ab20c06c44cd11908a8dbef423b874fa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: RuntimeGenerators has twelve public factory methods; README.adoc:62 and package-info.java:13 say eleven
- HYPOTHESIS: the minors of the three landings stay in the landing records under R22 and no merge since the analyses settled the points named in Deliverables 1 to 4; verify-first: the outline re-reads each point at the head of `main` and drops what a merge settled, naming the commit.
  - verdict: unverifiable | checked_at: 15ff3718ab20c06c44cd11908a8dbef423b874fa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: merge state since the analyses is a hypothesis

## Expected Surface

Declared by file, carried from PLAN-V2-141 (full repo-relative paths):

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

- Depends on: PLAN-V2-260, PLAN-V2-261, PLAN-V2-203
- All three are shipped. The plan shares test trees with PLAN-V2-141 and PLAN-V2-259 (the disjointness gate prompts at emit); it has no order against them.
- Not here: Deliverables 1 to 5 of PLAN-V2-141, and the minors of the three landings (R22).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-279-closeouts-of-203-260-261-and-the-heartbeat-episode.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
