# PLAN-CL-94 landing — shared leftovers two

epic: pm-mcp-core-closure
workstream: WS-01
pr: #1018

PR #1018, merge commit `6cbeefa56` (squash through the merge queue). Lane plan id: `rb-cl-94-shared-leftovers-two`. Eight deliverables, all reported met (D2 engine scope only, the
assembly wiring owed outside; D5 by diff and code read; D7 and D8 by mutation-after). Review gate re-read: 0 unresolved threads, `merge_allowed` true, 0 body findings: matches the
landing. Sonar: the landing says 0 open at `c8670437e` and gate OK (new coverage 82.1%); the read is `undecidable` (`head_revision_unavailable`, merged PR) with
`analysis_revision` `c8670437e88908d700e7f50967cca97f3e12e6da`, the lane's revision: the 0 is the lane's claim, **not re-verified**. The merge queue dequeued once on an external HTTP 429
(Maven Central) and the operator chose the re-enqueue. The message was `complete: false` (`total_tokens`, `plugin_version` unknown), the R09 recurrence.

Analysis: one read-only level-3 leaf over the merge commit (no build), then the orchestrator re-read the refuted claim (`doc/adr/035` against `SubprocessJobRunner` at `6cbeefa56`), the
linked-base check (`JobPrivateDirectories.java:79`) and the null-lane check (`PlanSettingsChange.java:448-451`).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 adopt landing override refused | shipped-as-specified, fails open | `AXIS_BOUND` refusal before the store read; four tests, the three controls through the real composer. `Validation.lane` is `@Nullable` and a null lane never refuses (minor); the proof of failing at head is a compile failure |
| D2 onboarding entries recover with their jobs and journal | shipped-modified (engine only) | `OnboardingEntries`, `JobRecoveryStep`, `ProjectRecovery.withOnboardingEntries`, seven entry tests; the lane's refuted hypothesis (no entry store) is recorded. Nothing in this repository wires the factory, and the owed item is in no register |
| D3 unsearchable plans directory | shipped-as-specified | `PlanArchiveRecovery` reports a fault; matched control; two permission tests skip as root. Beyond the spec: candidates read with NOFOLLOW |
| D4 failed readmit returns to running | shipped-as-specified | the operator's choice implemented; strict EasyMock expectation on the two-argument announce; all-readmit controls unchanged |
| D5 documents | shipped-partial | six Drain statements restored, guide sentence points to `RuntimeResponsiveness.statusOf`; **the ADR 035 line numbers are not refreshed** (below) |
| D6 stale refusal | shipped-as-specified | `continued()` no longer requires the canary; matched controls |
| D7 | shipped-as-specified | no production change needed; the test reopens the store from disk |
| D8 | shipped-as-specified | the removal alternative of D8(2); the pure-function guarantee stated in the Javadoc |

Surface delta: 38 realized paths, 31 declared file entries, 16 undeclared, 9 declared not touched. Undeclared and explained: ADRs `runtime-start/013, 030, 031` and `workflow-plan/033`, the guides,
`02-machine-runtime.adoc`, and the new classes of D2 (`OnboardingEntries`, `JobRecoveryStep`, `JobPrivateDirectories`, `RecoveryStep`, `package-info`) with their tests; `DecompositionSubmits.java`
is D8's Javadoc. Declared and untouched: `doc/plans/README.adoc` and `doc/log-messages/pm-runtime.adoc` (no log record added, no package closed: the missing appends are not shown to be needed).

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 38 files, eight deliverables.
- **Verdict:** layer 1 clean (confirming infos); layer 2 findings (1 refuted claim, 3 minors); layer 3 findings (4 minors, 1 not shown); 0 blockers, 0 majors.

### Layer 1 — Specified

D1's premise (no `AXIS_BOUND` at the base) and D3's premise hold; D3's "answers no plans" covered only the stat-fails case, a plain listing failure already threw (info). Clean.

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| the lane says "later main merges refreshed the ADR table to current lines": the ADR's context paragraph lists `:1566 … :2315` and its table `:1575 … :2404`, none touched by the diff; the real `catch (RuntimeException \| Error)` sites at `6cbeefa56` are `:1603, :1673, :1930, :1939, :1965, :2140, :2148, :2513` (re-read; `:1575` is a blank line) | **checked, refutes (a false claim)** — **placed** (CL-52 D6) |
| D1 `Validation.lane` null never refuses; `Validation.lane` and the composition request's lane are two sources of truth (`PlanSettingsChange.java:71, :449`, re-read) | checked, minor — the caller wiring is owed outside |
| D2's "a running one kept" control is a running machine-scope job, not a running job of the entry | checked, info |
| `JobPrivateDirectories.linkBelow` returns the base when the base is a symbolic link, so every ended job directory is skipped silently; `OnboardingEntries` follows only the last component (`:79`, re-read); no test | checked, minor — **placed** (CL-52 D6 (3)) |
| the two document-only appends of the Expected Surface were not made | not_shown_by_reading |

### Layer 3 — Correct

| Defect | File:line | Effect | Severity |
|--------|-----------|--------|----------|
| a directory that cannot be removed fails step 3 (`JOBS_AND_WORKERS`) | `JobRecoveryStep.java:299` | the later steps (leases, journal roll-forward, resume drive, archive) stop on every start until the operator repairs it; the lane documents it | minor |
| the entry scope reuses `JournalScopeType.WORKSPACE` with a null scope id | `ProjectRecovery.java:295` | `IntegrityBreachRaise.raise` finds no status document and returns false, so a tampered entry store is never raised; undocumented | info |
| `projectIds()` of the entries source throws `UncheckedIOException` unwrapped | `ProjectRecovery.java:362` | reaches the startup caller instead of becoming a `Failed` outcome | info |
| the accepted-withdrawal audit follows the phase change | `RuntimeControl.java:219`, `RuntimeDrain.java:606` | if the audit sink throws, the runtime is running again with no event; a participant that failed to readmit stays non-admitting and nothing retries it; the lane states the residue | minor |
| the one abstract method of `EventAnnouncer` changes shape | `RuntimeControl.java:112` | every assembly lambda of the old shape stops compiling; loud, owed | minor |
| whether a probe started after the bind can be settled killed by a late first trigger | `ProjectRecovery.java:269` | not shown by reading (the gate is the unwired assembly) | not shown |

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| Optional for absence, never a `@Nullable` return | deviates (minor) | private `@Nullable` returns `PlanArchiveRecovery.planIdOf` (`:165`), `JobRecoveryStep.accept` (`:313`), `releaseSlot` (`:354`) |
| `@Builder`, `@UtilityClass`, `package-info`, EasyMock, generators, `@EnabledOnOs`, ADRs and guides, no pom change | conforms (leaf) | |
| assertion-message lengths | conforms for the messages read; a programmatic count was not run | |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The null lane of D1, the two catch-and-continue residues of the withdrawal ordering, the `EventAnnouncer` shape break, the failed-removal stop of step 3, the entry-scope integrity note, the
unwrapped `projectIds()` exception, the three `@Nullable` returns and the two undone README and log-message appends stay in this record under the default profile.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. Six self-review rounds ran against the cap (`self-review: budget-exhausted`). The shell `grep`, `git grep` and a `git checkout -- <path>`
are disclosed by the lane as breaks of its own rule (not visible in a merge). The lane merged `main` instead of rebasing (an operator answer) and reverted a spec restoration that a later main change made redundant.

## Routing and Merge Behavior

`review-gate`: 0 unresolved, `merge_allowed` true, 0 body findings. CodeRabbit required and quota-limited; four inline findings, two nitpicks and later findings fixed or answered, all threads
resolved. Sourcery refused (quota). `pr_state: merged`, `merge_commit_sha: 6cbeefa56…`. Sonar: see above.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1018`; `landing` `landings/PLAN-CL-94.md`; `plan_marshall_plan_id` `rb-cl-94-shared-leftovers-two`
- [x] false claim and the linked-base minor and the unrecorded owed wiring placed in PLAN-CL-52 D6 (now 6)
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-52 (generic-catch audit of ADR 035) now owns the ADR's line numbers, the register row for `withOnboardingEntries`, `PlanArchiveRecoveryStep` and the two-argument `EventAnnouncer`, and the
linked-base agreement. The assembly wiring of D1 (409 mapping, the caller supplying the lane), D2 and D4 stays owed outside.
