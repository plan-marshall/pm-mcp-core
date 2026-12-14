# PLAN-AR-11: Baseline separation: the build row's members agree, the proof sources, the baseline_red row and the CHANGE_LEDGER_ROW settlement step

epic: pm-mcp-core-architecture
workstream: WS-03-gate-honesty-and-build-chain
lane: runbook
package: build-parsers-and-gate-honesty (task 1, check 4, and the settlement)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-11-baseline-separation.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R19, R20. R14 and R16 apply because the plan changes `pm-runtime`.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-build.adoc` and `pm-core/doc/developer/core-store.adoc` (exist, extended) and `pm-runtime/doc/developer/runtime-job.adoc` (exists, extended); ADR directories `pm-core/doc/adr/core-build/`, `pm-core/doc/adr/core-store/` and `pm-runtime/doc/adr/runtime-job/` (next free numbers at outline time, R11; at `5e1cef34` the last `core-store` ADR is 097 and the last `runtime-job` ADR is 027, and PLAN-AR-05 takes a `runtime-job` number before this plan).
- R12 log message holder: `RuntimeLogMessages` (`PM_RUNTIME`) and `CoreLogMessages` (`PM_CORE`) only if a message becomes necessary.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Close the gate honesty chain: a red gate is checked, by a server rule with no model judgment, for failures already present on the base. First the build row's members (`head`, `dirty_paths`, `test_files`, `failed_tests`) are made consistent between record, codec, schema and parity test. Then the proof sources are declared (the provider's CI result on the base as primary, a local build of the merge base in a baseline scratch worktree as the fallback), the `baseline_red` row and its acceptance by the freshness gate for the same `worktree_sha` are built, and the settlement step `CHANGE_LEDGER_ROW` applies the checks of PLAN-AR-04, PLAN-AR-09 and PLAN-AR-10 and stamps the ledger row.

## Provenance

- PLAN-V2-290 D1 and D2 (the build-only members of the change-ledger record, their consistency, and the statements and traceability): deliverable 1, folded in; its two documentation points move into deliverable 1 (R06).
- PLAN-V2-55 D2 (the proof sources, the baseline worktree lifecycle): deliverable 2.
- PLAN-V2-55 D3 (the `baseline_red` row and the freshness acceptance): deliverable 3.
- PLAN-V2-55 D4 (the `CHANGE_LEDGER_ROW` settlement step) and D5 (documentation): deliverable 4 and its documentation; the package close of old D5 is carried by this plan as the named closer (see Standing Constraints).
- Leftover of PLAN-AR-05 (landing 2026-12-13, `landings/PLAN-AR-05.md`, L3-1 and L2-1): deliverable 5; it shares `runtime.job` settlement and `core.store` with deliverable 4. `JobSettlement.java` and `SettlementStep.java` are surface from deliverable 5 on; deliverable 4 still registers its step through the replacement seam without editing them.
- Leftover of PLAN-AR-10 (landing 2026-12-14, `landings/PLAN-AR-10.md`, L3 side state): deliverable 6; the settlement records the `side_state` that the table and filter feed.
- PLAN-V2-55 D1 (the pure verdict engine) is PLAN-AR-04. PM-WATCH-JOB-8, -17 and -25 are covered here where their guards are tested.

## Deliverables

Six deliverables, one commit per concern, in this order (the fifth is a leftover of PLAN-AR-05 and the sixth of PLAN-AR-10, appended under R22 point 3). Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The record, codec, schema and parity test agree on the build-only members (tests first, R10; with its documentation).** (a) `head`, `dirty_paths`, `test_files` and `failed_tests` are accepted on any kind (`ChangeLedgerRecord.java:412-417`) although the schema descriptions call them build-only: the record, the codec and the schema refuse them on another kind, with a negative control, through an `allOf` if/then block like the one of `commit`; first confirm that no writer sets them on a non-build row (settled, grilling 2026-12-11, over 70 %, fail-closed, as the schema descriptions state). (b) A blank or duplicate path in `test_files`, `dirty_paths` or `failed_tests`, and two rows for one test path with different digests, are bounded in the schema, the record and the codec in one commit with a negative control (fail-closed, like (a); grilling pass 6, 2026-12-11, over 70 %). (c) `ChangeLedgerSchemaParityTest` is extended over the nested `test_files` properties and the patterns of `head` and `diff_digest`, with a build row written with a non-empty `test_files`. (d) The class Javadoc of `ChangeLedgerRecord` and its entry in `core-store.adoc` name the four members and the refusal of a malformed `head` or digest, and `doc/Traceability.adoc` lists ADR `core-store/093` beside ADR `core-store/089` (superseded) and records the new members with their tests.
   - Done when: a non-build row carrying a build-only member fails the refusal test; a blank path and a duplicate path in each of the three lists and two rows for one test path with different digests fail the negative controls in schema, record and codec; the parity test fails when a nested `test_files` property or the pattern of `head` or `diff_digest` is changed in the schema alone; the Javadoc and the guide name the four members; preservation holds at `820d9a5c`: `ChangeLedgerTest` and the schema keep their meaning for every row written before this change.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The proof sources and the baseline worktree lifecycle (tests first, R10).** `BaseResultSource` is an interface declared in `pm-core` that takes the commit to read and answers the provider's CI result of the same check at that commit: on the merge base (or on the latest base-branch commit that contains it and has a result), the primary proof, and on the base branch's current head for the barrier's repeat read of `baseline_cleared` (`phase-workflows/06-finalize-re-entry-and-merge.adoc:148`; PLAN-CL-56 deliverable 5 passes that commit; closure grilling pass 5, H-6); its implementation is the CI contract (PLAN-PV-04, `ci.checks`) and is not built here. The fallback proof is a local build of the merge base in the plan's baseline scratch worktree `.marshall/local/worktrees/baseline-<plan_id>-<sha12>` (detached, `git.worktree-add`, reused while the merge base is unchanged, replaced when it moves, removed when the plan leaves `finalize` or is aborted, clean before each reuse, a job that dirties it reported as dirtying the base and the worktree replaced). In `pm-core` the lifecycle is a pure decision (reuse, replace, create, remove, report dirtying) over a port of the worktree operations and a status check; the port is implemented by the providers epic or the assembly. A base run or result that cannot be obtained leaves the verdict fail-closed (PLAN-AR-04), never a silent pass.
   - Done when: the decision table gives reuse for an unchanged merge base and a clean worktree, replace when the merge base moved, replace when the worktree is dirty, create when none exists and remove when the plan ends (each row with its matched control); a job that rewrites committed files in the baseline worktree is reported as dirtying the base and never accepted; an unobtainable proof is the fail-closed verdict. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The `baseline_red` row and the freshness acceptance (tests first, R10).** The row (the kind `BASELINE_RED` and its `baseline` proof object exist, `ChangeLedgerRecord.java:100,309`) is written with the gate's `worktree_sha`, the merge base, the base commit, the proof source and the digest of the accepted diagnostics. The freshness rule of PLAN-AR-09 (`FreshnessGate`) accepts a `baseline_red` row as a pass for the same `worktree_sha` only: the gate step completes `done` with `assurance_verdict: degraded`, both build jobs keep their own outcomes, and a gate is `fresh` for a `gate_kind` when its latest row is a pass for the current `worktree_sha`.
   - Done when: against the real `ChangeLedger`, a `baseline_red` row for another `worktree_sha` does not make a gate fresh and one for the same `worktree_sha` does with the degraded verdict; a mixed or plan-caused red writes no `baseline_red` row. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The `CHANGE_LEDGER_ROW` settlement step and the documentation of the chain (tests first, R10).** A new class implementing `SettlementStep` in `runtime.job`, registered through the replacement seam of `JobSettlement.of(store, lockManager, replacements)`: it applies the honesty checks (the gate facts of PLAN-AR-04, the population and side state of PLAN-AR-10, the freshness and uncovered-changes derivations of PLAN-AR-09) and the verdict engine, persists `gate_facts` in the job record, and stamps the gate's `fresh` row or the `baseline_red` row; a red that is not provably baseline-only goes to the build or CI remediation policy (routing is the closure epic; the step records the plan-caused remainder). A failure it can name is `Failed`. Documentation inside this deliverable (R06, R05): the guides of the three modules, ADRs (the fail-closed attribution, the proof sources and the open CI contract, the single row writer), the condense of § Baseline Separation and § Gate Honesty Verification, the amendment or deletion of PM-WATCH-JOB-8, -17 and -25 where covered, and the Traceability rows of PM-SVC-1 and PM-EXEC-6.
   - Done when: a failure present on the base with the same fingerprint is `baseline` and, for coverage, one `baseline_debt` finding per module; the all-baseline red writes its `baseline_red` row for the same `worktree_sha` and completes `done` with `degraded`; a red that is not provably baseline-only is plan-caused and writes no baseline row; a base run or result that cannot be obtained attributes every diagnostic to the plan and says so in the gate's facts; a passing whole-tree gate stamps its `fresh` row once, never two. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A failed timing step does not hold the slot lease, and the store's `clearEscalation` is specified (tests first, R10; with its documentation; leftover of PLAN-AR-05, L3-1 and L2-1).** (a) `TIMING_OBSERVATION` sits before `SLOT_RELEASE` and `JobSettlement` breaks on the first `Failed` step (`SettlementStep.java:62-72`, `JobSettlement.java:203-204`), so a corrupt `build-timings.json` or a throwing probe leaves the slot lease held until the next runtime start; latent while no settlement carries a slot. PLAN-AR-05 stated it as a consequence of the spec, so the rule is a design decision, put to the operator at this plan's outline with the item already placed here: release in every case, or order the release before the timing step. The `SettlementStep` Javadoc, which this plan now edits, states the chosen rule. (b) `BuildTimingsStore.clearEscalation` (`BuildTimingsStore.java:127-136`, +23 lines of PLAN-AR-05) is a public operation in a file its spec declared read-only and has no entry in the Store Schemas specification; the entry and a test are added. Re-read both points at the head of `main` first (landing record `landings/PLAN-AR-05.md`).
   - Done when: a settlement that carries a slot and whose TIMING_OBSERVATION step is Failed (a corrupt build-timings.json, a throwing probe) still releases the slot lease, proven against the real JobSettlement with a matched control where the step passes; the rule the operator chooses at the outline for a Failed step before SLOT_RELEASE (release in every case, or order the release before the timing step) is stated in the SettlementStep Javadoc, which at the head of main still describes the pre-AR-05 order; BuildTimingsStore.clearEscalation (a public operation added by PLAN-AR-05 in a file the spec declared read-only) is named in the Store Schemas specification with its meaning and covered by a test for a present and an absent key. Each code claim fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **The artifact pattern table drops a build output and never a file a worker created, and every entry and every refused name is pinned (leftover of PLAN-AR-10; tests first, R10).**
   - Done when: (a) an ignored file a worker created under a path with a segment named `build` or `dist` (`docs/build/local.cfg`, `src/main/dist/seed.json`) or a file named `target` is recorded in `side_state` while `target/` and `node_modules/` at a build root stay dropped, so `build` and `dist` are anchored to a build root or a directory form, or the table's Javadoc and ADR 019 state that they are dropped at any depth and why that cannot hide a worker's file; the choice is asked at the outline; (b) `Target/` and `Node_Modules/` on a case-insensitive file system are stated as recorded or dropped, pinned by a test; (c) a negative pin asserts that `tmp`, `out`, `bin`, `logs` and `coverage`, which the Javadoc and the ADR refuse, do not match, so a one-line mutation that adds one of them fails; (d) the recorded first 100 do not depend on the order of the source: the filter sorts, or the contract states the order the seam owes, pinned by a test with two orders of the same 150 paths; (e) a nested `sub/.marshall/x` is dropped or kept as the contract says, pinned either way. Each fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: the gate coverage facts, the divergence detection and the verdict engine (PLAN-AR-04); the population and the side state (PLAN-AR-10; its artifact pattern table and filter are the leftover of deliverable 6); the freshness derivation, the failure evidence and `uncovered_changes` (PLAN-AR-09); the routing of a plan-caused red to the remediation policy (closure epic, remediation units); the metrics row step (`METRICS_ROW`, PLAN-CL-26) and the timing step (PLAN-AR-05, landed; only its two leftovers are deliverable 5).
- Single row writer: PLAN-AR-09 builds the pure derivation of the build row's members and the freshness rule; this plan is the one writer that calls them and stamps the row. The two plans do not both write the row.
- Package close: old PLAN-V2-55 D5 closed the package `build-parsers-and-gate-honesty` (removing its row from `doc/plans/README.adoc`, deleting the package file, dropping it from every `Relies on` cell). The package is shared by PLAN-AR-04, -05, -09, -10, -11 and by the closure epic's PLAN-CL-26; whichever plan lands last closes it, and the orchestrator names that plan in its emit message. Settled (grilling 2026-12-11): this plan follows every other plan of this epic in the package (PLAN-AR-04, -05, -09, -10; the edges are declared under Dependencies and Sequencing) and is the named closer; if the closure epic's PLAN-CL-26 has not landed at this plan's finalize, this plan rewrites the package's remaining tasks to the truth instead (R01) and PLAN-CL-26 closes it. `doc/plans/README.adoc` is in this plan's Expected Surface for that close (grilling pass 6, 2026-12-11).
- Owed outside: PLAN-PV-04 (providers epic): `ci.checks`, the implementation of `BaseResultSource`; PLAN-PV-01: `git.status`, merge-base and the worktree operations behind the lifecycle port and the real-repository test of the lifecycle; `plan-marshall/plan-marshall-mcp`: the registration of the settlement step and of the port implementations; the at-merge-barrier repeat read of the base head is no longer owed: PLAN-CL-56 deliverable 5 makes it through `BaseResultSource` with the base head as the commit (closure grilling pass 5, H-6).
- Operator decisions owed (R07): the CI contract's implementation of the primary proof is the providers epic's decision (open since PLAN-V2-55); this plan declares the interface only. The build-only members are refused on other kinds (deliverable 1a, grilling 2026-12-11).
- ADR rule (R11): next free numbers at outline time, renumbered against `origin/main` before finalize; never assume a number. Format versions stay 1 (R13) unless deliverable 1 tightens a closed schema, which is recorded in its ADR.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` and `pm-runtime` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `ChangeLedgerRecord` carries `head`, `dirtyPaths`, `testFiles`, `failedTests` (`pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java:48-62`), normalises them for any kind (`:415-417`), and holds `BASELINE_RED` (`:100`), a `Baseline` record (`:309`) and the kind check (`:421`); `ChangeLedger` only keeps the ordered rows; the schema file is `change-ledger-record.schema.json` and the tests are `ChangeLedgerSchemaParityTest`, `ChangeLedgerTest`, `ChangeLedgerCommitRowTest`.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: ChangeLedgerRecord.java:58-62, :100, :309, :415-417, :421; the schema file and the three tests exist
- OBSERVED: nothing implements `CHANGE_LEDGER_ROW`: `JobSettlement.java:119-120` maps it to `SettlementStep.notImplemented`, and the replacement seam is `JobSettlement.of(JobRecordStore, LockManager, Map<Name, SettlementStep>)` (`:105-107`); `SettlementStep.Settled(JobRecord job, @Nullable Slot slot)` (`SettlementStep.java:139`).
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: JobSettlement.java:119-120 notImplemented, of(...) :105-107; SettlementStep.java:139 Settled, :68 CHANGE_LEDGER_ROW
- OBSERVED: `GitOperations` offers `worktreeAdd`, `worktreeList` and `worktreeRemove` and no status or merge-base operation (`pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java:35-163`); `pm-core` may not depend on a provider module, so the lifecycle there is a decision over a port. **Update 2026-12-13 (cleanup, re-grounded at `1a46e55e`):** `GitOperations` now also offers `status`, `mergeBase`, `diff`, `readTreeAt` and `worktreeSha`, so the statement that it has no status or merge-base operation no longer holds; `pm-core` still may not depend on a provider module, so the lifecycle there stays a decision over a port.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: GitOperations.java:75,83,93 worktree ops plus :61 status, :147 mergeBase, :217 diff, :161 readTreeAt, :48 worktreeSha; update holds
- OBSERVED: no `BaseResultSource`, no baseline worktree class and no freshness gate exist in `pm-*/src/main` at `820d9a5c` (the freshness rule is PLAN-AR-09).
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no BaseResultSource, FreshnessGate or baseline worktree class in src/main; only BaselineVerdictEngine and GitMetadataBaseline*
- OBSERVED: the specification of the baseline separation is `doc/specification/job-runtime/03-parsers-and-gates.adoc:93-103` (item 4 of the Gate Honesty Verification) and the worktree lifecycle is in `doc/specification/filesystem-layout/01-repository-workspace.adoc`. **Update 2026-12-14 (cleanup, re-grounded at `a6fe02b0`):** item 4 of the Gate Honesty Verification is now `03-parsers-and-gates.adoc:107-113` and the baseline worktree lifecycle `01-repository-workspace.adoc:56,78-83`.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: item 4 now 03-parsers-and-gates.adoc:107-113; 01-repository-workspace.adoc:56,78-83 baseline worktree lifecycle
- OBSERVED (re-grounding 2026-12-11): the settled `JobRecord` carries no parsed build. Settled (grilling 2026-12-11, over 70 %): the step re-parses the job's stored output through `runtime.job.BuildOutputParser.parse(JobRecord, String, boolean)` (`JobEvidence.ParseResult`, `:142`), in the same package.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: JobRecord.java:60-106 no parsed-build member; BuildOutputParser.java:142 parse(JobRecord,String,boolean) returns JobEvidence.ParseResult
- OBSERVED: PLAN-AR-09's `FreshnessGate` is the rule this plan extends; the edge to PLAN-AR-09 is declared under Dependencies and Sequencing.
  - verdict: unverifiable | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no FreshnessGate at HEAD (PLAN-AR-09 not landed); the edge is plan-level text, not a source fact
- HYPOTHESIS: the baseline worktree's real-repository lifecycle test cannot live in `pm-core` (no JGit) — it belongs to the module that implements the port (`pm-provider-git` or the assembly), so this plan tests the decision table with a port double and states the real-repository test as owed.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no jgit in pm-core or pm-runtime; org.eclipse.jgit only in pm-provider-git/pom.xml:52-53; test placement is a plan decision

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerCodec.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/build/BaseResultSource.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineWorktreePlan.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineWorktrees.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/BaselineRedRow.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/build/FreshnessGate.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/BaselineWorktreePlanTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/build/BaselineRedRowTest.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java` (new)
- `pm-core/doc/developer/core-build.adoc` [append]
- `pm-core/doc/developer/core-store.adoc` [append]
- `pm-runtime/doc/developer/runtime-job.adoc` [append]
- `pm-core/doc/adr/core-store/NNN-the-build-only-members-of-the-ledger-record.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-build/NNN-the-baseline-proof-sources-and-the-fail-closed-attribution.adoc` (new; number at outline, R11)
- `pm-runtime/doc/adr/runtime-job/NNN-the-change-ledger-row-step-is-the-single-row-writer.adoc` (new; number at outline, R11)
- `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/plans/build-parsers-and-gate-honesty.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/README.adoc` (the close of `build-parsers-and-gate-honesty`, see the package-close constraint)

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/build/GateFacts.java` and `FailureFingerprint.java` (PLAN-AR-04), `pm-providers/`, `pom.xml`.

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobSettlement.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SettlementStep.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobSettlementTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/BuildTimingsStore.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/BuildTimingsStoreTest.java`
- OBSERVED: `doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/ArtifactPatternTable.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/SideStateFilter.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/ArtifactPatternTableTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/build/SideStateFilterTest.java`
- OBSERVED: `pm-core/doc/adr/core-build/019-the-examined-population-and-the-artifact-pattern-table.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-AR-04, PLAN-AR-14, PLAN-AR-10, PLAN-AR-09, PLAN-AR-05
- Dependency note (grilling 2026-12-11): PLAN-AR-05 shares `runtime-job.adoc` and the `runtime-job` ADR directory and belongs to the same package; the edge lets this plan close the package.
- Gate for PLAN-CL-56 (closure epic): its deliverable 5 compiles against `BaseResultSource` (deliverable 2); this wait holds CL-56's emit (closure grilling pass 3, I5; pass 4, F-18).
- Waits outside this epic: PLAN-PV-01 and PLAN-PV-04 (providers epic) for the real git and CI answers behind the ports; the landing does not wait on them, the ports are tested with doubles, and the gap is stated in the guide and the landing message.
- Sibling plans: PLAN-AR-09's `FreshnessGate` is extended by deliverable 3 and its derivations are called by deliverable 4 (dependency above). It is the last plan of the `core.build` chain: PLAN-AR-04, -10 and -09 merge before it, and the plans touching `core.build`, `core-build.adoc` and `GateFacts.java` run one after another, never in parallel. PLAN-AR-05 and PLAN-CL-26 register their own settlement steps through the same map, which stays file-disjoint.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-11-baseline-separation.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
