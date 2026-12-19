envelope_version=1
sender_type=plan
sender_id=rb-ar-21-documentation-verbs-fourth-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-19T15:02:24Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-21-documentation-verbs-fourth-leftovers
epic=pm-mcp-core-architecture
pr=#1090
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: s5, R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24

## 1. Deliverables

All four deliverables were met; test order is test-first (the red test was observed failing on the head before the fix). The original failing-run commits are the pre-rebase branch SHAs; the PR body's Test evidence section records each raw log identifier.

1. **Formatter list context and Asciidoctor table metadata** — met.
   - Tests: `attachedParagraphAfterContinuationNeedsNoBlankLine` (4 cases), `pendingSeparatorSurvivesBlankLine`, `pendingSeparatorSurvivesAttributeEntry`, `pendingSeparatorClearedByParagraph`, `repeatedFormatAttributeKeyTakesLastValue`, `commaAndColonDelimitedTablesAreCsvOrDsv`, `defaultTableCellGetsNoBlankLine`, `hostileTableSeparatorIsLinear`, `cleanFileIsUnchanged`/`formatIsIdempotent` via `clean.adoc`.
   - Order: test-first; failing run `c535334f9`, output `maven-2026-12-18-223546.log` (12 failed, 0 errors); implementation `f5220e797`.
2. **Linear confinement classification naming a real location** — met.
   - Tests: `longTargetPathIsClassifiedLinearly`, `refusedPathThroughSymlinkAndParentIsOutside`, `unlocatedDeniedProbeIsItsOwnFinding`, `unlocatedCanonicalizationFailureIsItsOwnFinding`, `realDeniedProbeIsClassifiedInside`, `unknownFailureClassUsesTheNeutralPhrase`, `unknownFailureMessageFallsBackToOther`.
   - Order: test-first; failing run `f5220e797`, output `maven-2026-12-18-233701.log` (5 failed, 0 errors); implementation `700b9abfd`.
3. **Section-ID numeric-reference reduction and remaining divergences** — met.
   - Tests: `sectionIdAgreesWithRecordedAsciidoctorOutput` (new numeric/entity/tag/character-replacement/image-macro rows), `secondEmptyTitleHeadingGetsNumericSuffix`.
   - Order: test-first; failing run `700b9abfd`, output `maven-2026-12-19-002929.log` (15 failed, 0 errors); implementation `6e7808a72`.
4. **Absence is not a `@Nullable` return; conformance tests and records sound** — met.
   - Tests: `pendingExplicitIdSurvivesPunctuatedBlockTitle`; structural checks through `AsciidocFormatterTest`, `PathConfinementTest`, `HandWrittenDoubleScanTest` and loader tests.
   - Order: test-first for the behavior test; failing run `6e7808a72`, output `maven-2026-12-19-004041.log` (1 failed); implementation `a2ebe01b3`.

Final-head local runs on the rebased branch (`a322056aa` and `0631e56ed`): quality-gate `maven-2026-12-19-140519.log` (20,746 tests green on `0631e56ed`), full verify `maven-2026-12-19-142605.log` (20,746 green), coverage `maven-2026-12-19-144241.log` (9,427 green), integration `maven-2026-12-19-144642.log` (21 green). Earlier per-head runs on the pre-rebase history are recorded in `progress.md`. The branch was rebased onto current `origin/main` after the base was force-rebased; the final PR head before the queue merge was `0631e56ed`, merged as `391af3ae9ff52cffba04d88bfb1b14111d837453`.

## 2. Personas and skills

- D1: persona `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- D2: persona `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- D3: persona `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- D4: persona `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- No additional skills were added for surface drift; the R20 reads were the declared skills plus `persona-implementer`.

## 3. Hypotheses

- **Confirmed**: a multi-character table separator makes per-line `indexOf` quadratic (`BlockTracker` pre-change `indexOf` path at the reviewed lines 114, 248); `hostileTableSeparatorIsLinear` timed out at 2 s on the red head and passes with the KMP `Separator`. Fixed by linear `Separator.indexOf`.
- **Confirmed**: the block-title/metadata grammar differed between readers and changed a result; Asciidoctor 2.0.26 gives `custom` and `_intro` for `[[custom]]`, `.-foo`, `== Intro`, `== Intro`, while the checker's `isBlockMetadata` rejected `.-foo` and allocated `_intro_2`. Fixed by the shared `BlockTracker` metadata grammar (`isBlockTitle`, `isAttributeList`, `isAttributeEntry`, `isBlockMetadata`).
- **Confirmed**: a pending explicit ID on a punctuated block title was mishandled (`AsciidocLinkChecker` allocated `_intro_2` instead of Asciidoctor's custom/`_intro` result). Fixed and pinned by `pendingExplicitIdSurvivesPunctuatedBlockTitle`.
- No hypothesis was refuted.

## 4. Findings

- Self-review round 1: `@Nullable` classify/resolvePrefix returns -> `Optional`; overstated classification docs narrowed; nullable-role coverage restored; `Location.CONFINED`; exhaustive block-case switch; all fixed in `90f1993c4`. Round 2: clear (no open defects).
- CI: initial Sonar run found 4 issues in `AsciidocLinkChecker`/`BlockTracker` (fixed `9357047da`); later Sonar findings (`java:S3776`/`java:S6885` and two earlier BlockTracker findings) fixed in `1420fc67f`, `d710181bd`, `735478305`; final Sonar 0 open issues.
- CodeRabbit review threads, all replied and resolved: column `cols` styles, named entities and last-active-cell -> `2d8eb2cad`; compact `N*` repeat/rowspan fixes -> `ff3af77ba`/`879ce6cda`; mixed-expiry/large-repeat/mixed-style -> `0f49a76f7` and `6d4bc22b9`; discard partial style and mixed-style warning -> `05aad7a71`; `CellSpec` `@Builder` -> `879ce6cda`.
- CodeRabbit review-body findings: `Detailed` 3-arg constructor break declined (pre-1.0 no compatibility shims per `CLAUDE.md`, assembly rebuilt against SNAPSHOT); clean-fixture attribution fixed and guide updated; build-time macro-name generation declined (no new dependency/plugin; Javadoc plus recorded TSV regeneration); missing `@Nullable` assertions added; owed-outside courtesy qualified; confinement classification I/O accepted as the D2(b) design. Remaining body notes (per-table budget reset and backslash-separator escape parity) are recorded in Residue; they were not inline threads and `review-gate` reported `review_body_findings_total: 0`.
- Pre-commit rewrites: `a3ceecf47` applied the formatting of `AsciidocLinkChecker` and four unrelated tests; after the rebase `a322056aa` applied eight `pm-workflow` rewrites from `main` (out-of-plan formatting).
- Transient/environment findings: full-package explicit timeout `maven-2026-12-18-225217.log` (18134 passed, killed at 2031 s); environment timeouts `maven-2026-12-19-000213.log` (standalone retest green); coverage first failed after rebase on stale JaCoCo exec data, `clean verify -Pcoverage` green; macOS `/var` symlink broke `main`'s new `EpicWorktreeTest.deletedWorktreeRecreated` locally, handled with a temporary local Surefire `argLine` (reverted, not in the tree; CI Linux green).

## 5. Reviewers

- **coderabbit (required, quota-limited, review_complete_after_handling=true)** — reviewed. Qualifying review on record covered `735478305` (`11:24:58Z` summary marker `kind=reviewed`, `coveredCommitId=735478305`), with every finding fixed or declined with a stated reason and every inline thread resolved. Review history: `03:27Z` review of `90f1993c4`; later reviews at `04:52Z`, `07:01Z`, `08:01Z`, `09:10Z`, `10:16Z`, `11:24:58Z`. Triggers were posted at `03:18`, `03:37`, `04:18`, `05:02`, `05:42`, `05:53`, `06:50`, `07:23`, `07:51`, `09:02`, `10:08`, `11:18`; quota refusals were waited out. After handling all findings, `review-gate --required-reviewer coderabbit` returned `merge_allowed: true` with 0 unresolved threads and 0 body findings on the rebased head.
- **sourcery (optional)** — refused: monthly free open-source reviewed-line allowance exhausted; no findings.
- Final `review-gate`: `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`, `merge_allowed=true` (`all_handled`).

## 6. Operator questions

None asked; the question tool was never invoked. Free-text operator message during the run: "There was some heavy rebasing on the repo. Eventually you need to repbase your local worktree" — treated as direction to rebase the local worktree onto the current base; no merge-gate selection was made.

## 7. Rule check

- `guard: none on this harness (unenforced)`; no guard log is authored on this harness, so no "all kept" claim is made.
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker.
- Executor skew: `match` at run start (`executor 0.1.2266`, lane `0.1.2266`); the landing-time resolve reports `executor_version=0.1.2304`.
- Mailbox reads: setup, before self-review and before enqueue — all `no_mailbox`, `count=0` (reported as not looked, not read as no mail).
- Standing rules applied: s5, R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24.
- Own-action exceptions to note honestly: shell `git`/diagnostic commands were used for status/log/diff/merge/rebase/push and `tail`/`javap`; one shell diagnostic pipeline used a pipe; `_JAVA_OPTIONS` was tried briefly and removed because its banner polluted child-process output; a temporary local POM `argLine` property was used for the macOS temp-dir workaround and reverted before commit/push; no operator question was asked. All routed builds ran `in_process_fallback` with `reason=disabled`.

## 8. Build server

- Setup preflight: `disabled` (project not registered; no daemon probe).
- Per-mechanism counts: `daemon_longpoll=0`; every routed build ran `in_process_fallback` with `reason=disabled` (the progress file records the build-by-build sequence and every fallback). All builds resolved in-process; no daemon job ran.
- Killed/retried jobs: the early full-reactor package at `f5220e797` was killed at the explicit 2031 s bound (`maven-2026-12-18-225217.log`, 18,134 passed); the environment-timeout run (`maven-2026-12-19-000213.log`) was retested standalone green.
- `runtime_stamp_reason`: none reported by resolve.

## 9. Residue

- Cleanup: the worktree was clean and removed with `git worktree remove` (never forced); local and remote branch refs were pruned successfully. `git-workflow switch-and-pull --project-dir . --base main` refused after the clean-up: the main checkout has diverged (`pre_sha 8c0b001e87d848cc30c78dc0f85c2412aa8995fd`, pull refused for divergent branches) after the repository-wide heavy rebase. It was not moved by hand; the operator needs to reconcile/repull the main checkout.
- Eight `pm-workflow` files from `main` were formatted by pre-commit and committed in `a322056aa` (outside the plan's declared surface).
- Local macOS verification on the rebased head used a temporary POM `argLine` property for `-Djava.io.tmpdir=/private/var/folders/...` to avoid macOS's `/var` -> `/private/var` symlink breaking `main`'s `EpicWorktreeTest.deletedWorktreeRecreated`; the property was reverted before push and is not in the merged tree.
- CodeRabbit review-body notes not fixed: per-table rather than per-document layout work budget, and escape-parity scanning with backslash-containing custom separators; recorded as review-body notes (`review_body_findings_total=0` by the gate).
- The PR body's failing-run commit SHAs belong to the pre-rebase branch history; the PR landed as rebased commits plus merge commit `391af3ae9ff52cffba04d88bfb1b14111d837453`. Sonar analysis was read at PR head `0631e56ed` (merge-queue commit `391af3ae9`); 0 open new issues, gate `ok`.
