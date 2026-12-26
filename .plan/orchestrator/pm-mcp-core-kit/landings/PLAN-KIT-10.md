# Landing Analysis: PLAN-KIT-10 — Catalogue verdict, ecosystems codec, ProjectKit and schema parity leftovers

epic: pm-mcp-core-kit
workstream: WS-07
pr: #1264 (https://github.com/plan-marshall/pm-mcp-core/pull/1264), merge commit `c0e897abe18cf8bb955d9a755f4e5f3ed2fa75d1`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-26 after verifying the
> run's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-10-kit-data-layer-leftovers-001` (a `/land-spec` run,
> harness `claude`, model `claude-opus-5-6`, executor and lane `0.1.2339` at the end).

## Deliverable Fidelity vs Spec

PR #1264 reads `merged` through `ci pr queue-state`; the merge-group run 51954781597 concluded `success`, the three push runs of the
merge commit are green. 74 files, +2183 / -255, no `pom.xml`, no main schema. `inbox landing-check` reported `surface_delta: unmeasured`;
the figures are from `git show --stat`. `M/` = `pm-core/src/main/java/de/planmarshall/core/`, `R/` = `pm-runtime/src/main/java/de/planmarshall/runtime/`;
line numbers are lines at `c0e897abe`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `TemplateVerdict` | shipped-as-specified | `M/catalogue/TemplateVerdict.java:94,112`, `CatalogueFinding.key`; `TemplateVerdictTest`; ADR `core-catalogue/006` |
| D2 catalogue merge | shipped-as-specified, the ordered required members also in seven other validators (F4) | `ServerTemplateCatalogue`; `ServerTemplateCatalogueTest`, `CatalogueLoaderTest` |
| D3 ecosystems codec | shipped-as-specified in the codec; the store has no write that reaches it (F1) | `R/config/MachineConfigurationCodec.java:430-446`; `MachineConfigurationCodecTest`; ADR `runtime-config/013` |
| D4 schema parity | shipped-as-specified | `MachineConfigurationSchemaParityTest`, `machine-config-reference.schema.json` (test resource, compared with the real schema) |
| D5 `ProjectKit` rules | shipped-modified: replacements in a circle are refused too | `M/config/ProjectKit.java:247`; four fixtures; ADR `core-config/017` |
| D6 duplicate rule | shipped-as-specified | `M/domain/ShippedLabelsCheck.java:397-407`; `ShippedLabelsCheckTest`; ADR `core-kit/016` |
| D7 detection on a crawl | shipped-as-specified | `M/discovery/ModuleDiscovery.java:284,384`; `ModuleFileRulesTest`; ADRs `core-discovery/014`, `core-kit/014` |
| D8 ecosystems from files | shipped-as-specified; test roots count as project files (F2) | `M/kit/DetectedKit.java`, `M/discovery/ProjectFiles.java`; `DetectedKitTest`, `ModuleFileRulesTest`; ADR `core-kit/015` |

## Three-Layer Analysis

Read by one read-only leaf, by reading only: no build, no test run, no write. The orchestrator re-read F1, F2, F3, F5 and the
missing tests of F4 at `c0e897abe`; the rest is the leaf's.

- **Dispatch:** one read-only leaf for this landing — reason: every analyze of merged code is read by its own leaf (R21, operator).
- **Verdict:** layer 1 findings (F5, F6); layer 2 findings (F4); layer 3 findings (F1 to F3, F7, F8). No blocker, no major.

### The four earlier majors

| Major | State |
|-------|-------|
| PLAN-KIT-06 L3-1 (duplicate rule) | resolved, both shapes tested; no main code calls the check, the assembly's build test is owed |
| PLAN-KIT-08 L3-1 (`file_exists` on a crawl) | resolved for the kit; operator rules reach the crawl with the caller owed to `plan-marshall-mcp`; the domains' applicability rules keep the gap |
| PLAN-KIT-08 L3-3 (`docs` from files) | resolved in the library; the caller is owed outside |
| PLAN-KIT-08 L3-5 (`sveltekit`) | resolved |

### Findings

| Finding | File:line | Triggering input | Effect | Severity |
|---------|-----------|------------------|--------|----------|
| F1 | `R/config/MachineConfigurationStore.java:331-344` | `"ecosystems": "java"` on disk | the store has no write for the ecosystems, and `transact`, the path of its five other writes, reads the document first and refuses it: the repair of ADR `runtime-config/013` is reachable through the codec only. Latent, no caller yet | minor |
| F2 | `M/discovery/ModuleDiscovery.java:995` against `:586-606` | `pom.xml` and `src/test/resources/site.css` on a machine with `javascript` | the crawl leaves test roots out for modules, the file list does not: the project's kit gains `javascript` and `css`. Files of a module a reactor names below `build/`, `out/`, `target/` or `fixtures/` are never listed. No ADR names either | minor |
| F3 | `M/discovery/ModuleDiscovery.java:384`, `R/kit/OperatorTechnology.java:56-60` | an operator rule `file_exists` with `./Dockerfile`, `/x`, `../x` or `conf/` | the rule is stored and never holds, without a message | minor |
| F4 | `ProfileValidator`, `VerificationRecord`, `RoleValidation` | — | the ordered required members have no test there; the landing discloses only the two weak order tests | minor |
| F5 | `doc/specification/kits/03-labels-and-match.adoc:97`, `M/kit/DetectedKit.java:114` | a `doc/` module on a machine without `docs` | the module is left out unnamed, while the specification says "Nothing is decided silently"; the spec of the plan asked for it, only ADR `core-kit/015` says it | minor |
| F6 | ADR `core-config/016:38`, ADR `core-config/017` | — | 016 says 017 adds two rules, it adds three; `ProvidesCheck` takes a replaced item out only where both are enabled with the same `provides` | info |
| F7 | `M/discovery/ProjectFiles.java` | more than 256 files of one technology | the cut is not signalled; documented in ADR `core-discovery/014` | info |
| F8 | ADR `core-kit/014` | a documentation tree without a diagram | `plantuml` is still detected, so the default whitelist holds its items; the ADR argues for tasks only | info |

**Not shown by reading:** the "seen to fail" claims; behaviour on a file system that ignores case.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21.
- Two unstable tests, older than this plan, causes confirmed by reading: `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` and `OffTrackDetectorTest.editChurn`.
- The Java 27 leg of run 51936610884 stood for 33 minutes and left no log; the rerun was green. Cause unknown.
- Commits no full review saw: `093ce3524` (CodeRabbit answered on it) and the merge of `main` before it.

## Routing and Merge Behavior

- Review gate re-read 2026-12-26: 0 unresolved threads, `review_body_findings_total: 11`, equal to the landing. It says `body_findings_undisposed` because it reads dispositions only from its arguments; the answers stand in two comments of the PR (2026-12-26 10:22 and 13:04 UTC). One finding is declined with a reason (the copy of `cleanup_duration` in the test resources).
- Sonar re-read over HTTP for pull request 1264: 0 open issues, quality gate `OK`, new coverage 98.5 %.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] claims of PLAN-KIT-12 re-grounded at `25dbf1c4e`, the one about `DetectedKit` re-worded
- [x] `epic.md` (two Open Defects and two Watches retired), resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers.

- F1, F2: PLAN-KIT-12 deliverable 8 (operator, 2026-12-26).
- F3 to F8: stay in this record and in one Watch.
- The unstable tests: sent to `pm-mcp-core-closure`. The `file_exists` rules of the domains (`DeclarativeDomainAxisA`): sent to `pm-mcp-core-architecture`.
