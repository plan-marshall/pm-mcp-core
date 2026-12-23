# PLAN-CL-66: The process designer: a unit placed at project level lands as a short landing

status: staged — un-parked by Operator decision (2026-12-11, grilling G1): PLAN-CL-82 builds the short-landing family (`git.land-unit` among it) with its prepare, commit, wait and hold; the unit text of `git.land-unit` stays owed to plan-marshall-mcp

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: process-designer

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-CL-66-process-designer-project-placing.md` and is queued as one row file, `queue/PLAN-CL-66.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-unit.adoc` and `pm-workflow/doc/developer/workflow-plan.adoc`; ADRs in `pm-workflow/doc/adr/workflow-unit/` and `pm-workflow/doc/adr/workflow-plan/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

A unit placed or removed at project level is written to `.marshall/config/` (a recipe's workflow to `.marshall/recipes/`) and landed by one commit through the short landing `git.land-unit`, by the project's landing (`landing.pull-request`, `landing.main`, or left uncommitted with `landing.files`). The short landing itself (the change set per landing variant, the prepare and commit, the wait for the merge, the hold `landing_failed` and its acts) is PLAN-CL-82's (deliverables 1 and 2) and is called here, not rebuilt. This plan builds what is specific to a unit: when a landed unit is in force for a new plan and for a running one, and the glue from a project-level placing decision (PLAN-CL-64) to a short landing of kind `unit`. The short landing's unit text stays owed to plan-marshall-mcp.

## Provenance

- Old `PLAN-V2-69` D9 (project level as a short landing): its in-force rule = deliverable 1; its unit-specific glue = deliverable 2. Its change set per landing variant (the old deliverable 1 of this spec) and its hold of a failed landing (the old deliverable 3) are PLAN-CL-82 deliverables 1 and 2 and left this plan (Operator decision (2026-12-11, grilling G1)).
- Package `process-designer` T5 (project level as a short landing).
- The part of the old text that names `git.land-unit` and the hold `landing_failed`: the instance's unit text is owed to plan-marshall-mcp; the hold is PLAN-CL-82's.

## Deliverables

1. **When a project unit is in force.** A pure verdict over facts passed in (the unit's level, the landing in force, whether the base branch's commit holds the unit, whether a running plan's worktree holds it after its sync): a new plan starts from the base branch and takes a project unit only once it has landed there; a running plan is due to adopt it once its worktree has it, at its next sync with the base branch; with `landing.files` no plan takes it until it is committed; a machine unit is in force from its placing. The verdict reads no git and raises nothing: raising `config_drift` at the phase handshake is owed outside (with the `config_hash` recomputation `PLAN-CL-86` already owes), and the adoption itself is the shipped `PlanInstanceComposer` path. Done when: for each of the three landing variants the verdict names the unit in force for a new plan only after the landing (before it the next level), and due for a running plan only after its sync (fails at `820d9a5c`: no such verdict exists); a `landing.files` unit is never in force for a plan before a commit contains it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The glue from a project-level placing to the unit landing (verify first, tests first R10).** (a) Verify first: read PLAN-CL-82's `ShortLanding` and `ShortLandingWait` at the head of `main` (the kind `unit`, its change set below `.marshall/config/` and `.marshall/recipes/`, its hold `landing_failed` with `retry` only) and PLAN-CL-64's placing decision; say in the progress note what they already cover and build only the rest. (b) From an accepted project-level placing or removal decision of PLAN-CL-64, one landing of kind `unit` handed to `ShortLanding` (one landing per decision, never a batch of units): the unit's text, or its explicit removal, with its confined path (PLAN-CL-63) is passed as the landing's change set under every landing in force and this glue writes no file itself: the prepare writes or removes it in the primary checkout under `landing.files` and leaves it uncommitted there, and in its short-lived worktree under `landing.pull-request` and `landing.main`, where the primary checkout is not written (deliverable 4 (b)); a decision refused by PLAN-CL-64 starts no landing. Listing a landing in flight in the project's running work is not this plan's: PLAN-CL-24 deliverable 2's `RunningWork` lists short landings of all kinds. Done when: a placing and a removal at project level each start exactly one `unit` landing whose change set is the unit's file (fails at `820d9a5c`: no such logic exists); under `landing.pull-request` and `landing.main` the primary checkout is byte-equal before and after and the change set carries the unit's text, under `landing.files` the file is written there; a refused decision and a unit outside the confined directories start none (matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Validation and placing enforce the unit-file size cap the loaders enforce (leftover of PLAN-CL-64, verify first, tests first R10). (a) Verify first: re-read UnitValidation.validate (UnitValidation.java:301-327), UnitPlacement.decide and apply, ProjectUnitLoader.java:275-288 and MachineUnitLoader.java:97-110 at the head of main; say in the progress note what they cover now and build only the rest. (b) validate refuses a text above the byte limit of the level's loader (ProjectUnitLoader.MAX_UNIT_FILE_BYTES, value read once from the unit limits) with the loader's own finding code unit_too_large, before parse, for the project and the machine level, and counts bytes of the UTF-8 encoding; decide and apply never produce an Accepted decision or a write for such a text. (c) The documentation that says validation is exactly as the level loads it names the cap (workflow-unit.adoc, validation section) and one ADR records it (R11).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The git half of a short landing loses, repeats and strands nothing (leftovers of PLAN-CL-82 D1 and D6, `landings/PLAN-CL-82.md` S1 to S4; verify first, tests first R10).** Build this before deliverable 2, which calls it. (a) Verify first: re-read `ShortLandingGitPrimitive`, `ShortLandingGitPort`, `ShortLanding.Request`, `GitOperations.fetch` and `releaseBranchReservation`, `EpicWorktree` at the head of `main`. (b) A unit's change is an explicit value, write this text or remove the file, never a `null` text that means removal: today `unitContent == null` under `landing.files` deletes the file in the primary checkout (`ShortLandingGitPrimitive.java:174-185, 396-397`), so a caller that wrote the unit and passed no text loses it. The prepare writes or removes the unit, as State Catalogue § Short Landings `git-land-<kind>.prepare` says, under every landing in force; the caller writes no file itself. (c) An existing local branch counts as carrying the change only when its content at the set's paths is the requested change and it differs from the present base there (`:279-283` takes any head that differs from the base head, so a branch left behind by a `nothing_to_land` run is pushed as an empty pull request once the base has moved); any other leftover branch is never pushed and never built on. (d) The base is fetched before the start point is read (nothing fetches today, `:336-345`, so `landing.main` with a stale `origin/<base>` is refused on every retry); a failed fetch is `base_unreachable`; `landing.main` never starts from a local base branch, whose unpushed commits it would publish. (e) A short-lived worktree left by a crash is found and cleared by the next prepare of the same landing (today its branch stays checked out and the refusal reads `base_unreachable`); a worktree of another landing is never touched, and a removal failure after a successful push does not hide the push. (f) All paths of a `removal` are checked before the first is deleted; a path below `.git/` is refused `path_outside_set`. (g) A failed commit and a failed worktree add have their own causes, written into § Short Landings with `pull_request_head_mismatch`. (h) PLAN-CL-82 D6(h): a test fails when `EpicWorktree.ensure()` no longer runs the stranded-change guard, and the confinement of its worktree path looks at the file system (a symbolic link at `.marshall/local` or below is refused), not at two constants (`EpicWorktree.java:103-110`). (i) The directory `pm-provider-git/doc/adr/provider-git-primitive/` holds two ADRs numbered 016: the short-landing one takes the next free number and its links follow.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The wait, the hold and the running-work view of a short landing say what is true (leftovers of PLAN-CL-82 D2, `landings/PLAN-CL-82.md` S8 to S11; verify first, tests first R10, R14).** (a) Verify first: re-read `ShortLandingWait`, `ShortLandingStates`, `LandingOutcome`, `InFlightLandingStatePort`, `RunningWork`, `Hold.Cause` and State Catalogue § Holds and § Short Landings at the head of `main`. (b) One name per cause: `Hold.Cause` has `refused_merge`, `refused_push` and `cancelled` (`Hold.java:92-105`), `ShortLandingWait` says `merge_refused` and `push_refused` and folds `cancelled` into `closed`, and the specification sentence PLAN-CL-82 added uses the second spelling; the names of `Hold.Cause` win, the wait and the specification follow, and a test compares the two sets. (c) The observation outranks a refused command: `settle` answers `failed` for `mergeRefused` or `pushRefused` before it looks at the pull request (`ShortLandingWait.java:191-198`), so a pull request observed merged with its commit is held as failed and offers `give_up`; observed `merged` is `landed` whatever the command said. (d) `retry` takes the operator's act: the same head is blocked for an automatic retry and allowed once the operator gives the act (`:229-235` has no such input, so a landing that only timed out can never be retried on its head). (e) A refusal of `ShortLanding` with a refused push becomes the hold `landing_failed`, by one function the caller uses. (f) The in-flight view keeps every landing: `ShortLandingStates` is keyed by project and kind (`:36-69`), so a second `unit` landing overwrites the first and the end of one removes both, and `pullRequest` can bring back a landing that ended in between; each landing has its own identity and every change is atomic. A landing is listed from its prepare until `landed`, `left`, `failed` or `given-up` and not after, so that a project release (PLAN-CL-13) never waits for a landing that waits for the operator; class, port Javadoc and specification say the same. (g) A stall-bounded queue wait ends as `timed_out`: the decision takes the last progress and the bound of `finalize.merge-queue-wait` as values. (h) What the assembly owes is in `doc/plans/owed-outside.adoc`, one row per duty, and in a watch item for short landings: the workspace-scope instances that feed the view and make it survive a restart, the callers, the wait loop, the hold's rendering, the push credential of the git primitive and the `openPullRequest` adapter of `EpicLandingPort`. The code claims none of it as built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **The removal landing deletes a tracked document only while it still is the stored one (leftover of PLAN-CL-61 D1, `landings/PLAN-CL-61.md` M2; verify first, tests first R10, R14).** Build this with deliverable 4. (a) Verify first: re-read `RemovalRequest`, `DocumentsIntake.originals`, `ShortLanding` (the kind `removal`), State Catalogue § Short Landings and the removal rows of `owed-outside.adoc` at the head of `main`. (b) A move hands the short landing the paths alone. An edit the operator makes between the intake and the landing is removed with the file, and the entry holds the older content. The request carries for each path the digest of the stored content; the landing compares it with the file it is about to remove, keeps a file that differs and names it in its outcome, and removes the others. (c) The intake fills the digest from the content it stored. (d) The request is a value nobody persists: a stop after the commit turns the move of a tracked file into a copy. Say so in the guide and in the owed row, which names the caller that starts the landing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer

Done when: a unit text of MAX_UNIT_FILE_BYTES plus one byte validates to a finding unit_too_large for the project target and for the machine target, with no parse and no dry run, and a text of exactly MAX_UNIT_FILE_BYTES passes the check (matched control) (fails at 0231fc817: UnitValidation.validate has no byte check); a placing decision for the oversized text is a refusal, never Accepted, and apply writes no file for it (the directory is byte-equal before and after); a multi-byte text whose character count is below the cap and whose UTF-8 size is above it is refused (the cap is bytes, not characters); the loaders' refusal code and the validation finding carry the same constant (one source, no second literal); (deliverable 4) on a real repository fixture: a unit landing under `landing.files` leaves the requested text in place and removes the file only on an explicit removal; a branch left by a `nothing_to_land` run is not pushed after the base moved; a landing succeeds after the remote base moved without a fetch by the caller, and a failed fetch is `base_unreachable`; a worktree and branch left by a simulated crash do not block the next prepare; the worktree is gone after a rejected push and after a failing apply; a rejected push is never `landed` (deleting the push check makes a test fail); a removal with one bad path deletes nothing; `removal` is decided under `landing.main` and `landing.pull-request`; removing the guard from `ensure()` makes a test fail. Each new behaviour test fails at `0b71cd46a`; (deliverable 5) the causes of the wait and of `Hold.Cause` for `landing_failed` are one set, proved by a test that fails when either side gains or renames one; a refused merge or push beside an observed merge is `landed`; a retry of the failed head is blocked without the operator's act and allowed with it; two `unit` landings of one project are listed side by side and the end of one leaves the other; a pull request reported after the end lists nothing; each of the four end states takes the landing out of the view; a wait without progress past its bound is `timed_out` and one with progress is not; each assembly duty of (h) has its row. Each behaviour test fails at `0b71cd46a`; (deliverable 6) the removal landing names a tracked document edited after the intake in its outcome and does not remove it (fails at `341eb5d7a`: removed, the request carries no digest); an untouched one of the same request is removed (matched control); a request whose every file changed opens no landing; the digest in the request is the one of the stored copy.

Documentation inside the deliverables (R06): the placing section of `workflow-unit.adoc`, one ADR per decision, the Traceability rows (PM-WF-22, PM-WF-16), the package file `process-designer.adoc` deleted when T1 to T6 are built (T7, the routes, stays owed outside), the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end. The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit (`820d9a5c`, `5e1cef34e` or a landing's merge), the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the decision of a placing (PLAN-CL-64), the confinement (PLAN-CL-63), the levels (PLAN-CL-62); the short landing's logic as PLAN-CL-82 landed it, beyond the repairs of deliverables 4 and 5; the listing of a short landing in flight in the project's running work (PLAN-CL-24 deliverable 2, `RunningWork`, all kinds).
- **Owed outside (plan-marshall-mcp):** the unit text of the compiled sub-workflow `git-land-unit` (state catalogue 18), its routes and wiring; the registration of any primitive it needs; the raise of `config_drift` at the phase handshake from deliverable 1's verdict (with `PLAN-CL-86`'s owed `config_hash` recomputation).
- Operator decision (2026-12-11, grilling G1): the plan is un-parked to `staged`, builds on PLAN-CL-64 and PLAN-CL-82, and is cut to the in-force rule plus the unit-specific glue PLAN-CL-82 does not cover.
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 3, I15): the clause "list the short landing in running work" is dropped; PLAN-CL-24 deliverable 2's `RunningWork` lists short landings of all kinds.
- Orchestrator (2026-12-11, grilling pass 4, G-19, ~75 %): deliverable 1 is a pure in-force verdict over passed-in facts; the raise of `config_drift` at the handshake is owed outside.
- Orchestrator (2026-12-23, PLAN-CL-61 landing, `landings/PLAN-CL-61.md` M2; standing rule for leftovers of 2026-12-13): deliverable 6 is the tracked half of a documents move. It changes the short landing deliverables 4 and 5 repair, so it is built with them.
- Orchestrator (2026-12-22, PLAN-CL-82 landing, `landings/PLAN-CL-82.md`): deliverables 4 and 5 repair the short landing this plan calls. Build order: 4, 5, then 1 to 3. The prepare is the one writer of a unit, as State Catalogue § Short Landings says; this replaces the half of G-2 below in which deliverable 2 writes the primary checkout under `landing.files` (~85 %).
- Orchestrator (2026-12-11, grilling pass 4, G-2, ~75 %): deliverable 2 writes the primary checkout only under `landing.files`; under `landing.pull-request` and `landing.main` it passes the unit's text as the change set, and `PLAN-CL-82`'s prepare writes it in the short-lived worktree.
- ADR rule (R11): the next free number of each directory at outline time.
- No dependency or plugin is added; no audit record is written by a placing.

## Claim Labels

- OBSERVED (at `820d9a5c`): no class implements a short landing or a `git-land-<kind>` state; no code names `landing_failed` (`pm-*/src/main` has none); the specification defines both (`doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc:113-150`, `01-conventions-generic-conditions.adoc:281`). PLAN-CL-82 builds them (`ShortLanding`, `ShortLandingWait`); re-read at the head of `main`. Re-grounded 2026-12-23 at `341eb5d7a` (cleanup): contradicted — `ShortLanding` and `ShortLandingWait` with `landing_failed` landed with PLAN-CL-82 (`0b71cd46a`); deliverables 4 and 5 repair them.
  - verdict: contradicted | checked_at: 341eb5d7ae9ef8affc540c1be2ff2a56daaf6500 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: wf/land/ShortLanding, ShortLandingWait (:37 landing_failed) exist (0b71cd46a)
- OBSERVED: the specification's prepare of a short landing writes the unit in the primary checkout only for `landing.files` and otherwise prepares in a short-lived worktree of the base branch (`doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`, state `git-land-<kind>.prepare`).
  - verdict: corroborated | checked_at: 341eb5d7ae9ef8affc540c1be2ff2a56daaf6500 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: state-catalogue/18 :129
- HYPOTHESIS: the engine side of D9 left here is a pure in-force function plus the glue from a placing decision to a `unit` landing. Verify-first: read the specification's item 5 of Designing a Process, `PlanInstanceComposer`'s `config_drift` path and PLAN-CL-82's landing at the head of `main`; reduce deliverable 2 to what PLAN-CL-82 does not build.
  - verdict: corroborated | checked_at: 341eb5d7ae9ef8affc540c1be2ff2a56daaf6500 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: no in-force function or placing->landing glue; ShortLanding has no caller

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/RunningWork.java` [deliverable 5(f); added by the cleanup of 2026-12-23]
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitInForce.java` (new) — deliverable 1
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProjectUnitLanding.java` (new) — deliverable 2
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java` — `config_drift` and `config_adopted`, read
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitInForceTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/ProjectUnitLandingTest.java` (new)
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc` — the placing section
- OBSERVED: `doc/plans/process-designer.adoc` — deleted when T1 to T6 are built
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append] — only where the outline finds a record owed
- HYPOTHESIS: `doc/log-messages/pm-workflow.adoc` [append] — the generated listing of the module's log messages, regenerated by the holder test (R12), only with a record
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitValidation.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitPlacement.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitValidationTest.java` [append]
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitPlacementTest.java` [append]
- OBSERVED: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitive.java`
- OBSERVED: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/EpicWorktree.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitiveTest.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/EpicWorktreeTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/ShortLandingGitPort.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/ShortLandingKind.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingTest.java`
- OBSERVED: `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`
- OBSERVED: `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/016-the-short-landing-git-half-is-one-primitive.adoc`
- OBSERVED: `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLandingWait.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLandingStates.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/InFlightLandingStatePort.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingWaitTest.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-land.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-land/002-a-short-landing-is-one-pull-request-from-a-short-lived-worktree.adoc`
- OBSERVED: `doc/implementation-watch/phase-workflows.adoc` [append]
- OBSERVED: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/RemovalRequest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/entry/DocumentsIntake.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/entry/DocumentsIntakeTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLanding.java`

## Dependencies and Sequencing

- Depends on: PLAN-CL-64, PLAN-CL-82
- Waits outside this epic: the unit text of `git.land-unit` (plan-marshall-mcp); the engine logic does not block on it.
- Sequencing: runs after PLAN-CL-64 (the placing decision it lands) and PLAN-CL-82 (the short landing it calls); builds on PLAN-CL-62 (levels) through PLAN-CL-64. PLAN-CL-24 lists the `unit` landing in flight in the running work (I15); no edge.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-66-process-designer-project-placing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
