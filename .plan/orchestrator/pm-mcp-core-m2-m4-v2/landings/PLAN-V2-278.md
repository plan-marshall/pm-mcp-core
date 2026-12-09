# Landing Analysis: PLAN-V2-278 — the include scan reads git's rows, the opens refuse links, the lock hold lasts one advance (shipped: D1 and D2 met, D3, D4 and D5 partly; one layer-3 major, the lock hold is still sticky in production)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #818 (merge commit `946da3fa`, squash through the merge queue, 2026-12-09)

> Landing record, written by the `analyze` verb on 2026-12-09 (thirty-eighth pass) from the lane's landing message
> `rb-v2-278-git-metadata-include-scan-and-listing-tests-001` (`merge_state=merged`, `deliverables_done=5` of `5`; a lead,
> not a fact; `total_tokens` and `plugin_version` unknown, `self-review: budget-exhausted` after three rounds, sonar 0
> new issues, coderabbit's last qualifying review covers `2bd397af`, the final head `3482e6c3` carries its fixes), the
> merged change `946da3fa` and one read-only three-layer leaf (`execution-context-level-3`; it ran no build, so none of
> the lane's mutation logs was re-run). PR #818 was read as merged through `git log origin/main`. The orchestrator
> re-read, at `946da3fa`: `GitMetadataGuard.java:160-200` (`record` returns without writing over a readable baseline;
> `verify` answers `unreadable()` for a key in `lockNotTaken`), `:545-585` (`write()` is the only place that removes the
> key; `locked()` adds it on `LockNotTakenException`), `SubprocessJobRunner.java:596-610` (a git target whose `verify`
> reads `Changed` is refused before launch) and `:2008-2035` (`advanceGitMetadata` runs only after a launched job
> succeeded). `gitMetadataGuard.advance` is therefore reachable only after a pre-check that read `Unchanged`. The leaf's
> reading of the other points stands as its own, an unverified lead where not re-read. The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`, build server `down` (every build in process).

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1 | met | `GitMetadataIncludeScanTest:49-62` reads the header-with-trailing-comment include through real `git` and fails at the base; the own-line control and the post-rebaseline edit are covered. `~user` and a job's own `$HOME` have no test (L3-2) |
| 2 | met, one sub-clause by form | every named open goes through `openNoFollow` (`GitMetadataDigest:593`, the only `newInputStream` left in `runtime.job`); `GitMetadataOpenTest` refuses a link. "Over-bound without materialising (a counting stream)" is not built (L1-2, L2-1) |
| 3 | partly | no named fault for a git missing from `PATH` (L1-3, L2-2); the allowlist test pins the helper, not that `list()` applies it (L2-3) |
| 4 | **partly** | the Done-when clause holds in a unit test, the objective does not hold in production (L1-1, L3-1) |
| 5 | partly | `@Nullable` returns and the two test-only methods are gone, the five-argument `advance` is kept with a stated reason; the ADR and `package-info` sentence "holds one operation" outruns the code (L2-4) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing, a fresh context (reading merged code is the depth the dispatch rule exists for).
- **Verdict:** layer 1 findings (one major spec defect); layer 2 findings (minors, one by form); layer 3 one major and minors.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major, spec defect) | D4(a) says the key is "cleared by the next advance that obtains it and writes". An advance runs only after a job whose pre-check read `Unchanged`; the hold makes `verify` answer `Changed`, so no git job passes the pre-check and no advance can run: the clearing rule cannot fire in production, which contradicts the plan title "no sticky hold" | re-read | confirms the code, contradicts the lane's "met" | `SubprocessJobRunner:602-607`, `:2022-2033`; `GitMetadataGuard:194` |
| L1-2 (minor, spec defect) | D2's "over-bound without materialising it (a counting stream)" cannot be tested in that form: `GitConfigurationListing.rows(byte[])` takes an already-read 8 MiB array, so a counter has nothing to count | leaf | neutral | `GitConfigurationListing` |
| L1-3 (minor, spec defect) | D3(a) asks for git missing from `PATH` "refused with a named fault", but names no log record or fault type; the code can only answer an empty `Optional` | leaf | neutral | spec |

**Layer 1 verdict:** findings — one major and two minor spec defects (the spec is archived with this landing)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `GitMetadataDigest` include scan over `GitConfigurationListing.of` | `GitMetadataIncludeScanTest:49-62` (real-git oracle) | none | checked |
| 2 | `openNoFollow` (`GitMetadataDigest:593`) | `GitMetadataOpenTest`; `GitConfigurationListingTest:107-116` asserts the result at the bound and one over only | none | checked (by form for the bound) |
| 3 | `GitConfigurationListing:134-136`, `:140` | the allowlist test calls `sanitisedEnvironment` directly | none | partly |
| 4 | `GitMetadataGuard.locked` `:573-581`, `write` `:556-558` | `GitMetadataGuardTest` "WriteTheKeyByTheNextAdvance" calls `guard.advance` directly, without the pre-check production puts before it | none | partly |
| 5 | ADR 027, `package-info` | n/a | ADR 019 Status note is an additive amendment outside the stated surface (lane's own residue) | partly |

- L2-1 (minor): the row-bound test would stay green if the `rows.size() >= MAX_ENTRIES` check moved after the loop (`GitConfigurationListing:239`), so "while read" is met by form.
- L2-2 (minor): git missing from `PATH` answers `Optional.empty()` with no log record (`:134-136`, `:96-98`); the operator cannot tell "no git" from "text refused", and the listing now backs every digest.
- L2-3 (minor): `shouldBuildTheChildEnvironmentFromTheAllowlist` would pass if `list()` stopped calling `sanitisedEnvironment`; no end-to-end test that a `GIT_*` variable of the daemon does not reach the child.
- L2-4 (minor): the ADR and `package-info` say a lock that was not taken "holds one operation instead of the project"; the code clears `lockNotTaken` only in `write()`, and the lane's own `shouldKeepALockHoldThroughAnOperationThatWritesNothing` pins that a `record` or `advance` that writes nothing keeps it. The 10 s bound expiry is proved only at the store level (the lane reported this).
- L2-5 (minor): `GitConfigurationListingTest.shouldRemoveThePrivateCopyWhenGitRefuses` snapshots the shared `java.io.tmpdir` (`:324-329`); a concurrent listing makes it flaky.

**Layer 2 verdict:** findings — minors, one by form

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| **L3-1** | `GitMetadataGuard.java:573-581` (`locked`), `:556-558` (`write`), `:194` (`verify`), `:170-172` (`record`); `SubprocessJobRunner:602-607`, `:1364`, `:2012` | a lock-bound timeout: a same-uid process holds the store flock more than 10 s, or a slow digest does | `lockNotTaken` gets the key; `verify` answers `Changed(unreadable)` for every later comparison; git jobs are refused at the pre-check, so no `advance` runs; each LLM spawn calls `record`, which over a readable baseline writes nothing and clears nothing; the worker-end `verify` reports `Changed(unreadable)` on each LLM job end. The hold lasts until the operator rebaselines. Fails closed (availability, not a bypass) | **major** |
| L3-2 | `GitMetadataDigest.java:778-783` (`expandHome`), `:762-770` (`resolveInclude`) | an include value `~user/x` | only `~` and `~/` are expanded, with the JVM's `user.home`, not the worker's `$HOME`; `~user/x` falls to a path under the including file's directory (git expands it to that user's home, the leaf's recollection, not run). Fails closed unless a decoy `.git/~user/x` exists | minor |
| L3-3 | `GitConfigurationListing.java:273` | any `Path.of` refusal | catches `RuntimeException`, which CLAUDE.md forbids in production, silenced by a rewrite-disable comment and not by a reasoned `@SuppressWarnings`; it should catch `InvalidPathException` | minor |
| L3-4 | `GitMetadataDigest.of`; `GitConfigurationListing:57,159,200`, `:260-285` | a large include fan-out | one `git` spawn per config and include file, up to `MAX_INCLUDE_FILES` 1024, each up to 5 s read plus 5 s exit wait, under the flock and the monitor: can outlast another runtime's 10 s lock wait and so trigger L3-1; `git` is resolved from the daemon `PATH` with no digest (the ADR records it as an exception) | minor |
| L3-5 | `GitMetadataBaselineStore.awaitLock:179-181`, `:139-140`; `GitMetadataGuard:579-581` | a drain interrupt during the lock wait | `InterruptedIOException` is wrapped as a plain `UncheckedIOException`, the guard takes the sticky `unwritten` path: an in-memory permanent hold until restart | minor |
| L3-6 | `Files.newInputStream` after the NOFOLLOW check | a FIFO swapped in between check and open | blocks while the monitor and the flock are held; the ADR states it as the confinement's window | info (known residual) |

Checked, no defect: cycle, depth (10), budget (1024) and shared-include handling (`includes:644-674`); `includeIf` is
followed unconditionally, so it fails closed; the `rows()` parse (first newline, strict UTF-8, row bound 100000); the
temp file is owner-only and deleted in a `finally`; no argument injection (fixed argv, absolute program); process kill
and output bound are present; `Optional` and `@Nullable` usage conforms.

Smallest sound fix of L3-1 (the leaf's): clear `lockNotTaken` when an operation obtains the lock and reads a consistent
state, or do not hold at all when no baseline write was lost; then a test that goes through the pre-check, not through
`guard.advance` directly.

**Layer 3 verdict:** one major (L3-1), reported to the operator at once and staged only on the operator's word (R22); L3-2 to L3-5 minors stay in the record, none is a major.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md | assertion messages 20-60 characters | conforms on the leaf's read; the repo scanner passed in the lane's build |
| CLAUDE.md | no `Random`, no `UUID.randomUUID` as test data | conforms; names come from `Generators.letterStrings` |
| CLAUDE.md | never catch generic `RuntimeException` in production | deviates (minor): L3-3 |
| lane claim | "every include fixture is a real git listing" | holds; the oracle assertion is only in the first test, the others read through the digest, which also calls real git |
| lane rules | self-review before the PR | `self-review: budget-exhausted` by the operator's selection at round 3 |
| lane claim | `GitMetadataGuardTest` (689) and `GitMetadataDigestTest` (627) over the 400-line budget | confirmed, report-only |

## Residue

- Carried to a fix plan if the operator stages one: L3-1 (with L1-1), L3-2, L3-3, L2-2, L2-1.
- `includeIf.*` is followed without evaluation (pre-existing, fail-closed); a flaky `CoverageItemTest.keepsAnAbsentFileAndBranch` (random generator seed) failed one CI run and passed on rerun.

## Interaction with running plans

- 276: the only shared file is `doc/implementation-watch/job-runtime.adoc` (6 lines added near line 742, a log-assertion convention paragraph); 278 did not edit `SubprocessJobRunner`, `RuntimeLogMessages` or `runtime/verify`.
- 285: 278 edited `pm-core/src/test/.../store/GitMetadataBaselineSchemaParityTest.java` and `GitMetadataBaselineLockTest.java`; neither is in 285's surface list. If 285's sweep reaches the `core.store` schema-parity classes, re-read these two first.
