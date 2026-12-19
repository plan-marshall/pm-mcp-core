# Landing Analysis: PLAN-PV-13 — the git facade leftovers

epic: pm-mcp-core-providers
workstream: WS-01
pr: #945 (https://github.com/plan-marshall/pm-mcp-core/pull/945), merged at `95926c1b2229395d0c378444725c310c17ea0ac2`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-13-git-facade-leftovers-001.md`, after verifying its claims against git, the PR and the merged tree. The message
> is a lead, not a fact. PLAN-PV-13 is the specialised leftover plan of the git facade `pm-provider-git` (R22 point 3, s3).

## Deliverable Fidelity vs Spec

Corroborated: PR #945 reads `merged` through `ci pr view` (merge commit above, squash), 24 files (+978/-162), all in
`pm-providers/pm-provider-git` plus `doc/Traceability.adoc`; no POM is touched. `review-gate` (re-read on #945): 0 unresolved
threads, 0 body findings, `merge_allowed: true` (`all_handled`), the same as the message states. The lane is `runbook`
(harness `antigravity`; `model` and `effort` are `unknown`); `guard: none`.

**The message counts `deliverables_done=2` of 5.** That count is the lane's own reading of its Done-when clauses, and it is
honest: three deliverables carry sub-clauses it reports as "not fully met as written" because the base already behaved as the
new rule requires (L1-2) or the new test cannot compile at the base (L2-4). By reading, the code of all five deliverables is
merged; the row ships (the PR is merged). What is not met is stated per row.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 transport refusals carry no mapping prefix | shipped; one Done-when unmeetable (L1-2) | `transportFailure` is now `withoutValue(failed)` (`JGitOperations:867-869`, *re-read*), `remoteRefused` is gone; four `JGitOperationsTransportTest` cases fail at the base by reading (real library causes, exact details). The library-limit replacement is a regression guard that cannot fail at the base. |
| D2 capability refusals on every arm | shipped; two Done-when sub-clauses unmeetable (L1-2, L2-4) | `worktreeAdd/List/Remove`, `releaseBranchReservation`, `initCache`, `fetchCommit`, `readFile` route through `withoutValue`; `captureSnapshot` gains the `CapabilityRefusedException` arm; four real-repo tests are red at the base. Three mock tests stub the library with the same two literal tokens. |
| D3 range log answers what `git log` answers | shipped; **the spec contradicts itself (L1-1, major)** | `AndTreeFilter(PathFilterGroup, ANY_DIFF)` with `setRewriteParents(false)`; `changedPaths` is the intersection of the per-parent diffs (`ProjectReads:545-582`, *re-read*). A clean merge of disjoint changes is dropped (L3-2), documented in ADR 023. |
| D4 snapshot of a directory replacing a tracked file | shipped | the early "refused location" return is gone; a real directory drops the replaced entry (`CaptureSnapshots:146-163`, *re-read*); `directoryReplacingTrackedFile` and the gitlink case. The prefix clear at `:189` is not killed by any test (L2-3). |
| D5 release of a left branch reservation | shipped; **its recovery is not executed by any test (L2-1, major)** | `GitOperations.releaseBranchReservation` and the `JGitOperations` delegation; ADR provider-git/024 records the smaller correction. The tests reach `NOT_FOUND`, `REFUSED_BY_POLICY`, `NOT_A_REPOSITORY` and an `EasyMock` stub only. |
| no claim outruns the evidence | met by form | ADR 023 and 024 state their assumptions; the message states its three `order: none` sub-clauses rather than claiming them. |
| build and Sonar | reported met | 18,133 tests, Sonar 0 open issues and gate OK, 88.2 % new coverage are the message's; not re-run. |

Surface: five files changed that no entry names or names differently: `CommitPathRefusals.java` (production; D4 explains it, its
`resolveConfined` extraction is behaviour-preserving, leaf), the new `JGitOperationsMockCapabilityTest` (D2), the new
package-private test-seam constructor `JGitOperations(RepositoryOperations, WorktreeOperations)` (`:91-94`, *re-read*), ADR `016`
(D4 text) and the two new ADRs the spec named `NNN` (taken at `023` and `024`). `GitIdentity.java` is declared and untouched (no
change was needed, L1-2). `pom.xml`, the watch files and the specification files are correctly untouched.

Process notes recorded in the message, none a defect: CodeRabbit reviewed three heads (9 inline threads and 2 body items, 2 of
them answered as refuted with a reason); Sourcery refused each time on its quota; one Linux-only CI failure (a missing global
git identity) was fixed in `b15b8c24c`; one Sonar `S1130` was fixed; three builds hit their timeout bound and were split into
`test-compile` and `module-tests`; the build server was off for the whole run (44 in-process Maven calls).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf. It wrote nothing and ran no build or test. It read the
  git-core library checkout `673930d`, not the SNAPSHOT jar the build resolves (the reason-token set and the policy-refusal
  causes are checked against the checkout only). Its `git grep` printed lines of tracked ledger files; none was used as evidence.
- **Verdict:** layer 1: one contradiction in the spec (**major**) and two Done-when clauses that cannot be met; layer 2: all five
  deliverables trace to code and mostly to non-vacuous tests, **one major** (D5's recovery is unexecuted) and four minors; layer 3:
  **no blocker, no major**, five minors. **Two majors, both spec-or-test gaps, no crash or data-loss defect.** Not placed: no staged
  plan sits on this surface (see Reconciliation Actions).
- **Re-read by the orchestrator at the cited lines of `95926c1b2`:** `ProjectReads:540-590` (the filter, `changedPaths`,
  the empty-set drop), `JGitOperationsWorktreeTest:276-330` (the three D5 tests), `JGitOperationsMockCapabilityTest:36-60`,
  `GitOperations:88-105` and `:266-272` (the release contract and the `logRange` Javadoc), `provider-git.adoc:298-304`,
  `JGitOperations:91-94` and `:864-870`, `CaptureSnapshots:138-192`, and the merge diff stat with the declared-versus-changed lists.
  Not re-read, kept as leads of the leaf: the library sources (`RefusingFS`, `LinkedWorktrees`, `JGitWorktreeOperations`,
  `CapabilityRefusedException`), `JGitOperations:134-189` and `:657-686`, `GitCoreMapping:34-36` and `:65`/`:158-162`, ADR 018,
  023 and 024 bodies, the `Traceability.adoc` rows, every test body other than the three above, and every build, coverage and
  Sonar result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | **major** | **D3 contradicts itself.** D3(b) says a merge that differs from every parent is listed with the paths in which it differs from every parent, and the Done-when says `changedPaths` is never empty and the walk answers what `git log <head> ^<base> -- <prefix>` answers. A clean merge M of disjoint changes (local A changes Y, origin B changes X, M = X+Y) differs from A on {X} and from B on {Y}: the intersection is empty, and `git log` lists M because M is TREESAME to neither parent. The two clauses cannot both hold. The landing resolved it by dropping M and recorded it in ADR 023; the spec premise was unsound, not the work skipped (code at `ProjectReads:555`, *re-read*). |
| L1-2 | minor | Three Done-when sub-clauses say "each new test fails at `ad823100`" and cannot hold, because the base already behaved as the new rule requires: the library 16 MiB limit was never prefixed (the old test was weak, the replacement is a guard), `fetchCommit` was already a bare pass-through once D1 chose "no remote class", and `GitIdentity.resolveCommit` was correct (the two identity rows exercised correct code). Clauses that say nothing a test can fail on, not skipped work. |
| L1-3 | minor | D1(b) forbids deriving a class by matching message text; D2 requires the capability class on the fetch, push and worktree arms. The library gives no distinct outcome there, only `detail == reason token`, so D2 needs an exact string match. The library documents the tokens only as "e.g." (`CapabilityRefusedException`), not as a closed set (leaf, checkout). |
| L1-4 | minor | D5's premise holds by the leaf's reading of the library (the reservation is a deterministic `worktree-branch-<sha1>.lock` file in the common dir; only `releaseBranch` removes a stale one). The Done-when "a left reservation makes the next `worktreeAdd` answer `BRANCH_CHECKED_OUT`; after the correction the recovery works" was therefore testable with a fixture file, and was skipped by choice, not by a false premise; ADR 024 lists it as an assumption. |
| L1-5 | info | `mergeOfTheBaseSide` was to be renamed so name and assertion agree; the name is unchanged but its `DisplayName` and assertion (`isEmpty`) now agree. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | **major** | **D5's one behaviour is not exercised against the real library.** `releasesBranchReservation` (`JGitOperationsWorktreeTest:278-292`, *re-read*) reaches `NOT_FOUND`, `REFUSED_BY_POLICY` and `NOT_A_REPOSITORY` only; `delegatesBranchReservationReleaseOnSuccess` (`:296-313`, *re-read*) is an `EasyMock` stub returning `ok(refName)` that the test then asserts, so it proves only that the facade does not drop the value; `liveCheckedOutBranchIsUnaffectedByReservationRelease` (`:317-329`, *re-read*) has no reservation file, so `NOT_FOUND` is trivial. The path stale file, `BRANCH_CHECKED_OUT`, release `OK`, add `OK` is never run, and neither is "an unrelated reservation of a live add is not released". The message names this as its `order: none` sub-clause. |
| L2-2 | minor | The three `JGitOperationsMockCapabilityTest` cases (`worktreeList`, `fetchCommit`, release) stub the library with the same two literal tokens the production set contains (`:36-60`, *re-read*), so they prove "token in the set gives the prefix", not that the library emits those tokens. The real-library counterparts exist for fetch, `worktreeAdd`, `worktreeRemove` and `captureSnapshot` and are non-vacuous. The tests carry the one-line "literal contract" comment. |
| L2-3 | minor | The `NavigableMap.subMap(path + "/", path + "0").clear()` at `CaptureSnapshots:189` (*re-read*) is correct (`/` is 47, `0` is 48), but no test notices its removal: `fileReplacingTrackedDirectory` passes without it because each tracked descendant is a missing path removed by its own read. It matters only for a descendant `readPath` skips, such as a tracked gitlink under a directory replaced by a file, which is untested. |
| L2-4 | minor | The message says `worktreeListCapabilityRefused` and `fetchCommitCapabilityRefused` "passed at the base". By reading they could not: `worktreeList` and `fetchCommit` answered without the prefix, and the test cannot compile at the base because the two-argument constructor is new (`:91-94`, *re-read*). The message's own parenthesis says the constructor did not exist, so the statement is loose rather than false; the clause is unmeetable, as in L1-2. |
| L2-5 | minor | The range-log reading is written in three places and says different things: `GitOperations:269-271` and `provider-git.adoc:301-303` (*re-read*) say a merge that differs from every parent is listed and `changedPaths` is never empty; ADR 023 states the disjoint clean merge is not listed. The spec asked for one reading, written once and pointed to. |
| L2-6 | minor | The `PM-EXEC-5` traceability row gained ADR 023 and 024 links but still lists only `worktreeAdd`, `worktreeList` and `worktreeRemove` as the delegated operations, does not name `releaseBranchReservation`, and does not list the new test classes under "Verified by" (leaf). |
| L2-7 | info | D1 to D4 trace to merged code and to tests that fail under a mutation of the new line by reading: `pushWithPrePushHookIsCapabilityRefusal` (`@EnabledOnOs`), `pushWithMultipleDestinationsCarriesNoMappingPrefix`, `invalidRemoteUrlCarriesNoMappingPrefix`, `refusedRemoteCarriesNoMappingPrefix`, `captureSnapshotCapabilityRefused`, `mergeOfBaseIntoHeadWithOriginChangeIsNotListed`, `mergeWithResolvedConflictListsOnlyResolvedPath`, `untouchedIntermediateCommitPreservesStoredParent`, `directoryReplacingTrackedFile`, `gitlinkDirectoryIsKeptUntouched`. |
| L2-8 | not shown | Whether each new test fails at `ad823100`, the 18,133 tests, Sonar, the coverage gate, and whether the base gave a wrong tree or an exception for a directory over a file are run results, not re-shown. The nine CodeRabbit threads and two body items are third-party text the leaf did not fetch. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | minor | The capability class is the exact-match set `{repository_hook, process_execution}` mirrored in `GitCoreMapping.CAPABILITY_REASONS` (`:65`, `:158-162`, leaf). The library documents the tokens as "e.g.", while the Javadoc, ADR 018 and the guide say "closed"; a third upstream reason silently loses the prefix and no test pins the mirrored set against the library (the tests' literals equal the production literals). The message lists the public token set as owed upstream. |
| L3-2 | minor | A clean merge whose parent-diff intersection is empty is dropped (`ProjectReads:555`, *re-read*), where `git log M ^B -- prefix` lists it; the range log is then not equal to the command-line form `PM-EXEC-5` says it must answer like. The authoring commit A is listed, so the stranded-change guard sees the change; the behaviour is deliberate and in ADR 023, and it is L1-1's consequence. |
| L3-3 | minor | `worktreeSha` catches `JGitInternalException`, a superclass of `CapabilityRefusedException`, and answers `FAILED` "unavailable: ..." with no capability class (leaf, `JGitOperations:134-136`), against the class Javadoc, ADR 018 and the guide, which say every operation prefixes a capability refusal. Trigger: `worktreeSha` on a repository with a clean filter configured and a same-size modification. |
| L3-4 | minor | `releaseBranchReservation` deletes the reservation file whoever created it (`LinkedWorktrees:205-211`, leaf), so a call during a concurrent `worktreeAdd` of the same branch removes the live lock and lets a second add pass the check; the Javadoc (`GitOperations:95-103`, *re-read*) says only "left behind by a process that ended" and carries no warning. A live checked-out branch is unaffected (`NOT_FOUND`). |
| L3-5 | minor | `transportFailure` is a pure alias of `withoutValue` (`JGitOperations:867-869`, *re-read*) with its own Javadoc describing special transport behaviour; three call sites carry no extra logic. Dead indirection. |
| L3-6 | info | Checked correct by reading: the capability catch precedes the `JGitInternalException` arm in `status`, `commit` and `captureSnapshot`; the `RevWalk` filter plus `setRewriteParents(false)` keeps the stored parents; the limit now breaks right after the limit-th commit; `resolveConfined` is behaviour-preserving for the commit's refusals; `insert` clears descendants for every inserted file or link in both directions. No octopus merge, multiple-prefix or root-commit case under the new `changedPaths` is tested. |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Code Standards | `Optional` is a return type only (`resolveConfined` returns `Optional<Path>`, `@Nullable` on the parameter); no generic `Exception` | conforms |
| CLAUDE.md Code Standards | A record of four or more components carries `@Builder`; static-only classes are `@UtilityClass`; no `LogRecord` needed (the diff logs nothing) | conforms |
| CLAUDE.md Code Standards | JUnit 5 only; EasyMock doubles, no new hand-written fake; no hand-written `Dispatcher`; no AAA comments | conforms |
| CLAUDE.md Code Standards | Generator data, a contract literal said so | conforms, one minor (`remote.git`, `cache.git`, `second-remote.git` carry no comment) |
| CLAUDE.md Code Standards | OS-specific behaviour uses `@EnabledOnOs` | conforms (the pre-push hook test) |
| CLAUDE.md Dependencies | No POM edit; `pm-provider-git` depends on `pm-core` only among product modules | conforms |
| CLAUDE.md Code Standards | Assertion messages of 20 to 60 characters | conforms by a scan of single-line messages; a message split over lines was not scanned |
| CLAUDE.md Module Documentation | Every changed contract is documented and the docs say what the code does | deviates, minor (L2-5, L3-3, L3-4, L2-6) |
| spec R10 | Every correction is proved by a test that fails first at the base | not shown by reading (L1-2, L2-1, L2-4) |

## Metrics and Anomalies

`total_tokens`, `model` and `effort` are `unknown` in the message: `landing-check` reports `complete: false` with those three keys
missing, as for PLAN-PV-14 and every earlier landing of this epic; logged in this reconciliation's decision line and not a new
defect. Sonar: 0 open new issues, gate OK per the message (`S1130` fixed on the way); not re-verified. `review-gate` re-read at
0/0/0. `surface_delta` is `unmeasured`; the declared-versus-changed comparison above was made by hand. `guard: none on this
harness (unenforced)`, so "all kept" is not claimed. The message also records that nine builds ran per pushed head and three
hit a timeout bound; none failed on content.

## Routing and Merge Behavior

Merged through the merge queue as a squash. PLAN-PV-13 ran alone in WS-01 and beside no plan that touched `pm-provider-git`;
`origin/main` moved during the run and was merged in four times before the enqueue. Owed outside this epic (from the message):
`git-document-repository` / `de.cuioss:git-core` (a distinct library outcome or enumerated cause for the transport
`REFUSED_BY_POLICY` causes beyond `RefusingFS`, and a public enum or constant set of `RefusingFS`'s reason tokens, which is the
seventh change request anticipated in this epic); `plan-marshall-mcp` (a host-level differential test of `git.log-range` against
`git log <head> ^<base> -- <paths>`, and the assembly-level check of the `PLAN-CL-84` stranded-change guard); and an on-disk
stale-reservation integration check (`BRANCH_CHECKED_OUT`, release, `OK`), on which D5 relied on `git-core`'s `LinkedWorktreesTest`.

## Reconciliation Actions

- Queue row `PLAN-PV-13` transitioned to `shipped`, stamped `pr=945`, `landing=landings/PLAN-PV-13.md`,
  `plan_marshall_plan_id=rb-pv-13-git-facade-leftovers`; the inbox message archived. The row was `running`, operator-confirmed.
- **Unblocks:** nothing; PLAN-PV-08 still waits on PLAN-PV-06 (held on PLAN-CL-51 D1). Both launch slots are free.
- **Two majors, NOT placed** (plan profile `default`: no follow-up becomes a spec without the operator's word, and no staged plan
  sits on `pm-provider-git` that could take it under the leftover rule): L1-1 with its documentation consequence (L2-5, L3-2),
  and L2-1 (the D5 recovery test). Both are recorded as an Open Defect in `epic.md` with the proposed placement, and put to the
  operator in this turn.
- Kept in this record (minors and infos are not chased): L1-2 to L1-5, L2-2 to L2-8, L3-1, L3-3 to L3-6. Of these, L3-3 (a
  capability refusal read as `unavailable` in `worktreeSha`) and L3-4 (an unconditional release that can drop a live add's
  lock) are the two with an effect on behaviour.
