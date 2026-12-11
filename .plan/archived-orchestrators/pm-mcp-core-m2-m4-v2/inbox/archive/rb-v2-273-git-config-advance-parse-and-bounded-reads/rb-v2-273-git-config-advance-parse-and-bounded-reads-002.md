envelope_version=1
sender_type=plan
sender_id=rb-v2-273-git-config-advance-parse-and-bounded-reads
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-08T12:15:04Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-273-git-config-advance-parse-and-bounded-reads
epic=pm-mcp-core-m2-m4-v2
pr=#800
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Guard: none on this harness (unenforced).

# PLAN-V2-273 landing — merged as #800, merge commit d2f8eef1

Standing rules: r8, rules R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20 read from
`.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`. The lane text was re-read at this session's start and after
each resume. This session resumed a worktree and PR that an earlier session had left open at `68c07173` with no progress
file; the file was rebuilt from git and PR #800 before continuing.

## 1. Deliverables

`deliverables_done=4`: D1, D3, D5 and D6 are fully met; D2 and D4 each carry one clause that is not met as written.

- **D1 — met.** Git lists the configuration itself (`GitConfigurationListing`: private owner-only copy, allowlisted
  environment, `--list --null --no-includes`), and the advance compares ordered rows. Done-when evidence: the
  comment-continuation vector is a difference (`GitMetadataConfigurationAdvanceTest.shouldNotAdvanceWhatGitReadsBehindACommentContinuation`)
  and was blessed at base `1f5734f43` (`GitMetadataAdvanceReadingTest.shouldNotBlessACommentContinuation`, order
  `test-first`, failing log `c6047b29ddee456cb9709b67ab859a7f.log`); non-last occurrence, hidden include and the
  `push -u` control are asserted. This session added the two majors CodeRabbit found in that reading: the order digest
  of the rows a `push` does not write (`shouldNotAdvanceAReorderingOfTheRowsAPushDoesNotWrite`) and the quoted include
  path split by a continuation (`shouldFollowAQuotedIncludeThatContinuesOnACommentLine`), plus strict UTF-8 decoding of
  the listing and the `valuePresent` distinction between a bare boolean and an empty value
  (`shouldNotAdvanceABareBooleanTurnedIntoAnEmptyValue`). Order for the existing cells: `test-first`/`mutation-after` as
  in the PR body; the new cells are `mutation-after` by inspection and are covered by the same tests.
- **D2 — not fully met as written.** (a)-(c) are met: `administration` is typed and bounded, the worktree parts are read
  before the admission lock, and both reads use `readNBytes(limit + 1)` with a row bound (two matched-control tests).
  (d) is met for the FIFO (a launch-level test with a real FIFO, `@EnabledOnOs(OS.LINUX)`, bounded wait) and for the
  over-bound link. The clause "a file that grows between the size check and the read stays bounded" is **not met as
  written**: `order: none`; no deterministic seam exists to grow a file between the type check and the open inside the
  test, and the guard's read is bounded by construction (`readNBytes(limit + 1)`), with the over-bound case tested.
- **D3 — met.** Real `git worktree move` and `repair` tests exercise the rewritten `gitdir` (`GitMetadataWorktreeAdvanceTest`),
  each parser form has its test including the `--expire=` form added and implemented this session
  (`GitMetadataJobTest.worktreeTargetIsTheSubcommandsPositional`, `worktreeSubcommandIsCarriedForMoveAndRepair`), the
  negative test now passes `repair` so `namesLinkBack` is the validator that refuses it, and the `acceptedUnreadable`
  arm is asserted.
- **D4 — not fully met as written.** (a) and (c) are met: the store lock waits inside a bounded deadline with a named
  fault (an interrupted wait is now its own fault), and the parity test fails on a malformed `parts` digest. (b) is
  **not met as written**, `order: none`: the spec names `assertSingleLogMessagePresent(…, record)`, and the managed
  `cui-test-juli` has no `LogRecord` overload (only the `String` and `…Containing` forms); the three `PM_RUNTIME-162`
  sites and `PM_RUNTIME-153` are asserted through the constant's identifier, which is what the earlier session recorded
  and this session confirmed by compiling against the library.
- **D5 — met.** `Entry` and `GitBaseline` carry `@Builder` (the include-scan `Entry` was slimmed to three components on
  self-review and no longer needs one); the listed `@Nullable` returns are `Optional`, plus `administration`; the split
  counts are 93 methods before and after (`GitMetadataGuardTest` 30, `GitMetadataWorktreeAdvanceTest` 13,
  `GitMetadataConfigurationAdvanceTest` 9, `GitMetadataDigestTest` 33, `GitMetadataConfigurationTest` 8). The
  `junit-core` 400-line budget is reported, not enforced: `GitMetadataGuardTest` 588, `GitMetadataDigestTest` ~600,
  `GitMetadataWorktreeAdvanceTest` 430.
- **D6 — met.** ADR 027 is amended (reading, repeated occurrences, order, bounded and typed reads with the
  check/open window named as the confinement's, the `repair` pre-check limitation); `package-info.java`,
  `runtime-job.adoc`, `core-store.adoc`, `store-schemas/10`, the PM-SEC-5 Traceability line and PM-WATCH-JOB-48 state
  what the code does; `GitConfigurationListing` is now named in the developer guides. No log record was added, so the
  generated listing is unchanged.

Every Done-when above references the PR body's **Test evidence** section, which survives the squash merge; the merge
commit is `d2f8eef1`.

## 2. Personas and skills

- persona-implementer for D1-D5, persona-documenter for D6, persona-security-expert and java-security as the D1-D3 lens,
  persona-code-reviewer for the self-review rounds.
- Skills read: java-core, java-null-safety, java-security, javadoc, junit-core, cui-testing, java-lombok,
  pm-documents:ref-asciidoc. `skills: none named` does not apply — the spec names them and all were loaded.
  `skills added: none` (no surface drift beyond the declared classes).

## 3. Hypotheses

All confirmed by reading at the head, as recorded in the earlier landing: `logicalLines` joined comments; `configuration()`
kept the last occurrence; `administration()` was unbounded; `worktreePartNames` ran under the admission lock; a real
move/repair rewrites the existing `gitdir`; `Entry`/`GitBaseline` lacked `@Builder`. This session additionally confirmed,
by compiling, that the `LogRecord` overload the spec names does not exist in the managed test library.

## 4. Findings

- CodeRabbit review 1 at `68c07173`: 12 inline findings and 1 body nitpick — all fixed in `fc76615d`, `b72514e1`,
  `56dbd72c`, `112b978f` (order digest, quoted include, temp-copy leak, unreadable config, gitdir rewrite restriction,
  malformed pointer bytes, derived admin filenames, fixture signing, `GIT_*` environment, lock-wait assertion) and their
  threads resolved with the commit named.
- CodeRabbit review 2 at `563c3d6`: 6 findings — malformed UTF-8 (`5c5639e9`), valueless vs empty value (`5c5639e9`),
  the negative-test gate (`5c5639e9`), the ADR row bound and reorder wording (`b1cdfd4f`), and the FIFO check/open window
  (documented in `b1cdfd4f` as the confinement's window, with the reason that Java exposes no descriptor-typed
  non-blocking open; answered, not code-closed).
- Self-review round 3 (dispatched this session): 5 majors, 5 minors, 9 info. Fixed 4 majors and 5 minors in `563c3d61`,
  `bbe45d7d` (`--expire=`, entry-count bounds at both sites, launch-level FIFO, lock tolerance, Optional returns,
  NOFOLLOW, Javadoc, four Sonar findings).
- Self-review round 4 (at the operator's word): 1 major, 9 minors, 2 info. Fixed in `5c5639e9`, `bc98024f`, `b1cdfd4f`
  (negative test gate, interrupted wait as its own fault, row-bound matched controls, `mkfifo` creation checks, slim
  include-scan `Entry`, the listing named in both guides, the carried-subcommand test, the ADR space). Open below.
- One new Sonar finding (`S3776` cognitive complexity) was fixed in `d2a7b4e2`; the final Sonar read on the merge head
  is 0.

## 5. Reviewers

- **coderabbit** (required; `quota_limited`, `review_complete_after_handling`): first triggered by the earlier session;
  rate-limited once (21-minute notice, waited out), then reviewed at `68c07173` and again at `563c3d6`; every finding
  handled; the standing review authorization is the branch used for the later heads. `review-gate
  --required-reviewer coderabbit` reports `merge_allowed: true` on the merge head with 0 unresolved threads and 0 body
  findings.
- **sourcery** (optional): refused — the PR exceeds its 150,000-diff-character limit; does not gate.

## 6. Operator questions

1. Earlier session: "Deliverable 1 leaves one design choice open (R07): how the advance reads git's configuration
   grammar" — options (i) let git list the rows / (ii) a corrected hand-written reader; selected "(i) let git list the
   rows".
2. This session: "Self-review round 3 found 5 majors, 5 minors and 9 info items ... two Done-when clauses cannot be met
   as written (D4(b)'s missing `LogRecord` overload and D2's file-grows seam). How should I proceed?" — options
   "Report both as not met as written, continue to the merge gate", "Continue with a fourth self-review round",
   "Stop before the merge gate"; selected "Continue with a fourth self-review round".
No free-text operator messages.

## 7. Rule check

- `guard: none on this harness (unenforced)` — the resolve result reported `guard: none`, so no guard-log line is
  reported and no "all kept" claim is made.
- This session issued no shell file operations (all reads and writes used the file tools), no inline Python and no
  `python3 -c`; one temporary file under `.plan/temp/` (this landing's predecessors and the progress file). Every build
  ran routed with the resolved canonicals. No rule break by this session. The earlier session recorded one break (a
  single inline-Python edit of `GitConfigurationListing.java`) in its own landing; the code was verified by the build.
- `spec_source`: `ledger_worktree`; `spec_differ` was not reported. `executor-skew`: `match` (0.1.2247).
- Restarts and re-dispatches: the progress file was rebuilt from git and the PR after a resume with no file; the
  self-review was dispatched twice (rounds 3 and 4) as sub-agents; one CI wait and one build hit their bounds and were
  re-issued.
- Surface delta (R19): the diff also touches `pm-core/.../GitMetadataBaseline.java` and
  `git-metadata-baseline.schema.json` (D4(c)'s digest pattern), `pm-core/doc/developer/core-store.adoc`, the new
  `GitConfigurationListing.java` and the split test classes — all explained by the spec's D1 option (i), D4(c), D5(d)
  and R06; none is unexplained.

## 8. Build server

Setup preflight `ready`. Every build ran `daemon_longpoll` (no `in_process_fallback`, no launch-fault retry, no killed
job). One queue wait behind another plan's build (up to ~740 s) and one explicit-bound expiry: `module-tests` at
`563c3d61` hit its 456 s bound with 9,503 tests passed and no failure, after which the split form was used
(`test-compile`, then `module-tests` with a raised bound). The full `verify` is green on the final head before the merge
and on the merged head; `module-tests` green at every pushed head from `112b978f` on (14,425-14,431 tests). No
`runtime_stamp_reason`.

## 9. Residue

- D2's "file grows between the size check and the read" test — not met as written; the read is bounded by
  `readNBytes(limit + 1)` and the over-bound case is tested, but no deterministic seam exists for the concurrent case.
- D4(b)'s literal `assertSingleLogMessagePresent(…, record)` — not met as written; the managed `cui-test-juli` has no
  `LogRecord` overload. The spec clause (not the code) needs the correction; the three sites are asserted through the
  constant's identifier.
- The five-argument `GitMetadataGuard.advance` overload remains as a test convenience; a future caller that omits the
  sixth argument derives no `gitdir` rewrite.
- `GitMetadataDigest.configuration()` runs one git process per configuration file inside the store lock; each is bounded,
  but the interaction with the new lock bound is a follow-up.
- The FIFO check/open window is documented as the confinement's; closing it in code needs a descriptor-typed
  non-blocking open the Java API does not expose.
- `GitMetadataGuardTest` and `GitMetadataDigestTest` remain above the 400-line `junit-core` budget (report-only, R20).
- The PR body carries no "Owed to the milestone exit" section; nothing concept- or user-level changed in this slice.
