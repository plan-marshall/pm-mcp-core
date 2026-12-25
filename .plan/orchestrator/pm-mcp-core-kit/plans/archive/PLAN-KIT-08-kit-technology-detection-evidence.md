# PLAN-KIT-08: Technology detection, evidence and file attribution

epic: pm-mcp-core-kit
workstream: WS-04

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

The module record carries no ecosystems or technologies, so KIT-05's default whitelist was cut. This plan runs the technologies' detection rules with the module discovery, records per detected technology the first predicate that held and what it matched, attributes each changed file to one technology, and exposes the typed "detected kit facts" of a project.

## Deliverables

1. Pure `TechnologyDetector`: per module, per technology of the vocabulary, the evidence (predicate kind: build system, packaging, dependency coordinate, module path glob or file existence; and what it matched) of the first predicate that held in the rule's order; no confidence derived.
   - Done when: failing at `2e4b02acc`: a fixture per predicate kind yields its evidence, a rule whose predicates all fail yields none, and a technology without a rule is refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. The module record carries `ecosystems` and `technologies` with their evidence (`ModuleDiscoveryFact`, the snapshot schema in place under R13), and `DiscoveredModuleFacts` or a sibling carrier exposes them typed.
   - Done when: failing at `2e4b02acc`: a written snapshot round-trips the fields; an older snapshot without them reads as none; the drift report's existing classifications are unchanged (holds at `2e4b02acc` for the existing `DriftReportTest` cases, OBSERVED only after the verify-first below).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. File attribution: a changed file is attributed to at most one technology by globs, the more specific claim wins (a `SKILL.md` under `skills/` is `marshall-plugin`, not `markdown`), and the file's technology brings its ecosystem (`README.md` beside `pom.xml` makes `java` and `docs`).
   - Done when: failing at `2e4b02acc`: the spec's three examples and a two-claim tie are fixtures.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. `DetectedKit` of a project: the union of the modules' ecosystems and technologies bounded by the machine's ecosystems, with a module of another ecosystem named separately (never dropped silently).
   - Done when: failing at `2e4b02acc`: `general` always present, a module of an unlisted ecosystem is listed as unlisted, an empty project gives the empty value.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (developer guide of `core.discovery`/`core.kit` and one ADR per design decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Waits outside this epic: any running `PLAN-AR-*` plan of the architecture epic on `core/discovery` (read-only guess; confirm with the gate). Align the record shape with it first.
- Owed outside: the detection rules of operator technologies are data of the machine store (PLAN-KIT-09); nothing here writes it.

## Claim Labels

- OBSERVED: `DiscoveredModuleFacts` carries module id, path, packaging, dependencies, buildSystems, test flag, files, coordinates, parent, componentRefs, descriptorHash, no ecosystems or technologies — `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveredModuleFacts.java:53-56`.
  - verdict: corroborated | checked_at: b862ef79d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: core/domain/DiscoveredModuleFacts.java:53-56 at b862ef79d^
- OBSERVED (re-grounded 2026-12-24 at `6cb93821a`): the technology vocabulary exists — `pm-core/src/main/java/de/planmarshall/core/kit/KitTechnology.java` and `KitVocabulary.java` (PLAN-KIT-06, #1151), `pm-runtime/src/main/java/de/planmarshall/runtime/kit/OperatorTechnology.java` (PLAN-KIT-09, #1163); no detector, no `DetectedKit` and no file attribution exist. Build on `KitTechnology` and its detection rule; the first wording of this claim ("no main code outside `domain/` mentions a technology") held at `2e4b02acc` only.
  - verdict: corroborated | checked_at: b862ef79d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: reworded text holds at b862ef79d^: KitTechnology, KitVocabulary, OperatorTechnology exist, no detector, DetectedKit or attribution
- OBSERVED: `ModuleDiscoveryFact.moduleValue` writes the module record — `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscoveryFact.java:140-187`.
  - verdict: corroborated | checked_at: b862ef79d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: core/discovery/ModuleDiscoveryFact.java:140-187 at b862ef79d^
- OBSERVED: spec fixes the evidence record and "first predicate that held" — `doc/specification/kits/03-labels-and-match.adoc:61`.
  - verdict: corroborated | checked_at: b862ef79d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: doc/specification/kits/03-labels-and-match.adoc:61
- HYPOTHESIS: the snapshot schema is a resource of `pm-core` whose file name is found before the change (`ModuleDiscoverySnapshot.java`); the sibling-carrier versus extended-record choice is an ADR of this plan.
  - verdict: corroborated | checked_at: b862ef79d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: fact-module-discovery.schema.json named at ModuleDiscoveryFact.java:60; ADR core-discovery/013
- HYPOTHESIS: the glob claim machinery of Axis D (`PathClaimSet`, `PathOwnershipClaim`) can attribute a file to one technology — confirm in `core/domain/PathClaimSet.java` (verify before you build on it).
  - verdict: contradicted | checked_at: b862ef79d | by: pm-mcp-core-kit/analyze | rescoped: no | evidence: PathClaim names a module and never a technology; it takes part as a rival claim (FileAttributor.java:102-107)
- Verify-first clause: before scoping, read the open `PLAN-AR-*` surfaces for `core/discovery` and record the alignment; a refutation re-scopes deliverable 2.
  - verdict: unverifiable | checked_at: b862ef79d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: #1219 touched no core/discovery file; PLAN-AR-31 (#1230) merged after #1221, whether it ran in parallel is not shown

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscoveryFact.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscoverySnapshot.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveredModuleFacts.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/domain/TechnologyDetector.java`, `pm-core/src/main/java/de/planmarshall/core/kit/DetectedKit.java` (new)
- HYPOTHESIS: the snapshot schema resource and `pm-core/src/test/java/de/planmarshall/core/discovery/`, `pm-core/src/test/java/de/planmarshall/core/domain/`
- HYPOTHESIS: `pm-core/doc/developer/core-discovery.adoc`, `pm-core/doc/adr/core-discovery/` (ADR)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java` (the facts are built there, where the rules must run)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/kit/` (the `DetectedKit` tests of deliverable 4)
- HYPOTHESIS: `pm-core/doc/developer/core-kit.adoc`, `pm-core/doc/adr/core-kit/` (R11 for `core.kit`)
- OBSERVED: `doc/Traceability.adoc`, `doc/implementation-watch/kits.adoc`, `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-06
- Overlaps with: the architecture epic's plans on `core/discovery` (guess)
- Adjacent to: `pm-core/src/main/java/de/planmarshall/core/domain/DomainDetector.java` (domain detection stays as is)

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-08-kit-technology-detection-evidence.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.