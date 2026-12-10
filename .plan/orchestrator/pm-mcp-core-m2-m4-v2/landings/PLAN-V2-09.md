# Landing Analysis: PLAN-V2-09 — the domain descriptor and Axes A and B (shipped: five of five met; no blocker, no major, minors only)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-08
pr: #830 (merge commit `d55ce439`, squash through the merge queue, 2026-12-10)

> Landing record, written by the `analyze` verb on 2026-12-10 (thirty-ninth pass) from the lane's landing message
> `rb-v2-09-domain-axes-and-descriptors-001` (`merge_state=merged`, `deliverables_done=5` of `5`; a lead, not a fact;
> `total_tokens` and `plugin_version` unknown, so `landing-check` reports `complete: false` with those two keys missing;
> `self-review: clear`, sonar 0 new issues and quality gate ok, 0 unresolved threads), the merged change `d55ce439` and
> one read-only three-layer leaf (`general-purpose`, read-only brief; it ran no build). PR #830 was read as merged through
> the `ci` abstraction (`merge_commit_sha d55ce4396dfc…`), and `review-gate` re-read at the analysis time answers 0
> unresolved threads, 0 body findings, `merge_allowed: true`, equal to the lane's numbers. The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`, build server `down` (every build in process). The staging of this spec was
> the operator's word of 2026-12-09 (an exception to the staging window of 2026-11-09).

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1 | shipped-as-specified | `fact-module-discovery.schema.json:14-22` carries the required unique-items `build_systems` array and no `build_system`; ADR `core-domain/001`; `DiscoveredModuleFactsTest:112-132`; the golden `DerivedFactsCodecTest` follows the schema; PM-WATCH-EXT-36 deleted |
| 2 | shipped-as-specified | `DomainDescriptorValidator`, `DomainDescriptors`, `DescriptorReader`; every refusal of the Done-when is asserted (`DomainDescriptorValidatorTest` unknown key `:180-186`, unknown build system `:189-194`, unparsable `:239-247`, `domain_id` mismatch `:250-254`, listed and minimal `:257-263`, unknown parent `:479-488`, cycle `:491-508`); the parity test reads the schema file |
| 3 | shipped-as-specified | `SkillLoadingAxis`, `DeclarativeDomainAxisA`, `DomainCatalog`; six predicates, AND/OR, empty `when`, exact packaging comparison, promotion, `core` merge, additive `java-cui` over `java` |
| 4 | shipped-as-specified | `BuildRoutingAxis`, `DeclarativeBuildSystemAxisB`, `GlobPattern`; defaults, override, `none`, longest glob with its length as specificity (`DeclarativeBuildSystemAxisBTest:61-151`) |
| 5 | shipped-modified | the guide, ADRs `core-domain/001-003`, the condensed `01-four-axis-architecture.adoc`, EXT-2 and EXT-36 deleted (EXT-23 kept), Traceability; the requirement text in the documentation repository is not in this diff (L1-4) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing, a fresh context (reading merged code is the depth the dispatch rule exists for).
- **Verdict:** layer 1 findings (minor notes, no spec defect); layer 2 findings (minors); layer 3 findings (minors only, no blocker, no major). The orchestrator re-read the points the Verdict rests on: the Done-when sentences against the test names and the surface list (the 50-file diff has three out-of-surface files, all explained). The leaf's line-level points stand as its own, an unverified lead where not re-read.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | the spec asks a parity test of the schema block in `01-four-axis-architecture.adoc` and, in D5, the deletion of that block; the lane reads the schema FILE the specification now includes | checked | confirms | `01-four-axis-architecture.adoc:183` include |
| L1-2 | Done-when "unknown axis" has no distinct meaning in the closed schema; the lane tests an unknown build-system value | checked | confirms | `DomainDescriptorValidatorTest:189-194` |
| L1-3 | "Axis A selects the same modules as the declared `applies_to_module` rules" has no oracle in this repository (the shipped descriptors live in `plan-marshall-mcp`); the test compares code with fixture rules | checked | confirms | Done-when |
| L1-4 | "the follow-up in `plan-marshall-mcp` is named" is met by one clause of the Traceability PM-EXT-1 row only, and the requirement update in the documentation repository is not in the diff | checked | confirms | `doc/Traceability.adoc` |

**Layer 1 verdict:** findings — four minor notes; the premises of the spec held at `main` (the claims were re-grounded at `f488749c` before staging)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `fact-module-discovery.schema.json`, `DiscoveredModuleFacts` | `DiscoveredModuleFactsTest`, `DerivedFactsCodecTest` | none | checked |
| 2 | `DomainDescriptorValidator`, `DomainDescriptors`, `DescriptorReader` | `DomainDescriptorValidatorTest`, `DomainDescriptorSchemaParityTest` | none | checked |
| 3 | `SkillLoadingAxis`, `DeclarativeDomainAxisA`, `DomainCatalog` | `SkillLoadingAxisTest` | "a fixture tree per predicate" is in-memory facts, no file tree (L2-1) | checked |
| 4 | `BuildRoutingAxis`, `DeclarativeBuildSystemAxisB` | `DeclarativeBuildSystemAxisBTest` | none | checked |
| 5 | docs, ADRs, watch | n/a | `02-merge-algorithms.adoc`, `03-module-discovery.adoc`, `DerivedFactsCodecTest` outside the declared surface, explained (dangling xrefs, the golden record) | checked |

- L2-1 (minor): "a fixture tree per predicate" (spec D3, the guide) is overclaimed; the tests use `DiscoveredModuleFacts` built in memory (`SkillLoadingAxisTest:41-95`).
- L2-2 (minor): guards without a test that can fail: the duplicate-member rule (`DescriptorReader:105-108`), a non-object or null root, content after the document, a self-referencing `additive_to`, two children sharing one parent, `core` in `activate_profiles`.
- L2-3 (minor): the union of the chain's rule ids, profiles and promotions (`DomainCatalog:85-95`, `ApplicabilityMatch.and`) is asserted by no test, nor is a parent's optional promoted from the child's rule (the lane's own residue 3).
- The lane's residue 1 (the build-system vocabulary stated twice) is guarded three ways: `DiscoveredModuleFactsTest:122-130` and `DomainDescriptorSchemaParityTest:127-134` fail until the list and both enums agree, so it cannot drift silently (the leaf refutes the worry).

**Layer 2 verdict:** findings — minors

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `DeclarativeDomainAxisA.java:121-130`, `DomainCatalog:105-116` | a module matched by a rule that activates only `IMPLEMENTATION`, then `resolveProfile(SECURITY, match)` | returns core plus the profile's lists; the callers must check `activates()`; `SkillLoadingAxisTest:301-317` asserts it for the unactivated profile, so whether "activates exactly the listed profiles" gates resolution is not settled by reading | minor (not shown by reading) |
| L3-2 | `DomainDescriptors.java:65,77,82` | a map key `x/java.json` with a bad `additive_to` | the refusal names `java.json` (rebuilt from the id), not the file passed in | minor |
| L3-3 | `DeclarativeBuildSystemAxisB.java:124` | `classifyPaths(List.of(" "))` with a route glob `*` | `IllegalArgumentException` from `ClassifiedPathRoute:38`; one blank changed path aborts the whole classification | minor |
| L3-4 | `DomainDescriptorValidator.java:488-494`, `:639` | a 60K-character `build_system` value or unknown member name | the refusal message echoes it unbounded, control characters included | minor |
| L3-5 | `ArgumentTemplate.java:24-26` | any reader | the Javadoc has an orphan fragment with markdown backticks | minor |
| L3-6 | `DomainDescriptorValidator` (the `promote_optional_skills_to_default` check) | an entry naming no optional anywhere | accepted silently (a fail-open typo) | minor |
| L3-7 | `DomainDescriptorSchemaParityTest.java:268-274` | the test run against a packaged jar | `getProtocol()=="file"` fails; the test is environment-bound | minor |

Checked, no defect: the cycle check terminates (a visited set per walk, the self loop caught at `:70`/`:80`, a diamond is two independent walks, nothing returned when any link fails), the JSON reader (size cap 64K, depth 16, duplicate members, unbounded decimal scale, parser closed), the glob (single-star, one backtrack point, `**` refused for routes), the predicate semantics (a module without packaging satisfies only the negative form, `none` only for an empty set, promotion only for the named optionals, `core` first-kept and never activatable), immutability (no hand-written `equals`/`hashCode`).

**Layer 3 not shown by reading:** Sonar, coverage, `verify`, and the assertion-message scanner (the lane reports them green).

**Layer 3 verdict:** findings — seven minors, no blocker, no major

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `Optional` returns, `@Nullable` only for parameters and components | deviates (minor) | private helpers return `@Nullable` (`DomainDescriptorValidator:289,379,392,482`, `AxisB:136`); the record accessors `additiveTo()`, `triageSkill()`, `archGate()`, `packaging()` are public `@Nullable` getters |
| CLAUDE.md Code Standards | no generic `Exception`/`RuntimeException` catch or throw | conforms | specific types only; `DomainDescriptorRefusal` is a dedicated subclass |
| CLAUDE.md Code Standards | `@NullMarked` package-info, `@Builder` on records of four or more components, `@UtilityClass` | conforms | `package-info.java:28-29`; the eight such records carry `@Builder` |
| CLAUDE.md Code Standards | test data from `cui-test-generator`, literals only where they are the contract | deviates (minor) | none of the five test classes uses `Generators`; module ids, paths and coordinates are free literals |
| CLAUDE.md Code Standards | assertion messages 20-60 characters; no Mockito, no AAA comments | conforms | a regex scan finds none outside (the module's scanner enforces it) |
| CLAUDE.md Code Standards | every public type documented | deviates (minor) | L3-5 |
| CLAUDE.md Dependencies | no new dependency | conforms | no `pom.xml` in the diff |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1: the unseeded generators of the five test classes (a test-data rule the conformance family closes) | minor | `pm-core/src/test/java/de/planmarshall/core/domain/` |
| M-2: L2-2 and L2-3, the untested guards and the chain union | minor | `DescriptorReader:105-108`, `DomainCatalog:85-95` |
| M-3: L3-1 to L3-7 | minor | see Layer 3 |
| M-4: the additive-chain validation exists twice (`DomainDescriptors` and `DomainCatalog`); the two checks cannot disagree on input from `validateAll` | info | `DomainCatalog:52-63,133-157` |

## Metrics and Anomalies

- Tokens: unknown (the harness measured none; `landing-check` reports `total_tokens` and `plugin_version` missing, the defect already tracked in `epic.md`).
- Duration: the lane ran from the staging at 2026-12-09 to the merge on 2026-12-10, with a 90-minute CodeRabbit quota wait twice.
- Anomalies: Sonar was red on the first head (30 issues, every one fixed in code, none dismissed); one `quarkus-alignment` run failed on an HTTP 429 from Maven Central and passed on rerun; Sourcery refused on the diff size. Two shell slips are in the lane's rule check.

## Routing and Merge Behavior

- Review: CodeRabbit reviewed `84e225a3` (10 inline, all handled) and `ae90badf` (13 inline, all handled), its last marker covers `ae90badf`, the later head `5d134790` is covered by the `review_complete_after_handling` rule. `review-gate` re-read at the analysis time: 0 unresolved threads, 0 body findings, equal to the landing's numbers. `review_body_findings_handled` is 0 of 0, nothing to re-verify.
- CI/merge: merged through the queue as `d55ce439`; build, integration tests and `quarkus-alignment` green on the last code head.
- Sonar: the landing says 0 new issues and gate ok; not re-read against the merge head by this analysis (the Sonar read of merged heads stays an open point of the epic).

## Reconciliation Actions

- Queue row `PLAN-V2-09`: transitioned `running` to `shipped`, `pr` `#830`, `landing` `landings/PLAN-V2-09.md`, `plan_marshall_plan_id` `rb-v2-09-domain-axes-and-descriptors`.
- `epic.md`: PLAN-V2-30 and PLAN-V2-79 (Axis C and D) now have their foundation; the `epic.md` Decisions bullet of 2026-12-09 stays (the staging was an exception to the window).
- The inbox message `rb-v2-09-domain-axes-and-descriptors-001` consumed and archived, then the pair archived by `archive-plan`.

## Follow-Ups

- No fix plan: no blocker and no major. The minors stay in this record; the shipped-descriptor test owed to `plan-marshall-mcp` after the `SNAPSHOT` deploy stays an owed item of that repository.
- Surface drift: none unpredicted for the plans that ran beside this one (09 shared `pm-core/src/test/java/` only as a directory prefix with 285; no collision was reported).
