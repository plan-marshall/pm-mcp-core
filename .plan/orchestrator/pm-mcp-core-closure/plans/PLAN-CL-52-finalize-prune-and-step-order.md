# PLAN-CL-52: The `no_production_delta` prune and one order per composed finalize instance

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: finalize-prune-and-land-files (Tasks 1 and 3), phase-sub-workflows (Task 7, the opt-in mutation step)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20. (R10: every claim is proved by a test that fails first, and the finding schema's parity test reads the specification; R13: the finding schema's `format_version` stays 1; R14 and R16: Deliverable 4 changes `pm-runtime`; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-plan.adoc` and `workflow-finalize.adoc`, `pm-core/doc/developer/core-findings.adoc` (the finding-type member, H22, F-3), `pm-core/doc/developer/core-spi.adoc` and `pm-runtime/doc/developer/runtime-job.adoc` (the widened `JobStarter.StartRequest`, Deliverable 4, I3); ADR directories `pm-workflow/doc/adr/workflow-plan/`, `workflow-finalize/` and `pm-core/doc/adr/core-spi/` (next free number at outline time, R11).
- R12 log message holder: `WorkflowLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where Deliverable 3 needs one.
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

At the composition event `realized` the plan instance prunes the steps a change without code does not need (rule `no-code-delta`, built) and the opt-in mutation step a change without production source does not need (reason `no_production_delta`, in the enumeration and in no rule). The finalize pipeline validator already checks one order per kept step of a composed instance; this plan proves that the two steps at order 70 of the default roster pass exactly where the landing axis keeps one of them, and that two kept steps at one order are refused. It also builds the opt-in mutation step itself (Milestone 10, § Mutation Step), which nothing builds at `820d9a5c`: when it runs, `not_run` without a verb, its non-blocking result and the surviving mutants filed as non-blocking findings and rendered in `## Surviving Mutants`. So that the step can hand the verb its scope, it widens the engine port's `core.spi.JobStarter.StartRequest` with an argument map that `pm-runtime`'s `SubprocessJobRunner` passes to the primitive (a widened port, not a new one; `PLAN-CL-47` builds on it). It builds no roster entry, no landing state, no mutation build job and no `no_code_delta` rule (the package file's statement that no package builds it is stale; the rule exists).

## Provenance

- `finalize-prune-and-land-files` Task 1 (the composition on the event `realized`): deliverable 1, its `no_production_delta` half. Its `no_code_delta` half holds at `820d9a5c`; the package file's "built by no package of this index" is corrected inside deliverable 1.
- Task 3 (rule 1 of the validator over the composed instance): deliverable 2.
- Task 2 (the hand-over `default:land-files` at order 70 in the default roster): owed outside, `plan-marshall-mcp` (the default roster lives in the assembly, `FinalizeStepDescriptor` Javadoc). The package ends `blocked` on it.
- `PM-WATCH-DSL-3` (the `realized` version): deliverable 1. `PM-WATCH-PHASE-39` and `PM-WATCH-PHASE-55` belong to Task 2 and stay.
- `phase-sub-workflows` Task 7, its opt-in mutation step (Milestone 10; § Mutation Step; roadmap "Implement the opt-in mutation step `default:mutation`", `PM-EXEC-6`): deliverable 3, placed here by the orchestrator (2026-12-11, grilling pass); the rest of Task 7 is `PLAN-CL-44`'s.
- The argument map of `core.spi.JobStarter.StartRequest` and its passing by `SubprocessJobRunner` (Operator (2026-12-11, grilling pass 3, I3); findings F-6 and E-10: the port carried no arguments at `5e1cef34e`): deliverable 4. `PLAN-CL-47` builds on it.
- Owed outside: the canonical PIT template of the Java build extension, the step's unit text and the `review-code` unit text (`plan-marshall-mcp`). The build job of the verb `mutation` is started through the existing `core.spi.JobStarter` (`JobKind.BUILD`), whose `StartRequest` deliverable 4 widens and which `pm-runtime` of this repository implements; nothing of it is owed to `pm-runtime` (H15, amended by I3).

## Deliverables

Four deliverables, one commit per concern, in the order 1, 2, 4, 3 (deliverable 3's step starts the verb through the request deliverable 4 widens). Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **A realized change without production source prunes the mutation step (tests first, R10) and the statements.** (a) Verify first: read `composition-rules.json` (the rule `no-code-delta`), `CompositionRule.Disjoint`, `CompositionRuleEvaluator`, `PlanFacts` (the realized footprint, absent means indeterminate), `PruneReason.NO_PRODUCTION_DELTA`, `CompositionRulesTest`, `PlanInstanceComposerTest` (the `realized` cases), Phase Workflows § Mutation Step and § Plan Instance Composition, and `PM-WATCH-DSL-3`; say in the note under which id the mutation step is an element of a composed instance (`default:mutation`, HYPOTHESIS below) and whether a rule can say "a source file that is not a test". (b) The rule file gains the rule that prunes the mutation step with reason `no_production_delta` when the realized footprint holds no production source, its `revision` is raised, and an unreadable footprint keeps the step (indeterminate, never pruned, never reported clean). What counts as production source is decided from the specification and written in an ADR; if the rule vocabulary cannot express it (`Disjoint` takes positive globs only), the vocabulary is extended within the closed shape of `CompositionRules` and the extension is stated in the ADR and the guide. (c) The tests: a footprint of tests and documents only prunes the step with the reason and the source fact; a footprint with one production file keeps it; an unreadable footprint keeps it; the version `realized` is composed again when a loop-back adds tasks; each failing at `820d9a5c` (no rule), with a failing run id. `PM-WATCH-DSL-3` is deleted where a named test covers its guard, otherwise rewritten to its remainder. `workflow-plan.adoc`, the ADR, the `doc/Traceability.adoc` row and `doc/plans/finalize-prune-and-land-files.adoc` (the stale sentence) state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **One order per kept step of a composed instance (tests first, R10) and the statements.** (a) Verify first: read `PlanInstanceComposer.verify` (the validator over the kept steps), `LandingStepComposition`, `FinalizePipelineValidator.orderUnique`, `FinalizePipelineValidatorTest`, `PlanFixtures` (the roster fixture holds `default:branch-cleanup` at 70 only) and `workflow-finalize.adoc` § The Rules; say in the note whether the kept-step list `header.steps().phase6()` leaves out a step the landing axis did not bind. (b) A roster with `default:branch-cleanup` and `default:land-files` at order 70 composes without an `ORDER_UNIQUE` violation under `landing.files` (the first kept, the second pruned `plan_default`) and under the other landing variants (the reverse); if the composer hands the validator the unpruned roster, it hands it the kept steps. (c) The tests: the two steps at 70 under each landing variant compose; two kept steps at one order in one composed instance are refused with the rule named (the control); each shown with a failing run id where the behaviour is new at `820d9a5c`, and reported as held where it already holds. `workflow-finalize.adoc` § The Rules states that the rule is per composed instance.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The opt-in mutation step: its states and its findings (tests first, R10) and the statements.** (a) Verify first: read Phase Workflows § Mutation Step (`phase-workflows/03-q-gate-and-execute.adoc:246`), the verb `mutation` (`job-runtime/02-confinement-and-environment.adoc:350,362`: server-only, never a worker's, resolved through the enrolled or canonical template, no verb means `not_run`), Store Schemas § Team File `workflow.json` (`final_verification`), the `## Surviving Mutants` row (`05-finalize-review-metrics-descriptor.adoc:378-380`), the `review-code` half of `pre-submission-self-review` (`04-finalize-step-bands.adoc:195`), `finding-record.schema.json` (`source` enum, `blocking`), `Finding`, `FindingSourceKind` (the enum of the `source` values; `FindingSource` is the provider-adapter interface), `FindingSchemaParityTest` (it reads the specification, R10), the engine port `core.spi.JobStarter` (`JobKind.BUILD`, its `StartRequest` as deliverable 4 widens it) and the findings write seam of `PLAN-CL-51`; say in the note that nothing of the step exists at `820d9a5c` (no `mutation`, `mutant` or `surviving_mutant` symbol in `pm-*/src`), that the state catalogue names no state of the step, and that the `source` enum names no mutation producer. (b) The specification sentence and the schema member for a surviving mutant (Operator (2026-12-11, grilling pass 2, H22)): Store Schemas § Findings Ledger Record states the producer of a mutant finding and its type `surviving_mutant`, and `finding-record.schema.json` (its `format_version` stays 1, R13), the record `Finding` and the enum `FindingSourceKind` carry them: the producer as a new `source` value (the first candidate), the type as one member that carries a finding's type for both `surviving_mutant` and `security_guard_removed` (F-3; `PLAN-CL-58` writes the second value into it), its name and shape read at outline from the specification text and the existing members, or `PLAN-CL-51`'s `rule_id` member reused if it fits; in schema order with the parity test green, and the specification sentence names the member as the finding's type with both values. (c) A pure step decision over recorded values: the step runs only where the project lists `default:mutation` in `final_verification` and only after the other steps of the sweep passed; it is pruned `no_production_delta` (Deliverable 1); a domain without a `mutation` verb records `not_run`; otherwise it starts the verb `mutation` as a build job through the existing `core.spi.JobStarter` (`JobKind.BUILD`; Operator (2026-12-11, grilling pass 2, H15), amended by Operator (2026-12-11, grilling pass 3, I3)) with its scope, the production classes the plan changed, as arguments of the `StartRequest` deliverable 4 widens (the server selects no tests), and takes the parsed result as a value, each surviving mutant with its class, line and mutator. The step is non-blocking: no result of it fails the sweep or calls a remediation policy. Each surviving mutant is filed as a non-blocking finding of type `surviving_mutant` through `PLAN-CL-51`'s seam (a hard dependency since H22); the mutants are offered as a value for the `review-code` facts, and a pure renderer of `## Surviving Mutants` lists each with its class, line and mutator (omitted when there is none). (d) The tests: a project without `default:mutation` not running the step; a failed earlier step not running it; a domain without the verb recording `not_run`; the verb started with the changed production classes as the arguments of its `StartRequest` (an EasyMock double of `JobStarter`); two surviving mutants filed as two non-blocking findings with class, line and mutator and the sweep not failed; a mutation run that fails or is indeterminate never failing the sweep; the section rendered for two mutants and omitted for none; a mutant finding round-tripped with its producer and type and the parity test green — each fails at `820d9a5c` (no step and no member exist), with a failing run id. `workflow-finalize.adoc`, `core-findings.adoc`, one ADR (the step is non-blocking and files through the seam), the `doc/Traceability.adoc` row of `PM-EXEC-6` and the removal of the mutation step from Task 7 of `doc/plans/phase-sub-workflows.adoc` state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The engine port's start request carries the arguments of a job (tests first, R10, R14) and the statements.** (a) Verify first: read `core.spi.JobStarter` (`StartRequest(scopeId, stateId, primitiveId)`, three components and no argument at `5e1cef34e`) and `EnginePortsTest`, `SubprocessJobRunner.start(JobStarter.StartRequest)` and its `PrimitiveJobs.resolve` (the port maps the whole request to a `JobRunner.StartRequest<JobRequest>` through the caller's `PrimitiveJobs`), `JobRequest`, the engine's call site in `WorkflowEngine` (`jobs.start(new JobStarter.StartRequest(...))`), ADR `runtime-job/004`, `runtime-job.adoc` § `JobStarter.start` and the job-runtime specification of a primitive's arguments; say in the note that no argument reaches a job through the port at `5e1cef34e`. (b) `StartRequest` gains an argument map (name to value, empty when the state passes none, never `null`; key and value grammar read at outline from the specification), and with four components it carries `@Builder` (the record rule); `SubprocessJobRunner` passes the arguments to the primitive: the caller's `PrimitiveJobs` resolves the job from the whole request, so the arguments reach the resolved job and are never dropped or re-derived (how they enter the verified job, a `JobRequest` member or the target's placeholders, is decided at outline and stated in the ADR); the engine's existing call passes an empty map (pre-1.0, no shim). The widening is the port H15 names, not a new one (Operator (2026-12-11, grilling pass 3, I3)); `PLAN-CL-47` builds on it (its task verb, taken from the task's declaration, is passed as an argument). (c) The tests: a request with arguments carries them through `start` to the `PrimitiveJobs` resolution and the started job (EasyMock `PrimitiveJobs` where the existing test does not already build one); a request without arguments carries an empty map; a `null` map refused; a primitive without a job spec still refused `primitive_without_job` (the control); the engine's call starting a job as before; each new behaviour failing at `820d9a5c` (the request has three components), with a failing run id. `core-spi.adoc`, `runtime-job.adoc` § `JobStarter.start`, one ADR in `core-spi` (the port is widened, not duplicated) and the `doc/Traceability.adoc` row state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1: the mutation step is pruned with `no_production_delta` for a footprint without production source and kept for one with it and for an unreadable one, each shown by a test that fails at `820d9a5c` with a failing run id; the stale sentence of the package file is corrected.
- D2: the two steps at order 70 compose under each landing variant and two kept steps at one order are refused; a row the code already holds at `820d9a5c` is reported as held, not as new.
- D3: the specification sentence and the finding-type member (carrying `surviving_mutant` here and open to `security_guard_removed`, F-3) exist with the parity test green; the mutation step's run conditions, `not_run`, the verb started with the changed production classes as arguments, its non-blocking result and the filing of each surviving mutant are each shown by a test that fails at `820d9a5c` with a failing run id.
- D4: `JobStarter.StartRequest` carries an argument map that `SubprocessJobRunner` passes to the primitive, an absent map is empty and a `null` one refused, each shown by a test that fails at `820d9a5c` with a failing run id; the engine's existing call is unchanged in behaviour.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the roster entry `default:land-files` is listed as owed to the assembly; the canonical PIT template and the step's unit text are listed as owed, and a build job proved only over an EasyMock double of `JobStarter` is reported as such.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage`, `verify -pl pm-workflow -am`, `test -pl pm-runtime -am` (deliverable 4) and `verify -Pintegration-tests -pl pm-core -am` (the finding schema changes, H22) green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the roster entry and the landing state `finalize.land-files` (owed outside), the `no_code_delta` rule (built), the composition of the event `realized` itself (`PLAN-CL-40`/`PLAN-CL-44`), the findings write seam itself (`PLAN-CL-51`), the self-review's `review-code` judging of the mutants (the self-review plans), the canonical PIT template (owed outside).
- Orchestrator (2026-12-11, grilling pass): the mutation step (Milestone 10) is this plan's (Deliverable 3); the park of milestones 10 and 12 is lifted as of 2026-12-10 (Operator decision (2026-12-11, grilling G11)).
- Owed outside: the descriptor of `default:land-files` in the default roster and the unit text of `finalize.land-files`: `plan-marshall-mcp` (`default-units-and-drift-tests`). The index row of `finalize-prune-and-land-files` ends `blocked` on it.
- Operator decisions still owed (R07): none; the production-source definition is a design decision of the outline, recorded in an ADR.
- Operator (2026-12-11, grilling pass 2, H15; amended by grilling pass 3, I3): Deliverable 3's mutation verb is started through the existing `core.spi.JobStarter` with `JobKind.BUILD`; no new build-job port is declared, the existing port is widened (Deliverable 4), and nothing of it is owed to `pm-runtime` (it is in this repository and implements the port).
- Operator (2026-12-11, grilling pass 3, I3): Deliverable 4 widens `core.spi.JobStarter.StartRequest` with an argument map and `pm-runtime`'s `SubprocessJobRunner` passes the arguments to the primitive (tests first); Deliverable 3(c) starts the verb `mutation` with its scope, the changed production classes, as arguments. H15 amended: a widened port, not a new one. `PLAN-CL-47` builds on it.
- Orchestrator (2026-12-11, grilling pass 3, F-5, ~95 %): the enum of a finding's producer is `FindingSourceKind` (`FindingSource` is the provider-adapter interface); Deliverable 3 and the Expected Surface name `FindingSourceKind`.
- Orchestrator (2026-12-11, grilling pass 3, F-3, ~70 %): Deliverable 3's new member carries a finding's type for both `surviving_mutant` and `security_guard_removed` (one member; name and shape at the outline, or `PLAN-CL-51`'s `rule_id` reused if it fits); `PLAN-CL-58` builds on it and writes `security_guard_removed` into it.
- Operator (2026-12-11, grilling pass 2, H22): Deliverable 3 adds the specification sentence and the schema member for `surviving_mutant` (the producer and class of a mutant finding) instead of only reporting the gap; `PLAN-CL-51` becomes a hard dependency because both edit the finding schema. `finding-record.schema.json` changes only by that member; its `format_version` stays 1.
- ADR rule: the next free number of `pm-workflow/doc/adr/workflow-plan/` and `workflow-finalize/` at outline time (R11); never assume a number.
- The rule file stays a closed shape: no rule adds an element, raises a budget or names a gate (`CompositionRules` refusals). No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: `PruneReason.NO_PRODUCTION_DELTA` exists (`PruneReason.java:54`) and no rule uses it: the rule file holds `no-code-delta` (`composition-rules.json:96`) and its revision is `"3"` (`:3`); the only other occurrences are two header tests (`PlanInstanceHeaderTest.java:658-660`).
- OBSERVED: the `no_code_delta` prune is built and tested (`CompositionRulesTest.java:186-196`, `PlanInstanceComposerTest.java:509-580`); the package file's statement that no package builds it is stale.
- OBSERVED: `CompositionRule.Disjoint` takes positive globs only and treats an unknown or empty list as indeterminate (`CompositionRule.java:153-181`); `PlanFacts` answers an absent realized footprint as unknown (`PlanFacts.java:62-65`).
- OBSERVED: `PlanInstanceComposer.verify` hands the finalize pipeline validator the default roster filtered to `header.steps().phase6()` (`PlanInstanceComposer.java:835-837`); the roster fixture holds `default:branch-cleanup` at 70 and no `default:land-files` (`PlanFixtures.java:106`).
- OBSERVED: the default roster lives in the assembly (`FinalizeStepDescriptor` Javadoc, `finalize/package-info.java`).
- HYPOTHESIS: the mutation step is a prunable element under the id `default:mutation` (a config key names it, `EffectiveConfigKeysTest.java:158`); verify first how the instance header lists it, since the specification also lists it in `final_verification`.
- OBSERVED (re-grounded 2026-12-11 at `5e1cef34e`): no `mutation`, `mutant` or `surviving_mutant` symbol exists in `pm-*/src`; the state catalogue names no state of the step; the finding record's `source` enum (`finding-record.schema.json:23`) names no mutation producer; the specification states the step (`03-q-gate-and-execute.adoc:246`), the verb (`job-runtime/02-confinement-and-environment.adoc:350,362`) and the section `## Surviving Mutants` (`05-finalize-review-metrics-descriptor.adoc:378-380`).
- HYPOTHESIS: a new `source` value carries the producer of a mutant finding, and one type member carries both `surviving_mutant` and `security_guard_removed` (F-3), either a new member or `PLAN-CL-51`'s `rule_id`; verify first (Deliverable 3(a)) and choose the member the specification text and the existing members support, writing the specification sentence with it (H22).
- OBSERVED (2026-12-11 at `5e1cef34e`): `core.spi.JobStarter` declares `JobKind.BUILD` and is implemented by `pm-runtime`'s `SubprocessJobRunner` (`SubprocessJobRunner.java:1229`); its `StartRequest` has the three components `scopeId`, `stateId`, `primitiveId` and no argument (`JobStarter.java:97`); `SubprocessJobRunner.start` resolves the job from the whole request through the caller's `PrimitiveJobs` (`:550-557`, `:1230-1236`); the engine's only production call is `WorkflowEngine.java:1433`, the tests `EnginePortsTest` and `SubprocessJobRunnerTest` construct it.
- OBSERVED (2026-12-11 at `5e1cef34e`): the enum of the `source` values is `FindingSourceKind` (`Finding.java:84`); `FindingSource` is the provider-adapter interface of `core.findings`.
- HYPOTHESIS: `header.steps().phase6()` already omits a step pruned `plan_default`, so deliverable 2 is a test and a Javadoc line; verify first, and if it holds, report deliverable 2 as held and built as a test only.

## Expected Surface

- `pm-workflow/src/main/resources/de/planmarshall/workflow/plan/composition-rules.json`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRule.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRules.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/CompositionRulesTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/CompositionRuleEvaluatorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanFixtures.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceHeaderTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/FinalizePipelineValidatorTest.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-workflow/doc/adr/workflow-plan/NNN-production-source-is-what-the-mutation-prune-reads.adoc` (new; number at outline, R11)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/MutationStep.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SurvivingMutant.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SurvivingMutantsSection.java` (new, name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/MutationStepTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/SurvivingMutantsSectionTest.java` (new)
- `pm-workflow/doc/adr/workflow-finalize/NNN-the-mutation-step-is-non-blocking-and-files-through-the-seam.adoc` (new; number at outline, R11)
- `pm-core/src/main/resources/de/planmarshall/core/findings/finding-record.schema.json` (the surviving-mutant member, H22)
- `pm-core/src/main/java/de/planmarshall/core/findings/Finding.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingSourceKind.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingSchemaParityTest.java`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-core/src/main/java/de/planmarshall/core/spi/JobStarter.java` (the argument map, Deliverable 4)
- `pm-core/src/test/java/de/planmarshall/core/spi/EnginePortsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/SubprocessJobRunnerTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java` (the existing call passes an empty map)
- `pm-core/doc/developer/core-spi.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-core/doc/adr/core-spi/NNN-the-job-start-request-carries-arguments.adoc` (new; number at outline, R11)
- `doc/specification/store-schemas/03-findings-and-review-records.adoc` (the surviving-mutant sentence, H22)
- `doc/implementation-watch/workflow-dsl.adoc`
- `doc/plans/finalize-prune-and-land-files.adoc`
- `doc/plans/phase-sub-workflows.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append] (only if Deliverable 3 logs)
- Read only: `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`, `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `doc/specification/phase-workflows/04-finalize-step-bands.adoc`, `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`, `doc/specification/job-runtime/02-confinement-and-environment.adoc`, `doc/specification/store-schemas/07-project-configuration.adoc`, `doc/specification/workflow-dsl/09-plan-instance.adoc`, `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/FinalizePipelineValidator.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobRequest.java`, `pm-runtime/doc/adr/runtime-job/004-runner-implements-job-runner-and-job-starter.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-51
- Waits outside this epic: the roster entry `default:land-files` (`plan-marshall-mcp`) for the package to close; the canonical PIT template (`plan-marshall-mcp`) for the step to run end to end; the plan itself waits for neither.
- `PLAN-CL-51` is a hard dependency (Operator (2026-12-11, grilling pass 2, H22)): both edit `finding-record.schema.json`, and the mutation step's findings are filed through its seam. Otherwise independent of the other plans of `WS-09`.
- Gate for `PLAN-CL-47` (Operator (2026-12-11, grilling pass 3, I3)): its deliverable 3 passes the task's verb, taken from the task's declaration, as an argument of the `StartRequest` deliverable 4 widens.
- Gate for `PLAN-CL-58` (F-3): its deliverable 4 writes `security_guard_removed` into deliverable 3's finding-type member.
- Overlaps: `composition-rules.json`, `CompositionRules`, `CompositionRulesTest` and `PlanInstanceComposer` are shared with `PLAN-CL-40` and `PLAN-CL-43` (the land-lane and replan rules); `finding-record.schema.json`, `Finding` and `FindingSchemaParityTest` with `PLAN-CL-51` (ordered by the dependency) and `PLAN-CL-40`; `doc/plans/phase-sub-workflows.adoc` with `PLAN-CL-40` and `PLAN-CL-44` (which removes the rest of Task 7); `JobStarter`, `EnginePortsTest`, `SubprocessJobRunner` and `SubprocessJobRunnerTest` with `PLAN-CL-47` (ordered by its edge) and any plan that edits the job runner; `WorkflowEngine` with the engine plans; `doc/plans/README.adoc` with every plan that closes a package. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-52-finalize-prune-and-step-order.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
