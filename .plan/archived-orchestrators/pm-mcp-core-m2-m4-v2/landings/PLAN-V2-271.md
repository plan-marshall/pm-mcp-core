# Landing Analysis: PLAN-V2-271 — the git-metadata advance takes only what the job derives (shipped; one layer-3 blocker and two majors remain in the same advance, one layer-1 major)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #794 (merge commit `1f5734f43`, 2026-12-07)

> Landing record, written by the `analyze` verb on 2026-12-07 (thirty-first pass) from the lane's landing message
> `rb-v2-271-git-baseline-advance-window-001` (a lead, not a fact; `total_tokens` and `plugin_version` unknown, so
> `landing-check` reports it incomplete: the recorded runbook-lane defect, no new line), the merged change `1f5734f43`, the
> review numbers re-read through `runbook_lane review-gate --pr-number 794` (0 unresolved threads, 0 body findings,
> `merge_allowed: true`: equal to the landing) and one read-only three-layer leaf (`execution-context-level-3`). The
> harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`. No build, test or mutation run was repeated here; the
> lane's 14329 / 14329 / 44 / 21 test counts and the mutation runs it names are the lane's own and are not re-verified.
> Sonar: the lane's head read is 0 issues with the gate OK; the merged head was not re-read (not re-verified).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the same-line header vector is a difference; `*#stable` compared; branch keys | **shipped, but the entry reader is itself bypassable** (L3-1, L3-2) | `GitMetadataDigest` keeps no `#stable` part and compares every part; the four same-line vectors are a difference (`GitMetadataGuardTest`, parameterised); `advancedConfigurationParts` takes the parts only when every changed entry is a `branch.<name>` header, `.merge`, or `.remote` naming a configured remote, from the same read (`GitMetadataGuard.java:456-484`) |
| D2 worktree advance takes only job-derived parts; positional target | **shipped as specified** | `derivedWorktreePart` proves the bytes (link names its record, `gitdir` names its link, `commondir` is the git directory); `config.worktree` is never taken; four of seven subcommands tested (L2-2) |
| D3 gates, monitor, unreadable advance, storage fault, cross-process lock | **shipped; two tests thin** | `PM_RUNTIME-162`, the `baseline.lock` advisory lock (`GitMetadataBaselineStore.java:100-114`), the bounded monitor set; the `acceptedUnreadable` true arm has no test (L2-1) |
| D4 statements, layout docs, nonexistent test name, `RecordingResolverProvider`, Teredo and `DIRECT_CONNECTOR` controls | **shipped, one claim unborne** | the resolver provider and its service file are removed (grep-clean); "`PM_RUNTIME-153` asserted by its constant" is a containing match on the identifier string (L2-4); ADR 027 and the guide now over-claim the configuration file (L1-1) |
| D5 documents, ADR 027, the watch, the log listing | **shipped** | ADR 027 written, ADR 026 amended-by note, `doc/log-messages/pm-runtime.adoc` regenerated; its Decision on the configuration file is not true (L1-1) |

The lane's "5 of 5 met, bypass class closed" is **overstated**: the same-line-header vector it was written for is closed, and
the same class is reachable by two other inputs (L3-1, L3-2).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`) — reason: reading merged
  code on three layers is the depth the dispatch rule exists for; this landing is the successor of the 198 defects and a
  fresh read of the advance was the point of the plan.
- **Orchestrator re-reads:** L3-1 (`GitMetadataDigest.java:667-683`, with a `git config -f` run on a scratch file),
  L3-2 (`:376-386`, with `git config --get-all` on a scratch file), L3-3 (`:827-841`), L3-5 (`GitMetadataBaselineStore.java:100-114`),
  L2-3 (`SubprocessJobRunner.java:893-897`), L3-4 (`GitMetadataGuard.java:275-292`), L3-9 (`GitMetadataDigest.java:586`).
  The other points are the leaf's own and are recorded as leads, not re-read.
- **Verdict:** layer 1 findings (one major); layer 2 findings (minors); layer 3 findings (one blocker, two majors, minors).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (major) | ADR 027 rejects option (i) for needing a second grammar of git's format and says option (ii) needs none because an entry the reader cannot place is never advanceable. Not true: the landing implements an entry reader, a second hand-written grammar, and anything it drops or merges yields no entry and is blessed. The spec's option (ii) ("take a part unchanged until the job started and changed by the job") is unsound for a file the job itself writes: `.git/config` is both the job's and the worker's. `package-info.java`, `runtime-job.adoc` and the Traceability line state "a part a worker could have written is a difference" for the configuration file, stronger than the code. | checked | refutes | `pm-runtime/doc/adr/runtime-job/027-…adoc:58-61, 73-76` (leaf-read; not re-read) and the two re-read defects below |

**Layer 1 verdict:** findings — 1 (major).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `GitMetadataDigest`, `GitMetadataGuard.advancedConfigurationParts` | same-line vectors (4), `shouldCompareAPartNamedLikeTheStableSuffix`, `shouldAdvanceTheConfigurationPartsOfAPush`; **none uses a comment-continuation or a duplicate key** | none | checked |
| D2 | `derivedWorktreePart`, `SubprocessJobRunner.worktreeTargets` | `worktreeTargetIsTheSubcommandsPositional` covers `add -b`, `add --detach`, `move`, `prune` and one unknown option; **`remove`, `repair`, `lock`, `unlock`, `-B`, `--reason`, `--expire=` have no test** (L2-2); `shouldAdvanceAWorktreeMove` fakes a move as "delete a link, create a second record" (L3-4) | none | checked |
| D3 | `baseline.lock`, `PM_RUNTIME-162` | the `written` site of 162 is asserted, the `locked` and `read` sites are not; `acceptedUnreadable`'s true arm (a `record()` after an accepted unreadable baseline) is reached by no test (L2-1, not shown by reading); the two-thread test fails only probabilistically if the monitor is removed | none | checked |
| D4 | removals, controls | the containing-match form `assertSingleLogMessagePresentContaining(…, X.resolveIdentifierString())` stays for `PM_RUNTIME-153` (L2-4) | `WorkerEgressProxy.directConnector()` is a package-private seam in the main tree, added for the control (explained by D4(e)) | checked |
| D5 | docs | `RuntimeLogMessagesTest` regenerate flag | the ADR's "in `launch`" is wrong: the snapshot is taken in `start` before the pre-check (`SubprocessJobRunner.java:594-604`; the lane's claim (d) holds) | checked |

- L2-1 (minor, not shown by reading) `acceptedUnreadable` true arm untested (`GitMetadataGuardTest.java:671-684` vs `GitMetadataGuard.java:154-156,167-170`).
- L2-2 (minor) four of seven worktree subcommands tested (`GitMetadataJobTest`, `worktreeTargetIsTheSubcommandsPositional`, about `:363-395`).
- L2-3 (minor) the lane's residue "`worktree add --orphan` is not in the option table" is **wrong**: `--orphan` is in `knownFlag` (`SubprocessJobRunner.java:896`, re-read). Whether git's `--orphan` takes a value in every version was not checked.
- L2-4 (minor) the PR's "asserted once by its constant" does not hold under D4(d)'s wording; the new 162 test uses the same containing form and one of its three log sites.
- L2-5 (info) the parity test `writtenDocumentSatisfiesSchema` checks members, the format-version const, `withheld` and that `parts` is an object; it checks no `parts` pattern or bound, so a malformed digest string cannot fail it (the lane admitted the pattern gap).

**Layer 2 verdict:** findings — 5 (minors and one info); the 13 named tests exist.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `GitMetadataDigest.java:667-683` (`logicalLines`), `:511` (`entries`), `:644` (`includePaths`); `GitMetadataGuard.java:475-481` | the file text `[branch "m"]` / `remote = origin` / `# x \` / `[core]` / `# y \` / `fsmonitor = /tmp/evil`. The reader joins a line ending in a backslash with the next line **even in a comment**, so `# x \` + `[core]` is one comment and `# y \` + `fsmonitor = …` is another; **git does not continue a comment** (it tests `comment` before the backslash). Re-verified: `git config -f` lists `branch.main.remote=origin` and `core.fsmonitor=/tmp/evil` | the hidden lines produce no entry, so `changed` holds only the legitimate `push -u` entries, `advanceable.containsAll(changed)` passes and `advancedConfigurationParts` persists the **whole file digest**: a worker with a writable `.git/config` has `core.fsmonitor`, `core.hooksPath`, `core.sshCommand` or `credential.helper` blessed after a server `git push` job. The same joiner feeds the include scan, so a hidden `[include] path = …` is neither followed nor digested. The tests cover only same-line headers | **blocker** |
| L3-2 | `GitMetadataDigest.java:376-386` (`occurrences.merge`, `entries.put(entryName, digest#n)`), `GitMetadataGuard.java:466-475` | a multi-valued key present twice in the pre-job snapshot (`credential.helper`, `remote.<n>.url`, `pushurl`, `url.<b>.insteadOf`); the worker edits a non-last occurrence. Re-verified: `git config --get-all` returns both values | repeated entries collapse to the last one, so only the last occurrence's value and the count are kept; the edit leaves the entry digest unchanged, `changed` stays the legitimate entries, and the whole file is blessed. ADR 027:75-76 ("a reordering of repeated entries stays a difference") is true only when the last one changes. No test has a duplicate key | **major** |
| L3-3 | `GitMetadataDigest.java:827-841` (`administration`), `:252-275` (`worktreePartNames`); `SubprocessJobRunner.java:1297-1300, 797, 2018` | a FIFO at `<target>/.git` (the read blocks forever), or a symlink to `/dev/zero` or a huge file (the heap) | `Files.readString(linkFile)` with no size bound and no regular-file check, called inside `admission.lock()` in `launch` for every `worktree add/remove/move/lock/unlock/repair`: one hung read stops all job admission in the daemon; it also runs in `refreshedWorktreeParts` on the settle thread. The lane rated it low ("unbounded"); it is more than that. Unreachable where the confinement's read-only `.git` link is enforced (defence in depth) | **major** |
| L3-4 | `GitMetadataGuard.java:275-292`; test `GitMetadataGuardTest.java:461-478` | a real `git worktree move` rewrites the existing record's `gitdir`, present on both sides with a new digest; every `repair` too | `advancedWorktreeParts` handles only parts new on the current side and removed parts, so a legitimate move or repair stays a difference and the project is refused (fail-closed, availability only). `shouldAdvanceAWorktreeMove` models a move git does not make and passes. Git's behaviour here is read from its source, not run | minor |
| L3-5 | `GitMetadataBaselineStore.java:100-114`; `GitMetadataGuard.java:140-142, 118-120, 502-509` | a foreign holder of `baseline.lock` that stalls | `channel.lock()` has no timeout while the JVM monitor is held; the monitor is one of 64 buckets by path hash, so another project in the same bucket blocks too. The failure paths are sound: a lock failure becomes `UncheckedIOException`, logs `PM_RUNTIME-162`, the project joins `unwritten`, nothing is advanced or blessed. No test covers the `locked` or `read` log arms | minor |
| L3-6 | `GitMetadataDigest.java:508-523, 475-478`; `GitMetadataGuard.java:317-320` | a `.git/config` of 8 MiB | one object with SHA-256 per line (millions of entries, hundreds of MB of heap) at every push start and advance; `read()` and `readBounded()` check the size and then `readAllBytes`, so a file that grows between the two is unbounded | minor |
| L3-7 | `GitMetadataGuard.java:299-312, 356-372, 389-400` | a worker choosing a different link location that names the record back; a worker deleting a link file in a `prune` window | derivation proves self-consistency of the `gitdir`/link/`commondir` bytes, not authorship; a deleted link is dropped from the baseline (`removable` is true for any path outside the registry). No code-execution path: no configuration or hook is carried and `config.worktree` is never taken | minor |
| L3-8 | `GitMetadataDigest.java:451-473, 441-451` | none | `configurationEntries` (public) and `advanceableConfigurationEntries` are called only from tests | info |
| L3-9 | `GitMetadataDigest.java:586`, `SubprocessJobRunner.java:1066` | none | `Entry` (five components) and `GitBaseline` (four) lack `@Builder` (CLAUDE.md); the lane named only `GitBaseline` | minor |

**Layer 3 not shown by reading:** L3-4's real `git worktree move` / `repair` behaviour (read from git's source, not run), and
the `acceptedUnreadable` arm (L2-1); both need a run.

**Layer 3 verdict:** findings — 9 (one blocker, two majors, five minors, one info). **Reported to the operator at once;
none is fixed inline.**

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no generic `Exception`/`RuntimeException`/`Throwable` catch | conforms | catches are `IOException`, `UncheckedIOException`, `StoreRefusal`, `InvalidPathException`, `OverlappingFileLockException` |
| CLAUDE.md § Code Standards | `LogRecord` constants in the module's holder, ranges, documented | conforms | `PM_RUNTIME-162` (WARN 100-199), `doc/log-messages/pm-runtime.adoc:114` |
| CLAUDE.md § Code Standards | every logged `LogRecord` asserted by its constant with `LogAsserts` | deviates (partly) | containing-match form; only the `written` site of 162 has a test (L2-4, L3-5) |
| CLAUDE.md § Code Standards | absence is `Optional`, never a `@Nullable` return | deviates | new `@Nullable` returns: `derivedWorktreePart`, `readBounded`, `content`, `pointer` (Guard); `read`, `sectionHeader` (Digest); `subcommand`, `worktreeTargets`, `positionals` (Runner) |
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | deviates | L3-9 |
| CLAUDE.md § Code Standards | package-private over public where possible | deviates | L3-8 |
| CLAUDE.md § Code Standards | no hand-written fakes; EasyMock only | conforms | `RecordingResolverProvider` and its service file are removed; no new fake |
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms (sampled) | the shortest read is exactly 20; not scanned mechanically |
| junit-core | split a test class above the 400-line budget by behaviour | deviates | `GitMetadataGuardTest.java` 838 lines (+340 here), `GitMetadataDigestTest.java` 615 |
| java-security | an untrusted worker file read is bounded and typed | deviates | L3-3 and L3-6 |

## Minors kept here (no deliverable)

Per the default profile, only majors become deliverables; the minors and the info stay in this record unless a plan that
carries the blocker and the majors takes them as residue.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-4 | minor | `GitMetadataGuard.java:275-292` |
| L3-5 | minor | `GitMetadataBaselineStore.java:100-114` |
| L3-6 | minor | `GitMetadataDigest.java:508-523` |
| L3-7 | minor | `GitMetadataGuard.java:299-400` |
| L3-9 | minor | `GitMetadataDigest.java:586` |
| L3-8 | info | `GitMetadataDigest.java:441-473` |
| L2-1 to L2-5 | minor / info | see Layer 2 |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none).
- Duration: not measured by the lane; the leaf read took about ten minutes.
- Anomalies: three self-review rounds (15, 12 and a closing round) and nine CodeRabbit threads; the early builds fell back
  in-process (`in_process_fallback`, `reason=unreachable`) while the daemon was down, then ran routed once it returned.

## Routing and Merge Behavior

- Review: `coderabbit` (required, `quota_limited`) one rate-limit refusal then a qualifying review, nine threads handled;
  `sourcery` quota-limited, not gating. Re-read with `runbook_lane review-gate --pr-number 794` at the time of this
  analysis: 0 unresolved threads, 0 body findings, `merge_allowed: true` — equal to the landing. `review_body_findings_handled`
  (0 of 0) is not re-verified from the progress file (nothing to re-read at zero findings).
- CI/merge: merged through the merge queue as `1f5734f43`; `build (25)` green at the head per the lane.
- Sonar: `sonar_open_new_issues=0` is the lane's; not re-verified at the merged head.
- Collisions: none recorded. The assembly `plan-marshall-mcp` must be re-read against the deployed `SNAPSHOT`
  (`GitMetadataDigest.STABLE` is removed and `advance` gained a parameter).

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-V2-271 --status shipped`
- [x] row `pr` stamped — `#794`
- [x] row `landing` stamped — `landings/PLAN-V2-271.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-v2-271-git-baseline-advance-window`
- [x] epic.md reconciled: the 271 landing entry, the 198 Open Defect closed as delivered, the new 271 Open Defect
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated; the message and the pair archived

## Follow-Ups

- **The blocker and the two majors (L3-1, L3-2, L3-3) and the layer-1 major (L1-1)** are the same advance as 271 and
  would carry one more plan. The default profile reports a layer-3 defect at once and stages it only on the operator's word;
  no staged plan fits (259 is a held parity-pin closeout and 141 and 78 are unrelated), so the answer is a new successor plan.
  Recorded below in the epic's Open Defects as awaiting the operator's word.
- The minors (L3-4 to L3-9, L2-1 to L2-5) travel as residue of that plan if the operator stages it, otherwise they stay here.
- The lane's own residues: `worktree repair` (understated: every `repair` and `move`, L3-4), `--orphan` (wrong, L2-3),
  `administration()` unbounded (understated: L3-3), `GitBaseline` without `@Builder` (also `Entry`, L3-9), the parity
  test's `parts` pattern (L2-5), the upgrade hold (fail-closed; every existing baseline is refused after the upgrade until
  one `rebaseline` per project, by the spec's no-migration decision).
- Owed in `plan-marshall-mcp`: re-read the assembly against the deployed `SNAPSHOT` (the removed `STABLE`, the new `advance` parameter).
