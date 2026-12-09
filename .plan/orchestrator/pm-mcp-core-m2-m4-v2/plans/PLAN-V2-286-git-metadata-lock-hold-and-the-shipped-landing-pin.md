# PLAN-V2-286: The two layer-3 majors of 2026-12-09: the git-metadata lock hold that no advance can clear, and the landing pin that skips the shipped variant

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
origin: the landing of PLAN-V2-278 (#818, `946da3fa`, 2026-12-09; record `landings/PLAN-V2-278.md`, finding L3-1 with the spec defect L1-1) and the landing of PLAN-V2-283 (#812, `22de2da5`; record `landings/PLAN-V2-283.md`, finding L3-1, the Open Defect of `epic.md`). Both are layer-3 majors the orchestrator reported in the turn it recorded them; staged on the operator's word of 2026-12-09 ("Stage one plan for both").
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-286-git-metadata-lock-hold-and-the-shipped-landing-pin.md` and is queued as one row file, `queue/PLAN-V2-286.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: both fixes are proved by a test that fails first; R12: a log record is added only if D1 needs one; R13 and R16 because the guard is a security boundary of the daemon.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-job.adoc` and the ADR `pm-runtime/doc/adr/runtime-job/027-the-advance-takes-only-what-the-job-derives.adoc` for D1; `pm-workflow/doc/adr/workflow-plan/021-the-landing-variant-is-checked-where-the-composition-binds-it.adoc` for D2; layout: workstream WS-06.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-security`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Two layer-3 majors of two landings, one deliverable each. **(1) A lock the guard could not take holds the project until the operator rebaselines, and nothing short of that can clear it.** `GitMetadataGuard.locked` adds the key to `lockNotTaken` when the baseline store's lock times out (`GitMetadataGuard.java:573-581`); `verify` then answers `Changed(unreadable)` for every comparison (`:194`); only `write()` removes the key (`:556-558`); the spec of PLAN-V2-278 said the next advance clears it, but an advance runs only after a git job whose pre-check read `Unchanged` (`SubprocessJobRunner.java:602-607`, `:2022-2033`), and the hold makes that pre-check refuse every git job, so the clearing rule cannot fire. An LLM spawn calls `record` (`SubprocessJobRunner.java:1364`), which over a readable stored baseline writes nothing and clears nothing; the worker-end `verify` reports `Changed(unreadable)` on each LLM job end while the hold stands. The lane's test passes because it calls `guard.advance` directly, without the pre-check production puts in front of it. The failure is closed (availability, not a bypass), but PLAN-V2-278's title promised no sticky hold. **(2) The landing pin skips the shipped variant.** `PlanInstanceComposer.mergedLandingVariant` returns `Optional.empty()` for the shipped default `landing.pull-request` (`PlanInstanceComposer.java:530-545`), so for a plan merged with the default variant the pin falls back to the facts' variant and the landing axis can rebind at any of the seven immune events; ADR 021's immunity stays inert for the default case once the merge is wired. The skip's stated premise contradicts the merge's own refusals (`LandingStepComposition.java:147-149,178-181`), unless the shipped variant is never supplied as a sub-unit and the assembly's real `phase-6-finalize` declares those states itself, which is not readable in this repository. **No change outside the two defects; every suite that passes today passes with the same test count per class, except the tests this plan adds.**

## Deliverables

Two deliverables, one pull request each, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **A hold of a lock that was not taken ends without the operator, and the test goes through the pre-check (landing 278 L3-1 with L1-1; tests first, R10).** (a) The key in `lockNotTaken` is removed by the next operation that obtains the store lock and reads a consistent stored state (a `record` of an LLM spawn is the one that runs while git jobs are refused); the outline picks the exact point, and the shape is chosen so that the project is still never compared against a state the store may not hold: an unreadable stored baseline, a withheld one and a lock that is still not obtainable keep the hold. (b) A drain interrupt during the lock wait (`GitMetadataBaselineStore.awaitLock:179-181`, wrapped at `:139-140`, taken by the guard as the sticky `unwritten` path at `GitMetadataGuard:579-581`) is a lock not taken and retried, not a permanent in-memory hold until restart; the outline confirms the path first. (c) The tests: the sequence "lock not taken, `verify` answers `Changed(unreadable)`, a later `record` obtains the lock, `verify` answers as the stored baseline says" fails at the head and passes after the fix, and runs through the guard's `verify` pre-check, not through `guard.advance` called directly (the lane's `WriteTheKeyByTheNextAdvance` test is the shape to replace or amend); matched controls: a lock that stays untaken keeps the hold, an unreadable stored baseline keeps it, a tree that changed while held is still `Changed` after the hold ends. (d) The statements are true: ADR 027 of `runtime-job`, `runtime-job.adoc` and `package-info.java` of `runtime.job` say what the code does (the "holds one operation instead of the project" sentence of the lane's amendment outruns the code today; the 10 s bound expiry is proved at the store level only, say so or add the guard-level test).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The landing pin finds a plan merged with the shipped variant, or the skip is shown to be right (landing 283 L3-1; tests first, R10).** (a) Verify first, at the head of `main`: read the merge's refusals (`LandingStepComposition.java:147-149,178-181`), the skip (`PlanInstanceComposer.java:530-545`) and `PlanFacts.java:535`, and say in the progress note whether a phase holds the shipped variant's `finalize.*` steps only if it was merged (the leaf read 55-60% for a defect; the orchestrator re-read the code and the refusals, not the premise about the assembly). (b) If it does, `mergedLandingVariant` finds the shipped variant too, so a plan merged with `landing.pull-request` keeps it at each of the seven immune events when the project or machine variant changes afterwards; the test is built on a fixture shape the merge can produce, not on `PlanFixtures.unmergedLandingVersion` (`:727-741`), which declares the shipped variant's own `finalize.push-barrier` and which the merge would refuse as declared twice. (c) If the premise holds (the shipped variant is never supplied as a sub-unit and the assembly's `phase-6-finalize` declares the states itself), the skip stays, its Javadoc and ADR 021 of `workflow-plan` say why with the evidence, a test pins the reading that the plan's own declaration is not a merge, and the Open Defect is reported refuted in the landing message with the evidence. (d) The called-variant control (`PlanInstanceComposerTest:1965`) stays unchanged.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the analyses read `946da3fa` and `22de2da5`; drop what a merge since then settled and name the commit).
- D1: (a) after a lock that was not taken, a later `record` that obtains the lock over a readable, non-withheld stored baseline ends the hold, shown by a test that fails at the head (a failing run id) and goes through the pre-check `verify`; (b) an interrupt during the lock wait is retried, not sticky, shown by a test that fails at the head; (c) the three matched controls hold, each able to fail when the clearing is made unconditional; (d) the ADR, `runtime-job.adoc` and `package-info` statements read as the code behaves, and a Done-when the lane could not build is reported not built.
- D2: (a) the verify-first note names whether the premise holds, with the lines read; (b) or (c) is built accordingly: either the pin returns the shipped variant for a plan merged with it (a test that fails at the head, on a fixture the merge can produce) or the skip is documented and pinned and the defect reported refuted; (d) the called-variant control passes unchanged.
- **No claim that outruns the evidence:** a Done-when met by form (a test that calls `advance` directly, a fixture the merge refuses) and not by a failing run is reported as met by form.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **The guard stays fail-closed.** A project is never compared against a baseline the store may not hold; no change ends a hold while the store is unreadable, withheld or the lock still cannot be taken. No change makes `verify` answer `Unchanged` for a tree whose digest differs from the stored baseline.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Residue Carried (not deliverables; the minors of the two landings)

Fixed in the same pull request only where the file is already open for D1 or D2 and the change is one line with its test; otherwise left in the landing record.

- 278 L3-2: `GitMetadataDigest.expandHome` and `resolveInclude` (`:762-783`) expand only `~` and `~/` with the JVM's `user.home`; a value `~user/x` falls to a path under the including file's directory; treating any value starting with `~` other than `~/` as unresolvable is the fix.
- 278 L3-3: `GitConfigurationListing.java:273` catches `RuntimeException` around `Path.of` under a rewrite-disable comment; `InvalidPathException` is the type.
- 278 L2-2 (a log record for "git not on `PATH`"), L2-1 (a row-bound test that fails when the check moves after the loop) and L2-3 (an end-to-end test that a `GIT_*` variable of the daemon does not reach the child).
- 283 L3-3 (the `JobLog` ordering contract has no Javadoc), L3-4 (`LandingStepComposition.java:190-197` has no main description).

## Claim Labels

All points are the findings of the landing analyses of PLAN-V2-278 and PLAN-V2-283; the outline re-reads each before it acts.

- OBSERVED: `GitMetadataGuard.verify` answers `unreadable()` for a key in `lockNotTaken` (`:194`), `write()` is the only remover (`:556-558`), `record` over a readable baseline returns without writing (`:170-172`), a git target whose `verify` reads `Changed` is refused before launch (`SubprocessJobRunner.java:602-607`) and `advanceGitMetadata` runs only after a launched job that succeeded (`:2008-2035`); all re-read by the orchestrator at `946da3fa`.
- HYPOTHESIS: an LLM spawn's `record` is the operation that runs while git jobs are refused, so it is the one that must end the hold; confirm at `SubprocessJobRunner.java:1364` and `:2012` (verify-at-outline).
- HYPOTHESIS: an interrupt during the lock wait ends as a sticky `unwritten` hold (`GitMetadataBaselineStore.java:139-140,179-181`, `GitMetadataGuard.java:579-581`); the leaf's reading, not re-read.
- OBSERVED: `mergedLandingVariant` returns `Optional.empty()` for the shipped variant (`PlanInstanceComposer.java:530-545`), the merge refuses a phase that already declares a step state of a supplied variant (`LandingStepComposition.java:147-149,178-181`); re-read by the orchestrator at `22de2da5`.
- HYPOTHESIS (55-60%): the shipped variant is not supplied as a sub-unit and the assembly's real `phase-6-finalize` declares the states itself, which would make the skip right; not readable in this repository (verify-at-outline).
- Verify-first clause: the outline reads the guard, the store and `SubprocessJobRunner` at the head of `main` before it chooses the point where the hold ends, and `PlanInstanceComposer`, `LandingStepComposition` and `PlanFixtures` before it chooses between D2(b) and D2(c).

## Expected Surface

Declared by file.

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/GitMetadataGuard.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/GitMetadataGuardTest.java`, `pm-core/src/main/java/de/planmarshall/core/store/GitMetadataBaselineStore.java`, `pm-core/src/test/java/de/planmarshall/core/store/GitMetadataBaselineLockTest.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/package-info.java`, `pm-runtime/doc/developer/runtime-job.adoc`, `pm-runtime/doc/adr/runtime-job/027-the-advance-takes-only-what-the-job-derives.adoc`.
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/LandingStepComposition.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanFixtures.java`, `pm-workflow/doc/adr/workflow-plan/021-the-landing-variant-is-checked-where-the-composition-binds-it.adoc`.

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`. No `pom.xml`, no shipped `.properties` or `.schema.json` change. The residue files (`GitMetadataDigest.java`, `GitConfigurationListing.java`, `JobLog.java`) are touched only for the one-line items above.

## Dependencies and Sequencing

- Depends on: PLAN-V2-278, PLAN-V2-283
- Both are shipped (#818, #812). The plan is independent of the running plans PLAN-V2-276 and PLAN-V2-285; the gate decides the overlap at emit.
- Not here: the `includeIf` evaluation (fail-closed by design), the include fan-out bound (L3-4 of the 278 landing), the FIFO window of the opens (stated in the ADR).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-286-git-metadata-lock-hold-and-the-shipped-landing-pin.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
