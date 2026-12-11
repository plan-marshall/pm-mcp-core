# PLAN-CL-82: The short landings, the create-scope write sequence and the level-1 ingestion validator

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: none (the short-landing family and the write order of `start.create-scope` have no package; the validator stages 1, 3, 4 and 5 are the "Left out" of `start-source-intake` and `job-runtime` item 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-82-short-landings-and-create-scope-sequence.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It un-parks the dependency of `PLAN-CL-60`, `PLAN-CL-61` and `PLAN-CL-66` on a builder of the short-landing family.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20, R24. (R10: each rule is proved by a test that fails first; R12: a refused landing, a repaired crash window and a neutralised ingestion each log a record where the outline finds one owed; R14: the create-scope order survives a crash between any two writes; R24: the unit text and the registrations are listed as owed.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc` (the short-landing git primitive) with its ADR directory `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/`, `pm-workflow/doc/developer/workflow-land.adoc` (new), `pm-workflow/doc/developer/workflow-start.adoc` (new), `pm-runtime/doc/developer/runtime-ingest.adoc`; ADR directories `pm-workflow/doc/adr/workflow-land/`, `pm-workflow/doc/adr/workflow-start/` and `pm-runtime/doc/adr/runtime-ingest/` (next free number of each at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and, for deliverable 2, `cui-logging`; say in the first progress note which you read.

## Objective

Three things that other plans of the epic wait on are built here, once each. The short landings `git.land-removal`, `git.land-unit` and `git.land-setup` commit a project-level change by the project's landing in force and hold a failed landing; `PLAN-CL-60`, `-61` and `-66` call them and build none of them. The write order of `start.create-scope` (scope, then source move, then the capture ref of a `local_changes` plan, then the epic row, then the lesson claim, then the entry's deletion) is specified with its crash windows and only the entry's move exists. The level-1 ingestion validator is built for its stage 2 in refusing mode alone. This plan builds the in-repository logic of the three, once each (the git half of a short landing as a `pm-provider-git` primitive, its decisions and sequence in `pm-workflow`), and builds no unit text and registers no primitive.

## Provenance

- New work, no old deliverable: `PLAN-CL-60`, `-61` and `-66` recorded the short-landing family as unowned before this plan was staged; the write order of `start.create-scope` is named in `PLAN-CL-59` (its re-checks) and `PLAN-CL-60` (the claim) and written by none; the validator's other stages are named in `PLAN-CL-57` as a hypothesis.
- Deliverables 1 and 2: State Catalogue § Short Landings (`git-land-<kind>.prepare`, `.commit`, `.await-merge`, `.failed`, `.landed`, `.left`, `.given-up`); `PM-WATCH-PHASE-101` (the delivery half is `PLAN-CL-81`'s); the hold `landing_failed`.
- Deliverable 3: Store Schemas § Writes Outside the Scope (`start.create-scope`), Runtime Lifecycle § Per-Project Recovery (cross-scope reconciliation), State Catalogue § Starting from the Clients; `PM-WATCH-STORE-42`.
- Deliverables 4 and 5: Job Runtime § Level-1 Ingestion Validator (five stages) and the table of hidden characters; `PM-WATCH-JOB-27` and `-29`.
- Owed outside: see Standing Constraints.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The short landing's prepare and commit: the git primitive and the decision sequence (tests first, R10).** (a) Verify first: read State Catalogue § Short Landings, `StagingSets` (the `WORKSPACE` scope), `GitResolveMessagePrimitive` (the call sites `LAND_REMOVAL`, `LAND_UNIT`, `LAND_SETUP`), `GitStageAndCommitPrimitive`, the project's `landing` key (`EffectiveConfigKeys`), `GitOperations.worktreeAdd`, `commit`, `push`, the landing types of `PLAN-CL-84` (`LandingOutcome`) and, where it has landed, the merge dispatch of `PLAN-CL-55`; say in the progress note which of them have landed. (b) The git half is a `pm-provider-git` primitive (`de.planmarshall.provider.git.primitive`, name at the outline): it prepares a short-lived worktree of the base branch, copies the kind's change set into it (the set of `git.land-setup` is the files the setup wrote, of `git.land-unit` the unit's files below `.marshall/config/` and `.marshall/recipes/`, of `git.land-removal` the removed documents), stages them by the kind's staging set (never `git add -A`), commits with the message the call site resolves and pushes a branch, and removes the worktree on every exit; it is tested on a real repository fixture in `pm-provider-git`. (c) `ShortLanding` in `pm-workflow` (`workflow.land`) keeps the decisions and the sequence, pure over a `pm-core` port that the git primitive serves (wired by the assembly) and tested with EasyMock: for a kind (`removal`, `unit`, `setup`) and the project's landing in force, `landing.files` leaves the change uncommitted in the primary checkout (`left`, no commit, no pull request), `landing.main` asks the port to commit and push onto the base branch, `landing.pull-request` asks it to prepare, copy, stage, commit and push a branch and then opens one pull request through a port; a refusal names its cause (`nothing_to_land`, `path_outside_set`, `base_unreachable`). For the kind `removal`, `ShortLanding` accepts the removal request value that `PLAN-CL-61` fills: a `pm-core` value this deliverable declares (name and package at outline). The `LifecycleGate` call of its prepare is added by `PLAN-CL-13`, not here. (d) Tests: in `pm-provider-git`, each kind's change set staged and committed on a real repository fixture, a path outside the kind's set refused, the worktree gone after a failure; in `pm-workflow`, each kind under each landing in force decided as stated, an empty change set refused `nothing_to_land`, a removal request value accepted (EasyMock on the port); each fails at `d9f4aa11` (no class exists).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The wait for the merge, the outcomes and the hold (tests first, R10, R14).** `ShortLandingWait` carries the landing from the opened pull request to its end: a merge through a port this plan declares for `merge.dispatch` (the real dispatch is `PLAN-CL-55`'s and is wired by the caller, never copied here; the tests drive the port with EasyMock; a queue wait bounded by stall as a no-verdict `timed_out`), the end stamped by `LandingOutcome` of `PLAN-CL-84` from the observed pull-request state only, and the exits `landed`, `failed`, `left` and `given-up`. A failed landing (`ejected`, `closed`, `timed_out`, a refused merge, a push refused) shows as the hold `landing_failed` with its cause and the acts `retry` (back to prepare, a new worktree, never the old one) and, for `removal` and `setup`, `give_up` (the files stay tracked in git, or the changes stay uncommitted in the primary checkout, and the landing ends `given-up` without a commit); a `unit` landing offers `retry` only. A retry of a head that failed lands nothing until the head changes or the act is given. The in-flight landing state (the project, the kind, the state and the pull request where one is open) is exposed through a `core.spi` port this deliverable declares and `pm-workflow` implements; `PLAN-CL-24`'s `RunningWork` reads it to list short landings of all kinds, and `PLAN-CL-13`'s release may observe a running landing through it. Tests: the in-flight state listed from prepare until `landed`, `left`, `failed` or `given-up` and not after, the four outcomes mapped, a merge command that returns success while the pull request is open not `landed`, retry opening no second pull request while one is open, `give_up` refused for `unit`, a crash between the push and the pull request opened resumed by reading the provider (one pull request); each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The write order of `start.create-scope` and its recovery (tests first, R10, R14).** (a) Verify first: read the `start.create-scope` entry of Store Schemas § Writes Outside the Scope, State Catalogue § Starting from the Clients, `PendingEntryCreation.move` and `finish`, `OrderedWrite`, `CrossScopeReconciler`, `CrossScopeReconciliationStep` (the reconcilers are given and none is implemented), `LessonStore.claim` (its shipped refusals `RETIRED`, `CLAIMED`, a resolution that is not `Found`), `EpicQueueStore` (`PLAN-CL-05`), the re-checks and the `overrides.json` base-branch write of `PLAN-CL-59`, and the end of a claim of `PLAN-CL-60`; say in the note which have landed. (b) `CreateScopeSequence` runs the order as an `OrderedWrite`: the re-checks first (refuse before any write), then the new scope (authoritative), with `PLAN-CL-59` deliverable 3's base-branch write into `overrides.json` called as a create target of the new scope for a `pr` start (I14), then the entry's source directory and transcript moved into it, then, for a plan from `local_changes`, the capture ref `refs/pm-mcp/captures/<plan_id>` written through a git port (`pm-core`, EasyMock in the tests; its adapter wired by the assembly), then, for an entry that came from an epic row, the epic queue row set `running` with `started_at` under the epic lock, then the lesson claim of a lesson-sourced start through the shipped `LessonStore.claim` and its refusals as they are (no refusal state is added; a refusal at this step is recorded, never overridden), then the entry's deletion. Three `CrossScopeReconciler`s derive the later writes from the scope after a crash: `CaptureRefReconciler` (a `local_changes` plan whose capture ref is missing gets it written from the captured changes in its scope), `EpicRowStartedReconciler` (a plan whose `origin.epic_id` and row are set while the row is not `running` gets the row set; it is the single owner of the start-crash epic-row recovery, `PLAN-CL-12` builds none) and `LessonClaimReconciler` (a lesson-sourced plan without its claim claims the lesson; a lesson claimed by another plan is left and recorded, never taken); each applies a write only where the derived store does not show it and reports it as `Reconciliation`. An entry left after a crash that has a scope is completed (the deletion), one without a scope is not touched. Tests: a stop after each of the six writes (`OrderedWrite`'s hook) with the startup reconciliation then yielding the same end state as an uninterrupted run, the capture ref of a `local_changes` plan restored by `CaptureRefReconciler` (EasyMock on the git port), the base branch of a `pr` start in `overrides.json` after creation, a lesson claimed elsewhere not taken, two reconciliations in a row changing nothing the second time; each fails at `d9f4aa11`. The unit's own record `mcp/status.json` and the primitive registration are owed outside.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. **The level-1 validator: Unicode and bounds (tests first, R10).** (a) Verify first: read Job Runtime § Level-1 Ingestion Validator (the five stages and the table of hidden characters), `IngestionValidator` (stage 2 in refusing mode only), `PM-WATCH-JOB-27`, `-29`, and `HiddenCharacters` of `PLAN-CL-81` (`core/text/`, the table's single owner, a dependency of this plan); this deliverable consumes it and builds no table of its own. (b) Stage 1 as `UnicodeStage` over the input once, before any other stage: NFC normalisation, removal of the hidden characters of the table, and a change report (the kinds and counts of what was removed and the positions in the original text), the text of the later stages being the cleaned text; a source that contained a hidden character is marked in the report and the verdict carries it. Stage 3 as `BoundsStage`: the compiled bounds of size, line count, line length and nesting, each refusing with the bound it broke. The stages are composed by the validator in the order of the specification; stage 2 keeps its refusing mode in this deliverable. Tests: each class of the table removed with its position, text with and without a hidden character giving the same later-stage verdict (the matched control), a bound broken at each limit and the limit itself admitted, stage order proved (a hidden character inside a markup the stage 2 would flag is removed before stage 2 reads it); each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The level-1 validator: cleaning mode, the rule table and the spotlighting, and the statements (tests first, R10).** Stage 2 gains its cleaning mode beside the refusing one: markup outside the allowlist is neutralised (not refused), `<details>` blocks and a footer are removed, and the cleaning is reported; stage 4 is the rule table (a closed list of patterns of instruction-like content, and the scan of encoded content: a base64 or percent-encoded span that decodes to text matching a rule), each rule with an identifier, the finding it raises and whether it refuses or flags; stage 5 wraps the cleaned content in the spotlighting delimiters of the specification, so a model reader can tell the data from the instruction, and the wrapped text carries no sequence that closes the wrapper early. The developer documentation, the ADRs (at most three), the condensed Level-1 Validator section (R05; every anchor stays), `PM-WATCH-JOB-27` and `-29` narrowed to what remains, the `doc/Traceability.adoc` lines and the `doc/LogMessages.adoc` records of the deliverables 1 to 5 are written with the code. Tests: each rule fires on its sample and not on its control, an encoded span decoded and matched, a wrapper-closing sequence in the input neutralised, cleaning mode and refusing mode giving the verdicts the specification states for one input; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: each kind under each landing in force is decided as stated in `pm-workflow` (EasyMock on the port), and the `pm-provider-git` primitive stages, commits and pushes the kind's set on a real repository fixture with the worktree gone after every exit (each case fails at `d9f4aa11`); a removal request value is accepted for the kind `removal`.
- D2: a landing is stamped only from the observed state; a failure is held, a retry opens no second pull request, `give_up` is offered only where the specification says; the in-flight state is read through the port while the landing runs and not after.
- D3: a stop after each write ends, after the startup reconciliation, in the end state of an uninterrupted run (the capture ref and the epic row included); no lesson of another plan is taken.
- D4: the hidden characters are removed once, in the first stage, with a report; the bounds hold at their limits.
- D5: the cleaning mode, the rule table and the spotlighting behave as the tests state; a rule that cannot be built from the text is reported not built, never guessed.
- **No claim that outruns the evidence:** the git and CI operations are tested against a repository fixture and the contract's doubles, and what only the provider shows is listed as an assumption; a Done-when met by form is reported as such.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`); `pm-runtime`, `pm-workflow` and `pm-provider-git` tests for the parts they own.
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the delivery and the store of a plan landing (`PLAN-CL-81`, `PLAN-CL-12`), the epic landing and the outcome type (`PLAN-CL-84`), the merge dispatch (`PLAN-CL-55`, consumed through a port), the start gate, the re-checks themselves, the `overrides.json` base-branch write (called here) and the sources as a list (`PLAN-CL-59`), the screening, the end of a claimed lesson by the plan's landing (`PLAN-CL-60` deliverable 4; the refusal states of a claim are shipped in `LessonStore.claim`; the claim's write and its recovery inside the sequence are deliverable 3's, Orchestrator (2026-12-11, grilling pass)), the `LifecycleGate` call in `CreateScopeSequence` and `ShortLanding` (`PLAN-CL-13`), the listing of running work (`PLAN-CL-24`, reading deliverable 2's port), the documents source and the filling of the removal request value with its tracked-path port (`PLAN-CL-61`), the project-level placing of a unit (`PLAN-CL-66`: this plan builds the landing it calls); the screener of a source (a model job).
- **Owed outside:** the adapters of the git port and the capture-ref port in the assembly; the compiled sub-workflows `git-land-removal`, `git-land-unit`, `git-land-setup` and their states, routes and wiring, the registration of `start.create-scope` and of the primitives of this plan, `setup.land-changes`, the unit's own record `mcp/status.json`, the rendering of the hold: `plan-marshall/plan-marshall-mcp` and `plan-marshall/pm-mcp-clients`; the CLI variants of the git operations: `plan-marshall/plan-marshall-mcp`.
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass 3, G-1, ~80 %): deliverable 1 is split: the worktree, copy, stage, commit and push of a short landing are a `pm-provider-git` primitive with real-repository tests there; `pm-workflow`'s `ShortLanding` keeps the kind, landing and refusal decisions and the sequence over a `pm-core` port, tested with EasyMock.
- Operator (2026-12-11, grilling pass 3, I14): deliverable 3 writes the capture ref `refs/pm-mcp/captures/<plan_id>` of a `local_changes` plan through a git port between the scope and the epic row, with its reconciler `CaptureRefReconciler` (a `CrossScopeReconciler`), and calls `PLAN-CL-59` deliverable 3's `overrides.json` base-branch write as a create target of the new scope.
- Orchestrator (2026-12-11, grilling pass 3, B-1, ~80 %): deliverable 3's `EpicRowStartedReconciler` is the single owner of the start-crash epic-row recovery; `PLAN-CL-12` dropped its row recovery.
- Orchestrator (2026-12-11, grilling pass 3, B-2, ~70 %): `PLAN-CL-13` performs no short landing; its release waits for one and reaches it only through a port.
- Orchestrator (2026-12-11, grilling pass 3, B-3, ~70 %): `PLAN-CL-13` adds the `LifecycleGate` call (`lifecycle_closed`) to `CreateScopeSequence` and to `ShortLanding`'s prepare; this plan does not.
- Orchestrator (2026-12-11, grilling pass 3, G-4, ~75 %): `CreateScopeSequence` calls the shipped refusals of `LessonStore.claim`; no refusal state is built.
- Orchestrator (2026-12-11, grilling pass 3, G-8, ~75 %): `ShortLanding` accepts `PLAN-CL-61`'s removal request value, a `pm-core` value declared by deliverable 1.
- Operator (2026-12-11, grilling pass 3, I15): deliverable 2 exposes the in-flight landing state through a port `PLAN-CL-24` reads.
- Orchestrator (2026-12-11, grilling pass): a compiled bound of stage 3 or a rule of stage 4 that the specification names and does not list is reported as not built, never guessed; the list is then owed in the specification.
- **ADR rule:** the next free number of each ADR directory at outline time and again before finalize (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; no `pom.xml` edit. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code. Sonar issues are fixed in a pushed commit or dismissed with a stated reason through `plan-marshall:workflow-integration-sonar:sonar_rest transition`.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the validator stays in this plan (deliverables 4 and 5); it is not split out (~70 %).

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`).

- OBSERVED: the call sites exist and no landing logic does: `GitResolveMessagePrimitive` carries `LAND_REMOVAL`, `LAND_UNIT`, `LAND_SETUP` (`GitResolveMessagePrimitive.java:248-266`); the workspace and epic staging sets exist (`StagingSets.java`); no class implements `git-land-*`, and no source under `pm-*/src/main` names `landing_failed` or `nothing_to_land`.
- OBSERVED: the project's `landing` key has the values `landing.pull-request`, `landing.main`, `landing.files` (`EffectiveConfigKeys.java:82-83`).
- OBSERVED: `OrderedWrite` and `CrossScopeReconciler` exist (`pm-core/.../store/OrderedWrite.java:37`, `CrossScopeReconciler.java`); `CrossScopeReconciliationStep` runs the reconcilers it is given and none is implemented; `PendingEntryCreation` moves a pending entry into a plan scope and refuses an epic target (`PendingEntryCreation.java`, ~:128); `LessonStore.claim` and `endClaimApplied` exist (`LessonStore.java:471,547`).
- OBSERVED: `IngestionValidator` implements stage 2 in refusing mode only (`IngestionValidator.java:28-37`); no code holds the hidden-character table.
- OBSERVED: the specification fixes the short landings (`state-catalogue/18-plan-unit-axes-short-landings.adoc:114-160`), the order of `start.create-scope` (`store-schemas/01-format-and-session-log.adoc:35`) and the five stages (`job-runtime/03-parsers-and-gates.adoc:157-170`).
- HYPOTHESIS: the compiled bounds of stage 3 and the rule table of stage 4 are stated in the specification text; verify first, and list what is only named.
- HYPOTHESIS: the short landing's change sets are stated per kind in the specification; verify first, and where a kind's set is not, the outline asks.
- OBSERVED: `pm-provider-git` holds the git primitives (`GitStageAndCommitPrimitive`, `GitResolveMessagePrimitive`, `StagingSets` in `de.planmarshall.provider.git.primitive`) and `GitOperations`; `pm-workflow` may use neither JGit nor a provider module (CLAUDE.md § Dependency Rules), so the git half of a short landing lives there.
- OBSERVED: `LessonStore.claim` refuses `RETIRED`, `CLAIMED` and a resolution that is not `Found` (`LessonStore.java:476-487`).
- HYPOTHESIS: no `refs/pm-mcp/captures/` ref is written by any class at the head; the capture of local changes is specified at `start.create-scope` — verify first against the specification and `PLAN-CL-59` deliverable 4's capture request.
- HYPOTHESIS: `PLAN-CL-84`'s `LandingOutcome` has landed before this plan runs (a declared dependency); `PLAN-CL-55`'s `merge.dispatch` may not have, and deliverable 2 calls it only through its port; verify first, and say which type deliverable 2 calls.

## Expected Surface

- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/` the short-landing git primitive (new; name at the outline; deliverable 1)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/` its real-repository test (new)
- `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/NNN-the-short-landing-git-half-is-one-primitive.adoc` (new; number at outline, R11)
- `pm-core/src/main/java/de/planmarshall/core/spi/` the short-landing git port, the pull-request open port, the in-flight landing-state port and the capture-ref port (new; names at the outline)
- `pm-core/src/main/java/de/planmarshall/core/` the removal request value (new; name and package at the outline; G-8)
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLanding.java` (new; names at the outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLandingWait.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/start/CreateScopeSequence.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/start/EpicRowStartedReconciler.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/start/LessonClaimReconciler.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/start/CaptureRefReconciler.java` (new; I14)
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/IngestionValidator.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/UnicodeStage.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/BoundsStage.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/RuleTableStage.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/SpotlightStage.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingWaitTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/start/CreateScopeSequenceTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/start/CreateScopeReconcilersTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/ingest/IngestionValidatorStagesTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/ingest/RuleTableStageTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/ingest/SpotlightStageTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/package-info.java` (new; shared with `PLAN-CL-84`, whichever lands first creates it)
- `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java` [append]
- `pm-workflow/doc/developer/workflow-land.adoc` (new)
- `pm-workflow/doc/developer/workflow-start.adoc` (new)
- `pm-runtime/doc/developer/runtime-ingest.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/start/package-info.java` (new)
- `pm-workflow/doc/adr/workflow-land/NNN-a-short-landing-is-one-pull-request-from-a-short-lived-worktree.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-start/NNN-create-scope-is-an-ordered-write-completed-by-reconcilers.adoc` (new; number at outline, R11)
- `pm-runtime/doc/adr/runtime-ingest/NNN-the-validator-cleans-once-in-the-first-stage.adoc` (new; number at outline, R11)
- `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/LogMessages.adoc` [append]
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]

Not surface (R19): `StagingSets`, `GitResolveMessagePrimitive`, `PendingEntryCreation`, `LessonStore`, `EpicQueueStore`, `PlanOverridesStore` and `PLAN-CL-59`'s base-branch write (called), the `LifecycleGate` call (`PLAN-CL-13`), every `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-59, PLAN-CL-84, PLAN-CL-81
- Waits outside this epic: `PLAN-PV-01` and `PLAN-PV-02` to `PLAN-PV-04` for the real operations behind the ports of deliverables 1 and 2 (the pure logic is tested against the ports and does not block).
- Edge policy (Operator decision (2026-12-11, grilling G4)): `PLAN-CL-55`'s merge dispatch is consumed through a port declared here (EasyMock in the tests), with no hard edge to `PLAN-CL-55`.
- Overlaps: `PLAN-CL-59` and `PLAN-CL-60` touch `PendingEntryCreation` and the lesson claim too (append-only edits on both sides); `PLAN-CL-13` edits `CreateScopeSequence`, `ShortLanding` and their tests after this plan (the gate call); `IngestionValidator.java` is shared with `PLAN-CL-57` and `PLAN-CL-60` (screening reads its verdict).
- Consumers: `PLAN-CL-60`, `PLAN-CL-61` (the removal request value), `PLAN-CL-66` (the short-landing family and the create-scope sequence), `PLAN-CL-76` (the end-first transcript move placed inside `CreateScopeSequence`) and `PLAN-CL-13` (the release waits for a running short landing and never performs one, reaching it only through a port; it adds the `LifecycleGate` call to `CreateScopeSequence` and `ShortLanding`) follow this plan; `PLAN-CL-24` reads deliverable 2's in-flight landing-state port with no edge; `PLAN-CL-12` builds no row recovery (deliverable 3's `EpicRowStartedReconciler` owns it); `PLAN-CL-57` builds nothing of what deliverable 4 builds.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-82-short-landings-and-create-scope-sequence.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
