envelope_version=1
sender_type=plan
sender_id=rb-ar-08-architecture-queries
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-17T06:05:14Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-08-architecture-queries
epic=pm-mcp-core-architecture
pr=#1001
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing report — PLAN-AR-08 architecture queries

## 1. Deliverables

All eight deliverables are implemented; the PR body's **Test evidence** section is the durable record of per-deliverable orders, failing runs and commits.

- **D1 — overview, modules/{module_id}, files and files?path: met.** `ArchitectureQueries`, `QueryResult`, `FileInventory`, `FileInventorySource`, `OwningModule` and `RoutePrecedence` integration; `ArchitectureQueriesOverviewTest`; order `test-first`, failing at base `820d9a5c` (`maven-2026-12-16-083341.log`, compile failure: no `ArchitectureQueries`); commit `bcfaaaef`.
- **D2 — graph and neighbours/{module_id}: met.** `ModuleGraph` edges with `resolverIds`, topological layers, neighbours, empty-graph indeterminate rule and closed not-found; `ArchitectureQueriesGraphTest`; order `test-first`, failing at `820d9a5c` (same log); commit `0e94c9fb`.
- **D3 — files/{+path}/neighbours: met.** `FileNeighbours` pairing for Maven and Gradle, tracked listing evidence, module descriptor, adjacent modules and unattributed outcome; `ArchitectureQueriesFileNeighboursTest`; order `test-first`, failing at `820d9a5c` (same log); commit `b4e73b83`.
- **D4 — impact, drift and query documentation: met.** `ImpactClosure`, `DriftReport`, query docs in `core-discovery.adoc`, ADRs `core-discovery/009` and `010`, condensed `03-module-discovery.adoc`, watch and Traceability updates; `ArchitectureQueriesImpactDriftTest`; order `test-first`, failing at `820d9a5c` (same log); commit `d0f4a31c`.
- **D5 — owning-module lookup refuses repository-escaping paths: met.** Shared `PathAttributionMerge.isRepositoryRelative` policy for claims, attribution lookup and `OwningModule.owner`; absolute spellings including `/`, `///` and `\` normalize with their leading slash and are refused; interior `//` and case variants stated as kept; `PathAttributionMergeTest` and `DeriveVerificationTest`; order `test-first`, failing at `e45cef0ac` (`maven-2026-12-16-090920.log`, `maven-2026-12-16-091030.log`); commit `653c0a8c`.
- **D6 — write-path text, command order and widening: met on content.** Corrected `core-discovery.adoc` and Javadoc statements; documented and pinned `DeriveVerification.COMMAND_ORDER`; widening and NONE-route tests; `DeriveVerificationTest`; order `test-first` where asserted (failing at `e45cef0ac`, `maven-2026-12-16-091030.log`, compile failure because `COMMAND_ORDER` was private at main), documentation clause `order: none`; the two pinning tests assert behaviour already present at `origin/main` and are backed by branch-removal mutations `maven-2026-12-16-103551.log` and `maven-2026-12-16-103642.log`; commit `86a3ff40`.
- **D7 — deterministic route precedence tests: met.** Insertion-ordered fixtures, literal expected claims, `DeclarativeBuildSystemAxisBTest.callsTheSharedRoutePrecedenceRule`; order `mutation-after`; three one-line production mutations at `86a3ff40` failed deterministically and were reverted: first-wins `maven-2026-12-16-084823.log` (7 failures), last-wins `maven-2026-12-16-085123.log` (7 failures), first-of-equal-length `maven-2026-12-16-085321.log` (6 failures); no production file changed in the deliverable; commit `23c35f62`.
- **D8 — architecture enrichment file: met.** Closed `enriched.schema.json` with required `format_version`, stable `module_path` and `responsibility`; `EnrichmentFile` with schema-derived validation, secure no-follow read, typed refusals including `subject_mismatch`, and typed `enrichmentRefusal` in `ModuleAnswer`; `EnrichmentFileTest` and `ArchitectureQueriesOverviewTest`; order `test-first`, failing at `e45cef0ac` (`maven-2026-12-16-091107.log`, compile failure: no `EnrichmentFile`/`ArchitectureQueries`); commit `c4d0b2f1`.

Per-head gates: initial `verify` / `verify -Pcoverage` / `verify -Pintegration-tests -pl pm-core -am` green at `2ae6c061` (`maven-2026-12-16-094254.log`, `maven-2026-12-16-095954.log`, `maven-2026-12-16-101531.log`); `verify` green at `08b93399` (`maven-2026-12-16-110638.log`); post-review `verify` green at `a677900` (18884 tests, `maven-2026-12-16-130419.log`) and at `d238c1f9` (18910 tests, `maven-2026-12-17-035651.log`); `clean verify` at `4fc08c8e5` green (19243 tests, `maven-2026-12-17-052222.log`), and final `verify` at `675af9583` green (19262 tests, `maven-2026-12-17-053952.log`). Review-cycle targeted runs passed at `d238c1f9` (424 tests, `maven-2026-12-17-032030.log`), after main merge at `6cce18b00` (426 tests, `maven-2026-12-17-043834.log`), after the required-member fix at `1bc15788d` (302 tests, `maven-2026-12-17-044114.log`).

Surface delta: the plan's Expected Surface declared `core/domain/` as read-through only; the review-driven applicability metadata was added in `core/domain/EdgeDerivationAxis.java`, `MarkdownCrossRefResolver.java` and `ProjectScriptEdgeResolver.java`, and `04-setup-state-machine.adoc` gained a sentence documenting the `module_path` binding. All other touched files are inside the declared surface or shared bookkeeping.

## 2. Personas and skills

- `persona-implementer` for all eight deliverables; `persona-code-reviewer` for all four self-review rounds and for triaging every CodeRabbit, review-body and Sonar finding; `persona-documenter` for the specification, ADRs and developer guides.
- Skills read at start (R20): `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`; `pm-documents:ref-asciidoc` for D4/D6/D8 documentation. No new domain skill beyond the declared skills.

## 3. Hypotheses

- `OBSERVED` claims about the absence of `ArchitectureQueries`, `QueryResult`, `FileInventory`, `ModuleGraph`, `FileNeighbours`, `ImpactClosure` and `DriftReport` at base and the existing `OwningModule`/`PathAttributionMerge`/`DeriveVerification` state were confirmed before D1–D8 implementation; the failing-base runs at `820d9a5c` and `e45cef0ac` are recorded above.
- `OBSERVED` claims about the enrichment schema and reader being absent on base were confirmed; the schema and reader are new in D8.

## 4. Findings

- Self-review (4 read-only rounds; operator approved round 4 after the three-round limit): fixed unknown-edges adjacency for resolver scope, drift `job_facts` as indeterminate, Gradle reverse integration-test guard, seed exclusion from reverse dependents, provenance assertions, additive active domains, `marshall-plugin`/`project-script` resolver applicability metadata, and stale watch references. Open self-review item carried as `budget-exhausted`: the D6 widening/NONE tests assert behaviour already present at `origin/main`; the recorded branch-removal mutations (`maven-2026-12-16-103551.log`, `maven-2026-12-16-103642.log`) are the evidence for those branches, while the base failing run for D6 was the class-level compile failure at `e45cef0ac`.
- CodeRabbit qualifying review on `a677900` (2026-12-16T20:50:01Z, after quota refusals and recorded waits): all 11 inline threads and the review-body architecture/nitpick/outside-diff findings handled in `d238c1f9` — shared `EdgeDerivationAxis` applicability metadata, project-script/impact partial-graph indeterminate checks, stable `module_path` enrichment subject binding, measured/omitted tier-0 exclusion counters, schema-derived validation lists, secure no-follow enrichment read, tracked-file pairing and whole-tree test recognition, parameterized refusal spellings, and absolute-spelling preservation. Follow-up required-member type validation fixed in `1bc15788d`; every thread replied to and resolved.
- Main advanced during the run twice; `origin/main` was merged in `6cce18b00` with the `ConfigFileKindPinTest` pin recomputed for the merged schema population (COUNT 72, PIN `20467a0ce17fedaf55fd1c09b76951895cf39e2eae690b2f940119d998bc7055`), and again cleanly in `675af9583` after a further main commit.
- Sonar at `1bc15788d` reported 8 open issues; all cleared in `4fc08c8e5` (S1192 literal constants, S2589 nullable parameter annotation, S4165 validation without reassignment, S135 loop refactor) and the merge-head read is 0 confirmed open issues with quality gate `ok`.
- Merge queue: enqueued at position 1 with the queue precondition active; `wait-for-queue-settle` settled `merged` after 575 s (merge-group run `49987487787` concluded success) at merge commit `ab102e91ff829d26f5fa236dacc0801086b0a57c`.

## 5. Reviewers

- **coderabbit** (required): qualifying `COMMENTED` review on record from 2026-12-16T20:50:01Z on `a677900`, after quota waits and an escalated trigger; findings handled as above with follow-up in `1bc15788d`. Final `review-gate --required-reviewer coderabbit` at `675af9583` reported `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0` (`all_handled`).
- **sourcery** (optional): refused on its per-PR diff-size quota (pull request larger than 150,000 diff characters); optional and non-gating.

## 6. Operator questions

1. At the three-round self-review limit, the question tool asked whether to continue one more self-review round; options were "Continue one more round (Recommended)" and "Proceed with budget-exhausted", and the operator selected "Continue one more round (Recommended)". Round 4 left only the recorded D6 evidence limitation open, recorded as `self-review: budget-exhausted`. No other operator questions were asked.

## 7. Rule check

- Standing rules read revision **s4 (2026-12-14)**; applicable: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20; R12 not needed (no new log record).
- `guard: none on this harness (unenforced)`; `spec_source: ledger_worktree`; `executor-skew: match` (executor `0.1.2266`, lane `0.1.2266` at setup and landing resolve); `executor_in_worktree: present` at setup/build time (the landing-time resolve after worktree removal reports `absent` / `worktree_not_created`); `build_server: disabled`.
- Self-reported shell deviations, not source changes: earlier in the run shell `cp`/`rm`/`mkdir` were used in the base tree (recorded in prior progress), and this session used shell output redirection to `.plan/temp` for long CI comment bodies, shell `cat`/`grep`/`ps`/`pgrep`/`kill` for diagnostics and stopping a stale background build; no source file was edited outside the worktree or through shell file operations. All builds ran through the resolved Maven executor with `--timeout 2400` when needed; a first post-review `verify` at `1bc15788d` failed on stale `target/classes` after the main merge (`CorpusSchemaResourcesTest`), the `clean verify` at `4fc08c8e5` passed, and the final `verify` at `675af9583` passed (19262 tests, `maven-2026-12-17-053952.log`).

## 8. Build server

- Preflight: `build_server: disabled` (project not registered); every build resolved `in_process_fallback` with reason `disabled`, mechanism `in_process_fallback`. No daemon long-poll submission and no launch-fault retry. Builds included targeted `pm-core` runs, full `verify` runs, the `clean verify` at `4fc08c8e5` (`maven-2026-12-17-052222.log`), and the final `verify` at `675af9583` (`maven-2026-12-17-053952.log`).

## 9. Residue

- Open self-review item B6 (D6 evidence strength): the widening and NONE-route tests pin behaviour already present at `origin/main`; branch-removal mutations are recorded at `maven-2026-12-16-103551.log` and `maven-2026-12-16-103642.log`. It is a record of evidence, not an unimplemented deliverable.
- The work package `domain-extensions-and-architecture` deliberately remains `open`: task 3's outside-owed remainder (discovery job registration/lazy start and write-path call in `plan-marshall-mcp`) remains in `doc/plans/domain-extensions-and-architecture.adoc`, and the README row was kept. The plan merged as `ab102e91ff829d26f5fa236dacc0801086b0a57c`; the worktree was removed, local and remote feature refs were pruned, and the main checkout was switched and pulled to `ab102e91ff829d26f5fa236dacc0801086b0a57c`.
