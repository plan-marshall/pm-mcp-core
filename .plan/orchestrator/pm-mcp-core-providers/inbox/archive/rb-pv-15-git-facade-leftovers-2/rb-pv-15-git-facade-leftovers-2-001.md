envelope_version=1
sender_type=plan
sender_id=rb-pv-15-git-facade-leftovers-2
epic=pm-mcp-core-providers
kind=landing
created=2026-12-15T14:36:14Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-15-git-facade-leftovers-2
epic=pm-mcp-core-providers
pr=#963
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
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
Standing rules: s3, R02, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24

## 1. Deliverables

All 6 deliverables are `met` (`deliverables_done=6`). PR #963's **Test evidence** section records the `order` and evidence for each deliverable so it survives squash merge (`2d7902b8502d41a1535e0a842f2cccd0bc70eb5f`):

- **D1 (`git.log-range` merge rule, Javadoc, guide, ADR `023`, and tests):** `met` — `JGitOperationsRangeLogTest` (`mergeOfCleanLocalAndOriginChangesListsOnlyLocalCommit`, `threeParentMergeListsOnlyPathsDifferingFromEachParent`, `commitTouchingTwoPrefixesListsPathsUnderBothPrefixes`, `rootCommitListsPathsAgainstEmptyTree`); `order: none` (pins existing per-parent diff intersection rule; 21/21 passing in `maven-2026-12-15-125724.log` and `maven-2026-12-15-140428.log`); commits `4aa16fe5`, `de9f0c3e`, `d1a659ed`, `cef9188f`. Recorded in PR #963 **Test evidence**.
- **D2 (Branch reservation release test against `git-core` & caller guard):** `met` — `JGitOperationsWorktreeTest#releasesLeftBranchReservationAndAllowsSubsequentWorktreeAdd`; `order: none` (missing test for existing `de.cuioss:git-core:0.1.0-SNAPSHOT` reservation file behavior; 12/12 passing in `maven-2026-12-15-125911.log` and `maven-2026-12-15-140428.log`); commits `71839641`, `cef9188f`. Recorded in PR #963 **Test evidence**.
- **D3 (`worktreeSha` capability refusal & narrowed operation scope):** `met` — `JGitOperationsCapabilityTest#worktreeShaCapabilityRefused`; `order: test-first`; failing run at base commit `95926c1b2229395d0c378444725c310c17ea0ac2` (`maven-2026-12-15-130359.log`: `expected <REFUSED_BY_POLICY> but was <FAILED>`, `unavailable: status: de.cuioss.git.document.core.CapabilityRefusedException`); passed at `b6ca95f7` (`maven-2026-12-15-130452.log`, 7/7) and `eb2a6be57` (`maven-2026-12-15-140428.log`, 8/8); commits `b6ca95f7`, `d1a659ed`. Recorded in PR #963 **Test evidence**.
- **D4 (Mirrored `RefusingFS` capability reason tokens pinned to real stimuli & test cleanup):** `met` — `JGitOperationsCapabilityTest#mirroredTokensAreProducedByRealLibraryStimuli`; `order: none` (pins `GitCoreMapping.CAPABILITY_REASONS` against real `process_execution` and `repository_hook` stimuli; 19/19 across `JGitOperationsCapabilityTest`, `JGitOperationsMockCapabilityTest`, `JGitOperationsTransportTest` in `maven-2026-12-15-130630.log` and `maven-2026-12-15-140428.log`); commit `d755a08e`. Recorded in PR #963 **Test evidence**.
- **D5 (`CaptureSnapshots.insert` prefix clear proven load-bearing):** `met` — `JGitOperationsSnapshotTest#fileReplacingTrackedDirectoryWithGitlink`; `order: mutation-after`; failing run at `790d0d9d` (`maven-2026-12-15-130759.log` with `CaptureSnapshots.java:189` prefix clear commented out -> `DirCacheNameConflictException: d d/sub`); passed at `790d0d9d` (`maven-2026-12-15-130721.log`, 14/14) and `eb2a6be57` (`maven-2026-12-15-140428.log`, 14/14); commit `790d0d9d`. Recorded in PR #963 **Test evidence**.
- **D6 (Dead `transportFailure` indirection removed & `doc/Traceability.adoc` `PM-EXEC-5` updated):** `met` — full `pm-provider-git` suite and `AssertionMessagesTest` / `SingleOpeningPointTest`; `order: none` (942/942 passing at `2c396f85` in `maven-2026-12-15-130846.log` and `eb2a6be57` in `maven-2026-12-15-140428.log`); commit `2c396f85`. Recorded in PR #963 **Test evidence**.

### Per-head build-gate and test runs on pushed heads

- `de9f0c3e`: `verify -Ppre-commit -pl pm-providers/pm-provider-git` (`maven-2026-12-15-130958.log`, `maven-2026-12-15-131326.log`, 942/942) and `verify -Pcoverage -pl pm-providers/pm-provider-git` (`maven-2026-12-15-131211.log`, 942/942).
- `d1a659ed`: `verify -Ppre-commit -pl pm-providers/pm-provider-git` (`maven-2026-12-15-131611.log`, 942/942) and `verify -Pcoverage -pl pm-providers/pm-provider-git` (`maven-2026-12-15-131744.log`, 942/942).
- `cef9188f`: `verify -Ppre-commit -pl pm-providers/pm-provider-git` (`maven-2026-12-15-133832.log`, 942/942) and `verify -Pcoverage -pl pm-providers/pm-provider-git` (`maven-2026-12-15-133955.log`, 942/942).
- `eb2a6be57` (after merging moved `origin/main` `d12a504cb`): `verify -Ppre-commit -pl pm-providers/pm-provider-git -am` (`maven-2026-12-15-135850.log`, 9200/9200) and `verify -Pcoverage -pl pm-providers/pm-provider-git` (`maven-2026-12-15-140428.log`, 942/942).

### Owed outside (R24)

- `plan-marshall/plan-marshall-mcp`: differential test of `git.log-range` against CLI documenting the empty-intersection merge exception recorded in `GitOperations.logRange` and ADR `provider-git/023`.
- `plan-marshall/git-document-repository`: public enumeration of capability refusal reason tokens emitted by `RefusingFS` (and distinct library outcome/cause for transport `REFUSED_BY_POLICY` reasons).

## 2. Personas and skills

- **Implementation (D1–D6):** `plan-marshall:persona-implementer` (from deliverable `Persona:` lines); declared domain skills loaded: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`, plus `pm-dev-java:java-lombok` recorded in session setup (`progress.md`). Skills added for surface drift: none.
- **Self-review rounds & PR comment triage:** `plan-marshall:persona-code-reviewer`.

## 3. Hypotheses

- **D1:** Confirmed (`ProjectReads.java:523-564, 570-582` at `95926c1b`): `AndTreeFilter(PathFilterGroup, ANY_DIFF)` with `setRewriteParents(false)` intersects per-parent diffs and drops empty sets at `:555`; clean disjoint merge `M` of `A(Y)` and `B(X)` produces an empty intersection, so `logRange` omits `M` and lists `[A]` with `[Y]` (preserving `PLAN-CL-84` stranded-change guard behavior) whereas `git log M ^B -- prefix` lists `[M, A]`.
- **D2:** Confirmed (`JGitOperations.java:185-189`, verified at runtime against `de.cuioss:git-core:0.1.0-SNAPSHOT`): `worktree-branch-<sha1(refs/heads/<branch>)>.lock` in `commonDir` triggers `BRANCH_CHECKED_OUT` on `worktreeAdd` and is deleted unconditionally by `releaseBranchReservation` with no PID/owner metadata in the lock file.
- **D3:** Confirmed (`JGitOperations.java:118-137, 140-152, 192-227, 666-676`): `worktreeSha` reaches `WorktreeStatusReader.read` (`RefusingFS`) without catching `CapabilityRefusedException`, whereas pure object/ref reads (`mergeBase`, `readTreeAt`, `blame`, `mergePreview`, `diff`, `logRange`, `captureRefWrite`, `readFileOfWorkingRepository`) start no process and cannot trigger `CapabilityRefusedException`.
- **D4:** Confirmed (`GitCoreMapping.java:30-39, 65, 158-162`, runtime `RefusingFS` verification): `"closed reason tokens"` overstated library documentation (which lists tokens by example); real `fetch`/`push` stimuli emit `process_execution` and `repository_hook`, while `worktreeList`, `fetchCommit`, and `releaseBranchReservation` do not invoke `RefusingFS` entry points.
- **D5:** Confirmed (`CaptureSnapshots.java:135-164, 181-190`): `readPath` returns early at `:138-139` for `FileMode.GITLINK`, so replacing a directory `d/` holding a tracked gitlink with a regular file `d` requires the `entries.subMap(path+"/", true, path+"0", false).clear()` call at `:189` to prevent `DirCacheNameConflictException`.
- **D6:** Confirmed (`JGitOperations.java:707, 724, 741, 866-878`, `doc/Traceability.adoc:2248-2315`): `transportFailure` delegated identically to `withoutValue` from its three callers and `PM-EXEC-5` omitted `releaseBranchReservation`, explicit ADR `018`, and the D1–D5 test classes.

## 4. Findings

- **Self-review Round 1:** 4 findings (1 major: post-rewrite pre-commit & full-reactor scope note; 3 minor: `@link RefusingFS` Javadoc warning, `LoggedCommit` "every parent" wording, `provider-git.adoc` summary table `REFUSED_BY_POLICY` for `status`/`captureSnapshot`) — fixed in `d1a659ed`.
- **Self-review Round 2:** `0` open findings (`self-review: clear` at `d1a659ed`).
- **SonarCloud:** at `d1a659ed`, 2 open issues (`AaJ55TCXJpfbCch_CYbQ` `java:S1130`, `AaJ55S76JpfbCch_CYbP` `java:S125`) — fixed in `cef9188f`. Re-read at `cef9188f` and `eb2a6be57`: `0` open issues, `0` hotspots, `gate_status=OK`.
- **CI:** all required checks `SUCCESS` at `eb2a6be57` and merge-group run `49562578256` completed with `success`.
- **PR #963 comments (`coderabbit`):**
  - `PRRT_kwDOVBd2NM7EaewA` — fixed in `cef9188f` (ADR `023` differential test worded as pending), replied & resolved.
  - `PRRT_kwDOVBd2NM7EaewM` — fixed in `cef9188f` (generalized empty-intersection merge exception across Javadoc/guide/ADR), replied & resolved.
  - `PRRT_kwDOVBd2NM7EaewU` — kept `CAPABILITY_REASONS` in `GitCoreMapping` with stated reason (`git-core` out of scope per `R24`/Standing Constraints, no public enum exposed; real stimuli test pins tokens and upstream R24 request noted), replied & resolved.
  - `PRRT_kwDOVBd2NM7Eaewc` — fixed in `cef9188f` (`Generators.integers` and `Generators.localDateTimes` in `JGitOperationsRangeLogTest`), replied & resolved.
- **`review-gate` at `eb2a6be57`:** `merge_allowed=true` (`reason=all_handled`, `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`).

## 5. Reviewers

- **`coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`):** triggered `2026-12-15T13:19Z` on `d1a659ed`; reviewed at `d1a659ed` (`PRR_kwDOVBd2NM8AAAABepxljw`, 4 inline threads — all addressed and resolved). Because a qualifying review was on record under `review_complete_after_handling=true`, no re-trigger was posted for `cef9188f` or `eb2a6be57`.
- **`sourcery` (optional, `quota_limited=true`, `review_complete_after_handling=false`):** triggered `2026-12-15T13:19Z` on `d1a659ed`; refused (monthly 10,000-line OSS quota exhausted until `2027-01-01`).
- **Standing review authorization:** not needed (required reviewer `coderabbit` satisfied by `review_complete_after_handling=true` qualifying review at `d1a659ed`; `sourcery` is optional).

## 6. Operator questions

- none asked (`inbox read` on all three checks reported `mailbox_state=no_mailbox`, `delivery_state=never_delivered`, `count=0`).

## 7. Rule check

- `guard: none on this harness (unenforced)`.
- `spec_source=ledger_worktree`, `spec_differ=false` (`.plan/local/worktrees/_orchestrator/.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-15-git-facade-leftovers-2.md` read-only).
- `executor-skew: match` (`executor_version=0.1.2266`, `lane_version=0.1.2266`).
- All Section 1 rules observed: no shell file inspection commands (`cat`, `ls`, `grep`, `find`), no direct `gh` CLI usage, single command per shell call, base-sha evidence run in sanctioned detached `pv-15-git-facade-leftovers-2-base` worktree and cleanly removed before PR cleanup, `SKILL.md` re-read in full on session start and after context compaction.
- Minor self-corrected script call rejections (no source edits triggered): `sonar-gate` initially called with `plan-marshall:plan-marshall:runbook_lane` (exit 1, re-run as `plan-marshall:runbook-lane:runbook_lane`); `sonar-facts` initially passed `--rules none` beside `--open-count 0` (`confirmed_zero_with_rules`, re-run without `--rules`).
- First `pr wait-for-queue-settle` timed out at `542s` (`AWAITING_CHECKS`); second `pr wait-for-queue-settle` settled as `merged` (`2d7902b8502d41a1535e0a842f2cccd0bc70eb5f`).

## 8. Build server

- Setup preflight: `disabled` (project not enrolled; `build_routing`: `auto`; all 17 logged Maven builds ran in-process, `daemon_longpoll: 0`, fallbacks: `none`).
- No `runtime_stamp_reason` returned by `resolve`; `harness=antigravity`, `model=unknown`, `effort=unknown` stamped from landing-time `resolve`.

## 9. Residue

- None (`cleanup_owed=false`, `pv-15-git-facade-leftovers-2-base` and `.plan/local/worktrees/pv-15-git-facade-leftovers-2` removed cleanly, `fix/pv-15-git-facade-leftovers-2` pruned locally and remotely, main checkout fast-forwarded to `2d7902b8502d41a1535e0a842f2cccd0bc70eb5f`). All three `inbox read` checks reported `mailbox_state=no_mailbox`. External follow-ups are noted under **Owed outside (R24)**.
