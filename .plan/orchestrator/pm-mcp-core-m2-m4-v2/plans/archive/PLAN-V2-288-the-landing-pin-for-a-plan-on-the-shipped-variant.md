# PLAN-V2-288: The latent layer-3 major of PLAN-V2-286: the landing pin is blind to a plan on the shipped default variant

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
origin: the landing of PLAN-V2-286 (#829, `13a11420`, 2026-12-10; record `landings/PLAN-V2-286.md`, finding L3-1, which carries the Open Defect of the 283 landing). A latent layer-3 major the orchestrator reported in the turn it recorded it; staged on the operator's word of 2026-12-10 ("as recommended", continue and emit).
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-288-the-landing-pin-for-a-plan-on-the-shipped-variant.md` and is queued as one row file, `queue/PLAN-V2-288.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: the fix is proved by a test that fails first; R12: a log record only if the deliverable needs one.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/adr/workflow-plan/021-the-landing-variant-is-checked-where-the-composition-binds-it.adoc` and `pm-workflow/doc/developer/` of the package `workflow.plan` if it exists; layout: workstream WS-06.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

One latent layer-3 major, one deliverable, and the statements about it. **The landing pin gives no answer for a plan on the shipped default variant, so the immunity of ADR 021 does not hold for it.** `PlanInstanceComposer.previousLandingVariant` returns the variant its plan unit calls, a composed file calls, or the finalize phase merged without a call (`PlanInstanceComposer.java:502-516`); `mergedLandingVariant` skips the shipped variant (`:547-548`), because a phase that holds the shipped `finalize.*` steps is also the unmerged shape, and the merge refuses a phase that declares a step state of a supplied variant a second time (`LandingStepComposition.java:147-149`, `:178-181`). PLAN-V2-286 D2 built that as a documented skip and reported the defect refuted: the CAUSE named by the 283 landing (a phase holds the shipped steps only if merged) is refuted by `state-catalogue/04-plan-finalize-terminal.adoc:160-166`, but the EFFECT stands: a previous version bound to `landing.pull-request` by the phase's own steps, with no landing call in the plan unit or the composed files, and an immune event (a waiver, an outline) whose facts carry `landing.main` at the project or machine level, leave `previousLandingVariant` empty, `landingImmuneFacts` returns the facts unchanged and the landing axis rebinds from `pull-request` to `main` mid-plan, which ADR 021's immunity forbids. The effect is inert today because `LandingStepComposition.merge` (`LandingStepComposition.java:91`) has no caller in any `src/main`; the ADR's new bullet and the lane's landing message say the defect is refuted, which the leaf's reading and the orchestrator's re-read do not bear out. **No change outside the pin and its statements; every suite that passes today passes with the same test count per class, except the tests this plan adds.**

## Deliverables

One deliverable, one pull request, one commit per concern. It re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The pin finds the variant of a plan on the shipped default, or the limit is stated true and tripwired (landing 286 L3-1; tests first, R10).** (a) Verify first, at the head of `main`: read `PlanInstanceComposer` (`:257`, `:498-557`), `PlanInstanceHeader`, `LandingStepComposition` (`merge`, `holdsLandingSteps`, `stepStates`, the pruned records) and `PlanFixtures` (`:727-768`), and say in the progress note whether the composed header or the plan unit carries a signal that tells a plan bound to the shipped variant from a plan that is bound to none (the leaf did not settle whether the header's `plan_default` pruned records distinguish a merged-shipped plan from an unmerged one), and who calls `LandingStepComposition.merge` today. (b) If such a signal exists or can be recorded where the composition binds the variant (the header of the version, written when the variant is bound), `previousLandingVariant` reads it, so a plan on `landing.pull-request` keeps it at each of the seven immune events when the project or machine variant changes afterwards; the test is built on a fixture the composition can produce (a plan composed with the shipped variant, then an immune event whose facts carry `landing.main`), and fails at the head (a failing run id). (c) If no such signal can be built without the merge having a caller, the skip stays, but ADR 021 and the Javadoc of `mergedLandingVariant` say what is true: the effect is NOT refuted, the plan on the shipped default is unpinned, the condition under which it becomes live (a production caller of `LandingStepComposition.merge`), and a test fails when that caller appears without the pin reading a signal (a tripwire that names this plan), so the defect cannot become live unseen. (d) The called-variant control (`PlanInstanceComposerTest:1965`) and the pin test of PLAN-V2-286 (`landingImmuneKeepsTheFactsWhenThePhaseHoldsOnlyTheShippedSteps`, `:1964-1982`) stay and pass unchanged.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the analysis read `13a11420`; drop what a merge since then settled and name the commit).
- D1: (a) the verify-first note names whether a signal exists and who calls `merge`; (b) or (c) is built accordingly: either a plan on the shipped default is pinned to the variant it was composed with at an immune event, shown by a test on a fixture the composition can produce that fails at the head (a failing run id), or ADR 021 and the Javadoc say the effect is not refuted and a tripwire test fails when `merge` gets a production caller; (d) the two existing pin tests pass unchanged.
- **No claim that outruns the evidence:** a Done-when met by form (a fixture the composition cannot produce, a tripwire that cannot fail) and not by a failing run is reported as met by form; the words "the defect is refuted" appear nowhere unless the effect is shown unreachable.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **No behaviour change for a plan that already holds a landing call or a merged non-shipped variant.** The pin reads what it read before for those shapes.
- **ADR 021's immunity is not weakened.** The landing axis does not rebind at an immune event for a plan whose variant was bound.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Residue Carried (not deliverables; the minors of the landing)

Fixed in the same pull request only where the file is already open for D1 and the change is one line with its test; otherwise left in the landing record `landings/PLAN-V2-286.md`.

- 286 L2-1 (control 2 `shouldKeepALockHoldOverAnUnreadableStoredBaseline` is vacuous and the withheld branch of the guard has no test), L2-2 (the "for that operation only" statements of `GitMetadataGuard:115,582`, `runtime-job.adoc:462` and ADR 027 outrun the code), L2-3 (no guard-level interrupt test), L3-2 (a lost advance leaves a stale baseline, undocumented): these belong to `pm-runtime` and stay in the landing record unless a later plan opens `GitMetadataGuard`.
- 278 L3-2 (`GitMetadataDigest.java:762-783`, a `~user` include) and L3-3 (`GitConfigurationListing.java:273`, `catch (RuntimeException)`): still present, files untouched.

## Claim Labels

All points are the findings of the landing analysis of PLAN-V2-286 and of the 283 landing; the outline re-reads each before it acts. The orchestrator re-read the pin and the merge caller on 2026-12-10.

- OBSERVED: `mergedLandingVariant` skips the shipped variant (`PlanInstanceComposer.java:547-548`) and `previousLandingVariant` reads only a call in the plan unit, a call in a composed file, or the merged phase (`:502-516`); re-read at `origin/main`.
- OBSERVED: `LandingStepComposition.merge` is defined at `LandingStepComposition.java:91` and `git grep` finds no caller in any `src/main` of the repository.
- OBSERVED: the specification declares `finalize.push-barrier` a `call` state of `phase-6-finalize` itself (`doc/specification/state-catalogue/04-plan-finalize-terminal.adoc:160-166`) and the merge refuses a phase that declares a step state of a supplied variant a second time.
- HYPOTHESIS: the composed header or the plan unit can carry the bound landing variant of the version without a second source of truth; the leaf's open question was whether the header's pruned `plan_default` records (`PlanInstanceComposer.java:257`) already distinguish the shapes (verify-at-outline).
- HYPOTHESIS: the assembly `plan-marshall-mcp` is the production caller that will wire `merge`; whether a caller exists there is not readable in this repository.
- Verify-first clause: the outline reads the composer, the header, the merge and the fixtures at the head of `main` before it chooses between D1(b) and D1(c); a refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/LandingStepComposition.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceHeader.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanFixtures.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/plan/LandingStepCompositionTest.java`, `pm-workflow/doc/adr/workflow-plan/021-the-landing-variant-is-checked-where-the-composition-binds-it.adoc`.

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`. No `pom.xml`, no shipped `.properties` or `.schema.json` change.

## Dependencies and Sequencing

- Depends on: PLAN-V2-286, PLAN-V2-283
- Both are shipped (#829, #812). The plan is independent of the other staged plans; the gate decides the overlap at emit.
- Not here: the sink's project-level hold of the git-metadata guard (the assembly's change sink in `plan-marshall-mcp`), the wiring of `LandingStepComposition.merge` itself.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-288-the-landing-pin-for-a-plan-on-the-shipped-variant.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
