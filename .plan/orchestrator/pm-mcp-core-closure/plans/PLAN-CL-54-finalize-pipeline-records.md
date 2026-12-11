# PLAN-CL-54: The finalize pipeline's records: verdict currency, step records, the composite wait, the review-bot records and the landing message

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: finalize-pipeline-and-merge (Tasks 1, 2, 6, 7, 8 and 9)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: `format_version` of the status stays; R14: `core.store` change; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-finalize.adoc` and `workflow-engine.adoc`, `pm-core/doc/developer/core-store.adoc` and `core-findings.adoc`; ADR directories `pm-workflow/doc/adr/workflow-finalize/`, `workflow-engine/` and `pm-core/doc/adr/core-store/` (next free number at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Phase 6 re-enters after a loop-back, a settle commit, a rebase or a restart and must decide, per step, whether its recorded verdict is still current; it must keep one completed record per firing of a step and refuse to enter a step while an earlier one is missing; it must settle the one wait over CI, analysis and review bots by a fixed matrix. None of that exists at `820d9a5c` beyond the descriptor, the rule-6 input scope and the status schema's `steps` member. This plan builds those records and decisions as pure, tested logic over the stores, the compiled-in review-bot records the wait reads, and the landing message's facts and validation. It builds no merge path (`PLAN-CL-55`), no barrier (`PLAN-CL-56`), no sanity check (`PLAN-CL-57`) and no unit text.

## Provenance

- `finalize-pipeline-and-merge` Task 1 (verdict currency and re-entry): deliverable 1.
- Task 2 (the step records of a firing and Phase-Exit Completeness): deliverable 2.
- Task 6 (the composite wait `finalize.concurrent-wait` and its ordered remediation): deliverable 3.
- Task 7 (the pull-request author's title) and Task 8 (the compiled-in review-bot records): deliverable 4. Task 7 has no in-repo carrier but the status member `metadata.pr_title` (see Claim Labels); its submit parameter `pr_title:text[1..72]` is unit text and owed outside.
- Task 9 (the landing message): deliverable 5; the state `finalize.land-message` is unit text and owed outside.
- Not carried: Tasks 3 to 5, 10 and 11: `PLAN-CL-55`, `-56`, `-57`; the package-file sentence naming Task 3's stall-watched waits is `PLAN-CL-55`'s.
- Owed outside: the units `finalize.create-pr` (`pr-author`, `pr_title`), `finalize.land-message` and the wait region's states and routes: `plan-marshall-mcp` (`default-units-and-drift-tests`); the wiring of `git rev-parse HEAD` into the transition that records `done`: `plan-marshall-mcp`.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **`VerdictCurrencyEvaluator` decides skip or re-fire (tests first, R10) and the anchor obligation.** (a) Verify first: read Phase Workflows § Fail-Closed `head_at_completion` Anchor Obligation and § Deterministic Verdict Currency Algorithm, `FinalizeStepDescriptor.InputScope`, `FinalizePipelineValidator` rule 6, the status schema's `steps` (`head_at_completion`, `skip_basis`), `PM-WATCH-PHASE-22`, `-23`, `-62`, and `build-parsers-and-gate-honesty.adoc` Task 2 (the build-neutral derivation of the freshness gate, carried by `PLAN-AR-09` D1); say in the note whether `PLAN-AR-09` D1 has landed at the head. (b) `CurrencyVerdict` with its six values and `VerdictCurrencyEvaluator.evaluate(step, recordedHead, currentHead, rebaseReplayedCommits, changedPaths)` as the specification's algorithm states it: a missing anchor is stale, an equal head is current, `remote_state` and `open_ended` are stale on every change (`open_ended` except a change whose every path is build-neutral, read through a port that `PLAN-AR-09` D1's build-neutral derivation implements), `plan_footprint` resolves to the realized footprint and an unresolvable one is stale, `declared` matches the step's globs; a preserved verdict never re-stamps `head_at_completion`; the `skip_basis` record is written for every decision. A `done` of a head-dependent step without a valid `head_at_completion` is refused `missing_head_at_completion`, the value derived by the server and never a parameter. (c) The tests: one case per verdict, one fixture per `input_scope`, the replaying-rebase case in both directions, the `open_ended` exception current for a build-neutral change and stale for any other; each failing at `820d9a5c` (no class), with a failing run id. The stale line of `finalize/package-info.java` ("the currency of a recorded verdict") becomes true here.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Typed step records of a firing and Phase-Exit Completeness (tests first, R10, R14).** (a) Verify first: read Phase Workflows § Step Records, Re-Fire & Loop-Back Rules, the status schema's `steps` and `firings`, `WorkflowStatus`, `WorkflowStatusCodec` (the member `steps` is a retained, untyped member), `PM-WATCH-PHASE-11`, `-21`, `-71`, `-79` and `PM-WATCH-DSL-11`. (b) `StepRecord` and `Firing` in `core.store` (outcome, `head_at_completion`, `work_performed`, `skip_basis`, `waiver_ref`, `firings[]` with `fired_at`, `cause`, `loop_back_iteration`, `job_id`, `queue_task_ids`, `outcome`), read and written by the status codec with the schema's rules; in `workflow.finalize` the rules over them: a firing opens on the entry of a beginning state when none is open, completes exactly once, an unsettled outcome emits no completion, a re-fire sets the outcome `unverified` before the step runs, and the positional check: entering a step of order N requires every step of lower order satisfied (`done` or `skipped` current, or `waived` with its waiver id kept), a stale `done` or a firing of an earlier remediation round counting as missing. (c) The tests: single completion per firing, a stale lower-order step blocking the entry, a `waived` step satisfying the position but not a barrier predicate, round trip through the codec; each failing at `820d9a5c`, with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The composite wait settles by the short-circuit matrix (tests first, R10).** (a) Verify first: read Hypermedia Format § Per-Bot State to `bot_status` Mapping and § Deterministic Evaluation & Immediate Short-Circuit Matrix, `WorkflowValidator` (the region entry states), `RetryCounters` and the status member `watch_restarts`, `PM-WATCH-PHASE-27` and `PM-WATCH-HYP-8`. (b) `CompositeWaitEvaluator` over `ci_status`, `analysis_status`, `bot_status` and the constituents' fates: the rows top to bottom, the first match winning (`watch_interrupted`, `cancelled`, `ci_failed` with its cancellations, `not_triggered` as a CI failure of class `not_triggered` or `no_checks`, and the rows that follow), the closed per-bot table with its build-time enumeration test (a state absent from the table fails it), the fixed remediation order CI, analysis, review findings, and the restart budget on `watch_restarts`. The wait region enters at `finalize.concurrent-wait` with no pre-wait cap gate. (c) The tests: every row of the matrix, an interrupted constituent, a spent restart budget, the enumeration test; each failing at `820d9a5c`, with a failing run id. `PM-WATCH-HYP-8` is deleted where covered, else rewritten. `PM-WATCH-PHASE-27` is rewritten, never deleted: the matrix's `refused_awaitable` routing is covered here, and its remainder is the review-bot rate-window claims of `review-bot-windows.json` (no trigger inside a closed window, the ETA's precedence, `attempt_ceiling`), which are `PLAN-CL-51` deliverable 5's (Operator (2026-12-11, grilling pass 4, J3)), and the posting of a trigger owed to `plan-marshall-mcp`; where `PLAN-CL-51` has landed first, only the part its tests do not cover remains.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The compiled-in review-bot records and the `full` verb's remedy (tests first, R10) and the title bound.** (a) Verify first: read `review-bot-registry.schema.json`, `review-participation.schema.json`, Phase Workflows § Review-Bot Registry (the compiled-in data) and the refusal items of Refusals & Rate Windows, and `status.schema.json` `metadata.pr_title`; say in the note that no reader or record of the registry exists (HYPOTHESIS below) and whether any in-repo carrier of the title's submit exists beyond the status member. (b) A reader of the registry (compiled records plus a project's additions, one shared reader, an unregistered token failing loud as `unregistered_kind`) with the compiled records `coderabbit` (`awaitable_window`, `rate_interval_seconds` null, the `full` verb `@coderabbitai full review`), `sourcery` and `cuioss-review-bot` as the specification lists them and no record encoding a ceiling as a number; the rule that the `full` verb is chosen only as the remedy of a no-new-commits notice and never otherwise. (c) The tests: the `coderabbit` record with `rate_interval_seconds: null` and its `full` verb as the no-new-commits remedy and never otherwise; an unregistered kind refused; each failing at `820d9a5c`, with a failing run id; the title bound is a test that `metadata.pr_title` of one and of 72 characters is accepted and 73 refused (met by form if the schema already holds it, and said so).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The landing message's facts and validation (tests first, R10) and the statements.** (a) Verify first: read State Catalogue § `finalize.land-message`, Phase Workflows § Landing Variants, `InputValidator` (the `commit_message` input type and its rules), `ConventionalCommitValidator`, `workflow.plan.DiffSummary` and `CommitSite.diffSummary`; say in the note what of the state is code (the input rules hold at `InputValidator.java:255`) and what is unit text. (b) `LandingMessage` builds the facts of the task (the change from the merge base to `HEAD` as the diff summary, the recorded `pr_title` keepable verbatim) and checks the submission as a Conventional Commit without a `Co-Authored-By:` line, refusing `invalid_link_args` otherwise, the `landing_message` slot filled only by a valid one. The merge-base read waits for the git contract operation of `PLAN-PV-01`; until it has landed the facts take the base as a value and that part is reported as owed. (c) The tests: a message that is no Conventional Commit, one carrying `Co-Authored-By:`, both refused; one kept verbatim from the recorded title; each failing at `820d9a5c` for the class and held for the validator. `workflow-finalize.adoc`, `core-store.adoc`, the ADRs of the decisions taken (the step record types, the registry reader), `doc/Traceability.adoc` and `doc/plans/finalize-pipeline-and-merge.adoc` state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1: each verdict, scope and the `open_ended` exception are shown by tests that fail at `820d9a5c` with a failing run id; the anchor obligation refuses a `done` without its head.
- D2: single completion per firing and the positional check are shown by tests that fail at `820d9a5c`; the codec round-trips the typed records.
- D3: every row of the matrix and the enumeration test fail at `820d9a5c` and hold after.
- D4: the `coderabbit` record and the `full` verb rule fail at `820d9a5c` and hold after; the title bound is reported as met by form where the schema already holds it.
- D5: the refusal and the verbatim title fail at `820d9a5c` for the class; the validator's rules are reported as held.
- Watch: the items anchored to the sections the tasks name (`PM-WATCH-PHASE-11`, `-21`, `-22`, `-23`, `-62`, `-71`, `-79`, `PM-WATCH-DSL-11`, `PM-WATCH-HYP-8`) are each deleted where a named test covers the guard or rewritten to the remainder; `PM-WATCH-PHASE-27` is rewritten to the remainder `PLAN-CL-51` deliverable 5 owns and never deleted (J3); `PM-WATCH-PHASE-79` is this plan's alone (F-9); `PM-WATCH-PHASE-54` is `PLAN-CL-56`'s.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the unit texts and the transition wiring are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the merge path, the barrier, the sanity check and the surfacer selection (`PLAN-CL-55` to `-57`); the build-neutral derivation itself (`build-parsers-and-gate-honesty` Task 2, `PLAN-AR-09` D1); the automatic review's ingestion and the participation records' writer (owed to `plan-marshall-mcp`, owed-outside register); the review-bot rate-window claims of `review-bot-windows.json` (`PLAN-CL-51` deliverable 5, J3); the unit text of every state named above.
- Owed outside: see Provenance (`plan-marshall-mcp`).
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 2, H1): a wait on a sibling epic's plan holds the emit only where this plan's own code calls the operation or compiles against a type that plan builds; `PLAN-AR-09` D1 (port) and `PLAN-PV-01`'s merge-base (value) do not hold it.
- Orchestrator (2026-12-11, grilling pass 4, F-7, ~90 %): this plan gates `PLAN-CL-55`, `PLAN-CL-56` and `PLAN-CL-50`, not `PLAN-CL-57` (which has no edge to it since grilling pass 3, F-8).
- Operator (2026-12-11, grilling pass 4, J3): `PM-WATCH-PHASE-27` is rewritten by deliverable 3 to the remainder of the review-bot rate-window claims, which `PLAN-CL-51` deliverable 5 owns, and never deleted here.
- Orchestrator (2026-12-11, grilling pass 4, F-9, ~80 %): `PM-WATCH-PHASE-79` is this plan's alone (deliverable 2); `PM-WATCH-PHASE-80` is `PLAN-CL-56`'s alone.
- Orchestrator (2026-12-11, grilling pass 4, F-10, ~75 %): `PLAN-CL-23` deliverable 3 reads the step records and firings of deliverable 2 through a port (G4) and is named here as their consumer; no edge.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- The status schema's `format_version` stays; only the codec's typed reading of the existing `steps` member is added. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: no `VerdictCurrencyEvaluator`, `CurrencyVerdict`, step-record or composite-wait class exists in `pm-*/src/main` (`grep` finds `head_at_completion` only in `status.schema.json`); `finalize/package-info.java:11` nevertheless names "the currency of a recorded verdict".
- OBSERVED: the schema holds `steps` with `firings[]`, `head_at_completion` and `skip_basis` (`status.schema.json:376-421`, `:385`, `:390`), and `watch_restarts` (`:321-325`); `WorkflowStatus` has no `steps` component and the codec lists `steps` as a retained member (`WorkflowStatusCodec.java:172`).
- OBSERVED: the descriptor's `InputScope` has the four values (`FinalizeStepDescriptor.java:176-185`) and rule 6 checks them (`FinalizePipelineValidator.java:160-169`); `RetryCounters.RetryRule` holds the merge counters (`RetryCounters.java:54-61`).
- OBSERVED: no review-bot registry record, reader or `coderabbit` data exists in `pm-*/src/main`; only the two schemas (`review-bot-registry.schema.json`, `review-participation.schema.json`).
- OBSERVED: the `commit_message` input is checked by `ConventionalCommitValidator`, which refuses a `Co-Authored-By:` line (`InputValidator.java:255`, `ConventionalCommitValidator.java` rule `commit.co-authored-by`); `status.schema.json` holds `metadata.pr_title` with `maxLength` 72.
- OBSERVED (re-grounded 2026-12-11): the build-neutral derivation is Task 2 of `build-parsers-and-gate-honesty` (`build-parsers-and-gate-honesty.adoc:16`), carried by `PLAN-AR-09` D1, and no code of it exists (`grep` for build-neutral finds only package files).
- HYPOTHESIS: `PLAN-AR-09` D1's derivation fits behind a narrow port of this plan's `open_ended` exception (H1: the exception is behind the port whether or not that plan has landed, tested with EasyMock); verify first.
- HYPOTHESIS: Task 7's `pr_title` has no code in this repository beyond the status member; verify first, and if none is found the deliverable's title bound is the whole in-repo share and the rest is owed.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/VerdictCurrencyEvaluator.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/CurrencyVerdict.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/StepCompletion.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/CompositeWaitEvaluator.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/LandingMessage.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/package-info.java`
- `pm-core/src/main/java/de/planmarshall/core/store/StepRecord.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/ReviewBotRegistry.java` (new)
- `pm-core/src/main/resources/de/planmarshall/core/findings/review-bot-records.json` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/VerdictCurrencyEvaluatorTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/StepCompletionTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/CompositeWaitEvaluatorTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/LandingMessageTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/StepRecordTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/ReviewBotRegistryTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java`
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-workflow/doc/adr/workflow-finalize/NNN-verdict-currency-is-a-pure-evaluator.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-step-records-are-typed-over-the-status-member.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/implementation-watch/hypermedia-format.adoc`
- `doc/implementation-watch/workflow-dsl.adoc`
- `doc/plans/finalize-pipeline-and-merge.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/06-finalize-re-entry-and-merge.adoc`, `doc/specification/hypermedia-format/03-composite-wait-and-encoder.adoc`, `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`, `pm-workflow/src/main/java/de/planmarshall/workflow/input/InputValidator.java`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-40
- Waits outside this epic: `PLAN-AR-09` D1 (the build-neutral derivation, `build-parsers-and-gate-honesty` Task 2) for the `open_ended` exception of deliverable 1; the git contract operation merge-base (`PLAN-PV-01`) for the facts of deliverable 5. Neither holds the emit (H1): the `open_ended` exception reads the derivation through a port tested with EasyMock and the landing message's facts take the base as a value, so no code of this plan calls either operation or compiles against a type of either plan; the adapters are reported as owed until they have landed.
- Gate for `PLAN-CL-55` (its deliverable 3 reads the outcome of `CompositeWaitEvaluator`), `PLAN-CL-56` (the registry reader and the step records) and `PLAN-CL-50` (the finalize records its self-review facts read); run it first of the finalize plans after `PLAN-CL-40`. `PLAN-CL-57` and `PLAN-CL-58` have no edge to this plan.
- `PLAN-CL-23` deliverable 3 (the plan's timeline) reads the step records and firings of deliverable 2 through a port (edge policy G4); it has no edge to this plan.
- `PLAN-CL-51` deliverable 5 owns the rate-window claims that remain of `PM-WATCH-PHASE-27` after deliverable 3 (J3); no edge either way.
- Overlaps: `WorkflowStatus` and `WorkflowStatusCodec` are shared with `PLAN-CL-14`, `-16`, `-22`, `-23` and `-40`; `core-findings.adoc` and `PM-WATCH-PHASE-27` with `PLAN-CL-51`; `finalize/package-info.java` and `workflow-finalize.adoc` with `PLAN-CL-56`, `-57`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-54-finalize-pipeline-records.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
