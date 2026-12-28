envelope_version=1
sender_type=plan
sender_id=rb-ar-34-domain-file-rules-and-tests-that-pin-their-rule
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-28T06:21:47Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-34-domain-file-rules-and-tests-that-pin-their-rule
epic=pm-mcp-core-architecture
pr=#1313
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=14
review_body_findings_handled=14
sonar_open_new_issues=0
```

# Landing PLAN-AR-34: domain file rules, and tests that pin their rule

Pull request #1313, merged through the merge queue on 2026-12-28 as `0a4367dafa56d4eb6392cfe92f896bca949b100e`.
Worktree removed, branch pruned locally and on the remote, the main checkout is on `main` at the merge commit.
The three workflow runs of the merge commit on `main` (Maven Build, Integration Tests, Scorecard) ended green.

## Standing rules

Revision s6. Rules of the spec: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R16, R19, R20, R23, R24.
Executor and lane version 0.1.2351, no skew. No attribution line in a commit or in the body (the session forbids them).

## Deliverables

One pull request, #1313, one commit per concern.

- D1, built (`e8aaa8eb3`, with the review fixes below). A domain `file_exists` rule is answered from the module's
  directory: the new `ModuleFiles` holds the lookup of the crawl, and `ArchitectureQueries.overview` and `module`
  evaluate the catalogue against the stored facts with the looked-up files. `DomainCatalog.askedFiles()` and
  `DeclarativeDomainAxisA.askedFiles()` name what is asked. Not changed: the stored `files`, the descriptor hash,
  `DriftReport`, `TechnologyDetector`, the rule grammar, every schema and format version. Documents: amendment of ADR
  `pm-core/doc/adr/core-discovery/014`, the developer guides `core-discovery.adoc` and `core-domain.adoc`, the
  four-axis specification, `doc/Traceability.adoc`, one row in `doc/plans/owed-outside.adoc` (the renderer of the
  assembly). Fifteen tests failed at the base before the wiring.
- D2, built (`eb31cd9e3`, test code only). Pin tests (a) to (j); each point failed under its mutation.
- D3, built (`8319d6bc1`, test code only). Pin tests (a) to (h); each point failed under its mutation, with the two
  notes under Findings.
- D4, built (`8afa66bba`, test code only). Generator test data in the eight older classes, with the same test and
  assertion counts per class.

## Hypotheses

- D1: confirmed by reading at the base `f2da11c7e`. `evaluateApplicability` reaches `facts.fileExists`, which is
  `files.contains` (`WhenPredicate.java:121`, `DiscoveredModuleFacts.java:171`); `ArchitectureQueries` is the only
  caller of `DomainCatalog.applies` and `resolveProfile`; the crawl's lookup was private in `ModuleDiscovery`.
- D2 (j): confirmed by a run. The write path neither throws nor loses facts over a malformed stored job entry; the
  entry is carried as it stands (see Findings).
- D3 (h), second half: false as a premise. The column of the recorded cases was asserted at the base already; nothing
  was changed for it.

## Findings

- sonar_open_issues: 0 at the final head `db018f58d`, quality gate OK, coverage of new code 95.4 %. Four findings were
  listed on the way and fixed: `java:S3457` three times in `BuildSystemEdgeResolversTest`, and `java:S8491` once, which
  my own review fix had caused.
- D2 (j): a stored job entry that is malformed (`job_id: 7`) is written again unvalidated. The test
  `carriesAMalformedStoredEntry` pins that; whether the store should refuse or repair it is a question for the
  operator. No production code was changed for it, as the spec rules.
- D3 (c): removing `|| path.equals(homeForm)` from `DecoyPlacement.outsideHome` changes nothing a caller can see. The
  test pins the outcome, not that guard.
- D1 (a): the promotion of a profile is not visible through `module`, whose `skillUris` is the union of defaults and
  optionals; it is shown on the catalogue with the lookup's facts in the same test. D1 (b): "no lookup when no file is
  asked" is an early return and not observable from outside.
- The Gradle coordinate with a hyphen is now only in the recorded fixture.
- Tests with a time bound failed under the machine's load in files this change does not touch
  (`BuildLogBoundsTest`, `ArchitectureQueriesImpactDriftTest.answersLargeListingWithinTimeBound`, three of
  `AsciidocFormatterTest`); they pass in the checks.
- macOS: besides the four known tests, `CreateScopeMovedDocumentsTest.completes` and `stoppedAndReconciled`
  (`pm-workflow`, untouched; the temporary directory behind the link `/var`) fail locally and pass on Linux. The
  operator decides on their repair.
- Review: CodeRabbit, five rounds, six threads and fourteen findings in review bodies, all handled; `review-gate`
  counts the same fourteen. Two were major, both fixed: the crawl's lookup resolved the approved root a second time
  (`83b2ec8bf`, `ModuleFiles.ofApprovedRoot`), and the lookup of the queries resolved the root it is handed
  (`ca264f01e`, `ModuleFiles.of` no longer resolves). Sourcery, optional, refused the size (2,788 changed lines).

## Decisions taken without asking

- The ignored paths of `FileInventorySource`, the request paths and the module paths have one base, the project root
  (`Inputs` holds no workspace roots, so nothing is rebased in the queries).
- The shared lookup refuses a name with a step to a parent directory, for the crawl too (ADR 014, amendment).
- `ModuleFiles.of` takes the canonical root the caller's confinement approved and never resolves it: through a root
  that is a link no file meets a rule. This is a contract for the assembly; the owed-outside row names it. I had first
  answered this finding as deferred and corrected that on the pull request when the gate showed it as major.
- Any file rule together with an incomplete listing answers indeterminate.
- `main` was merged seven times during the run. The later merges (#1304/#1306, #1303, #1316, #1317, #1318) were pushed
  without a full local build, because a full build took 60 to 80 minutes on the loaded machine; the checks of the pull
  request are their evidence. The full `verify -Ppre-commit --fail-at-end` ran once more at `d859dc503`, after the last
  review commit: every module ran, only the macOS tests above failed.
- Commits no reviewer saw: the merge `d859dc503` (#1318, `pm-runtime` and documents) and `db018f58d`, three lines of
  indentation the quality gate rewrote. The last reviewed head is `77c05532c`.
- The second check of the queue's answer: `wait-for-queue-settle` read `settle: merged` while its detail lines still
  showed the pull request as open; `ci pr view` confirmed the merge.

## Questions asked

None.

## Residue

- Follow-up for the shared lookup, each point the crawl's behaviour from before this change, accepted by the reviewer
  as deferred, each needing the crawl's tests:
  - `ModuleDiscovery.normalizeIgnored` rewrites a backslash to a slash and refuses a blank listing entry, so on POSIX
    an ignored name with a literal backslash, and through `ModuleFiles.of` a directory whose whole name is whitespace,
    are not left out.
  - Between the canonical check of a file and `Files::isRegularFile` a writer inside the project tree can put a link in
    its place, and a real directory put at the root's path is the project; a probe that stays confined needs a
    traversal by directory handle, for the crawl and the readers of `ConfinedFiles` as well.
  - `ThirdPartyTrees` follows a `pyvenv.cfg` marker that is a link out of the project, which can leave valid evidence
    out.
- Holes of the D2/D3 guards the self-review named and that are not planted: `Files.mismatch`, a `FileSystemProvider`,
  `ZipFile`, an overload of an owning method name, a schema literal put together by concatenation.
- The renderer of the assembly that answers `technique_preconditions` with the same lookup is owed to
  `plan-marshall-mcp` (row in `doc/plans/owed-outside.adoc`); it has to hand over a canonical root.
- What this runbook cost or missed: see the lessons told to the user (machine load against a moving `main`, one
  CodeRabbit hour per push, the severity of a body finding read only from the gate, a comment link posted unchecked).
