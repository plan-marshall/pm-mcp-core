# PLAN-CL-84 landing — the epic worktree, the ledger resolver, the landing snapshot, the landing outcome

epic: pm-mcp-core-closure
workstream: WS-03
pr: #1087

PR #1087, merge commit `12a619b9f` (squash through the merge queue, 2026-12-19T05:06:04Z). Lane plan id: `rb-cl-84-epic-worktree-and-landing-job`. Five deliverables; the lane reports **four of five met** (`deliverables_done=4`). Review gate re-read: it matches the lane (0 body findings, `merge_allowed: true`, every review predates the merge). Sonar `sonar_open_new_issues=0` per the lane.

Analysis: one read-only level-3 leaf over the merge (66 reads, no build), then the orchestrator re-read the landing composition, the archived-header read and the resolver's constructor at `12a619b9f`. The surface diff is 75 files. Lane telemetry: harness opencode, model `deepseek-v4.1-flash/high`, `total_tokens` and `plugin_version` `unknown` (the R09 watch).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 worktree and guard | **shipped** | creation, reuse, recreation, wrong-branch refusal and the guard on a real repository fixture; the guard is not coupled to `ensure()` (F3) |
| D2 resolver, lock, path rule | **met by form only** | "no ledger write lands in the primary checkout" rests on caller convention (F1) |
| D3 snapshot, paths rule, composition | **shipped** | empty snapshot, stray path, two epics in one PR, three variants; `compose` never consults the last landing attempt (F4) |
| D4 outcome, state, resync | **shipped as records** | the same-head block holds at record level only (F4); resync is a pure decision value (F7); `cancelled` unmodelled (F5) |
| D5 documents | **not met: clause 3** | the Done-when of PLAN-CL-91 that says "skips" is a file under `.plan/orchestrator/`, outside the lane's write boundary, so the diff has no `.plan/` path (F2); every other D5 clause is built |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf, 75 files, five deliverables.
- **Verdict:** layer 1 has one spec defect (F2) and two clauses met by form only; layer 2 finds nothing wired; layer 3 has three majors and minors. 0 blockers.

### Layer 1 — Specified

- **F2 (major):** the D5 clause asks the lane to correct the PLAN-CL-91 Done-when, which its own Write-Boundary forbids. The text lives in an archived plan's record; this orchestrator treats it as a historical record and leaves it as written. The live texts are corrected by the lane: ADR core-store/113 and 114 no longer cite 019, `MailboxDelivery.java:45-48,381-385`, `core-store.adoc:2636`, `08-epic-coordination.adoc:353`, Traceability, and the renamed `corruptStoreRefusesAndNamesThePlan` test. `LandingDelivery.java` is untouched and still refuses. The remaining "skips" hits describe the already-recorded-plan case.
- **F1 (major):** `new EpicLedgerResolver(root)` accepts any root, including the primary checkout, with no binding to `EpicWorktree.worktreePath()` (`EpicLedgerResolver.java:48-62`, re-read); `EpicLedgerWriteLocationTest` hands each store the resolver's directory and asserts the store wrote there, so it cannot fail on the property it names.
- **F4 (major):** "the same head is not landed again until a new head or a retry" is not enforced where a landing is composed: `EpicLandingPlan.compose` takes no attempt or state (`EpicLandingPlan.java:186`, re-read); `allowsLandingOn` has no caller in main (re-read).
- **F5 (minor):** the spec says a failure includes `cancelled`; `LandingOutcome.Observed` has no such value.

### Layer 2 — Implemented

No production caller of `EpicLedgerResolver`, `compose`, `LandingOutcome.stamp`, `EpicLandingStateStore`, `EpicBranchResync` or `primaryCheckoutBehind`; nothing maps `LandingOutcome.Outcome` to `EpicLandingState`. Owed to the assembly. `acquireGitLocks` has no caller.

### Layer 3 — Correct

- **F3 (minor):** `guardStrandedChanges()` is not coupled to `ensure()` or any write route.
- **F6 (minor):** `landed` is stamped for any non-blank merge sha; `MERGED` without a sha silently becomes `exit=null`.
- **F7 (minor):** "a reset, a rebase and a recreation are refused by construction" is a switch over an enum returning constants; the tests echo them.
- **F8 (minor):** the state record permits `FAILED` with no cause and `LANDED` with one.
- **F9 (minor):** `existingArchivedDirectory` swallows `StoreRefusal`, `IllegalArgumentException` and `UncheckedIOException` and answers "no epic"; an unreadable archived header reads as absent (fail-open; re-read at `:171-181`).
- **F10 (minor):** `LedgerPaths.isLedgerPath` is a bare string prefix; no `..` row in the tests.
- **F13 (minor):** six `cui-rewrite:disable InvalidExceptionUsageRecipe` markers were added over existing `catch (RuntimeException)` blocks in `ChangeLedgerRowStep`; the landing message calls them a "shared rewrite".
- **F14 (minor):** fixed literals and static-field generator calls in the new tests.
- **Infos (F11, F12, F15 to F18):** the worktree path under `.marshall/local` is not confined and `ensure()` fetches nothing; the guard sees only `.marshall/epics/**`; nothing pushes, so "push without force" is not assessable; the "default-branch advance resumes" wording is rewritten in spec 08; `epic-ledger-records` is flipped to `done` in the same merge as the unmet D5 clause; archived epic grouping by dated directory name.

### Surface

The undeclared files are needed (`EpicLedgerResolverPort` Javadoc, `StagingSetsTest`, `EpicArchiveLedgerTest`, the schema pins, specs, ADRs `core-store/128` and `129`, `workflow-epic/014` and `015`, `workflow-land/001`, `provider-git-primitive/015`). The gate rewrites outside the plan are `BaselineRedRow`, `BuildLogParsers`, `ChangeLedgerRowStep` and four test files. ADR numbering has no new duplicate.

### Unchecked

Every build, test, coverage, Sonar and CI claim; whether the gate rewrites and markers were separate commits (squash merge); native-image metadata for the new records.

### Placement

The majors and the minors that can be built are carried by **PLAN-CL-82 deliverable 6** (a staged plan on the same landing area, which depends on this plan). The PLAN-CL-91 text is left as a historical record.
