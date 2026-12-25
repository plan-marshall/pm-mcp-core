# PLAN-KIT-13: Deliverable labels, task kit resolution, bound and explain

epic: pm-mcp-core-kit
workstream: WS-04

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Compute, as pure functions, what a task's kit is: the deliverable's labels from the module record and affected files, the task's closed label set, the match against the bound set with layers general first, `skills[]` and `tools[]` with the reason of each item, the task kit bound as a finding, and the data of `kit explain --task`.

## Deliverables

1. Deliverable labels: ecosystems and technologies derived from the module record and the affected files (build on `ModuleKit`, `TechnologyEvidence` and `FileAttributor` of PLAN-KIT-08, derive none of them again), concerns implied by them, plus the concerns and the introduced technology the role `outline` adds from an `enum` with a reason; the model never sets an ecosystem or activity and never removes a derived label; the outline gate check (an introduced technology needs the module's build file or a file of its globs) as a finding.
   - Done when: failing at `2e4b02acc`: each rule has a fixture and a matched control.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. Task resolution: closed label set (the deliverable's labels, the task's profile as activity, `review` for a review state, none for a `verification` task), match against the set the plan bound, order by layer, reference items by section index only, an MCP tool inheriting its server's labels and narrowing them; `skills[]` as `skill://pm/...` URIs and `tools[]` as upstream tool names, deterministic.
   - Done when: failing at `2e4b02acc`: fixtures of the Kits spec's table rows produce the recorded kits; two runs give equal output.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Bound check: skill bytes (a reference item counted by its index) plus the resident tool-schema bytes of `tools[]` against the task kit bound, a finding naming the items and asking for a split, never a truncated delivery; the dry-run function returns each task's kit and their union with digests.
   - Done when: failing at `2e4b02acc`: a kit one byte over and one at the bound.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Explanation record per item: which label matched and, for a technology label, the evidence of the module record (the coordinate or file) — the data of `kit explain --task`.
   - Done when: failing at `2e4b02acc`: a wrongly detected technology is traced to its predicate and match in a fixture.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. Fixture-project check: the four fixture projects of the Kits spec (Maven with Quarkus and JUnit, SvelteKit, AsciiDoc tree, all three) as test fixtures over a synthetic catalogue, yielding the recorded kit per task profile; a label change that changes a kit fails until the recorded kit changes in the same PR.
   - Done when: failing at `2e4b02acc`: the four fixtures with their recorded kits; the real shipped catalogue's test is owed outside.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`core-kit.adoc` and one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: Phase 3 and Phase 4 calling these functions, the `outline` role's submission, the outline gate and the plan view (`plan-marshall-mcp`); `pm-operator kit explain` (`pm-mcp-clients`); the shipped catalogue's fixture build test (`plan-marshall-mcp`).

## Claim Labels

- OBSERVED: resolution, explanation and bound rules — `doc/specification/kits/04-levels-and-selection.adoc:61-76`; deliverable labels — `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc:196-205`; bound `131072` bytes, provisional — `doc/specification/timeouts/03-retention-harness-config.adoc:222`.
  - verdict: corroborated | checked_at: 71bbc472e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: kits/04:61-76, phase-workflows/02:196-205, timeouts/03:222 re-read at the merge
- OBSERVED (re-grounded 2026-12-25 at `93e3ee58e`): no producer of deliverable or task labels, or of `tools[]`, exists — `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeAllocator.java:262` passes `Set.of()`. PLAN-KIT-08 (#1221, `b862ef79d`) produces the module record's ecosystems and technologies with their evidence (`pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java:214`, `ModuleDiscoveryFact.moduleKits`) and the attribution of a file (`core/kit/FileAttributor.java:65`, `ecosystems` at `:91`); no selection reads them. The first wording ("no producer of labels") held until #1221.
  - verdict: contradicted | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: yes | evidence: PLAN-KIT-08 produces ecosystems, technologies and file attribution (ModuleDiscovery.java:214, FileAttributor.java:65); reworded in place, no label or tools[] producer
- HYPOTHESIS: the functions live in `de.planmarshall.core.kit` (pure values); the bytes of a skill come in through a value, not a file read — confirm against `pm-workflow` callers before you build on it.
  - verdict: corroborated | checked_at: 71bbc472e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: BoundSkill and TaskKitResolver.java:42 are pure values in core.kit; bytes come in as a value
- HYPOTHESIS: the synthetic catalogue for deliverable 5 can be built with `KitDeclaration` builders — `KitDeclaration.java:34`.
  - verdict: contradicted | checked_at: 71bbc472e | by: pm-mcp-core-kit/analyze | rescoped: no | evidence: the catalogue is built from KitItem (KitSelectionFixtures.java:96); KitDeclaration has no activity and no server
- OBSERVED (landing of PLAN-KIT-08, 2026-12-25): four edges of the types this plan consumes. (a) `FileAttributor` answers the winning technology of a file only; the rule "a technology with file globs only where an affected file matches" (`doc/specification/kits/04-levels-and-selection.adoc:68`) is not built. (b) `FileAttributor` counts literal characters, so a path claim `doc` ties with `*.md` on `doc/guide.md`, and a file a module's claim takes brings no ecosystem of its own: the caller reads that module's ecosystems (`core/kit/FileAttributor.java:68,91-107`); have a fixture for both. (c) The seed rule of `sveltekit` does not match `@sveltejs/kit`, and a `file_exists` rule never holds on a crawled project (`oci`), two majors in `landings/PLAN-KIT-08.md` reported to the operator: build the fixtures of deliverable 5 from module records with stated evidence, not through the crawl, and do not change the seed here. (d) The crawl reads no dependency of a Maven or Gradle module.
  - verdict: corroborated | checked_at: 71bbc472e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: FileAttributor.java:65-115, KitVocabulary.java:506,516 re-read; fixtures in DeliverableLabellerTest

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/kit/` (new files: deliverable labels, task kit, bound, explanation)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/kit/` and `pm-core/src/test/resources/de/planmarshall/core/kit/` (new fixtures)
- HYPOTHESIS: `pm-core/doc/developer/core-kit.adoc` [append], `pm-core/doc/adr/core-kit/` (ADRs)
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/kits.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-06, PLAN-KIT-08
- Overlaps with: PLAN-KIT-12 (package `core/kit`, disjoint files, may run in parallel)
- Adjacent to: `pm-workflow` consumes the result in PLAN-KIT-16.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-13-kit-task-selection-engine.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.