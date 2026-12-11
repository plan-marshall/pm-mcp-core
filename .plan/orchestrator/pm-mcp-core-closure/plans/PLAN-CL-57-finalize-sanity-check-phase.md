# PLAN-CL-57: The sanity check: its run, its steps, its decided items and the surfacer selection

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: finalize-pipeline-and-merge (Tasks 5 and 10)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: no `format_version` changes; R14: `core.store` change; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-finalize.adoc` and the guide of the new package (`workflow-sanity.adoc`, new), `pm-core/doc/developer/core-store.adoc` and the guide of `core.text` (the ledger-text check, I8); ADR directories `pm-workflow/doc/adr/workflow-finalize/` and `pm-core/doc/adr/core-store/` (next free number at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A change can pass its build, its tests and every review and still bring a dependency nobody added on purpose, a suppression marker, a character a reviewer cannot see, a credential copied from a file a worker read, or a fix whose test never failed. The sanity check lists these as facts, from git, the change ledger and the build's own offline listing, and asks the operator one question per run about what no decision covers. At `820d9a5c` the phase value is the work of `PLAN-CL-40` and nothing of the check exists. This plan builds the check's engine and its steps as pure, tested logic with the team-file stores, and the selection of the self-review surfacers and retrospective aspects by the realized footprint. It builds no phase unit, no operator question text and no push barrier wiring.

## Provenance

- `finalize-pipeline-and-merge` Task 5 (the phase `sanity-check` and its steps): deliverables 1 to 4. The phase value `phase-sanity-check` and its `Phase` enumeration entry are `PLAN-CL-40`'s; this plan consumes them. The extension-point registry `ext-point-sanity-check-step` (the `SanityStep` list) is this plan's, deliverable 1 (Orchestrator (2026-12-11, grilling pass)).
- The `hidden_characters` refusal of a model's free-text submit into a ledger file (`model-work/08-epic-coordination.adoc:331`, `#ledger-hidden-characters`; the epic task submits of `PLAN-CL-10`): deliverable 2, as a ledger-text check in `pm-core` `core/text/` beside `PLAN-CL-81`'s `HiddenCharacters`, the same code-point predicate as the `added-lines` step (Orchestrator (2026-12-11, grilling pass); moved to `pm-core` by Operator (2026-12-11, grilling pass 3, I8)). `PLAN-CL-10`'s `pm-core` writers call it; whichever of `PLAN-CL-10` and this plan lands second wires the call. The `outbox:send` refusal is `PLAN-CL-81`'s.
- Task 10 (the surfacer and the retrospective aspect are selected by `domain-detect` over the realized footprint): deliverable 5.
- `PM-WATCH-PHASE-60`, `-122`, `-123`, `-124`: deliverables 3 and 4. `PM-WATCH-EXT-13`: rewritten to its remainder in deliverable 5.
- Owed outside: the units `sanity-check.pmwf` and `phase-sanity-check.pmwf` and the question's text, the build tool's offline listing job per build system, the model's `fix` task text: `plan-marshall-mcp`; the operator's `accept` act of the question: the operator API of `pm-mcp-clients`; the `domain-detect` implementation: `PLAN-AR-07`.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The run engine, the item model and the team-file stores (tests first, R10, R14).** (a) Verify first: read Phase Workflows § Steps & the Extension Point `ext-point-sanity-check-step`, § The One Question, § Storage and § Run before the Landing (`09-sanity-check.adoc`), State Catalogue § Sanity Check (`20-sanity-check.adoc`), Store Schemas § Project Configuration (the team file class) and `PM-WATCH-PHASE-60`; the registry of the extension point `ext-point-sanity-check-step` is built here (no other plan builds it). (b) `SanityItem` (stable key = step id plus the identity in the step, never a line number; evidence; `accept_kind` support), `SanityStepResult {step, state: clean | items | indeterminate, items[], cause}`, `SanityRun` over a list of `SanityStep` held by this plan's registry of the extension point `ext-point-sanity-check-step` (a compiled step or one a domain extension contributes, read-only over git, the change ledger and the offline build listing, no model and no network; an unknown or duplicate step id refused at registration): a step that cannot read what it needs ends the run `indeterminate` (never clean) and re-runs within the server-rule retry budget; a decided item (an `accept` or an `accept_kind` decision, or a decision-log record `sanity.item`) is filtered out and an item answered `fix` that is still found stays; the inputs of the one question of a run (every undecided item grouped by step, with evidence); `SanityTeamFiles` reads and writes `.marshall/sanity/dependencies.json` (per module the accepted coordinates with versions) and `markers.json` (the accepted marker kinds) with a schema each, an absent file holding nothing and an invalid one refused `config_invalid`. (c) The tests: item keys stable across a line shift, a decided item filtered, a fix-answered item kept, an unreadable input ending the run indeterminate, an invalid team file refused, the budget, a contributed step registered and a duplicate step id refused; each failing at `820d9a5c` (no class), with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The `markers` step and the `added-lines` step (tests first, R10).** (a) Verify first: read Phase Workflows § `markers` and § `added-lines` (hidden characters, instructions to a model, credential-shaped values), Job Runtime § Hidden Characters (`03-parsers-and-gates.adoc#hidden-character-classes`), `SecretRedactor` of `core.queue`, the ingestion validator of `pm-runtime` (`IngestionValidator`, stage 4's rule table), `PM-WATCH-PHASE-122` and `-123`, `PLAN-CL-81`'s `HiddenCharacters` (`pm-core`, `core/text/`, the single code of the table; this plan builds no second one), and Model Work § No hidden character in the ledger (`model-work/08-epic-coordination.adoc:331`); say in the note whether the rule table of the ingestion validator can be reached from `pm-workflow` (it lives in `pm-runtime`, which `pm-workflow` may not depend on). (b) `MarkersStep` over the lines the plan adds against `base_ref` (the literal list of the specification, one item per occurrence keyed by file, marker and the digest of the added line's text; an accepted marker kind is no item); `AddedLinesStep` over every text file's added lines: the hidden characters of `PLAN-CL-81`'s table (detected, never removed; the emoji-sequence and byte-order-mark exceptions; an escape sequence spelling such a code point is no item), the same code-point predicate used by `LedgerTextCheck` in `pm-core` `core/text/` beside `HiddenCharacters` (I8), which refuses a model's free text into a file of the ledger (the epic tasks' submits) with `invalid_link_args`, `detail` code `hidden_characters` naming the field and the position, and nothing written; `PLAN-CL-10`'s `pm-core` writers call it, and whichever of `PLAN-CL-10` and this plan lands second wires the call (if `PLAN-CL-10` has landed, this plan adds the call to its writers; otherwise `PLAN-CL-10` does), the instruction rules over the NFKC copy of the added lines through a port, run only in a plan that read untrusted text, and the credential-shaped stage over the lines each commit of `base_ref..HEAD` adds and each commit message, with the compiled provider-prefix table (`ghp_`, `github_pat_`, `glpat-`, `sk-ant-`, `AKIA` and the others, each with its length and alphabet) and the exact values of the redaction registry, an item never carrying the value. (c) The tests: each marker, an accepted kind passing, each hidden-character class with the matched negative controls, a ledger text holding a hidden character refused by `LedgerTextCheck` `hidden_characters` with its field and position (the control: an emoji sequence accepted), and "nothing written" shown over `PLAN-CL-10`'s draft write if it has landed, otherwise reported met by form, a value one commit adds and a later one removes still found, a message hit, the item without the value; each failing at `820d9a5c`, with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The `dependencies` step and the baseline (tests first, R10).** (a) Verify first: read Phase Workflows § `dependencies`, § Accepted Consequence, `PM-WATCH-PHASE-60`, the build contract's offline listing (HYPOTHESIS below: the assembly runs it as a job), and the team file of deliverable 1. (b) `DependenciesStep` over a port that delivers the offline listing of each module as a value (coordinates with versions, dependencies and build plugins): a coordinate with its version that the baseline does not hold for that module is an item (added), a transitive one grouped under the direct dependency that brings it, so one entry per direct dependency; a coordinate the baseline holds and the build no longer resolves is an item as well (removed); `accept_kind` is recorded only after the confirmation of its consequence and writes the baseline into the plan's worktree for the plan's own commit (the write is the server's, on the operator's act); the listing's failure is `indeterminate`. (c) The tests: an added direct and an added transitive dependency grouped, a removed one, a plugin, a changed version, an accepted baseline passing in a later plan, a failing listing indeterminate; each failing at `820d9a5c`, with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The `fix-proof` step over the change ledger (tests first, R10).** (a) Verify first: read Phase Workflows § `fix-proof` (the red run, its test, the unchanged identity), the change ledger's build row (`change-ledger-record.schema.json`: `test_files` with the diff digest, `failed_tests`), `ChangeLedgerRecord` and its store, `Satisfies` (`OutlineRenderer`), the criterion model (`fix` criterion verified by `test`), `PM-WATCH-PHASE-124`. (b) `FixProofStep`: for every `fix` criterion verified by `test` it finds the criterion's red run in the change ledger (a run that ended `failed` before the last green run of the plan, with at least one failed test of its listed test files, the file's diff digest unchanged between the red run and the green one) and yields a `fix_red_missing` item where none exists, keyed by the criterion; the items go in a task of their own that runs first and commits nothing; the step is read-only over the ledger. (c) The tests: a red run before the green one proving the fix, a test changed between the runs not proving it, no red run, a red run of another test, an unreadable ledger indeterminate; each failing at `820d9a5c`, with a failing run id. `workflow-finalize.adoc`, the new guide, `core-store.adoc`, the ADRs of the decisions taken, `doc/Traceability.adoc` and `doc/plans/finalize-pipeline-and-merge.adoc` state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The surfacer and the retrospective aspect are selected by the realized footprint (tests first, R10).** (a) Verify first: read Domain Extensions § Pre-Submission Self-Review Surfacer Extension Point and § Retrospective Aspect Extension Point, Phase Workflows § Widen-Only Domain Re-Merge and catalogue row 8 of the finalize step bands, `PM-WATCH-EXT-13`, the `domain-detect` operation of `PLAN-AR-07` (the selection takes the detected domains as a value whether or not it has landed; H1). (b) `SurfacerSelection.select(registered, detectedDomains, footprintContentClasses)`: the surfacers and aspects of the domains `domain-detect` finds in the realized change at the step, never of the plan's recorded domains; one round's outcome is `reviewed` (at least one applicable surfacer ran), `not_covered` (registered for a detected domain and none applies to the footprint, with the reason `no_covered_content_class` and the uncovered classes or `zero_detectors`) or `not_run` (no surfacer registered for any detected domain, reason `no_domain_surfacer`); neither of the last two is ever clean or passed; the reasons are round-invariant at an unchanged `HEAD`. (c) The tests: a plan whose recorded domains lack the domain of its realized change runs that domain's surfacer (the matched control: a plan whose recorded domain has a surfacer but whose realized change touches only domains without one is `not_run`), the three outcomes with their reasons, `*.adoc` as its own content class, a re-round at an unchanged `HEAD`; each failing at `820d9a5c`, with a failing run id. `PM-WATCH-EXT-13` is rewritten to the detector remainder it keeps.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour of the Deliverables' part (c) is shown by a test that fails at `820d9a5c` with a failing run id; a row the code already holds is reported as held.
- D2: `LedgerTextCheck` lives in `pm-core` `core/text/`; the landing message says whether `PLAN-CL-10` had landed and so whether this plan wired the call into its writers and showed "nothing written", or left the wiring to `PLAN-CL-10` (met by form).
- Watch: `PM-WATCH-PHASE-60`, `-122`, `-123`, `-124` are each deleted where a named test covers the guard, kept or rewritten to the remainder; `PM-WATCH-EXT-13` is rewritten to its remainder.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the units, the offline listing job, the operator's act and the push barrier's wiring are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the phase value `phase-sanity-check` and the `Phase` enumeration entry (`PLAN-CL-40`); the hidden-character table itself (`PLAN-CL-81`, `core/text/`) and the `outbox:send` refusal (`PLAN-CL-81`); the protected-path admission of the team file (`PLAN-CL-53`); the push stage's credential barrier as a call of `git.commit_and_push` (`plan-marshall-mcp`; the step's credential stage is the one the barrier calls, built here); the `domain-detect` operation (`PLAN-AR-07`); the surfacer detectors themselves.
- Owed outside: see Provenance (`plan-marshall-mcp`, `pm-mcp-clients`, `PLAN-AR-07`).
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass): `HiddenCharacters` is `PLAN-CL-81`'s (`core/text/`), consumed here; the `ext-point-sanity-check-step` registry is this plan's deliverable 1; the `hidden_characters` refusal of a submit is this plan's deliverable 2.
- Operator (2026-12-11, grilling pass 3, I8): Deliverable 2's ledger-text check moves to `pm-core` beside `HiddenCharacters` (`core/text/`); `PLAN-CL-10`'s `pm-core` writers call it; whichever of `PLAN-CL-10` and this plan lands second wires the call (a soft order, no edge); "nothing written" is shown over `PLAN-CL-10`'s draft write if it has landed, else reported met by form.
- Orchestrator (2026-12-11, grilling pass 3, F-8, ~75 %): `PLAN-CL-54` is no longer a prerequisite of this plan (this spec states no use of it), and `PLAN-CL-53` becomes a soft order instead of a prerequisite: the team file's protected-path admission is its, and this plan's code compiles against nothing of it.
- Operator (2026-12-11, grilling pass 2, H1): a wait on a sibling epic's plan holds the emit only where this plan's own code calls the operation or compiles against a type that plan builds; `domain-detect` (`PLAN-AR-07`) enters deliverable 5 as a value (the detected domains), so it does not hold the emit.
- Orchestrator (2026-12-11, grilling pass 4, F-19, ~85 %): this plan is the gate for `PLAN-CL-49` (its `Depends on` names this plan; its deliverable 2 reads the `dependencies` step of deliverable 3).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- A step reads git, the change ledger and the offline listing only: no model call and no network. The step never prints a credential's value. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: no sanity-check class exists in `pm-*/src/main` (`grep` finds the word in `workflow.dsl.UnitFrontmatterReader`'s and `SecretRedactor`'s unrelated text only); the specification is `phase-workflows/09-sanity-check.adoc` and `state-catalogue/20-sanity-check.adoc`.
- OBSERVED: the change ledger schema holds the test files with their diff digest and the failed tests (`change-ledger-record.schema.json:91`, `:104`).
- OBSERVED: the credential redactor is `SecretRedactor` in `pm-core` (`core/queue/SecretRedactor.java`); the ingestion validator with the instruction rule table is in `pm-runtime` (`runtime/ingest/IngestionValidator.java`), which `pm-workflow` may not depend on.
- OBSERVED: the self-review outcomes `reviewed`, `not_covered`, `not_run` and the reasons are in `domain-extensions/05-recipes-and-extension-points.adoc:68-70`.
- HYPOTHESIS: the offline dependency listing is a build job the assembly runs per build system and hands to the step as text; verify first that no build operation of this repository produces it, and if none, the port is the whole in-repo share and the job is owed.
- HYPOTHESIS: the decision-log record `sanity.item` needs the writer of `PLAN-CL-32`; verify first whether it has landed, and if not, the decided-once filter takes the decisions through a port.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SanityItem.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SanityStepResult.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SanityStep.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SanityRun.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/MarkersStep.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/AddedLinesStep.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/DependenciesStep.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/FixProofStep.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SurfacerSelection.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/package-info.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/SanityTeamFiles.java` (new)
- `pm-core/src/main/resources/de/planmarshall/core/store/sanity-dependencies.schema.json` (new)
- `pm-core/src/main/resources/de/planmarshall/core/store/sanity-markers.schema.json` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/SanityRunTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/MarkersStepTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/AddedLinesStepTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/DependenciesStepTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/FixProofStepTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/SurfacerSelectionTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/SanityTeamFilesTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java`
- `pm-workflow/doc/developer/workflow-sanity.adoc` (new)
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/adr/workflow-finalize/NNN-a-sanity-step-reads-only-values.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-the-sanity-team-files.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/finalize-pipeline-and-merge.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SanityStepRegistry.java` (new, name at outline; the `ext-point-sanity-check-step` registry)
- `pm-core/src/main/java/de/planmarshall/core/text/LedgerTextCheck.java` (new, name at outline; the `hidden_characters` refusal of a submit, beside `HiddenCharacters`, I8)
- `pm-core/src/test/java/de/planmarshall/core/text/LedgerTextCheckTest.java` (new)
- `pm-core/doc/developer/core-text.adoc` (the guide of `core.text`, `PLAN-CL-81`'s; name read at outline)
- The `pm-core` ledger writers of `PLAN-CL-10` (the call of `LedgerTextCheck`, only if `PLAN-CL-10` has landed first; files named at outline)
- Read only: `doc/specification/phase-workflows/09-sanity-check.adoc`, `doc/specification/state-catalogue/20-sanity-check.adoc`, `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc`, `doc/specification/job-runtime/03-parsers-and-gates.adoc`, `doc/specification/model-work/08-epic-coordination.adoc`, `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`, `pm-core/src/main/java/de/planmarshall/core/text/HiddenCharacters.java` (`PLAN-CL-81`'s), `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/IngestionValidator.java`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-40, PLAN-CL-81
- Waits outside this epic: `PLAN-AR-07` (`domain-detect`, for deliverable 5); it does not hold the emit (H1): `SurfacerSelection` takes the detected domains as a value, so no code of this plan calls `domain-detect` or compiles against a type of `PLAN-AR-07`. The offline dependency listing job and the units are the assembly's.
- Sequencing note (orchestrator, 2026-12-10): the shared hidden-character table `HiddenCharacters` is built by PLAN-CL-81 deliverable 4; this plan consumes it and does not build a second one.
- Soft order after `PLAN-CL-53` (no edge since grilling pass 3, F-8): it admits exactly the server-written `.marshall/sanity/<check>.json` through its protected-path matcher; this plan's code compiles against nothing of it.
- Soft order with `PLAN-CL-10` (no edge, I8): whichever of the two lands second wires the `LedgerTextCheck` call into `PLAN-CL-10`'s `pm-core` writers.
- Soft dependency: `PLAN-CL-32` (the decision-log record `sanity.item`), read through a port until it has landed (edge policy G4: no hard edge).
- Gate for `PLAN-CL-49` (F-19): its deliverable 2 reads the sanity `dependencies` step of deliverable 3 (the offline read of the build's third-party coordinates) for the third-party half of its delta.
- Sequencing: deliverable 1 first; 2 to 4 are independent of each other after it; 5 is independent of 1 to 4 and may run first.
- Overlaps: `workflow-finalize.adoc`, `finalize/package-info.java` and `doc/plans/finalize-pipeline-and-merge.adoc` with `PLAN-CL-54`, `-55`, `-56`; `core-store.adoc` with every `core.store` plan; `core/text/` with `PLAN-CL-81`; `PLAN-CL-10`'s `pm-core` ledger writers with `PLAN-CL-10` (the call wired by the second to land); the hidden-character table with any plan that edits `IngestionValidator` of `pm-runtime` (the register lists no such plan for this epic; read it at outline). The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-57-finalize-sanity-check-phase.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
