# PLAN-CL-26: The runtime's metrics

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: runtime-metrics (tasks 2 to 5, and the registry seam of task 1)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-26-runtime-metrics.md` and is queued as one row file, `queue/PLAN-CL-26.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20. (R10: every claim is proved by a test that fails first; R16: `pm-runtime` code; R14: the metrics rows are a durable `core.store` protocol.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-metrics.adoc` (new), `pm-core/doc/developer/core-config.adoc` and `pm-core/doc/developer/core-store.adoc` (the typed `wait` row); ADR directory `pm-runtime/doc/adr/runtime-metrics/` (new); layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-logging` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Give the runtime the closed catalogue of figures the operator reads and the place each is recorded. `pm-runtime` records into a registry behind a seam in `pm-core` that names no library type; the figures are the wait kinds, the work in flight, the stores' sizes, the models' hourly windows and the snapshot the operator's status reads. A figure that cannot be measured is `unavailable`, never `0`. The Micrometer adapter behind the seam is the server's (operator decision 2026-11-30, predecessor owner register E30: "Remove micrometer from the library here (It is a dependency for the server)"), so this plan builds the seam, the catalogue, the recording and the snapshot in plain Java and the assembly adapts the registry.

## Provenance

- PLAN-V2-42 D1 and D6 ("Implements ..." and the package's closing statement): dropped, statements.
- PLAN-V2-42 D2 (the registry and the catalogue; package task 1): deliverables 1 and 2, narrowed to the seam, the catalogue and the semantics; the Micrometer adapter is the server's (E30, 2026-11-30). The OpenMetrics exposition is dropped (L-86). `work.waits` with its 13-value `kind` is added by the orchestrator's carry.
- PLAN-V2-42 D3 (recording; package task 2): deliverable 3, with the port of the machine-store figure that PLAN-CL-29 implements (Operator (2026-12-11, grilling pass 2, H5)).
- PLAN-V2-42 D4 (the models' hourly windows; package task 3): deliverable 4. The usage-aggregate row it reads is built by PLAN-CL-31; it reads through the port `UsageRows` that this plan declares in `pm-core` (`core.spi`), which PLAN-CL-31 D2 implements in its `pm-core` store (PLAN-CL-31 builds on this plan; Orchestrator (2026-12-11, grilling pass and grilling pass 2)).
- PLAN-V2-42 D5 (the snapshot and the changed-figure feed; package tasks 4 and 5): deliverable 5, logic only.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The registry seam (tests first, R10).** `MetricsRegistry` in `pm-core/.../core/config` (or `core/service`, settled at outline): a port for counters, gauges and timers with closed tag sets, naming no Micrometer type; an in-memory implementation for tests and for the runtime until the adapter exists; a figure that is not measured reads `unavailable` and never `0`. One ADR records the seam and that the adapter is the server's. Done when: a gauge never set reads `unavailable`; a counter increments atomically under concurrent callers; a tag outside the figure's closed set is refused; `pm-core` still declares no dependency beyond the six the repository allows; each fails at `820d9a5c`, where no registry exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The closed catalogue (tests first, R10).** `MetricCatalogue`: every figure with its name, kind, unit, closed tag sets and owner, including `work.waits` whose `kind` is exactly the 13 wait reasons of `metrics.schema.json` (`build`, `git`, `ci`, `model_job`, `review_bot_window`, `operator_wait`, `paused`, `merge_queue`, `merge_mutex`, `server_retry`, `provider_rate_limit`, `prerequisite`, `integrity_hold`). A wait registered without a reason is refused. Done when: a test derives the 13 values from the schema at run time and equals the enum (R15 item 4 shape); a figure outside the catalogue is refused; a wait without a reason is refused; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Recording where things happen, and the typed `wait` row (tests first, R10, R14, R16).** (a) The `wait` row is typed in `pm-core`: `MetricsCodec` reads and writes it strictly with the members of `metrics.schema.json` `waitRow` (`kind`, `phase`, `wait_reason` of the 13 reasons, `deliberate`, `duration_ms`, `started_at`) instead of keeping it as raw text (`MetricsCodec.java:50-51`), as a typed record beside `MetricsRow` (name at outline) that `MetricsStore` appends inside a scope transaction; `metrics.schema.json` is read, not changed. (b) The waits whose owners are in `pm-runtime` — `build`, `model_job`, `merge_mutex`, `server_retry` and `paused` — open a wait slice when they begin and append one `wait` row when they end; the `pm-workflow` waits (`operator_wait`, `ci`, `prerequisite`, `merge_queue`) are PLAN-CL-23 deliverable 5's, which writes them through this typed row. (c) The recording call at each owner: wait slices at their open and close (into the registry's `work.waits` and as the `wait` row of (b)), jobs and workers in flight, queue depth, drain, the stores' sizes; gauges are set from the recovered state at start, so a restart does not reset a figure the store can give. The figure `runtime.disk.machine_store` is set from the measurement the sweep of PLAN-CL-29 takes, through the port `MachineStoreSize` this plan declares in `pm-runtime/.../runtime/metrics` (the module of PLAN-CL-29's `DiskUse`), which PLAN-CL-29 D3 implements; until it lands the figure is `unavailable`, shown by a test over an EasyMock double of the port. The figures whose label is a hold or a pause need the stores of PLAN-CL-14 and read `unavailable` until then. Done when: a `wait` row round-trips through the typed codec and a row with a reason outside the 13 or a missing member is refused with the member named (at `820d9a5c` it is kept as raw text); each of the five `pm-runtime` waits, begun and ended in a fixture, appends exactly one `wait` row with its reason, `started_at` and duration, and a wait still open appends none; each recording point sets its figure once per event (a fixture per owner); the gauges after a restart equal those before; the machine-store figure carries the size and the instant the port answers and is `unavailable` when the port answers none; a figure whose owner has not landed is `unavailable` and listed as not built. A log record only where a deliverable needs one (R12).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The models' hourly windows (tests first, R10).** `ModelWindows` fills, per model and harness, the hourly windows of tokens and calls from the metrics rows of the machine, through a read port (`UsageRows`, declared here in `pm-core` `core.spi`, because PLAN-CL-31 D2's row store that implements it is in `pm-core` and `pm-core` has no dependency on another module of the product) that PLAN-CL-31 D2's row store implements; a window with no row is `unavailable` when the rows could not be read and an explicit zero only when they were read and none matched. Done when: a fixture of rows across three hours fills three windows; a deleted source (a plan removed by the cleanup) leaves the figures unchanged because the row stays; an unreadable store yields `unavailable`; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The snapshot and the changed-figure feed (tests first, R10).** `MetricsSnapshot` is every figure of the catalogue at one instant, and `MetricsChanges` yields, at most once per metrics event interval (one second, `MetricsEventInterval`, the compiled constant this plan creates and owns in `pm-core`; PLAN-CL-23 reads it), the figures that changed since the last; the first call after a reconnect yields the snapshot. Done when: `MetricsEventInterval` is one second, pinned by a test against the specification value; a burst of changes inside one interval yields one change set with the latest values; an interval without change yields none; the snapshot lists every figure of the catalogue; each fails at `820d9a5c`. The documentation of the package goes with it: the guide, the condensed specification section of Runtime Metrics, the Traceability rows, and the package file narrowed to what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a figure whose owner has not landed is listed as not built.

## Standing Constraints

- **Out of scope:** the Micrometer adapter and any dependency (below); the OpenMetrics exposition (L-86, dropped); the `wait` rows of the `pm-workflow` waits (`operator_wait`, `ci`, `prerequisite`, `merge_queue`; PLAN-CL-23 deliverable 5); the persisted usage-aggregate row and its store (PLAN-CL-31); the machine-store measurement (PLAN-CL-29); the pause and hold stores (PLAN-CL-14, PLAN-CL-17).
- **Owed outside:** the `MeterRegistry` bean and the Micrometer adapter behind the seam (`quarkus-micrometer` in `pm-mcp-server` of `plan-marshall/plan-marshall-mcp`), the status resource and the `system.metrics` event on the runtime stream, and the figures' rendering in the clients.
- **Settled (no R07 ask):** this repository carries no Micrometer dependency, type or binder (operator, 2026-11-30, "Remove micrometer from the library here (It is a dependency for the server)"). The specification's `MeterRegistry` wording in `doc/specification/runtime-lifecycle/03-runtime-metrics.adoc` is corrected by this plan to name the plain-Java seam, with the Micrometer registry as the assembly's adapter. This plan builds the seam only (confirmed, Orchestrator (2026-12-11, grilling pass)).
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass 2): the port `UsageRows` is declared in `pm-core` (`core.spi`), not in `runtime.metrics`, because PLAN-CL-31's implementing store is in `pm-core`, which may not depend on `pm-runtime`.
- Operator (2026-12-11, grilling pass 2, H5): this plan also declares the port of the `runtime.disk.machine_store` figure (`MachineStoreSize`, in `pm-runtime` `runtime.metrics`, the module of PLAN-CL-29's measurement); PLAN-CL-29 implements it and follows this plan.
- Operator (2026-12-11, grilling pass 3, I7): deliverable 3 also types the `wait` row in `MetricsCodec`/`MetricsRow` and records the waits whose owners are in `pm-runtime` (`build`, `model_job`, `merge_mutex`, `server_retry`, `paused`); the `pm-workflow` waits are PLAN-CL-23 deliverable 5's, which follows this plan.
- Operator (2026-12-11, grilling pass 3, I18): this plan owns `MetricsEventInterval.java` (new); PLAN-CL-23 reads it.
- **ADR rule (R11):** the next free number in `pm-runtime/doc/adr/runtime-metrics/` (new directory, `001`) and in `pm-core/doc/adr/core-config/` at outline time, renumbered against `origin/main` before finalize.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. Shipped `.properties` and `.schema.json` files stay byte-stable (`metrics.schema.json` is read, not changed).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: the root `pom.xml` has no Micrometer dependency, and the allowed-dependency list of `CLAUDE.md` does not name it.
- OBSERVED: `metrics.schema.json:123` lists the 13 wait reasons; no Java enum or registration of wait reasons exists in `pm-core`, `pm-runtime` or `pm-workflow` main (only `PauseSlices` in `runtime/start` touches wait slices).
- OBSERVED: `doc/specification/timeouts/02-runtime-leases-operator-web.adoc:122-123` fixes the metrics event interval at one second and one `tokens.changed` per scope per second; `doc/implementation-watch/job-runtime.adoc:89` and `:162` hold PM-WATCH-JOB-5 and PM-WATCH-JOB-30.
- OBSERVED: `MetricsCodec` types only the `task` and `worker_idle` rows and keeps a `wait` row as the raw JSON text it was read with (`MetricsCodec.java:50-51`); `MetricsStore.append` takes a scope transaction and a `MetricsRow` or a `WorkerIdleRow` (`MetricsStore.java:80`, `:113`).
- OBSERVED: `UsageAggregate` is a type of `pm-core` store that is never persisted (ADR 030); no row record or store of the usage aggregate exists at `820d9a5c`.
- HYPOTHESIS: the seam belongs in `pm-core` beside `LimitProperties` in the `config` package — verify-at-outline; the position does not change the file set beyond the package.
- HYPOTHESIS: the recording owners are `JobRunner`, the worker pool, the queue and the drain of `pm-runtime` — verify-first by listing the classes that open and close a wait or a job.
- Verify-first clause: the outline reads the specification, the schema and the owners at the head of `main` before it scopes; a refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/config/MetricsRegistry.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/config/InMemoryMetricsRegistry.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/config/MetricsEventInterval.java` (new; owned by this plan, read by PLAN-CL-23)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/MetricsCodec.java` (the typed `wait` row)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/MetricsRow.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/MetricsStore.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/WaitRow.java` (new, name at outline)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/MetricsStoreTest.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/MetricsCodecTest.java` (new or extended at outline)
- OBSERVED: `pm-core/doc/developer/core-store.adoc` (the metrics store's `wait` row)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/config/MetricsRegistryTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MetricCatalogue.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/WaitKind.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MetricsRecorder.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/ModelWindows.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/UsageRows.java` (new; the port PLAN-CL-31 D2 implements)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MachineStoreSize.java` (new; the port PLAN-CL-29 D3 implements)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MetricsSnapshot.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MetricsChanges.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/package-info.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/metrics/MetricCatalogueTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/metrics/WaitKindSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/metrics/MetricsRecorderTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/metrics/ModelWindowsTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/metrics/MetricsChangesTest.java` (new)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/generators/RuntimeGenerators.java` [append]
- HYPOTHESIS: `pm-runtime/doc/developer/runtime-metrics.adoc` (new)
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-metrics/001-the-registry-is-a-port-of-the-core.adoc` (new)
- OBSERVED: `pm-runtime/README.adoc`
- OBSERVED: `doc/specification/runtime-lifecycle/03-runtime-metrics.adoc`
- OBSERVED: `doc/implementation-watch/job-runtime.adoc`
- OBSERVED: `doc/plans/runtime-metrics.adoc`
- OBSERVED: `doc/LogMessages.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `pom.xml` and every module POM (no dependency is added), `PauseSlices.java` (read through its public API unless the outline finds the wait slice recorded there), `doc/plans/README.adoc`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (the Micrometer adapter is owed to plan-marshall-mcp, R24).
- The held and paused figures need PLAN-CL-14; the models' windows need PLAN-CL-31's row store (the port `UsageRows` is declared here in `pm-core` `core.spi`, its implementation is PLAN-CL-31 D2, which follows this plan by its dependency list); the machine-store figure needs PLAN-CL-29's measurement (the port `MachineStoreSize` is declared here in `runtime.metrics`, its implementation is PLAN-CL-29 D3, which follows this plan by its dependency list). None blocks the plan: each figure reads `unavailable` until its owner lands.
- PLAN-CL-23 follows this plan: it reads `MetricsEventInterval.java` (created here) and writes the `pm-workflow` waits through the typed `wait` row of deliverable 3. PLAN-CL-21 reads the `wait` rows when present. Overlaps with PLAN-CL-27 and PLAN-CL-29 in `RuntimeLogMessages.java` and `RuntimeGenerators.java` (append-shaped).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-26-runtime-metrics.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
