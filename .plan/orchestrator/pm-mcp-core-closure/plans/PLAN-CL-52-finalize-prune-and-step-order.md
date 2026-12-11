# PLAN-CL-52: The `no_production_delta` prune and one order per composed finalize instance

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: finalize-prune-and-land-files (Tasks 1 and 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R15, R19, R20. (R10: every claim is proved by a test that fails first; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-plan.adoc` and `workflow-finalize.adoc`; ADR directories `pm-workflow/doc/adr/workflow-plan/` and `workflow-finalize/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

At the composition event `realized` the plan instance prunes the steps a change without code does not need (rule `no-code-delta`, built) and the opt-in mutation step a change without production source does not need (reason `no_production_delta`, in the enumeration and in no rule). The finalize pipeline validator already checks one order per kept step of a composed instance; this plan proves that the two steps at order 70 of the default roster pass exactly where the landing axis keeps one of them, and that two kept steps at one order are refused. It builds no roster entry, no landing state and no `no_code_delta` rule (the package file's statement that no package builds it is stale; the rule exists).

## Provenance

- `finalize-prune-and-land-files` Task 1 (the composition on the event `realized`): deliverable 1, its `no_production_delta` half. Its `no_code_delta` half holds at `820d9a5c`; the package file's "built by no package of this index" is corrected inside deliverable 1.
- Task 3 (rule 1 of the validator over the composed instance): deliverable 2.
- Task 2 (the hand-over `default:land-files` at order 70 in the default roster): owed outside, `plan-marshall-mcp` (the default roster lives in the assembly, `FinalizeStepDescriptor` Javadoc). The package ends `blocked` on it.
- `PM-WATCH-DSL-3` (the `realized` version): deliverable 1. `PM-WATCH-PHASE-39` and `PM-WATCH-PHASE-55` belong to Task 2 and stay.

## Deliverables

Two deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **A realized change without production source prunes the mutation step (tests first, R10) and the statements.** (a) Verify first: read `composition-rules.json` (the rule `no-code-delta`), `CompositionRule.Disjoint`, `CompositionRuleEvaluator`, `PlanFacts` (the realized footprint, absent means indeterminate), `PruneReason.NO_PRODUCTION_DELTA`, `CompositionRulesTest`, `PlanInstanceComposerTest` (the `realized` cases), Phase Workflows § Mutation Step and § Plan Instance Composition, and `PM-WATCH-DSL-3`; say in the note under which id the mutation step is an element of a composed instance (`default:mutation`, HYPOTHESIS below) and whether a rule can say "a source file that is not a test". (b) The rule file gains the rule that prunes the mutation step with reason `no_production_delta` when the realized footprint holds no production source, its `revision` is raised, and an unreadable footprint keeps the step (indeterminate, never pruned, never reported clean). What counts as production source is decided from the specification and written in an ADR; if the rule vocabulary cannot express it (`Disjoint` takes positive globs only), the vocabulary is extended within the closed shape of `CompositionRules` and the extension is stated in the ADR and the guide. (c) The tests: a footprint of tests and documents only prunes the step with the reason and the source fact; a footprint with one production file keeps it; an unreadable footprint keeps it; the version `realized` is composed again when a loop-back adds tasks; each failing at `820d9a5c` (no rule), with a failing run id. `PM-WATCH-DSL-3` is deleted where a named test covers its guard, otherwise rewritten to its remainder. `workflow-plan.adoc`, the ADR, the `doc/Traceability.adoc` row and `doc/plans/finalize-prune-and-land-files.adoc` (the stale sentence) state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **One order per kept step of a composed instance (tests first, R10) and the statements.** (a) Verify first: read `PlanInstanceComposer.verify` (the validator over the kept steps), `LandingStepComposition`, `FinalizePipelineValidator.orderUnique`, `FinalizePipelineValidatorTest`, `PlanFixtures` (the roster fixture holds `default:branch-cleanup` at 70 only) and `workflow-finalize.adoc` § The Rules; say in the note whether the kept-step list `header.steps().phase6()` leaves out a step the landing axis did not bind. (b) A roster with `default:branch-cleanup` and `default:land-files` at order 70 composes without an `ORDER_UNIQUE` violation under `landing.files` (the first kept, the second pruned `plan_default`) and under the other landing variants (the reverse); if the composer hands the validator the unpruned roster, it hands it the kept steps. (c) The tests: the two steps at 70 under each landing variant compose; two kept steps at one order in one composed instance are refused with the rule named (the control); each shown with a failing run id where the behaviour is new at `820d9a5c`, and reported as held where it already holds. `workflow-finalize.adoc` § The Rules states that the rule is per composed instance.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1: the mutation step is pruned with `no_production_delta` for a footprint without production source and kept for one with it and for an unreadable one, each shown by a test that fails at `820d9a5c` with a failing run id; the stale sentence of the package file is corrected.
- D2: the two steps at order 70 compose under each landing variant and two kept steps at one order are refused; a row the code already holds at `820d9a5c` is reported as held, not as new.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the roster entry `default:land-files` is listed as owed to the assembly.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -pl pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the roster entry and the landing state `finalize.land-files` (owed outside), the `no_code_delta` rule (built), the composition of the event `realized` itself (`PLAN-CL-40`/`PLAN-CL-44`), the mutation step's states and its findings (`PLAN-CL-44`).
- Owed outside: the descriptor of `default:land-files` in the default roster and the unit text of `finalize.land-files`: `plan-marshall-mcp` (`default-units-and-drift-tests`). The index row of `finalize-prune-and-land-files` ends `blocked` on it.
- Operator decisions still owed (R07): none; the production-source definition is a design decision of the outline, recorded in an ADR.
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
- `doc/implementation-watch/workflow-dsl.adoc`
- `doc/plans/finalize-prune-and-land-files.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`, `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `doc/specification/workflow-dsl/09-plan-instance.adoc`, `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/FinalizePipelineValidator.java`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: the roster entry `default:land-files` (`plan-marshall-mcp`) for the package to close; the plan itself does not wait for it.
- Independent of the other plans of `WS-09`. The mutation step's states and findings are `PLAN-CL-44`; this plan only prunes the element.
- Overlaps: `composition-rules.json`, `CompositionRules`, `CompositionRulesTest` and `PlanInstanceComposer` are shared with `PLAN-CL-40` and `PLAN-CL-43` (the land-lane and replan rules); `doc/plans/README.adoc` with every plan that closes a package. The gate decides at emit; the later plan merges `main` first.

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
