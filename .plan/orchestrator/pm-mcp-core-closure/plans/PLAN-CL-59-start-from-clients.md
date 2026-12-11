# PLAN-CL-59: Start from the clients: the start gate, the source offers, the source stores and the options asked when needed

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: start-from-clients

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-59-start-from-clients.md` and is queued as one row file, `queue/PLAN-CL-59.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22. (R10: every behaviour is proved by a test that fails first; R12: a log record only where a deliverable needs one.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-primitive.adoc` (new), `pm-workflow/doc/developer/workflow-setup.adoc`, `pm-core/doc/developer/core-store.adoc`; ADRs in `pm-workflow/doc/adr/workflow-primitive/` (new directory) and `pm-core/doc/adr/core-store/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the framework-free logic of the work package `start-from-clients` that this repository owns: the start gate of `start.open` / `start-epic.open` and the re-checks of `start.create-scope`, the offers and the stores of the sources of a start (description, issue, pull request, lesson, local changes) in the entry's source directory, and the options a plan asks only where no level sets them, with the project's `settings.epic` values (`parallelization_scope`, `auto_start`, `overlap_max_files`). The `.pmwf` units (`bootstrap-plan`, `bootstrap-epic`, `source-*`), the `/api/v1` routes and the primitive wiring are plan-marshall-mcp's and are owed there. The intake's rate limits, screening, documents and the claimed lesson are the sibling plans PLAN-CL-60 and PLAN-CL-61.

## Provenance

- Old `PLAN-V2-24` D1 ("Implements ..."), D9 (restructure remark): dropped, pure statements.
- Old D2 (clients only): done at `820d9a5c` except the stale wording; the Javadoc fix folds into deliverable 1. The verifier rule and the `session` channel are gone (VERIFIED below).
- Old D3 (setup gate) = deliverable 1; old D6 (the start's end) is split: the re-check at `start.create` into deliverable 1, the offer of the local changes under `landing.files` into deliverable 2.
- Old D4 (sources as a list, `source-documents` / `source-issue`) = deliverable 2 (list, description) and deliverable 3 (issue); the documents half is PLAN-CL-61 deliverable 1.
- Old D5 (the other sources) = deliverable 3 (pull request) and deliverable 4 (lesson, local changes).
- Old D7 (chat room at `start.sources`): merged into PLAN-CL-76 (the chat), owed there; package task 7 stays open for it.
- Old D8 (asked when needed, `epic.parallelization_scope`) = deliverable 5.
- Package `start-from-clients` T1 to T6 and T8 (T2 the bootstraps: unit text, owed outside).
- Wa-carry of the owner register for this package: none; PM-WATCH-DISP-38, PM-WATCH-PHASE-88, PM-WATCH-PHASE-76 (start side), PM-WATCH-PHASE-92 are this package's guards.

## Deliverables

1. **The start gate and the re-checks at creation (package T1 residue, T3, and the re-check of T6).** Plan-domain logic in `pm-workflow/.../primitive/`: the gate of `start.open` and `start-epic.open` decides `ready` or `refused{reason}` from facts (machine onboarding through the shipped `SetupGate`, project enrolled and set up, `.marshall/config/` clean, every checked integration with a valid variant), with the reasons `machine_not_onboarded`, `project_not_ready`, `config_dirty`, `config_invalid`, `format_outdated`, `format_newer`; the re-check of `start.create-scope` decides, before the first write, what changed since the choice (setup gate, identifier free, lifecycle gate, every source still stored and screened or accepted, a lesson still unclaimed (the reason mapped from the shipped refusals of `LessonStore.claim`: `RETIRED`, `CLAIMED`, a resolution that is not `Found`; no new refusal state), a pull request's head, a non-empty local-changes capture and a landing that commits: `landing.files` is refused for a plan from local changes) and returns `refused{reason}` naming the cause. The `LifecycleGate` call of the start-entry opening (`lifecycle_closed`) is wired into this deliverable's gate by `PLAN-CL-13`, not here. The same deliverable corrects the stale wording `A session-driven sub-workflow ...` of `OutcomeClass.STEPPED_OUT`, of the matching `Provenance` constant and of `LinkRelation`'s step-out to the control outcome of the specification, and renames the description of the parser fixture `session-unit.pmwf` so no text names a session-driven unit. Done when: a start of a plan and of an epic is refused `machine_not_onboarded` while the machine's onboarding is incomplete, with the matched control admitted once complete (fails at `820d9a5c`: no gate class calls `SetupGate`); each re-check cause returns `refused` with its reason and writes nothing, a repeated check changes nothing; the three Javadoc lines and the fixture text no longer say `session-driven` (holds as a grep-guard test of the main sources or a reviewed diff, stated in the progress note).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The sources as a list (package T4, the list half).** The facts `start.sources` offers: the kinds that combine with those already stored (a pull request or the local changes only with descriptions and documents, never both), the local changes not offered while the project's landing in force is `landing.files` with the reason naming the project's setting `landing`, and the removal of a source (the source and its manifest entry deleted); `start.store-description` writes `description-<n>.md` and its manifest entry (kind `description`, trust `trusted`, never screened, a chat-proposed description carrying `origin{kind: chat, chat_id, turn_id}`). Done when: every combination of the stored kinds yields the offered set the specification states, a disabled kind with its reason (fails at `820d9a5c`: no class offers sources); a description is stored once per call and never rewritten (a second one is a new entry); removing a stored source leaves the manifest valid under `SourceManifest`'s own rules.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The issue and the pull request as sources (package T4, T5).** The logic of `source-issue` and `source-pr` over the existing provider contract through a port (the engine never relies on a provider module): a number becomes the URL of the project's own repository before anything is fetched, the URL is the reference in the manifest and in `origin`; another repository is read only under the operator's grant, asked through a `core.spi` grant-check port this deliverable declares (refusal `grant_missing`), which `PLAN-CL-69`'s `AccessGrantCheck` implements; whichever of the two plans lands second adds the `implements` (H20 pattern), and until then the port refuses `grant_missing`; an unreadable issue creates no plan and fails the source with its cause (PM-WATCH-PHASE-88), a public issue is read without a credential and another fails naming the forge's credential; a pull request stores its head and marks its changed files untrusted unless the operator authored it (the pull request's `author` member and the operator's forge login are `PLAN-PV-02`'s, taken as port values; until `PLAN-PV-02` lands the operator-authored branch is reported not built and every pull request's changed files are marked untrusted); a head the plan cannot write is refused `head_not_writable` (control: a writable head starts); a `pr` start's base branch is written into the plan's `overrides.json` (`PlanOverrides.baseBranch`) by a write this deliverable builds, performed inside `PLAN-CL-82`'s creation transaction: `CreateScopeSequence` (deliverable 3 there) calls it as a create target of the new scope. Done when: each form of the reference stores the URL (number, issue URL, pull request URL, a URL of another forge host), each failure cause ends in `source-issue.failed` with its cause and a pull request's changed files are never marked trusted unless authored by the operator (fails at `820d9a5c`: no such logic; the operator-authored branch shown with the port values where `PLAN-PV-02` has landed, else reported not built); another repository without a grant is refused `grant_missing` through the grant-check port (EasyMock); the base-branch write puts a `pr` start's base branch into `overrides.json` as a create target (tested on its own; its call inside the creation transaction is `PLAN-CL-82`'s) and `init.options` is not asked for it, with the control of a `description` start that is asked.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The lesson and the local changes as sources (package T5).** `source-lesson.resolve` with the premise check over `LessonStore` (a lesson claimed meanwhile, retired, or in a damaged store goes back to `source-lesson.choose` with the cause, each cause mapped from the shipped refusals of `LessonStore.claim` and its resolution, `CLAIMED`, `RETIRED` and a resolution that is not `Found`, with no new refusal state; a premise that no longer holds goes to the operator wait `source-lesson.premise` with the evidence, where _use it anyway_ stores the lesson with the evidence, _retire_ retires it in the lesson store, _remove_ adds nothing); the lesson's remedy travels with the source so the plan's intent carries it as the change to make; a lesson `derived_from_untrusted` is stored `untrusted` and routed to the screening of PLAN-CL-60; `source-local-changes.confirm` (_not now_ back to `start.sources`; a checkout without changes fails the source with that cause). Done when: each branch of a lesson (unavailable with its state, premise gone, use anyway, retire, remove) ends as specified, one test per branch (fails at `820d9a5c`: the resolve and the premise check do not exist); a lesson of remedy kind `check` stores the remedy in the manifest source; a clean checkout fails the local-changes source with the cause and a changed one stores the capture request.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **Options asked when needed, and the project's `settings.epic` (package T8).** The decision of what `init.options` asks: the posture and the base branch only where neither the plan's `overrides.json`, the project (`plan_defaults.posture`) nor the machine sets them (through the shipped `PlanAxisLevels`), the posture with `standard` preselected, the base branch for every plan source except `pr`; and `EpicSettingsStore`, the reader and writer of all three members of the project's `settings.epic` in `local-config.json`, never asked at an epic's start, each falling back to the machine's `project_defaults` value, which the store takes as an input (like `PlanAxisLevels` and `PLAN-CL-86`'s resolver; it reads no `machine-config.json`), and then to its compiled default as Store Schemas § Project Configuration (Local) states them (`store-schemas/08-project-configuration-local.adoc` § epic-defaults; `local-config.schema.json:139-141`): `parallelization_scope` (minimum 1, default `1`), `auto_start` (default `true`), `overlap_max_files` (`0` to `20`, default `0`). It coexists with `settings.qualification` under one document revision, the writer refusing a stale revision with `CONFLICT`. `PLAN-CL-08` reads the three values through its port `EpicSettingsSource` (`core.spi`), which `EpicSettingsStore` implements; whichever of the two plans lands second adds the `implements` (Operator (2026-12-11, grilling pass 2, H20)). `PLAN-CL-86` deliverable 5 later switches this store's compiled defaults to its configuration table. Done when: `init.options` asks none, one or both values exactly by the levels that set them, the posture offer preselecting `standard` (fails at `820d9a5c`: no asking logic); each of the three members read with its fallback to the given machine value and its compiled default, and a value outside its bound refused; a write of any epic member leaves `settings.qualification` byte-equal and a write of the qualification leaves the epic members equal (the coexistence test, both directions); a stale revision is refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

Documentation inside the deliverables (R06): the developer guide `workflow-primitive.adoc` (new) and its ADR for the primitive-versus-fact split, the section of `core-store.adoc` for the epic settings, the Traceability rows (PM-WF-10, PM-ARCH-11), the package file `start-from-clients.adoc` trimmed of what is built (task 7 stays for PLAN-CL-76), the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` per module and the integration tests of `pm-core` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`). The open-finding read of Sonar at the head is `0`, or every remaining finding's key is selected for dismissal by the operator; `unknown` for a failed read, never `0`.

## Standing Constraints

- Out of scope: documents copy or move, the epic ledger copy of the sources, entries addressed like plans (PLAN-CL-61); rate limits, screening, fail closed, the claimed lesson's end, the pull request that changes an instruction file (PLAN-CL-60); the room for the choice Chat (PLAN-CL-76); the recipe start (PLAN-CL-62); the write order of `start.create-scope` after the re-checks and its recovery, and the short landings (PLAN-CL-82, which builds on this plan; this plan's re-checks run before its first write).
- **Owed outside (plan-marshall-mcp):** the units `bootstrap-plan.pmwf`, `bootstrap-epic.pmwf`, `start.pmwf`, `source-*.pmwf` and their states; the `/api/v1/projects/{project_id}/entries` routes; the registration of the primitives of deliverables 1 to 5 in the assembly. **Owed outside (pm-mcp-clients):** none; the pm-api contracts exist.
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 2, H20): deliverable 5's `EpicSettingsStore` owns all three members of `settings.epic` (`parallelization_scope`, `auto_start`, `overlap_max_files`); `PLAN-CL-08` reads them through a port and writes none. The stale-revision `CONFLICT` and the coexistence with `settings.qualification` stay. The defaults are the specification's (`1`, `true`, `0` with the bound `20`), none invented.
- Orchestrator (2026-12-11, grilling pass 3, B-3, ~70 %): `PLAN-CL-13` wires `LifecycleGate` into this plan's start-entry opening (deliverable 1's gate); this plan does not add that call.
- Operator (2026-12-11, grilling pass 3, I14): deliverable 3's base-branch write into `overrides.json` is performed inside `PLAN-CL-82`'s creation transaction; `PLAN-CL-82` deliverable 3 calls it as a create target of the new scope.
- Orchestrator (2026-12-11, grilling pass 3, G-4, ~75 %): the lesson re-check reasons of deliverables 1 and 4 map from the shipped refusals of `LessonStore.claim` (`RETIRED`, `CLAIMED`, a resolution that is not `Found`); no new refusal state.
- Orchestrator (2026-12-11, grilling pass 3, G-6, ~85 %): deliverable 5's `EpicSettingsStore` takes the machine `project_defaults` value as an input and reads no `machine-config.json`; `PLAN-CL-86` deliverable 5 switches this store's compiled defaults to its table.
- Operator (2026-12-11, grilling pass 3, I4): deliverable 3's operator-authored exception takes the pull request's `author` and the operator's forge login from `PLAN-PV-02` (providers epic) as port values, a non-holding wait; until it lands that branch is reported not built.
- Orchestrator (2026-12-11, grilling pass 3, G-10, ~80 %): this plan declares the `core.spi` grant-check port (`grant_missing`); `PLAN-CL-69`'s `AccessGrantCheck` implements it; whichever lands second adds the `implements` (H20 pattern).
- ADR rule (R11): the next free number of the directory at outline time; `workflow-primitive/` is a new directory and its first number is taken then, never assumed here.
- No dependency or plugin is added; `pom.xml` is not edited. `pm-workflow` relies on `pm-core` alone: a provider type never appears in `pm-workflow` (the port carries the provider's result as data).
- No hand-written double (EasyMock); log records only where deliverable 1 or 3 shows a message, in `WorkflowLogMessages` at the next free identifier of its level.
- Shipped `.properties` and `.schema.json` files stay byte-stable.

## Claim Labels

- OBSERVED: no `session` channel or session-driven rule remains in the main sources; only the three Javadoc lines name it: `pm-core/src/main/java/de/planmarshall/core/spi/OutcomeClass.java:29`, `pm-core/src/main/java/de/planmarshall/core/spi/Provenance.java:72`, `pm-workflow/src/main/java/de/planmarshall/workflow/ast/LinkRelation.java:37`.
- OBSERVED: `SetupGate` decides `START_PLAN` and `START_EPIC` (`SetupGate.java:35, 53, 55`) and no class calls it from a start path; `pm-workflow/.../primitive/` and `.../screening/` hold only a `package-info.java`, and no implementation of `Primitive` exists in `pm-workflow`.
- OBSERVED: the entry as a directory, the source manifest (`SourceManifest.java`, kinds incl. `epic_row`, trust `trusted`/`untrusted` at `:235-239`) and the move into a plan at creation (`PendingEntryCreation.java`) are shipped; `PendingEntrySchemaParityTest` is not disabled.
- OBSERVED: `CiProvider.issueView` (`CiProvider.java:67`) and `prView` (`:107`) exist; `Result.Outcome.RATE_LIMITED` with `resetAt` (`pm-provider-http` `Result.java:27, 55`).
- OBSERVED: `local-config.epic.auto_start`, `.overlap_max_files` and `.parallelization_scope` are registered keys (`EffectiveConfigKeys.java:162-164`) and schema members with their defaults (`local-config.schema.json:139-141`: `true`, `0` with maximum `20`, `1` with minimum `1`), matching the specification's compiled defaults (`store-schemas/08-project-configuration-local.adoc` § epic-defaults); no class writes `settings.epic`; `QualificationSettingsCodec.write` keeps every other member (`:95-103`).
- OBSERVED: `PlanOverrides` carries `posture` and `baseBranch` (`PlanOverrides.java:38-39`); `PlanAxisLevels.posture()` resolves by the three levels.
- HYPOTHESIS: the primitives of this plan are classes of `pm-workflow/.../primitive/` that implement `Primitive<P,R>`; the assembly registers them. Verify-first: read `core/spi/Primitive.java`, `PrimitiveRegistry` and `doc/specification/workflow-dsl/05-primitives.adoc`; if the split between a primitive and a pure fact function differs, the deliverables keep their behaviour and change the class shape.
- HYPOTHESIS: the lesson-store, entry-store and `overrides.json` writes of deliverables 3 and 4 reach this logic through the journal scope the caller opens, as `PendingEntryCreation` does. Verify-first: read `PendingEntryCreation.move` and `PlanOverridesStore`.
- HYPOTHESIS: `head_not_writable` has its input in the provider's `PullRequest` record. Verify-first: `pm-provider-ci/.../PullRequest.java`; a missing member is owed to PLAN-PV and reported. The `author` member and the operator's forge login are not there at the head and are `PLAN-PV-02`'s (I4).
- OBSERVED: `LessonStore.claim` refuses `RETIRED`, `CLAIMED` (naming the plan) and a resolution that is not `Found` (`LessonStore.java:476-487`); deliverables 1 and 4 map these, adding none.
- HYPOTHESIS: no `core.spi` grant-check port exists at the head (`pm-core/src/main/java/de/planmarshall/core/spi/` holds none) — confirm at outline and against `PLAN-CL-69`'s landed code; if it has landed the port, use it.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/OutcomeClass.java` — Javadoc of `STEPPED_OUT`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/Provenance.java` — Javadoc of the step-out constant
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/ast/LinkRelation.java` — Javadoc of the step-out relation
- OBSERVED: `pm-workflow/src/test/resources/dsl/valid/session-unit.pmwf` — description text only
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/setup/SetupGate.java` — read, called
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartGate.java` (new) — deliverable 1
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartSourceOffer.java` (new) — deliverable 2
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartSources.java` (new) — deliverables 2 to 4 (store, remove, per-kind logic)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/InitOptionsNeed.java` (new) — deliverable 5
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/SourceManifest.java` — read; written through its builder
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryStore.java` — `replaceSources`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java` — read (`unclaimed`, `get`, `retire`)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PlanOverridesStore.java` — the base branch write
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/QualificationSettingsCodec.java` — coexistence read
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the grant-check port (new if `PLAN-CL-69` has not landed it; name at outline) — deliverable 3 (G-10)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicSettingsStore.java` (new) — deliverable 5, the three members of `settings.epic` (H20), the machine value an input
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicSettingsCodec.java` (new) — deliverable 5
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/setup/SetupGateTest.java` — extended or paired
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartGateTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartSourcesTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicSettingsStoreTest.java` (new)
- OBSERVED: `pm-workflow/doc/developer/workflow-setup.adoc` — the gate section
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-primitive.adoc` (new)
- OBSERVED: `pm-core/doc/developer/core-store.adoc` — the epic settings section
- OBSERVED: `doc/plans/start-from-clients.adoc` — trimmed
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-workflow.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java` (PLAN-CL-61 and PLAN-CL-69 own it).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: `PLAN-PV-02` (providers epic), non-holding: the `PullRequest` `author` member and the operator's forge login for deliverable 3's operator-authored exception, taken as port values; that branch is reported not built until it lands, and the wait does not hold the emit (I4). The shipped `ci.issue-view` and `ci.pr-view` and the entry directory serve the rest.
- Sequencing: PLAN-CL-60 and PLAN-CL-61 build on the stores and source kinds of deliverables 2 to 4 (they follow this plan). PLAN-CL-82 follows this plan and calls deliverable 3's base-branch write inside its creation transaction (I14). PLAN-CL-13 adds the `LifecycleGate` call to deliverable 1's gate (B-3). PLAN-CL-69 implements deliverable 3's grant-check port (G-10). PLAN-CL-86 deliverable 5 switches `EpicSettingsStore`'s compiled defaults (G-6). PLAN-CL-62 deliverable 5 (the recipe start) shares the re-check of deliverable 1: land this plan first, or the recipe plan reads the gate through the same class. PLAN-CL-76 adds the chat room to `start.sources`. PLAN-CL-08 reads the three `settings.epic` values of deliverable 5 through a port (H20).
- Overlap: `PlanOverridesStore` with no other plan of WS-10; `doc/Traceability.adoc` and `doc/plans/README.adoc` with every plan (append only).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-59-start-from-clients.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
