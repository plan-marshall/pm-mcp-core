envelope_version=1
sender_type=plan
sender_id=rb-cl-61-source-intake-documents-and-ledger
epic=pm-mcp-core-closure
kind=landing
created=2026-12-23T01:26:22Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-61-source-intake-documents-and-ledger
epic=pm-mcp-core-closure
pr=#1179
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=none-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=13
review_body_findings_handled=13
sonar_open_new_issues=0
```

# PLAN-CL-61 — source intake: documents and the ledger (merged)

Pull request **#1179** (https://github.com/plan-marshall/pm-mcp-core/pull/1179) merged into `main` as `4b16b169a`
through the merge queue on 2026-12-23. The worktree is removed, the branch pruned local and remote, `main` pulled.

## Standing rules

Revision **s5 (2026-12-17)**, the one the spec was started under; `main` moved to s6 on 2026-12-22 and plans already
running keep s5. Rules: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20, R22.

## Deliverables

All five are met as written, in the one pull request #1179.

1. Documents, copy or move, and documents written by others: `runtime.entry.DocumentsCheck`, `DocumentsIntake`,
   `DocumentsListing`, `LoopbackOnly`; `core.spi.TrackedPathPort`; `SourceManifest.Trust.THIRD_PARTY`
   (ADR core-store/151, runtime-entry/002).
2. An epic's sources in its ledger: `core.store.EpicSources`, `PendingEntryCreation` with a ledger resolver,
   `Moved.headerSources` (ADR core-store/152; it was written as 150 and renumbered, see Decisions).
3. The entry addressed like a plan or an epic: `runtime.entry.PendingEntryIndex` (ADR runtime-entry/004).
4. Loopback only: `runtime.entry.LoopbackOnly`, refused at the store as well (ADR runtime-entry/003).
5. The write order of `start.create-scope` and its recovery: `workflow.start.CreateScopeSequence`, `CreateScopeFacts`,
   `CaptureRefReconciler`, `EpicRowStartedReconciler`, `LessonClaimReconciler` (ADR workflow-start/001, accepted).

Builds at the merged head `5377a2bd1`: `verify -Ppre-commit` 23837 tests, `verify` 23837, `verify -Pcoverage` 23837,
integration tests `pm-core` 21 and `pm-runtime` 60, all green; CI green.

## Hypotheses

- CONFIRMED: an epic's sources are `sources/` beside `epic.json` in the ledger directory
  (`doc/specification/store-schemas/04-*.adoc:36`, `doc/specification/filesystem-layout/03-project-store.adoc:193`).
- PARTLY REFUTED: "deliverable 3 has little or no logic left". The per-workspace store, reader and resolver existed
  (`EntityAddressResolver.java:101-117`); a lookup by id across projects, a listing with the kind, and the tests
  across projects did not. Built as `PendingEntryIndex`.
- FALSE: "the trust enum of the manifest schema with its parity test". The source manifest has no `.schema.json` and no
  parity test; the enum lives in `SourceManifest.Trust` and its codec, and was extended there.
- FALSE: the task numbers T12/T13 of the spec are T13/T14 by position in `doc/plans/start-source-intake.adoc:27-28`.
- The surface's HYPOTHESIS file names held, with these beyond the list (R19): `QuestionLog.java`, `OrderedWrite.java`,
  `DocumentsListing.java`, `PendingEntryIndex.java`, `CreateScopeFacts.java`, `TrackedPathPort.java`.

## Findings

- sonar_open_issues: 0 at the merged head; quality gate OK; coverage on new code 92.0 %. Sonar raised ten findings on
  the pull request, one counted as a bug (a record with an array component); all fixed in the code, none dismissed.
- An upstream snapshot (`de.cuioss:git-core 0.1.0-20261222.162345-63`) turned `pm-provider-git`'s
  `JGitOperationsTreeTest.largeBlobOnTheCommonDirectoryIsRefused` red on every open pull request on 2026-12-22; the
  run stopped for it and went on after the operator said the fix was on `main` (#1169).
- `PathConfinement.java:273-287` classifies an over-long name from the operating system's error text, so two tests of
  `AsciidocLinkCheckerTest` fail on a host with a German locale. Predates this plan, not touched.
- `ReferencesCreatePort.createInitial` takes no transaction: the sequence calls it inside the first step before the
  commit, and whether the record joins the scope's transaction is the adapter's. The port should take the transaction
  or return the content to stage.
- The learned bound of `verify -Ppre-commit` (682 s) is below its duration on this host (about 710 to 760 s): the
  build ended as `timeout` once and was run with `--timeout 1500` after that.
- `review-gate` reported `review_body_findings_total: 0`; my own count of CodeRabbit's body findings is 13 (4 + 8 + 1
  over three reviews), each answered in a comment on the pull request.
- CodeRabbit reviewed again on its own after later pushes; no trigger comment was needed after the first.

## Decisions taken without asking

- The operator's "Rebase and land": `main` was merged into the branch, not rebased, so that a reviewed branch was not
  force-pushed. `main` was merged five times in all; the merges needed both sides of
  `generated-builder-refusal-exceptions.txt` and the fixture's call of `ReferencesStore.write` in its new signature.
- The ledger-copy ADR is `core-store/152`: `main` (#1170) took 150 while the pull request was open.
- Gate builds ran in-process under `LC_ALL=C.UTF-8` (the locale finding above). The executor skew was ignored on the
  operator's word.
- ADR numbers runtime-entry 002 to 004; every listing loopback-only; an entry id two projects hold is answered as
  ambiguous; the audit record of the capture ref and the epic row is appended before the write; `move` returns the
  header's source list and does not write `epic.json`; the gate's rewrites of foreign files went into their own
  commit; s5 kept after the merge of s6.
- Review fixes beyond the spec's text: a move deletes an original only while it holds the stored content; the
  create-scope order keeps an entry whose stores or transcript changed between its move and its deletion
  (`PM_WORKFLOW-106`, `Created.entryKept`); the row and the lesson claim are written under the plan lock and only
  while the plan runs, in the order and in the reconcilers; a bound on the entries a directory walk visits
  (`MAX_VISITED_ENTRIES`); the ledger copy forces its directories.
- Commits no reviewer saw in a full review: `720a95889` and the merge `5377a2bd1` (CodeRabbit's last full review was
  on `c99c35768`; it read `720a95889` in two thread replies only).

## Questions asked

- The executor skew at setup (answer: ignore it).
- The red `pm-provider-git` test from the upstream snapshot: fix in a separate pull request, here, or wait (answer:
  the fix is on `main`, land).

## Residue

- The read of a document is bound to its path, not to a directory handle: a directory above the file exchanged for a
  link between the real-path comparison and the open is not detected (`SecureDirectoryStream` follow-up; stated in
  `runtime-documents-intake.adoc`).
- The `RemovalRequest` of a tracked move names paths and no content, so the short landing deletes an uncommitted edit
  made after the intake; the request should carry the stored digest. Owed with the wiring to `ShortLanding`.
- A repeated epic creation refuses when the entry changed after the ledger copy; no rule resumes the first snapshot or
  retires the incomplete copy (ADR core-store/152).
- `EpicSources.forceAbove` ends its walk silently at a directory above the ledger directory that it cannot open or
  force, and knows no durable boundary: the resolver should name the root of the epics worktree.
- A transcript turn written between the last step's read and the entry's deletion is not seen (transcript writers do
  not take the workspace lock); keeping entry writers out during a creation is the assembly's admission.
- The request and the staged record of a creation are not compared for agreement (documented in the guide).
- The aggregate size of one pick is bounded by count and size per file only (256 x 16 MiB in memory at worst).
- No test of the lesson-claim reconciler for a plan that turns terminal between its two reads; the lock order is not
  proven in the `pm-workflow` tests (`TestLocks` enforces none); the I/O failure branches of the new classes are
  uncovered.
- A lesson released while its plan runs is claimed again at the next startup (the specification's predicate taken
  exactly); a link that named a moved file is left dangling; a possible stale workspace sidecar entry for a lesson
  source after `PendingEntryStore.remove` (unverified, predates the plan).
- `SourceManifest.holdsThirdPartyContent` has no caller here: feeding it into the plan's checks is in the owed-outside
  register.
- Runbook: gate 6 forced five merge rounds because `main` moved during each gate round of about 40 minutes; a rule
  for a busy `main` (for example: merge once, then let the queue build the rest when the move touches other modules)
  would have saved most of that time.
