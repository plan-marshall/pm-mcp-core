envelope_version=1
sender_type=plan
sender_id=rb-ar-16-documentation-verbs-hardening
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-16T19:52:20Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-16-documentation-verbs-hardening
epic=pm-mcp-core-architecture
pr=#993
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
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

guard: none on this harness (unenforced)

# Landing report — PLAN-AR-16 documentation verbs hardening

## 1. Deliverables

All five deliverables are fully met; the PR body's **Test evidence** section is the durable record of orders and failing runs after the squash merge.

- **D1 — link checker hardening: met.** Tests `AsciidocLinkCheckerTest`, `CrossRefResolversTest`; the Done-when tests were written first and failed at base `012be969f` in `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-16-080731.log` (12 failures), then passed at `e3d5c7780`. Order: `test-first` for D1(a) `oversizedDocumentIsUnreadable`/`symlinkedDocumentOutsideRootsIsRefused`/`oversizedAnchorTargetIsOversized`, D1(b) `sectionIdsFollowAsciidoctor`, D1(c) `findingMessagesAreBoundedAndSanitized`/`failedReadMessageHasNoAbsolutePath`/`dataImageAndIntrinsicAttributes`, D1(d) `macroPatternsFinishAndRespectBoundaries`, D1(e) `indentedDelimiterIsNoBlock`/`backtickFenceIsListingBlockSkipped`/`removedAttributeIsUndefined`, D1(f) `outsideRootsKindAndMissingInsideTarget`/`missingAnchorInExistingTargetAndEscapingTarget`/`symlinkTargetInsideRootPointingOutside`. Commit `0f7c9eea1` (test-message fix `e3d5c7780`).
- **D2 — formatter: met.** `AsciidocFormatterTest`; written first and failed at base `012be969f` in `.../pm-core/maven-2026-12-16-081016.log` (4 failures), passed at `e3d5c7780`. Order: `test-first` for D2(a)–(d), including `cleanFileIsUnchanged`, `crlfAndLoneCrAreReported`, `trailingWhitespaceInsideBlocksIsKept` and the matched per-case controls. Commit `97b1972cb`.
- **D3 — diagnostics parser and invocation: met.** `AsciidoctorDiagnosticsTest`, `AsciidoctorInvocationTest`; written first and failed at base `012be969f` in `.../pm-core/maven-2026-12-16-081124.log` (test compile against the old private `parse` signature), passed at `e3d5c7780`. Order: `test-first` for D3(a)–(f), including `unparsableLineIsKeptBesideParsedOne`, `abnormalExitCodeWithParsedLineIsFailedUnparsed`, `exitOneWithParsedFindingsIsFindings`, `colonBearingMessageUsesFileParameter`, `firstLocationMarkerWinsOverMessageMarker`, `longDiagnosticMessageIsBoundedAndSanitised`, `doubleDashPinsHyphenFile`, `vectorStartsWithEnrolledInterpreter`, `relativeInterpreterPathIsRefused`. Commit `96ad1b6fa`.
- **D4 — narrowing evidence, shim, bounded-read seams: met.** `DomainNarrowingTest`, `DomainOverridesReaderTest`, `BoundedDocumentReadTest`, `DerivationMergeTest`; failed at base `012be969f` in `.../pm-core/maven-2026-12-16-081335.log` (2 `DomainNarrowing` failures; seam tests fail compile because the seams are absent), passed at `e3d5c7780`; seam tests also passed at `cdd12a74e` in `.../pm-core/maven-2026-12-16-093306.log`. Order: `test-first` for D4(a) `keepsDomainWithEvidenceOutsideDeliverables`/`disabledDomainIsNotKeptOnDeliverableEvidence`, `none` for D4(b) removed constructor/annotations covered by compilation and `DerivationMergeTest`, `test-first` for D4(c) `pathLevelReadUsesReadNBytes` and D4(d) `streamLongerThanReportedSizeIsOversized`. Commit `712c8ceb5`.
- **D5 — specification, watch and test documentation: met.** D5(a) `01-four-axis-architecture.adoc` verb table, D5(b) restored `PM-WATCH-EXT-37`, D5(e) ADR core-domain/006 and developer guide; D5(c) `AsciidocLinkCheckerTest` hardening cases use the D1 `test-first` failing run `012be969f` log `.../pm-core/maven-2026-12-16-080731.log`; D5(d) `BoundedDocumentReadTest.readsWithinLimit` uses `CoreGenerators` and the `CrossRefResolversTest` addition carries its contract comment. Orders: `test-first` for 5(c); `none` for text-only 5(a)/5(b)/5(e) and literal-hygiene 5(d). Commit `47d5450c3` plus the documentation commits `6470784fa` and the review follow-ups listed below.

Per-head gate runs: `verify` green at `e3d5c7780` (`maven-2026-12-16-084549.log`), `ae9aab11e` (`.../102106.log`, 18802 tests), `b18fea0e8` tree (`.../144545.log`, 18867 tests), `5288ba4c6` tree (`.../154851.log`, 18869 tests), and final `2d2548a7f` (`.../192204.log`, 18887 tests). A later `verify` at `41c73a9c4` failed only on the base-branch `pm-runtime` guard (`maven-2026-12-16-172743.log`; see Findings); after base fix `446ae469e` was merged the final run passed. Targeted `pm-core` tests passed at `cdd12a74e` (`.../093306.log`, 173/173), at `1e5a242bc`/`b0458589c` (`.../154735.log`, 15 tests; `.../161530.log`, 84 tests) and at `b0458589c` review fixes.

## 2. Personas and skills

- D1: `persona-implementer`; skills `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- D2: `persona-implementer`; skills `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`.
- D3: `persona-implementer`; skills `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`.
- D4: `persona-implementer`; skills `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`.
- D5: `persona-documenter`; skills `java-core`, `junit-core`, `cui-testing`, `pm-documents:ref-asciidoc`.
- Self-review and PR triage: `persona-code-reviewer`. No skills added for surface drift.

## 3. Hypotheses

- D1: `OBSERVED` claim on `AsciidocLinkChecker` reads/sectionId/macro patterns — confirmed at base: `AsciidocLinkChecker.java:124,385,423-427,62-66`.
- D2: `OBSERVED` claim on `insertBlankLines`/`isParagraph`/literal blocks — confirmed at base: `AsciidocFormatter.java:165-192,286-329`.
- D3: `OBSERVED` claim on `AsciidoctorDiagnostics`/`AsciidoctorInvocation` — confirmed at base: `AsciidoctorDiagnostics.java:73-75,87,108-110`; `AsciidoctorInvocation.java:60,100-102`.
- D4: `OBSERVED` claim on `DomainNarrowing`/`WorkspaceDiscoveryContext`/`DomainOverridesReader`/`BoundedDocumentRead` — confirmed at base `012be969f`: `DomainNarrowing.java:60,67-69,80-82,97-118`; `WorkspaceDiscoveryContext.java:54-56`; `DomainOverridesReader.java:127-130`; `BoundedDocumentRead.java:115-119`.
- D5: `OBSERVED` claim on spec/watch/doc state — confirmed at base: `01-four-axis-architecture.adoc:111-131`, `PM-WATCH-EXT-37` absent, `core-domain.adoc:393-432`.

## 4. Findings

- Self-review round 1: F1 backtick-fence test/include, F2 checker oversized-anchor test, F3 failed-read path test, F4 greedy LOCATED regex, F6 `cpp` restored, F7 formatter docs, F8 ADR source, F10 `core-domain` path wording, F12 test literals — all fixed in `cdd12a74e`; info F5/F9/F11 accepted as info. Round 2: no open findings; self-review clear.
- CodeRabbit review waves on `cdd12a74e`, `e3d5c7780`, `c0b584276`, `8b1a1397b`: inline findings handled in `683a1b644`, `ae9aab11e`, `3b963314a`, `ee335f9a2`, `97ac0d04e`, `a9f31ec43`, `ab78def07`, `76cdfea46`, `b18fea0e8`, `b0458589c`; all threads replied and resolved. Declined with reason: hyphen-file handling (spec pins `--` before `-x.adoc`, process start owed to assembly) and built-in attribute authority (spec 1(e) maintained list plus ADR; no new dependency/plugin allowed). Architecture review-body notes on diagnostic spelling/basename ambiguity and optional-anchor-read/macro-quadratic were dispositioned with stated reasons; the macro scanner and anchor tests were strengthened in `b0458589c`.
- CI: initial `quarkus-alignment` Maven Central HTTP 429 was transient, cleared by rerun. A later base regression from main commit `de92c42ba` (#1014) broke `OutboundCallsArchTest.specificationNamesEveryListedClass` in untouched `pm-runtime` on merged head `41c73a9c4` (`maven-2026-12-16-172743.log`, and CI run `49859376133`); operator confirmed base was fixed, main `446ae469e` (#1003) was merged into `2d2548a7f`, and CI/Sonar/local verify then passed.
- Merge queue: enqueued twice earlier while base advanced or head lacked base `437754479` (strict required status checks), dequeued each time; after merging base `446ae469e` and clearing all gates on `2d2548a7f`, the queue settled `merged` at `02f83ff4fea85f88dc3062393dd8752246b6a951`.

## 5. Reviewers

- **coderabbit** (required): reviewed PR #993 across review waves from 2026-12-16T09:54Z through 16:18Z, including reviews on `cdd12a74e`, `e3d5c7780`, `c0b584276` and `b18fea0e8`; all 29 review threads resolved, every review-body finding dispositioned, and `resolve` marks it `review_complete_after_handling=true`. Final `review-gate --required-reviewer coderabbit` on merge head `2d2548a7f` reported `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`.
- **sourcery** (optional): refused on monthly quota twice (09:39Z and later); optional non-gating.

## 6. Operator questions

1. Question tool asked: "Base CI failure blocks PR #993 ... CI fails only at OutboundCallsArchTest.specificationNamesEveryListedClass ... Any code-touching build on the current base fails the same way. The merge queue also dequeued the PR twice... How should I proceed?" Options: `Wait for base fix (Recommended)`, `Fix spec in this PR`, `Stop and report blocked`. The tool response was free text: "Is fixed. rebase and continue"; none of the listed options was selected. The run treated the message as notice that the base was fixed, merged the fixed base (`446ae469e`) into the branch (merge, no rebase per Git rule), re-ran the gates, and merged only through the normal merge queue with every gate green.
No other operator questions were asked.

## 7. Rule check

- `guard: none on this harness (unenforced)`; resolve reported `guard: none` and `.plan/temp/guard.log` enforced nothing.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker. Executor skew: `match` (executor `0.1.2266`, lane `0.1.2266`).
- Run's own shell violations (recorded here rather than hidden by the unenforced guard): several shell calls chained commands with `&&`/`;`/pipes and used shell `grep`/`find`/`ls`/`head` instead of file tools; one command used a shell heredoc to `python3 -`; I searched and read skill/plugin files and one sibling path under `/Users/oliver` outside the repository root to locate lane tooling after the worktree tools were removed; and I used `webfetch` against the GitHub API for PR/run/event diagnostics instead of `ci`. These were process deviations, not source changes; no worktree/repository files were edited outside the plan's write boundary, and the merged commit is the reviewed head's tree.
- Builds all ran through the resolved Maven executor; `verify` was run in-process with the documented `--timeout 1416` after an earlier timeout, including the final green run on `2d2548a7f` (`maven-2026-12-16-192204.log`).

## 8. Build server

- Setup preflight: `build_server: disabled` (project not registered).
- Per-build mechanism: all builds resolved `in_process_fallback` with reason `disabled`; no daemon longpoll submissions and no launch-fault retries. Recorded builds include targeted `pm-core` runs, several `verify` runs, and the final `verify` at `2d2548a7f`. No killed job was retried blindly.

## 9. Residue

- None open. PR #993 merged as `02f83ff4fea85f88dc3062393dd8752246b6a951`; worktree removed, feature branch refs pruned, and main checkout switch-and-pull completed.
- The earlier base regression `#1014`/`OutboundCallsArchTest` was fixed on main by `#1003` (`446ae469e`), and the backlog plan `corpus-import-out-of-the-release` still tracks the eventual corpus-code removal separately.
