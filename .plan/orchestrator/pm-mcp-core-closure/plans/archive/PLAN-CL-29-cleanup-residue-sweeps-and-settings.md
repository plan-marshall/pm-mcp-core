# PLAN-CL-29: The residue sweeps, the sweep run and the cleanup settings

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: cleanup (task 1 (the two classes: the residue sweeps and the sweep's run surface), task 2 (the settings) and task 7 (unenrolment))

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-29-cleanup-residue-sweeps-and-settings.md` and is queued as one row file, `queue/PLAN-CL-29.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20. (R10: every claim is proved by a test that fails first; R16: `pm-runtime` code; R14: the stores a sweep removes from are durable `core.store` protocols.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-start.adoc` (the sweep), `pm-runtime/doc/developer/runtime-config.adoc` (the settings) and `pm-core/doc/developer/core-store.adoc` (the unenrolment); ADR directories `pm-runtime/doc/adr/runtime-start/` and `pm-runtime/doc/adr/runtime-config/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-logging` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Let the runtime remove technical residue by itself, and let the operator see and run what the next pass would remove. The periodic sweep has one step today, the re-judgement of pending entries. The plan adds the steps of the specification's Residue list, each under the evidence rules of the removal sweeps and each removal as one audit record, the sweep's run surface (the listing, the run at once, the counts, the instant, the size of the machine store), the resolver of the cleanup and retention values with their sources, and the unenrolment record the cleanup of PLAN-CL-31 reads. Work history is never swept: it goes through the cleanup journal and its decisions (PLAN-CL-30, PLAN-CL-31).

## Provenance

- PLAN-V2-74 D1 ("Implements ..."): dropped, a statement.
- PLAN-V2-74 D2 (residue of the stores: workspace technical rows, ended task and job records; package task 1): deliverable 1. Its retired lesson bodies are PLAN-CL-68 deliverable 2's (`RetiredLessonBodiesSweep`), the single owner of that sweep.
- PLAN-V2-74 D3 (residue of the filesystem: daemon store directories, job-private directories, temporary files and caches, rotated audit files; package task 1): deliverable 2.
- PLAN-V2-74 D8 (the sweep's run surface, `pm-operator sweep` logic and the disk-use measurement; package task 1): deliverable 3.
- The settings of PLAN-V2-74 D4 (the durations and their resolver; package task 2): deliverable 4. The due check (package task 3) is PLAN-CL-31.
- The unenrolment of PLAN-V2-74 D4 and package task 7 (the `unenrolled_at` writer): deliverable 5.
- PLAN-V2-74 D5 and D6: PLAN-CL-30; D7 and the due check of D4: PLAN-CL-31. D9 (the endpoints and the verbs, foreign) and D10 (a junk deliverable): dropped.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The residue steps of the stores (tests first, R10, R16).** Sweep steps next to `PENDING_ENTRY_RECORDS`: the workspace scope's technical rows older than `retention.workspace_rows_days` (closed findings, the metrics rows of its own tasks, answered questions, closed decisions whose facts are no longer referenced with their facts snapshots, screen verdicts; the metrics rows of a plan excepted), ended queue task records and the records of ended jobs of the workspace, machine and worker scopes older than `retention.task_records_days`. Retired lesson bodies are not swept here: their sweep is PLAN-CL-68 deliverable 2's. Each removal is its own transaction of its scope with one audit record, and each step is judged by the evidence rules (`doc/specification/store-schemas/13-leases-integrity-testing.adoc#evidence-based-removal-sweeps`): a row whose evidence cannot be read is `skipped_no_evidence`, never removed. The quiet-window retirement of `arch-constraint` lessons stays an act of `pm-operator sweep --apply`, never a step (deliverable 3 calls it). These steps select by an age window, which the `SweepStep` contract forbids today (`SweepStep.java:19`, "never from an age"): this deliverable owns the amendment of that contract, the retention kind of step, which removes only on positive end evidence plus a recorded instant older than its window, written in the `SweepStep` Javadoc and recorded in one ADR of `runtime-start` (D-10); PLAN-CL-68's `RetiredLessonBodiesSweep` takes the same kind. Done when: the `SweepStep` Javadoc and the ADR state the retention kind, and a row with end evidence but no recorded instant past its window is not selected; a row older than its period is removed with one audit record, a younger one stays; an open item and a row of a plan are never selected; a row without readable evidence is skipped and counted; an empty population is the explicit state `none`; each fails at `820d9a5c`, where `SweepStep.Name` has `PENDING_ENTRY_RECORDS` alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The residue steps of the filesystem (tests first, R10, R16).** Sweep steps for the daemon store directories of a write-set digest that is no longer the project's (`BuildDaemonStore`), the job-private directories of ended jobs, temporary files and caches, and the rotated audit files older than `audit_rotation.retain_days` (whole files, `logs/audit-*.jsonl`, `0` keeps them; the index entries of `audit-index.jsonl` are never removed). A removal never follows a link out of the directory it removes. Done when: each kind is removed once past its rule with one audit record; a directory still of the current digest stays; a link in a removed directory is unlinked and its target untouched; an index entry of a removed rotated file stays; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert
3. **The sweep's run surface (tests first, R10, R16).** The logic of `pm-operator sweep`: the listing of what the next pass would remove with its evidence (`sweep`, and `sweep --machine` for the machine's files), the run at once (`--apply`), the counts per step with the instant of the pass, and the disk-use step that measures the size of the machine store and records it with when it was measured, for the metric `runtime.disk.machine_store`, by implementing the port `MachineStoreSize` that PLAN-CL-26 declares in `runtime.metrics` (Operator (2026-12-11, grilling pass 2, H5)). Listing and applying are the same pass over the same evidence: what the list names is what the run removes. `--apply` also calls the quiet-window retirement of `arch-constraint` lessons, which PLAN-CL-67 deliverable 4 exposes as a function, through a port this plan declares (EasyMock in the tests; the caller wires PLAN-CL-67's function; edge policy G4, no edge). Done when: a listing removes nothing and names each candidate with its evidence; `--apply` removes exactly the listed items and calls the retirement port once, a listing never; each step reports its count and the pass its instant; the size is `unavailable`, never `0`, when it cannot be measured; the port answers the last measured size with its instant; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The cleanup settings (tests first, R10, R16).** `CleanupSettings` resolves each value with its source (`project`, `machine`, `default`; the specification's names, `store-schemas/07-project-configuration.adoc:72`, where `default` is the compiled default): the durations `cleanup.plans_after_days`, `epics_after_days`, `logs_after_days` (a project's own value wins for its items) and `reports_after_days`, `unenrolled_after_days` (the machine's alone), each an integer of at least `7` or `never`, default `30`; `cleanup.remind_after_days` of at least `1`; the retention values of the first deliverables with their floor `0`. The resolver builds on `CleanupDuration`, `CleanupDurations` and `EffectiveConfigKeys`, and decides a project value over the machine's through `ProjectValueProposal` (`pm-core` `core.config`), the one rule of ADR `core-config/010` (`pm-core/doc/adr/core-config/010-one-rule-decides-every-project-value-over-the-machine-s.adoc`); it states no second rule. A value below its floor and a project value for a machine-only key are refused. Done when: a project value wins over a machine value for the three project-level durations and its source says `project`; a project value for `reports_after_days` is refused; `never` and `7` are accepted and `6` is refused; the source of each value is reported; each fails at `820d9a5c`, where no resolver reads a project value over a machine value.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The unenrolment record (tests first, R10, R14).** `ProjectStore` gains the writer of `unenrolled_at` into `store.json` (the project store identity already has the component, `ProjectStoreIdentity.java:30-35`); the acts call it: `Enrolments.unenrol` (`pm-runtime/.../runtime/enrolment/Enrolments.java:205`) writes it when a project is unenrolled, and `Enrolments.enrol` (`:152`) clears it when the project is enrolled again; the store is a cleanup item from then on and never residue. Done when: unenrolling through `Enrolments.unenrol` records the instant once and a second unenrolment keeps the first; enrolling again through `Enrolments.enrol` removes it; the identity round-trips with and without it; each fails at `820d9a5c`, where `ProjectStore` has `create` and `readIdentity` alone. The documentation of the package goes with it: the guides, the condensed specification sections of the sweep and the retention settings, the Traceability rows, and the package file narrowed to the tasks built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a residue kind whose store this plan could not reach is listed as not built.

## Standing Constraints

- **Out of scope:** the cleanup journal and the decisions (PLAN-CL-30); the due check, the job formation and the deletion of work history (PLAN-CL-31); the sweep of retired lesson bodies (PLAN-CL-68 deliverable 2); the read reports' deletion; the sweep schedule and its heartbeat (they exist).
- **Owed outside:** `pm-operator sweep`, `pm-operator project unenrol` and `GET /api/v1/system/cleanup` with its decision routes (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`; the CLI and web app of `plan-marshall/pm-mcp-clients`); the unenrolment act's route.
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass 2): the source of a compiled default is named `default`, the specification's name (`store-schemas/07-project-configuration.adoc:72`), not `compiled_default`.
- Operator (2026-12-11, grilling pass 2, H5): deliverable 3 implements the port `MachineStoreSize` of the `runtime.disk.machine_store` figure that PLAN-CL-26 declares in `pm-runtime` `runtime.metrics`; this plan follows PLAN-CL-26.
- Orchestrator (2026-12-11, grilling pass 3, D-2/G-5, ~85 %): deliverable 1 drops the retired lesson bodies; PLAN-CL-68 deliverable 2 (`RetiredLessonBodiesSweep`) is the single owner of that sweep.
- Orchestrator (2026-12-11, grilling pass 3, D-10, ~85 %): `unenrolled_at` is written in the unenrol act and cleared in the enrol act of `Enrolments` (`pm-runtime/.../runtime/enrolment/Enrolments.java`), which joins the surface with its test.
- Orchestrator (2026-12-11, grilling pass 3, G-6, ~85 %): unchanged: PLAN-CL-86 switches this plan's compiled defaults to its table (the G15 bullet below).
- Orchestrator (2026-12-11, grilling pass 4, D-15, ~70 %): `CleanupSettings` decides a project value over the machine's through `ProjectValueProposal`, the one rule of ADR `core-config/010`.
- Orchestrator (2026-12-11, grilling pass 4, G-21, ~70 %): deliverable 3's `--apply` calls PLAN-CL-67 deliverable 4's quiet-window retirement, exposed there as a function, through a port declared here (edge policy G4, no edge).
- Orchestrator (2026-12-11, grilling pass 4, G-22, ~70 %): PLAN-CL-68 deliverable 2's `RetiredLessonBodiesSweep` follows this plan's evidence rules and list-and-apply contract; the two plans declare the overlap, no edge (revised by pass 5, K-4: a hard edge PLAN-CL-68 → PLAN-CL-29).
- Orchestrator (2026-12-11, grilling pass 5, K-4, ~80 %): hard edge PLAN-CL-68 → PLAN-CL-29: PLAN-CL-68's list-apply equality needs this plan's sweep run surface (deliverable 3), which does not exist at `main` (`SweepStep` has `name()` and `run(projectId, at)` only).
- Orchestrator (2026-12-11, grilling pass 5, D-10, ~70 %): deliverable 1 owns the amendment of the `SweepStep` contract (the retention kind: positive end evidence plus a recorded instant older than the window), recorded in its ADR; PLAN-CL-68 points to it.
- **ADR rule (R11):** the next free number in `pm-runtime/doc/adr/runtime-start/` and `runtime-config/` at outline time, renumbered against `origin/main` before finalize and after every rebase.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. Shipped `.properties` and `.schema.json` files stay byte-stable (`local-config.schema.json` and `machine-config.schema.json` are read, not changed).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the split of the old PLAN-V2-74 D4 stands: the settings resolver and the `unenrolled_at` writer here, the due check in PLAN-CL-31 (~85 %).
- **Compiled defaults until PLAN-CL-86 lands** (Operator decision (2026-12-11, grilling G15)): the configuration model (effective-configuration resolver, compiled-defaults table, `config_hash`) is PLAN-CL-86's. Until it lands, `CleanupSettings` reads its compiled default values (source `default`) from their owners' current constants (`CleanupDuration`, `CleanupDurations` and the retention owners), invents none and builds no compiled-defaults table of its own; when PLAN-CL-86 lands, its table becomes the source of the values of source `default`.

## Claim Labels

- OBSERVED: `SweepStep.java:40` names `PENDING_ENTRY_RECORDS` as its only step, and the specification says the sweep's only step today is the pending-entry re-judgement (`doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:46-57`).
  - verdict: corroborated | checked_at: a6fe02b01 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SweepStep.java:40 holds PENDING_ENTRY_RECORDS alone
- OBSERVED: `CleanupDuration` and `CleanupDurations` exist in `pm-runtime/.../runtime/config` (floor 7, default 30, `never`; `remindAfterDays` at least 1); `pm-core/.../core/config/EffectiveConfigKeys.java:145-147,182-185` and `local-config.schema.json:55-62,181` carry the `cleanup.*` and `retention.*` keys; no resolver reads a project value over a machine value with its source.
  - verdict: corroborated | checked_at: a6fe02b01 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: CleanupDuration(s) exist in pm-runtime config; keys at EffectiveConfigKeys 145-147,182-185 (pm-core), schema :55 and :181; citation corrected; no resolver with sources
- OBSERVED: `ProjectStoreIdentity.java:30-35` has `unenrolledAt`; `ProjectStore` has `create` and `readIdentity` and no writer of it.
  - verdict: corroborated | checked_at: a6fe02b01 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ProjectStoreIdentity unenrolledAt present; ProjectStore has create and readIdentity only
- OBSERVED: the foundations the steps use exist: `BuildDaemonStore` (`runtime/job`), `AuditRotation` (`runtime/audit`), `QueueStore` and `JobRecordStore`.
  - verdict: corroborated | checked_at: a6fe02b01 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: BuildDaemonStore, AuditRotation exist at the cited packages
- OBSERVED: the enrol and unenrol acts are `Enrolments.enrol` and `Enrolments.unenrol` (`pm-runtime/.../runtime/enrolment/Enrolments.java:152`, `:205`).
  - verdict: corroborated | checked_at: a6fe02b01 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: Enrolments.enrol :152, unenrol :205
- OBSERVED: the retention table and the evidence of each kind are `doc/specification/timeouts/03-retention-harness-config.adoc:12-41`.
  - verdict: corroborated | checked_at: a6fe02b01 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: retention spec table present in 03-retention-harness-config.adoc
- HYPOTHESIS: the workspace scope's technical rows are removable through the stores' own removal methods (findings, metrics, questions, decisions, screen verdicts) — verify-first by listing each store's removal; a store without one adds its file to the surface.
- DECIDED (grilling pass 3, D-10): the writer is called from the acts `Enrolments.enrol` and `Enrolments.unenrol`; the routes that call the acts are the assembly's.
- Verify-first clause: the outline reads the sweep, the config types and the stores above at the head of `main` before it scopes; a refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/PeriodicSweep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/SweepStep.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/StoreResidueSweep.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/FilesystemResidueSweep.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/SweepRun.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/DiskUse.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/QuietWindowRetirement.java` (new, name at outline; deliverable 3's port onto PLAN-CL-67 deliverable 4's act, G-21)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/config/CleanupSettings.java` (new)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/CleanupDurations.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectStore.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectStoreIdentity.java`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/StoreResidueSweepTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/FilesystemResidueSweepTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/SweepRunTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/config/CleanupSettingsTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ProjectStoreTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/Enrolments.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentsTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/generators/RuntimeGenerators.java` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-start.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-config.adoc`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-start/NNN-the-sweep-lists-and-applies-one-evidence-pass.adoc` (new; NNN the next free number at outline)
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-start/NNN-a-retention-step-selects-by-end-evidence-and-age.adoc` (new; the amended `SweepStep` contract, D-10)
- OBSERVED: `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc`
- OBSERVED: `doc/specification/timeouts/03-retention-harness-config.adoc`
- OBSERVED: `doc/plans/cleanup.adoc`
- OBSERVED: `doc/log-messages/pm-runtime.adoc`, the generated listing of the module's log messages, regenerated by the holder test (R12)
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `EffectiveConfigKeys.java`, `ProjectValueProposal.java` (read only), `local-config.schema.json` (read, byte-stable), `AuditRotation.java`, `BuildDaemonStore.java`, `QueueStore.java`, `JobRecordStore.java` (their own methods are called), `doc/plans/README.adoc` (the row `cleanup` stays `open` until PLAN-CL-31).

## Dependencies and Sequencing

- Depends on: PLAN-CL-26
- Waits outside this epic: none.
- PLAN-CL-31 reads the settings and the unenrolment record built here; PLAN-CL-26 declares the port `MachineStoreSize` that deliverable 3 implements, so this plan follows PLAN-CL-26; PLAN-CL-31 is no build dependency of this plan.
- Overlaps with PLAN-CL-27 and PLAN-CL-31 in the `runtime-start` package, `runtime-start.adoc` and `01-startup-recovery-drain.adoc`, and with PLAN-CL-26 and PLAN-CL-27 in `RuntimeLogMessages.java` and `RuntimeGenerators.java` (append-shaped). This plan edits `PeriodicSweep.java` and `SweepStep.java`; PLAN-CL-31 adds its check step there after this plan. Gate for PLAN-CL-68 (hard edge, K-4): its deliverable 2, `RetiredLessonBodiesSweep`, is a retention step of the kind deliverable 1 defines and follows this plan's evidence rules and list-and-apply contract, in `SweepStep.java` and `PeriodicSweep.java`; it lands after this plan. PLAN-CL-67 deliverable 4's quiet-window retirement is reached through deliverable 3's port (no edge, G-21).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-29-cleanup-residue-sweeps-and-settings.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
