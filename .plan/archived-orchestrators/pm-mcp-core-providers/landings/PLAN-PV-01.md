# Landing Analysis: PLAN-PV-01 — The four project reads of the git contract

epic: pm-mcp-core-providers
workstream: WS-01
pr: #856 (https://github.com/plan-marshall/pm-mcp-core/pull/856), merged at `cd9537259c106178626ed7dec3eaae5942f29ad2`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-01-git-status-merge-base-and-tree-listing-001.md`, after verifying its claims against git, the PR and the
> merged tree. The message is a lead, not a fact.

## Deliverable Fidelity vs Spec

Corroborated: PR #856 reads `merged` through `ci pr view` with the merge commit above; the squash commit has ONE parent
and 26 files (+2147/-25). The lane is `runbook`; the progress file and the guard log were not opened (the harness
reports `guard: none`).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `git.status` with its ignored listing | shipped-as-specified | `WorktreeStatusReader.java` (+93), `JGitOperations.java:141-167`, `JGitOperationsStatusTest.java` (+157) |
| D2 `git.merge-base` and the shared revision helper | shipped-modified: the helper is shared by the three new reads only (L2-1) | `ProjectReads.java:75-96`, `GitIdentity.resolveCommit:187`, `JGitOperationsMergeBaseTest.java` (+268) |
| D3 the tree at a revision | shipped-as-specified | `ProjectReads.readTreeAt:106-129`, `GitPathRule.java` (+60), `JGitOperationsTreeTest.java` (+211) |
| D4 `git.blame` at a revision | shipped-as-specified | `ProjectReads.blame:158-208`, `JGitOperationsBlameTest.java` (+236) |

Added unplanned: `ProjectReads.java` (+225), ADR provider-git/010 and 011 (the Sonar S6539 round; the narrative discloses them).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface) — reason: every full-ship landing gets its own leaf.
- **Verdict:** layer 1 findings (5, all minor or info); layer 2 findings (12 of 18 rows refute or are not shown); layer 3 findings (no blocker, no major; 3 checked minors, 6 not shown by reading).
- The orchestrator re-read at their lines in the merged tree (`git show cd953725:<path>`): `JGitOperations.java:75` (the suppression), `:135-152` (`worktreeSha` and its catch list), `:155-167` (`status`), `GitIdentity.java:187-209` (`resolveCommit`), `JGitOperations.java:725-745` (`log`, read up to the loop), ADR 010 lines 28-31 and 43-45, spec line 64 and the Traceability paragraph's ADR links (lines 1655-1672 of `doc/Traceability.adoc`). **Not re-read:** the `log` catch mapping of `MissingObjectException`, `doc/specification/job-runtime/03-parsers-and-gates.adoc:110` beyond its first 300 characters, `NOT_A_REPOSITORY` for bare repositories, and every JGit-behaviour point. Those are unverified leads.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | D4(a) says the removed-guard rule reads commit, author, original path and number; the Objective and the HYPOTHESIS say only commit, author and commit time. The landing resolved it by carrying number and original path. | checked (leaf) | refutes | spec lines 23, 44, 99 |
| L1-2 | D2 says merge-base answers "the first base of `RevFilter.MERGE_BASE`" while also asking a tie-break among equally good bases; ADR 007 rejects "first yielded". | checked (leaf) | refutes | spec line 38; `ProjectReads.java:75-80` |
| L1-3 | A premise is misplaced: the identity checks sit inline in `JGitOperations.log` and `worktreeAdd`, not in `GitIdentity`; `GitOperationsContractTest` is in the Expected Surface but untouched. | checked (leaf; the `log` checks re-read in part) | refutes | spec line 111; `JGitOperations.java:198-213,267-279,725-737` |
| L1-4 | The OBSERVED premises hold on `main`: no status, merge-base, tree or blame before the merge; `worktreeSha` read the 7-set union. | checked (leaf) | confirms | `git diff --name-only 5e1cef34..cd953725^1 -- pm-providers/pm-provider-git` is empty |
| L1-5 | Every "fails at `5e1cef34`" clause is met by form only (the types do not exist there, so the copied test fails to compile); the Done-when asks that this be reported as met by form, and the narrative says "proved". | checked (leaf) | refutes | spec line 35; narrative line 42 |

**Layer 1 verdict:** findings — 4 (L1-4 confirms). No claim is persisted as a corpus verdict: every finding names this archived spec or a code location, not a claim of a staged spec of this epic.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|----------------------------------|---------|
| D1 | `WorktreeStatusReader.java:46`, `JGitOperations.java:141-167` | `JGitOperationsStatusTest`: each set, collapsed ignored directory, union equality | none | checked (leaf) |
| D2 | `ProjectReads.java:75-96` | `JGitOperationsMergeBaseTest`: the criss-cross newest-time test (`:104-122`) cannot fail against a "first yielded" rule if JGit walks by date; the equal-time test (`:124-138`) can fail only about half the time (not shown by reading) | L2-1, L2-2 | partly |
| D3 | `ProjectReads.java:106-129`, `GitPathRule.java` | `JGitOperationsTreeTest` | none | checked (leaf) |
| D4 | `ProjectReads.java:158-208` | `JGitOperationsBlameTest` (gap: `BlameLine` carries the number at the blamed revision, not `getSourceLine`) | none | checked (leaf) |

- **L2-1** — D2 "`resolveCommit` is the one shared revision helper" holds only for the three new reads; `log` (`:725-737`) and `worktreeAdd` (`:198-213`, `:267-279`) keep inline copies (ADR 006:26 admits it). The narrative says "met as written". Re-read in part (`log` still resolves inline).
- **L2-2** — ADR provider-git/010 says `JGitOperations` "stays at 20 dependencies" and the budget is "met without a dismissal" (re-read at lines 30 and 44); ADR 011 and the narrative say 25→23 with an inline suppression. A false statement in a merged ADR.
- **L2-3** — The narrative leaves the `worktreeSha` `NoWorkTreeException` gap because "the plan's scope forbids touching the worktree lifecycle". The spec's out-of-scope (line 64, re-read) names commit, push, fetch and the worktree lifecycle, not `worktreeSha`, and the diff edited `worktreeSha` (`:141-146`). The stated reason is not borne out.
- **L2-4** — `doc/specification/job-runtime/03-parsers-and-gates.adoc:110` still says the CLI runs `git status --porcelain --ignored`, without `-uall --no-renames` (leaf's reading; not fully re-read).
- **L2-5** — The Traceability PM-EXEC-5 paragraph links ADR 005-009 and omits 010 and 011 (re-read in the paragraph's lines).
- **L2-6** — **Deviation from the spec's Sonar clause.** The spec (line 86) allows an open issue to be fixed in a pushed commit or dismissed through a transmitted transition; the issue was closed by an inline `@SuppressWarnings("java:S6539")` (`JGitOperations.java:75`, re-read; ADR 011). The operator's quoted answer in the narrative is a question ("we not using supresswarnings annotation?"), which the lane and the ADR read as endorsement. Standing rule 4 is said to scope inline Sonar suppression to `pm-runtime` (the leaf's reading; not re-read). **Whether that reading is right needs the operator.**
- **L2-7** — Not shown by reading: the coverage-green claim, "`JGitOperationsPathTest.commitsALinkThatReplacesATrackedDirectory` fails at `5e1cef34` too (macOS NPE)" (the deselection covers the whole class, wider than the one method), the 190-file `origin/main` merge, and the three self-review rounds. The class exists (`JGitOperationsPathTest.java:187`).
- **L2-8** — Narrative claims that bear out: ADRs 005-011 exist, `GitPathRule` and `ProjectReads` exist, `resolveCommit` is package-private (`GitIdentity.java:187`), the `origin/main` merge is not in the squash diff.

**Layer 2 verdict:** findings — 8.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `JGitOperations.java:135-150` | `worktreeSha` on a bare root: `repository.getWorkTree()` / the status read throws `NoWorkTreeException`, which the catch list (`GitAPIException`, `IOException`, `JGitInternalException`, `IllegalArgumentException`) does not name | the exception escapes a method whose contract is a fail-closed `UNAVAILABLE`; the new `status` catches it (`:160`). **Re-read: confirmed by the code.** The lane already recorded it as residue. | minor |
| L3-2 | `GitIdentity.java:187-209` vs `JGitOperations.java:725-745` | an absent full 40-hex id | `resolveCommit` answers `UNKNOWN_REVISION`; `log` has no such catch and, by the leaf's reading, answers `FAILED`: two answers for one identity rule, the drift the plan meant to remove. **Re-read: the code differs; the `FAILED` mapping was not re-read.** | minor |
| L3-3 | `GitOutcome.java:24`, `CommitPathRefusals.java:167-179` | a bare repository, or a plain subdirectory of one | `NOT_A_REPOSITORY` is documented "or a repository without a working tree", but only `status` refuses a bare one; `mergeBase`, `readTreeAt` and `blame` serve it; no test. Not re-read. | minor |
| L3-4 | `GitIdentity.java:45`, `:196` | a 2-3 hex-digit prefix; a syntax-invalid revision (`a..b`, `x@{`); a full id naming a tree or blob | possibly widened or mapped to `FAILED` instead of `UNKNOWN_REVISION` or `MISMATCH`; depends on JGit. **Not shown by reading.** | minor |
| L3-5 | `ProjectReads.java:75-96`, `:81`, `:189` | clock skew; a shallow clone; `BlameCommand.call()` returning null | a non-best base picked; `NO_COMMON_ANCESTOR` stated for related but truncated histories; a null-result NPE past the catch list. **Not shown by reading.** | minor |
| L3-6 | `GitPathRule.java:39-57`, `WorktreeStatusReader.java:58-77`, `ProjectReads.java:71` | traversal, `..`, empty segment, absolute path, backslash, C1 controls; ignored-directory collapse; resource closing | no bypass found; the path rule, the ignored collapse and the closing of `Repository`, `RevWalk`, `TreeWalk` read clean. Over-refusal: names containing `[ * ? \` are unaddressable. | info |

**Layer 3 not shown by reading:** JGit's short-hex handling, its exception mapping for syntax-invalid and wrong-type revisions, the criss-cross redundant base under clock skew, shallow-clone behaviour, a null blame result, the ignored-folder entry shape (read only from the test).

**Layer 3 verdict:** findings — 5 minors (3 checked, 2 groups not shown by reading), no blocker, no major.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `Optional` on returns, `@Nullable` on components; `@Builder` for 4+; `@UtilityClass` | conforms | leaf's reading |
| CLAUDE.md Code Standards | No generic `Exception`; `@NullMarked` | conforms | catches are specific (`JGitOperations.java:155-167`, re-read) |
| CLAUDE.md Build Rules | Compiler warnings are fixed, not suppressed | conforms (the rule is about compiler warnings; `java:S6539` is a Sonar key) | `JGitOperations.java:75`; about 159 inline `java:S` suppressions already in the repository (the leaf's count, not re-checked) |
| PLAN-PV-01 spec, Standing Constraints | An open Sonar issue is fixed or dismissed through a transmitted transition | **deviates** | L2-6 |
| PLAN-PV-01 spec D2 and Done-when | `resolveCommit` is the one shared revision helper | **deviates** | L2-1 |
| CLAUDE.md Code Standards | Test data from `cui-test-generator`; a literal only where it is the contract | **deviates** | `JGitOperationsBlameTest.java:65,83-85` use unexplained fixture literals (minor) |
| CLAUDE.md Code Standards | JUnit 5 only, no Mockito, no AAA comments | conforms | leaf's reading |
| CLAUDE.md Code Standards | Assertion messages 20-60 characters | conforms (about 40 spot-read) | the scanner test run was not observed |
| CLAUDE.md Dependencies | No dependency or plugin added | conforms | `pom.xml` is not in the 26 files |
| Spec D3 and Standing Constraints | ADRs take the next free number; guide, README and Traceability written | conforms | ADRs 005-011; Traceability omits 010 and 011 (L2-5) |
| PLAN-PV-01 spec Done-when | Build and gates (`-Ppre-commit`, `-Pcoverage`, Sonar 0) | not shown by reading | nothing was run |

## Minors kept here (no deliverable)

Per the `default` plan profile (Handling leftovers: minors and infos stay in the landing record; a layer-3 defect is reported to the operator at once and becomes a fix-plan spec only on the operator's word).

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-1 `worktreeSha` bare-root escape | minor | `JGitOperations.java:149` |
| L3-2 `log` and `resolveCommit` diverge | minor | `GitIdentity.java:187` |
| L3-3 `NOT_A_REPOSITORY` contract inconsistent | minor | `GitOutcome.java:24` |
| L3-4, L3-5 JGit-dependent risks (not shown by reading) | minor | `GitIdentity.java:45`, `ProjectReads.java:75` |
| L2-2 ADR 010 contradicts ADR 011 | minor | `010-...adoc:30,44` |
| L2-3 stated reason for the `worktreeSha` gap | minor | narrative line 99 |
| L2-4 side-state sentence lacks `-uall --no-renames` | minor | `job-runtime/03-parsers-and-gates.adoc:110` |
| L2-5 Traceability omits ADR 010 and 011 | minor | `doc/Traceability.adoc` (PM-EXEC-5) |
| L1-1, L1-2, L1-3, L1-5 spec inconsistencies | minor/info | spec lines 23, 38, 44, 90, 111 |
| L3-6 path rule, ignored collapse, resource closing read clean | info | `GitPathRule.java:39` |

## Metrics and Anomalies

- Tokens: `unknown` (nothing measured); `plugin_version: unknown`.
- Duration: not in the facts block.
- Anomalies: the lane's own report of one rule break (the first D1 edits were made in the main checkout, restored to a clean `git status` and reapplied in the worktree; not corroborated here); a failed Sonar API dismissal (`/api/issues/do_transition` answered HTTP 400 to a JSON post), which led to the suppression route; the operator was asked three questions.

## Routing and Merge Behavior

- Review: `review-gate --pr-number 856`, re-read 2026-12-12T09:28:59Z: 0 unresolved threads, 0 body findings, `merge_allowed: true`, `all_handled`. The landing says 0 and 0 and 0, so there is no difference. `review_body_findings_handled` is **not re-verified** (the progress file was not read). The narrative's prose (7 inline threads and 2 nitpicks, all answered) disagrees with `review_body_findings_total=0`; `review-gate` agrees with the key. CodeRabbit is the required reviewer; Sourcery refused on quota (optional).
- CI/merge: merged through the merge queue at `cd953725`; `cleanup_owed=false`.
- Sonar: the landing reports `sonar_open_new_issues=0`, quality gate `ok`; **not re-verified** (the same read answered `undecidable`, `head_revision_unavailable`, for the merged PR #858 an hour earlier; it was not repeated). `step.sonar-roundtrip.open_issue_rules=none`.
- Collisions: PV-02 (disjoint but for `doc/Traceability.adoc`, which both appended) landed first; no collision reported.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-PV-01 --status shipped`
- [x] row `pr` stamped (`856`)
- [x] row `landing` stamped (`landings/PLAN-PV-01.md`)
- [x] row `plan_marshall_plan_id` stamped (`pv-01-git-status-merge-base-and-tree-listing`, from the sender)
- [x] epic.md narrative reconciled: Open Defects (incomplete landing, the Sonar suppression question, ADR 010), Watch (PV-09 reuses the helper), queue annotation
- [x] inbox message archived, then `archive-plan`
- [x] resume anchor updated, `queue-view.md` regenerated

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`, Handling leftovers).

- **L2-6 (the Sonar suppression)** — an Open Defect needing the operator's word: confirm that the inline `@SuppressWarnings("java:S6539")` route was authorised, or have it replaced. Nothing is staged.
- **Layer-3 minors (L3-1 to L3-5)** — reported to the operator; recorded here; NOT staged. L3-1 and L3-2 touch `JGitOperations` and `GitIdentity`, which PLAN-PV-09 extends.
- **PLAN-PV-09** — depends on `resolveCommit` (spec line 22 of the epic's annotations); L2-1 means `log` is not on the shared helper. Recorded as a Watch.
- **L2-2, L2-4, L2-5** (documentation drift: ADR 010, the side-state sentence, Traceability) — kept in this record; PV-09 edits the same ADR directory, the same Traceability section and `doc/specification/phase-workflows`, so they are the cheapest to correct there.
