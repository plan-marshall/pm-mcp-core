# PLAN-V2-284: The closeout of the PLAN-V2-275 landing and the residue of the PLAN-V2-279 landing: the decoy placement that keeps a foreign entry, the false lifecycle sentences and two gate rewrites

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: Deliverable 5 of PLAN-V2-279, which the operator staged on its own on 2026-12-09 ("Ship D1-D4, stage D5 separately"), and the residue of the landing of PLAN-V2-279 (`landings/PLAN-V2-279.md`, #811 `061a12a6`) that the three-layer analysis of 2026-12-09 found; the closeout of the landing of PLAN-V2-275 (`landings/PLAN-V2-275.md`, #806 `efb925f4`)
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-284-closeout-of-275-and-the-residue-of-279.md` and is queued as one row file, `queue/PLAN-V2-284.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below, and a rule that is not named here does not apply. Say in your first progress note that you read them, with their revision (`r9`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R17, R18, R19, R20. (R01: no work package covers this plan; R03, R04: no HTTP; R09: no confinement; R12: no message is added; R13: no stored format changes; R14, R15, R16: tests, documents and one named production hardening, no protocol or DSL change.) R10 is lifted for exactly the two specification sentences and the one watch sentence of Deliverable 2 (the operator's selection of 2026-12-09 stages them here), and for nothing else.

Plan parameters (the values the rules ask for):

- R06 — developer documentation: the guides of the packages the deliverables name (`pm-runtime/doc/developer/` for `verify`); ADR directory `pm-runtime/doc/adr/runtime-worker/` (ADRs 033, 034 and 035 are amended; no new number is needed unless Deliverable 1(a) takes a decision that ADR 034 cannot hold, then the next free number of that directory).
- R12 — none (no message).

**Read the skills first (R20).** `cui-testing`, `junit-core`, `java-core`, `java-lombok`, `java-null-safety` and `javadoc` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read. R20 applies to every test line this plan touches.

## Objective

Two things were left behind by landings that merged. PLAN-V2-275 shipped the decoy placement of the verification stages, and its three-layer analysis found that a second placement over one manifest removes what a running placement still owns, that a lost creation race leaves a foreign path in the manifest, and that tests and ADR sentences are stronger than what they check; PLAN-V2-279 carried that closeout as its Deliverable 5 and the operator staged it on its own, because PLAN-V2-276 wires the placement and must not wire a placement that sweeps a live one. The landing of PLAN-V2-279 then left a short residue of its own: two specification sentences that its heartbeat change made false, two Javadocs it did not write, a `@SuppressWarnings` that is only a comment, and two gate rewrites that landed in files no deliverable names. This plan is the closeout of both, in three deliverables: the 275 closeout, the 279 documentation residue, and the repair of the two gate rewrites.

## Deliverables

Three deliverables, one commit each, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found; a point that a merge since the analyses settled is dropped and the commit named.

1. The closeout of the PLAN-V2-275 landing: the decoy placement that cannot tell a live placement from a killed one and keeps a foreign entry, the controls the spec asked for and the tests lack, and the statements stronger than the tests (production hardening of `DecoyPlacement` with its tests first, tests, Javadoc and ADR text)
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. The closeout of the PLAN-V2-279 landing: the specification and watch sentences the heartbeat episode made false, and the `check()` and `late()` Javadoc (documents and Javadoc; no behaviour change)
   - Skills: pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: documenter
3. The two gate rewrites of the PLAN-V2-279 landing that no deliverable explains: the indentation of `ChangeSize` and the generic `throws` of `ChangeSizeTest`, repaired in a commit of their own (no behaviour change)
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

**Done when:** Deliverables 1 to 3. Deliverable 1: Re-read first at the head of `main` (the analysis read `efb925f4`, #806, `landings/PLAN-V2-275.md`; the points are the leaf's findings F1 to F9 and F11 and the orchestrator re-read F5, F9 and the untouched test of (e); the landing of PLAN-V2-279, #811, changed `StageRunner.java:192-198` only, by comments, see (g)). (a) `DecoyPlacement.java:131,197-212,277-283`: a second `place` or an explicit `sweep` over the same manifest removes the unchanged canary files and empty directories of a placement still running, and the manifest is read, changed and rewritten without a lock or an owner mark, so two placements lose each other's entries; the manifest gets an owner mark or a lock so a sweep removes only what a dead placement left, test first with two placements over one manifest (a failing run id at the head, the same test passing after); ADR 034 states the limit if a case stays. (b) `:209-217,250-257,507-521`: an entry is recorded before the creation succeeds, and rollback and `close()` keep every entry whose path exists, so after a lost creation race a foreign path stays in the manifest and a later sweep may remove a foreign canary-named file or a foreign empty directory; only the paths this placement created are kept, tested with a foreign file and a foreign directory that win the race (a failing run id each at the head). (c) `DecoyPlacementTest.java:384-399`: `aCreateNewCollisionAfterThePreflightLeavesNothing` passes the same target twice, so the collision is the placement's own first file and the test cannot show that a foreign file is left alone; the collision becomes a foreign file created between the preflight and the open through a seam the class already has (none is invented; if none exists the test is renamed to what it proves and the progress note says so). (d) The sweep's three refusals have no test although ADR 034, the class Javadoc and the PR body of #806 claim them: a forged entry outside the home (`outsideHome`), an in-home symlink retargeted (`physicallyInside`) and a file of another canary; one test each with a matched control that is removed, each failing when its refusal is deleted (a scratch-mutation log id each). (e) `StageWorkerJobsTest.java:626-657`: `anInterruptAfterTheSigtermWaitsForTheEnd` is untouched although 275 Deliverable 2(d) asked for it to be reworked (`plans/archive/PLAN-V2-275-*.md`); the sub-item is re-read and built, or the landing says why it stays. (f) ADR 035 says dropping the read of `cancel()`'s answer fails `aCancelledRunWhoseWorkerDoesNotSettleKeepsItsWorkspace` (`StageRunnerTest.java:195-225`) but the nice mock's `endObserved()` defaults to `false`, so only `anUnobservedEndWithASettledCancelRemovesTheWorkspace` fails; ADR 033 and the PR of #806 claim the real-child test asserts the settlement before the workspace is removed (`StageWorkerJobsTest.java:~722-745`), but the probe workspace is never the child's directory and `StageRunner` is not involved; both statements are corrected and the test's `deleteTree` is in a `finally`. (g) The two `catch (RuntimeException e)` of `StageRunner.java` (the first at `:192-198`, where #811 added only comments that call themselves "the stated suppression", and the second in the pending-job `finish` path) carry a `@SuppressWarnings` with the reason, or are narrowed (CLAUDE.md Code Standards), and `git grep -n "catch (RuntimeException" -- pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageRunner.java` finds only lines that carry that annotation with its reason; the tests draw canary and changed content from `words()` (1 to 16 letters), so a one-letter collision fails them spuriously (`DecoyPlacementTest.java:276-290,251-272,402-418`; the CI run of #811 failed once on `aChangedCanaryFileIsNeverRemoved`, seed `-5138092017795332486`): they draw with a minimum length, and the failing seed is replayed to show the test passes; the class Javadoc names the zero-length-file exception (`:36-38`, `removableFile` `:349-352`); ADR 034's stamp and Source name PLAN-V2-275. Not here: the widening of `JobEnrolmentFixture` to `public` (F10, disclosed in the PR body), the manifest-line failure mode (F12) and the remaining minors of the 275 landing (R22). Deliverable 2: Re-read first at the head of `main` (the analysis read `061a12a6`, #811, `landings/PLAN-V2-279.md`; the orchestrator re-read the first two sentences). (a) `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:64` says "an episode ends with its next stamp" and "the age of its last stamp"; it says what `Heartbeat` does now (a stamp or a touch ends the episode; the age counts from the last touch), and `doc/implementation-watch/runtime-lifecycle.adoc:128` (PM-WATCH-LIFE-3, "the next stamp ends the episode") says the same; `doc/specification/timeouts/02-runtime-leases-operator-web.adoc:83` ("the age of the last heartbeat") is read and left alone when it is still true, with the reason in the progress note. (b) The Javadoc of `Heartbeat.check()` and `Heartbeat.late()` says that a touch ends the episode, as the class Javadoc, `touch()` and ADR `runtime-start/020` already do. (c) ADR `runtime-start/020` attributes the touch decision to "the operator's answer to question 1, reading A" while question 1 (A) of the 260 plan is the watchdog containment answer; the label is read against `pm-runtime/doc/developer/runtime-start.adoc` and corrected, or the progress note says it is right. No production behaviour changes and no test changes. Deliverable 3: Re-read first at the head of `main` (the analysis read `061a12a6`; the orchestrator re-read `ChangeSize.java:44-50`). (a) `ChangeSize.java:46-49` has its four record components indented as before #811 (`@Nullable String head,` and its three siblings in column 8); the file's diff against `66f3c5bf` is those four lines and nothing else; (b) `ChangeSizeTest.java` has its imports and indentation as before #811 where the quality gate rewrote them outside the plan's scope, and the `throws Exception` near `:335` is `throws IOException` again, or the progress note names why the broader type is needed; `ChangeSizeSchemaParityTest.java` has its import where it was; the commit is its own, named as a cleanup of the gate rewrite, and the full `verify -Ppre-commit` of `pm-workflow` run afterwards rewrites none of the three files again (a second gate run, reported). **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready. Build: `verify -Ppre-commit` for `pm-runtime` and `pm-workflow`, `test -pl pm-runtime -am`, `test -pl pm-workflow -am`.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **Tests first for the behaviour change (R10).** Deliverable 1(a) and (b) change production code in `DecoyPlacement`: each has a test that fails at the head of `main` before the change and passes after, with its failing run id in the progress note. Nothing else of the plan changes behaviour.
- **Quality must not fall.** No assertion is weakened to make a merge fit; a test that is removed is removed only with its retention row and a break-the-code run.
- **One production hardening, named:** `DecoyPlacement` (the owner mark or lock of the manifest, and the entries kept only for what this placement created) and the `@SuppressWarnings` or narrowing of the two catches in `StageRunner`; no other production file changes. `ChangeSize.java` is restored to its text before #811, not edited.
- **Gate rewrites go in their own commit** (the operator's rule of 2026-12-04): the repair of Deliverable 3 is one commit that contains nothing else, and any file the quality gate rewrites outside this plan's scope during the other deliverables is committed apart from them.
- **No dependency or plugin is added**, and `pom.xml` is not edited.
- **No new hand-written double.** Doubles are EasyMock (CLAUDE.md Code Standards).
- **Where the project analyses its pull requests with Sonar** (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

All points are the findings of the two landing analyses named above, read at the heads those analyses name; the outline re-reads each before it acts.

- OBSERVED: `DecoyPlacement` records a manifest entry before the creation succeeds, and a second `place` or an explicit `sweep` removes the canary files and empty directories of a placement that is still running (the analysis of PLAN-V2-275, findings F1 and F2; the orchestrator re-read F5, F9 and the untouched test of (e), not F1 and F2).
- OBSERVED: `StageRunner.java:192-198` carries two `//` comment lines and a bare `// cui-rewrite:disable InvalidExceptionUsageRecipe` comment before `catch (RuntimeException e)`, and no `@SuppressWarnings` (the analysis of PLAN-V2-279, re-read by the orchestrator at `061a12a6`).
  - verdict: corroborated | checked_at: 061a12a68abf71497ef66b25702ee76819868f3d | by: pm-mcp-core-m2-m4-v2/analyze | rescoped: n/a | evidence: re-read by the orchestrator at 061a12a6 on 2026-12-09 (landings/PLAN-V2-279.md)
- OBSERVED: `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:64` says "an episode ends with its next stamp" and `doc/implementation-watch/runtime-lifecycle.adoc:128` says "the next stamp ends the episode", while `Heartbeat.touch()` (`Heartbeat.java:167-171`) raises `episodes` (the analysis of PLAN-V2-279, re-read by the orchestrator at `061a12a6`).
  - verdict: corroborated | checked_at: 061a12a68abf71497ef66b25702ee76819868f3d | by: pm-mcp-core-m2-m4-v2/analyze | rescoped: n/a | evidence: re-read by the orchestrator at 061a12a6 on 2026-12-09 (landings/PLAN-V2-279.md)
- OBSERVED: `ChangeSize.java:46-49` has its four record components in column 0 at `061a12a6`, and the file's diff against `66f3c5bf` is those four lines (re-read by the orchestrator).
  - verdict: corroborated | checked_at: 061a12a68abf71497ef66b25702ee76819868f3d | by: pm-mcp-core-m2-m4-v2/analyze | rescoped: n/a | evidence: re-read by the orchestrator at 061a12a6 on 2026-12-09 (landings/PLAN-V2-279.md)
- HYPOTHESIS: `doc/specification/timeouts/02-runtime-leases-operator-web.adoc:83` ("the age of the last heartbeat") is ambiguous and still true after the heartbeat change; confirm or refute at that line and `Heartbeat.age()` (verify-at-outline).
- HYPOTHESIS: ADR `runtime-start/020` conflates the labels of question 1 (A) of the 260 plan; confirm or refute at that ADR's decision on the touch against `pm-runtime/doc/developer/runtime-start.adoc` (verify-at-outline).
- HYPOTHESIS: the minors of the 275 landing and the points of Deliverable 1 that the orchestrator did not re-read still stand at the head of `main`; verify-first: the outline re-reads each point and drops what a merge settled, naming the commit.

## Expected Surface

Declared by file (full repo-relative paths):

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/DecoyPlacement.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/DecoyPlacementTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageRunner.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/StageRunnerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/StageWorkerJobsTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-worker/033-the-worker-adapter-is-an-injected-port-without-a-caller-here.adoc`
- OBSERVED: `pm-runtime/doc/adr/runtime-worker/034-the-decoy-placement-writes-only-new-canary-files.adoc`
- OBSERVED: `pm-runtime/doc/adr/runtime-worker/035-the-unsettled-worker-keeps-its-probe-workspace.adoc`
- OBSERVED: `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc`
- OBSERVED: `doc/implementation-watch/runtime-lifecycle.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/Heartbeat.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-start/020-the-sweep-period-is-derived-with-a-tick-between-runs.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ChangeSize.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/ChangeSizeTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/ChangeSizeSchemaParityTest.java`

## Dependencies and Sequencing

- Depends on: PLAN-V2-275, PLAN-V2-279
- Both are shipped (#806, #811). The stage plan that wires the placement Deliverable 1 hardens waits for this plan and names it in its own dependency line.
- Overlaps with: PLAN-V2-276 at class level (`pm-runtime/.../verify/`), decided by the order above; no running plan shares a file with this plan's surface (the gate decides at emit).
- Adjacent to: `JobEnrolmentFixture` (F10) and the manifest-line failure mode (F12), which stay in the 275 landing record (R22).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-284-closeout-of-275-and-the-residue-of-279.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
