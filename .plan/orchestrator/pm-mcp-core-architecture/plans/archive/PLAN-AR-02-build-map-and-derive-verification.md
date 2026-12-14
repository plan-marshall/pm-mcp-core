# PLAN-AR-02: The build map, its route precedence, the derive-verification and the resolver enablement binding

epic: pm-mcp-core-architecture
workstream: WS-02-build-map-and-domain-verbs
lane: runbook
package: domain-extensions-and-architecture (tasks 1 and 4)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-02-build-map-and-derive-verification.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-discovery.adoc` (created by PLAN-V2-14, landed #849; extended here) and `pm-core/doc/developer/core-domain.adoc`; ADR directories `pm-core/doc/adr/core-discovery/` (001 to 004 exist at `5e1cef34`; PLAN-AR-08 and PLAN-AR-12 take numbers there as well) and `pm-core/doc/adr/core-domain/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the file-to-build contract the specification calls the build map: the machine-local binding that decides which Axis C resolver is dispatched, the fail-closed reader of `.marshall/config/build-map.json`, the route precedence of the longest matching glob across all domains, and `derive-verification`, which turns a list of changed paths into the canonical command set or an explicit "unverified". An absent or invalid map is an explicit refusal, never an empty verification set. The seeding and reseeding of the map belong to the setup state machine, not here.

## Provenance

- PLAN-V2-35 D4 (the resolver enablement binding): deliverable 1, built first because it is the smallest and PLAN-AR-06 reads it.
- PLAN-V2-35 D1 (the build map reader, fail closed): deliverable 2.
- PLAN-V2-35 D2 (route precedence and classification): deliverable 3.
- PLAN-V2-35 D3 (`derive-verification`, with the widened input of the doc-review fold of 2026-11-25): deliverable 4. Its owning-module step needs the path attribution of PLAN-AR-01.
- PLAN-V2-35 D5 (documentation): folded into deliverables 1 to 4 (R06); the "delete the implemented bullets" instruction becomes the condense of the specification sections each deliverable implements.
- Package tasks 1 and 4 of `domain-extensions-and-architecture`; PM-WATCH-EXT-9 (a Maven `module-tests` and sibling test-jars) and PM-WATCH-EXT-35 (precedence never relies on order) are covered here.
- Leftover of PLAN-AR-12 (landing 2026-12-13, `landings/PLAN-AR-12.md`, L3-1): deliverable 5; it shares the package `core.discovery` and the module-discovery specification with deliverables 2 to 4.
- Leftover of PLAN-AR-13 (landing 2026-12-14, `landings/PLAN-AR-13.md`, L1-1, L1-2, L1-3, L2-1 and L3-1 to L3-3): deliverable 6; it shares `core.discovery`, `core-discovery.adoc`, its ADR directory and the module-discovery specification with deliverables 2 to 5.
- Not carried: the "entry of the machine store that records what was derived" of old D3 (no store exists; the result is a returned value).

## Deliverables

Six deliverables, one commit per concern, in this order (the fifth is a leftover of PLAN-AR-12 and the sixth one of PLAN-AR-13, appended under R22 point 3). Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The resolver enablement binding (tests first, R10).** A reader of the `derivation_resolvers` member of a project's `local-config.json`: an absent section or entry means enabled, only an explicit `false` disables, `project-script` has no entry (its enrolment is its enablement), and a malformed entry fails the closed schema, is reported, and is never read as a setting. The reader takes the member's JSON, not the file (the whole document belongs to the onboarding work). The result feeds PLAN-AR-01's `NOT_DISPATCHED`/`DISABLED` fold.
   - Done when: a disabled resolver, an absent entry, an explicit `true` and a malformed entry each give their specified answer, and a `project-script` entry is refused; each assertion fails at `820d9a5c` (no reader) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The build map reader, fail closed (tests first, R10).** `BuildMap` over `build-map.json` (`routes`: a domain-keyed inventory of `{glob, role, build_class}`; roles `production`, `test`, `config`; build classes `compile`, `module-tests`, `verify`, `none`), read through the schema `config-build-map.schema.json`: an absent file is `build_map_unseeded`; malformed JSON, another `format_version`, or an entry with an unknown role or class is `build_map_invalid`. Each is an explicit refusal and never an empty verification set (the deliberate hardening against `plan-marshall`). The reader lives in `core.discovery`, not `core.config`.
   - Done when: absent, malformed, other-version and unknown-role/class files are each refused with the closed code; a valid map reads to its routes; each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Route precedence and path classification (tests first, R10).** The `fnmatch` dialect, kept separate from the Axis A detection dialect (it reuses `GlobPattern.buildMapRoute`: a path-bearing route matches the whole repository-relative path, a single `*` spans `/`, no `**`, a bare basename matches at any depth); a path matched by several routes across all domains takes the longest glob string, equal lengths break by the glob's alphabetical order, so the result never relies on the order of domains or entries (PM-WATCH-EXT-35); a path matched by no route is unclaimed (the outline gate classifies it `unknown`). Settled (grilling 2026-12-11, over 70 %): the longest-then-alphabetical rule exists once; it is drawn out of `DeclarativeBuildSystemAxisB.claimingRoute` (`:136-149`) into one public rule of `core.domain` that Axis B and `RoutePrecedence` both call, never copied. `BuildMapEntry` reuses `BuildMapRoute` and `BuildClass` rather than restating them.
   - Done when: shuffled orders of domains and entries give one result; an unclaimed path is reported as unclaimed; an equal-length tie takes the alphabetically first glob. Each fails at `820d9a5c` with a failing run id; `PM-WATCH-EXT-35` is deleted where these tests cover its guard, otherwise amended to its remainder.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **`derive-verification` and the documentation of the build map (tests first, R10).** From ANY list of worktree paths (a task's declared paths plus its `target_files`; an empty list is no error, and a list of both gives one result over the union), the canonical command set of `03-module-discovery.adoc:76-80`: production paths resolve `compile` on the owning module; test paths `test-compile` and `module-tests`; config paths `verify` for the affected module; a Maven Failsafe path (`*IT`, `IT*`, `*ITCase`) routes to `verify` through its own route's `build_class` (the map's entries each carry one, `config-build-map.schema.json`), so `derive-verification` holds no Failsafe rule and Axis B none either; the seeded Failsafe route must be path-bearing and longer than the test route it competes with, and its seeding is owed to the onboarding work (settled, grilling 2026-12-11, over 70 %); `none` requires zero build jobs and routes only to the validating verbs of the owning module's domain, and a path whose domain declares no such verb is returned as unverified, never as passed. The owning module is one longest-prefix lookup over the union of the module roots and the path claims of PLAN-AR-01's `PathAttributionMerge`, a module root winning a tie of equal prefixes, built as its own public type `OwningModule` of `core.discovery` that PLAN-AR-08's `which-module` and file neighbours call as well (grilling pass 6, 2026-12-11, over 70 %); the specification (`03-module-discovery.adoc:103`) names both sources but not their combination, and this plan states the rule there (grilling 2026-12-11, operator, Q5). When the build system's discovery job cannot run, `derive-verification` widens to the whole tree for the paths that build system claims (`03-module-discovery.adoc:58`); this arrives as an input flag per build system (settled, grilling 2026-12-11, over 70 %). The result is a returned value. Documentation inside this deliverable (R06, R05): the guide sections of deliverables 1 to 4, an ADR for the fail-closed read and one for the precedence and the returned-value decision, the condense of `03-module-discovery.adoc` § Build Map, and the Traceability rows of PM-EXT-3.
   - Done when: a production, a test, a config, a Failsafe and a `none` path each resolve to the expected set; a path under a module root and a claim prefix takes the longer prefix, a tie the module root; a build system whose discovery job could not run widens its paths to the whole tree; an unverifiable `none` path is reported unverified; a call with `target_files` and one with declared paths give one result over the union; an empty list is not an error; an absent map refuses instead of returning an empty set. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A hostile module path is a diagnostic, not an aborted crawl (tests first, R10; leftover of PLAN-AR-12, L3-1).** `ModuleDiscovery.mavenMembers` takes `declared.getFileName().toString()` at `ModuleDiscovery.java:317`; a `pom.xml` whose modules list names `/` (or `/..`) resolves to the filesystem root, the file name is `null`, and a `NullPointerException` leaves `discover()` because only `DescriptorParseException` is caught, so one hostile descriptor aborts the whole crawl instead of becoming a diagnostic. The entry is refused as a discovery diagnostic and the crawl goes on; the other `getFileName()` sites of the class (`:666`) are checked for the same path first. Re-read the line at the head of `main` first (landing record `landings/PLAN-AR-12.md`, L3-1).
   - Done when: a pom.xml whose modules list names `/`, `/..` or a path that resolves to the filesystem root (`getFileName()` is null at ModuleDiscovery.java:317) no longer throws out of discover(): the entry is reported as a discovery diagnostic, every other module of the same reactor and of the crawl is still discovered, and the same holds for any other member listing of the class that reads a file name of a declared path (the site at :666 is checked first); a matched control with an ordinary module entry still yields its module. Each fails at the head of main with a failing run id (NullPointerException leaving discover()).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. **The discovery job facts say what the code does: the recorded key, the per-project Gradle run, the write window and the empty-by-construction rule, and three template and descriptor-set tests that can fail (tests first, R10; leftover of PLAN-AR-13).** The landing read of PLAN-AR-13 (`landings/PLAN-AR-13.md`, re-read at the line) found: the job is recorded under `<build system>.<template>` (`DiscoveryJobFacts.java:133-136`) while the specification, ADR 006 and the schema description say the template name alone; the compiled Gradle template run once from the root reports the root project only, and the fixture is three per-project runs joined by hand; `write` reads the previous value outside the lock (`:186-187`) while the documents say the two writers never drop each other's entries; `JobOutcome` admits `ran` with no job id and `DiscoveryJobOutput` does not enforce the "empty by construction" sentence of its own Javadoc; and three tests pass under a one-line mutation (a `.toml` or an `.xml` outside the descriptor set, an enrolled entry under another name). Each re-reads its point at the head first.
   - Done when: (a) the specification, ADR 006 (line 23 still says keyed by the template name), core-discovery.adoc and the schema description all state the one recorded key of a job (`maven.modules`, the build system's wire name and the template name) and the matching test reads a module's job_facts by that key; core-discovery.adoc names the artifact id wording where the code keys by groupId:artifactId; (b) the documentation states that the compiled Gradle template, run once from the root, reports the root project only, names who runs it per project (the assembly, R24) and how the per-project runs share one key and one job id, or the plan asks that at its outline as a design decision; a test feeds the parser one single-run output of the root and asserts the subprojects are `reported: false`, not silently empty; (c) the write is described as it is (the previous value is read before the lock, a concurrent writer's entry can be lost and the next run repairs it) in ADR 006 and core-discovery.adoc, and the sentence `never drop each other's entries` is removed or made true; (d) `JobOutcome` refuses outcome `ran` without a job id, and `DiscoveryJobOutput`'s `empty by construction` sentence is either enforced in its constructor (a non-ran output with dependencies is refused) or removed, each with a test that fails first; the Javadoc claim that no allocation produces the reserved id is reworded to the 2^-64 residual; (e) a Gradle descriptor-set test names a `.toml` and an `.xml` that are not in the set, and a template test names an enrolled entry under a name other than `modules`, each of which fails under the one-line mutation the reading named (`every .toml is in the set`, `any .xml is Maven`, `take the first enrolled entry`). Each fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope: seeding, write-once and reseed of `build-map.json` (the setup state machine, `project-onboarding-unit`); the whole `local-config.json` document; the `pm://architecture/*` resources (PLAN-AR-08); the `derive-verification` call sites of the planning phases (`phase-sub-workflows`, PLAN-CL-44).
- Owed outside: the seeding of the Failsafe route of `build-map.json` (the setup state machine, `project-onboarding-unit`); the assembly wires `derive-verification` to the plan phases.
- Operator decisions owed (R07): none. The Failsafe reading, the shared precedence rule, the owning-module rule and the widening flag are settled (grilling 2026-12-11, deliverables 3 and 4).
- ADR rule (R11): next free number at outline time, renumbered against `origin/main` before finalize; never assume a number.
- No dependency or plugin is added; `pom.xml` is not edited; format version 1 stays (R13); no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: no class reads `build-map.json`, or reads or writes the `derivation_resolvers` member; `EffectiveConfigKeys` only registers the keys (`pm-core/src/main/java/de/planmarshall/core/config/EffectiveConfigKeys.java:178-180`). The schemas exist: `pm-core/src/main/resources/de/planmarshall/core/config/config-build-map.schema.json` (required `format_version`, `routes`) and `local-config.schema.json:170-180` (`derivation_resolvers`, `project-script` excluded).
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no class reads build-map.json or derivation_resolvers; EffectiveConfigKeys.java:178-180 only registers keys; both schemas exist
- OBSERVED: Axis B exists per build system: `BuildRoutingAxis` (`core/domain/BuildRoutingAxis.java:25`) with `classifyPaths` (one route per claimed path, longest glob within the build system), `BuildMapRoute(glob, role)`, `BuildClass`, `BuildMapRole`, `ClassifiedPathRoute`, `CanonicalBuildVerb` (eight verbs) and `GlobPattern.buildMapRoute`; the override of a build class is keyed by the exact path (`DeclarativeBuildSystemAxisB.java:87-95`). What does not exist is the cross-domain, file-backed map and `derive-verification`.
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: BuildRoutingAxis.java:25 classifyPaths; BuildMapRoute.java:26; GlobPattern.buildMapRoute:52; exact-path override lookup DeclarativeBuildSystemAxisB:90-93; no file-backed map
- OBSERVED: `core.discovery` holds the module discovery of PLAN-V2-14 (#849); `pm-core/doc/developer/core-discovery.adoc` and the ADRs `core-discovery/001` to `004` exist at `5e1cef34`. `GlobPattern` is package-private (`GlobPattern.java:33`), reachable from `core.discovery` through the public `BuildMapRoute.claims` (`BuildMapRoute.java:41`).
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: core.discovery holds ModuleDiscovery; core-discovery.adoc and ADRs 001-005 exist; GlobPattern.java:33 package-private; BuildMapRoute.claims at :41
- OBSERVED: the specification text for the map and the rules is `03-module-discovery.adoc:64-80` and for the binding `01-four-axis-architecture.adoc:86`.
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: line drift only: build map text now 03-module-discovery.adoc:66-82 and the enablement binding 01-four-axis-architecture.adoc:58; content as claimed
- OBSERVED (re-grounding 2026-12-11): the Axis B override is keyed by the exact path (`DeclarativeBuildSystemAxisB.java:90`), so Axis B cannot express a Failsafe pattern; every build-map entry carries its own `build_class`, which can (deliverable 4).
  - verdict: corroborated | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: DeclarativeBuildSystemAxisB.java:90-93 reads buildClassOverrides.get(path), exact-path key, no pattern override
- Settled (grilling 2026-12-11, operator, Q5): one longest-prefix lookup over module roots and claims, a module root winning a tie (deliverable 4).
  - verdict: unverifiable | checked_at: 1a46e55e92af36d32b9ab8e86ddf34dee33805ac | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: decision, no source fact; OwningModule does not exist yet

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/architecture/ResolverEnablement.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/BuildMap.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/BuildMapReader.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/BuildMapEntry.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/BuildMapRefusal.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/RoutePrecedence.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/DeriveVerification.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/OwningModule.java` (new; the name is fixed at the outline)
- `pm-core/src/main/java/de/planmarshall/core/discovery/VerificationPlan.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/domain/DeclarativeBuildSystemAxisB.java` (only the precedence rule drawn out; its classification does not change)
- `pm-core/src/main/java/de/planmarshall/core/domain/RoutePrecedenceRule.java` (new; the name is fixed at the outline)
- `pm-core/src/test/java/de/planmarshall/core/architecture/ResolverEnablementTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/BuildMapReaderTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/RoutePrecedenceTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/DeriveVerificationTest.java` (new)
- `pm-core/doc/developer/core-discovery.adoc` [append]
- `pm-core/doc/developer/core-domain.adoc` [append]
- `pm-core/doc/adr/core-discovery/NNN-the-build-map-is-read-fail-closed.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-discovery/NNN-route-precedence-and-the-derived-verification-value.adoc` (new; number at outline, R11)
- `doc/specification/domain-extensions/03-module-discovery.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/domain-extensions-and-architecture.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/config/` (read only; the binding reader lives in `core.architecture`), `doc/plans/README.adoc`, `pom.xml`.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleDiscoveryTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryJobFacts.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveryJobOutput.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryJobFactsTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryJobKeyTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryTemplatesTest.java`
- OBSERVED: `pm-core/doc/adr/core-discovery/006-the-discovery-job-output-is-parsed-once-and-recorded-with-its-outcome.adoc`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/fact-module-discovery.schema.json`

## Dependencies and Sequencing

- Depends on: PLAN-AR-01
- Dependency note: only deliverable 4 needs PLAN-AR-01 (for the owning module); deliverables 1 to 3 do not and may be built first.
- Waits outside this epic: none. PLAN-V2-14 has landed (#849); PLAN-AR-08 and PLAN-AR-12 add to the same package, guide and ADR directory, so the plan that merges later merges the base branch first and renumbers (R11).
- Sibling plans: PLAN-AR-08 reads the build map and `DeriveVerification` (its `which-module` and `impact` queries); PLAN-AR-09 and PLAN-AR-10 read the build map to classify build-neutral paths and map a footprint to modules. PLAN-AR-06 reads the binding of deliverable 1.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-02-build-map-and-derive-verification.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
