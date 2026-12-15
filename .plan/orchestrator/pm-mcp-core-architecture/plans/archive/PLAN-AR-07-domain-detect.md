# PLAN-AR-07: The domain detector domain-detect: match provenance, the tie rule and the widen-only union

epic: pm-mcp-core-architecture
workstream: WS-02-build-map-and-domain-verbs
lane: runbook
package: domain-extensions-and-architecture (task 7)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-07-domain-detect.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-domain.adoc` (exists, extended); ADR directory `pm-core/doc/adr/core-domain/` (next free number at outline time, R11; at `5e1cef34` the next free is 004, which PLAN-AR-01 and PLAN-AR-03 also want, so never assume one).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the domain detector `domain-detect` of task 7 of the package `domain-extensions-and-architecture`: detection over a plan's file paths and narrative against the descriptors' `provides_file_globs` and `always_on` inclusion legs, with the project overrides of `domains.json`, the widen-only union with the plan's recorded domains, all offerable domains returned under `over_provisioned_resolve` when nothing matches, an ambiguous detection resolved to the union of the tied top candidates, the one narrowing after the deliverables are declared, and per-domain match provenance (`source` and `matches: N`, a result resting on `always_on` alone reported `floor_only`). This closes PM-WATCH-PHASE-67: a zero-match floor result never reads as a confident single-domain answer.

## Provenance

- Package task 7 (no old spec carried it; regr-F "owned by no plan"): deliverables 1 to 3. PLAN-V2-80 and PLAN-V2-79 do not touch it.
- PM-WATCH-PHASE-67 and its inbound reference in `01-planning-phases-1-2.adoc` § Widen-Only Domain Re-Merge: deliverable 3.
- Callers are not carried: `init.classify`, `refine.analyze` and the light-lane acceptance call the detector from the planning phases (PLAN-CL-42 `initial-lane-router`, task 6 of that package states the caller side (`doc/plans/initial-lane-router.adoc:20` at `5e1cef34`); the caller side of the tie rule and the once-only narrowing is PLAN-CL-44 deliverable 5, closure grilling pass 4, E-9); the finalize self-review surfacers and retrospective aspects select domains with it over the realized footprint (PLAN-CL-57 and the assembly).

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The `domains.json` override reader (tests first, R10).** A fail-closed reader of the sparse team file `.marshall/config/domains.json` over the schema `config-domains.schema.json` (`enabled`, `always_on`, `file_globs`, `disabled_profiles` per domain id): a malformed file, another `format_version`, an unknown member, or an `enabled` for a domain no catalogue holds is refused with a named reason and never read as "no overrides". `file_globs` replaces the descriptor's detection globs and must parse in the detection dialect (`GlobPattern.detection`); an absent file is "no overrides".
   - Done when: each of the four members is read to its value; a refusal case per rule (malformed, other version, unknown domain, unparsable glob) gives its closed reason; an absent file gives no overrides and a malformed file does not. Each fails at `820d9a5c` (no reader) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The detection with its match provenance (tests first, R10).** `DomainDetector` over the validated `DomainCatalog`: per domain, the legs `always_on` (descriptor default, overridden by `domains.json`), `glob` (the paths matched against the detection globs, descriptor or override) and `narrative` (matches the caller supplies, see the question below), each with `source` and `matches: N`; a domain disabled by `domains.json` is never offered; zero narrative or glob matches returns all offerable domains under the reason `over_provisioned_resolve`; a result that rests only on `always_on` legs with zero matches is reported `floor_only`, never as a confident single-domain answer.
   - Done when: the fixture footprint of PM-WATCH-PHASE-67 (seven of ten `.py` files with one `always_on` domain) returns both the `python` domain with `glob` matches and the floor domain, each with its `source` and `matches`; a footprint with no match returns all offerable domains under `over_provisioned_resolve`; an `always_on`-only result is `floor_only`; a disabled domain is not offered (matched control). Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The tie rule, the widen-only union, the single narrowing, and the documentation (tests first, R10).** An ambiguous detection (several candidates share the top score) asks no question: the domain set is the union of the tied top candidates, over-provisioned like a zero-match result; the detector's result is unioned with the plan's recorded domains and never narrows them (the monotonic widening invariant); the one narrowing after the deliverables are declared is a separate pure function that may remove only over-provisioned domains. Documentation inside this deliverable (R06, R05): the detector section of `core-domain.adoc`, an ADR for the narrative input and the tie rule, the condense of `01-planning-phases-1-2.adoc` § Widen-Only Domain Re-Merge to what the code does not state, the deletion of PM-WATCH-PHASE-67 with its inbound reference (the `_Implementation watch:_` list of that section) where this deliverable's test covers its guard, and the Traceability rows of the requirements the package names.
   - Done when: a tie returns the union of the tied top candidates with the over-provisioning reason and no question; a re-detection never removes a recorded domain; the narrowing removes an over-provisioned domain the deliverables do not need and never a recorded domain they do need; the watch item is deleted only with the test that asserts the per-domain `source` and `matches` and the `floor_only` mark. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: the phase calls of the detector (`init.classify`, `refine.analyze`, the light-lane acceptance) and the lane router (PLAN-CL-42); the finalize sanity-check phase that reads the detection (PLAN-CL-57); domain activation per module and profile resolution (Axis A, built); the setup state `setup.detect-domains` and the derived fact `domain_activation` (the setup state machine, `project-onboarding-unit`).
- Owed outside: to `plan-marshall/plan-marshall-mcp`: the wiring of the detector into the phase units and the compiled descriptors' `provides_file_globs` content.
- Operator decision or specification word owed (R07): the `narrative` leg has no matching rule in the specification (`01-planning-phases-1-2.adoc:413-414` names the source and the zero-match case only). Settled (grilling pass 6, 2026-12-11, over 70 %): the detector takes the narrative matches as an input value (`domain_id`, `matches`) and decides nothing about what matches; the specification's re-merge runs the detector over file paths alone (`01-planning-phases-1-2.adoc:410`), so the narrative leg is the caller's (PLAN-CL-42, PLAN-CL-44 D5), and this plan states that in the specification. No refine question.
- ADR rule (R11): next free number at outline time, renumbered against `origin/main` before finalize; never assume a number.
- No dependency or plugin is added; `pom.xml` is not edited; format version 1 stays (R13); no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the `narrative` leg takes its matches from the caller; the plan builds no matching rule of its own (confirmed over 70 % by the grilling pass 6, 2026-12-11).

## Claim Labels

- OBSERVED: no detector exists: a search of `pm-*/src` for `domain-detect`, `over_provisioned` and `floor_only` finds only the descriptor schema, `DomainDescriptor`, `WhenPredicate`, `GlobPattern`, `DeclarativeDomainAxisA` and `SkillLoadingAxis` (as descriptor vocabulary, not a detector) at `820d9a5c`.
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no detector class: domain-detect and over_provisioned appear only in DeclarativeDomainAxisA, DomainDescriptor, GlobPattern, SkillLoadingAxis, WhenPredicate
- OBSERVED: the inputs exist: `DomainDescriptor.providesFileGlobs()` and `alwaysOn()` (`pm-core/src/main/java/de/planmarshall/core/domain/DomainDescriptor.java:59`), `DomainCatalog.of(Iterable<DomainDescriptor>)` and `domains()` (`DomainCatalog.java`), and the detection dialect `GlobPattern.detection(glob, path)`, package-private (`GlobPattern.java:42`), so the detector sits in `core.domain`.
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: line drift only: DomainDescriptor.java:57 holds alwaysOn and providesFileGlobs; DomainCatalog.of at :52; GlobPattern.detection :42
- OBSERVED: the schema of the override file `pm-core/src/main/resources/de/planmarshall/core/config/config-domains.schema.json` has `enabled`, `always_on`, `file_globs`, `disabled_profiles` per domain id; no Java class reads it (`EffectiveConfigKeys.java:28` records the file stems `domains` and `build-map` as read by no guard).
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: config-domains.schema.json has enabled, always_on, file_globs, disabled_profiles; no main class reads domains.json; EffectiveConfigKeys.java:28
- OBSERVED: the specification text is `doc/specification/phase-workflows/01-planning-phases-1-2.adoc:406-414` and the watch item `doc/implementation-watch/phase-workflows.adoc:31-41`; the package Done When names the item (`doc/plans/domain-extensions-and-architecture.adoc:35`) as "task 8's test", but the package has seven tasks; this plan corrects the reference to task 7 in its bookkeeping edit of the package file.
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: 01-planning-phases-1-2.adoc:406-414 Widen-Only Domain Re-Merge; PM-WATCH-PHASE-67 phase-workflows.adoc:31-41; package file task 8 at :39
- Settled (grilling 2026-12-11, ~70 %): "all offerable domains" means the catalogue's domains that `domains.json` does not disable and, for an additive domain, whose parent is offered, read through `DomainCatalog`'s additive chain (`DomainCatalog.java:126-154`); `DomainCatalog.applies` (`:85`) is per-module applicability and not this predicate. The specification states the reading in the same pull request.
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: DomainCatalog.applies :85 is per-module applicability; additive chain code chain() :118-131 and chainOfAParent :133-157; offerable reading unwritten
- HYPOTHESIS: the one narrowing after the deliverables are declared is a function of the deliverables' own detected domains, called by Phase 3 — verify-first at `01-planning-phases-1-2.adoc:413`.
  - verdict: unverifiable | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: hypothesis: 01-planning-phases-1-2.adoc:413 says over-provisioning is narrowed once in Phase 3 but states no narrowing function

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/DomainOverrides.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainOverridesReader.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDetector.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDetection.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainMatch.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainNarrowing.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainOverridesReaderTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainDetectorTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainNarrowingTest.java` (new)
- `pm-core/doc/developer/core-domain.adoc` [append]
- `pm-core/doc/adr/core-domain/NNN-the-detector-takes-narrative-matches-as-an-input.adoc` (new; number at outline, R11)
- `doc/specification/phase-workflows/01-planning-phases-1-2.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/domain-extensions-and-architecture.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/config/` (the schema stays read through the schema file; no reader joins `core.config`), the compiled descriptor files of the assembly, `doc/plans/README.adoc`, `pom.xml`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. PLAN-CL-44 deliverable 5 (through its port `DomainDetectionPort`; a wait that does not hold its emit, H1) and PLAN-CL-57 (closure epic) call the detector; the closure epic states the waits on its side (closure grilling pass 5, F-13).
- The edge to PLAN-AR-01 is dropped (grilling pass 6, 2026-12-11, over 70 %): the detector's code is file-disjoint from AR-01 and the shared `core-domain.adoc` and ADR directory are handled like PLAN-AR-03's, by merging the base and renumbering (R11). PLAN-AR-01, PLAN-AR-03 and PLAN-AR-02 append to `core-domain.adoc` as well (different sections; the plan that merges later merges the base branch first).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-07-domain-detect.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
