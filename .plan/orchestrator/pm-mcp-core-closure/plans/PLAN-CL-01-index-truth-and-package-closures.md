# PLAN-CL-01: Index truth and package closures

epic: pm-mcp-core-closure
workstream: WS-01-closure-and-index-truth
lane: runbook
package: worker-activity, supervision-scenarios, client-profile-measured-values, job-confinement-and-environment, phase-sub-workflows (index and file corrections only)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-01-index-truth-and-package-closures.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R05, R07, R08, R18, R19, R22. (R10 and R20 no longer apply: the plan writes no test and no Java since the close of `decision-log-renames` moved to PLAN-CL-32 D4, grilling pass 2, H3.)

## Objective

The index `doc/plans/README.adoc` and five package files no longer say what the code says: two packages are built but stand `open`, two carry tails that only another repository can close, one task contradicts a later package, and several `Relies on` cells name packages that are done. This plan makes the index true to the code at its head, closes the two packages that are built, records the blocked tails with their named outside dependency, and writes the register of everything this repository owes to or waits for from another repository, so that no later plan has to rediscover it. It changes no production code.

## Provenance

- New plan (no old deliverable). Sources: the re-grounding of the index at `820d9a5c` and `d9f4aa11`; the old epic's `owner-register.md` § E (owed outside) and the list of owed-outside defects that its closing carried. Copies taken at the predecessor's closing preparation (2026-12-11) sit in this epic's tree: `restructure/predecessor-owner-register.md` and `restructure/predecessor-open-defects-and-watches.md`; the routing of 2026-12-11 names these owed-outside entries for deliverable 3: R01 (manage-references head, plan-marshall), R05 (assembly registry test, rows, groups, DSL-49), R06 (`SocketBinding.writeRecord` `format_version`), R08 (`phase-1-init.pmwf`, finalize unit, epic-queue proviso, `judge_check` mirror), R15 (detached-base evidence gap, marketplace), R17 (three spec contradictions from PLAN-V2-210), R18 (shipped profiles vs the adjacency refusal), R22 (assembly wiring of `LandingStepComposition.merge`), R23 (the sink's project-level hold), R43 (`RoleGrader` production caller), R44 (eligibility gate wiring), R46 (`ServedModelWatch`, PM-WATCH-CLIENT-20), R54 (Wa40 launcher subreaper), and from the five last landings: the decision answer route and its scope-lock transaction (PLAN-V2-23), the call of module discovery from `setup.discover-modules` (PLAN-V2-14), the product-template test and serving the rendered bytes with their digest (PLAN-V2-52), pm-api's profile drift (`opencode.ask_user`, pm-mcp-clients).
- Package `worker-activity` tasks 1 to 7: all built (Claim Labels) — deliverable 1.
- Package `supervision-scenarios`: deterministic half built, D6 and D7 owed to `plan-marshall-mcp` `pm-conformance` — deliverable 1 and the register of deliverable 3.
- Package `decision-log-renames`: its close (the amendment-source refusal test, the row flip, the deletion of the package file) moved to PLAN-CL-32 D4, which replaces `IntentRecord.Decider` (grilling pass 2, H3); not this plan's.
- Package `phase-sub-workflows` task 10 (self-review results per constraint) — obsolete, deliverable 2.
- Packages `client-profile-measured-values` (tasks 1, 3, 4, 5) and `job-confinement-and-environment` (the enforcement tail) — blocked tails recorded, deliverable 2; their open in-repository tasks stay with PLAN-CL-72 and PLAN-CL-73.
- Stale `Relies on` cells (regr-F notes) — deliverable 2.
- Foreign halves of every package (regr-A to regr-G) — the register, deliverable 3; the items the grilling pass 2 of 2026-12-11 placed outside (from PLAN-CL-43, PLAN-CL-56, PLAN-CL-24 and PLAN-CL-19) and the three the grilling pass 3 placed (I8 from PLAN-CL-50 and PLAN-CL-57, F-10 from PLAN-CL-53, G-7 from PLAN-CL-86) — deliverable 3; the tails of PLAN-CL-70 to PLAN-CL-73 are written by those plans (grilling pass 3, A-4, A-5). The Wa-series and `E`-series ids below are those of the old epic's `owner-register.md`.

## Deliverables

1. **Close the two built packages: `worker-activity` and `supervision-scenarios`.** Per Project Setup (§ Planning the Work) each row is set to `done`, keeps no link, and its package file is deleted; the row stays so that a dependency on it still resolves. Each flip names, per task, the class and the test that carry it (tasks 1 to 7 of `worker-activity`: the mapping, the journal, the observed file changes, the off-track signals, the activity endpoints, the stage `events`); a task whose proof is a synthetic fixture says so. What the package files still owe outside (`worker-activity`'s live observation on a real harness and the compiled thresholds against recorded envelope tasks, `PM-WATCH-DISP-68`; `supervision-scenarios` D6 and D7 for `pm-conformance`) moves to the register of deliverable 3 before the file is deleted, and the watch items stay. The `done` of both rows stands although each keeps a tail: the tails are wholly other repositories' and are register entries (grilling pass 2, H11). `doc/Traceability.adoc` is checked for `PM-WORK-7`, `PM-WORK-3`, `PM-SEC-1`, `PM-TEST-4` and `PM-TEST-6`: a missing `Implementation:`, `Verified by:` or `Documentation:` line of what these two packages built is added.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
2. **Correct the rows and the package files that disagree with the code.** (a) `phase-sub-workflows` task 10 (`phase-sub-workflows.adoc:24`) and the clause of its _Done When_ that tests it are removed as obsolete, and so is the mention in the `change-map` row; the later package `self-review-submission-shape` (task 1) removes exactly those result lists. (b) `client-profile-measured-values` and `job-confinement-and-environment` each gain a section _Blocked outside_ that names every task still waiting and its outside dependency (`plan-marshall-mcp` / `question-loop-follow-up` and the `pm-api` values in `pm-mcp-clients` for the first; `pm-mcp-clients` / `exec-hardening` for the enforcement, the launch-report member, the CLI git variant and the acceptance of unenforced egress for the second); their rows stay `open` while PLAN-CL-72 and PLAN-CL-73 still own an in-repository task, and the section is what makes the later flip to `blocked` mechanical. The `Remaining` text of `job-confinement-and-environment` that the code has overtaken is corrected: the `paths` stage exists (`PathsStage.java`). (c) The `Relies on` cells that name a package that is `done` or the wrong edge are fixed, each with the evidence in the pull request body; the verified ones are `self-review-submission-shape` and `initial-lane-router` (`z3-deferred-code-removal` is `done`), and the cells named under HYPOTHESIS in the Claim Labels are verified first and fixed or left with the reason.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
3. **Write the register of what is owed outside this repository.** One document lists every item of this repository that only another repository, the operator or a package without a plan can close, each with: the item, its source (package, old `owner-register.md` id or a staged plan), what is owed, the recipient repository and package (`plan-marshall-mcp`, `pm-mcp-clients`, `plan-marshall-documentation`, `pm-mcp-parent`, `plan-marshall`, the operator), and which package of the index waits on it. The sources are the old epic's `owner-register.md` § E, the `Owed outside` lists of the staged specs of the three successor epics (`.plan/orchestrator/pm-mcp-core-{closure,providers,architecture}/plans/*.md`), the two packages of deliverable 1 and the tails of deliverable 2. The register also receives the items the grilling pass of 2026-12-11 placed outside: the review ingestion and the participation-records writer (`automatic-review`, `plan-marshall-mcp`, from PLAN-CL-56); the report kind `project.onboarded` (the onboarding unit `project-onboarding-unit`, no plan of this epic, from PLAN-CL-20); the needs-operator kinds with no producer in this epic (from PLAN-CL-24, for example `credential` and `bundle_drift`); the registration of the evidence-gathering job (`plan-marshall-mcp`, from PLAN-CL-41). (The measurement of PM-WATCH-CLIENT-1 and -2 is PLAN-CL-71's tail; PLAN-CL-71 D4 writes it, grilling pass 4, A-1.) The grilling pass 2 of 2026-12-11 places four more: (a) running PLAN-PV-09's trial merge at the re-plan checkpoint and handing the result to PLAN-CL-43 (`plan-marshall-mcp`, from PLAN-CL-43); (b) the commit and push of PLAN-CL-56's ADR renumbering (`plan-marshall-mcp`, from PLAN-CL-56); (c) the correction of `roadmap.adoc:706` in `plan-marshall-documentation`, whose ended-work item says "a deleted one as its tombstone" while the specification (`timeouts/03-retention-harness-config.adoc:76`) and the use case (`07-system.adoc:234`) leave a deleted plan out of ended work (from PLAN-CL-24); (d) the adapters of PLAN-CL-19's ports `WaitObservation` and `RunCancelPort` over the PV operations (`plan-marshall-mcp` assembly, from PLAN-CL-19). The grilling pass 3 of 2026-12-11 places three more: (f) the send-time three-check outbound text pipeline (hidden characters, the Markdown stage, the credential table; `phase-workflows/05-finalize-review-metrics-descriptor.adoc:310`, PM-WATCH-PHASE-132) — this repository builds only the hidden-character check (`HiddenCharacters`, PLAN-CL-50 and PLAN-CL-57), the pipeline at the send is `plan-marshall-mcp`'s (I8); (g) re-pinning the golden copy of the Harness Integration Table that PLAN-CL-53 commits in `pm-core` test resources whenever `pm-mcp-clients` changes the table (`pm-mcp-clients`, then this repository's re-pin; from PLAN-CL-53, F-10); (h) the re-computation of `config_hash` at every phase handshake (the assembly, `plan-marshall-mcp`; the owed line of PLAN-CL-86, listed once, G-7). The items that PLAN-CL-70, PLAN-CL-71, PLAN-CL-72 and PLAN-CL-73 leave outside (among them PM-WATCH-CLIENT-6 and PM-WATCH-EXT-23 of PLAN-CL-71) are not written by this plan: each of those plans writes its own tails into the register and flips its own index row (grilling pass 3, A-4, A-5). The register lives in `doc/plans/owed-outside.adoc` (Standing Constraints); the index links it. An item whose recipient has no package is listed as `unowned` with the operator's name, never dropped.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the staging read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: both rows read `done` without a link, both package files are gone, each of the seven `worker-activity` tasks and the deterministic half of `supervision-scenarios` is named with its class and test, and every owed line of the two files is a register entry; the Traceability lines named exist.
- D2: no document under `doc/plans/` says the self-review results per constraint, non-goal and decision are built or owed (an `architecture search --content` finds none); both blocked-tail sections name a recipient; every changed `Relies on` cell carries its evidence in the pull request body; every link resolves.
- D3: the register exists as `doc/plans/owed-outside.adoc`, every item has a recipient or the word `unowned`, and the index links it; no owed-outside item of a staged spec of the three successor epics (closure, providers, architecture) other than those of PLAN-CL-70 to PLAN-CL-74 (each writes its own; PLAN-CL-74 since grilling pass 4, A-17), nor one of the four items the grilling pass of 2026-12-11 placed, the items (a) to (d) of grilling pass 2 or the items (f) to (h) of grilling pass 3 (deliverable 3), is missing; the register carries no line owing `not_in_plan` / `NOT_IN_PLAN` to `pm-api` (`NodeState.NOT_IN_PLAN` exists in `pm-mcp-clients`), and no tail of PLAN-CL-70 to PLAN-CL-73 is written by this plan.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** any production code and any test; the close of `decision-log-renames` (its amendment-source refusal test, its row flip and the deletion of its package file: PLAN-CL-32 D4); the flip of `epic-ledger-records` (the later of PLAN-CL-81 and PLAN-CL-84) and `harness-names-in-code` (PLAN-CL-02); the acts of PLAN-CL-70, PLAN-CL-71, PLAN-CL-72 and PLAN-CL-73, each of which flips its own index row (`profile-verification-stages` by PLAN-CL-70; `client-profile-rendering` by PLAN-CL-71; `question-continuation` and `client-profile-measured-values` by PLAN-CL-72; `job-confinement-and-environment` by PLAN-CL-73) and writes its own tails into `doc/plans/owed-outside.adoc` after this plan created it (grilling pass 3, A-4, A-5); likewise PLAN-CL-74 flips `transcribe` and writes its own tails (grilling pass 4, A-17); the specifications and the other repositories.
- **Owed outside:** this plan owns the register, so it owes nothing further; the register lists, among others, the assembly's production callers (the supervision loop, the stage runner's caller, the question reader), `supervision-scenarios` D6 and D7 (`plan-marshall-mcp` `pm-conformance`, `worker-integration-tests`), the `pm-exec` enforcement (`pm-mcp-clients` `exec-listed-read-set`, `exec-socket-list`, `exec-hardening`), the concept `Job Confinement` (`plan-marshall-documentation`), the pre-commit idempotency of `pm-mcp-parent` (E22) and the routes and `.pmwf` unit text of the parked packages (E26).
- **Operator decisions still owed (R07):** none.
- **No ADR** is expected; if a decision is taken, the next free number of its directory is read at outline time and renumbered against `origin/main` before finalize (R11).
- R08: the index is rewritten only where a row is wrong; no row of a package this plan does not close is removed. Where PLAN-CL-02 to PLAN-CL-86 flip their own row, they rebase on this plan.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the owed-outside register lives in `doc/plans/owed-outside.adoc` (~90 %). The home is settled; the outline does not ask again.
- Operator (2026-12-11, grilling pass 2, H3): the close of package `decision-log-renames` (the refusal test of an old amendment source, the row flip, the deletion of the package file) moves to PLAN-CL-32 D4, which replaces `IntentRecord.Decider`; this plan drops it, and its deliverables are renumbered (the register is deliverable 3).
- Operator (2026-12-11, grilling pass 2, H11): the `done` of `worker-activity` and `supervision-scenarios` (deliverable 1) stands; their tails are wholly other repositories' and go into the register.
- Orchestrator (2026-12-11, grilling pass 2): the register (deliverable 3) also receives the items (a) to (e) that the grilling pass 2 placed outside: the trial-merge run for PLAN-CL-43 (H1), the commit and push of PLAN-CL-56's ADR renumbering (H21), the correction of `roadmap.adoc:706` (PLAN-CL-24), and the adapters of PLAN-CL-19's ports `WaitObservation` and `RunCancelPort`. (Its item (e), PM-WATCH-CLIENT-6 and PM-WATCH-EXT-23, is revised by grilling pass 3, A-4: PLAN-CL-71 writes those lines itself.)
- Orchestrator (2026-12-11, grilling pass 3, A-4, ~90 %): PLAN-CL-70, PLAN-CL-71, PLAN-CL-72 and PLAN-CL-73 write their own tails into `doc/plans/owed-outside.adoc` and flip their own index rows; this plan's former item (e) of deliverable 3 is dropped and its Out-of-scope names those acts as theirs.
- Operator (2026-12-11, grilling pass 3, I8): the send-time three-check outbound text pipeline (PM-WATCH-PHASE-132) is owed to `plan-marshall-mcp`; the register carries it as item (f).
- Orchestrator (2026-12-11, grilling pass 3, F-10, ~85 %): re-pinning the golden copy of the Harness Integration Table when `pm-mcp-clients` changes it is owed outside; the register carries it as item (g).
- Orchestrator (2026-12-11, grilling pass 3, G-7, ~85 %): the re-computation of `config_hash` at every phase handshake is owed outside (PLAN-CL-86's owed line); the register lists it once, as item (h).
- Orchestrator (2026-12-11, grilling pass 3, D-3, ~95 %): an owed-outside line about `not_in_this_plan` / `NOT_IN_PLAN` in `pm-api` is void (`pm-mcp-clients` `NodeState.java:28` carries `NOT_IN_PLAN`); the register does not list it.
- Orchestrator (2026-12-11, grilling pass 4, A-1, ~80 %): the measurement line of PM-WATCH-CLIENT-1 and -2 is dropped from deliverable 3; PLAN-CL-71 D4 writes it as its own tail.
- Orchestrator (2026-12-11, grilling pass 4, A-2, ~90 %): the D3 Done-when excludes the owed items of PLAN-CL-70 to PLAN-CL-73 (each writes its own), and grilling pass 2 placed four more items ((a) to (d)), not five.
- Orchestrator (2026-12-11, grilling pass 4, A-17, ~75 %): PLAN-CL-74 now builds on this plan, flips its own row `transcribe` and writes its own tails into the register; this plan writes none of them.

## Claim Labels

- OBSERVED: the index rows of `worker-activity` (`README.adoc:42-46`) and `supervision-scenarios` (`:60-64`) read `open`; `epic-ledger-records` (`:150-154`) reads `open` with `nothing` after #847.
- OBSERVED: `worker-activity` tasks are built: `ActivityEventMapper`, `ActivityRecorder`, `ActivitySignal`, `WorkerActivityPump`, `FileChangeObserver`, `OffTrackDetector` (`pm-runtime/.../runtime/worker/`), `ActivityJournal`, `ActivityEntryCodec`, `ActivityEventMapping` (`pm-core/.../core/queue/`), `ActivityService`, `ActivityStream`, `ActivityPage` (`runtime/web/`), the stage `events` (`StandardStages.java:77-78`, `EventsEvaluation`). The recorded fixture `usage-acme-per-turn.json` is synthetic (`runtime/launch/recorded/README.adoc:8`).
- OBSERVED: the deterministic half of `supervision-scenarios` exists as `ScenarioReplayRunner`, `ScenarioScript`, `WorkerFaultScenarios` (`pm-workflow/src/test/.../scenario/`); D6 and D7 are `plan-marshall-mcp`'s (`supervision-scenarios.adoc:15-28`, ADR `workflow-scenario/007`).
- OBSERVED: `phase-sub-workflows.adoc:24` (task 10) asks for the self-review results per constraint, non-goal and decision; `self-review-submission-shape.adoc:15` removes the result lists with their tests; `README.adoc:237` (`change-map`) still names the former.
- OBSERVED: `README.adoc:300-310` give `z3-deferred-code-removal` (row `done`, `:18-21`) as the dependency of `self-review-submission-shape` and `initial-lane-router`.
- OBSERVED: `PathsStage.java` exists in `pm-runtime/.../runtime/verify/`; `job-confinement-and-environment.adoc:69-70` still calls it owed.
- HYPOTHESIS: the cells `question-continuation` -> `client-profile-measured-values` (its open tasks 3, 5, 6 need no measured value), `chat-narrative` -> `re-planning`, and `epic-decomposition` / `epic-review` -> `epic-surface-and-ended-acts` are stale or missing — confirm or refute at the package files' own task text (verify-at-outline); the pair `start-source-intake` / `start-from-clients` is NOT touched: the row of `start-from-clients` records the coupling on purpose.
- Verify-first clause: the outline re-reads the index, the five files and the Traceability lines at the head of `main`; a refutation of a flip loops back to re-scope.

## Expected Surface

- OBSERVED: `doc/plans/README.adoc`
- OBSERVED: `doc/plans/worker-activity.adoc` (deleted)
- OBSERVED: `doc/plans/supervision-scenarios.adoc` (deleted)
- OBSERVED: `doc/plans/client-profile-measured-values.adoc`
- OBSERVED: `doc/plans/job-confinement-and-environment.adoc`
- OBSERVED: `doc/plans/phase-sub-workflows.adoc`
- HYPOTHESIS: `doc/plans/owed-outside.adoc` (new; the home settled by the delegated decision of 2026-12-10)
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): the other package files (their own plan edits them; `doc/plans/decision-log-renames.adoc` is PLAN-CL-32's), any production or test class.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlap: `doc/plans/README.adoc` is edited by every plan that flips its own row; this plan lands first so they rebase on a true index. `doc/plans/phase-sub-workflows.adoc` is also edited by PLAN-CL-40 and `doc/plans/client-profile-measured-values.adoc` by PLAN-CL-72, `doc/plans/job-confinement-and-environment.adoc` by PLAN-CL-73: this plan goes first. `pm-core/doc/` is untouched, so it is disjoint from PLAN-CL-05 and PLAN-CL-06 apart from `doc/Traceability.adoc` [append].

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-01-index-truth-and-package-closures.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
