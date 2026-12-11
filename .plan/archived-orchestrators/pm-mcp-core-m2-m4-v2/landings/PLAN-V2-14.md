# Landing Analysis: PLAN-V2-14 — server-owned module discovery crawl and parsers

epic: pm-mcp-core-m2-m4-v2
workstream: WS-08
pr: #849 (merge `106e1848`, runbook lane, harness opencode, model deepseek-v4.1-flash/high)

> Analyzed 2026-12-11 on the operator's order "analyze landed first", from the inbox message
> `rb-v2-14-module-discovery-001.md`. PR checked (`ci pr view`: merged, merge sha `106e1848d2fc…` equal).
> `landing-check` read `complete: false` (`total_tokens`, `plugin_version` unknown: the standing recurrence).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the crawl, the live tree, the hash, per-descriptor isolation | shipped-modified | `ModuleDiscovery.java:61-145`; confinement of every read claimed but `MarshallPluginScan` reads `marketplace.json` unconfined (layer 3) and no symlink test exists |
| D2 the descriptor parsers | shipped-modified | the parsers read coordinates, parent, `<modules>`, workspaces, scripts and tool flags; `ModuleDiscovery.maven/npm/pyproject` (`:167-219`) drop them |
| D3 the documentation and plugin scans | shipped-as-specified | `DocumentationScan`, `MarshallPluginScan` with tests |
| D4 the snapshot | shipped-as-specified | `ModuleDiscoverySnapshot`; writing it through `DerivedFactStore` is "the caller's" (ADR core-discovery/004) |
| D5 the spec condensed, PM-WATCH-EXT-6/-7 | shipped-as-specified | one pointer sentence in `03-module-discovery.adoc`; EXT-6 remainder kept, EXT-7 retained with a reason |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, by reading only). The orchestrator re-read
`MarshallPluginScan.java:124-136,329-338` and `ModuleDiscovery.java:93-97,268-288`.

- **Verdict:** layer 1 one major (no writer owns the fact), minors; layer 2 one major (confinement untested), minors;
  layer 3 two majors (an unconfined read; the module set). No blocker.

### Layer 1 — Specified

- **Major:** nothing writes the derived fact `module_discovery`. No class outside `core.discovery` and its tests calls
  `ModuleDiscovery` or `ModuleDiscoverySnapshot`; there is no mapping from the snapshot to `fact-module-discovery`'s
  shape (`module_id`, `build_systems`, `facts`, `parent`). The spec defers it to "the caller"; no plan owned the caller.
- Minor: the Objective still names the dropped dependency parsers; `03-module-discovery.adoc:59` (common dir through
  `git.common-dir`) disagrees with the code, which reads no git fact; line 56 (module list from `<modules>`/workspaces)
  conflicts with line 58 (any directory on disk).

### Layer 2 — Implemented

- **Major:** "confinement of every read, symlink confinement" is not borne out by a test: the discovery tests contain no
  symlink, no `ConfinedFiles` test, no 1 MiB limit, no `MAX_FILES`; only the root refusal is tested.
- Minor: parsed facts dropped (parent, coordinates, scripts, workspaces, tool flags); "workspace-glob escape fixed" has
  no consumer of the globs.

### Layer 3 — Correct

- **Major (re-read):** `MarshallPluginScan.scan` (`:127-134`) tests `Files.isRegularFile` (follows links) and reads
  `marketplace/.claude-plugin/marketplace.json` with a bare `Files.readAllBytes` (`:331-337`): no confinement, no size
  bound, before the confined re-read. A symlink out of the root escapes R09; the parse error text may carry the foreign
  file's first token into a persisted diagnostic (not shown without a run).
- **Major (re-read):** the module set is every `pom.xml`/`package.json`/`pyproject.toml`/`settings.gradle` at any depth
  minus eight directory names (`:95-96`, `:271-287`); `<modules>` and workspaces never decide membership. Crawling this
  repository yields about 23 phantom Maven modules from `src/guard-controls/*/pom.xml`; a `.venv` or `vendor` tree is
  crawled (`pyvenv.cfg` of § Third-Party Trees is not honoured); a real module in `build/`, `out/` or `target/` is
  silently skipped.
- Minors: the tree hash does not cover facts the snapshot holds (test directory, files, plugin lists); module ids
  shift under a collision; diagnostics carry absolute host paths; `DocumentationScan` collects before limiting.

### Conformance to the Project's Own Rules

Deviates: R09 (the unconfined read); `@Nullable` private returns; unannotated null fields in `PomDescriptorParser.Pom`;
no generators in the discovery tests. Conforms: `@Builder`, `@UtilityClass`, no generic catch, no dependency, no process
(`DiscoveryProcessGuardTest`).

## Minors kept here (no deliverable)

Absolute paths in diagnostics, module-id instability, the "discovery order" Javadoc, untested oversized-document skip
and skipped directories, `DocumentationScan` memory, the process-guard blind spot (`Runtime.exec`, not shown), the
stale spec body.

## Metrics and Anomalies

- Tokens: `unknown`. Anomalies: none beyond the standing recurrence.

## Routing and Merge Behavior

- Review: re-read 2026-12-11 by `review-gate --pr-number 849`: 0 unresolved threads, 0 body findings, `merge_allowed:
  true` — equal to the landing.
- CI/merge: merge queue; squash `106e1848`. Sonar: landing 0; not re-measured.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` #849; `landing` landings/PLAN-V2-14.md; `plan_marshall_plan_id` v2-14-module-discovery
- [x] inbox message archived; plan archived
- [x] residue routed (Follow-Ups)

## Follow-Ups

- **The two layer-3 majors, the confinement tests and the fact write → new plan PLAN-AR-12** (`pm-mcp-core-architecture`,
  WS-02), staged 2026-12-11 on the operator's order to distribute the findings: D1 confine the marketplace read and test
  every confined read with links; D2 the module-set policy (specification first); D3 the snapshot written as the
  derived fact `module_discovery` through `DerivedFactStore` (mapping, `input_digest`, parent and coordinates), the
  caller in the assembly owed outside.
- PLAN-AR-08 (reads the snapshot) and PLAN-AR-06 (expects coordinates) get a sequencing note on PLAN-AR-12.
- Owed outside: the call of the discovery and its fact write from `setup.discover-modules` (plan-marshall-mcp); the
  concept and user documentation of module discovery (documentation repository).
