# PLAN-PV-09: The git contract adds a trial merge, the diff hunks between two revisions and a path-limited log of the commits not on a base

epic: pm-mcp-core-providers
workstream: WS-01-git-contract
lane: runbook
package: none (new work; operator decision G3 of 2026-12-11. These are the contract operations of PM-EXEC-5 that the planned plans PLAN-CL-43, PLAN-CL-84 and PLAN-CL-85 of the epic `pm-mcp-core-closure` consume)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-09-git-trial-merge-diff-hunks-and-path-log.md` and is queued as one row file, `queue/PLAN-PV-09.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R18, R19, R20, R24. (R10: each operation is proved by a test that fails first. R12 does not apply unless a deliverable logs a record. R03 and R04 do not apply: the native variant reads the repository with JGit, without HTTP. R05: the trial-merge section of the specification is condensed where this plan implements it.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-git/doc/developer/provider-git.adoc` (the contract's operation groups); ADR directory `pm-providers/pm-provider-git/doc/adr/provider-git/` (next free number at the outline, R11); layout: workstream WS-01.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The git contract `GitOperations` of `pm-provider-git` has no trial merge, no diff and no log limited to a range and to paths. Three planned plans of the closure epic need one each. The re-planning trigger `merge_conflict` counts the conflicted paths of a trial merge of the plan branch with the base. The specification states that merge as "one operation of the git contract with both variants" that changes neither the worktree nor the object database. The fix attribution maps the lines a fix changed forward to the `raised_at_head` of a finding, and it reads the size of each fix from git. Both need the hunks of a diff between two revisions. The stranded-change guard of the shared epic worktree refuses when commits under `.marshall/epics/**` have not been pushed, which needs the commits that touch a path and are not yet on a base. This plan adds the three reads to the contract and serves them natively on JGit, so that each consumer calls a contract operation and needs no job. The CLI variant belongs to the assembly and is owed outside.

## Provenance

- New work with no old deliverable. Operator decision G3 of 2026-12-11 (`pm-mcp-core-closure/restructure/decisions-2026-12-10.md`, § Operator answers of 2026-12-11 (grilling pass)) assigns the three operations: deliverable 1 is the trial merge (for PLAN-CL-43 deliverable 2), deliverable 2 the diff hunks (for PLAN-CL-85, the fix balance), deliverable 3 the path-limited log (for PLAN-CL-84 deliverable 1, the stranded-change guard).
- Consumers, each carrying its own use in its own plan (not carried here). PLAN-CL-43 counts the conflicted paths against `conflict_min_files`. PLAN-CL-85 maps a finding's line forward to `raised_at_head` and reads `lines_added`, `lines_removed` and `binary_files`. PLAN-CL-84 builds the guard `ledger_changes_stranded`, which names the paths. Each consumer reaches the operation through its own port. `pm-core` and `pm-workflow` may not depend on `pm-provider-git`.
- Owed outside: the CLI variants (`git merge-tree --write-tree --name-only -z` under `LC_ALL=C`, `git diff --unified=0 --no-renames`, and `git log <head> ^<base> -- <paths>`). Also owed is the differential test that the requirement `14-implementation` asks of every contract with two variants, including the CLI half of `PM-WATCH-PHASE-2` (a non-English locale). Both go to `plan-marshall/plan-marshall-mcp`, where the assembly serves the CLI variant.

## Deliverables

Three deliverables, one commit per concern, in this order. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

The revision rules are shared with PLAN-PV-01. If PLAN-PV-01 has landed when this plan starts, its revision handling for `git.merge-base` is reused unchanged: the identity checks of `GitIdentity` and the closed outcome for two histories without a common ancestor. No second rule is written. If it has not landed, read `GitIdentity` and `JGitOperations.log` (`:713-745`) and apply the same rules: an ambiguous revision is `GIT_IDENTITY_AMBIGUOUS`, an unknown one `UNKNOWN_REVISION`, an abbreviated id is refused as `log` refuses it, and a full id that reaches another commit is `GIT_IDENTITY_MISMATCH`. In that case the new outcome for unrelated histories is added here, and PLAN-PV-01 takes it over. The progress note says which case held.

1. **`git.merge-preview`, the trial merge.** (a) Verify first. Read Phase Workflows § Trial Merge (`doc/specification/phase-workflows/08-dynamic-re-planning.adoc:64`), the trigger row `merge_conflict` (`:53-56`), `PM-WATCH-PHASE-2` and `PM-WATCH-PHASE-86` (`doc/implementation-watch/phase-workflows.adoc:97-110`, `:283-292`), and say in the progress note two things. First, whether JGit's `ResolveMerger`, which the section names, handles a criss-cross history (several merge bases), or whether `RecursiveMerger`, its subclass, is needed so that the parity that `PM-WATCH-PHASE-86` asks with `git merge-tree` holds. Second, how the in-core merger is kept from inserting the merged blobs and trees into the object database. (b) `GitOperations` gains the operation `git.merge-preview` (the name already stands in the read family of `git-local-budget`, `doc/specification/timeouts/01-job-budgets-and-waits.adoc:81`). It takes a typed input: the repository root, the revision of our side (the plan's `HEAD`) and the revision of the other side (the base commit). It answers a typed result: whether the merge is clean, and the distinct conflicted paths, sorted, each named once whatever the number of conflict messages. The conflict count is the size of that list. A content conflict, a rename on one side against an edit on the other, a conflicting binary file and a delete against a modify each count their path. Nothing is written to the worktree, the index or the object database. The revisions follow the shared revision rules above, and two histories without a common ancestor are the closed outcome for unrelated histories, never a clean merge. (c) The tests: a clean merge; a content conflict in two files, reported as two paths; the same file conflicting in two hunks, reported once; a rename against an edit; a conflicting binary file; a delete against a modify; a criss-cross history; unrelated histories; an ambiguous and an unknown revision. The worktree's `worktreeSha` must be equal before and after, and the count of loose objects in the repository unchanged. Each test fails at `5e1cef34`, because the operation does not exist there.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **`git.diff`, the hunks between two revisions for a path set.** (a) Verify first. Read Store Schemas § Fix Attribution and § Fix Size (`doc/specification/store-schemas/03-findings-and-review-records.adoc:106-107`) and `PM-WATCH-PHASE-116` and `-126` (`doc/implementation-watch/phase-workflows.adoc:1705-1718`, `:1853-1866`). Say in the progress note which facts the two sections read: the changed lines of a fix on its new side, the hunks between the fix and `raised_at_head` through which those lines are mapped forward, the added and removed line counts, and the binary files. The result type carries exactly those. (b) `GitOperations` gains the operation `git.diff` (the name `diff` stands in the read family, `:81`). Its input: the repository root, the revision on the old side, the revision on the new side, and a set of repository-relative paths (empty meaning the whole tree). It answers per changed file: the path, the change kind (added, deleted, modified), whether the file is binary, the lines added and removed, and the hunks as `(old_start, old_count, new_start, new_count)` with no context lines. Both trees are read from the git objects and nothing is checked out. Rename detection is off, so a rename is a deletion and an addition. A binary file has no hunks and counts no lines. A submodule entry is listed with its kind and no hunks. The line arithmetic of mapping forward is the consumer's, not the contract's. Revisions follow the shared revision rules; a path absent at both revisions is simply not listed. (c) The tests: a modification with two hunks gives their exact coordinates; an added and a deleted file; a rename seen as a deletion and an addition; a binary file named with no lines; the path filter restricting the result; an empty path set listing the whole tree; two equal revisions giving an empty list; an ambiguous and an unknown revision. `worktreeSha` must be equal before and after. Each test fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The path-limited log of the commits not on a base, and the statements.** (a) Verify first. Read Filesystem Layout § Shared Epic Worktree, the stranded-change guard (`doc/specification/filesystem-layout/01-repository-workspace.adoc:90-104`, the guard at `:102`), and `PM-WATCH-FS-4`. Say in the progress note what the guard compares "unpushed" against. The specification names no reference, so the caller names the base. (b) `GitOperations` gains a range form of `log`. It is a new operation beside `git.log`, because `log` keeps its signature for its callers, and its name is the outline's (`log` stands in the read family, `:81`). Its input: the repository root, the head revision, the base revision (a full ref name such as `refs/remotes/origin/main`, or a full commit id), one or more repository-relative path prefixes, and a maximum count. It answers the commits reachable from the head and not from the base that change a path under one of the prefixes, newest first. Each commit comes with its `CommitInfo` and the changed paths under the prefixes. A base ref that does not exist (no remote-tracking ref yet) is `UNKNOWN_REVISION` and never an empty list, because the guard decides what an absent upstream means. The prefixes are path prefixes, not globs: the guard's `.marshall/epics/**` is the prefix `.marshall/epics/`, and the ADR records that no specification asks for more. (c) The tests: two commits ahead of the base, of which one touches the prefix, list one; a merge commit that brings a change under the prefix; a head equal to the base, giving an empty list; a missing base ref, giving its outcome; a path outside every prefix, not listed; an ambiguous and an unknown revision. Each test fails at `5e1cef34`. (d) The statements, written with the code: the developer guide section on the three operations; one ADR per decision taken (the merger for a criss-cross history and the non-writing inserter, rename detection off with zero context in the diff, the range log as its own operation with prefixes instead of globs); the condensed § Trial Merge (R05; the anchor `trial-merge` stays), with the native half of `PM-WATCH-PHASE-2` and `PM-WATCH-PHASE-86` narrowed to the CLI half and the differential test, which stay owed outside; and the `doc/Traceability.adoc` lines of PM-EXEC-5 and PM-WF-17.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `5e1cef34`, 2026-12-11); drop what a merge since then settled and name the commit.
- D1: each conflict case, the criss-cross and the unrelated history give their stated result. The worktree and the object database are untouched. Tests that fail at `5e1cef34` show both.
- D2: the hunks, the kinds, the binary file and the path filter come out as stated, read from objects only, shown by tests that fail at `5e1cef34`.
- D3: the range log lists exactly the commits ahead of the base that touch a prefix, and a missing base is its outcome, shown by tests that fail at `5e1cef34`.
- **No claim that outruns the evidence:** a Done-when met by form (a fixture the code cannot fail) is reported as met by form. What only the assembly's CLI variant can show (the same fixtures giving the same paths, hunks and commits there, the non-English locale) is listed as owed.
- Build: `verify -Ppre-commit` and `verify -Pcoverage` green. The rewrites of `verify -Ppre-commit` are reviewed and committed, and a rewrite of a file that is not this plan's goes in its own commit. The module is built and tested with `test -pl pm-providers/pm-provider-git -am` and a targeted `-Dtest` run, with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings: issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or the operator has selected every remaining finding's key for dismissal. The quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The consumers and their ports: the trigger `merge_conflict` and its threshold (PLAN-CL-43), the fix attribution and the fix balance (PLAN-CL-85), and the stranded-change guard (PLAN-CL-84). The line arithmetic of mapping forward is PLAN-CL-85's.
- The four reads of PLAN-PV-01 (status, merge base, tree listing, blame) and any change to `commit`, `push`, `fetch`, `log` or the worktree lifecycle.

Owed outside (R24):

- `plan-marshall/plan-marshall-mcp`: the CLI variant of the three operations, the differential test against the native variant (with the non-English locale of `PM-WATCH-PHASE-2`), and the wiring of the operations into the assembly.

Operator decisions owed (R07): none. The operation names, the merger and the range log's input are outline decisions that change no file set; the ADRs record them.

- **The native variant never starts a process.** The new operations open the repository with `RefusingFS` like every other: no hook, no filter, no process.
- **No new dependency or plugin;** `pom.xml` is not edited. Doubles are EasyMock. The repository fixtures are real temporary repositories, as in `JGitOperationsFixtures`.
- **The ADR rule (R11):** each ADR takes the next free number of `pm-providers/pm-provider-git/doc/adr/provider-git/` at the outline (`004` is the highest at `5e1cef34`, and PLAN-PV-01 takes the next ones if it lands first). It is renumbered against `origin/main` before finalize and after every rebase. Never assume a number.
- **Condense and point (R05):** a specification section this plan implements is reduced to what the code does not state, and the watch items it covers are deleted or rewritten to their remainder. No test reads `08-dynamic-re-planning.adoc` or `01-repository-workspace.adoc` at `5e1cef34` (R10, searched in `pm-*/src/test`); re-check at the outline.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `5e1cef34` (origin/main, 2026-12-11).

- OBSERVED: `GitOperations` declares `open`, `worktreeSha`, `worktreeAdd`, `worktreeList`, `worktreeRemove`, `commit`, `log`, `fetch`, `push`, `initCache`, `fetchCommit` and `readFile`. It has no merge, no diff and no range or path-limited log (`pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java:35-163`). `log` takes one revision and a maximum count (`:111`).
- OBSERVED: `JGitOperations.log` resolves its revision through `GitIdentity.resolution` and refuses an ambiguous, abbreviated or mismatching revision (`JGitOperations.java:713-745`).
- OBSERVED: `GitOutcome` has `NOT_A_REPOSITORY`, `UNKNOWN_REVISION`, `GIT_IDENTITY_AMBIGUOUS`, `GIT_IDENTITY_MISMATCH`, `PATH_NOT_FOUND` and `FAILED`, among others, and no outcome for unrelated histories (`GitOutcome.java:23-62`).
- OBSERVED: the trial merge is specified as one operation of the git contract with both variants, native on `ResolveMerger` with nothing written to the object database or the worktree, the count being the distinct conflicted paths (`doc/specification/phase-workflows/08-dynamic-re-planning.adoc:64`). `PM-WATCH-PHASE-86` asks for the same conflicted paths in both variants for a rename, a binary file and a criss-cross history (`doc/implementation-watch/phase-workflows.adoc:284-292`).
- OBSERVED: the read family of `git-local-budget` already lists `diff`, `diff-names`, `log` and `merge-preview` (`doc/specification/timeouts/01-job-budgets-and-waits.adoc:81`), so no name has to join it.
- OBSERVED: the fix attribution compares a finding's line with the lines changed by every remediation fix commit, "mapped forward to the finding's `raised_at_head`" (`store-schemas/03-findings-and-review-records.adoc:106`). The fix size reads `lines_added`, `lines_removed` and `binary_files` from git (`:107`).
- OBSERVED: the stranded-change guard refuses for "uncommitted or unpushed changes under `.marshall/epics/**`", naming the paths (`filesystem-layout/01-repository-workspace.adoc:102`). It names no reference to measure "unpushed" against.
- OBSERVED: PLAN-PV-01 is `staged` (`queue/PLAN-PV-01.json`) and edits the same two classes.
- HYPOTHESIS: JGit's `ResolveMerger` (strategy `RESOLVE`) refuses a history with several merge bases, and `RecursiveMerger` (strategy `RECURSIVE`) is needed for the criss-cross case of `PM-WATCH-PHASE-86`. Confirm in a fixture (verify-first, deliverable 1). If it is confirmed, the specification's naming of `ResolveMerger` is corrected to the class used, under R05 as a correction it proves.
- HYPOTHESIS: an in-core merger given an `ObjectInserter` that does not flush leaves the object database unchanged. Confirm by the loose-object count of the fixture (verify-first, deliverable 1).
- HYPOTHESIS: JGit's `DiffFormatter` with zero context lines and rename detection off yields the hunk coordinates of `git diff --unified=0 --no-renames`, read from two trees without a checkout. Confirm against a fixture (verify-first, deliverable 2).
- HYPOTHESIS: a `RevWalk` with the head marked as start, the base marked uninteresting and a `PathFilterGroup` tree filter lists the commits that `git log <head> ^<base> -- <prefix>` lists, merge commits included. Confirm in a fixture with a merge (verify-first, deliverable 3).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts. A point that a merge since then settled is dropped, with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOutcome.java` (only if PLAN-PV-01 has not added the outcome for unrelated histories)
- HYPOTHESIS: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTrialMergeTest.java` (new)
- HYPOTHESIS: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsDiffTest.java` (new)
- HYPOTHESIS: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsRangeLogTest.java` (new)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitOperationsContractTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitOperationsRecordsTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/AbsenceContractsTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsFixtures.java`
- `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`
- HYPOTHESIS: `pm-providers/pm-provider-git/doc/adr/provider-git/NNN-the-trial-merge-writes-no-object.adoc` (new; number at the outline, R11)
- `doc/specification/phase-workflows/08-dynamic-re-planning.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core`, `pm-runtime` and `pm-workflow` (the consumers' ports), the CLI variant (the assembly), `pom.xml`, `doc/plans/README.adoc`, `doc/specification/timeouts/01-job-budgets-and-waits.adoc` (the names are already listed), and `pm-providers/pm-provider-git/README.adoc` (no new package).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- PLAN-PV-01 shares the revision rules (see Deliverables) but no prerequisite. It shares the surface `GitOperations.java`, `JGitOperations.java`, `GitOutcome.java`, the contract and record tests, `JGitOperationsFixtures.java`, the developer guide and the ADR directory. The two are in the same workstream, and the disjointness gate decides at emit; the later of the two merges `main` first and renumbers its ADRs (R11).
- Module-disjoint from the CI plans of WS-02. PLAN-CL-53 (commit boundary) works in the same module at `CommitPaths` and the commit primitives, not at `GitOperations.java` or `JGitOperations.java`.
- It gates PLAN-CL-43 deliverable 2 (the trial merge), PLAN-CL-84 deliverable 1 (the unpushed half of the stranded-change guard) and PLAN-CL-85 (the shape of its diff port). Each of them names this plan under `Waits outside this epic`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-09-git-trial-merge-diff-hunks-and-path-log.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
