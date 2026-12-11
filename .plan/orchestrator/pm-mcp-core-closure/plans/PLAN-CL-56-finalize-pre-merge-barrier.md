# PLAN-CL-56: The pre-merge review barrier: both predicates, the waivable gates, the ADR number at landing and the base-red outcomes

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: finalize-pipeline-and-merge (Tasks 4 and 11)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: no `format_version` changes; R14: `core.store` change; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-finalize.adoc`, `pm-core/doc/developer/core-store.adoc` and `core-findings.adoc`; ADR directories `pm-workflow/doc/adr/workflow-finalize/` and `pm-core/doc/adr/core-store/` (next free number at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Before the merge command runs, the pre-merge review barrier decides under the held lease whether `HEAD` has no unhandled finding, whether every required review bot reviewed the current `HEAD`, and whether the base's red is the plan's. A failure passes only through a waiver the operator set and a lookup consumed, never through a task's submit. At `820d9a5c` the waiver records and logs exist in `core.store`, and nothing evaluates them: no predicate, no lookup, no consumption writer, no participation record type, no ADR renumbering, no baseline outcome. This plan builds those decisions as pure, tested logic over the findings ledger, the participation records, the waiver logs and the check runs of the base. It builds no merge path (`PLAN-CL-55`), no CI operation and no unit text.

## Provenance

- `finalize-pipeline-and-merge` Task 4 (the Pre-Merge Review Barrier and its waivers): deliverables 1 to 4.
- Task 11 (a late `ACCEPT` is surfaced in the landing, guard `PM-WATCH-PHASE-54`): the figures and the guard in deliverable 1; its deletion is owed with the landing record's writer, which no package of this repository holds (there is no package `emit-landing`): owed to `plan-marshall-mcp` (owed-outside register, `PLAN-CL-01`).
- The baseline-red outcomes of the barrier (`baseline_cleared`, `ci_failed`, `baseline_red_required` with `ci.checks`): deliverable 5.
- Owed outside: the state `finalize.merge-barrier` and its routes as unit text and the waiver request question: `plan-marshall-mcp`; the review ingestion and the participation records' writer (`automatic-review`) and the landing record's writer with the late-accept figure's rendering, and the commit and push of deliverable 4's ADR renumbering (the unit drives the git primitive): `plan-marshall-mcp` (owed-outside register, `PLAN-CL-01`); the operator act that writes a waiver (`pm-operator waive`): `pm-mcp-clients` (the operator API); the CI operation `ci.checks` (the implementation of `BaseResultSource`): `PLAN-PV-04`; the separation of a base-red baseline from the required set and the interface `BaseResultSource` deliverable 5 consumes: `PLAN-AR-11` (a wait that holds the emit, I5).

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **Predicate 1, zero unhandled findings, and the late-accept figures (tests first, R10).** (a) Verify first: read Phase Workflows § Two Fail-Closed Barrier Predicates (Predicate 1), the findings store's `FindingStatus`, `Resolution` and `FindingSourceKind` (the enum of the `source` values; `FindingSource` is the provider-adapter interface), `FindingRegistry`, the findings ledger and its codec of `PLAN-CL-51` (say in the note whether it has landed; the predicate reads findings through a port until it has), `PM-WATCH-PHASE-24` and `-54`. (b) `BarrierPredicates.unhandledFindings(findings, waivers)` over every finding of a barrier source (`github_pr`, `gitlab_mr`, the analysis providers) and every blocking finding of any source: handled only with a terminal disposition (`FIX`, `SUPPRESS`, `ACCEPT`) whose server-written `resolution` is not `pending`, or covered by a `findings:<class>` or `findings:<provider>` waiver (never for a security finding, and never for a finding of type `security_guard_removed`, a rule over the finding-type member of `PLAN-CL-52` deliverable 3 that `PLAN-CL-58` writes (F-3), read as a value through the findings port); the facts list each unhandled finding with its id, source, severity, age and failing predicate, never a count alone; a store that cannot be evaluated is `indeterminate`, neither pass nor a waivable failure. The landing figures count the findings per resolution and a late `ACCEPT` (one filed or answered after the last evaluation) so the review yield is never a cost reading. (c) The tests: one case per disposition and resolution, the security finding never waived, a `security_guard_removed` finding never waived (the control: a finding of another type under the same `findings:<class>` waiver covered), the facts listing, the indeterminate store, the late accept counted; each failing at `820d9a5c` (no class), with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Predicate 2, required-bot participation on the current `HEAD`, and the review state (tests first, R10, R14).** (a) Verify first: read Phase Workflows § Predicate 2, § Review Currency and § Empty Required Set, Store Schemas § Review Participation, the schema `review-participation.schema.json`, the registry reader of `PLAN-CL-54` (deliverable 4; it must have landed, which the dependency ensures), `PM-WATCH-PHASE-25`, `-26`, `-32`; say in the note that no participation record type exists. (b) `ReviewParticipationRecord` and its codec in `core.findings` over the schema; `BarrierPredicates.botParticipation(required, records, head, currency, branchPushedAt)`: each required bot needs a record of state `participated` or `participated_but_empty` whose `reviewer_login` equals the registered `author_login` and that passes the currency test (`exact_sha`: the covered commit equals `HEAD`; `after_last_push`, the default: it equals `HEAD`, or for a bot registered `reviewed_sha_carrier: none` the evidence is later than the last push); a SHA match without an author match never satisfies; an empty required set is `vacuous` only when the team answered an empty list, the unanswered `unestablished` fails, and the merge records `review_state` `reviewed`, `vacuous` or `unreviewed_by_waiver`. (c) The tests: each state of a record, the author mismatch, both currency modes with the carrier-less bot, the three review states; each failing at `820d9a5c`, with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The waivable gates, `waiver.lookup` and the consumption record (tests first, R10, R14).** (a) Verify first: read Phase Workflows § Waivable Merge Gates and § Waiver Lookup & Consumption, Store Schemas § Waiver Record and Waiver Consumption, `WaiverRecord`, `WaiverLog`, `WaiverConsumptionRecord`, `WaiverConsumptionLog` (its Javadoc names `waiver.lookup` as the only writer), `InvariantId` (the waiver rules), `PM-WATCH-PHASE-57`, `-70`, `-81`. (b) `WaiverLookup.lookup(gate, items, head)` over the closed gate list (`review_evidence`, `review_evidence:<bot_kind>`, `findings:<class>`, `findings:<provider>`, `ci_check:<check_name>`, `analysis_gate:<provider>`): a `met` waiver of the plan, not revoked and not consumed beyond its mode, admits the named items and nothing else; a gate not on the list has no lookup (a provider refusal of the merge is not waivable); every evaluation that relies on a waiver appends a consumption naming the state, the `HEAD` and the covered items; a merge under a review waiver carries `review_state: unreviewed_by_waiver` with the waiver id and the commit no review covered; nothing a task submits and no free text authorises. (c) The tests: each gate, a revoked and an already consumed waiver, a finding filed after an evaluation not covered, a refusal never waived, the consumption record content; each failing at `820d9a5c`, with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The ADR number at landing (tests first, R10).** (a) Verify first: read Phase Workflows § ADR Number at Landing, `PM-WATCH-PHASE-115`, the ADR directory convention (`NNN-slug.adoc`) and the plan's changed-file list; say in the note where the ADR author step records the numbers it gave (HYPOTHESIS below). (b) `AdrLandingNumbers.confirm(newAdrs, baseNumbers, planNumbers)`: a free number is kept, an ADR updated rather than added keeps its number, a taken one gets the next number free on the base and among the plan's other new ADRs, the title and every reference in the plan's changed files are rewritten (a pure rewrite over text), the result lists `adr_renumbered[]` (path and number before and after, the base commit holding the number) and `unresolved_reference` for a number in prose that names no ADR path, which never blocks. (c) The tests: a free number kept, a clash renumbered with its references, two new ADRs clashing with the base and with each other, an unresolved prose reference listed; each failing at `820d9a5c`, with a failing run id. The git commit of the renaming and its push are owed to `plan-marshall-mcp` (the unit drives the git primitive; owed-outside register, `PLAN-CL-01`); here the value is computed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The base-red outcomes of the barrier and the statements (tests first, R10).** (a) Verify first: read Phase Workflows § Merge Path item 5 (the three baseline outcomes), State Catalogue § `finalize.merge-barrier`, the CI contract's `ci.checks` and its `completeness` (`ci-contract-finalize-operations.adoc` task 4), `PLAN-AR-11`'s `BaseResultSource` (`pm-core`, `core.build`, its deliverable 2: the provider's result of the same check on the merge base), `RetryCounters` (`merge_barrier_indeterminate`), the change ledger's build rows (`baseline_red`) and `PM-WATCH-PHASE-24`; say in the note whether `PLAN-PV-04` has landed (`PLAN-AR-11` has, its wait holds the emit). (b) `BarrierOutcome` and `BarrierEvaluator` joining deliverables 1 to 3: `pass`, `pass_hand_back` (the asking variant or an operator path), `findings_untriaged`, `evidence_missing`, `ci_failed`, `baseline_cleared` (the base no longer shows the red: the lease is released, the gate re-entered within the budget and the next sync rebases onto that base head), `baseline_red_required` (the same red on the base: a hand-back with the gap `cause: baseline_red` listing the checks and the base commit), `indeterminate` (counted with the indeterminate reads against `merge_barrier_indeterminate`); a check run read without `completeness` never counts as green. `workflow-finalize.adoc`, `core-store.adoc`, `core-findings.adoc`, the ADRs of the decisions taken, `doc/Traceability.adoc` and `doc/plans/finalize-pipeline-and-merge.adoc` state what is built. (c) The tests: each outcome including the control of a red the base does not show (a red required check calling the CI remediation), an incomplete check read, the indeterminate counted; each failing at `820d9a5c`, with a failing run id. The base's result is read through `PLAN-AR-11`'s `BaseResultSource` (Operator (2026-12-11, grilling pass 3, I5)), an EasyMock double in the tests; this plan declares no base-read port of its own. Its implementation over `ci.checks` is `PLAN-PV-04`'s and is reported as owed until that plan has landed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour of the Deliverables' part (c) is shown by a test that fails at `820d9a5c` with a failing run id; a row the code already holds is reported as held.
- Watch: the items anchored to the sections Task 4 names (`PM-WATCH-PHASE-24`, `-25`, `-26`, `-32`, `-57`, `-70`, `-80`, `-81`, `-115`) are each deleted where a named test covers the guard, kept or rewritten to the remainder; `PM-WATCH-PHASE-80` is this plan's alone (F-9); `PM-WATCH-PHASE-33` is `PLAN-CL-51` deliverable 4's (deleted there, F-16); `PM-WATCH-PHASE-54` keeps its guard and its deletion is owed to `plan-marshall-mcp` (the landing record's writer; there is no package `emit-landing`).
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the state `finalize.merge-barrier` as unit text, the operator's waive act and the `ci.checks` adapter are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the merge path, the lease and the dispatch (`PLAN-CL-55`), the bot registry and the step records (`PLAN-CL-54`), the sanity recheck (`PLAN-CL-57`), the review ingestion and the participation records' writer (`automatic-review`, owed to `plan-marshall-mcp`), the operator's waive route, the landing record's writer and the late-accept figure's rendering, the commit and push of the ADR renumbering (owed to `plan-marshall-mcp`).
- Owed outside: see Provenance (`plan-marshall-mcp`, `pm-mcp-clients`, `PLAN-PV-04`, `PLAN-AR-11`).
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass): there is no package `emit-landing`; the landing record's writer, the review ingestion and the participation records' writer are owed to `plan-marshall-mcp` and listed in the owed-outside register.
- Operator (2026-12-11, grilling pass 2, H1; revised for `PLAN-AR-11` by grilling pass 3, I5): a wait on a sibling epic's plan holds the emit only where this plan's own code calls the operation or compiles against a type that plan builds; `PLAN-PV-04` (`ci.checks`) reaches deliverable 5 through a port tested with EasyMock and does not hold the emit; `PLAN-AR-11` now holds it (below).
- Operator (2026-12-11, grilling pass 3, I5): Deliverable 5 consumes `PLAN-AR-11`'s `BaseResultSource` (`pm-core`) instead of a port of its own; this plan compiles against it, so the wait on `PLAN-AR-11` deliverable 2 holds the emit.
- Orchestrator (2026-12-11, grilling pass 3, F-3, ~70 %): Deliverable 1 states that a finding of type `security_guard_removed` is never waived, a rule over `PLAN-CL-52`'s finding-type member (written by `PLAN-CL-58`); no edge is added, the type is read as a value through the findings port.
- Operator (2026-12-11, grilling pass 2, H21): the commit and push of deliverable 4's ADR renumbering are owed to `plan-marshall-mcp` (the unit drives the git primitive) and listed in `PLAN-CL-01`'s owed-outside register; they are not `PLAN-CL-55`'s sync.
- Orchestrator (2026-12-11, grilling pass 4, F-15, ~80 %): the barrier is evaluated under `PLAN-CL-55`'s lease by the unit's state `finalize.merge-barrier`; no code of `PLAN-CL-55` calls `BarrierEvaluator`.
- Orchestrator (2026-12-11, grilling pass 4, F-16, ~85 %): `PM-WATCH-PHASE-33` leaves this plan (deliverable 5's read and the Done-when watch list); `PLAN-CL-51` deliverable 4 deletes it.
- Orchestrator (2026-12-11, grilling pass 4, F-17, ~90 %): deliverable 1(a) reads `FindingSourceKind`, the enum of the `source` values, not `FindingSource` (the provider-adapter interface).
- Orchestrator (2026-12-11, grilling pass 4, F-9, ~80 %): `PM-WATCH-PHASE-80` is this plan's alone; `PM-WATCH-PHASE-79` is `PLAN-CL-54`'s.
- Orchestrator (2026-12-11, grilling pass 4, F-18, ~85 %): this plan is a holding consumer of `PLAN-AR-11` deliverable 2 (`BaseResultSource`, deliverable 5); `PLAN-AR-11`'s consumer list is amended to name it (that spec's change, not this one's).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- A waiver is written only by the operator's act: nothing in this plan writes a waiver record. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: the waiver records and their logs exist and nothing evaluates them: `WaiverRecord.java:46`, `WaiverLog.java:43`, `WaiverConsumptionRecord.java:34`, `WaiverConsumptionLog.java:37`; `waiver.lookup` appears in the sources only as the named sole writer (`WaiverConsumptionLog.java:30`) and in `InvariantId.java:45`.
- OBSERVED: no review-participation type, barrier predicate or `adr_renumbered` code exists in `pm-*/src/main` (`grep` finds none); the schemas `review-participation.schema.json` and `review-bot-registry.schema.json` exist.
- OBSERVED: the specification's barrier sections are `06-finalize-re-entry-and-merge.adoc:155-228` (predicates `:161`, gates `:176`, lookup `:209`, ADR number `:218`).
- OBSERVED: `RetryCounters` holds `merge_barrier_indeterminate` (`RetryCounters.java:54`).
- HYPOTHESIS: the ADR author step's numbers are recorded in the plan's records or derivable from the changed files; verify first, and if neither, the input to `AdrLandingNumbers` is the changed-file list alone.
- HYPOTHESIS: `BarrierEvaluator` joins its three predicates over ports for the findings, the participation records and the check runs, so none needs the store of `PLAN-CL-51`; verify first which of them has landed.
- OBSERVED (2026-12-11 at `5e1cef34e`): no `BaseResultSource` exists in `pm-*`; `PLAN-AR-11` deliverable 2 declares it in `pm-core` (`core/build/BaseResultSource.java`), its implementation being `PLAN-PV-04`'s `ci.checks`.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/BarrierPredicates.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/BarrierEvaluator.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/BarrierOutcome.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/WaiverLookup.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/AdrLandingNumbers.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/package-info.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/ReviewParticipationRecord.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/ReviewParticipationCodec.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/BarrierPredicatesTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/BarrierEvaluatorTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/WaiverLookupTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/AdrLandingNumbersTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/findings/ReviewParticipationCodecTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java`
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-workflow/doc/adr/workflow-finalize/NNN-the-barrier-decides-over-ports.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-the-review-participation-record.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/finalize-pipeline-and-merge.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/06-finalize-re-entry-and-merge.adoc`, `doc/specification/store-schemas/14-plan-instance-waivers-questions.adoc`, `pm-core/src/main/java/de/planmarshall/core/store/WaiverConsumptionLog.java`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-54
- Waits outside this epic: `PLAN-AR-11` deliverable 2 (`BaseResultSource` in `pm-core`, for deliverable 5): **holds the emit** (I5), because deliverable 5 compiles against that interface. `PLAN-PV-04` (`ci.checks`, the implementation of `BaseResultSource`): does not hold the emit (H1); no code of this plan calls it, and the adapter is reported as owed until that plan has landed.
- No edge to `PLAN-CL-51` (edge policy G4): deliverable 1 reads the findings ledger and codec through a port (EasyMock in the tests) until it has landed.
- Sequencing: deliverable 1 and 2 first (the evaluator joins them); the unit's state `finalize.merge-barrier` (unit text, owed to `plan-marshall-mcp`) evaluates the barrier under `PLAN-CL-55`'s lease, and no code of `PLAN-CL-55` calls the evaluator (F-15); the order inside the epic is `PLAN-CL-54`, then this plan and `PLAN-CL-55` in either order.
- Overlaps: `finalize/package-info.java`, `workflow-finalize.adoc` and `doc/plans/finalize-pipeline-and-merge.adoc` with `PLAN-CL-54`, `-55`, `-57`; `core-findings.adoc` with `PLAN-CL-51` and `-54`; `WaiverLog` and `WaiverConsumptionLog` with the operator-API plans of `WS-07`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-56-finalize-pre-merge-barrier.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
