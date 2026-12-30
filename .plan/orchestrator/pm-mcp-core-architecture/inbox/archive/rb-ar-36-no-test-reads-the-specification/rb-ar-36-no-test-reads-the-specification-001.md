envelope_version=1
sender_type=plan
sender_id=rb-ar-36-no-test-reads-the-specification
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-30T09:48:19Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-36-no-test-reads-the-specification
epic=pm-mcp-core-architecture
pr=#1358
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2361
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
```

# Landing PLAN-AR-36: no test reads the specification, and a scan keeps it so

Pull request #1358, merge commit `256b12047a69426ec6288722a6f0f5129379a2e9` on `main` (2026-12-30), through the merge
queue behind #1353. Run by `/land-spec` on `claude-fable-5-2`, no effort named.

## Standing rules

Revision s6 (2026-12-22). Rules of the spec: R01, R02, R05, R06, R07, R08, R10, R11, R13, R18, R19, R20, R23, R24. No
rule had to bend. The session forbids attribution lines: no commit and no pull request body carries a trailer.

Executor skew: executor 0.1.2361, lane 0.1.2364 at the start and 0.1.2365 at the end (last number only, within 10).

## Deliverables

All five met as written, one commit per deliverable, in one pull request (#1358).

1. `pm-core`: eight classes hold their lists as literals; `KitSpecificationTest` deleted, its schema-pattern test
   moved to `ProjectKitTest`; renamed `IdentifierPatternParityTest`, `SettingsOutcomeCodesTest`,
   `RoleReservedKeywordsTest`; the 44 reserved keywords stand in each of the two tests.
2. Schema pins against the schema files alone: `SchemaPins.kindsOfTheTable`/`kindsOfTheSpecification` and the test
   "Should pin every kind the specification names" deleted in the three `ConfigFileKindPinTest`. A temporary
   `zz-temp.schema.json` failed `shouldPinEverySchemaKind` in each of the three modules ("missing from the pin").
   Remaining of `PM-WATCH-STORE-65` says what no test checks any more. No pin, digest or first-digest line changed.
3. `pm-workflow`: six classes hold their lists; `IdentityMarkSpecificationTest` deleted, every name pinned as a wire
   literal (table in the pull request body); renamed `ReservedKeywordsTest`, `TimeGroupTest`.
   `GrammarProductionsHaveAPlaceTest` (PLAN-SE-01) was not on `main` at any merge of `main`.
4. `RuleTableStageTest` (seven rules as literals), `OutboundCallsArchTest` (asks no specification), `CiOperationListTest`
   (reads its guide alone); both guides say who keeps the specification in step.
5. The scan `DocumentReads` with `DocumentReadsTest` in `pm-core:tests` and a `DocumentReadScanTest` in each of the
   eleven modules with tests; `.github/project.yml` counts `**/doc/adr/**` and `**/doc/developer/**` as code; ADR 016
   and ADR 015 amended (2026-12-30), ADR 012 names the scan and `pm-corpus` as its consumer; one sentence in
   `AGENTS.md`; guides, the Javadoc of `MetricsEventInterval` and the two watch documents reworded.

Proof (5 e), a copy of the checkout without the four document paths, all module tests:
base `85ce6f63a`: 32210 passed, 31 failed in 22 classes; head of the five commits `0de0ce8ac`: 32282 passed, 2 failed,
both in `AdrLinkTargetsTest`, the only failing class. The scan at the base with no exception: `pm-core` 32 lines,
`pm-workflow` 8, `pm-runtime` 3, `pm-provider-ci` 1, the other seven modules 0; no class outside the plan's list.

Literals: 17 taken from the specification, all equal to the code, so no difference had to be asked about. Each
mutation (one value changed in the code) failed its test in one run of 30 failing tests; the table is in the pull
request body.

Builds at the merged head `7a65aed3c`: `verify -Ppre-commit,coverage` green (32453 tests, nothing rewritten),
`verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green, all checks green.

## Hypotheses

- CodeView serves the scan: CONFIRMED (`CodeView.java:27-104`: comments and literal content blanked, quotes kept, text
  blocks blanked whole).
- `paths-code-extra` with `**` in the middle reaches both workflows: CONFIRMED by reading
  `cuioss-organization` v0.54.1 (`reusable-maven-build.yml:357`, `reusable-maven-integration-tests.yml:173`: the one
  key feeds one path filter) and by running the patterns against sample paths. The integration tests need no entry.
- No other test reads one of the four trees: CONFIRMED by the run at the base and by the scan at the base.
  Caveat found: `RuleTableStageTest` did not fail in the copy at the base, because it walked up until it found
  `doc/specification` and found the one of the checkout above `.plan/temp`; the scan found it by its literal.

## Findings

- `sonar_open_issues`: 0 (issues and hotspots, `count_status: confirmed`, analysis of the head `7a65aed3c`); quality
  gate OK. First read after the first analysis: 0 as well.
- Review: CodeRabbit, four reviews, seven threads (all minor, all on the scan, its wording or the CI list rule), all
  fixed and resolved; its review of the final head: no actionable comment. `review-gate`: `merge_allowed: true`,
  0 unresolved threads, 0 review-body findings (own count: 0, the bodies listed the inline findings only).
  Sourcery did not review: its monthly allowance of lines is used up (optional reviewer).
- A docs-only change to the specification landed on `main` during the run (#1355). It was read against every literal:
  it changes no list a test holds.
- Runs on `main` for the merge commit: Maven Build (52717736443), Integration Tests (52717736510) and Scorecard
  (52717736632) all ended with success.
- One run of the local gate at `a882c9a0d` failed in `RuleTableStageTest.lineBreaksAreJudgedInTime` alone, a test with
  a limit of two seconds on the clock (2.18 s with two other builds on the machine). The plan does not touch that
  test; it passed in every other run and in every run of the checks.

## Decisions taken without asking

- `CiOperationListTest`: every row needs its place in the specification, a section link (file, anchor, text) or a
  `file:line` citation. Before, a name the specification does not spell needed the citation; the test can no longer
  know which names those are. Weaker, and named in the pull request body.
- The two event names of the identity mark are pinned in a new `IdentityMarkEventTest` of `pm-core`, the module of
  the class that owns them, and not in the act tests of `pm-workflow`.
- Names of the renamed classes (above), and that `FailureEnvelopeFingerprintParityTest` keeps its name: it compares
  two classes, not the specification.
- Exceptions of the scan in `pm-core`: `AdrLinkTargetsTest`, `HarnessIntegrationTableTest`, `DocumentReadsTest`.
- The scan grew by what the reviews asked for: a literal is read as the path it names, the two segments match
  exactly, `resolveSibling` is no child, a climbing base that ends its path (`Path.of("..", "doc")`) is a hit.
- One sentence each reworded in ADR `pm-workflow/doc/adr/workflow-verify/041` and `workflow-setup/004`, which named
  a deleted or converted test.
- `CorpusValidationTest` carries a one-line rewrite of the quality gate, in a commit of its own.
- Merge order: held for #1354 at the request of its session; went into the queue behind #1353.
- Merges of `main` into the branch: #1355/#1356/#1357, #1351, #1354; each was followed by a full gate, the last one
  at the merged head.
- Every commit was reviewed by CodeRabbit before the merge; none went unseen.

## Questions asked

- `pm-corpus` has tests and lacked `pm-core:tests`: the operator approved the `test-jar` dependency for the scan
  (2026-12-30).

## Residue

- Sentences left as they are, which still say or imply that a test compares with the specification, for tests of
  other plans or as history: ADR `pm-workflow/doc/adr/workflow-model/005` line 73, `workflow-plan.adoc` around line
  592, `core-spi.adoc` around line 751. Nothing below `doc/specification/` names a class this plan touched.
- The limits of the scan, stated in its Javadoc and pinned as fixtures that are no hit: a text block, a path put
  together from parts that are no path on their own (a format string, a constant that holds `"doc"`), a path inside a
  longer text (`"file:doc/plans"`), a `"doc"` below a found root whose rest a later statement adds. An exception
  covers every literal of its class.
- What no test checks any more: that a list in the specification and its copy in a test stay equal. The pull request
  that changes such a section changes the literal; nothing fails when it does not. A check beside `trace.py` that
  runs for a change to the specification would close that; it is no part of this plan.
- A copy of the checkout below `.plan/temp` hides a reader that walks up the directories; a later proof of this
  kind is better made outside the checkout.
