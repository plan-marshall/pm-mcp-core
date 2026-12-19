# Landing Analysis: PLAN-PV-15 — the git facade leftovers, second pass

epic: pm-mcp-core-providers
workstream: WS-01
pr: #963 (https://github.com/plan-marshall/pm-mcp-core/pull/963), merged at `2d7902b8502d41a1535e0a842f2cccd0bc70eb5f`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-15-git-facade-leftovers-2-001.md`, after verifying its claims against git, the PR and the merged tree. The message
> is a lead, not a fact. PLAN-PV-15 is the specialised leftover plan of the git facade `pm-provider-git` (R22 point 3, s3); it
> carried the two majors and the minors with an effect that the landing of PLAN-PV-13 left (`landings/PLAN-PV-13.md`).

## Deliverable Fidelity vs Spec

Corroborated: PR #963 reads `merged` through `ci pr view` (squash, merge commit above), 15 files (+453/-107), all in
`pm-providers/pm-provider-git` plus `doc/Traceability.adoc`; no POM is touched. `review-gate` (re-read on #963): 0 unresolved
threads, 0 body findings, `merge_allowed: true` (`all_handled`), the same as the message states. The lane is `runbook`
(harness `antigravity`; `model` and `effort` are `unknown`); `guard: none`. The message counts `deliverables_done=6` of 6.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 one range-log merge rule | shipped; one wording gap and one test-name gap (L2-1, L2-2) | The code is unchanged but for comments (`ProjectReads:548-582`, leaf); the rule (intersection of the per-parent diffs, an empty set dropped) is written in the `GitOperations.logRange` Javadoc, `provider-git.adoc` and ADR `023`, which rejects the union reading. The clean-disjoint-merge test already existed at `d12a504cb` and was only retitled; three new tests (three-parent merge, two prefixes, root commit) pin today's behaviour and can fail by reading. |
| D2 recovery of a left reservation against the real library | shipped | `releasesLeftBranchReservationAndAllowsSubsequentWorktreeAdd` (`JGitOperationsWorktreeTest:339-373`, *re-read*) writes the reservation file under the library's name, asserts `BRANCH_CHECKED_OUT`, release `OK` with `refs/heads/<branch>`, the lock deleted, another branch's lock untouched and still blocking, the next add `OK`; the live checked-out case asserts no lock file (`:319-336`, *re-read*). The Javadoc and the guide state the release deletes a reservation whoever holds it. |
| D3 `worktreeSha` answers a capability refusal as one | shipped | `catch (CapabilityRefusedException e)` precedes the superclass arm (`JGitOperations:141-143`, *re-read*); `worktreeShaCapabilityRefused` (`JGitOperationsCapabilityTest:195-217`, *re-read*) builds a clean filter and a same-size modification and fails at the base by reading (the superclass arm answered `FAILED` "unavailable"). The "every operation" wording is narrowed, but not to a set a reader can tell apart (L2-3). |
| D4 mirrored tokens tied to the library, wording | shipped; the drift guard is partial by construction (L1-1) | `mirroredTokensAreProducedByRealLibraryStimuli` (`JGitOperationsCapabilityTest:221-262`, *re-read*): a custom `uploadpack` gives `process_execution` through `fetch`, an executable `pre-push` hook gives `repository_hook` through `push`, and the observed set equals `CAPABILITY_REASONS`. "Closed" is gone from `GitCoreMapping:30-37` (*re-read*). The three stubs that remain are labelled. The `.git` suffix is unlabelled at the transport and mock sites (L2-5). |
| D5 prefix clear shown by a test that can fail | shipped | `fileReplacingTrackedDirectoryWithGitlink` (`JGitOperationsSnapshotTest:329-362`, *re-read*) stages a real `GITLINK` entry `d/sub`, replaces `d/` by a file `d`, and asserts `d` present, `d/sub` absent and the bytes; without the clear at `CaptureSnapshots:189` the cache holds `d` and `d/sub` together and refuses (`DirCacheNameConflictException`, the message's mutation run reports `d d/sub`). `CaptureSnapshots.java` is declared and unchanged: the clear is load-bearing. |
| D6 `transportFailure` removed, traceability row | shipped | `transportFailure` appears nowhere outside `.plan/` (leaf, `git grep` at the merge); the `PM-EXEC-5` row names `releaseBranchReservation` and ADR `018`, `023`, `024`, and every ADR file and test class it names resolves (leaf). |
| no claim outruns the evidence | met by form | The assumptions are stated: ADR `024` names the reservation file name as an assumption on `LinkedWorktrees`. |
| build and Sonar | reported met | 942/942 on the module, 9,200/9,200 on `-am`, Sonar 0 open issues and gate OK are the message's; not re-run. |

Surface: **no file changed that no entry names.** One declared file is unchanged: `CaptureSnapshots.java`, which D5 allows
when the test shows the clear is load-bearing. `pom.xml`, the watch files and the specification files are correctly untouched.

Process notes recorded in the message, none a defect: CodeRabbit reviewed one head (4 inline threads, all fixed or answered
with a reason and resolved); Sourcery refused on its monthly quota; two Sonar findings (`S1130`, `S125`) were fixed in
`cef9188f`; `origin/main` was merged in once (`eb2a6be57`); the build server was off (17 in-process Maven calls); two
script-call rejections were self-corrected.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf. It wrote nothing and ran no build or test. It did not
  read the library sources or the PLAN-CL-84 guard source.
- **Verdict:** layer 1: no contradiction, one premise that holds only in part (minor); layer 2: all six deliverables trace to
  code and to tests that can fail, **no major**, five minors; layer 3: **no blocker, no major**, two infos that only a run or a
  library read could settle. **No major anywhere.** Nothing is placed (plan profile `default`).
- **Re-read by the orchestrator at the cited lines of `2d7902b85`:** `GitOperations:266-290` (the `logRange` Javadoc),
  `JGitOperations:58-75` (class Javadoc) and `:136-146` (`worktreeSha`), ADR `018:46-56`, `GitCoreMapping:30-40`,
  `JGitOperationsRangeLogTest` display names (`:48-380`), `JGitOperationsWorktreeTest:315-395`,
  `JGitOperationsSnapshotTest:325-375`, `JGitOperationsCapabilityTest:195-265`, `JGitOperationsRangeLogTest:318-345`, and the
  merge diff stat with the declared-versus-changed lists. Not re-read, kept as leads of the leaf: `ProjectReads:548-582`, the
  `CaptureSnapshots` insert path, the `Traceability.adoc` rows and the ADR `023` and `024` bodies, the rest of the three-parent
  test body (`:345-356`), the line-length observation, the library sources, and every build, coverage and Sonar result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | info | D4 asks for a test that shows "a token the library emits that the set does not contain". The library has no public enumeration and documents the tokens only as "e.g.", so no test can show an unknown token; the test can show drift of the two tokens its stimuli reach, and a stimulus-less addition to the set fails it (`JGitOperationsCapabilityTest:255-261`, *re-read*). The Done-when for D4 reads as if the whole drift were guarded. The owed-outside request for a public enumeration is what closes it. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | minor | **The `logRange` Javadoc over-states the one exception.** It says "any merge that is `TREESAME` to no parent under the prefixes … is listed by `git log`, whereas `logRange` omits it" (`GitOperations:279-285`, *re-read*). A merge that resolves a conflict is `TREESAME` to no parent and has a non-empty intersection: both list it, and `mergeWithResolvedConflictListsOnlyResolvedPath` shows that. ADR `023` and `provider-git.adoc` carry the condition "while the intersection is empty"; the Javadoc, which the spec makes canonical, does not, so the three places still do not say the same. |
| L2-2 | minor | The spec requires that a test pinning today's behaviour says so in its display name. Only the retitled clean-merge test does (`:147`). The three new tests (`:320`, `:357`, `:380`, *re-read*) change no production code, pass at the base and do not say so. The three-parent test also asserts only the octopus's paths and not the `[p2.md]` and `[p3.md]` its own comment derives (the leaf's reading; the assertion lines were not re-read). |
| L2-3 | minor | The "every operation" narrowing is not to a set a reader can tell apart. The class Javadoc (`JGitOperations:62-72`, *re-read*), ADR `018` (`:46-56`, *re-read*) and the guide still list `worktreeList`, `releaseBranchReservation` and `fetchCommit` beside the operations that can reach `RefusingFS`, while the new class Javadoc of `JGitOperationsMockCapabilityTest` says no real stimulus reaches those three. The behaviour is right (`withoutValue` prefixes a token the library returns); the wording does not say which listed operations can raise one. |
| L2-4 | minor | ADR `018:51-52` (*re-read*) says a public enumeration of the reason tokens "is requested upstream in `git-document-repository`"; `GitCoreMapping:36-37` (*re-read*) and `provider-git.adoc:51-52` say it is "owed outside". The spec says the plan drafts the text and does not edit that repository. The ADR reads as though a request had been filed. |
| L2-5 | minor | The D4(c) literals: `remote.git`, `cache.git` and `second-remote.git` are replaced by generated names plus `.git`, and the suffix carries a comment only in `JGitOperationsCapabilityTest` (`:92`, `:225`), not at the new sites of the transport and mock tests. `AbsenceContractsTest:104` and `JGitOperationsTreeTest:205` still resolve `remote.git` and `cache.git` without a comment; both are outside the declared surface. |
| L2-6 | info | D1 to D6 each trace to code and to a test that can fail by reading: the three-parent test fails if `changedPaths` reads only parent 0 or the union; the two-prefix test fails if only the first prefix filters; the root test fails if the empty-tree diff is lost; the D2 test fails at `blocked` if the file name were wrong. The D2 file name is the library's private convention copied by hand, not derived from it (`reservationFile`, `JGitOperationsWorktreeTest:376-384`, *re-read*); the real library's `BRANCH_CHECKED_OUT` before the release shows it is right, and ADR `024` states it as an assumption. |
| L2-7 | not shown | The message's "D3 order: test-first": the fix and the test are in one commit (`b6ca95f7`), and the base failure rests on a log outside the repository; by reading, the test fails at the base. The run counts (942/942, 9,200/9,200), the Sonar read, the coverage gate and the mutation run for D5 are run results, not re-shown. The four CodeRabbit threads are third-party text the leaf did not fetch. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | info | Checked correct by reading: `worktreeSha` catches the refusal before the superclass (`JGitOperations:141-143`, *re-read*); the other operations that catch `JGitInternalException` with no refusal arm (`mergeBase`, `readTreeAt`, `blame`, `mergePreview`, `diff`, `logRange`, `captureRefWrite`, `readFileOfWorkingRepository`) are object and ref reads; `status`, `commit` and `captureSnapshot` keep the refusal arm first. |
| L3-2 | info, not shown | The claim that those object- and ref-store reads "start no process and cannot raise a capability refusal" is stated as fact in the class Javadoc, ADR `018` and the guide. It is a statement about JGit and `git-core` internals (the in-core merger, attribute reads in `DiffFormatter`, `BlameGenerator`) that this repository cannot show; only a read of the library or a run can. |
| L3-3 | info, not shown | A merge `M` that is `TREESAME` to one parent while its other parent carries ahead commits touching the prefixes: `git log` follows only the `TREESAME` parent and does not list the other side's commits. Whether JGit's `TreeRevFilter` with `setRewriteParents(false)` also prunes that side is exercised by no test (`mergeCommit` and `mergeOfBaseIntoHeadWithOriginChangeIsNotListed` put the side commit on the followed parent). If it does not, the facade differs from the command line in a second case that ADR `023` and the Javadoc ("one exception") do not name. |
| L3-4 | info | Consumer effect of D3: `worktreeSha` can now answer `REFUSED_BY_POLICY` "capability refused: process_execution" where it answered `FAILED` "unavailable: …". It stays non-`OK` (fail-closed) and the contract Javadoc (`GitOperations:46-47`) says so; ADR `019:54` and `provider-git-ported.adoc:56` still describe the digest failure only as `FAILED` "unavailable". A consumer that switches only on `FAILED` to detect an unavailable digest would see a new outcome; the assembly is outside this repository. |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Code Standards | `Optional` is a return type only; no generic `Exception` in production code | conforms (a specific catch added, `transportFailure` removed) |
| CLAUDE.md Code Standards | JUnit 5 only; EasyMock doubles, no new hand-written fake; no hand-written `Dispatcher`; no AAA comments | conforms (the "Hand-derived expectation" comments are derivations the spec asks for) |
| CLAUDE.md Code Standards | Assertion messages of 20 to 60 characters | conforms by the leaf's count of every new message (30 to 52); not re-counted |
| CLAUDE.md Code Standards | Generator data, a contract literal said so | deviates, minor (L2-5) |
| CLAUDE.md Code Standards | `LogRecord` constants; every package documented and `@NullMarked`; every public type documented | conforms (nothing logged, no new package, `CAPABILITY_REASONS` package-private with a Javadoc) |
| CLAUDE.md Dependencies | No dependency or plugin added; no POM edit | conforms |
| CLAUDE.md Module Documentation | The docs say what the code does | deviates, minor (L2-1, L2-3, L2-4) |
| spec Expected Surface | Only declared files change | conforms (15 of 16 changed; `CaptureSnapshots.java` unchanged by design) |
| spec R10 | Every correction is proved by a test that fails first | partly shown by reading (D3 and D5 by reading; D1 pins existing behaviour and says so only once, L2-2) |

## Metrics and Anomalies

`total_tokens`, `model` and `effort` are `unknown` in the message: `landing-check` reports `complete: false` with those three
keys missing, as for every earlier landing of this epic; logged in this reconciliation's decision line and not a new defect.
Sonar: 0 open new issues, gate OK per the message (`S1130` and `S125` fixed on the way); not re-verified. `review-gate` re-read
at 0/0/0. `surface_delta` is `unmeasured`; the declared-versus-changed comparison above was made by hand. `guard: none on this
harness (unenforced)`, so "all kept" is not claimed. The line-length observation of the leaf (some added lines exceed 120
characters; the pre-commit gate did not reject them and no rule names a limit) is not a finding.

## Routing and Merge Behavior

Merged through the merge queue as a squash. PLAN-PV-15 ran alone beside no plan that touched `pm-provider-git`;
`origin/main` moved once during the run and was merged in before the enqueue. The orchestrator's range-log decision of the spec
(about 70 %: keep the code that drops a clean disjoint merge, correct the three statements, name the one exception) was taken
as written; the lane did not override it. Owed outside this epic (from the message): `plan-marshall-mcp` (the differential test of
`git.log-range` against `git log`, which must record the empty-intersection exception; see L3-3 for a second case it should
exercise) and `git-document-repository` (a public enumeration of the `RefusingFS` reason tokens and a distinct outcome or cause
for a transport `REFUSED_BY_POLICY`).

## Reconciliation Actions

- Queue row `PLAN-PV-15` transitioned to `shipped`, stamped `pr=963`, `landing=landings/PLAN-PV-15.md`,
  `plan_marshall_plan_id=rb-pv-15-git-facade-leftovers-2`; the inbox message archived. The row was `running`, operator-confirmed.
- **Unblocks:** nothing. PLAN-PV-06 is still held on PLAN-CL-51 D1 and PLAN-PV-08 waits on PLAN-PV-06. Both launch slots are free.
- **No major, nothing placed** (plan profile `default`: minors and infos stay in the landing record, and no follow-up becomes a
  spec without the operator's word). The five minors are doc and test-name defects with no effect on a consumer; they are named
  in `epic.md` Open Defects as UNPLACED so a later plan on `pm-provider-git` can pick them up.
- Owed outside gains one item for the assembly's differential test: a merge that is `TREESAME` to one parent while the other
  parent carries ahead commits (L3-3).
- The WS-01 charter and the spec move to the archive with the row (the workstream has no live row left).
