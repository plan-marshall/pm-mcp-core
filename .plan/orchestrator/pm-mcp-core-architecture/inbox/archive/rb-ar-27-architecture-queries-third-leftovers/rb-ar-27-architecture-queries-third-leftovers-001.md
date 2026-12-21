envelope_version=1
sender_type=plan
sender_id=rb-ar-27-architecture-queries-third-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-21T11:09:24Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-27-architecture-queries-third-leftovers
epic=pm-mcp-core-architecture
pr=#1140
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=antigravity
model=unknown
effort=unknown
plugin_version=0.1.0
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: s5, R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24 (R12 not triggered; no log record added).

Merge commit: `139d4c17f895486c635cba46c184339868369364` (PR #1140, branch `fix/ar-27-architecture-queries-third-leftovers`, deleted locally and remotely; worktree removed; `main` pulled to `139d4c17f895486c635cba46c184339868369364`).

### 1. Deliverables

Authoritative surviving record of test evidence order: PR #1140 body **Test evidence** section.

- **D1 (`5ededd90e`, refined in `bb95034a5`): met**
  - D1(a) `ArchitectureQueriesGraphTest.answersManyModuleQueryWithTheBuiltResolverList` — `met`, `order: test-first`, failing run (per-module `resolverSource.get()` injected) `maven-2026-12-21-101723.log` (`expected: <1> but was: <12>`), passed at `5ededd90e` (`maven-2026-12-21-101837.log`) and after baseline-seed refinement at `bb95034a5` (`maven-2026-12-21-104559.log`, 12/12). Catches per-module resolver-list fetch in `ModuleGraph.allEdgesKnown` or bypassing `resolverSource`.
  - D1(a) `ArchitectureQueriesGraphTest.consultsSuppliedResolverList` — `met`, `order: none` (new guard test with `maven`-only supplier beside `ERROR` `project-script` report), passed at `5ededd90e` (`maven-2026-12-21-101837.log`) and `bb95034a5` (`maven-2026-12-21-104559.log`). Catches `ModuleGraph.edgesKnownFor` ignoring the supplied list.
  - D1(b) `DeriveVerificationTest.derivedPlanCarriesTheDocumentedOrder` — `met`, `order: test-first`, failing run (`List.copyOf(commands)` injected at `DeriveVerification.java:158`) `maven-2026-12-21-101723.log` (mixed `MODULE` + `WHOLE_TREE` two-domain plan scrambled; also caught by `routesANonePathToWholeTreeDomainVerbs`), passed at `5ededd90e` (`maven-2026-12-21-101837.log`).
  - D1(c) display names — `met`, `order: none`. All three display names match what each test asserts.
- **D2 (`5de37928b`, refined in `bb95034a5`): met**
  - D2(a) `DeclarativeBuildSystemAxisBTest.failsOnAMethodReferenceToClaims` — `met`, `order: test-first`, failing run against unmodified guard `maven-2026-12-21-102022.log` (`BuildMapRoute::claims` not caught), passed at `5de37928b` (`maven-2026-12-21-102121.log`).
  - D2(a) `DeclarativeBuildSystemAxisBTest.failsOnAPrivateCopyInAnotherPackage` — `met`, `order: test-first`, failing run against unmodified guard `maven-2026-12-21-102022.log` (`core.discovery` outside guard scope), passed at `5de37928b` (`maven-2026-12-21-102121.log`).
  - D2(a) `DeclarativeBuildSystemAxisBTest.failsOnAStreamPipelineCopyInAHelper` — `met`, `order: none` (pin: ArchUnit `getMethodCallsFromSelf` already caught lambda body), passed at `5de37928b` (`maven-2026-12-21-102121.log`). Undetected variants (`BuildMapRoute.glob()`, `BuildMapEntry.claims`, `GlobPattern.buildMapRoute`) documented in `core-domain.adoc`.
  - D2(b) `core-architecture.adoc` scope limit — `met`, `order: none`. Scoped to `pm-core` main classes only; names `pm-workflow`, `pm-runtime`, `pm-corpus`, providers, and `plan-marshall-mcp`.
  - D2(c) `EnrichmentFileReaderArchTest.allowedCallerListsCarryNoStaleEntry` & `detectsAStaleAllowedCallerEntry` — `met`, `order: none` (pin over `mainClasses` + negative control on unused class), passed at `5de37928b` (`maven-2026-12-21-102121.log`).
- **D3 (`c79c07f1c`, refined in `bb95034a5`): met**
  - D3(a) `pm-core/doc/adr/core-domain/010-the-edge-resolver-list-is-a-static-holder-without-reflection.adoc` — `met`, `order: none` (next free after `009` on `origin/main`; `asciidoc verify-links` 0 broken / 2 valid).
  - D3(b) `EdgeDerivationAxisResolvers` converted to Lombok `@UtilityClass` — `met`, `order: none`, `EdgeDerivationAxisTest` passed (`maven-2026-12-21-102238.log`).
  - D3(c) `doc/Traceability.adoc` — `met`, `order: none`; added `EdgeDerivationAxisResolvers`, `ADR core-domain/010` (in `PM-EXT-1` and `PM-EXT-2`), the 4 `AxisBPrivateCopy*Fixture` files (in `PM-EXT-1` and `PM-EXT-3`), and the 2 `EnrichmentOverride*Fixture` files (in `PM-EXT-3`).
  - D3(d) `IgnoredPathSource` Javadoc — `met`, `order: none`; states contract only (removal history already in `doc/plans/owed-outside.adoc:1240`).
  - D3(e) nesting bound & `EnrichmentFileTest.refusesADeeplyNestedDocument` — `met`, `order: none`; `jackson-core` 2.21.7 confirmed via `dependency:tree` (`maven-2026-12-21-101629.log`); `core-architecture.adoc` and `ADR core-architecture/007` document default `StreamReadConstraints` limit (1000) behind `StrictJson` and `JsonValue.java:150-152` `e.getMessage()`; test pins `MALFORMED_DOCUMENT` and non-blank detail (`maven-2026-12-21-102238.log`, 26/26).

Per-head test runs:
- `c79c07f1c`: `verify -Ppre-commit` (`maven-2026-12-21-102348.log`) — `pm-core` SUCCESS; `pm-workflow` failed 3 macOS `/var -> /private/var` symlink assertions in untouched `UnitPlacementTest`; unrelated `pm-workflow` import-order rewrites reverted without committing; `ArchitectureQueries.java` indentation committed in `8c7e2f568`.
- `8c7e2f568`: `verify -Pcoverage -pl pm-core -am` (`maven-2026-12-21-103724.log`) — SUCCESS, 9896 tests.
- `bb95034a5`: `verify -Pintegration-tests -pl pm-core -am` (`maven-2026-12-21-104252.log`) — SUCCESS, 21 tests; `test -pl pm-core -Dtest=ArchitectureQueriesGraphTest` (`maven-2026-12-21-104559.log`) — SUCCESS, 12 tests; all 20 GitHub CI checks SUCCESS on PR #1140 (including `build (25)`, `build (27)`, `integration-tests`, `quarkus-alignment`, `dependency-review`, `SonarCloud Code Analysis`, `CodeRabbit`); merge-queue run `50785272088` SUCCESS.

Surface delta (outside spec Expected Surface, same module `pm-core`):
- `pm-core/src/main/java/de/planmarshall/core/discovery/ArchitectureQueries.java` and `ModuleGraph.java` — touched for the D1(a) package-private `Supplier<List<EdgeDerivationAxis>>` seam; public API unchanged.

### 2. Personas and skills

- Setup & implementation: `persona-implementer`, `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- Self-review & PR comment triage: `persona-code-reviewer` (read-only `research` subagent for rounds 1 and 2).
- `skills added`: none.

### 3. Hypotheses

- `HYPOTHESIS`: Jackson depth failure surfaces in `malformed_document` detail with library's own message text (`JsonValue.java:150-152`) — **confirmed** (`jackson-core` 2.21.7 managed by `pm-mcp-parent` 0.1.2, `maven-2026-12-21-101629.log`; `JsonValue.java:150-152` `catch (IOException)` formats `e.getMessage()`; `EnrichmentFileTest.refusesADeeplyNestedDocument` matched `"nesting depth"` and `"1000"` at HEAD before being relaxed to pin `MALFORMED_DOCUMENT` and non-blank detail).

### 4. Findings

- **Self-review Round 1** (at `8c7e2f568`): 0 blocker, 0 major, 3 minor (`F1` duplicate `invalid_value` in ADR 007; `F2` baseline identity check in `ArchitectureQueriesGraphTest`; `F3` list `BuildMapEntry.claims` and `GlobPattern.buildMapRoute` as undetected in `core-domain.adoc`), 3 info (`F4` `core-discovery.adoc` wording; `F5` add `pm-corpus` to `core-architecture.adoc`; `F6` ADR 007 source & `EnrichmentFileReaderArchTest` Javadoc) — all 6 fixed in `bb95034a5`.
- **Self-review Round 2** (at `bb95034a5`): all 6 fixes verified, `open: none`, `self-review: clear`.
- **CodeRabbit review `PRR_kwDOVBd2NM8AAAABf8eUtA`** (at `bb95034a5`): 0 threads, 1 Additional comment (Minor / Low value — `@UtilityClass` on the three new `AxisBPrivateCopy*Fixture` classes) — declined with posted reply `issuecomment-7909655627` (matches all 4 existing sibling negative-control fixtures; test-only ArchUnit bytecode-inspection fixtures; preserves reviewed head `bb95034a5` against 0 remaining hourly CodeRabbit reviews).
- **Sonar**: 0 open new-code issues, 0 hotspots, quality gate `OK` (new coverage 95.5%, duplication 0.0%).
- **CI**: all 20 checks green on `bb95034a5`.

### 5. Reviewers

| Reviewer | Role | Trigger | Outcome | Head |
|----------|------|---------|---------|------|
| `coderabbit` | required (`review_complete_after_handling: true`, `quota_limited: true`) | `@coderabbitai review` at `2026-12-21T10:41Z` | reviewed (`PRR_kwDOVBd2NM8AAAABf8eUtA`, Minimal merge risk, 0 threads, 1 Additional comment declined) | `bb95034a5` |
| `sourcery` | optional (`quota_limited: true`) | `@sourcery-ai review` at `2026-12-21T10:41Z` | refused (monthly 10,000 free OSS reviewed lines exhausted; resets 2027-01-01) | `bb95034a5` |

### 6. Operator questions

none asked.

### 7. Rule check

- `guard: none on this harness (unenforced)` — Antigravity harness has no tool-call guard hooks; no guard-log file applies.
- `executor-skew`: `match` (`executor_version=0.1.2304`, `lane_version=0.1.2304`).
- `spec_source`: `ledger_worktree` (no `spec_differ` marker).
- Delivered mailbox: `mailbox_state: no_mailbox`, `delivery_state: never_delivered`, count 0 across all 3 reads (setup, pre-self-review, pre-enqueue).
- No shell file reads/writes, no git grep, no direct CI/build binaries, no `git stash`/`restore`/`rebase`/force-push; all edits confined to worktree; unrelated `pm-workflow` pre-commit rewrites reverted via file edit tool without committing.
- Note on PR #1140 body: its Build gate bullets still read "running locally" / "pending local run" for coverage and ITs because they were written before those local runs finished; both finished green (`maven-2026-12-21-103724.log` and `maven-2026-12-21-104252.log`) and are recorded here.

### 8. Build server

- Setup preflight: `disabled` (project not registered in build server).
- Build routing: `auto` (worktree carried its own executor).
- Mechanisms used: `in_process_fallback`: 10 (`dependency:tree` ×1, D1 red/green tests ×2, D2 red/green tests ×2, D3 test ×1, `verify -Ppre-commit` ×1, `verify -Pcoverage` ×1, `verify -Pintegration-tests` ×1, `ArchitectureQueriesGraphTest` at `bb95034a5` ×1); `daemon_longpoll`: 0.
- Fallbacks / retries: none (every build resolved `in_process` due to `disabled`).
- Killed jobs: none.
- `runtime_stamp_reason`: none reported by `resolve`, though `model` and `effort` resolved as `unknown` (Antigravity harness).

### 9. Residue

- Pre-existing macOS `/var -> /private/var` symlink assertions in untouched `pm-workflow` `UnitPlacementTest` (3 failures locally during `verify -Ppre-commit`; green on Linux CI).
- Declined Minor/Low-value CodeRabbit suggestion to convert the three new `AxisBPrivateCopy*Fixture` classes to `@UtilityClass` (kept aligned with the 4 existing sibling fixtures).
- Owed outside (R24, already recorded in `doc/plans/owed-outside.adoc`): native build of `pm-mcpd` against `EdgeDerivationAxis.all()`'s static holder (`:1246`) and removal of `IgnoredPathSource.of`/`unreadable` (`:1240`).
- `mailbox_state: no_mailbox` (`never_delivered`) reported transparently rather than as an empty delivered mailbox.
