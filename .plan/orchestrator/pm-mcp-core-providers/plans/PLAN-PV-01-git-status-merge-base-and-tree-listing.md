# PLAN-PV-01: The git contract reads the status with its ignored paths, the merge base, the tree at a revision and the blame at a revision

epic: pm-mcp-core-providers
workstream: WS-01-git-contract
lane: runbook
package: none (new work; the contract operations of PM-EXEC-5 that planned plans of the epics `pm-mcp-core-architecture` and `pm-mcp-core-closure` consume)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-01-git-status-merge-base-and-tree-listing.md` and is queued as one row file, `queue/PLAN-PV-01.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R18, R19, R20. (R10: each operation is proved by a test that fails first; R12 does not apply unless a deliverable logs a record; R03 and R04 do not apply: the native variant reads the repository with JGit, no HTTP.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-git/doc/developer/provider-git.adoc` (the contract's operation groups), the ADR directory `pm-providers/pm-provider-git/doc/adr/provider-git/` (next free number at the outline, R11); layout: workstream WS-01.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The git contract `GitOperations` of `pm-provider-git` has no status read, no merge base, no tree listing and no blame, and four specification sections name them: the untracked side state of a gate (`git status --porcelain -uall --no-renames --ignored` in the CLI variant, "the native variant reads the same status with JGit"), the baseline worktree at `merge-base(HEAD, origin/<base_branch>)`, the change map's crawl of the tree at `base_ref` "read from git objects and never checked out", and the removed-guard rule of the review's change reading, which attributes a line to the commit and author that last changed it at a revision. This plan adds these four reads (status, merge base, tree listing, blame) to the contract and serves them natively on JGit, so the plans that consume them (the gate side state and its ignored-file count, the baseline separation, the change map) take a contract operation and no job. The CLI variant is the assembly's; it is owed outside.

## Provenance

- New work, no old deliverable: regr-D UNOWNED (`git.status` with `--ignored` and the merge base block old PLAN-V2-37 D4, 51 D2 and 55 D2) and regr-B (old PLAN-V2-78 D2 lacks a tree listing). Deliverable 1: the status; deliverable 2: the merge base; deliverable 3: the tree listing; deliverable 4: the blame at a revision (the operation the removed-guard rule of PLAN-CL-58 needs and no plan of the providers epic named).
- Consumers, each carrying its own use in its own plan (not carried here): PLAN-AR-10 (side state), PLAN-AR-05 (ignored-file count), PLAN-AR-11 (merge base for the baseline worktree), PLAN-CL-49 (tree listing for the change map), PLAN-CL-58 (blame at a revision for the removed-guard rule), PLAN-CL-87 (deliverable 5's one worktree-read port, whose status read PLAN-CL-83 reuses for the Phase 5 exit barrier and the bisection; closure grilling pass 4, J4), PLAN-CL-47 (the content-digest read through that port), PLAN-CL-51 (deliverable 3's commit-file adapter over the existing `readFile` with `commonDir`, which deliverable 3 documents and tests; non-holding) and PLAN-CL-84 (the status read of the stranded-change guard of the epic worktree; the path list it expects is delivered by `git.diff` of PLAN-PV-09, not here), PLAN-CL-55 (the merge-base that `GitBranchSyncStatePrimitive` calls; this wait holds CL-55's emit, H1) and PLAN-CL-54 (a value, a wait that does not hold its emit). Grilling pass 4 of the closure epic (E-10, 2026-12-11): this plan implements only the status read of PLAN-CL-83; the worktree create, adopt and detached-worktree operations CL-83 mentions are NOT in this plan (the assembly adapts CL-83's ports over the existing `worktreeAdd`, `worktreeList` and `worktreeRemove`).
- Owed outside: the CLI variant of the four operations (`git status --porcelain -uall --no-renames --ignored`, `git merge-base`, `git ls-tree`, `git blame --porcelain`) and the differential test the requirement `14-implementation` asks of every contract with two variants: `plan-marshall/plan-marshall-mcp` (the assembly serves the CLI variant). The ports through which `pm-core` and `pm-runtime` reach these operations (neither may depend on `pm-provider-git`) belong to the consuming plans.

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **`git.status` with the ignored listing.** (a) Verify first: read `JGitOperations.worktreeSha` (the status it reads at `:141-149`), `WorktreeShaDigest`, and `doc/specification/job-runtime/03-parsers-and-gates.adoc` (`#side-state`, and the working-tree hash rule 1), and confirm in the progress note that the status read is one shared reader (settled at the grilling of 2026-12-11: it is, because the result below mirrors the seven-set union of `worktreeSha`). (b) `GitOperations` gains the operation `git.status` with a typed input (the worktree root and whether ignored paths are listed) and a typed result of flat, sorted sets: `changed` (changed in the index or the working tree), `deleted`, `untracked` (each untracked file listed individually, no rename detected), `conflicting`, and, only when asked, `ignored` (an ignored directory reported collapsed, as git reports it). The sets mirror the seven-set union of `worktreeSha`'s status read (added, changed, modified, removed, missing, untracked, conflicting), so the shared reader is trivial: `worktreeSha` digests the union of the reader's sets and the new operation returns them. The CLI variant (owed to the assembly) must use `git status --porcelain -uall --no-renames --ignored`. `NOT_A_REPOSITORY` and `FAILED` are its outcomes; a new `GitOutcome` member only if the outline shows none of the existing ones fits. `worktreeSha` and the new operation read the status through that one shared reader (`WorktreeStatusReader`). (c) The tests: a repository fixture with a changed, a deleted, an untracked, a conflicting and an ignored file and an ignored directory reports each in its member (the sets sorted, the ignored directory collapsed); the ignored list is empty unless asked; and the digest of `worktreeSha` for the same fixtures holds (the preservation control, holds at `5e1cef34`). Tests of the status members fail at `5e1cef34` (the operation does not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **`git.merge-base`, and the shared revision helper.** (a) Verify first: read `GitIdentity` (the revision classes and the ambiguity rule `log` and `worktreeAdd` share) and the revision handling in `JGitOperations.log`. (b) The first step of this deliverable is to extract one `resolveCommit(repository, revision)` from the identity checks of `GitIdentity`: `GIT_IDENTITY_AMBIGUOUS`, `UNKNOWN_REVISION`, the refusal of an abbreviated id, `GIT_IDENTITY_MISMATCH`, and a full `refs/...` name classified directly as a REF. `git.merge-base`, the tree listing and the blame all use it. `GitOperations` gains the operation `git.merge-base` over two revisions of one repository, answering the full commit id of their merge base. The two revisions follow the same identity rules as `log`, through `resolveCommit`. Two histories without a common ancestor are the new closed outcome `NO_COMMON_ANCESTOR` (a new `GitOutcome` member, named here and reused by PLAN-PV-09, which lands after this plan) and never a value. A criss-cross history (several equally good bases) answers the first base of `RevFilter.MERGE_BASE` (git merge-base's default) with a deterministic tie-break, the newest commit time and then the lowest commit id; the ADR states this rule, and the trial-merge ADR of PLAN-PV-09 cites it and does not re-derive a base. The name `merge-base` joins the read family of `git-local-budget` in `doc/specification/timeouts/01-job-budgets-and-waits.adoc` (the list at `:81` names `ancestry` and not `merge-base`). (c) The tests: a linear fork, a diverged pair, a revision that is its own merge base, two unrelated histories (`NO_COMMON_ANCESTOR`), a criss-cross history (the stated base, stable under a repeated run and under a swapped argument order), a full `refs/...` name, an abbreviated, an ambiguous and an unknown revision each give the stated outcome; each fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The tree at a revision, read from git objects.** (a) Verify first: read `ReadFileInput`, `JGitOperations.readFile` and `openCache` and say in the progress note that `readFile` opened on the common git directory of a working repository (`commonDir` from `open`) serves a project repository's blob at a commit. (b) `GitOperations` gains a tree listing at a revision (the spec's read-family name is `read-tree-at`): it takes a worktree root plus a revision (like `log`), and the entries of the tree at that revision (`HEAD` or an older commit), each with its repository-relative path, its kind (file, symbolic link, submodule) and its object id, optionally under a path prefix by the shared path rule below, read from the objects and never checked out, so a worktree at another commit is not touched. There is NO new blob-read operation: the caller resolves the commit id through `log` and reads descriptor bytes with the existing `readFile` using `commonDir` from `open`; this plan documents that path in the developer guide and tests it once (if the test refutes it, the plan stops at that point and reports it, because a new operation changes the file set, R07). The revision goes through `resolveCommit`. Outcomes: `UNKNOWN_REVISION`, `GIT_IDENTITY_AMBIGUOUS`, `GIT_IDENTITY_MISMATCH`, `PATH_REFUSED`, `NOT_A_REPOSITORY`, `FAILED`. **The shared path rule of every new operation of this plan (and of PLAN-PV-09):** a path is a literal path or a segment-bounded directory prefix, never a glob, and a path that breaks the rule is refused with `PATH_REFUSED` through one shared helper in the style of `CommitPathRefusals`. (c) The tests: the listing at `HEAD`, at an older commit and under a prefix (a segment-bounded one, so `src` does not list `src2/`); a glob and an escaping path give `PATH_REFUSED`; a symbolic link and a submodule entry are listed with their kind and never followed; the listing at a revision does not change the worktree (its `worktreeSha` is equal before and after); an unknown revision is its outcome; the path through `log` and the existing `readFile` with `commonDir` from `open` reads a descriptor blob at an older commit once; each fails at `5e1cef34`. The developer guide section on the four operations, one ADR per decision taken (see the ADR placeholders in the Expected Surface), the module README line and `doc/Traceability.adoc` (PM-EXEC-5) are written with this deliverable.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **`git.blame` at a revision.** (a) Verify first: read `GitIdentity` and the revision handling of `JGitOperations.log` (the same identity rules), the removed-guard rule in `doc/specification/` that `PLAN-CL-58` cites, and say in the progress note which fields of the attribution the rule reads (the commit, the author, the line's original path and number) so the result type carries exactly those. (b) `GitOperations` gains the operation `git.blame` over one path at one revision of one repository: for each line of the file at that revision the full commit id that last changed it, the author's name and e-mail and the commit time, read from git objects and never checked out (the worktree at another commit is not touched), natively with JGit's `BlameCommand`, which follows renames (`setFollowFileRenames(true)`) and does no copy or move detection. The revision goes through `resolveCommit` and the path follows the shared path rule of deliverable 3. An ambiguous revision is `GIT_IDENTITY_AMBIGUOUS`, an unknown one `UNKNOWN_REVISION`, a path absent at the revision `PATH_NOT_FOUND`, a refused path `PATH_REFUSED`; two new closed `GitOutcome` members, `BINARY_FILE` (a binary file, never an empty result) and `RANGE_REFUSED` (an optional line range that lies outside the file), are named here; each operation's `GitOutcome` javadoc states which members it can return. The result carries, per line, the commit, the author and the commit time (the original path and line number only if the verify-first read of the rule shows it needs them). The name `blame` joins the read family of `git-local-budget` in `doc/specification/timeouts/01-job-budgets-and-waits.adoc`. (c) The tests: a file changed by three commits of two authors attributes each line to its last commit, a line moved by a later commit attributes to the move, a line of a file renamed in its history attributes to the commit before the rename, a revision before a change attributes the older commit, the range, a range outside the file (`RANGE_REFUSED`), the absent path, the binary file (`BINARY_FILE`), a refused path, an ambiguous and an unknown revision, and the worktree's `worktreeSha` equal before and after; each fails at `5e1cef34` (the operation does not exist). The developer guide section, the ADR of the decisions taken (the attribution's fields, the rename following and the copy and move detection left off, the two outcomes) and the `doc/Traceability.adoc` line are written with this deliverable.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `5e1cef34`, 2026-12-11; drop what a merge since settled and name the commit).
- D1: the flat sorted status sets (`changed`, `deleted`, `untracked`, `conflicting`, and `ignored` only when asked, a directory collapsed) are shown by tests that fail at `5e1cef34`; `worktreeSha` for the same fixtures holds (holds at `5e1cef34`).
- D2: `resolveCommit` is the one shared revision helper (or reused from PLAN-PV-09); each case of the merge base, including the unrelated history (`NO_COMMON_ANCESTOR`) and the criss-cross history (first `MERGE_BASE` base, tie-break newest commit time then lowest id), gives its stated outcome, shown by tests that fail at `5e1cef34`; `merge-base` is in the read family of `git-local-budget`.
- D3: the listing, given a worktree root, a revision and a path prefix of the shared path rule, reads the tree at a revision from objects, lists a link and a submodule without following them and leaves the worktree untouched, shown by tests that fail at `5e1cef34`; a descriptor blob at an older commit is read once through `log` plus the existing `readFile` (no new blob operation).
- D4: the blame (renames followed, no copy or move detection) attributes each line to the last commit that changed it at the revision with commit, author and commit time, returns `BINARY_FILE` and `RANGE_REFUSED` as closed outcomes, reads from objects and leaves the worktree untouched, shown by tests that fail at `5e1cef34`; `blame` is in the read family of `git-local-budget`.
- **No claim that outruns the evidence:** a Done-when met by form (a fixture the code cannot fail) is reported as met by form; what only the assembly's CLI variant can show (the same fixtures giving the same outcome there) is listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green; the module is built and tested with `test -pl pm-providers/pm-provider-git -am` and a targeted `-Dtest` run, with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The consumers (the gate side state, the adaptive timeout's ignored-file count, the baseline worktree, the change map, the removed-guard rule) and the `pm-core` and `pm-runtime` ports that reach these operations.
- The compiled artifact pattern table that filters the ignored paths (PLAN-AR-10): the operation returns every ignored path; it filters nothing.
- Any change to `commit`, `push`, `fetch` or the worktree lifecycle.
- The worktree create, adopt and detached-worktree operations that PLAN-CL-83 mentions: they are not in this plan (the assembly adapts them over `worktreeAdd`, `worktreeList` and `worktreeRemove`). The path list PLAN-CL-84 expects is delivered by `git.diff` of PLAN-PV-09.
- A new blob-read operation: the descriptor bytes are read with the existing `readFile`.

Owed outside:

- `plan-marshall/plan-marshall-mcp`: the CLI variant of the four operations (the status as `git status --porcelain -uall --no-renames --ignored`) and the differential test against the native variant; the wiring of the operations into the assembly.

Operator decisions owed (R07): none. The operation names are outline decisions that change no file set; the ADRs record them. The following are settled at the grilling of 2026-12-11 and are not open at the outline:

- **Status shape:** flat sorted sets `changed`, `deleted`, `untracked` (each file individually), `ignored` (collapsed as git reports, only when asked) and `conflicting`, mirroring the seven-set union of `worktreeSha`'s status read; one shared reader.
- **Shared revision helper:** one `resolveCommit(repository, revision)` carries the identity checks of `GitIdentity` (`GIT_IDENTITY_AMBIGUOUS`, `UNKNOWN_REVISION`, the abbreviated-id refusal, `GIT_IDENTITY_MISMATCH`, a full `refs/...` name classified directly as a REF); it is a stated step of this plan (deliverable 2), and PLAN-PV-09, which builds on this plan, reuses it.
- **Merge base:** the new closed outcome `NO_COMMON_ANCESTOR` (named here and in PLAN-PV-09); a criss-cross history answers the first base of `RevFilter.MERGE_BASE` with the tie-break newest commit time, then lowest id.
- **Tree listing:** worktree root plus revision, a path prefix by the shared path rule, no new blob-read operation.
- **Blame:** renames followed, no copy or move detection; the closed outcomes `BINARY_FILE` and `RANGE_REFUSED`; commit, author and commit time per line.
- **Shared path rule:** a literal path or a segment-bounded directory prefix, no globs, refused with `PATH_REFUSED` through one shared helper in the style of `CommitPathRefusals`.

- **The native variant never starts a process.** The new operations open the repository with `RefusingFS` like every other; no hook, no filter, no process.
- **No new dependency or plugin;** `pom.xml` is not edited. Doubles are EasyMock; the repository fixtures are real temporary repositories as in `JGitOperationsFixtures`.
- **The ADR rule (R11):** each ADR takes the next free number of `pm-providers/pm-provider-git/doc/adr/provider-git/` at the outline, renumbered against `origin/main` before finalize and after every rebase. Never assume a number.
- **Condense and point (R05 as carried):** a specification section this plan implements is reduced to what the code does not state, and the watch items it covers are deleted or rewritten to their remainder.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `GitOperations` declares `open`, `worktreeSha`, `worktreeAdd`, `worktreeList`, `worktreeRemove`, `commit`, `log`, `fetch`, `push`, `initCache`, `fetchCommit` and `readFile` and no status, merge base or tree listing (`pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java:35-163`).
- OBSERVED: `JGitOperations.worktreeSha` reads `Git.wrap(repository).status().call()` and unions added, changed, modified, removed, missing, untracked and conflicting paths (`JGitOperations.java:141-149`); it reads no ignored path.
- OBSERVED: `readFile` and `ReadFileInput` address "a cache repository" by its git directory and a commit (`GitOperations.java:163`, record at `:194`).
- OBSERVED: the side-state rule names an operation of the git contract that lists the ignored paths, with "ignored directories reported collapsed in both" variants (`doc/specification/job-runtime/03-parsers-and-gates.adoc:104`); the baseline worktree is created at `merge-base(HEAD, origin/<base_branch>)` (`:99-100`); the change map reads the tree at `base_ref` "from git objects and never checked out" (`doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc:320`).
- OBSERVED: the read family of `git-local-budget` lists `status`, `diff`, `diff-names`, `ls-files`, `resolve`, `ancestry`, `log`, `merge-preview`, `worktree-sha`, `remotes` and `read-tree-at`, not `merge-base` (`doc/specification/timeouts/01-job-budgets-and-waits.adoc:81`).
- OBSERVED: `pm-provider-git` relies on JGit (`pm-providers/pm-provider-git/pom.xml`), and `pm-core` and `pm-workflow` must not (`CLAUDE.md`, Dependency Rules).
- HYPOTHESIS: JGit reports an ignored directory collapsed through `Status.getIgnoredNotInIndex()` together with `getUntrackedFolders()`; confirm or refute in `JGitOperations` against a fixture with an ignored directory (verify-first, deliverable 1).
- HYPOTHESIS: JGit's `RevFilter.MERGE_BASE` yields a first base for a criss-cross history from which the stated tie-break (newest commit time, then lowest id) gives a deterministic answer; confirm in a fixture (verify-first, deliverable 2). The rule itself is settled; only the fixture is verified.
- HYPOTHESIS: JGit's `BlameCommand` over a commit id attributes lines of a file at a revision of a working repository without a checkout and without a process, and with `setFollowFileRenames(true)` follows a file renamed in its history; confirm in a fixture (verify-first, deliverable 4). The rename and copy detection are settled (renames on, copy and move off).
- HYPOTHESIS: the removed-guard rule needs only the commit, the author and the commit time of a line; confirm against the rule's text, and widen the result only if it needs more (verify-first, deliverable 4).
- HYPOTHESIS: `readFile` opened on the common git directory of a working repository (`commonDir` from `open`) serves a project repository's blob at a commit; confirm against `JGitOperations.openCache` and by the one test of deliverable 3. No new blob-read operation is built either way (a refutation stops the plan at that point and is reported, R07).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOutcome.java` (the new members `NO_COMMON_ANCESTOR`, `BINARY_FILE`, `RANGE_REFUSED` and, for the shared path rule, `PATH_REFUSED` if it is not already there; per-operation javadoc)
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/WorktreeStatusReader.java` (new; the shared status reader, the name is the outline's)
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitIdentity.java` or a new package-private helper beside it (the shared `resolveCommit`; the file name is the outline's)
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/` shared path-rule helper in the style of `CommitPathRefusals` (new; the name is the outline's)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsStatusTest.java` (new)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsMergeBaseTest.java` (new)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTreeTest.java` (new)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsBlameTest.java` (new)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitOperationsContractTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitOperationsRecordsTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/AbsenceContractsTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsFixtures.java`
- `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`
- ADRs, one per decision (all new; the numbers `005` to `009` are placeholders, the real ones are the next free numbers at the outline and are renumbered per R11; the slugs are the outline's):
  - `pm-providers/pm-provider-git/doc/adr/provider-git/005-the-status-and-the-worktree-digest-share-one-reader.adoc` (the flat status sets and the shared reader)
  - `pm-providers/pm-provider-git/doc/adr/provider-git/006-the-new-reads-share-one-revision-helper-and-one-path-rule.adoc` (`resolveCommit`, the path rule and `PATH_REFUSED`)
  - `pm-providers/pm-provider-git/doc/adr/provider-git/007-the-merge-base-of-a-criss-cross-history-and-the-unrelated-outcome.adoc` (`NO_COMMON_ANCESTOR`, the first base and the tie-break; cited by the trial-merge ADR of PLAN-PV-09)
  - `pm-providers/pm-provider-git/doc/adr/provider-git/008-the-tree-listing-entry-shape-and-no-blob-read.adoc` (the entry shape; the blob read through `log` and `readFile`)
  - `pm-providers/pm-provider-git/doc/adr/provider-git/009-the-blame-follows-renames-and-names-its-closed-outcomes.adoc` (the attribution's fields, `BINARY_FILE`, `RANGE_REFUSED`)
- `pm-providers/pm-provider-git/README.adoc`
- `doc/specification/timeouts/01-job-budgets-and-waits.adoc`
- `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core`, `pm-runtime`, `pm-workflow` (the consumers' ports), the CLI variant (the assembly), `pom.xml`, `doc/plans/README.adoc`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Shares the surface of `GitOperations.java`, `JGitOperations.java`, `GitOutcome.java`, the contract and record tests, the fixtures, the developer guide and the ADR directory with PLAN-PV-09, which builds on this plan's D2 (order: PLAN-PV-01, then PLAN-PV-09). This plan owns `NO_COMMON_ANCESTOR` and `resolveCommit`; PLAN-PV-09 lands after it, merges `main` first and renumbers its ADRs after this plan's (R11).
- Independent of every other plan of this epic (module-disjoint from the CI plans). Closure plans that edit `pm-provider-git`: PLAN-CL-53 (`FootprintBoundary`, `CommitSite`, `GitStageAndCommitPrimitive`), PLAN-CL-55 deliverable 2 (the new `GitBranchSyncStatePrimitive` and its test) and PLAN-CL-82 deliverable 1 (the new short-landing primitive), all below `provider/git/primitive/`; none edits `GitOperations.java` or `JGitOperations.java`; the gate decides at emit (closure grilling pass 5, H-14).
- Its adapters unblock the consumers named in Provenance: PLAN-AR-05, PLAN-AR-10, PLAN-AR-11 and PLAN-CL-49 each read the operation from the contract once this plan has landed; there is no emit edge for them (their emit is not held, H1). PLAN-CL-87 (whose worktree-read port PLAN-CL-83 reuses) and PLAN-CL-84 read the status the same way. The waits the closure epic records stay with it: PLAN-CL-55 (holding: the merge-base, deliverable 2), PLAN-CL-54 (a value, not holding) and PLAN-CL-58 (waits on deliverable 4).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-01-git-status-merge-base-and-tree-listing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
