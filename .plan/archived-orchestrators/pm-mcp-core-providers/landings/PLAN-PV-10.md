# Landing Analysis: PLAN-PV-10 — `pm-provider-git` stands on the `git-core` foundation

epic: pm-mcp-core-providers
workstream: WS-01
pr: #890 (https://github.com/plan-marshall/pm-mcp-core/pull/890), merged at `933e4ca89486f4209624cc85ada56a801c345961`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-10-git-core-snapshot-migration-001.md`, after verifying its claims against git, the PR and the merged tree. The
> message is a lead, not a fact.

## Deliverable Fidelity vs Spec

Corroborated: PR #890 reads `merged` through `ci pr view` and `gh` (`2026-12-13T12:20:29Z`), merge commit above, 71 files
(+1660/-2268), no `pm-core` path; the POM edits are `pom.xml`, `pm-providers/pm-provider-git/pom.xml` and
`.mvn/settings.xml` only. `review-gate` for the PR: 0 unresolved threads, 0 body findings, `merge_allowed: true`
(`all_handled`). The ten commits the message cites that were checked (`95d067e6`, `49815434`, `e21098aa`, `fc8c3231`,
`d4346902`, `b83e0eeb`, `9fe1d030`, `d42f5d36`, `d5bd1bfc`, `a9805199`) all exist. `git diff 933e4ca8 -- pm-providers` is
empty, so the working tree equals the merge. The lane is `runbook` (harness `opencode`, model `deepseek-v4.1-flash/high`);
`guard: none`. The six change requests for `git-document-repository` exist: commit `54ce78c` on that repository's ledger
branch `chore/orchestrator-ledger` (six files, 242 lines), pushed to origin; landing them on its `main` is that epic's
own `land`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the dependency, its resolution and the guards (route A) | shipped; the resolve evidence is a run result, not re-shown | `.mvn/settings.xml` profile `cuioss-snapshots` (own id, `sonatype-snapshots`, releases off), property `version.git-document-repository`, managed `git-core` and `git-testing`; no enforcer rule changed and none names `de.cuioss`; the cited build logs were not re-read |
| D2 the library's types and operations replace `RefusingFS`, `RemotePolicy`, `GitResult`, `GitOutcome` | shipped, with caveats (L2-1, L2-3, L3-1, L3-3, L3-4) | the four classes are gone; `JGitOperations` delegates to `JGitRepositoryOperations` and `JGitWorktreeOperations`; `GitCoreMapping`, `GitCoreMappingTest`; ADR `provider-git/018` |
| D3 the commit with paths and the worktree digest | shipped, **with the stated bend**, which is honest | `LinkedWorktrees` deleted; the 14-test claim is 15 tests in a file with a net diff of +6/-3 (L2-6); ported digest tests assert `FAILED` with `unavailable: <step>:`, which is stronger than before; ADR `019` |
| D4 the project reads matched to the library, the single opening point; D4(f) the Sonar count | shipped, with caveats (L2-8, L3-6); **4(f) rightly left unmet** | ADR `020` has its nine rows; `SingleOpeningPointTest`; `JGitOperations` imports 29 non-JDK types, so the count is well above 20 and the suppression had to stay (ADR `011` untouched but for a blank line) |
| D5 generators, ADR 012, `CLAUDE.md`, module documentation | partly shipped (L1-5, L2-4, L2-5) | ADR 012 amendment, README, developer guide; `git-testing` is declared and no test imports it; `CLAUDE.md` does not list the two new coordinates |

Process deviations recorded in the message, none a defect of the code: the first D1 edits were written into the main
checkout instead of the worktree (detected, reverted, re-applied); the first outcome question was answered "re-ask" and
re-asked; Sourcery refused the pull request for size (optional reviewer); all builds ran `in_process_fallback`.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf. It wrote nothing and ran no build or test.
- **Verdict:** layer 1: 6 findings (1 major, 2 minor of which one not shown, 3 info/minor); layer 2: 1 major, 11
  minor/info; layer 3: 6 majors, 8 minor, 2 info. **No blocker; eight majors.** Reported to the operator, not staged
  (plan profile `default`).
- **Re-read by the orchestrator at the cited lines of `933e4ca8`** (the working tree equals the merge): `JGitOperations`
  `:181-216` (commit), `:519-526` (`refusedCommitPath`), `:730-776` (`readFileOfWorkingRepository`, `openRepository`),
  `:55-62` (the class Javadoc); `CommitPathRefusals:161-181`; `CommitPaths:38-45`; `GitCoreMapping:55-165`;
  `SingleOpeningPointTest:25-77`; `JGitOperationsWorktreeTest:198-213` against the base file; `GitOperations:430-440`;
  the library's `GitResult:46-90` in the checkout of `git-document-repository`; the base `JGitOperations` `:1060`
  (`setGitDir(cache)`); `grep` for the `de.cuioss.git.document.testing` import (none) and for `git-core` in `CLAUDE.md`
  (none); the `@Test` count of `JGitOperationsTest` (15) and its net diff (+6/-3). Not re-read, kept as leads of the
  leaf: the library's process-wide `SystemReader` behaviour, the branch reservation file, the size check at `:756`, the
  `log` and `push` narrowing at `:579`/`:691-703`, the bare `open` at `:778`, the commit hook order, `resolveCommit`,
  the 33-file count, the ADR `019` reasoning, and every build log.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | major | The spec contradicts itself on the outcome type: D2(b) deletes `GitResult` and `GitOutcome`, while the Standing Constraints (`:72-73`) say the contract and the consumer-visible outcome names do not change. Only an operator decision during the run resolved it (message §6); the lane asked twice. |
| L1-2 | minor | D3 says the ported digest tests stay green unchanged (`:43`, `:57`), while D2 removes `GitOutcome.UNAVAILABLE`, so they must change. The two Done-whens cannot both hold as written; the lane reported it as a bend. |
| L1-3 | info | Route A is consistent with `main`: the `rrf` file for `sonatype-snapshots` lists `de.cuioss` and is unchanged; the enforcer hypothesis holds by reading. |
| L1-4 | info | The hypothesis that the library's outcomes are a superset in strictness (so no test of the module changes) is refuted: about 15 test files changed; the library refuses revision expressions in `log` and `push`, validates a worktree start point even for an existing branch, and caps `readFile` at 16 MiB. |
| L1-5 | minor | The D5(b) premise (the client document moves `GitCredentialGenerator` and `GitGenerators` into `git-testing` for this module to take over) is false for this module: `git-testing` generates the library's own `GitCredential`, not `GitOperations.GitCredential`. D5(b) had nothing to adopt. |
| L1-6 | not shown | D4(f) and the Sonar Done-when assume the Sonar read can state a class-dependency count. The lane reports the API exposes none; this cannot be re-checked by reading. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | **major** | **A pinned behaviour was lost and the pin edited.** `JGitOperationsWorktreeTest` `existingBranch` passed a random, unknown start point for an existing branch at the base (`:206`, *re-read*) and now passes `HEAD` (`:208-209`, *re-read*). The library refuses an unknown start point even when the branch exists, but `GitOperations:436` (*re-read*) still documents it as "ignored for an existing branch". ADRs `018` and `019` and the message record no such change; the message says the test classes changed only in constant spelling. |
| L2-2 | minor | **33 files** lie outside the spec's per-class surface, not 20: 12 documentation files, 4 main files, 17 test files (not re-counted). The code files are forced by the type move; the ADR `011` edit is a bare blank line no deliverable explains; Traceability was declared `[append]` but existing lines were edited. |
| L2-3 | minor | "One case per mapped outcome" is met by form only: `remoteRefused` (`GitCoreMapping:135`, *re-read*), `rejected` and `leaseRefused` have no production caller; three of six pass-through rows of `GitCoreMappingTest` assert identity functions against themselves. The credential-mapping test asserts only the provider's type, so swapped username and secret would pass. |
| L2-4 | minor | `git-testing` is declared in test scope and the POM comment and the ADR 012 amendment say a remaining test uses it; **no test imports it** (grep, *re-read*). D5(b) was not built but is reported as met. |
| L2-5 | minor | "`CLAUDE.md` needed no change" is not borne out: its Dependencies and Versions section lists every approved coordinate (*re-read*, no `git-core`, no `git-testing`) and the organisation-registry statements do not mention the Central-snapshot route. |
| L2-6 | minor | The message says the 14 commit tests were restored. `JGitOperationsTest` holds 15 tests in all (12 commit-focused) and its net diff is +6/-3 (*re-read*), so nothing was lost, but the PR text that deleted tests each have a replacement named in the ADR is not borne out either: ADR `018` names none, ADR `019` three library tests. |
| L2-7 | minor | After `JGitCacheRepositoryTest` was deleted, no test calls `JGitOperations.initCache`, `fetchCommit` or `readFile` on a bare cache through the facade; `JGitSourceRepositoryTest` builds a `JGitRepositoryOperations` itself and bypasses it. A swapped builder field (`:712-717`, `:722`) would pass every test. |
| L2-8 | minor | ADR `020` says "the rule applied was the spec's" (adopt only where the module's tests stay green on the library). No module test was run against the library for the nine operations; the keep verdicts rest on reading the library API, so the rule is met vacuously. |
| L2-9 | minor | The ADR `019` reason for not building the digest on the library's `worktreeStatus` (folding conflicts into changed) does not follow: the digest hashes a union of paths and the fold leaves the union unchanged. The ported fixtures were not tried against the library reader. Not shown. |
| L2-10 | info | D3's bend is honest: the ported assertions are strictly stronger and ADR `019` was corrected. D2's deletions, D1(c) and the nine ADR `020` rows are borne out. |
| L2-11 | not shown | The resolve evidence (control fails, resolves as `0.1.0-20261211.083228-45`, no `de.planmarshall` request to the snapshot repository, enforcer executions pass) and the build, coverage and `failOnWarning` results are run results cited as logs. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | **major** | **An empty commit path throws.** `commit(paths=[""])`: `CommitPaths.isRefusedText("")` refuses it (`:38-39`, *re-read*); `refusedCommitPath` returns the path itself, `""` (`JGitOperations:519-526`); `GitResult.of(PATH_REFUSED, "")` (`:185`, *re-read*) runs outside the `try`, and the library's `GitResult.of` throws `IllegalArgumentException` for a blank detail (`GitResult:56-57`, *re-read*). The contract answer was `PATH_REFUSED`; the effect is an exception through the contract. `readTreeAt` and `blame` with path `""` (`ProjectReads:174`, `:226`) reach the facade catch and answer `FAILED`. No test passes an empty path. |
| L3-2 | **major** | **`readFile` on a cache path that is no git directory opens the enclosing repository.** `readFileOfWorkingRepository` opens through `CommitPathRefusals.open` (`:744`, *re-read*), which, when the path has no `.git`, walks up with `findGitDir` (`CommitPathRefusals:172-178`, *re-read*); the base opened `setGitDir(cache)` only (base `:1060`, *re-read*). An absent or empty cache directory below a working tree answers from the wrong repository or `NOT_FOUND` instead of `NOT_A_REPOSITORY`. |
| L3-3 | **major** | **Silent collapse of refusal classes.** `remoteRefused` (`GitCoreMapping:135`, *re-read*) and `capabilityRefused` (`:147`, *re-read*) both answer `REFUSED_BY_POLICY` with the bare detail, as do the library's own policy causes (invalid branch name, the 16 MiB limit, more than one push URL). The former `REMOTE_ORIGIN_MISMATCH` and `CAPABILITY_MISSING` cannot be told apart by outcome or stable detail, against the class Javadoc (`:28-33`) and ADR `018` (`:46-51`), which say every lost class keeps a naming prefix. |
| L3-4 | **major** | **The "starts no process" claim is unproven for the assembly.** The Javadoc (`JGitOperations:55-62`, *re-read*) and `package-info` say no operation starts a process. The library documents that `RefusingFS` cannot stop JGit's process-wide `SystemReader` from running `git` once per JVM; the embedding application must install the library's reader before any JGit use. Nothing here, no ADR and no owed-outside entry names it. Not a regression, but the hardening premise is unmet and unowned. Lead, not re-read. |
| L3-5 | **major** | **A crash during `worktreeAdd` can block the branch for good.** The library reserves a branch with a persistent reservation file; a killed process leaves it and every later add for that branch answers `BRANCH_CHECKED_OUT`. `releaseBranchReservation` was left out of the contract (ADR `019`) while the developer guide tells the operator to use it. The base kept no reservation file. Lead, not re-read. |
| L3-6 | **major** | **The single-opening-point guard is weaker than its claim.** It scans four substrings (`SingleOpeningPointTest:38-39`, *re-read*): `Git.init(`, `Git.cloneRepository(`, `new Git(`, `RepositoryCache` and a submodule open slip past; the "builds on `RefusingFS`" test only checks that the file contains the text (`:65-66`, *re-read*), which its import and Javadoc satisfy; `CommitPathRefusals.open(Path, FS)` (`:169`) accepts any `FS`. |
| L3-7 | minor | `readFile` working-repository branch: the size check opens the blob object before it reads the size (`:756`), so a blob below the stream threshold is loaded fully; the comment says the limit is checked before the content is read. Lead, not re-read. |
| L3-8 | minor | A corpus source file above 16 MiB (no limit at the base) is answered `REFUSED_BY_POLICY`; `JGitSourceRepository`'s default arm (`:140`) folds it with `CREDENTIALS_INVALID`, `NOT_A_REPOSITORY` and `AMBIGUOUS` into a retryable `UNREACHABLE`. Not in ADR `018`. |
| L3-9 | minor | `NOT_FOUND` details have no common grammar (`unknown revision: X` locally, `revision: not found`, `commit X is not in the cache`, `startPoint: not found` through the library), against ADR `018`'s implication. |
| L3-10 | minor | `log` (`:579-586`) and `push` (`:691-703`) now answer `NOT_FOUND` for `HEAD~1`, `main^` and abbreviated expressions the base `log` accepted, while `mergeBase`, `readTreeAt` and `blame` still accept them. Narrowed silently; ADR `018` does not state it. |
| L3-11 | minor | `open()` on a bare repository answers `OK` with a `null` `worktreeRoot` (`:778`), a null in a `@NullMarked` record; `status()` refuses the same repository. |
| L3-12 | minor | `commit` stages (`:197`, `git add .` for no paths) before `command.call()` (`:204`) runs the hook, so a refusing hook leaves the whole worktree staged; the library unstages linked-worktree gitlink roots, the local code can stage them. Pre-existing, now undocumented against the library (D3(a), (c)). |
| L3-13 | minor | `commit` (`:205-215`, *re-read*) catches neither `NoWorkTreeException` nor `IllegalArgumentException`: a bare root with no paths, or an invalid `core.autocrlf`, escapes as an exception. `status()` and `worktreeSha()` were fixed for them. |
| L3-14 | minor | `GitIdentity.resolveCommit` classifies by the library's lookup but resolves by raw name (`:86`), ignoring `isSupported()`; a name the library calls unknown (`abcd~0`, `heads/main`) is resolved by JGit's prefix search. Unchanged from the base; the adoption is partial. |
| L3-15 | minor | `GitCoreMapping.credentials` returns `@Nullable` where the project rule says `Optional` (`:64`, *re-read*), and the class and its methods are public with every caller in the same package (*re-read*). |
| L3-16 | not shown | No test calls `worktreeSha` on a bare repository (`JGitOperationsStatusTest:126-135` calls `status` only), so the `NoWorkTreeException` arm of the fix is unshown. |
| L3-17 | info | `withoutValue`'s blank-detail fallback and the primitive's blank-detail branch (the message's residue 2) are dead now; the one live path to a blank detail is L3-1. |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Code Standards | Absence is `Optional`, never a `@Nullable` return | deviates (L3-15) |
| CLAUDE.md Code Standards | Package-private over public where possible | deviates (`GitCoreMapping`, L3-15) |
| CLAUDE.md Code Standards | Never catch or throw generic `Exception`/`RuntimeException`/`Throwable` | conforms |
| CLAUDE.md Code Standards | Pre-1.0: no compatibility shims | deviates (`readFileOfWorkingRepository` keeps the old working-repository read beside the library for two pinning tests; ADR `018` says so) |
| CLAUDE.md Code Standards | Assertion messages of 20 to 60 characters; JUnit 5, EasyMock only, generators or stated contract literals | conforms (sampled, 25-55 characters; no scan run) |
| CLAUDE.md Code Standards | Every `LogRecord` asserted; `@Builder`; `@NullMarked` | conforms (no record or package added) |
| CLAUDE.md Dependencies | Never add a dependency without asking | conforms (the spec carries the operator's word of 2026-12-12; no other dependency or plugin) — but `CLAUDE.md` itself does not record it (L2-5) |
| CLAUDE.md Dependency Rules | Enforcer rules hold; no credential; the repository restricted to `de.cuioss` | conforms (by reading) |
| CLAUDE.md Publishing | Only the organisation's registry; no `de.planmarshall` coordinate from a public repository | not shown by reading (structure right; the resolve log is a run result) |
| CLAUDE.md Build Rules | `failOnWarning`, coverage 80 %, `verify -Ppre-commit` | not shown by reading |
| Spec standing constraint | The native variant never starts a process; every repository opens on `RefusingFS` | deviates (L3-4, L3-6) |
| Spec R11 | ADRs take the next free number | conforms (`017`-`020`; amended records carry an amended Status line) |
| Spec D3 | Ported digest tests unchanged | deviates (the stated, honest bend; L1-2) |
| CLAUDE.md traced-implementation | A Done-when met by form is reported as met by form | deviates (D2's one-case-per-outcome and D5(b), L2-3, L2-4) |

## Metrics and Anomalies

`total_tokens` and `plugin_version` are `unknown` in the message: `landing-check` reports `complete: false` with those two
keys missing (the same incompleteness as every earlier landing of this epic). Sonar: 0 open new issues, quality gate OK
(85.6 % new coverage) at `a9805199` per the message; not re-verified by the orchestrator. CodeRabbit reviewed once
(`e21098aa`), two inline findings and one outside-diff finding, all fixed in `d42f5d36`; then rate-limited, and the
done-exemption applied at later heads. Sourcery refused for size. The lane filed six change requests in
`git-document-repository` on the operator's instruction, one wording question and its tightened re-ask included.

## Routing and Merge Behavior

Merged through the merge queue as a squash. PLAN-PV-10 ran beside PLAN-PV-11 (git contract against CI contract) and
PLAN-PV-04; only `doc/Traceability.adoc` was shared with the first. Owed outside this epic, from the message:
`plan-marshall-mcp` (the assembly's imports of the outcome types, the native build against the `SNAPSHOT`, the
differential check, the Apache-2.0 notice of the redistributed library) and the six change requests in
`git-document-repository`.

## Reconciliation Actions

- Queue row `PLAN-PV-10` transitioned to `shipped`, stamped `pr=890`, `landing=landings/PLAN-PV-10.md`,
  `plan_marshall_plan_id=pv-10-git-core-snapshot-migration`; the inbox message archived.
- Resolved by the merge (re-read where stated): the PLAN-PV-09 layer-3 majors L3-1 (range-log merge rule) and L3-2
  (capture directory over a tracked file) are decided by ADR `020`, which keeps both operations local with the defects
  named; **they are not fixed**. They stay open.
- Reported to the operator, not staged (plan profile `default`): the eight majors L1-1 (resolved in the run), L2-1,
  L3-1 to L3-6. The minors stay in this record.
- D4(f): the suppression `java:S6539` and ADR `011` stay; the operator is asked again.
- PLAN-PV-05 loses one of its two blocks (it shared `pom.xml` and `CLAUDE.md` with this plan); it still waits for
  PLAN-PV-04.
