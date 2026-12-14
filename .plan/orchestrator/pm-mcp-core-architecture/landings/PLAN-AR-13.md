# Landing Analysis: PLAN-AR-13 — The discovery jobs of Maven and Gradle: templates, cache key, parse and write into `module_discovery`

epic: pm-mcp-core-architecture
workstream: WS-01
pr: #896 (merge commit 7e80ec14f20e91a25c98bcb99bdcdee4b3f86c10, on `main`)

> Landing record for one shipped plan. Written by `analyze` from the inbox message `rb-ar-13-discovery-jobs-of-maven-and-gradle-001.md`, corroborated against git, the PR and the merged code. Profile: `default`. The three-layer reading was done by one read-only leaf (`execution-context-level-3`, resolved for `orchestrator.analyze`, one leaf for this landing); the orchestrator re-read the points marked "re-read" at their lines. Token numbers are not checked (operator, 2026-12-13).

## Deliverable Fidelity vs Spec

Corroborated first: PR #896 is `merged` with merge commit `7e80ec14` (`ci pr queue-state`); `runbook_lane review-gate --pr-number 896` reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `merge_allowed true`; the last checks wait reads `final_status success`. `landing-check` reports `complete: false` for `total_tokens` and `plugin_version` only (both `unknown`); not a defect under the operator's word of 2026-12-13. Lane facts re-read: 3 of 3 deliverables, steps all `done`, `cleanup_owed=false`, Sonar 0 new issues, CodeRabbit required and handled (12 + 5 inline findings).

Surface delta: 22 declared, 23 realized (`git show --stat 7e80ec14`: +3934 / -71). The one undeclared file is `pm-core/src/test/resources/generated-builder-refusal-exceptions.txt` (two lines: `DiscoveryJobFacts$JobOutcome=null`, `DiscoveryJobKey=validated`), the closed registry of `GeneratedBuilderContractTest` for a record of four or more components that refuses generated placeholders; the two new records require it, so it is justified, but neither the spec nor the PR body names it. No `pom.xml`, schema, `ProjectEnrolment`, `EnrolmentCodec` or `DerivedFactStore` change (read from the stat).

| Deliverable | Verdict | Evidence |
|---|---|---|
| D1 templates, resolution, cache key | met, with two soft tests | `DiscoveryTemplates` answers the compiled default or the enrolled vector and never an empty one; `DiscoveryJobKey.decision` gives `run` for each of the four inputs alone and `reuse` for an unchanged key (test `DiscoveryJobKeyTest:139-160`). Two tests pass under a one-line mutation: the Gradle "file outside the set" case names only a `README.md` (`DiscoveryJobKeyTest:284-295`), and the enrolled-entry case names only the template `modules` (`DiscoveryTemplatesTest:97-109`). |
| D2 parse into `DiscoveryJobOutput` | met for Maven; the Gradle fixture is a hand-joined recording | The Maven three-module and the truncated-tree cases hold (`MavenDiscoveryOutputParserTest:78-90`, `:180-198`). The Gradle fixture is three per-project runs (`-p <dir>`) joined by hand with the closing `BUILD` line placed by hand (`PROVENANCE.txt`, re-read), while the compiled template runs once from the root. |
| D3 write, record of a job that could not run, documentation | met | A `ran` result reads back from `derived-facts.json` and validates; a `timeout` has an outcome and no dependency keys; the same key writes nothing new; a vanished module's job facts are gone (`DiscoveryJobFactsTest:209-364`). The documentation set of the clause is present. The write keys a job under `<build system>.<template>`, which the spec, one line of ADR 006 and the schema description do not say. |

Evidence orders: every Done-when is evidenced `mutation-after` (the mutation of the committed fix), the order the lane's evidence rule admits; the base-failure run is a compile error (a missing class), so it shows no assertion failing. The mutation-after and base-failure logs sit under `.plan/` and were not opened by the leaf (not shown by reading).

## Three-Layer Analysis

Verdict line: layer 1 carries two refutations and a caveat, layer 2 none, layer 3 no blocker and one major that only a run could settle.

### Layer 1 — Specified

- **L1-1 (major, refutes; re-read at `PROVENANCE.txt` and `DiscoveryTemplates`).** The spec assumes one run of the compiled Gradle template reports every project. The implicit report tasks (`dependencies`, `properties`, `tasks`) report the project they run in, which the lane's ADR and `PROVENANCE.txt` state; a run from the root names the root only, every subproject then reads `reported: false`, and the spec's "inter-project dependencies" are not delivered by the template as compiled. No document tells the assembly to run it per project, and `JobOutcome` and `DiscoveryJobKey` carry one key and one job id per build system, so how several per-project runs share them is undefined. **Design decision, asked at the plan's outline.** Placed in PLAN-AR-02 deliverable 6.
- **L1-2 (false claim, refutes; re-read at `DiscoveryJobFacts.java:133-136`).** The spec says `job_facts[<template name>]`; the code records `<build system>.<template>` (`maven.modules`). ADR 006 states the deviation at lines 65-66 and says the old thing at line 23, and the schema description (`fact-module-discovery.schema.json:29`) still says "keyed by discovery template name". Placed in PLAN-AR-02 deliverable 6.
- **L1-3 (false claim, refutes; re-read at `DiscoveryJobFacts.java:179-190`).** "One write path through `DerivedFactStore.refresh` under its lock": the previous value is read at `:186` before the lock and the merge runs at `:187`; `refresh` takes the lock for the entry write only. A concurrent writer's entry between the read and the write is lost and the next run repairs it. The documents say the two writers "never drop each other's entries" (ADR 006:86-87, `core-discovery.adoc`); ADR 006:142-144 admits it for two job writers, not for the crawl against a job (`ModuleDiscoveryFact.java:98-102`, the same window). Placed in PLAN-AR-02 deliverable 6.
- Confirms: the three Done-whens' main cases, the descriptor-set selection for Maven, the digest coverage, and the constraints (no schema, pom, enrolment or store change; format version 1; no test runs Maven or Gradle).
- Not shown by reading: the Gradle 9.9.4 provenance (the welcome line was dropped, the recordings sit in `.plan/temp`); the evidence logs.

### Layer 2 — Implemented

- All declared surface is present; the one undeclared file is justified (above).
- Two tests that can pass under a one-line mutation: `DiscoveryJobKeyTest:284-295` (a Gradle file outside the set is named only as `README.md`; "every `.toml` is in the set" and "any `.xml` is Maven" pass) and `DiscoveryTemplatesTest:97-109` (only an entry under `modules` is tested; "take the first enrolled entry" passes). Placed in PLAN-AR-02 deliverable 6.
- `DiscoveryJobFactsTest` passes the keys `app` that match only by the fallback candidates (artifact id, module id), so the primary `g:a` and `:path` candidates are not exercised with the real parser outputs (minor).
- The lock is mocked (`LockManager`/`LockTransaction` by EasyMock), so no test shows lock behaviour, and there is no test for a corrupt stored fact (minor).
- The lane's claims bear out: the reserved id, the empty `plugins`, the no-op on the same key, the vanished-module drop, the per-project Gradle recording (the PR text and `PROVENANCE.txt` say so).

### Layer 3 — Correct

No blocker. Re-read at the line: `DiscoveryJobFacts.java:105-128` (a `JobOutcome` with outcome `ran` and no job id is accepted and recorded under the reserved "never started" id), `DiscoveryJobOutput.java:20-30,108-124` (the "empty by construction" Javadoc is not enforced by the constructor), `DiscoveryJobFacts.java:129-138` (the key).

- **L3-1 (major, not shown by reading).** `GradleDiscoveryOutputParser.java:110-118,185-203`: a root task line (`> Task :dependencies`) names no project, so the previous project stays current, and only a `Root project '…'` heading corrects it; the heading is recognised only when the line ends with a quote. Gradle prints `Root project 'x' - <description>` when a project has a description (to the reader's knowledge), so the root report's dependencies would land on the last subproject. Trigger: a root build with a description. Needs a run of Gradle to settle; recorded as an unverified lead in `epic.md` Watches, not placed.
- **L3-2 (minor, placed).** `JobOutcome` admits `ran` without a job id (`DiscoveryJobFacts.java:105-128`). PLAN-AR-02 deliverable 6.
- **L3-3 (minor, placed).** `DiscoveryJobOutput` says "empty by construction" and does not enforce it: `Outcome.TIMEOUT` with dependencies is constructible, and `DiscoveryJobFacts` ignores a per-module output's own outcome. PLAN-AR-02 deliverable 6.
- **L3-4 (minor, placed).** The Javadoc "no allocation produces the reserved id" overstates (`JobRecordStore.allocate` does not exclude it, 2^-64; ADR 006:75-77 says so). PLAN-AR-02 deliverable 6.
- **L3-5 (minor, placed).** `core-discovery.adoc:164-166` says the Maven parse is keyed by the artifact id; the code, Javadoc and ADR key by `groupId:artifactId` (`MavenDiscoveryOutputParser.java:67-70`). PLAN-AR-02 deliverable 6.

## Minors kept here (no deliverable)

- `GradleDiscoveryOutputParser.java:107`: `closed` is set by the first line starting `BUILD ` and never reset, so a concatenation of runs masks truncation.
- `MavenDiscoveryOutputParser.java:203-219`: the first non-empty line after a tree banner is the module coordinate; a `[WARNING] The POM for g:a:jar:1.0 is missing` line becomes a junk module key (a diagnostic still appears). `:229-239`: a tree with no readable coordinate is keyed by the bare artifact id while the profile heading keys `groupId:artifactId`, so one module can appear under two keys. `:296-301`: the inter-module classification uses the modules whose tree was read, so a dependent of a module with a truncated tree records the edge as external with no diagnostic on the dependent.
- `MavenDiscoveryOutputParser.java:321-324` and `GradleDiscoveryOutputParser.java:230-233`: the branch depth loop copies a substring per three characters, quadratic in the indentation of a line; a hostile build log of a megabyte of spaces costs about 1e11 byte copies (not run).
- `DiscoveryJobKey.java:186-196`: `isNamedCatalog` re-streams and re-normalises the whole listing per `.toml` file (O(tomls x files x settings size)); `:69-75` misses `from files('x')` without parentheses and counts a commented-out `from(files(...))`; precompiled script plugins under `buildSrc` do not match `build.gradle(.kts)` and are not in the set (spec-conformant, incomplete); `:139-151` path folding is order-dependent for `pom.xml` and `./pom.xml` with different bytes.
- `GradleDiscoveryOutputParser.java:267`: `private String configuration` is assigned null in a `@NullMarked` package without `@Nullable`.
- `DiscoveryJobFacts.java:268-294`: the Gradle module join does not match a project whose `projectDir` differs from its path or a nested settings root (the safe direction: `reported: false`).
- `DiscoveryJobFacts.java:179-190`: a corrupt store throws `StoreRefusal` out of `write` and the Javadoc has no `@throws`; a malformed carried `job_facts` entry keeps the fact stale on every later write (no self-repair).
- The `package-info.java` of `core.discovery` and `core.domain` do not name the new types.
- A Maven tree collapses classifier and type (`g:a:ver`), and a Gradle coordinate uses the requested version, not the resolved one.
- `pm-core/doc/developer/core-discovery.adoc` and `03-module-discovery.adoc` condense the "Extracted Module Facts" column to bullets; whether another document keeps the npm, pyproject, documentation and marshall-plugin facts is not shown.
- `DiscoveryJobKey.decision` has no producer of the recorded key from a stored fact and `ModuleDiscoverySnapshot` exposes no confined listing; the assembly binds both (R24).

## Conformance to the Project's Own Rules

Read from the merged code: Java 25, `@UtilityClass` on the four static classes, records of four or more components carry `@Builder`, `Optional` as a return only, the only catch is `NoSuchAlgorithmException`, no logging in the new classes, no `Random` or `UUID.randomUUID` in the five test classes, no new hand-written fake (EasyMock for the lock), no hand-written `equals`/`hashCode`, no pom edit. One violation (the unannotated null field above). Not shown by reading: that `verify` is green, the assertion messages in full (spot check only).

## Metrics and Anomalies

The lane's token and plugin-version keys are `unknown` and are not checked. The run took four self-review rounds (the operator chose the fourth), 17 CodeRabbit findings in two reviews, `sourcery` refused on quota. Two mechanical slips were caught inside the run and reverted (a no-op edit, a `perl -pi` that dropped two `.buildSystem(...)` lines).

## Routing and Merge Behavior

Merged through the merge queue. Parent of `7e80ec14` is the previous `main`; no conflict reported. The stored verdicts of the 51 claims of the staged specs are now `declared_surface_touched` (the merge touched `03-module-discovery.adoc`, `core-discovery.adoc` and the watch file the specs declare); none is blocking, the First Instruction of each plan re-reads at the head.

## Reconciliation Actions

- Row PLAN-AR-13 stamped `pr #896`, `landing`, status `shipped`; archived with its spec and its inbox message.
- R22 s3 placement: L1-1, L1-2, L1-3, L2 (two soft tests) and L3-2 to L3-5 appended as PLAN-AR-02 deliverable 6 (now six deliverables; `corpus cross-check` shows the 9.5 shared weight against the landed PLAN-AR-13 spec only, which leaves with its archive). The design decision of L1-1 is asked at that plan's outline.
- PLAN-AR-06 claim 5 (the `job_facts` shape and `DiscoveryJobOutput`) contradicted and absorbed, stamped `rescoped: yes`.
- L3-1 recorded as an unverified lead in the Watches of `epic.md`.

## Follow-Ups

- Owed outside (R24, `plan-marshall/plan-marshall-mcp`): the registration and lazy start of the two discovery jobs under the job runtime, the capture of the build-environment and user-settings digests, the call of `DiscoveryJobFacts.write` with the recorded output, and the test that a discovery job never starts outside the job runtime.
- The assembly must run the Gradle template per project, or PLAN-AR-02 deliverable 6 settles another way; PLAN-AR-06's `gradle` resolver reads `reported: false` for a subproject until then.
- PLAN-AR-06 depends on PLAN-AR-01, -12 and -13, all landed, so it is admitted by its dependencies; PLAN-AR-08 still waits on PLAN-AR-02, -03, -06 and -07.
