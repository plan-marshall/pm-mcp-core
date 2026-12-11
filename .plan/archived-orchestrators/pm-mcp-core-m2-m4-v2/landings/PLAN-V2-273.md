# Landing Analysis: PLAN-V2-273 — git's config read as git reads it, and bounded reads (shipped: D1, D3, D5, D6 met; D2 and D4 each one clause short; one layer-3 major lead)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #800 (merge commit `d2f8eef1`, 2026-12-08)

> Landing record, written by the `analyze` verb on 2026-12-08 (thirty-fifth pass) from the lane's landing message
> `rb-v2-273-git-config-advance-parse-and-bounded-reads-002` (a lead, not a fact; `total_tokens` and `plugin_version`
> unknown), the merged change `d2f8eef1` and one read-only three-layer leaf (`execution-context-level-3`). The
> orchestrator re-read `GitMetadataDigest.java:686-750` (`includePaths`, `logicalLines`, `isComment`). The earlier message
> (-001, `merge_state=open`) was a mid-flight reading. The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`.
> No build, test or mutation run was repeated; the lane's failing-run log ids are its own and are not re-verified. Sonar and
> the review numbers of the message (0 threads, 0 body findings, gate OK) were not re-read after the merge.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 git lists the rows; the advance compares ordered rows | **met**, one residue (F1) | all four vectors are in the merged tests and each differs in the compared rows: the comment-continuation vector (`GitMetadataConfigurationAdvanceTest:114-132`) against the real `push -u` control (`:57`); hidden include (`:206`); order digest; bare boolean vs empty value. The non-last-occurrence cell cannot isolate the per-occurrence naming (the order digest also covers every non-advanceable row's text): a weaker mutation cell than "one log id per cell" implies |
| D2 typed, bounded `administration`; worktree parts before the admission lock; bounded reads | **(a) to (c) met, (d) grow clause not met** | the bound is real (`readNBytes(limit + 1)`); the FIFO test fails if the type check goes; no test proves the read happens before the admission lock; no grow test exists, and the lane's reason (no seam) is self-inflicted: a package-private `boundedBytes(InputStream, limit)` fed an unbounded stream gives a deterministic bound test, and replacing `readNBytes(limit + 1)` by `readAllBytes` after a size check would not be caught |
| D3 real `git worktree move` and `repair`, every parser form | **met** | real-process tests exist and the `acceptedUnreadable` arm is asserted |
| D4 lock bound, `PM_RUNTIME-162` sites, malformed-digest refusal | **(a), (c) met, (b) not as written, reason verified** | `cui-test-juli`'s `LogAsserts` has no `LogRecord` overload (checked in the local repository, version 2.1.4; the managed version was not checked); the repository convention is `…Containing(X.resolveIdentifierString())` and an exact `assertSingleLogMessagePresent(level, format)` was possible. None of the `PM_RUNTIME-162` assertions checks the site argument (`locked`, `read`, `written`), so a mislabelled site passes; the new lock timeout has no guard-level log assertion; `malformedDigestIsRefused` does not isolate the pattern (the baseline constructor refuses first) |
| D5 `@Builder`, `Optional` returns, split | **met by the Done-when**, residue | `Entry`, `GitBaseline` and the listed returns are done; the counts add up (93 = 30+13+9+33+8); `GitMetadataGuardTest` and `GitMetadataDigestTest` stay above 400 lines (reported, not enforced); `@Nullable` returns remain in `GitMetadataDigest.linkTarget` (`:327`), `digest` (`:877`), `GitMetadataPaths.pointer` (`:197`), `pointerContent` (`:218`), none in the spec's list |
| D6 ADR 027, guides, Traceability, watch | **met, two statements left false** | `git grep` finds no "needs no second grammar" and no "snapshot in launch"; ADR 027 carries its amended-by note; the two false statements are F1's "fail-closed, as git reads it" and the symlink claim below |

The lane's `deliverables_done=4` of 6 is **true**.

## Findings

**Layer 3 (major lead, 60%): F1 the include digest and the remote set still run through the hand-written `logicalLines`.**
Re-read: `logicalLines` (`GitMetadataDigest.java:718-741`) treats a whole line as a comment only when its stripped text
starts with `#` or `;` (`isComment`, `:745-747`). A header line with a trailing comment (`[include] # c \`) is not a comment
line, so its trailing backslash joins the next physical line. By the rule the spec itself measured (git's comment ends at its
newline, so a backslash inside a comment joins nothing; the leaf's reading of git, not run) the join hides `path = /x` from
`scan`, and the included file never enters `parts`. The advance still sees a new `include.path` row as a difference, so the
D1 bypass is closed; the hole is after acceptance: once an operator `rebaseline`s a hold (the routine exit, and the guard
reports part names only), edits to that included file are invisible. ADR 027's Alternatives paragraph and `runtime-job.adoc`
say the include scan is "bounded, fail-closed" and read "as git reads it", which the code contradicts for this input. Fix
shape: take the include paths from the `include.path` and `includeif.*.path` rows git already lists.

**Layer 3 minors:** F2 (60%) `GitConfigurationListing.resolveProgram` (`:215-240`) runs the PATH-resolved `git`, not the
enrolment's digest-verified binary (the ADR admits it), the process inherits the daemon's cwd and sets no
`GIT_CEILING_DIRECTORIES` (30%); F3 (60%) the row bound is applied after the whole listing is materialised
(`GitMetadataDigest:397`; up to 2M `Row` objects for an 8 MiB listing, about 200 to 300 MB transient by estimate) and the
same shape holds in `entries()`/`includePaths` (`:579`, `:696`); F4 (55%) `configuration()` spawns one git process per
config file inside the JVM monitor and the store lock (`GitMetadataGuard.advance:259-261`), the lane's own residue; F6 (75%)
a lock-bound timeout is logged and then `unwritten.add(key)` (`GitMetadataGuard:542-548`), only `rebaseline` clears it, so a
10 s contention, which a same-uid worker holding the flock can cause, becomes a sticky project hold (fail-closed, an
availability cost); F7 (70%) the open is `Files.newInputStream(path)` without `NOFOLLOW_LINKS` (`GitMetadataDigest:334`,
`:529`, `:883`, `:904`, `GitMetadataGuard:357`, `GitMetadataPaths:219`), so the symlink-swap variant of the check/open window
is closable with one option while the FIFO variant is not; the lane's "NOFOLLOW" is the attribute read only; F8 (80%) the
5-argument `GitMetadataGuard.advance` (`:236-239`) has no production caller (`SubprocessJobRunner.java:2032` uses the
6-argument form) and fails closed without a subcommand; F9 (70%) strict UTF-8 on the listing and `pointerContent`, lenient
on `administration` (`:909`) and `linkTarget` (`:339`).

**Layer 2 minors:** `GitConfigurationListing`'s Javadoc says a git that writes more rows than the bound admits answers
empty, but `rows()` (`:159-180`) has no row bound (the check is `GitMetadataDigest:397`); ADR and guide say a symbolic link
is refused, true for the check only. Not tested for `GitConfigurationListing`: the environment allowlist and `GIT_*`
leakage, timeout and kill, the output bound, the temp-file mode and cleanup, a value with a newline, git missing from PATH.

**Checked and sound (read):** the environment allowlist (PATH and the Windows system dirs only), `--no-includes`, no
execution from `core.fsmonitor`, `sshCommand` or `credential.helper` by `git config --list`, the owner-only temp copy deleted
in `finally`, the kill on timeout, the 8 MiB output bound, the first-newline split, `valuePresent` carried into the digest,
the order digest excluding only the advanceable rows, `advancedConfigurationParts` taking decision and digest from one read,
`removable` and the three derivation checks, the `tryLock` with a 10 s deadline and an interrupted wait as its own fault.

## Reviewers

CodeRabbit required, two reviews at `68c07173` and `563c3d6`, 18 findings handled (the lane's account); Sourcery refused
(the pull request exceeds its 150,000-character limit), not gating.
