envelope_version=1
sender_type=plan
sender_id=rb-v2-278-git-metadata-include-scan-and-listing-tests
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-09T17:55:48Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-278-git-metadata-include-scan-and-listing-tests
epic=pm-mcp-core-m2-m4-v2
pr=#818
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# Landing: PLAN-V2-278 — the include scan reads git's rows, the opens refuse links, the lock hold lasts one advance

Merged as `946da3faefb975cdf6d017de34d1eb46bc29004d` through the merge queue (merge_group run 48365828355, success) at
PR #818, head `3482e6c3`. Standing rules read: r8 (2026-12-03; revision log r9 applies R22's cap of five deliverables).
Rules of this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20.

## 1. Deliverables

| Done-when | Verdict | Order | Evidence | Commit |
|---|---|---|---|---|
| Re-read at the head of `main`, drop what a merge settled, name the commit | met | none | re-read at `66f3c5bf`; `d2f8eef1..HEAD` in `runtime.job` is import/format only, so every cited defect stood | — |
| D1: the header-with-trailing-comment include is a part, a post-rebaseline edit is a difference, the control, fails at base `d2f8eef1` | met | test-first | `GitMetadataIncludeScanTest` fails at `66f3c5bf` (`maven-2026-12-09-075427.log`) and at the detached base `d2f8eef1` (`maven-2026-12-09-075923.log`); green `maven-2026-12-09-075647.log` | `434bc5cd` |
| D2: every named open refuses a link, a regular file is read; a listing over the row bound answers over-bound, at the bound is read | met | mutation-after | `maven-2026-12-09-080213.log` (NOFOLLOW removed: 2 failures), `maven-2026-12-09-080245.log` (row bound removed: 1) | `d0f3fc15` |
| D3: allowlist, timeout, bound, temp file, PATH each fail when the behaviour is removed; the bounded read fails on a post-size `readAllBytes` | met | mutation-after; the site assertion test-first | `maven-2026-12-09-080952.log` (allowlist), `081055` (timeout-kill), `081133` (bound), `081201` (temp mode), `081227` (cleanup), `081255` (PATH), `080918` (`readNBytes`→`readAllBytes`), `080757` (site assertion, test-first) | `c65b6a96` |
| D4: after a lock that was not taken the next advance writes the key, a rebaseline still clears a hold; the malformed-digest refusal is the pattern's | met | mutation-after | `maven-2026-12-09-081819.log` (advance), `094902.log` (the hold survives a no-op operation), `081913.log` (pattern); the bound expiry is pinned by `GitMetadataBaselineLockTest` at a real 300 ms cross-process timeout | `b8a75e2b` |
| D5: no contradicted claim, no `@Nullable` return in the four methods, Javadoc and ADR name the row bound | met | none | file search + reads | `6e60efde` |
| No claim that outruns the evidence; real git, no hand-built grammar | met | none | every include fixture is a real `git` listing | — |
| Build: `verify -Ppre-commit`, `-Pcoverage`, `-Pintegration-tests -pl pm-runtime -am` green | met | — | `maven-2026-12-09-172501.log` (9977), `172942.log` (9977), `173326.log` (44), all at `3482e6c3` | — |
| Sonar: open new-code findings `0` or dismissed; gate green | met | — | measured read at `3482e6c3`: 0 issues, 0 hotspots; quality gate passed | — |

Every line's order is also in the PR body's **Test evidence** section. `deliverables_done=5`: every Done-when is met.

Fix commits after the five deliverables (all from review): `c7a80593` (pre-commit rewrites), `03160708` (self-review round 1),
`7212bb17` (round 2), `433eac8f` (round 3), `bc5d3ffa`/`09db4e97`/`1c76ef83`/`2bd397af`/`3482e6c3` (the review findings).

## 2. Personas and skills

- D1–D4: `persona-implementer` (production code); D5: `persona-documenter`.
- Skills read before the work (spec's Read-the-skills-first, R20): `pm-dev-java:java-core`, `java-null-safety`,
  `java-security`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`, and `plan-marshall:persona-security-expert`
  (the review lens of D1–D4).
- Per deliverable: D1 six skills as declared; D2 five; D3 four; D4 four; D5 `pm-documents:ref-asciidoc`, `javadoc`,
  `java-null-safety`. Skills added for surface drift: none.

## 3. Hypotheses

- "git ends a comment at its newline, so a backslash inside a comment joins nothing" — **confirmed** by the real-git
  oracle in `GitMetadataIncludeScanTest.shouldFindAnIncludeBehindACommentOnItsHeader` (git lists `include.path` despite
  the `# c \` on the header line) and by the failing vector at base `d2f8eef1`.
- "verify-first: the outline reads `GitMetadataDigest`, `GitConfigurationListing`, `GitMetadataGuard` at the head" —
  done before D1/D4 (`66f3c5bf`).
- Claim labels: all five OBSERVED lines re-read at the head and corroborated (opens, lock/timeout, row bound,
  untested listing, `@Nullable` returns); the base's `Entry` record went with the hand parser.

## 4. Findings

Self-review (a `persona-code-reviewer` sub-agent, three rounds; at the limit the operator chose to proceed, status
`budget-exhausted`):

- Round 1 majors, all fixed in `03160708`: a lock hold cleared by an operation that wrote nothing (new test + mutation
  `maven-2026-12-09-094902.log`); an ADR sentence overclaiming the project-level hold; the subprocess count and the
  per-listing bound; the git-on-`PATH` withhold mode; the unstated FIFO window. Minors: a dead test helper, two
  package-info statements, an empty include path, an unclosed process stream, a missing generator annotation, the pm-core
  lock test's type, the pattern-acceptance control.
- Round 2 minors, fixed in `7212bb17`: coverage/integration evidence older than the head (re-ran), the empty-include
  test (+ mutation `095845`), a contradictory Javadoc sentence; line wrapping.
- Round 3 minor, fixed in `433eac8f`: the OS annotation and the shared-temp-dir counter of the listing tests.

PR review (coderabbit, required; sourcery optional was quota-refused):

- 8 findings at `46ea4f10`, fixed in `1c76ef83`: the ADR lock-free claim; the duplicate listing of a target; a shared
  include charged once per parent; a bare `include.path`; the environment test seeding; the untested exit-wait deadline;
  the copy-prefix literal; the pre-lock configuration/digest mismatch. The bare-`include.path` item was answered with a
  stated reason (the listing does not preserve the distinction; a bare directive names no target, so nothing is missed;
  ADR 027 records it).
- 2 findings at `2bd397af`, fixed in `3482e6c3`: the remote set read the root configuration a second time (now the
  hashed rows are passed in); the row queue could retain ~8 GiB (now paths are queued and listed on dequeue).
- Every thread is resolved after a reply naming its commit; the one review-body finding (`additional additional-1`) is
  disposed with `1c76ef83`.

## 5. Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling`): triggered 11:02Z on `433eac8f` — refused on
  its review limit; re-triggered 14:52Z after the 90-minute wait (§6 step 7), reviewed `8decb8cb` at 15:02Z (1 major),
  `46ea4f10` at 16:18Z (8 findings), and `2bd397af` at 17:23Z (2 majors); all findings fixed and every thread resolved.
  The last qualifying review covers `2bd397af`; the final head `3482e6c3` carries only its fixes, which the exemption
  covers.
- **sourcery** (optional): refused on its monthly quota ("reviews resume on 21 December 2026"); not gating.

## 6. Operator questions

1. "D1 unresolved include path: difference or skipped?" — options: a difference (fail closed) / skipped; selected
   **"A difference (fail closed)"**.
2. "D4 lock timeout: retry on the next advance or sticky until rebaseline?" — selected **"Retry on the next advance"**
   (the key is kept unwritten only while the lock was not obtained and cleared by the operation that obtains it and
   writes).
3. At the self-review round limit (3): "Continue, or proceed?" — selected **"Proceed to the pull request"**.
No free-text operator messages were sent.

## 7. Rule check

- **Guard: none on this harness (unenforced)** — `resolve` reported `guard: none`, so nothing was enforced and no
  guard-log line exists for the run; this is not "all kept".
- The run's own deviations, recorded by the run and not by a guard: one `find` (locating the generated version file) and
  one `git grep` (both before the base-copy recipe was settled), each read-only and replaced by the file tools; the base
  copy's test file and owner marker were deleted with `rm` as the base-sha recipe prescribes. No workaround followed a
  refusal.
- Skills and personas loaded as standards; no plan-marshall machinery was run outside the lane.
- Spec read: `resolve` read the **ledger worktree** copy (`spec_source: ledger_worktree`); no `spec_differ` marker.
- `executor-skew`: **match** (executor 0.1.2266 = lane 0.1.2266).

## 8. Build server

- Setup preflight (`worktree`): **down** (reason `unreachable`); the project is enrolled, the daemon was unreachable.
- Every build ran in-process: `mechanism: in_process_fallback` on each (`[BUILD-SERVER] resolved build … resolved=in_process,
  reason=unreachable`), zero daemon long-polls, no launch-fault retries, no killed jobs. The `build-routing` check answered
  `auto` with the worktree executor present, but the daemon stayed unreachable, so each build's own preflight fell back.
- No `runtime_stamp_reason` was returned.

## 9. Residue

- **Info, not fixed**: `includeIf.*` conditions are still followed without evaluation (pre-existing, fail-closed);
  the guard-level lock tests exercise the same-runtime holder branch, the 10-second bound expiry itself is proved only at
  the store level (`GitMetadataBaselineLockTest`); one ADR sentence ("the job that asked is refused") does not mention
  the worker-end report point; ADR 019's Status note is an additive amendment outside the stated surface (the ADR
  directory is shared bookkeeping, R19); `GitMetadataGuardTest` (689) and `GitMetadataDigestTest` (627) stay over the
  400-line `junit-core` budget, reported in the PR body (report-only, R20/D5(c)).
- The include scan now needs `git` on the resolved `PATH`: a host without it answers `unreadable` for every project with
  a configuration — fail-closed, stated in ADR 027 and `runtime-job.adoc`.
- A flaky pre-existing `pm-core` test (`CoverageItemTest.keepsAnAbsentFileAndBranch`, a random generator seed) failed one
  CI run at `1c76ef83`; the run was re-executed and passed. It is not this branch's; recorded here for the analysis.
- The detached base worktree `{plan}-base` (at `d2f8eef1`) was removed after its evidence; `cleanup_owed=false`. The
  plan worktree is removed, the branch deleted locally and remotely, and the main checkout switched and pulled to
  `946da3fa`.
