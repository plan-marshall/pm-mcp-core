# Landing Analysis: PLAN-PV-12 — the git facade corrections

epic: pm-mcp-core-providers
workstream: WS-01
pr: #906 (https://github.com/plan-marshall/pm-mcp-core/pull/906), merged at `0a7eacaa6aa8d58ed4dac5078ed29885f7329673`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-12-git-facade-corrections-001.md`, after verifying its claims against git, the PR and the merged tree. The message
> is a lead, not a fact. PLAN-PV-12 is the fix plan the operator asked for on the PLAN-PV-10 majors.

## Deliverable Fidelity vs Spec

Corroborated: PR #906 reads `merged` through `ci pr view` and `gh` (`2026-12-14T00:05:54Z`), merge commit above, 25 files
(+549/-126), touching `pm-providers/pm-provider-git` and `doc/Traceability.adoc` only (no POM, no `pm-core`). `review-gate`:
0 unresolved threads, 0 body findings, `merge_allowed: true` (`all_handled`). The lane is `runbook` (harness `opencode`,
model `deepseek-v4.1-flash/high`); `guard: none`. `pm-provider-git` is unchanged between `0a7eacaa` and the current `main`.
The self-review ran before the pull request and ended `clear` after three rounds; the message reports the spec's own
miscount ("the three pass-through rows" against a base table of six) as the lane's carry-over.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 a refused path is named by a non-blank detail | shipped; the L3-1 defect is closed | `CommitPathRefusals.refusedPath` and `refusedRepository` (`:62-90`) answer `empty path` for a blank; all six `PATH_REFUSED` sites route through it; the self-review added eleven `NOT_A_REPOSITORY` sites; only `readFile` has a blank-root test (L2-3) |
| D2 a cache read opens the cache itself | shipped; L3-2 closed | `openGitDirectory` (`CommitPathRefusals:209-214`) demands `HEAD` in the directory, no walk-up; `cachePathBelowAWorkingTreeIsNoRepository` reads red at `933e4ca8`; the two pinning tests are unchanged |
| D3 `remoteRefused` and `capabilityRefused` get distinct stable prefixes; dead cases wired or removed | **partly shipped** (L3-1, L3-2, L2-1, L2-2) | `rejected` and `leaseRefused` are removed, `remoteRefused` is wired through `transportFailure`, `capabilityRefused` has callers; but `transportFailure` prefixes **every** `REFUSED_BY_POLICY` of fetch and push as "remote refused", and the capability class is prefixed on `status` and `commit` only (*re-read*) |
| D4 the start point of an existing branch | shipped as decided; the pin passes at the base | the orchestrator's decision (keep the library's stricter behaviour, no shim) is built: `WorktreeAddInput` Javadoc corrected, ADR `provider-git/022`, the `existingBranch` pin; the message states the pin has no fails-at clause (L2-5) |
| D5 a strengthened `SingleOpeningPointTest` | shipped, with gaps (L3-5, L2-4) | ten construct controls, a whitespaced call and a static import control; the type-level change (`open(Path)` with no file-system parameter) is the real guard |

Process notes recorded in the message, none a defect of the code: coderabbit refused twice on quota and reviewed on the
third trigger (one inline finding, fixed in `b7ee5fb9`); Sourcery refused on quota (optional); `origin/main` moved during
the run and was merged in at `c93cf998` with the gate re-run.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf; it ran beside the PLAN-PV-07 leaf, each with its own
  context. It wrote nothing and ran no build or test.
- **Verdict:** layer 1: sound for D1, D2, D4 and D5, **incomplete for D3** (1 major, 1 info); layer 2: delivered as written
  except D3 (5 minors, 2 info); layer 3: **rework on D3** (2 majors, 3 minors, 4 info). **No blocker; three majors.**
  Reported to the operator, not staged (plan profile `default`).
- **Re-read by the orchestrator at the cited lines of `0a7eacaa`:** `JGitOperations` `:676-704` (`fetch`, `push`),
  `:828-850` (`withoutValue`, `transportFailure`), `:706-718` (`fetchCommit`), `:144-176` (`worktreeAdd`, `worktreeList`,
  `worktreeRemove`); `JGitOperationsTreeTest:186-200` (the limit test reads `info.commonDir()`); `GitCoreMappingTest:58-72`
  (the `AMBIGUOUS` and `IDENTITY_MISMATCH` rows remain); and in the library checkout of `git-document-repository`
  (`673930d`, which may differ from the SNAPSHOT jar the build used) `JGitRepositoryOperations:710`, `:789`, `:1146`,
  `:1149-1151` (the library's `REFUSED_BY_POLICY` causes). Not re-read, kept as leads of the leaf: `CommitPathRefusals`
  `:62-90` and `:209-214` in full, the six `PATH_REFUSED` sites, the 11 `NOT_A_REPOSITORY` sites, the scan's blind spots
  (`SingleOpeningPointTest:47-49`, `:75-80`, `:120-124`), ADR 022's consequence sentence against the library's
  `JGitWorktreeOperations:389-392`, and every build, coverage and Sonar result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | **major** | **D3 has no rule for the transport arm.** In `fetch` and `push` the library answers one outcome, `REFUSED_BY_POLICY`, with free text for five causes (the remote policy, "not a URL", the push-destination limit "more than one push destination", a refused capability such as a present pre-push hook, a redirect); the facade cannot classify them from the outcome, and the spec neither offers a rule nor asks for a distinct outcome upstream. L3-1 and L3-2 follow from the gap. |
| L1-2 | minor | The spec's D3(c) "the three pass-through rows" miscounts the base table of six identity rows (the lane's carry-over; the guide's six-row account is right). |
| L1-3 | minor | "Matched control" is under-specified for D2 and D5, which allowed a control built from the same list the scan uses (L2-4). |
| L1-4 | info | The rest of the spec is consistent with the PV-10 findings it answers; D1 orders a sweep, D2 cites the walk-up with lines, D4 records the orchestrator's decision and its override, D5 forbids ArchUnit. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | minor | D3(c) asks each prefix to be asserted through the operation that produces it: `refusedRemoteIsNamed` covers fetch and push under an https-only policy, `JGitOperationsCapabilityTest` covers status and commit; none covers a capability refusal on fetch, push or `worktreeAdd`, nor `fetchCommit`'s refused remote — exactly the arms of L3-1 and L3-2. |
| L2-2 | minor | D3(c) asks to replace the identity pass-through rows; `AMBIGUOUS` and `IDENTITY_MISMATCH` still assert `GitCoreMapping::ambiguous` against itself (`GitCoreMappingTest:62-71`, *re-read*); four rows were removed, not all. Both mappings have production callers (`GitIdentity:79`, `:96`). The message reports D3 as MET. |
| L2-3 | minor | The D1 sweep closed eleven `NOT_A_REPOSITORY` sites through `refusedRepository`; only `readFile` has a blank-root test, the other ten share the helper and are unpinned, below the spec's "one test per further site". ADR 021's "no operation can hand the library a blank detail" rests on the helper, not on tests. |
| L2-4 | minor | The "matched control per construct" of D5 builds its source from the same list the scan uses (`SingleOpeningPointTest:75-80`), so it proves the substring match and not the real spelling; the old assertion that the opening point itself names the builder was dropped. The whitespaced-call and static-import controls are genuine. |
| L2-5 | info | The D4 pin `existingBranch` passes at `933e4ca8`, as the message says; the ADR 022 date, the Javadoc cross-reference and the Traceability rows are present. |
| L2-6 | info | By reading, the new tests fail at the base as the message claims (the empty commit path throws `IllegalArgumentException`; the other empty-path tests answer `FAILED`; the blank cache path throws; the remote, hook and filter tests expect a prefix the base lacks); `libraryLimitCarriesNoMappingPrefix`, `existingBranch` and the D5 tests pass at the base, which the message does not deny ("3 failures / 18"). |
| L2-7 | not shown | The base-sha runs, the 16 893 tests, coverage and Sonar are run results, not re-shown. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | **major** | **`transportFailure` prefixes every `REFUSED_BY_POLICY` of fetch and push as "remote refused"** (`JGitOperations:828-850`, *re-read*). The library gives that outcome for the push-destination limit (`JGitRepositoryOperations:710`), "not a URL" (`:789`) and a refused capability (`:1149-1151`, a present pre-push hook through `refusedCapability`) as well as for the remote policy (`:1146`), so a hook refused on a push now reads "remote refused:" instead of "capability refused:" and a library cause that PV-10's L3-3 wanted un-prefixed is prefixed. The plan re-conflates the two classes it set out to separate, in the transport arm; the Javadoc at `:834` ("a `REFUSED_BY_POLICY` of the transport is the remote the policy does not admit") is false. The capability example on push rests on the library's `transportFailure` and the `RefusingFS` Javadoc; the push-destination case does not. |
| L3-2 | **major** | **The stable-prefix claim does not hold in every arm.** The capability refusals of `worktreeAdd`, `worktreeList` and `worktreeRemove` pass through `withoutValue` or directly with the library's bare reason (for example `repository_hook`; `JGitOperations:144-176`, *re-read*); `fetchCommit` returns the library's refused-URL `REFUSED_BY_POLICY` bare (`:706-718`, *re-read*) while fetch and push prefix the same class. A caller cannot rely on "remote refused:" or "capability refused:" without knowing the operation; the class Javadoc, `provider-git.adoc:49-50` and ADR 018 present them as the rule. No caller reads the text today, so the effect is wording, not data. |
| L3-3 | minor | `libraryLimitCarriesNoMappingPrefix` reads `info.commonDir()` (`JGitOperationsTreeTest:192`, *re-read*); the library answers `NOT_A_REPOSITORY` for a working repository's git directory, so the facade fallback serves it and the 16 MiB check at `JGitOperations:757` is the facade's own copy; the test passes at `933e4ca8` too and cannot catch L3-1. The message's "the un-prefixed library limit is asserted" overstates it. |
| L3-4 | minor | ADR 022's sentence "checked out only with a start point that resolves and names its commit" is not exactly what the library does: for an existing branch a full commit id that differs from the tip gives `IDENTITY_MISMATCH` (`JGitWorktreeOperations:389-392`), a ref-valued start point resolving to another commit appears accepted, and the only "known start point" pin is `HEAD`, equal to the tip. The spec's verify-first matrix (existing or new branch, known, unknown or absent start point) is not documented for the known-but-different and absent cases. |
| L3-5 | minor | The opening scan cannot see every spelling: `new org.eclipse.jgit.internal.storage.file.FileRepository(x)` compacts to a string that does not contain `newFileRepository(`; method references (`Git::open`, `Git::init`, `FileRepository::new`) match none of the listed strings; the whole file `CommitPathRefusals.java` is exempt by name (`SingleOpeningPointTest:40`), so a third opening method there with a default file system passes; `renewGit(` is a false positive. |
| L3-6 | info | D1 is correct: a blank path gives `PATH_REFUSED` with `empty path`; `refusedPath` and `refusedRepository` use `String.isBlank`, the predicate of `GitResult`'s invariant; a whitespace-only path also answers `empty path` (deliberate, ADR 021). No remaining bare blank-capable `GitResult.of` site found; `ProjectReads:522` uses fixed text. |
| L3-7 | info | D2 is correct: `JGitSourceRepository` passes `<cache>/repositories/<name>.git`, so the walk-up was latent; a working-tree root given as the cache path now answers `NOT_A_REPOSITORY`, as at `933e4ca8^`. |
| L3-8 | info | The dead mapping cases are resolved: `rejected` and `leaseRefused` are removed (`REJECTED` and `LEASE_REFUSED` reach callers straight from the library, asserted at `JGitOperationsTransportTest:90-92`); no consumer outside the module reads `repository_hook` or `process_execution`; no regression in what the PV-10 delta pinned. |
| L3-9 | info | ADR 021 says a new hand-built blank-capable site is "what a review rejects"; no scan or test enforces it, so the helper rule is convention only. |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Dependencies | No new dependency or plugin; no ArchUnit added | conforms (no POM in the 25 files) |
| CLAUDE.md Code Standards | Package-private over public where possible | deviates, minor (`CommitPathRefusals.refusedPath` and `refusedRepository` are public static, used only in the package) |
| CLAUDE.md Code Standards | Absence is `Optional`; no generic exception | conforms |
| CLAUDE.md Code Standards | Pre-1.0: no shim; `package-info` with `@NullMarked` | conforms (ADR 022 rejects a shim; no new package) |
| CLAUDE.md Code Standards | `LogRecord` holders; JUnit 5 only; no new fake; no AAA comments | conforms (no logging added) |
| CLAUDE.md Code Standards | Assertion messages of 20 to 60 characters | conforms (by hand count, 25 to 56; the scanner was not run) |
| CLAUDE.md Code Standards | Generator data, a contract literal commented | conforms with notes (`'old.txt'`, `'big.bin'`, `'cache'`, `'empty-cache'` are fixture paths without a comment) |
| pm-dev-java:javadoc | `{@code}`, not markdown backticks | deviates, minor (`JGitOperations:834` uses backticks; the paragraph is also inaccurate, L3-1) |
| CLAUDE.md Module Documentation | Docs say what the code does; ADR numbers renumbered | partial (ADRs `021` and `022` are the next free numbers and linked; ADR 018, `provider-git.adoc:49-50` and the `GitCoreMapping` Javadoc present the prefixes as a rule that L3-1 and L3-2 contradict) |

## Metrics and Anomalies

`total_tokens` and `plugin_version` are `unknown` in the message: `landing-check` reports `complete: false` with those two
keys missing. Sonar: 0 open new issues, quality gate OK per the message (one `java:S1481` fixed in `9ec9d770`); not
re-verified. `verify -Ppre-commit` and `verify -Pcoverage` are reported green at `c93cf998` (16 893 tests); not re-run.

## Routing and Merge Behavior

Merged through the merge queue as a squash. PLAN-PV-12 ran beside PLAN-PV-04 and PLAN-PV-07 with no shared source file.
Owed outside this epic: nothing new; the earlier PLAN-PV-10 list (the assembly's imports of the library's outcome types,
the native build, the differential check, the Apache-2.0 notice, the `SystemReader` installation) stands.

## Reconciliation Actions

- Queue row `PLAN-PV-12` transitioned to `shipped`, stamped `pr=906`, `landing=landings/PLAN-PV-12.md`,
  `plan_marshall_plan_id=rb-pv-12-git-facade-corrections`; the inbox message archived.
- **Settled by this merge:** the PLAN-PV-10 findings L3-1 (empty commit path), L3-2 (cache walk-up), L2-1 (the start point of
  an existing branch, documented and pinned; L3-4 here is its residue) and L3-6 (the opening-point guard, with the gaps of
  L3-5 here). **L3-3 (collapsed refusal classes) is settled only in part**: the dead cases are gone and the prefixes exist,
  but the transport arm and the worktree and `fetchCommit` arms still conflate or omit them (L3-1, L3-2 here).
- Not carried by this plan, still open: PV-10 L3-4 (`SystemReader`) and L3-5 (the branch reservation file), the PV-10 minors,
  and the PLAN-PV-09 majors.
- Reported to the operator, not staged (plan profile `default`): the majors L1-1, L3-1 and L3-2. The minors stay in this
  record.
