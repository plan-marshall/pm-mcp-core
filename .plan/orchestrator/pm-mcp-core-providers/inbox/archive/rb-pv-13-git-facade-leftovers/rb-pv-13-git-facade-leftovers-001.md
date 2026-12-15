envelope_version=1
sender_type=plan
sender_id=rb-pv-13-git-facade-leftovers
epic=pm-mcp-core-providers
kind=landing
created=2026-12-15T10:56:42Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-13-git-facade-leftovers
epic=pm-mcp-core-providers
pr=#945
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=2
total_tokens=unknown
harness=antigravity
model=unknown
effort=unknown
plugin_version=0.1.0
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing Report: PLAN-PV-13 — Git Facade Leftovers (`rb-pv-13-git-facade-leftovers`)

PR `#945` (`fix/pv-13-git-facade-leftovers` -> `main`) merged via GitHub merge queue at merge commit `95926c1b2229395d0c378444725c310c17ea0ac2`.

## 1. Deliverables

All per-Done-when orders and verdicts below are recorded identically in PR `#945`'s **Test evidence** section so they survive the squash merge on `main`.

- **Deliverable 1 (not fully met — 4/5 Done-whens `test-first` met, 1/5 `none` not met as written):**
  - `JGitOperationsTransportTest.{refusedRemoteCarriesNoMappingPrefix,pushWithPrePushHookIsCapabilityRefusal,pushWithMultipleDestinationsCarriesNoMappingPrefix,invalidRemoteUrlCarriesNoMappingPrefix}` — **met**, `order=test-first`, failing run `4805bf456` (equal to `ad823100` on `pm-providers/pm-provider-git/`) `pm-providers/pm-provider-git/maven-2026-12-14-201308.log` (4 failures / 7 run), passed at `696b0cb66` (`maven-2026-12-14-201710.log`, 918/918) and `fa0094fd6` (`default/maven-2026-12-15-102919.log`, 18,133/18,133). See PR `#945` **Test evidence**.
  - `JGitOperationsTreeTest.libraryLimitCarriesNoMappingPrefix` — **not met as written** for `"fails at ad823100"`, `order=none` on failure-before-fix (passed 13/13 at `4805bf456` eq `ad823100` in `maven-2026-12-14-201308.log` because bare-cache `JGitOperations.readFile` already returned the limit detail un-prefixed; passes at `fa0094fd6`, commit `696b0cb66`). See PR `#945` **Test evidence**.
  - `Owed outside` (`git-document-repository`): distinct library outcome or enumerated cause for transport `REFUSED_BY_POLICY` causes beyond `RefusingFS` (`repository_hook`, `process_execution`), plus publishing `RefusingFS`'s reason tokens as a public enum/constant set.
- **Deliverable 2 (not fully met — 4 real-repo capability tests `test-first` met, mock/`fetchCommit`/identity sub-clauses `none` not met as written):**
  - `JGitOperationsCapabilityTest.{fetchCapabilityRefused,worktreeAddCapabilityRefused,worktreeRemoveCapabilityRefused,captureSnapshotCapabilityRefused}` — **met**, `order=test-first`, failing run detached `ad823100` base worktree (`pv-13-git-facade-leftovers-base`, `maven-2026-12-14-210936.log`, 4 failures / 6 run), passed at `0446a6614` (`maven-2026-12-14-210459.log`, 934/934), commit `0746abca8` + `0446a6614` + `b15b8c24c`, and `fa0094fd6`. See PR `#945` **Test evidence**.
  - `JGitOperationsMockCapabilityTest.{worktreeListCapabilityRefused,fetchCommitCapabilityRefused}`, `JGitOperationsTransportTest.fetchCommitRefusedRemoteMatchesFetchRule`, `GitIdentityTest.{ambiguousName,annotatedTagIdIsIdentityMismatch}` — **not met as written** for `"each new test fails at ad823100"`, `order=none` on failure-before-fix (the package-private 2-arg mock constructor did not exist at `ad823100`, while `fetchCommit` policy pass-through and `GitIdentity.resolveCommit` already passed at `ad823100` in `maven-2026-12-14-201850.log` and `maven-2026-12-14-201917.log`), passed at `0746abca8` (`maven-2026-12-14-202105.log`, 923/923) and `fa0094fd6`. See PR `#945` **Test evidence**.
- **Deliverable 3 (met — `deliverables_done` +1):**
  - `JGitOperationsRangeLogTest.{mergeCommit,mergeOfBaseIntoHeadWithOriginChangeIsNotListed,mergeOfCleanLocalAndOriginChangesListsOnlyLocalCommit,mergeWithResolvedConflictListsOnlyResolvedPath,mergeOfTheBaseSide}` — **met**, `order=test-first`, all 5 failed at `0746abca8` (eq `ad823100` on `ProjectReads.logRange`) in `maven-2026-12-14-202409.log` (5 failures / 17 run), passed at `b8a9a850e` (`maven-2026-12-14-202535.log`, 926/926) and `fa0094fd6`. Additional `untouchedIntermediateCommitPreservesStoredParent` test added at `5af45c77e` passes at `5af45c77e` (`maven-2026-12-15-072407.log`, 935/935) and `fa0094fd6`. Amended `ADR 015`/`020`, `provider-git.adoc`, `Traceability.adoc`, added `ADR provider-git/023`. See PR `#945` **Test evidence**.
- **Deliverable 4 (met — `deliverables_done` +1):**
  - `JGitOperationsSnapshotTest.directoryReplacingTrackedFile` — **met**, `order=test-first`, failed at `b8a9a850e` (eq `ad823100` on `CaptureSnapshots`) with `DirCacheNameConflictException: d d/x` in `maven-2026-12-14-202718.log`, passed at `492d05a9c` (`maven-2026-12-14-202808.log`, 928/928) and `fa0094fd6`; regression/preservation cases `gitlinkDirectoryIsKeptUntouched` and `fileReplacingTrackedDirectory` also pass at `492d05a9c` and `fa0094fd6`. Updated `provider-git.adoc` and `ADR 016`. See PR `#945` **Test evidence**.
- **Deliverable 5 (not fully met — `order=none` on runtime stale-reservation collision):**
  - `JGitOperationsWorktreeTest.{releasesBranchReservation,delegatesBranchReservationReleaseOnSuccess,liveCheckedOutBranchIsUnaffectedByReservationRelease}` and `JGitOperationsMockCapabilityTest.releaseBranchReservationCapabilityRefused` — **not met as written** for on-disk stale reservation `BRANCH_CHECKED_OUT -> release -> OK` flow, `order=none` (on `492d05a9c`, `maven-2026-12-14-203058.log` recorded compile error for missing `GitOperations.releaseBranchReservation`; on-disk reservation creation, collision, and deletion are assumed via `git-core`'s `LinkedWorktreesTest` per `ADR provider-git/024`). Passes at `ac12eb8ce` (`maven-2026-12-14-203237.log`, 931/931), `9114989e6`, and `fa0094fd6`; updated `provider-git.adoc`, `ADR 019`, `Traceability.adoc`, and added `ADR provider-git/024`. See PR `#945` **Test evidence**.
- **Per-pushed-head reactor builds (`test-compile`, `module-tests`, `verify`):**
  - `5fbe7f375`: `verify -Ppre-commit` timed out (`1511s`, `maven-2026-12-14-215037.log`); split parts `package -DskipTests` (`maven-2026-12-15-063126.log`) and `package` (`maven-2026-12-15-063653.log`, `17,768/17,768`) passed (`package` timed out once on default 300s `maven-2026-12-15-063146.log` before retrying with `--timeout 1235`).
  - `b15b8c24c`: `package -DskipTests` (`maven-2026-12-15-070653.log`) and `package` (`maven-2026-12-15-070717.log`, `17,768/17,768`) passed.
  - `5af45c77e`: `package -DskipTests` (`maven-2026-12-15-072629.log`) and `package` (`maven-2026-12-15-072659.log`, `17,769/17,769`) passed.
  - `2629bdf08`: `verify` (`maven-2026-12-15-074448.log`, `18,123/18,123`), `package -DskipTests` (`maven-2026-12-15-080055.log`), and `package` (`maven-2026-12-15-080116.log`, `18,123/18,123`) passed.
  - `ddfba98e5`: `verify` (`maven-2026-12-15-082043.log`, `18,133/18,133`), `package -DskipTests` (`maven-2026-12-15-083352.log`), and `package` (`maven-2026-12-15-083458.log`, `18,133/18,133`) passed.
  - `9114989e6`: `verify` (`maven-2026-12-15-085520.log`, `18,133/18,133`), `package -DskipTests` (`maven-2026-12-15-090939.log`), and `package` (`maven-2026-12-15-090954.log`, `18,133/18,133`) passed.
  - `448d570b9`: `verify` timed out (`1196s`, `maven-2026-12-15-092535.log`, `17,766` passed / `0` failed); split parts `package -DskipTests` (`maven-2026-12-15-094602.log`) and `package` (`maven-2026-12-15-094635.log`, `18,133/18,133`) passed.
  - `aac61fb73`: `package -DskipTests` (`maven-2026-12-15-100904.log`) and `package` (`maven-2026-12-15-100933.log`, `18,133/18,133`) passed.
  - `fa0094fd6` (final merged PR head): `package -DskipTests` (`maven-2026-12-15-102856.log`) and `package` (`maven-2026-12-15-102919.log`, `18,133/18,133`) passed.

## 2. Personas and Skills

- Implementation (D1–D5): `persona-implementer`, plus declared domain skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:java-lombok` (D1, D2, D5), `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc` (D3).
- Surface drift: `skills added: none` (all edits stayed inside `pm-providers/pm-provider-git` and `doc/Traceability.adoc`).
- Self-review & PR triage: `persona-code-reviewer` (adversarial-refute lenses applied in self-review rounds 1–3 and across all 9 CodeRabbit inline threads + 2 review-body items).

## 3. Hypotheses

- **D1 transport discriminator hypothesis:** *"the library gives no discriminator among the five transport causes beyond the free text"* — **partially refuted** via `JGitRepositoryOperations.class` / `RefusingFS.class` in `git-core-0.1.0-SNAPSHOT.jar`: 4 of 5 causes return free text with no discriminator (outside policy remote, non-URL remote, push-destination limit, redirect), whereas capability refusal carries `RefusingFS`'s stable documented token set (`"repository_hook"`, `"process_execution"`).
- All remaining behavioral hypotheses in D2–D5 were confirmed by reading `JGitOperations`, `ProjectReads`, `CaptureSnapshots`, `CommitPathRefusals`, `provider-git.adoc`, ADRs `015`/`016`/`018`/`019`/`020`, and `git-core-0.1.0-SNAPSHOT.jar` (detailed per deliverable in `progress.md`).

## 4. Findings

- **Self-review Round 1 (6 findings):** Fixed `JGitOperations.captureSnapshot` missing `CapabilityRefusedException` catch, split `JGitOperationsMockCapabilityTest`, added real-repo detached `ad823100` base-sha runs for `JGitOperationsCapabilityTest`, aligned `GitOperations`/`GitCoreMapping`/`provider-git.adoc`/`ADR 018`/`Traceability.adoc` (`0446a6614`).
- **Self-review Round 2 (2 doc findings + 1 progress note under-claim):** Fixed `provider-git.adoc:397-402` and `ADR 020:95-96` (`5fbe7f375`) and corrected D1 transport test citation in `progress.md`.
- **Self-review Round 3:** `self-review: clear` on `5fbe7f375` (carrying the 3 honest `order: none` sub-clauses transparently).
- **CI failure on `5fbe7f375`:** `JGitOperationsCapabilityTest.captureSnapshotCapabilityRefused` failed on Linux CI lacking global `user.name`/`user.email`; fixed in `b15b8c24c`.
- **Sonar on PR `#945`:** 1 `MINOR` issue (`AaJ4jl1IGDrwh2s2yniW` `java:S1130` in `JGitOperationsTransportTest.java:226`) on `b15b8c24c`; fixed in `5af45c77e`; re-reads at `5af45c77e`, `2629bdf08`, `ddfba98e5`, `9114989e6`, `448d570b9`, `aac61fb73`, and `fa0094fd6` all returned `0` confirmed issues/hotspots (`gate_status: OK`, `new_coverage: 88.2%` on `9114989e6`–`fa0094fd6`).
- **CodeRabbit PR `#945` findings (9 inline threads + 2 review-body items — all handled and resolved, `review-gate: merge_allowed=true`):**
  1. `inline-1` (`PRRT_kwDOVBd2NM7EQEWU`, `CommitPathRefusals.java:132`): Fixed in `5af45c77e` (`Optional<Path>` return).
  2. `inline-2` (`PRRT_kwDOVBd2NM7EQEWa`, `GitCoreMapping.java:65`): **Refuted** (upstream `de.cuioss:git-core` `RefusingFS` is outside repository write boundary with no public token enum/set; owed upstream; replied & resolved).
  3. `inline-3` (`PRRT_kwDOVBd2NM7EQEWh`, `ProjectReads.java:577`): **Refuted code change** (`LoggedCommit` invariant requires non-empty `changedPaths` per `ADR provider-git/023`; prose clarified in `5af45c77e` and qualified further in ADR `023` at `9114989e6`; replied & resolved).
  4. `inline-4` (`PRRT_kwDOVBd2NM7EQEWs`, `JGitOperationsSnapshotTest.java:249`): Fixed in `5af45c77e` (fixture-path comments).
  5. `inline-5` (`PRRT_kwDOVBd2NM7EQEW1`, `JGitOperationsTransportTest.java:161`): Fixed in `5af45c77e` (`@EnabledOnOs({OS.LINUX, OS.MAC})`).
  6. `inline-6` (`PRRT_kwDOVBd2NM7EQEW5`, `JGitOperationsWorktreeTest.java:279,299`): Fixed in `5af45c77e` (`names.next()` & ref-format contract comments).
  7. `outside-diff-1` (`PRR_kwDOVBd2NM8AAAABekTzag`, `ProjectReads.java:96`): Fixed in `5af45c77e` (`walk.setRewriteParents(false)` + `untouchedIntermediateCommitPreservesStoredParent`).
  8. `inline-7` (`PRRT_kwDOVBd2NM7ESHkb`, `CaptureSnapshots.java:189`): Fixed in `9114989e6` (`NavigableMap.subMap` prefix-range descendant cleanup).
  9. `nitpick-1` (`PRR_kwDOVBd2NM8AAAABelXMZw`, `ProjectReads.java:555`): Fixed in `9114989e6` (break immediately on `commits.size() >= limit`).
  10. `inline-8` (`PRRT_kwDOVBd2NM7EUJYF`, `JGitOperationsRangeLogTest.java:69`): Fixed in `aac61fb73` (one-line fixture-path comments).
  11. `inline-9` (`PRRT_kwDOVBd2NM7EUJYN`, `JGitOperationsRangeLogTest.java:71`): Fixed in `aac61fb73` (`Generators.integers(5, 20).next()`).

## 5. Reviewers

- **`coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`):**
  - Triggered `@coderabbitai review` at `2026-12-15T06:54:00Z` on `5fbe7f375`; published qualifying review on `b15b8c24c9020354c396997b520f13a2e0a9c62d` at `2026-12-15T07:22:24Z` (`COMMENTED` + `final_review_risk_coverage` `kind=reviewed`), plus incremental reviews on `ddfba98e5` (`2026-12-15T08:51:25Z`) and `448d570b9` (`2026-12-15T10:02:09Z`), with `CodeRabbit` check `NEUTRAL` (skipped) on `aac61fb73` and `fa0094fd6`. Last covered commit on record: `448d570b959c7ac437685f82c7f6a0d6918ac09d`; satisfied by `review_complete_after_handling=true` with all 9 threads and 2 body items handled (`review-gate: merge_allowed=true`).
- **`sourcery` (optional, `quota_limited=true`, `review_complete_after_handling=false`):**
  - Triggered `@sourcery-ai review` on `5fbe7f375`, `2629bdf08`, and `ddfba98e5`; refused each time (`monthly open-source 10,000-line quota exhausted until 1 January 2027`); `Sourcery review` check skipped; omitted on final test-only/doc-merge heads (`448d570b9`, `aac61fb73`, `fa0094fd6`). Does not gate merge.

## 6. Operator Questions

- None asked.

## 7. Rule Check

- `guard: none on this harness (unenforced)`.
- `spec_source: ledger_worktree` (no `spec_differ` marker present).
- `executor-skew`: `match` (`executor_version=0.1.2266`, `lane_version=0.1.2266`).
- Runtime stamp note: `resolve` returned `model=unknown`, `effort=unknown` on this harness (`antigravity`, `plugin_version=0.1.0`, `executor_version=0.1.2266`).
- All section 1 rules followed (executor-only scripts, `ci` body slots via `--slot pv-13-git-facade-leftovers`, per-name staging, `Co-Authored-By: plan-marshall <noreply@cuioss.de>` trailers, detached `pv-13-git-facade-leftovers-base` worktree cleaned up cleanly without force, 3 mailbox reads performed before enqueue, `origin/main` fetched and merged cleanly 4 times before enqueue with zero unmerged base movement at enqueue). Zero shell file-read/grep commands issued. Note on subagents: spawned 3 `self` code-review subagents (Round 1 `36938628`, Round 2 `c8427e42`, Round 3 `6d78ea68`) cleanly with zero re-dispatches or kills.

## 8. Build Server

- Setup & landing preflight: `build_server: disabled` (project not enrolled in `manage-build-server`).
- Per-mechanism build counts (`progress.md` / `[BUILD-SERVER] resolved build`): `daemon_longpoll: 0`, `in_process_fallback: 44` (`fallbacks: none`, 0 `degraded`, 0 `launch-fault-retry`, 0 `killed`). Three builds hit explicit/learned timeout bounds (`verify -Ppre-commit` at `5fbe7f375` at 1511s; default 300s `package` at `5fbe7f375`; `verify` at `448d570b9` at 1196s) and continued cleanly via `--timeout` / split parts (`test-compile` + `module-tests`) per section 4.

## 9. Residue

- **Owed outside (`de.cuioss:git-core` / `git-document-repository`):**
  1. Distinct library outcome or enumerated cause for transport `REFUSED_BY_POLICY` reasons, and exposing `RefusingFS` capability-refusal reason tokens as a public enum/constant set so `GitCoreMapping.CAPABILITY_REASONS` need not mirror those tokens.
  2. Host-level differential test comparing `git.log-range` against `git log <head> ^<base> -- <paths>` (and assembly-level verification of `PLAN-CL-84` stranded-change guard integration).
  3. On-disk stale branch reservation `BRANCH_CHECKED_OUT -> releaseBranchReservation -> OK` integration verification (`D5` relied on `git-core`'s `LinkedWorktreesTest` per `ADR provider-git/024`).
