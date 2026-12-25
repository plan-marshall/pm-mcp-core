# Landing Analysis: PLAN-KIT-08 — Technology detection, evidence and file attribution

epic: pm-mcp-core-kit
workstream: WS-04
pr: #1221 (https://github.com/plan-marshall/pm-mcp-core/pull/1221), merge commit `b862ef79dd0a9056b909eef9b6c379f3f7face82`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-25 after verifying the
> run's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-08-kit-technology-detection-evidence-001` (a `/land-spec` run,
> harness `claude`, models `claude-fable-5-2` and `claude-opus-5-6`, executor `0.1.2311`, lane `0.1.2316`).

## Deliverable Fidelity vs Spec

PR #1221 reads `merged` through `ci pr queue-state`; the merge-group run concluded `success`. The commit touches 31 files,
+2085 / -31, no `pom.xml`. `inbox landing-check` reported `surface_delta: unmeasured`; the figures are from `git show --stat`.
Paths: `M/` = `pm-core/src/main/java/de/planmarshall/core/`, `T/` = `pm-core/src/test/java/de/planmarshall/core/`.
Line numbers are lines at `b862ef79d`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `TechnologyDetector` | shipped-as-specified; the crawl feeds it too little for a file rule (L3-1) | `M/kit/TechnologyDetector.java:80-120`, `M/domain/WhenPredicate.java:70-106`; `T/kit/TechnologyDetectorTest.java:102` (a fixture per predicate kind), `:154`, `:170` (none), `:179` (refused without a rule). It lives in `core.kit`, not in `core.domain` as the surface guessed: `core.kit` imports `core.domain` |
| D2 the module record's `ecosystems` and `technologies` | shipped-as-specified | `M/domain/DiscoveredModuleFacts.java:62-99`, `M/discovery/ModuleDiscoveryFact.java:152-228`, `M/discovery/ModuleDiscovery.java:214,223`, the schema in place; `T/discovery/ModuleKitFactTest.java:132` (round trip), `:171` (older snapshot), `:224` (drift report) |
| D3 file attribution | shipped-as-specified | `M/kit/FileAttributor.java:65-113`; `T/kit/FileAttributorTest.java:55`, `:72`, `:93` (the three examples), `:111` (the tie). Example 1 proves "not `markdown`"; `marshall-plugin` is an ecosystem and is passed in by the test (L2-2) |
| D4 `DetectedKit` | shipped-as-specified; the deliverable was narrower than the specification (L3-3) | `M/kit/DetectedKit.java:71-102`; `T/kit/DetectedKitTest.java:46` (`general`), `:59` (unlisted), `:79` (empty) |
| Added, not a deliverable | added-unplanned (explained) | four ADRs (`core-discovery/013`, `core-kit/006` to `008`, R11); one moved line in ADR 035; `GlobPattern` made public for D3; the schema pin in `ConfigFileKindPinTest`; `kits/03-labels-and-match.adoc:61-62` (the packaging among what a predicate matches, two pointers: a correction, no change of the contract) |

Declared surface against the diff: every file is on the declared surface or explained above. `doc/implementation-watch/kits.adoc`
was declared and not changed; the landing says so.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The
orchestrator re-read the points marked "re-read" at `b862ef79d` before recording them; the others are the leaf's.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for.
- **Verdict:** no blocker. THREE MAJORS on layer 3 (L3-1, L3-3, L3-5), reported to the operator; one of them (L3-5) is older
  code this plan makes live. Nothing on `main` reads the detected facts yet, so all three are latent until PLAN-KIT-12, PLAN-KIT-13 or the assembly consumes them.

### Layer 1 — Specified

Claim indices are the bullets of the spec's `## Claim Labels` (0 to 6).

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| — | claims 0 to 4 (the premises at the base `b862ef79d^`; claim 1 in its reworded form) | checked | confirms | persisted `corroborated` |
| — | claim 5 (HYPOTHESIS: Axis-D claims can attribute a file to one technology) | checked | refutes | a `PathClaim` names a module, never a technology; the plan made it a rival claim; persisted `contradicted` |
| — | claim 6 (verify-first: the open `PLAN-AR-*` surfaces) | unverifiable | — | #1219 touched no `core/discovery` file; PLAN-AR-31 merged as #1230 after #1221; no conflict of the record's shape is visible |
| L1-1 (re-read) | deliverable 4 says "the union of the modules' ecosystems", the specification says "those its modules' build systems and files show" | checked | refutes | `doc/specification/kits/03-labels-and-match.adoc:97`; a gap of the spec, the effect is L3-3 |
| L1-2 (info, re-read) | "a `SKILL.md` is `marshall-plugin`" in a rule on technologies | checked | refutes | `kits/03-labels-and-match.adoc:62`: `marshall-plugin` is an ecosystem (`:21`), the seed has no technology of that name |

**Layer 1 verdict:** sound, with one gap — claims persisted — 7 (5 `corroborated`, 1 `contradicted`, 1 `unverifiable`)

### Layer 2 — Implemented

Every clause of every "Done when" has a trace and a test that can fail (table above); no file of the diff is unexplained.

- L2-1 (minor, re-read): no test runs a `file_exists` rule through the real crawl. `T/kit/TechnologyDetectorTest.java:241` builds `files = {"Dockerfile"}` by hand, a set no parser produces for such a file. This hid L3-1.
- L2-2 (minor, re-read): example 1 passes the ecosystem `marshall-plugin` in itself (`T/kit/FileAttributorTest.java:65-67`), and example 2 needs an operator technology for `*.svg` the test invents.
- L2-3 (info, leaf): the write path of a discovery job carries the kit facts and has no test of its own.
- L2-4 (minor): the landing's residue is imprecise in two points: "a `Dockerfile` does not refresh them, callers take them from a current crawl" (a current crawl does not see it either, L3-1, re-read); and an operator's technology with an empty rule is refused by the machine store (`OperatorTechnology`), only the API of `KitVocabulary` accepts it (leaf).
- Not shown by reading: the green builds, the tests seen failing first, coverage, the CI history of the landing.

**Layer 2 verdict:** findings — 3 minor, 1 info

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `M/kit/KitVocabulary.java:516,533-535`; `M/discovery/DiscoveryParsers.java:210,248,269,280,298`; `M/discovery/ModuleDiscovery.java:830-843,886-895,998-1008`; `M/domain/DiscoveredModuleFacts.java:158-160` | a project with `pom.xml` or `package.json` and a `Dockerfile` beside it, then `ModuleDiscovery.discover` | `oci` is not detected. `fileExists` asks the set `files`, and the crawl puts only the descriptors, the source and test directories, the plugin's names and the link targets of a documentation module into it. The same holds for every operator rule such as `file_exists: svelte.config.js`. Two texts of the plan state the opposite: ADR `core-discovery/013` ("adding or removing it changes a fresh crawl") and `pm-core/doc/developer/core-discovery.adoc:196-200` ("decide on the kit facts of a current crawl") | MAJOR (re-read) |
| L3-3 | `M/kit/DetectedKit.java:86-100` with `M/kit/TechnologyDetector.java:95-102` | a project of `pom.xml` and `README.md`, with no `doc/` or `docs/` and no root `README.adoc` | the project's kit is `{general, java}` without `docs`, because the ecosystems come from the build systems alone; the specification says build systems and files (`kits/03-labels-and-match.adoc:97`), and a change of that `README.md` is a task of `java` and `docs` (`:62`). A default whitelist bounded by this value (PLAN-KIT-12) leaves the `docs` items out | MAJOR (re-read); the code does what deliverable 4 says |
| L3-5 | `M/kit/KitVocabulary.java:506` | a `package.json` with `@sveltejs/kit` | `sveltekit` is never detected: its rule asks for a coordinate that contains `sveltekit`, and the package is named `@sveltejs/kit`; `svelte` is. The first row of the specification's match table expects both (`kits/03-labels-and-match.adoc:112-113`) | MAJOR (re-read); outside this plan's code (seed of PLAN-KIT-06, #1151), made live here |
| L3-2 | `M/kit/FileAttributor.java:68,91-107` | (a) a path claim `doc` and the file `doc/guide.md`: 3 literal characters against the 3 of `*.md`; (b) a path claim `README.md` and that file | (a) a tie, no technology and no `docs`; (b) the module takes the file and `ecosystems()` adds nothing | minor (re-read; the leaf's "major", lowered): no descriptor with such a claim is in this repository, and the guide says that the caller reads the winning module's ecosystems from its record. An input of PLAN-KIT-13, the first consumer here |
| L3-6 | `M/kit/KitVocabulary.java:514-515` | any project with a `doc/` tree | `requirements` and `plantuml` are detected without a requirements setup or a diagram; `kits/03-labels-and-match.adoc:82` names the requirements setup | minor (re-read); seed of PLAN-KIT-06 |
| L3-7 | `M/kit/KitVocabulary.java:504,508,510` | an npm dependency `circuit-breaker` (contains `cui`), `@testing-library/jest-dom` in a vitest project | false `javascript-cui`, false `jest`: the rules compare substrings | minor (leaf, the rules re-read); seed of PLAN-KIT-06 |
| L3-4 | `M/discovery/DiscoveryParsers.java:206-275` | a Maven module with Quarkus and JUnit | no `quarkus`, `junit`, `lombok`, `java-cui` from the crawl | no defect: declared and registered (the leaf's "major"); the guide, ADR 013 and `doc/plans/owed-outside.adoc:90` say that the assembly feeds a discovery job's dependencies to the detector |
| L3-8 to L3-10 | `M/kit/FileAttributor.java:43,108`; `M/discovery/ModuleDiscoveryFact.java:185-200`; `M/kit/TechnologyDetector.java:98` | — | the attributor takes raw claims the merge would have dropped; "not detected yet" of an old record cannot be told from "none"; a rule `build_system: maven` does not hold on an `mvnd` module although its ecosystem is `java` | info (leaf) |

**No defect found, with evidence** (leaf): a refusal cannot abort a crawl (`KitVocabulary` refuses a technology without a rule when it is built); no new file-system access; writer and `DetectedKit` sort, so the result is deterministic; `DriftReport` and `descriptorHash` are untouched; schema, codec and record agree; path spelling is normalised on both sides; the cost is linear in modules and files.

**Layer 3 not shown by reading:** which `claim_paths` the shipped descriptors will carry (L3-2), the behaviour in the native image.

**Layer 3 verdict:** findings — 3 major, 3 minor, 3 info

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `Optional` for absence, `@Builder` from four components, `@NullMarked` | conforms | the new records in `core.kit` and `core.domain` |
| CLAUDE.md Code Standards | EasyMock, generator data, assertion messages, contract literals declared | conforms as far as read | `ModuleKitFactTest`, `FileAttributorTest` |
| CLAUDE.md Code Standards | ADR 035 cites the kept generic catch by line | conforms | `ModuleDiscovery.java:298` |
| CLAUDE.md Module Documentation | guide, one ADR per decision, Traceability | conforms, except the two false statements of L3-1 | ADRs above; `doc/Traceability.adoc` |
| CLAUDE.md Dependency Rules | no POM change, no forbidden dependency | conforms | no POM in the diff |
| CLAUDE.md Git Workflow | commit trailer | deviates, declared | the harness of the run forbade attribution lines |
| spec Standing Constraints | tests first; verify, coverage and Sonar gates | not shown by reading | needs a run |

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21. Effort: none named in the call, as the emit format says.
- Executor 0.1.2311 against lane 0.1.2316 (distance 5); the run continued and named it.
- CI, by the landing's own account: run 51627193333 needed three attempts (a cancelled Java 25 leg; `JGitOperationsTest.stagedDriftKeepsTheIndex` once, seed `-526250337917854207`, cause not found); the third was started before the cause of the second was looked for, against the runbook's one rerun. The final head was built with Java 25 only, because #1228 had taken Java 27 out of the matrix; #1232 has put it back on `main` since.
- Commits no reviewer saw in a full review: `5d54f23c4` (the review fixes) and the merge of `main` `cfe70c0e2`. No reviewer named the three majors.

## Routing and Merge Behavior

- Review gate re-read on 2026-12-25: 0 unresolved threads, `review_body_findings_total: 0`, `merge_allowed: true`, reason `all_handled`. The landing's 2 body findings are its own count, as it says.
- Sonar re-read on 2026-12-25 over HTTP for pull request 1221: 0 open issues, quality gate `OK` — equal to the landing.
- Overlap at launch: none. No collision reported by the run.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] seven claim verdicts persisted on the spec
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers. A layer-3 defect is reported to the operator and becomes
a spec only on the operator's word; nothing is staged by this run.

- L3-1, L3-3, L3-5 (majors): reported to the operator on 2026-12-25 and recorded as one Open Defect in `epic.md`. Proposed
  carrier: PLAN-KIT-10, the staged data-layer plan on `pm-core` that PLAN-KIT-12 already waits for, as two deliverables: the detection
  rules hold on a crawled project (L3-1 with L2-1 and the two false texts, L3-5, with L3-6 and L3-7 as edges of the same seed), and a
  project's ecosystems come from its build systems and its files (L3-3).
- L3-2: an input of PLAN-KIT-13, the first consumer of `FileAttributor` in this repository; in the Watch of this landing.
- L1-2, L2-2 to L2-4, L3-6 to L3-10: stay in this record and in one Watch.
- `JGitOperationsTest.stagedDriftKeepsTheIndex` (one failure in CI): not this epic's file, so recorded here and not chased.
- Owed outside: the row of the run in `doc/plans/owed-outside.adoc:89-92` (the assembly's callers and the dependency feed).
