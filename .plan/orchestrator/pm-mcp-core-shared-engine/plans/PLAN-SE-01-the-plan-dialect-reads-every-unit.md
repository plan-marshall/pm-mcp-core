# PLAN-SE-01: The dependency and the plan dialect that reads and prints every unit

epic: pm-mcp-core-shared-engine
workstream: WS-01-the-dialect
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `915b681` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `915b681` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: a new guide `workflow-dialect.adoc` in `pm-workflow/doc/developer/`; ADRs in `pm-workflow/doc/adr/workflow-dialect/` and one repository ADR for the dependency. R12: no log message expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

`pm-workflow` gets the dependency on `de.cuioss:workflow-core` and a new package `dialect` that holds pm's words, clauses, step kinds and guard atoms as a dialect of the core. With it every unit pm has is read and printed by the core with the same result as today. Nothing that runs in the product uses it yet: the old parser stays in force, so a dead end costs one package and one dependency. The plan shows the reading half of point P1 of cui-workflow.

## Deliverables

One pull request unless a deliverable or the file limit says otherwise, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The publication of the core is written down before pm builds on it.** In `plan-marshall-documentation` the Artifact Flow section of the module structure says that the generic half of the engine is the open-source module `workflow-core` of `cuioss/cui-workflow` under Apache-2.0 on Maven Central, which `pm-workflow` alone consumes, and that pm's own artifacts stay in the organisation's registry (cui-workflow ADR-0003, WFP-13). The rows that say that `pm-workflow` stands on `pm-core` only are corrected with it (`module-structure/01-repositories-and-modules.adoc` and its parts; find them by text, the line numbers of `pm-design.adoc` are old). Its pull request merges before that of this repository. The snapshots of the core are published already, so this is late and says so nowhere.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
2. **The dependency and its guards (tests first).** `de.cuioss:workflow-core` at compile scope and its test JAR (the conformance kit) at test scope in `pm-workflow/pom.xml`, the version as one property of the root POM, `0.1.0-SNAPSHOT`, resolved by the profile `cuioss-snapshots` that `git-core` uses already. The enforcer refuses the core in every module but `pm-workflow`, proved by a fixture below `src/guard-controls` for a foundation, a runtime and a provider module and by `BuildGuardsIT`; the ban of Quarkus, CDI, MCP, JGit and `cui-http` for `pm-workflow` stays. `CLAUDE.md` names the dependency with the date of the operator's word and the new rule. One repository ADR: why a shared core, why a snapshot for now, how it is taken back.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The words, the clauses and the options of pm (tests first, R15).** The scopes with their two traits, the six unit types, the link relations, the frontmatter keys, the reserved words, the slot-bound input types, `schema[…]`, `id:<entity>`, the outcome class `stepped_out`; the clauses `declare`, `decide`, `instance`, `result`, `derived_from`, `skill`, `facts`, `fills`, `completes … as`, `depends_on_config`, with the checks that `UnitFrontmatterReader`, `InstanceHeaderReader` and `UnitLimits` make today; call depth 5, chain limit 1,000, the size bounds, `step_out` on. (a) Verify first: list every grammar production of `01-grammar.adoc` and of `WorkflowParser` at the head of `main` and give each its place in the dialect; a production without a place is reported to `cui-workflow` before code is written around it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The step kinds, the guard atoms and the declared actions, as far as reading needs them.** `job`, `job llm` with `consult`, `composite_job` and `question` with their tokens, clauses, outcomes and awaited events; `in_worktree`, `has_open_findings`, `all_tasks_completed` with a keyword alias, the predicates, and `result.<f>` as an atom with a dotted argument on the guarded pair of routes; every registered `Primitive` as an action that declares its parameters and outcomes, read once from `PrimitiveRegistry`, which stays in `pm-core` with its reflection. What they do when they run is PLAN-SE-03's: until then running one is a fault.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **Every unit is read and printed the same (the measure of WFP-1 for reading).** A projection turns a unit of the core into today's `WorkflowDefinition`. For each of the 170 units (at `0a4367daf`) of the test resources that do not stand below `dsl/malformed` the projection of the core's reading equals the reading of `WorkflowParser`, locations included, and the core prints the text `WorkflowPrinter` prints. Each of the 35 malformed units is refused by both, and a table in the test names the core's rule beside pm's `RefusalRule`, with the place. The generic verifier runs over the 18 default units **and over the versions `PlanInstanceComposer` composes of them, one for each lane and variant the tests know**: its findings are listed in the landing. Two are expected: a cycle that pm admits, and an outcome without a route where the composition pruned its target (see PLAN-SE-03). A test derives the list of units from the directories, so a new unit joins by itself.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

**Done when:** (1) the documentation pull request is merged first and names the publication, the consumer and the unchanged registry; (2) each new guard fixture fails the build with its message, and `pm-workflow` with the core passes; the old guard fixtures hold at `8e6ef3ce8`; (3) and (4) each production of the grammar has a row in the guide with its part of the dialect; `Dialect.builder().build()` gives a dialect and no finding; (5) the comparison is green for every unit, and it fails when one clause is taken out of the dialect; no main class outside the package `dialect` names a type of the core.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** the projection to `WorkflowDefinition` is a bridge until PLAN-SE-06 and no second model for good; it lets each later slice switch alone and makes "the same" an equality instead of a judgement (~85 %). A finding of the core keeps pm's rule id towards the outside, through the table (~80 %). The version is the snapshot until cui-workflow releases 0.1.0, which itself waits for this move.
- **Operator decisions owed (R07):** none. **Approved (operator, 2026-12-28): `de.cuioss:workflow-core` as a new dependency of `pm-workflow` at compile scope, with its test JAR at test scope.** The approval covers these two artifacts in `pm-workflow` and nothing else; the run does not ask for it again.
- Out of scope: any caller in the product; the run of a step or an action; the deletion of old code; the file suffix.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The 100-file limit of `land-spec` (Setup 1):** where the estimate passes it, the run plans the split before the first commit, along the deliverables, and each part is green on its own.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: The snapshot repository of Central is switched on for `de.cuioss` alone, and `git-core` is resolved through it.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: .mvn/settings.xml profile cuioss-snapshots; .mvn/rrf/groupId-sonatype-snapshots.txt; pom.xml version.git-document-repository
- OBSERVED: No main class outside `ast`, `dsl`, `verify`, `engine`, `unit` and `plan` calls the parser or the printer.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: git grep workflow.dsl: 13 files, all in unit, plan and engine
- OBSERVED: The core has words, clauses at eight places, step kinds, atoms with an alias and a dotted argument, and a guarded pair of routes.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: cui-workflow@915b681 workflow-core/doc/design.adoc § The dialect; types.adoc § The dialect
- HYPOTHESIS: every production of pm's grammar has a place in the dialect; confirm by the table of deliverable 3 before code.
- OBSERVED: The assembly `plan-marshall-mcp` does not depend on `pm-workflow` yet, so the new dependency reaches no build but this one; its settings have the same snapshot profile for the day it does.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: plan-marshall-mcp@6503cd8 pom.xml, pm-mcp-server/pom.xml; .mvn/settings.xml

## Expected Surface

- OBSERVED: `pom.xml`
- OBSERVED: `pm-workflow/pom.xml`
- OBSERVED: `CLAUDE.md`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/BuildGuardsIT.java`
- OBSERVED: `pm-workflow/README.adoc`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/dialect/`
- HYPOTHESIS: `src/guard-controls/foundation-shared-engine/`
- HYPOTHESIS: `src/guard-controls/runtime-shared-engine/`
- HYPOTHESIS: `src/guard-controls/provider-shared-engine/`
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-dialect.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-dialect/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none any more. PLAN-CL-108 (#1303) and PLAN-CL-110 (#1316, #1318) landed on 2026-12-28; since then an entry of `depends_on_config` is `key=value` (`ConfigCondition`), a key without a value or named twice is refused by the parser, and a value may be joined by dots.
- Overlaps: only new packages and the POMs; no class of a running plan.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-01-the-plan-dialect-reads-every-unit.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
