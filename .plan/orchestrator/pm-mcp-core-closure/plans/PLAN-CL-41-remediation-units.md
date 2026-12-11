# PLAN-CL-41: The remediation policy units: action set, template, decide and choose, call sites and budgets

epic: pm-mcp-core-closure
workstream: WS-07-planning-phases-lanes-replanning
lane: runbook
package: remediation-units (Tasks 1 to 4, and the per-round record of the findings a round carried)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record only where a deliverable needs one; R13: the policy counter's format changes in place (deliverable 5); R14: deliverable 5 changes `core.store`; R15: `pm-workflow` code; the unit files are fixture copies, never the product's.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-engine.adoc`, `workflow-verify.adoc` and `workflow-screening` if the outline creates it (`pm-workflow/doc/developer/` has no such page at `820d9a5c`), and `pm-core/doc/developer/core-store.adoc` for the policy counter's round records (deliverable 5); ADR directories `pm-workflow/doc/adr/workflow-engine/` and `workflow-verify/` (next free number at outline time, R11).
- R12 log message holder: `WorkflowLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Every blocking failure of a plan gets a bounded self-remedy through one of six `remediation.*` units, then a defined fallback end. The engine checks the units' compiled invariants, and the plan instance header names the six units, but nothing runs them: the evidence template, the server's decision of which remedy to offer, the validation of a model's choice, the conservative fallback and the call sites with their budgets are specified and not built. This plan builds that runtime logic in `pm-workflow` over fixture copies of the units, including the pure gathering logic of five evidence classes over the failure envelope of `PLAN-AR-09`, and the per-round record of the findings a remediation round carried, from which `PLAN-CL-85` counts `findings_cleared`. It builds no unit text, no failure envelope, no server job registration, no findings write seam and no finalize caller.

## Provenance

- `remediation-units` Task 1 (the six units, their outcomes, the closed action set): deliverable 1.
- Task 2 (the unit template, the evidence of each class, the screening, the base result): deliverable 2, with the pure gathering logic of the evidence classes `ci`, `analysis`, `review`, `merge_conflict` and `qgate` (Orchestrator (2026-12-11, grilling pass)); the failure envelope and the `build` class are `PLAN-AR-09` D2's.
- Task 3 (decide and choose, the conservative fallback): deliverable 3.
- Task 4 (call sites, default budgets, the effective ceiling, the one-at-a-time order, the exhausted exit): deliverable 4.
- New (Operator (2026-12-11, grilling pass 2, H31(b))): the per-round record of the findings a remediation round carried, which `PLAN-CL-85` D3 reads to count `findings_cleared`: deliverable 5.
- Task 5 (the compiled invariants): done at `820d9a5c` (`RemediationInvariants`), not carried. Task 6 (the findings write seam): `PLAN-CL-51`.
- Owed outside: the six default unit files, their drift test and the skills of the triage roles: `plan-marshall-mcp` / `default-units-and-drift-tests`; the server job registration of the evidence gatherings (`remediation.gather-*-evidence`): `plan-marshall-mcp` (owed-outside register of `PLAN-CL-01`).
- Built elsewhere: the derived `decision.blocks` read and its submit-time refusal (task 1 of `decision-engine`) are built by `PLAN-V2-23` (#850, `DecisionBlocks.java:71`, `DecisionEnvelopeReader.java:72-74`); the wait region, barrier and merge path: `PLAN-CL-54` to `PLAN-CL-57`.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The closed action set and the units' outcomes (tests first, R10).** (a) Verify first: read the specification (`workflow-dsl/08-remediation-units.adoc#remediation-units`, `state-catalogue/08-remediation-units.adoc`), `RemediationClass`, `HeaderSchemaCheck.POLICY_UNITS`, `RemediationInvariants` and the fixture `remediation-qgate-findings.pmwf`; say in the note where the action and outcome vocabulary lives now (the closed enumerations are partly in test fixtures only). (b) The closed action set `retry` (reason `flaky`, `infra` or `timeout`), `fix`, `loop_back` and `request_waiver`, and each unit's outcomes (`resolved`, `waived`, `exhausted`, `fix_requested`, with the per-class subset the specification table fixes: `remediation.merge-conflict` has no `request_waiver` and no `waived`), are typed values of `pm-workflow`, and a copy that binds an action outside the set or declares an outcome its class does not admit is refused by the verifier with the unit named. (c) The tests: one row per unit of the specification table; a copy binding an action outside the set refused; the merge-conflict unit offered `request_waiver` refused — each fails at `820d9a5c` or is reported as held by `RemediationInvariants`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The unit template: the evidence gathering of five classes, the screening and the base result (tests first, R10).** (a) Verify first: read the specification's Unit Template (items 1 to 3, 13), the gather states of `state-catalogue/08-remediation-units.adoc` (`:175`, `:223`, `:271`) and `state-catalogue/11-remediation-units-merge-qgate-spend.adoc` (`:30`, `:80`), `workflow.screening` (package-info only), `model-work/07-untrusted-text-screening.adoc`, the evidence directory section (`store-schemas/14-plan-instance-waivers-questions.adoc#evidence-directory`) and `PLAN-AR-09`'s `FailureEnvelope` with its codec (`pm-core` `core.store`) as landed. (b) Over `PLAN-AR-09`'s `FailureEnvelope` and its fingerprint (never a second normalisation), the pure in-repo gathering logic of the five evidence classes `ci`, `analysis`, `review`, `merge_conflict` and `qgate`: from the inputs a gather job hands in (for `ci`, a neutral `pm-core` value of the check results, `CheckResults` (name and package at outline), which the job of the assembly fills from the provider read, so `pm-workflow` names no provider type; for the others, the reads their states name), each yields its envelopes and the no-verdict kind of its class (`undecidable`, `evidence_missing` and the others the states fix); the `build` class is `PLAN-AR-09` D2's. The registration of each gather as a server job is owed to plan-marshall-mcp. Then the screening of external text (verdicts validated fail-closed and cached by the SHA-256 of the text: a `suspicious` or missing verdict is withheld, only its structured fields reach a model) and the base result: the verdict of the base (whether the base shows the red with the same fingerprints) enters as a value the caller hands in, never computed or fetched here (H1); this deliverable routes on it only: a red the base verdict shows is `baseline_red` and never reaches `decide`. (c) The tests: the envelopes and the no-verdict kind of each of the five classes from fixtures of their inputs; a withheld item; a verdict missing refused fail-closed; a cached verdict reused by hash; a baseline-only red (a base verdict handed in as a value) kept from `decide`, with the matched control of a red the handed-in base verdict does not show reaching `decide` — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Decide and choose at run time, with the conservative fallback (tests first, R10).** (a) Verify first: read the specification's Unit Template items 4 to 9 and `state-catalogue/08-remediation-units.adoc#remediation-decide`, `LoopBackBudget` and `WorkflowStatus` (`policy_counters`), and say in the note how the named primitives (`remediation.check-budgets`, `remediation.offer-actions`, `remediation.conservative-retry`, `remediation.conservative-end`) are declared at `820d9a5c`: they exist in test fixtures only (`InvariantFixtures`, `TestPrimitives`), `workflow.primitive` holds `package-info.java`. (b) The server computes the offered remedies (each bound action whose budget is left, `loop_back` only in the worktree, `request_waiver` only while the failing gate is on the closed waivable list and a bound action is offered beside it); one remedy is taken without a task, several enter `choose`; the model's choice is validated (a `retry` reason from the enumeration, a `fix` summary of 1 to 500 characters, an unchanged artifact refused `fix_unchanged`); a lost or infeasible decision task takes the conservative fallback (`retry` once per unit instance where bound and its budget is left, otherwise `exhausted`; a unit without `retry` ends `exhausted`) and never routes to the operator. `remediation.decide`, `remediation.choose` and `remediation.conservative` are decision points (`model-work/11-decision-records.adoc:151,157`): their record is appended through a port this plan declares (EasyMock in the tests; the caller wires `PLAN-CL-32`'s writer; no edge, edge policy G4); if the outline finds the record is not this plan's to write, the port is not declared and the landing says so. (c) The tests: one remedy taken without a task, two creating the task, an unqualified role taking the fallback with its reason, an invalid choice refused with the field named, a fix that changes nothing still charged — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The call sites, their default budgets and the effective ceiling, and the statements (tests first, R10).** (a) Verify first: read the specification's Call Sites & Default Budgets table, `timeouts/01-job-budgets-and-waits.adoc#remediation-budgets`, `#retry-budget` and `#fix-budget`, `LoopBackBudget`, `PolicyCall` and `BoundArgument`, and `plan-instance` composition (`CompositionRules`). (b) The default retry and fix budget of each call state, the effective ceiling with its source (the template's argument, a composition rule or a `raise` waiver id) capped by the compiled hard limits, the one-at-a-time order of the wait region (CI, analysis, review findings), the exhausted unit's exit per call state, and a `land` plan's exhaustion handing the plan back (the `actions=[retry]` binding of the land lane is `PLAN-CL-40`'s rule and is not built here; Orchestrator (2026-12-11, grilling pass)). (c) The tests: each call state's default budget and the source of its ceiling; a spent budget; a ceiling above the hard limit capped; two failing classes in the wait region taken one at a time in the fixed order; a `land` plan's exhaustion over `PLAN-CL-40`'s binding. (d) The statements of the four deliverables, written with their code: the developer guides, one ADR per design decision, `doc/Traceability.adoc` rows of `PM-WF-7`, `PM-WF-9` and `PM-WF-16`, the watch items `PM-WATCH-DSL-30`, `-31`, `-35` and `PM-WATCH-PHASE-13` deleted where a named test covers their guard, and the removal of Tasks 1 to 4 from `doc/plans/remediation-units.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The per-round record of the findings a round carried (tests first, R10, R13, R14).** (a) Verify first: read `policy-counter.schema.json`, `WorkflowStatus` and `WorkflowStatusCodec` (the policy counter), `LoopBackBudget` (where `fix_used` is charged), § Fix Attribution (`store-schemas/03-findings-and-review-records.adoc#fix-attribution`), `phase-workflows/03-q-gate-and-execute.adoc:101` and `PLAN-CL-85` D3; say in the note where a round of a class is counted. (b) The class's policy counter gains a list of round records, one per charged fix, each with the round (the value of `fix_used` the fix charged), the ids of the findings the round's fix task carried, and the fix commit where it exists; it is written in the transaction that charges the fix, append-only, and survives a renewal (`renewed_from`) unchanged. The schema, the record, the codec and the specification section change together in place (R13, format version 1), with the parity test; `policy-counter.schema.json` leaves the codec-less list of `UnreadSchemaFilesTest` (`:75`) for its codec-backed set once the codec reads it whole, else the test keeps it with the reason. (c) The tests: a charged fix appends one round record with its findings and commit; a refused `fix_unchanged` appends none; a renewal keeps the records; a round with no findings carried records an explicit empty list; the codec round trip and the schema parity; each fails at the head of `main` before this plan. `PLAN-CL-85` D3 is the consumer.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D4: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id; what `RemediationInvariants` already enforces is reported as held, not as new.
- Watch: `PM-WATCH-DSL-30`, `-31`, `-35` and `PM-WATCH-PHASE-13` are deleted where a named test covers the guard, otherwise rewritten to their remainder; `PM-WATCH-PHASE-33`, `PM-WATCH-STORE-4` and `-31` are `PLAN-CL-51`'s.
- D5: the round record per class and round, its codec round trip and the schema parity, shown by tests that fail at the head of `main` before this plan.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the unit text, the server job registration of the evidence gatherings (with the fill of `CheckResults` from the provider read) and the call-state wiring of the finalize units are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the findings write seam (`Finding` members, `claim_refuted`, the `FIX` reply: `PLAN-CL-51`), the Q-Gate's calls (`PLAN-CL-44`), the Phase 5 routing of a remediation and the allocation of its fix tasks (`PLAN-CL-88`, J2), the finalize wait region, barrier and merge path (`PLAN-CL-54` to `PLAN-CL-57`), the unit loader (`PLAN-CL-62`/`PLAN-CL-63`), the failure envelope and the `build` gathering (`PLAN-AR-09` D2), the land lane's `actions=[retry]` binding (`PLAN-CL-40`), the `decision.blocks` read and refusal (built by `PLAN-V2-23`, #850).
- Owed outside: the six default unit files and the triage skills: `plan-marshall-mcp`; the registration of the evidence gatherings as server jobs, with the fill of the `ci` gathering's `CheckResults` from `PLAN-PV-04`'s `ci.checks` and of the other inputs from the other `PLAN-PV-*` reads: `plan-marshall-mcp` (owed-outside register of `PLAN-CL-01`).
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 2, H1): the `ci` evidence gathering takes a neutral `pm-core` value of the check results that the job of the assembly fills; the emit no longer waits on `PLAN-PV-04`. The wait on `PLAN-AR-09` D2 is kept, because deliverable 2 compiles against the `FailureEnvelope` record, its codec and its fingerprint (`pm-core` `core.store`) that `PLAN-AR-09` D2 builds.
- Operator (2026-12-11, grilling pass 2, H31(b)): deliverable 5 records per remediation round which findings it carried, so that `PLAN-CL-85` D3 can count `findings_cleared`; the record sits with the round's existing count, in the class's policy counter of `status.json` (`policy_counters.<class>`, `policy-counter.schema.json`), keyed by the round number that `fix_used` charges.
- Orchestrator (2026-12-11, grilling pass 4, E-19, ~85 %): deliverable 3 appends the decision records of `remediation.decide`/`choose`/`conservative` through a port this plan declares, never through a hard edge to `PLAN-CL-32` (edge policy G4); its text now says so, as the Dependencies section already did.
- Orchestrator (2026-12-11, grilling pass 4, E-20, ~70 %): deliverable 2's base result takes the base verdict as a value the caller hands in (H1) and only routes on it (`baseline_red` kept from `decide`); this plan computes and fetches no base result.
- Orchestrator (2026-12-11, grilling pass 4, E-21, ~75 %): `UnreadSchemaFilesTest` is in the Expected Surface, because deliverable 5 gives `policy-counter.schema.json` (listed codec-less at `:75`) a codec.
- Operator (2026-12-11, grilling pass 4, J2): the Phase 5 routing of a remediation (`execute.route-build-cause`, the `sweep` cause of `execute.remediate-build`, `execute.allocate-remediation`, `execute.route-commit-cause` and the routing into `execute.remediation-commit`) is `PLAN-CL-88`'s, which builds on this plan's outcomes (`resolved`, `fix_requested`, `exhausted`) and call sites; this plan gates it and builds none of the routing.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable, except `policy-counter.schema.json`, which deliverable 5 changes in place (R13, format version 1) with its specification section and parity test. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: the six units are named by `HeaderSchemaCheck.POLICY_UNITS` (`HeaderSchemaCheck.java:79-81`); `RemediationClass` has the eight classes (`RemediationClass.java`); `RemediationInvariants` and `InvariantId.INV_REM_1` to `INV_REM_7` exist (`InvariantId.java:123-145`); the fixture `remediation-qgate-findings.pmwf` is the only unit copy under `pm-workflow/src/test/resources/unit-fixtures/defaults`.
- OBSERVED: `workflow.screening` and `workflow.primitive` hold `package-info.java` only; the names `remediation.check-budgets` and `remediation.offer-actions` occur only in test sources (`InvariantFixtures.java:365`, `TestPrimitives.java:120`).
- OBSERVED: `LoopBackBudget` charges `policy_counters` per class and returns `exhausted` for a spent budget (`LoopBackBudget.java:22,47`); `WorkflowStatus` keeps `policy_counters` for plan scopes only (`WorkflowStatus.java:107,176`).
- OBSERVED: no class of `pm-*/src/main` reads a failure envelope, a fingerprint or a screening verdict.
- HYPOTHESIS: the effective-ceiling resolution belongs to the plan-instance composition (`CompositionRules`/`PolicyCall`) rather than to the engine; verify first (Deliverable 4(a)).
- OBSERVED: the gather states of the five classes are `state-catalogue/08-remediation-units.adoc:175,223,271` (`ci`, `analysis`, `review`) and `11-remediation-units-merge-qgate-spend.adoc:30,80` (`merge_conflict`, `qgate`); each names a `remediation.gather-*-evidence` job.
- OBSERVED: `decision.blocks` is derived on read and refused at submit by `PLAN-V2-23` (#850: `DecisionBlocks.java:71`, `DecisionEnvelopeReader.java:72-74`).
- HYPOTHESIS: the gathering logic of each class is a pure function over the inputs its job hands in, and only the job registration is the assembly's; verify first (Deliverable 2(a)).
- OBSERVED: a round of a class is counted only in its policy counter (`policy-counter.schema.json`: `retry_used`, `fix_used`, `renewed_from`, `last_retry`; `WorkflowStatus`, `WorkflowStatusCodec`, charged by `LoopBackBudget`); no record names the findings a round carried, and `PLAN-CL-85` D3 reads it from this plan (`plans/PLAN-CL-85-fix-balance.md`, deliverable 3).
- OBSERVED: no `pm-core` type carries CI check results (`pm-core/src/main` names no check run or check result type).

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RemediationAction.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RemediationOutcome.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RemediationOffer.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RemediationChoice.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RemediationCallSites.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/LoopBackBudget.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/screening/EvidenceGathering.java` (new, name and package at outline; the five classes)
- `pm-workflow/src/main/java/de/planmarshall/workflow/screening/ScreeningVerdicts.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/RemediationInvariants.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PolicyCall.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRules.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RemediationOfferTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RemediationChoiceTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RemediationCallSitesTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/screening/EvidenceGatheringTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/CheckResults.java` (new, HYPOTHESIS; name and package at outline: the neutral value of the `ci` gathering)
- `pm-core/src/main/resources/de/planmarshall/core/store/policy-counter.schema.json` (deliverable 5)
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java` (deliverable 5)
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java` (deliverable 5)
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java` (deliverable 5)
- `pm-core/src/test/java/de/planmarshall/core/store/UnreadSchemaFilesTest.java` (deliverable 5; `policy-counter.schema.json` is listed codec-less at `:75`)
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/LoopBackBudgetTest.java` (deliverable 5)
- `pm-core/doc/developer/core-store.adoc` (deliverable 5)
- `doc/specification/store-schemas/02-workflow-state-store.adoc` (deliverable 5; the policy counter's members)
- Read only: `pm-core/src/main/java/de/planmarshall/core/store/FailureEnvelope.java` (`PLAN-AR-09` D2)
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/AdditionalRulesTest.java`
- `pm-workflow/src/test/resources/unit-fixtures/defaults/remediation-ci-failure.pmwf` (new, fixture copy)
- `pm-workflow/src/test/resources/unit-fixtures/defaults/remediation-merge-conflict.pmwf` (new, fixture copy)
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `pm-workflow/doc/adr/workflow-engine/NNN-the-offered-remedies-are-computed-by-the-server.adoc` (new; number at outline, R11)
- `doc/implementation-watch/workflow-dsl.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/remediation-units.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/workflow-dsl/08-remediation-units.adoc`, `doc/specification/state-catalogue/08-remediation-units.adoc`, `doc/specification/timeouts/01-job-budgets-and-waits.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-40, PLAN-CL-51
- Waits outside this epic: `PLAN-AR-09` D2 (the `FailureEnvelope`, its codec and fingerprint in `pm-core` `core.store`, which deliverable 2's code compiles against). It holds the emit. No wait on `PLAN-PV-04`: the `ci` gathering takes the neutral `CheckResults` value, and the fill from `ci.checks` is the assembly's (H1).
- `PLAN-CL-32`'s writer takes the decision-log records of `remediation.decide`/`choose`/`conservative` (deliverable 3) through a port this plan declares (EasyMock in the tests; the caller wires CL-32's writer), with no hard edge (edge policy, Operator decision (2026-12-11, grilling G4): the plan only appends records through the writer's seam); the derived `decision.blocks` read is built by `PLAN-V2-23` (#850) and needs no edge.
- The index records this package as depending on `phase-sub-workflows`; the build order the package file states holds: the findings write seam of `PLAN-CL-51` is built before `PLAN-CL-44` calls into it. `PLAN-CL-40` is the gate because the units are phase-scoped.
- `PLAN-CL-85` (the fix balance) consumes deliverable 5's round record for `findings_cleared`.
- Gate for `PLAN-CL-88` (the Phase 5 remediation routing; Operator (2026-12-11, grilling pass 4, J2)): it routes the outcomes of `execute.remediate-build` that deliverables 1 and 4 fix and allocates the fix tasks a `fix_requested` asks for.
- Overlaps: `WorkflowStatus`, `WorkflowStatusCodec` and `02-workflow-state-store.adoc` with the other plans that change the status (deliverable 5 changes the policy counter only); `LoopBackBudget`, `PolicyCall` and `CompositionRules` are shared with `PLAN-CL-40` and `PLAN-CL-43` (the re-planning budget and the renewal of the allowance at a re-entry); `RemediationInvariants` with `PLAN-CL-44`; `doc/plans/remediation-units.adoc` with `PLAN-CL-51` (Task 6). The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-41-remediation-units.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
