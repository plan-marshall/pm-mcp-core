# Landing Analysis: PLAN-PV-09 — The trial merge, the diff, the range log and the capture

epic: pm-mcp-core-providers
workstream: WS-01
pr: #872 (https://github.com/plan-marshall/pm-mcp-core/pull/872), merged at `3a6b9a8e053e51c228192933f80cfdc6b1e2e612`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-09-git-trial-merge-diff-hunks-and-path-log-001.md`, after verifying its claims against git, the PR, the lane's
> own progress file and the merged tree. The message is a lead, not a fact.

## Deliverable Fidelity vs Spec

Corroborated: PR #872 reads `merged` through `ci pr view`, merge commit above, one parent, 21 files (+2875/-46), all in
`pm-providers/pm-provider-git` plus `doc/`. `review-gate` for the PR: 0 unresolved threads, 0 body findings,
`merge_allowed: true`. The lane is `runbook` (harness `opencode`, model `deepseek-v4.1-flash/high`); its evidence set
was read: the progress file (59 lines) corroborates gates, the Sonar rounds (6 → 1 → 0, gate OK) and the
CodeRabbit round (5 inline findings, all answered and resolved, fixed in `4bffa8e5`). `.plan/temp/guard.log` does not
exist (`guard: none`). Test counts were counted by `@Test` at the merge commit: TrialMerge 15, Diff 13, RangeLog 13,
Snapshot 9, as the lane says; the PR body's 14 and 8 are stale.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `git.merge-preview`, the trial merge | shipped, with caveats (L2-1 the criss-cross fixture is conflict-free; L3-5, L3-6, L3-9) | `ProjectReads.mergePreview` (`:303-345`), `InMemoryInserter`, rename post-processing, `JGitOperationsTrialMergeTest` |
| D2 `git.diff` | shipped, with caveats (L2-2 no type-change test) | `ProjectReads` `:434-512`, `JGitOperationsDiffTest` |
| D3 `git.log-range` | shipped, with a **defect** (L3-1) and a spec premise that contradicts itself (L1-1) | `ProjectReads.logRange` (`:518-556`), `JGitOperationsRangeLogTest`, ADR 015 |
| D4 `git.capture-snapshot` and `git.capture-ref-write` | shipped, with a **defect** (L3-2) and untested claims (L2-4) | `CaptureSnapshots`, `JGitOperationsSnapshotTest`, ADR 016 |

Process deviations recorded, none a defect of the code: the rename post-processing sits inside the single D1 commit
(`de09c92b`) where the spec asked for a second one; the lane's two `python3 - <<EOF` heredocs broke the Shell rule
(the lane records both); the PR body says the pre-commit rewrite of a `pm-core` test was its own commit `bae5e9f2`, but
that commit is not an ancestor of the merge and the merge diff touches no `pm-core` file (re-read: `git merge-base
--is-ancestor` negative; the merge stat carries 0 `pm-core` paths; no effect on the tree).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, `[DISPATCH]` record from
  `effort resolve-target`) — reason: every full-ship landing gets its own leaf. It read the merge commit with
  `git show 3a6b9a8e:<path>`; no write, no build, no test run.
- **Verdict:** layer 1: 4 findings (1 major, 1 minor, 2 info); layer 2: 9 findings (2 major, 5 minor, 2 info) plus 1 not
  shown; layer 3: 2 major, 9 minor, 2 info, 3 not shown. No blocker. The two layer-3 majors are reported to the operator.
- **Re-read by the orchestrator at the cited lines of `3a6b9a8e`** (every point marked *re-read* was opened at its
  `file:line`; the others are unverified leads of the leaf): `ProjectReads.logRange` and `changedPaths`
  (`:518-580`), `JGitOperationsRangeLogTest.mergeOfTheBaseSide` (`:138-151`), `CaptureSnapshots.readPath`
  (`:128-159`), `CommitPathRefusals.isRefusedLocation` (`:72-98`), ADR `015` (`:15-55`), `GitPathRule.isRefused` at the
  parent (`:39-50`), the record compact constructors in `GitOperations` (`:622-635`, `:655-659`, `:678-682`,
  `:727-730`), the catch arms of `JGitOperations.captureSnapshot` (`:821-830`) and `worktreeSha` (`:134-148`), the
  criss-cross fixture (`:184-203`), and the `ProjectReads` length (581 lines).

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | major | The D3 premise contradicts itself. It asks for "a merge commit that brings a change under the prefix" to be listed, and also owes the CLI variant `git log <head> ^<base> -- <paths>` and says the walk lists what that lists. Git's default simplification prunes a merge that is TREESAME to one parent, so both cannot hold; Done-when D3 ("exactly the commits ahead that touch a prefix") does not say which reading wins. The lane chose the first reading (ADR 015 `:38-42`, *re-read*), so the native operation now differs from the owed CLI variant. |
| L1-2 | minor | D3 asks for the PV-01 shared path rule and the prefix `.marshall/epics/` with a trailing separator. The shared rule refuses a trailing separator (`GitPathRule.java:41` at the parent, *re-read*). The lane narrowed the rule for `logRange` alone (`ProjectReads.java:525`, *re-read*), so `logRange` accepts `src/` and `diff` refuses it. |
| L1-3 | info | The Expected Surface was written before PV-01's ADR 010 homed new reads in `ProjectReads`; `CaptureSnapshots`, `InMemoryInserter`, `ProjectReads` and `doc/specification/timeouts/01-job-budgets-and-waits.adoc` are in the diff and not declared. The PR body discloses all four. The spec premise was stale, not the landing. |
| L1-4 | info | The hypotheses are correctly labelled: the `Formatter`-only inserter refuted (ADR 012), the `ResolveMerger` refusing several merge bases confirmed from the JGit bytecode. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | minor | D1 traces to code and tests that can fail; the above-limit case (7001 added paths, with a below-limit control) discriminates. The criss-cross fixture (`:186-203`, *re-read*) is conflict-free and both merges have equal trees, so it proves only that the merge does not throw and writes no loose object; it cannot show that the virtual base changes a conflict result. The narrowed `PM-WATCH-PHASE-86` and the Traceability lines cite "criss-cross" fixtures as more than that. |
| L2-2 | not shown | D2 traces (13 tests). No test covers a type change (file to symlink or gitlink at one path): `changedFile` takes the entry kind from the new mode only. What JGit yields for it is not shown by reading. |
| L2-3 | major | `JGitOperationsRangeLogTest.mergeOfTheBaseSide` is named "a merge on the base itself is not listed" and asserts `List.of(merged)` — the merge IS listed (`:138-151`, *re-read*). It pins the output that L3-1 shows to be a false positive, under a name that says the opposite. |
| L2-4 | minor | D4's five spec cases are tested (9 tests). The developer guide and ADR 016 also claim that a gitlink keeps its entry, a link keeps its link mode, the executable bit, an absent path is removed, and that a missing `user.name`/`user.email` is `FAILED`. The one link test (`parentLinkIsNeverFollowed`) asserts only that outside content is absent; no test asserts a link or gitlink entry, a deleted tracked file or the identity-missing arm. |
| L2-5 | minor | The lane's account of ADR 015 ("a walk with `PathFilterGroup` + `ANY_DIFF` does not list what `git log -- <paths>` lists") is the wrong way round: the ADR's own text (`:21-25`, `:48-50`, *re-read*) says the walk prunes the merge **as git's default simplification does**, i.e. it lists what git lists. What failed was the spec's own acceptance case. The replacement diverges from git (L3-1). |
| L2-6 | minor | The PR body's test counts (14, 8) and its "two review rounds" are stale against the narrative and the code. |
| L2-7 | minor | The PR's account of `bae5e9f2` is not borne out by the merge (see above); the file at the merge already shows the rewritten indentation, so there is no effect. |
| L2-8 | minor | "One commit per concern" holds approximately: the rename post-processing is inside the D1 commit and D2's record-builder tests landed with D3's commit. ADR 013 still states the spec's two-commit shape. |
| L2-9 | minor | The test-first evidence is a compile error at `5e1cef34` (the operation did not exist), not a failing assertion; a Done-when met by form is reported as met by form (the spec's own rule). The PR reports "met". |
| L2-10 | info | Every other changed file is explained by a deliverable or by a disclosed surface delta; no unexplained file. The review fixes of `4bffa8e5` are borne out by the code. The Expected-Surface files `GitOperationsContractTest`, `AbsenceContractsTest` and `JGitOperationsFixtures` are not in the diff. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | major | `logRange` selects each commit by its diff against its FIRST parent (`ProjectReads.java:546`, `changedPaths` `:562-577`, *re-read*). A merge of the base into the head (`git merge origin/main` on a branch whose first parent is the local tip) is not on the base, and its first-parent diff contains every path the base changed under the prefix. Input: head = M (parents: local tip, origin tip), base = origin tip, prefix `.marshall/epics/`. Effect: M is listed with upstream-owned paths as `changedPaths`; `git log head ^base -- prefix` omits it. The stranded-change guard (PLAN-CL-84), which names the paths, would refuse on files that are already pushed. The test pins exactly that output (L2-3). The owed differential test (outside this epic) would show the same difference. |
| L3-2 | major | `CaptureSnapshots.readPath` returns early for any path whose worktree location is a real directory (`:142`, `isRefusedLocation` refuses a directory, `CommitPathRefusals.java:90-91`, *re-read*) BEFORE the absent-path arm that removes the entry (`:156-158`). Input: a tracked file `d` replaced in the worktree by a directory `d/` holding new files. The tracked entry `d` stays in the stage-0 map while untracked `d/x` is added, so the in-core `DirCache` holds a file entry and directory entries under one name. Only the reverse (a link replacing a directory, `:151`) is handled. Effect: a wrong snapshot tree or an exception from the cache or tree writer; which of the two is not shown by reading. Untested. |
| L3-3 | minor | `captureSnapshot` on a bare repository: `readDirCache` / `getWorkTree` throw `NoWorkTreeException` (an `IllegalStateException`), which the catch arm (`JGitOperations.java:827`, *re-read*) does not list; a raw exception leaves an operation that promises closed outcomes. It repeats the PV-01 `worktreeSha` arm (`:148`, same missing type, *re-read*) instead of fixing it. |
| L3-4 | minor | `log` vs `resolveCommit` (PV-01 minor, still present): `JGitOperations.log` (`:722-745`) resolves inline, `logRange` through `GitIdentity.resolveCommit`. A full 40-hex id absent from the repository is `FAILED` through `log` and `UNKNOWN_REVISION` through `logRange`. PV-09 did not repeat the fork. |
| L3-5 | minor | `mergePreview` ignores the boolean result of `merger.merge(...)` and derives `clean` from the three result sets (`:328-337`). Whether `ResolveMerger` can return false with all three empty is not shown by reading. |
| L3-6 | minor | The rename post-processing runs one whole-tree `DiffEntry.scan` plus `RenameDetector.compute` per conflicted path (`renamedTarget` `:400-420`): O(conflicts × tree). The wall-clock effect is not shown. |
| L3-7 | minor | `DiffInput` (`GitOperations.java:657`), `ChangedFile` (`:680`) and `LogRangeInput` (`:729`) null-test components that carry no `@Nullable` (*re-read*): the project rule says a may-be-absent component is `@Nullable`. It repeats the PV-01 `StatusInput` pattern. |
| L3-8 | minor | `MergePreview(clean, conflictedPaths)` documents "clean, that is whether the list is empty" but its compact constructor does not enforce it (`:627-635`, *re-read*): `new MergePreview(true, List.of("a"))` is accepted. |
| L3-9 | minor | `ProjectReads.java` is 581 lines over six concerns (merge base, tree read, blame, trial merge, diff, range log), 380 of them added here; the code-organization indicator is over 500 lines. ADR 010 makes it the standing home of every future read. |
| L3-10 | minor | Snapshot fidelity against `git add -A` is not shown: an untracked nested repository is refused as a directory and omitted (git records a gitlink); the mode comes from `Files.isExecutable`, not from the tracked mode or `core.fileMode`; the content is inserted without eol or attribute conversion. Not tested, not recorded in ADR 016. |
| L3-11 | info | Resource handling is sound by reading: the merger closes the in-memory inserter, every `RevWalk`/`TreeWalk`/`DiffFormatter` is in a try-with-resources. `InMemoryInserter`'s reader filter bypasses the in-memory map for size reads; `ResolveMerger` does not make one today, so no miss is reachable, and a newer JGit that adds one would turn it into a `FAILED`. |
| L3-12 | not shown | `captureRefWrite` accepts a plan id containing `/` (`Repository.isValidRefName` allows nested names); with `refs/pm-mcp/captures/a` present, creating `.../a/b` falls to `FAILED`, not `PATH_REFUSED`. Whether plan ids may carry `/` is not stated in the spec. |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Code Standards | Absence: a may-be-absent component is `@Nullable` | deviates (L3-7) |
| CLAUDE.md Code Standards | A record of four or more components carries `@Builder` | conforms (`DiffInput`, `ChangedFile`, `DiffHunk`, `LogRangeInput` carry it) |
| CLAUDE.md Code Standards | Static-only class is `@UtilityClass`; `package-info` with `@NullMarked`; no generic catch or throw | conforms |
| CLAUDE.md Code Standards | Logging holder and `LogAsserts`; no new logging | conforms (no production logging added) |
| CLAUDE.md Code Standards | JUnit 5 only; generators; assertion messages of 20 to 60 characters | conforms (scan of the five test files) |
| CLAUDE.md Dependency Rules | No `pom.xml` edit, `pm-core` never on JGit, no process start | conforms |
| CLAUDE.md Module Documentation | Developer guide and one ADR per decision | conforms (ADRs 012-016) |
| ref-code-quality | Class over 500 lines or 20 methods | deviates (L3-9) |
| CLAUDE.md Build Rules | Compiler `failOnWarning` | not shown by reading (CI green per the PR) |
| Spec R10 | Each operation proved by a test that fails first | not shown by reading (L2-9) |

## Metrics and Anomalies

`total_tokens` and `plugin_version` are `unknown` in the message: `landing-check` reports `complete: false` with those two
keys missing (the same incompleteness as every earlier landing of this epic). Wall-clock: the run spanned two days
because CodeRabbit refused on quota six times (the lane waited 90 minutes between triggers); no work was lost.
Sonar: 0 new issues, gate OK. The review that landed was at `a58f2ff`; three later heads carried no new review, and every
finding of it was fixed in `4bffa8e5`.

## Routing and Merge Behavior

Merged through the merge queue (`merge_group` run success). No rebase conflict, no overlap with PLAN-PV-11, which ran
beside it on disjoint surfaces. Branch and worktrees removed by the lane.

## Reconciliation Actions

- Queue row `PLAN-PV-09` transitioned to `shipped`, stamped `pr=872`, `landing=landings/PLAN-PV-09.md`,
  `plan_marshall_plan_id=pv-09-git-trial-merge-diff-hunks-and-path-log`; the inbox message archived.
- Two layer-3 majors (L3-1, L3-2) and the two layer-2/layer-1 findings that share L3-1's root (L1-1, L2-3, L2-5) are
  reported to the operator; no fix plan is staged without the operator's word (plan profile `default`).
- PLAN-PV-10 becomes admissible: its dependency is satisfied; it rewrites the files L3-1 to L3-3 sit in.
