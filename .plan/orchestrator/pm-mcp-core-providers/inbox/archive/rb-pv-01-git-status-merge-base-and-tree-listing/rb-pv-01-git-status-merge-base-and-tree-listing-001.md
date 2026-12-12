envelope_version=1
sender_type=plan
sender_id=rb-pv-01-git-status-merge-base-and-tree-listing
epic=pm-mcp-core-providers
kind=landing
created=2026-12-12T09:21:51Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-01-git-status-merge-base-and-tree-listing
epic=pm-mcp-core-providers
pr=#856
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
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

# PLAN-PV-01 — landing

Standing rules: s2 (2026-12-11). Rules that applied: R02, R06, R07, R08, R10, R11, R18, R19, R20.

Merge commit: `cd9537259c106178626ed7dec3eaae5942f29ad2` (PR #856, squash-free merge queue). Branch and both worktrees pruned; `main` advanced by the sanctioned `switch-and-pull`.

## Deliverables

All four are met as written; each "fails at `5e1cef34`" clause was proved on the detached base worktree at `5e1cef34` with the final committed test copied into it (the base tree holds no such test).

- **D1 — `git.status` with its ignored listing.** Met. Test `JGitOperationsStatusTest`; order `test-first`; failing run at `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-git/maven-2026-12-11-220507.log` (`StatusInput` missing); passing at `404bf479`. The preservation control ("`worktreeSha` … holds at `5e1cef34`") is a passing run of `JGitOperationsWorktreeTest` + `WorktreeShaDigestTest` at `5e1cef34`, log `.../maven-2026-12-11-215517.log` (10 tests), plus the HEAD control `digestIsTheUnionOfTheSets`. Commit `404bf479`, refinements in `7c143170`, `f15ffb8b`, `89a454bb`.
- **D2 — `git.merge-base` and the shared revision helper.** Met. Test `JGitOperationsMergeBaseTest`; order `test-first`; failing run at `5e1cef34`, log `.../maven-2026-12-11-213405.log` (`MergeBaseInput`, `NO_COMMON_ANCESTOR` missing); passing at `72f0fd69`. Cases: linear fork, diverged pair, self-base, `NO_COMMON_ANCESTOR`, criss-cross (newest time, then lowest id; repeated and swapped; plus an equal-time case), full `refs/...`, abbreviated, ambiguous, unknown, absent full id. `merge-base` in the `git-local-budget` read family.
- **D3 — the tree at a revision.** Met. Test `JGitOperationsTreeTest`; order `test-first`; failing run at `5e1cef34`, log `.../maven-2026-12-11-220530.log` (`ReadTreeAtInput`/`TreeEntry`/`TreeEntryKind` missing); passing at `5397ed46`. The descriptor blob through `log` + `readFile` on `commonDir` is confirmed by `readableBlobThroughLogAndReadFile`. Developer guide § The Project Reads, ADR provider-git 005–011, Traceability PM-EXEC-5, and the README ADR-directory line are in the PR.
- **D4 — `git.blame` at a revision.** Met. Test `JGitOperationsBlameTest`; order `test-first`; failing run at `5e1cef34`, log `.../maven-2026-12-11-220549.log` (`BlameInput`/`BlameLine`/`LineRange` missing); passing at `13fc9a92`. Renames followed, no copy/move detection, `BINARY_FILE` and `RANGE_REFUSED` closed, worktree untouched. `blame` in the `git-local-budget` read family.

Build: `verify -Ppre-commit -pl pm-providers/pm-provider-git -DskipTests` green before the merge head; `verify -Pcoverage -pl pm-providers/pm-provider-git -Dtest=!JGitOperationsPathTest` green at `89a454bb` (854 tests) and again after the `origin/main` merge. The deselection is a pre-existing environment failure: `JGitOperationsPathTest.commitsALinkThatReplacesATrackedDirectory` fails at `5e1cef34` too (JGit `DirCacheEntry` NPE on macOS); CI's Linux build is green.

## Personas and skills

- Per deliverable: `persona-implementer` for the production code; `persona-module-tester` for the tests; `persona-code-reviewer` for the three self-review rounds and the PR triage; `persona-documenter` for the guide/ADRs/specification edits.
- Declared skills loaded as standards: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`; `pm-documents:ref-asciidoc` for D3. No skill added for surface drift.

## Hypotheses

- The status read is one shared reader — confirmed (`JGitOperations.worktreeSha:141-149` before the change; refactored to `WorktreeStatusReader`).
- JGit reports an ignored directory collapsed — confirmed (returns `ignoredDir`, normalized to git's `ignoredDir/`).
- `RevFilter.MERGE_BASE` yields a first base for a criss-cross history — confirmed; the tie-break selects the newest base, stable across a repeat and a swap.
- `BlameCommand` attributes without a checkout, follows renames — confirmed (worktree digest unchanged; renamed line keeps its commit and `before.txt`).
- The removed-guard rule needs only commit/author/commit time — **refuted in part**: it identifies a removed line at the base commit, so `BlameLine` also carries the line number and the original path.

## Findings

- Self-review, 3 rounds: round 1 and 2 findings all closed; round 3 reported **nothing open**. Fixes included the D1 digest preservation artifact at `5e1cef34`, multi-entry sorted assertions, the untracked-directory expansion, the README ADR line, `GitOutcome`/guide/ADR doc drift, the `]`/`}` literal path narrowing, the bare-repository outcome and its test, and `resolveCommit` made package-private.
- CodeRabbit: 7 inline threads, all answered and resolved, plus 2 nitpicks (equal-time criss-cross case, historical blob-id assertion), all fixed in `89a454bb`.
- Sonar: 5 new-code issues at the first read (S1192 + 3×S1130 fixed; S6539 INFO). The operator chose the refactor (reads moved to `ProjectReads`, 25→23 dependencies) and then, since ≤20 would require splitting commit/push/fetch/worktree (out of scope), the operator endorsed the inline `@SuppressWarnings("java:S6539")` route; ADR provider-git/011 records it. Final read: 0, quality gate passed.
- The operator-selected API dismissal could not be transmitted: the marketplace `workflow-integration-sonar:sonar_rest transition` posts JSON to `/api/issues/do_transition`, which SonarCloud rejects with HTTP 400; the suppression route removed the need.

## Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling` true): reviewed the PR through head `475df088` with a marker-bearing summary (`kind=reviewed`, `coveredCommitId=475df088`, "Merge Risk Low"); all its findings are handled and its threads resolved, so the standing review authorization covers the later heads. Triggered once with `@coderabbitai review`; the later reviews were automatic; final head `ee165694` has all findings handled per `review-gate` (`merge_allowed: true`).
- **sourcery** (optional): triggered with `@sourcery-ai review`; refused on quota ("used all 10,000 reviewed lines this month; reviews resume 21 December 2026"). Not gating.

## Operator questions

1. "Sonar S6539 (INFO) … how should I proceed?" — options {Dismiss as wontfix, Refactor now, Stop}; **selected: Refactor JGitOperations now**.
2. "The refactor reduced 25→23; reaching ≤20 needs out-of-scope commit/push/fetch/worktree splitting. How should I proceed?" — options {Dismiss as wontfix, Authorize the out-of-scope split, Stop}; **selected: Dismiss S6539 as wontfix** (the API dismissal then failed; see below).
3. "The operator-selected dismissal cannot be transmitted (HTTP 400)… how should I proceed?" — options {You dismiss in the Sonar UI, Fix the sonar provider, Stop}. Free-text answer: "we not using supresswarnings annotation?" → the inline `@SuppressWarnings("java:S6539")` route was taken with a stated reason (ADR 011); the final Sonar read is 0.

## Rule check

- Guard: `guard: none on this harness (unenforced)`.
- Spec read: `spec_source: ledger_worktree`; no `spec_differ`.
- `executor-skew`: `match` (executor 0.1.2266, lane 0.1.2266).
- **One rule break, self-reported:** the first D1 edits (two source files plus two new files) were made in the **main checkout**; caught before any commit, the main checkout was restored to a clean `git status`, and every change was reapplied inside the worktree. All builds ran against the worktree.
- Shell file operations used (all inside the boundary or `.plan/temp/`): `cp`/`rm` to move the D1 files into the worktree and restore the main checkout; `cp`/`rm` to copy each committed test into the detached base tree for the `5e1cef34` evidence and to remove it again. No `git restore`, no `git stash`, no forced push.
- One notation typo (`plan-marshall:plan-marshall:ci`) returned exit 2; the correct `plan-marshall:tools-integration-ci:ci` was used after, and no source was changed for it.
- The re-read of the lane/standing rules at session start is recorded; no compaction or restart occurred.

## Build server

Setup preflight: `disabled` (project not registered; no daemon probe). Every build ran `mechanism=in_process_fallback` with `reason=disabled` — the default routing's own answer, not a degradation. No `degraded`, no launch-fault retry, no `killed` job.

## Residue

- **Owed outside** (R24): the CLI variant of the four operations (`git status --porcelain -uall --no-renames --ignored`, `git merge-base`, `git ls-tree`, `git blame --porcelain`) and the differential test against the native variant belong to `plan-marshall/plan-marshall-mcp`; the `pm-core`/`pm-runtime` ports and the consumers (PLAN-AR-05/10/11, PLAN-CL-49/58/87/83/84) are their own plans'.
- **Minor for the closing register:** `JGitOperations.worktreeSha` does not catch `NoWorkTreeException`, so a bare root escapes a method whose contract promises `UNAVAILABLE` (pre-existing; the plan's scope forbids touching the worktree lifecycle; `status` was fixed for the same input). ADR provider-git/011 also records the suppression.
- The `origin/main` merge (190 files, `ccff0955`) landed without conflicts; the run's own gates were re-run on the merge head (`ee165694`).
- The mailbox reported `mailbox_state: no_mailbox` at all three reads — the mailbox could not be shown to be present, so it is not read as "no mail".
