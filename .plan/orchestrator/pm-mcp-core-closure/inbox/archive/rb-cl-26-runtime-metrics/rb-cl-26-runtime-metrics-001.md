envelope_version=1
sender_type=plan
sender_id=rb-cl-26-runtime-metrics
epic=pm-mcp-core-closure
kind=landing
created=2026-12-13T15:58:26Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-26-runtime-metrics
epic=pm-mcp-core-closure
pr=#892
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-CL-26 — the runtime's metrics: landing

Standing rules: **s2 (2026-12-11)**, read in full at setup; rules that apply: R02, R03, R04, R06, R07, R08, R10, R11, R12,
R13, R14, R16, R18, R19, R20. Merged as `08ffaca61efefdf2fbfc267ad9ac3dbb5a63ef88` (PR #892, merge queue, one
merge-group run green). Base at setup `5893ee879…` (48 commits after the spec's staging read `820d9a5c`); `main` moved
twice during the run (`d4220884c`, `1a46e55e9`) and was merged into the branch each time before the enqueue.

## 1. Deliverables

All five are fully met; two clauses are **met by form** and named as such (a) and (b) below. Every order is `test-first`:
the test was written and run against the worktree base before the fix, and the failing output was recorded under
`.plan/local/plans/NO_PLAN/build-results/`.

**D1 — the registry seam.** `MetricsRegistry`, `InMemoryMetricsRegistry`, `MetricKind`, `MetricTag`, `MetricDefinition`,
`MetricValue` in `core.config`; ADR `core-config/011`.
- gauge never set reads `unavailable` — `MetricsRegistryTest.Unavailable.neverSet` — test-first, met; failing run `679e3df82`, `pm-core/maven-2026-12-13-085537.log`; commit `334d067d2`.
- a counter increments atomically under concurrent callers — `MetricsRegistryTest.Atomicity.concurrentIncrements` — test-first, met; same failing run; commit `334d067d2`.
- a tag outside the figure's closed set is refused — `MetricsRegistryTest.Refusals.{unknownLabel,undeclaredLabelValue}` — test-first, met; same failing run; commit `334d067d2`, the closed *values* added in `0563214da` and enforced before the addition in `8c90ed506`.
- `pm-core` declares no dependency beyond the allowed set — `CoreDependencySetTest.{closedDependencySet,noMetricsLibrary}` — test-first, met; same failing run; commit `334d067d2`.
- each fails at the base — test-first, met; the base is `5893ee879` (the spec's `820d9a5c` plus 48 merged commits), where none of the types exists.

**D2 — the catalogue and the one enum of the reasons.** `WaitReason`, `MetricCatalogue`; ADRs `core-store/107`,
`runtime-metrics/001`.
- the 13 reasons derived from the schema at run time, equal to the enum (order included) — `WaitReasonSchemaParityTest.parityWithTheSchema` — test-first, met; failing run `daf96ea13`, `pm-core,pm-runtime/maven-2026-12-13-085858.log`; commits `82ef2e70a`, `70ae09800`.
- a figure outside the catalogue is refused — `MetricCatalogueTest.Refusals.unknownFigure` — test-first, met; failing run `daf96ea13`, `pm-runtime/maven-2026-12-13-085925.log`; commit `82ef2e70a`.
- a wait without a reason is refused (missing label and an undeclared reason value) — `MetricCatalogueTest.Refusals.{waitWithoutReason,undeclaredWaitReason}`, `MetricsRegistryTest.Refusals.missingRequiredLabel` — test-first, met; same failing runs; commits `82ef2e70a`, `0563214da`.

**D3 — recording and the typed `wait` row.** `WaitRow`, `MetricsCodec`, `MetricsStore`, `PauseSlices`/`SleepSpan` moved
to `core.store`, `MetricsRecorder`, `MachineStoreSize`; ADRs `core-store/108`, `core-spi/023`.
- a `wait` row round-trips; an undeclared reason and a missing member are refused with the member named — `MetricsStoreTest.TypedWaitRow.{roundTrip,refusesAnUndeclaredReason,refusesAMissingMember,refusesAWrongDeliberation}` — test-first, met; failing run `29567348c`, `pm-core/maven-2026-12-13-090732.log`; commits `f8d8dca87`, `0563214da`.
- `build`, `model_job` and `git` each append exactly one row with reason, start and duration — `MetricsRecorderTest.Waits.oneRowPerInterval` (`@EnumSource` over the three) — test-first, met; failing run `29567348c`, `pm-runtime/maven-2026-12-13-090752.log`; commits `f8d8dca87`, `0563214da`.
- a crossed sleep span appends its `paused` slice beside the wait's own rows — `MetricsRecorderTest.Waits.pausedSliceBesideItsOwn` — test-first, met; same failing run; commit `f8d8dca87`.
- a wait still open appends none and ends at most once — `MetricsRecorderTest.Waits.openWaitAppendsNone` — test-first, met; same failing run.
- `PauseSlicesTest` passes unchanged in substance at the new place — `PauseSlicesTest` (moved) — test-first, met; failing run `29567348c`, `pm-core/maven-2026-12-13-090732.log`.
- each recording point sets its figure once per event — `MetricsRecorderTest.Figures.oneFigurePerOwner`, `MachineStore.*` — test-first, met; same failing run.
- the machine-store figure carries the size and the instant, `unavailable` when the port answers none — `MetricsRecorderTest.MachineStore.{measured,unavailable}` — test-first, met; same failing run.
- **(a) the gauges after a restart equal those before — `MetricsRecorderTest.Waits.restartEqualsBefore` — test-first, met by form:** the recovered state is a `MetricsSnapshot` the caller supplies, because no durable gauge source exists in this repository yet; the code path (`restoreGauges`) is real and the test fails if it is a no-op.
- **(b) a figure whose owner has not landed is `unavailable` and listed as not built — `MetricsRecorderTest.Figures.ownerNotLanded` — met by form:** the "listed" half is this landing and the PR body; the seven figures without a recording call are named there, the held and paused figures and `runtime.disk.machine_store` are named as waiting for their owners.
- no `LogRecord` was added (R12): the holders and their listings are untouched.

**D4 — the models' windows.** `ModelWindows`, `UsageRows`, `UsageRow`; ADR `core-spi/023`.
- three hours of `task` rows fill three hourly windows per model and role — `ModelWindowsTest.Hourly.threeHourlyWindows` — test-first, met; failing run `0603491a6`, `pm-runtime/maven-2026-12-13-091641.log`; commits `63a11ecea`, `4e04d4155`.
- a deleted source leaves `today` and `7d` unchanged (calls and tokens) — `ModelWindowsTest.DeletedSource.keepsTodayAndSevenDays` — test-first, met; same failing run.
- an unreadable store yields `unavailable` — `ModelWindowsTest.Unreadable.unavailable` — test-first, met; same failing run.
- a window read with no matching row is an explicit zero, except where the cleanup deleted the hourly detail (that hour stays `unavailable`), and a floor total is `unavailable` — `ModelWindowsTest.DeletedSource.{explicitZero,deletedHourlyDetailIsUnavailable,floorTotalIsUnavailable,skipsABlankModel}` — test-first (added with the review rounds), met; failing run `7c6a0a996` + the review-round evidence in `8c90ed506`.

**D5 — the snapshot, the interval and the feed.** `MetricsEventInterval`, `MetricsSnapshot`, `MetricsChanges`; ADRs
`runtime-metrics/002`; the guide, the specification section, the Traceability rows and the package file.
- `MetricsEventInterval` is one second, pinned to the specification at run time — `MetricsEventIntervalTest.{oneSecond,fixedConstant,noSubSecondChoice}` — test-first, met; failing run `eac24c01a`, `pm-core/maven-2026-12-13-091945.log`; commit `25b20a39a`.
- a burst inside one interval yields one set with the latest values — `MetricsChangesTest.Changes.burst` — test-first, met; failing run `eac24c01a`, `pm-runtime/maven-2026-12-13-092006.log`.
- an interval without change yields none (also for a re-recorded unchanged value) — `MetricsChangesTest.Changes.{noChange,unchangedValue}` — test-first, met; same failing run.
- the snapshot lists every figure of the catalogue — `MetricsChangesTest.Snapshot.{everyFigure,labelOrder}` — test-first, met; same failing run.
- the documentation ships — the guide, the specification section, the `PM-ARCH-9` rows, the narrowed package file — met.

**Done when (all).** Re-read at the head of `main` (base `5893ee879`, named above); `verify -Ppre-commit` (11,641 tests),
`verify -Pcoverage` (11,641) and `verify -Pintegration-tests -pl pm-runtime -am` (44) green on the final head; Sonar 0 on
the head and the quality gate green; no claim outruns the evidence — the not-built figures are named.

## 2. Personas and skills

`persona-implementer` for the production code of D1–D5; `persona-module-tester` for their tests (applied as the test
standards of the same work); `persona-code-reviewer` for the four self-review rounds and for triaging every review
comment. Every deliverable's declared skills were loaded and applied: `pm-dev-java:java-core`, `java-null-safety`,
`java-lombok`, `junit-core`, `pm-dev-java-cui:cui-testing`, `cui-logging` (D3), `pm-documents:ref-asciidoc` (D1, D5);
`javadoc` and `cui-http-testing` were read as the R20 standing set (no HTTP surface here). No skill was added for surface
drift.

## 3. Hypotheses

- "The seam belongs in `pm-core` beside `LimitProperties` in `config`" — **confirmed**: `LimitProperties.java` sits in
  `de.planmarshall.core.config`, and the registry went beside it.
- "The recording owners are `JobRunner`, the worker pool, the queue and the drain of `pm-runtime`" — **confirmed as
  classes** (`SubprocessJobRunner`, `WorkerSupervisor`, the queue, `RuntimeDrain`), **refuted as wait-open sites**: no
  class at the head opens or closes a wait, so the recording is an API with tests and no production caller — the fact the
  PR and this landing state rather than claim otherwise.
- "`UsageAggregate` is never persisted (ADR 030)" — **confirmed**: `UsageAggregate.java` is derived on read; the
  persisted row store is PLAN-CL-31's, which is why `UsageRows` is declared here.
- "No Java enum of the wait reasons exists" — **confirmed**; the pre-existing `SeededWaitBudget.WaitKind` seeds a
  budget's duration and is not the reason enum.
- "`MetricsEventInterval` does not exist at the head" — **confirmed**; the specification fixes it at one second.

## 4. Findings

Self-review (4 rounds; round 4 was the operator's extension past the 3-round limit):
- round 1: 2 majors, 15 minors, 6 infos — all dispositioned (fixes in `0563214da`); the major ones were the snapshot's
  label-order-dependent lookup and the missing gauge restoration.
- round 2: 1 major (the guide claimed wiring that does not exist), 11 minors, 5 infos — fixed in `c6c1d3413`.
- round 3: 2 majors (the `restore`/`fill` sentences were still present-tense; D4's explicit zero was not built), 10
  minors/infos — fixed in `7c6a0a996`.
- round 4: **clear** — both majors verified closed, three minors for this record (see § 9).

CI and Sonar: `build / build (27)` failed once on `CoverageItemTest.keepsAnAbsentFileAndBranch` (a pre-existing flake:
`Generators.nonEmptyStrings()` can yield a blank name); the rerun passed. `build / quarkus-alignment` failed twice on
`HTTP 429 Too Many Requests` from Maven Central fetching `quarkus-bom`; the third attempt passed — an external limit, not
the change. Eight Sonar issues appeared across heads (S1192, S5778, S9395, S6213, S7467, S1612, S1068, S2589, S1854,
S1481) and every one was fixed in code (`e8666bc58`, `5fa4e9782`); the head reads 0.
- Sonar round: 33 open findings at `7c6a0a996` → 0 at `e8666bc58` (constants, explicit `long`→`double` casts, unnamed
  catch variables, method references, one-throw `assertThrows`, the `record` method renamed `recordTimer`, a single
  missing-member refusal in `readWaitRow`).

PR review (CodeRabbit; Sourcery refused the PR as larger than its 150k diff-character limit and is optional):
- inline 1 — an increment past 2^53 could be dropped silently — `70ae09800`; re-raised in round 2 (the check ran after the
  rounded addition) — `8c90ed506`, with a test across increments.
- inline 2 — `recordScopes` accepted `held` against its own contract — `70ae09800`; round 2 added `paused` — `8c90ed506`.
- inline 3 — a wait crossing more than 64 observed sleep spans loses the evicted tail's attribution — **answered with a
  reason**: the ledger is `SleepSpanObserver`'s own contract and belongs to `runtime.start`, which this plan does not own;
  a per-wait retention is owed to the observer (see § 9).
- inline 4 — a fill crossing midnight could mix two days' windows — `70ae09800`.
- inline 5 — a blank model in a stored row aborted `fill` — `8c90ed506`.
- inline 6 — a deleted plan's hourly figure was a fabricated zero — `8c90ed506`.
- the wait count is advanced before the caller's commit — **answered with a reason** in `70ae09800`: no commit-outcome
  seam exists on `ScopeTransaction`, and `restore()` rebuilds the count from the stored rows at the next start (§ 9).

## 5. Reviewers

- **coderabbit** (required; `quota_limited`, `review_complete_after_handling`): refused on quota at `11:38:33Z` ("Review
  limit reached"); per the quota policy the next trigger was not before `13:08:33Z`, waited with
  `ci pr wait-for-comments`; re-triggered at `13:12:26Z` and reviewed `e8666bc58` (marker-bearing summary,
  `kind=reviewed`, `coveredCommitId` named). After the merge and the renumbering it reviewed `057ca1c7b` again with six
  inline findings, all dispositioned; its review is the review for the later heads (the `review_complete_after_handling`
  exemption, a qualifying review on record). Final `review-gate`: `merge_allowed: true`, `all_handled`.
- **sourcery** (optional): refused — the PR is larger than its 150,000 diff-character limit.
- The review numbers at the merge head: `unresolved_review_threads=0`, `review_body_findings_total=0`,
  `review_body_findings_handled=0`.

## 6. Operator questions

1. "The self-review is at its 3-round limit with two fixed-but-unverified majors — proceed how?" — options: run a 4th
   review round (recommended) / proceed as budget-exhausted / stop. **Selected:** "Run a 4th review round", which
   verified both fixes and reported the self-review clear.

No free-text operator message was received. No question was asked about a quota before the policy's steps were spent.

## 7. Rule check

- **Violations by the run:** one `sed -i` edit of a test file and one inline `python3 -` heredoc edit during D3 — both
  disallowed shell-file/inline-Python operations; each was immediately replaced by edit-tool edits and the diff reviewed.
  No other shell file operation was issued: files were read and searched with the file tools, and the only `cp` calls are
  the base-evidence recipe's sanctioned test copies.
- No routed build was submitted: every build ran `in_process_fallback` (the daemon was unreachable at setup and at each
  build's preflight). Build invocations, all green except the failures named in § 4.
- Spec read: `spec_source=ledger_worktree`, no `spec_differ` marker.
- `executor-skew`: `match` (executor `0.1.2266`, lane `0.1.2266`) at the start; the landing's resolve reports executor
  `0.1.2268` after the worktree executor was produced.
- One `pre-commit` run rewrote this plan's own files (formatting, import order) and one more rewrote a message length; both
  diffs were reviewed and committed (`651f18fc1`).
- Guard: **none on this harness (unenforced)** — no tool-call guard is installed for OpenCode in this project, so nothing
  was enforced and nothing is claimed.

## 8. Build server

Setup preflight: `down`, reason `unreachable`; every build's own preflight answered the same. Mechanism: **`in_process_fallback` for every build** — no build was submitted, so no `daemon_longpoll` entry exists and no launch-fault retry arose. The only retries were the two environmental failures named in § 4 (a flaky coverage test and two Maven Central `429`s), each re-run as a whole run. No `killed` job. `runtime_stamp_reason`: none (the resolve read the stamp; `plugin_version` is `unknown`, as the runtime-info seam reports none).

## 9. Residue

- **Owed to `SleepSpanObserver` (PLAN-CL-23's seam needs it too):** a per-wait retention of the observed spans an open
  wait crosses, so a wait longer than the 64-span ledger loses no attribution. Today the evicted tail is attributed to the
  wait's own reason.
- **Owed to the store layer:** a commit-outcome seam on `ScopeTransaction`, so the `work.waits` counter is published only
  when the caller's transaction commits. Today an abandoned transaction leaves a count the store does not hold, and
  `restore()` removes it at the next start.
- **Traceability:** the `PM-WORK-3` block gained the models'-figures Implementation line without its own `Verified by:` and
  `Documentation:` lines (both linked under `PM-ARCH-9`).
- **Pre-existing flake outside the plan:** `CoverageItemTest.keepsAnAbsentFileAndBranch` fails when
  `Generators.nonEmptyStrings()` yields a blank name; a candidate for a lesson.
- **Forward-looking present tense** in a few documents about PLAN-CL-23's seam (`core-store.adoc`, `WaitReason`'s Javadoc,
  ADR `core-store/108`, ADR `runtime-metrics/002`, the guide).
- `runtime.version`, `runtime.started_at`, the status resource, the `system.metrics` event, the Micrometer adapter and the
  clients' rendering are owed outside (named in the PR body and the package file).
- The doc-only `MetricsEventInterval` owner wording ("the plan") and the `runtime/start/package-info` line break are
  cosmetic leftovers of the run.
