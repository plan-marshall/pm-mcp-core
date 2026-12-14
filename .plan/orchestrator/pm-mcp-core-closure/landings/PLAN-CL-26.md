# Landing Analysis: PLAN-CL-26 — The runtime's metrics

epic: pm-mcp-core-closure
workstream: WS-05
pr: #892 (merge commit `08ffaca61`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message `rb-cl-26-runtime-metrics-001.md` (revision 0)
> after the claims were checked against git, the CI abstraction and the merged files. `review-gate`: 0 unresolved threads,
> 0 body findings, `merge_allowed: true`. `landing-check`: declared 42 / realized 55 changed entries, `expansion_detected`.
> The lane's facts carry `total_tokens` and `plugin_version` as `unknown`, so `complete` is not claimed; the green builds, the
> Sonar figure (0 open, gate ok) and the CodeRabbit state were not re-measured here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1, D2, D4, D5 — registry seam, catalogue, models' windows, statements | shipped | present at the merge commit; the registry seam names no library type; `WaitReason` has 13 values with schema parity; `UsageRows` in `core.spi`, `MachineStoreSize` in `runtime.metrics`. |
| D2 — catalogue "every figure" | shipped, with a gap | 20 figures catalogued, the spec table has 22; `runtime.version` and `runtime.started_at` are owed outside (lane §9). |
| D3 — recording and the typed `wait` row | shipped by form, with a defect | the typed row and the recorder exist; no production class calls the recorder; the restart clause is tested against a caller-supplied snapshot (L1-3, L3-1). The lane says so in §1 (a), (b) and §3, and still writes "all five are fully met". |

Surface delta: 42 declared, 36 changed as declared, 5 declared and untouched (`MetricsRow.java`, `MetricsCodecTest.java` (extended
as `MetricsStoreTest`), `RuntimeLogMessages.java`, `RuntimeGenerators.java`, `doc/log-messages/pm-runtime.adoc`; no `LogRecord`
was added, which is true), 18 added (config types `MetricKind`, `MetricTag`, `MetricDefinition`, `MetricValue`, `UsageRow`; tests
`CoreDependencySetTest`, `MetricsEventIntervalTest`; ADRs `core-config/011`, `core-spi/023`, `core-store/107`, `108`,
`runtime-metrics/002`; docs). No `pom.xml` changed. **`ProjectRecovery.java`: CL-26 changed 0 lines** (re-read: it is not in the
merge diff); the declared overlap with PLAN-CL-90 was a declaration, not an edit.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), no build, no test run. The orchestrator re-read at `08ffaca61`: that
`ProjectRecovery.java` is not in the diff, that no production class outside `pm-runtime/metrics` and `UsageRow` names the recorder,
the catalogue, the changes feed or the windows, `MetricsRecorder.restore` / `restoreGauges`, the `restartEqualsBefore` test, and the
lane's own disclosure in §1, §3 and §9. Points not re-read are the leaf's and are marked.

- **Verdict:** layer 1 — 1 major, 2 minor, 1 info; layer 2 — 3 minor, 1 info; layer 3 — 1 major (the same gap as L1-3), 9 minor,
  3 info. No blocker.

### Layer 1 — Specified

- **L1-3 (major, re-read, disclosed):** the recording the spec calls "where things happen" has no production caller:
  `MetricsRecorder`, `MetricCatalogue`, `MetricsChanges` and `ModelWindows` are used only inside their package (the lane: no class
  at the head opens or closes a wait). **Placed:** PLAN-CL-23 deliverable 6.
- **L1-1 (minor, leaf):** 20 of 22 figures; `MetricCatalogueTest:56` pins 20 as the spec's figures.
- **L1-2 (minor, leaf):** `runtime.cpu`, `runtime.memory.heap` and `runtime.memory.resident` have the start sequence as owner; the
  spec reads them from the process at a snapshot.
- **L1-4 (info, leaf):** `models.errors` and `models.retries` are catalogued and never filled (`ModelWindows.java:125-128`); the
  lane's not-built list does not name them (PR body unverified).

### Layer 2 — Implemented

- All cited test classes, nested names, ADR numbers (contiguous, no duplicates), the Traceability `PM-ARCH-9` block, the guide, the
  package-info files and the spec section are present (leaf).
- **L2-1 (minor, leaf):** no test validates a written wait row against `metrics.schema.json`; `MetricsSchemaParityTest` has no wait case.
- **L2-2 (minor, leaf):** the three-argument `MetricsCodec.Document` constructor (`:147`) is a kept convenience; the project says no
  compatibility shims.
- **L2-3 (minor, leaf):** `CoreDependencySetTest` pins the POM's current 14 artifacts, not the spec's "six allowed".
- **L2-4 (info, leaf):** the lane's "fails at the base" is a whole module that does not compile.

### Layer 3 — Correct

- **L3-1 (major, re-read, disclosed):** `restartEqualsBefore` captures the snapshot from the "before" registry and hands it to
  `restoreGauges`, so it proves the copy, not a recovery: no code reads a recovered store, and `restore()` rebuilds only the wait
  counts. **Placed:** PLAN-CL-23 deliverable 6.
- **L3-2 (minor, re-read):** `restore()` is not idempotent (`registry.increment`), and an empty store leaves `work.waits`
  `unavailable`, against D4's explicit zero. Settled in deliverable 6.
- **L3-3 / L3-4 (minor, leaf):** a wait under 1 ms appends no row and counts nothing (`PauseSlices.derive` truncates);
  `WaitHandle.end` throws when the clock steps back and the wait is lost. Settled in deliverable 6.
- **L3-5 (minor, leaf, acknowledged):** the counter is incremented before the caller's commit; the lane owes a commit-outcome
  seam to the store layer.
- **L3-6 to L3-9 (minor, leaf):** `ModelWindows.fill` is not atomic; `derive` swallows `StoreRefusal | UncheckedIOException` with no
  log; `MetricsChanges.drain` mutes on a backward clock step and is not thread-safe, and a placeholder entry vanishes without a
  change.
- **L3-10 to L3-13 (minor/info, leaf):** the codec refuses undeclared reasons and a `deliberate` that differs from the reason's
  (fail-closed); `recordTimer` keeps a bare sum; the interval pin is a substring check; the registry's strict checks hold.

## Leftovers

Placed on the operator's standing rule of 2026-12-13: L1-3 and L3-1 are PLAN-CL-23 deliverable 6 (six deliverables, WS-05; one
design decision owed at its outline: one writer of a wait row, recorder or `WaitSlices`; recommendation `WaitSlices`, ~60%); the
three minors it makes live (L3-2, L3-3, L3-4) travel with it. The other minors stay in this record. The lane's §9 residue is owed
outside: the per-wait retention in `SleepSpanObserver`, the commit-outcome seam on `ScopeTransaction`, `runtime.version`,
`runtime.started_at`, the status resource, the `system.metrics` event, the Micrometer adapter and the clients' rendering.
