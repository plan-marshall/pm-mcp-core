# Landing Analysis: PLAN-CL-15 — The plan archive writer, the location by id and the end port

epic: pm-mcp-core-closure
workstream: WS-04
pr: #860 (merge commit `2e42393ae`)

> Landing record, written by `analyze` on 2026-12-12 from the inbox message `rb-cl-15-plan-archive-writer-and-end-port-001.md`
> (revision 2) after the claims were checked against git, the CI abstraction and the merged code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the plan archive writer and its recovery | shipped-modified | `PlanArchive` (one `ATOMIC_MOVE` under the held plan lock), new `PlanArchiveRecovery`, `PlanArchiveRecoveryStep` in `runtime.start`; the writer gained a `journal_open` refusal the spec's refusal list did not carry (a CodeRabbit finding, documented in ADR `core-store/098`); `ActivityJournal.archiveInto` is not used — the journals travel inside the one rename |
| D2 — the plan's location by id | shipped-as-specified | `PlanLocation` (live, archived, deleted, absent, a fault for double presence, unreadable); `PlanLocationTest` |
| D3 — the end port and the statements | shipped-as-specified | `core.spi.ScopeEnd` with `endPlan` / `endEpic`; `ScopeEndTest`; no class implements it (grep over `*.java`) |
| No claim that outruns the evidence | shipped-as-specified | the owed-outside items and the epic half of the port are named under Residue |

Surface delta (`landing-check`, declared 22 / realized 34): `expansion_detected`, 17 added. Four are deliverable files the spec did
not list (`PlanArchiveRecovery`, `PlanArchiveRecoveryTest`, `PlanArchiveFixtures`, the two ADRs, `runtime-lifecycle/01`, the spi
`package-info`); **eight are the pre-commit gate's rewrites of files outside the plan** (`pm-runtime` `question/*`,
`pm-workflow` `DecisionEnvelopeReader` and tests — import order and whitespace). The narrative does not name them; the squash
diff cannot show whether they were their own commit (the rule in CLAUDE.md and the standing rules). Declared but untouched:
`JournalRecovery.java` (the recovery is a separate class beside the writer), and four others.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The orchestrator
re-read at `2e42393ae`: `PlanArchiveRecovery.java:95-175` (the empty `JOURNAL_OPEN` branch), `PlanLocation.java:70-125` (every
probe is `Files.exists`) and `ProjectRecovery.java:88-94,205-215` (`OPTIONAL_STEPS`). The other points are unverified leads.

- **Dispatch:** one read-only leaf per landing — reason: the merged code is read for atomicity and crash windows.
- **Verdict:** layer 1 findings (1 minor); layer 2 findings (3 minor); **layer 3 findings — 3 major**, 8 minor/info.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | "Carried: `ActivityJournal.archiveInto` … deliverable 1 uses it, not rebuilds it" | checked | refutes | `PlanArchive.java` never calls it; the journals move with the directory rename (using the copy would have broken atomicity). The landing neither says so nor reports the line as dropped |
| L1-2 | HYPOTHESIS: rename plus the existing roll-forward needs no new journal kind | checked | confirms | true only after the `journal_open` refusal (`PlanArchive.java:150`) |
| L1-3 | Premise: no class moves a plan directory to the archive at the base | checked | confirms | `ProjectStore.Directory.ARCHIVE` existed with no writer |
| L1-4 | Spec D3: the end request validates "the channel and device" | checked | none | only the id, the entry form and a blank operator reason are validated (`ScopeEnd.java:220`); a web end without a device id is accepted — a spec gap, not a deviation |

**Layer 1 verdict:** findings — 1 refuting, 1 gap. Verdict persistence is skipped: the spec moves to `plans/archive/` in this act.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `PlanArchive.java:125`, `PlanArchiveRecovery.java:95` | `PlanArchiveTest`, `PlanArchiveRecoveryTest`, `PlanArchiveRecoveryStepTest` | the eight gate-rewrite files | checked |
| D2 | `PlanLocation.java:69` | `PlanLocationTest` (traversal id through `LockKey.scopeIdentifier`) | none | checked |
| D3 | `ScopeEnd.java:36` | `ScopeEndTest` | none | checked |

- **L2-1 (minor):** R14 "a crash is injected between the steps" is met by form only — both on-disk states are constructed and the production call is run from each; nothing is injected inside the move. The lane's Done-when says "met by form".
- **L2-2 (minor):** the narrative's `self-review:clear` rests on one round; a second round was not dispatched (the lane reports it "not fully kept"). The findings of round 1 and two CodeRabbit rounds are closed.
- **L2-3 (minor):** the eight gate-rewrite files are not named in the narrative.

**Layer 2 verdict:** findings — 3 minor.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `PlanArchiveRecovery.java:155-165` | an ended plan whose roll-forward retains its journal | `classify` takes the empty `JOURNAL_OPEN` branch and `recover` returns `Done`: the terminal plan stays under `plans/` at every start and nothing says so (the comment says it "waits for the next recovery", which has the same outcome) | **major** |
| L3-2 | `PlanLocation.java:75,76,98,101,110,121` | a `plans/` or `archive/` directory the process cannot search | `Files.exists` answers false when existence cannot be determined, so the answer is `Absent` for a plan that is there — "absent is not unreadable" is violated; an unreadable but existing status is also an `UncheckedIOException` (declared in the Javadoc), not the specified `Unreadable` answer | **major** |
| L3-3 | `ProjectRecovery.java:92,205-215` | the assembly never passes `PlanArchiveRecoveryStep` | `OPTIONAL_STEPS` lets the constructor succeed with a no-op seam, so crash-cut ended plans stay under `plans/` with no failure and nothing in this repository fails; named under Residue as owed outside (R16 point 2, a chosen trade) | **major** (accepted trade; risk until wired) |
| L3-4 | `PlanArchive.java:137,185` | an empty `archive/<id>/` appears between the probe and the move | check-then-act; the rename replaces an empty directory silently, no data lost | minor (not shown by reading) |
| L3-5 | `PlanArchive.java:125` | `forceDirectory` fails after the rename | `archive()` throws `UncheckedIOException` although the plan is already archived; a caller reads it as "not archived"; the Javadoc does not say the move may have happened | minor |
| L3-6 | `PlanArchive.java:150` | a dangling-symlink journal; a symlinked `plans/<id>` | `Files.exists` follows links where `ScopeIntegrity` and `ScopeTransaction` use `NOFOLLOW_LINKS`: the link is invisible, the plan moves with it | minor |
| L3-7 | `PlanArchiveRecoveryStep.java:58` | one double-presence plan | the step returns `Failed` and the whole project's recovery reads not recovered; the periodic sweep skips the project | minor (intent not shown) |
| L3-8 | `PlanArchiveRecovery.java:103` | a lock fault for one plan id | `StoreRefusal` and `UncheckedIOException` are caught, a lock failure or `InternalFaultException` propagates and aborts the pass for every remaining plan | minor (not shown by reading) |

**Layer 3 not shown by reading:** late writers that reopen `plans/<id>/…` after the rename (a leaf-key writer may recreate the
directory and make the next recovery report a double presence) — whether the leaf-key writers require the plan lock was not
read; L3-4 and L3-8 as marked; every build, coverage and guard result the narrative cites.

**Layer 3 verdict:** findings — 3 major, 5 minor; not shown by reading — 3.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no generic catch; `@UtilityClass`; Optional only as return; `@Builder` on 4+; `@NullMarked`; Javadoc | conforms | `PlanArchive`, `PlanArchiveRecovery`, `ScopeEnd.PlanEnd` (5 components, `@Builder`) |
| CLAUDE.md § Code Standards | EasyMock, no new hand-written fake; generators; no AAA comments | conforms | `PlanArchiveRecoveryTest` uses `EasyMock.createMock(LockManager)` |
| CLAUDE.md § Dependency Rules | no pom edit; `pm-runtime` reaches the engine through the port only | conforms | no `pom.xml` or schema in the diff; nothing implements `ScopeEnd` |
| CLAUDE.md § Git Workflow / standing rules | a rewrite of a file outside the plan's goal goes in its own commit | not_shown_by_reading | eight such files; the squash hides the commit structure |
| CLAUDE.md § Code Standards | assertion messages 20–60 characters | not_shown_by_reading | samples in range; the scanner was not run |
| spec R14 | a crash is injected between the steps | deviates | constructed states only (mild: the single-rename design has two states) |

## Minors kept here (no deliverable)

L1-4, L2-1 to L2-3, L3-4 to L3-8 and the Javadoc drift of `PlanLocation` (the `Unreadable` record text covers fewer cases than
the code returns, `PlanLocation.java:30`). Per the `default` plan profile minors stay in this record.

## Metrics and Anomalies

- Tokens: `unknown` (not measured; unobserved, not zero). Model `deepseek-v4.1-flash/high` on `opencode`. `plugin_version` `unknown`. The landing is `complete: false` on those two keys.
- Anomalies: CodeRabbit refused on quota once and was re-triggered 90 minutes later; one CI run failed on a Maven Central HTTP 429 in `quarkus-alignment` and was re-run green; the first `build` at `a759dddf1` failed the assertion-message scanner (62 characters), fixed in `9af61013d`; Sourcery refused on quota (resumes 2026-12-21).

## Routing and Merge Behavior

- Review: `review-gate --pr-number 860 --required-reviewer coderabbit` at 2026-12-12: 0 unresolved threads, 0 body findings, `merge_allowed: true` — equal to the landing. `review_body_findings_handled` **not re-verified**.
- CI/merge: `ci pr view` reads `merged`; `2e42393ae` is on `origin/main`.
- Sonar: the landing claims `0` at `9af61013d`; the re-read answered `undecidable` (`head_revision_unavailable`), so the claim is **not re-verified**.
- Collision: none reported; PLAN-CL-22 later touched this plan's `PlanArchiveFixtures.java` and `PlanArchiveRecoveryStepTest.java` (fixtures that build a `WorkflowStatus`), the fixture rewrite the CL-22 spec anticipated.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `860`
- [x] row `landing` stamped `landings/PLAN-CL-15.md`
- [x] row `plan_marshall_plan_id` stamped from the sender `rb-cl-15-plan-archive-writer-and-end-port`
- [x] epic.md: layer-3 majors recorded as Open Defects; recurrence recorded on the `unknown`-keys watch
- [x] resume anchor and `queue-view.md` updated at the end of the pass

## Follow-Ups

- **Layer-3 majors L3-1, L3-2, L3-3: reported to the operator in the same turn; no fix plan is staged without the operator's word.** The two code majors touch `PlanArchiveRecovery` and `PlanLocation`; PLAN-CL-16 (the end acts and its crash test), PLAN-CL-31 and PLAN-CL-59 (the id-availability re-check through the location) build on both.
- Recorded as Open Defect: `epic.md` § Open Defects, "PLAN-CL-15 layer 3".
