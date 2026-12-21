# Landing Analysis: PLAN-AR-24 — The documentation verbs, fifth round (leftovers of PLAN-AR-21)

epic: pm-mcp-core-architecture
workstream: WS-02
pr: #1142 (merge `e924100b24e093afafcfb49284272a47324a1144`, on `origin/main`, merged 2026-12-21T13:05:29Z, its parent is `407e64e83` (#1137), after the land #1143 `f292c5eba`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-21 from the inbox message `rb-ar-24-documentation-verbs-fifth-leftovers-001.md` (a runbook-lane landing, stamped 2026-12-21T13:06:38Z, harness `antigravity`, `total_tokens`, model and effort `unknown`), after verifying each claim against git, the CI abstraction and the provider. A claim of the lane is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1142 is `merged` at `e924100b2` (`ci pr view`: `MERGED`, `mergedAt 2026-12-21T13:05:29Z`), the head of `main` at this analysis, and the subject ends `(#1142)`; 11 files, +499/-94: three production/doc files under `pm-core/src/main` and `doc/` (`BlockTracker.java`, `AsciidocLinkChecker.java`, the guide), the ADR, the specification file, `doc/plans/owed-outside.adoc`, three test files (one of them `PathConfinementTest.java`, outside the declared surface), and two fixtures (`section-ids.tsv`, the new `asciidoctor-2.0.26-observations.txt`). The lane reports `deliverables_done=2` of 3 and says so plainly: D3(a) is "not met as written". `runbook_lane review-gate --pr-number 1142` reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `merge_allowed true`, equal to the landing's numbers (re-read 2026-12-21).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 Table budget per document, linear escape check, statements | shipped-as-specified: (a)-(c) built, the budget is a tracker field (`TABLE_WORK_BUDGET`, `tableWork`), the escape run is counted incrementally; the sharing test cannot tell shared from per-table (M-2) | `BlockTracker.java:101-107,255,279,393,636-654`, `AsciidocFormatterTest.java:763-773,777` |
| D2 Statements match the runs and the code | shipped-modified: (a)-(f) built; the entity regex agrees with the 15 recorded rows; the attribute-entry change in the checker is built, but the test named for its second half cannot fail (M-1); `doc/Traceability.adoc`, in the declared surface, still carries the statements D2 corrects (M-3) | `AsciidocLinkChecker.java:94-97,687-691`, `section-ids.tsv:36-50`, `AsciidocLinkCheckerTest.java:918-931`, `doc/Traceability.adoc:6277-6287` |
| D3 Three tests that cannot fail, fail | partly built: (b) and (c) built with a recorded mutation run; (a) not met as written, the probe-count test sits in `PathConfinementTest` and was never shown to fail against the PLAN-AR-20 walk (M-4) | `AsciidocLinkCheckerTest.java:478`, `AsciidocFormatterTest.java:718`, `PathConfinementTest.java:616,659`, `AsciidocLinkCheckerTest.java:1031-1033` |

## Three-Layer Analysis

The landing was read on three layers — the spec, the deliverable trace and the merged code — by one read-only leaf (`execution-context-level-3`, resolved on the `orchestrator.analyze` surface), and the orchestrator re-read the points recorded below as `re-read` at their `file:line` at the merge commit (the working tree of `main` is that commit). The reading is **by reading, no build, no test run, no write**: what only a run could show is tagged `not shown by reading`, never left as clean.

- **Dispatch:** one read-only leaf per landing — reason: three deliverables with fourteen lettered conditions over eleven files, each a claim about a test that can or cannot fail, and a change to a hot scan loop. The spec and the lane's narrative reached the leaf in the prompt as data; it opened no `.plan/` path and fetched nothing. It wrote nothing.
- **Verdict:** layer 1 — 1 minor (the spec's D3(a) names a test form it cannot demonstrate); layer 2 — 1 major (D3(a) unmet), 3 minors, 4 infos; layer 3 — 0 blocker, 0 major, 1 minor, 4 info.
- **Re-read by the orchestrator at the merge commit:** `PathConfinementTest.java:616,659` and its history (the file existed at the base `407e64e83`; the diff adds 63 lines), `AsciidocLinkCheckerTest.java:918-931,1031-1033`, `AsciidocFormatterTest.java:763-790`, `BlockTracker.java:96-120,207-216,636-665` and the declarations at `:255,:279,:393`, `AsciidocLinkChecker.java:92-97,684-694`, the pre-merge `AsciidocLinkChecker.scanAnchorLine` (`407e64e83:…:687-713`) and `BlockTracker.isAttributeList` (`:430-440`), `doc/Traceability.adoc:6275-6290` and the empty diff of `doc/Traceability.adoc` and `doc/implementation-watch/` for the merge, and the lane's `progress.md` (the review lines). The remaining `checked` rows are the leaf's.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | D3(a) asks for a test that fails against the PLAN-AR-20 walk (`5d640e976`) and offers the confinement seam as one alternative form; at `5d640e976` the walk lived in `AsciidocLinkChecker` and `PathConfinement.Detailed` had three components and no `classification()`, so a seam test cannot compile there. The two halves of the Done-when cannot both be met by the form it offers; a checker-level probe count could have run against both | checked | confirms (the premise is inconsistent) | the spec's D3(a); `git show 5d640e976` per the lane's progress note; the lane's own statement in the landing (re-read) |
| L1-2 | D1(a)/(b): the budget was per `TableLayout` and per table | checked | confirms | `BlockTracker.java:96-107` (re-read), the merged tracker fields `:255,:279` |
| L1-3 | D2(f): `PathConfinement.Detailed` was widened from three to four components in #1090 and no consumer exists outside `pm-core` | checked | confirms | `PathConfinement.java:126-127` (leaf); the lane's grep |

**Layer 1 verdict:** findings — 1 minor (L1-1, a spec defect: the demonstration the spec asks for is not obtainable in the form it offers); the other premises hold.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a), D1(b) | `BlockTracker.java:101-107,255,279`; a new `BlockTracker` per pass (`AsciidocFormatter.java:153/174/194`, `AsciidocLinkChecker.java:214/673`) | `manySmallTablesShareDocumentWorkBudget` (2 s bound, a matched single-table control); `trackerWorkBudgetIsSharedAcrossTables` asserts only `tableWorkSpent() <= TABLE_WORK_BUDGET` after 50 tables, which a per-table reset also satisfies (M-2) | none | checked |
| D1(c) | `BlockTracker.java:641-654` | `hostileBackslashSeparatorIsLinear`, `backslashSeparatorEscapingTracksRunParity` (a missing reset or the old scan breaks them) | none | checked |
| D1(d) | ADR 006, the guide, the specification, `TableLayout` Javadoc (`BlockTracker.java:68-74`) | n/a, statements | the figures (100,000 per tracker pass, 300,000 in the formatter, 200,000 in the checker for a self-referencing document) are the lane's; not re-derived | checked (not re-derived) |
| D2(a) | `AsciidocLinkChecker.java:94-97` | `sectionIdAgreesWithRecordedAsciidoctorOutput` with 15 rows (`section-ids.tsv:36-50`); by the old pattern six rows fail | the first comment line of `section-ids.tsv` still names only the runs of 2026-12-17 and 2026-12-18 (info) | checked |
| D2(b), D2(c) | `asciidoctor-2.0.26-observations.txt` (new, undeclared), cited from the ADR | none: the file is plain text no test reads; the `_2` path (`uniqueSectionId`) matches the recorded output by reading | the file is outside the declared surface; explained by D2(b), (c), (e) | checked |
| D2(d) | `doc/specification/domain-extensions/01-four-axis-architecture.adoc` | n/a | none | checked |
| D2(e) | `AsciidocLinkChecker.java:687-691` (the checker returns the state unchanged on an attribute entry line, with the tracker's predicate) | `pendingExplicitIdSurvivesAttributeEntry` can fail; `attributeEntryValueDoesNotCreatePendingExplicitId` cannot: before the merge `:foo: [[custom]]` was not block metadata (`isAttributeList` needs a leading `[`), so the pending state was already false and `_heading` was still generated; the test passes before and after, and nothing asserts that `custom` is absent (M-1) | none | checked |
| D2(f) | `doc/plans/owed-outside.adoc`, ADR 006, the guide | n/a | none | checked |
| D3(a) | `PathConfinement.classify` and the probe seam | `longTargetClassificationUsesLogarithmicProbes` counts probes through `ProbeAccess` (bound 2·log2 N; the short control only asserted greater than 0); by reading it fails for a linear classify and the lane records a mutation run; **it was not shown to fail against the PLAN-AR-20 walk and no scratch-branch run id exists** (M-4); the old end-to-end test keeps the method name `longTargetPathIsClassifiedLinearly` (`AsciidocLinkCheckerTest.java:1033`) while its display name no longer claims linearity | `PathConfinementTest.java` is outside the declared surface; the file is **not new** (it existed at `407e64e83`, +63 lines, a nested `DeniedProbes`), the lane's word "added" means a test method | not met as written (the lane says so) |
| D3(b) | `AsciidocLinkCheckerTest.java:478` | the exact six-member nullable set with a reason for each; removing `@Nullable` from any one fails `assertEquals` | none | checked |
| D3(c) | `AsciidocFormatterTest.java:718` | parameterized cases `single-backoff`, `backoff-then-second`, `three-matches` and a control, each asserting the cell split; a `matched = 0` mutation breaks `aaab` | none | checked |

Unborne claims of the lane: the label "new file" in the narrative does not apply (the file existed); no other. The lane's failing runs (`maven-2026-12-21-101713.log`, `-102009.log`, `-102414.log`) and the mutation runs are not shown by reading; the orchestrator did not re-run them. **Process deviation, from the lane's `progress.md` (re-read):** CodeRabbit (required) last reviewed `1ca30d1d6` (2 inline threads, 2 additional comments, 1 architecture note); the commit `9fbf34b2f` then changed production code (the checker's attribute-entry return at `AsciidocLinkChecker.java:687-691`) and tests, and `origin/main` was merged at `7ec4a9424`; the required reviewer was not re-triggered on those heads ("0 included reviews remain in current hour") and the plan merged. The spec's First Instruction says to re-trigger after the last code commit and wait for the review of that head. The review gate reads clean because nothing was posted after the last push.

**Layer 2 verdict:** findings — 1 major (D3(a) unmet), 3 minors (M-1 to M-3 in the tables above, each a test that cannot fail or a false statement in a declared file), 4 infos; the rest traced.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `BlockTracker.java:101-107,115,211` (re-read: the sticky flag and the two degrade branches) | a document with more than about 50,000 table cells, or one hostile table | the budget is document-wide and `tableBudgetExhausted` never resets inside a pass, so every later table degrades (no layout, no blank lines for `a` cells in the formatter's third pass); `AsciidocFormatter` carries no signal of it (a grep for `budget`/`degraded`/`exhaust` finds nothing), so `check` can still report clean. The change documents "later tables degrade". This is the architecture note CodeRabbit raised, which the lane deferred. The downstream effect on the third pass is the leaf's reading, not re-read | minor |
| L3-2 | `BlockTracker.java:636-654` (re-read) | none | the incremental escape tracking is equivalent to the removed `isEscaped`: it runs over `[scanPosition, separatorIndex)`, resets on a non-backslash, so the parity is the run before the hit; linear overall; no defect | info |
| L3-3 | `BlockTracker.java:101-107` (re-read) | none | `spend()` checks before the increment, so at most 100,000 units; no off-by-one; `tableWorkSpent()` is package-private, documented, used only by a test | info |
| L3-4 | `AsciidocLinkChecker.java:687-691` (re-read) | an attribute-entry-shaped line inside a paragraph | it also preserves a pending id, which the recorded runs do not cover; not shown further by reading | info |
| L3-5 | `AsciidocLinkChecker.java:94-97` (re-read) | none | the entity regex agrees with the recorded rows; the Javadoc matches it; Ruby `/i` Unicode case-folding on `[a-z]` is not shown by reading | info |

**Layer 3 not shown by reading:** whether the build is green; the 20-60 character rule for every new assertion message beyond the leaf's count; the Ruby case-fold point of L3-5; the wall-clock bounds on slow machines (the two-second bounds are a kept minor of PLAN-AR-21).

**Layer 3 verdict:** findings — 0 blocker, 0 major, 1 minor (L3-1), 4 info. Reported to the operator in the same turn, not fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | Javadoc on every public type; `@NullMarked` | conforms | no new public type; `TABLE_WORK_BUDGET`, `tableWorkSpent` and `TableLayout` are documented (`BlockTracker.java:68-74,254-255,392-393`) |
| CLAUDE.md § Code Standards | every assertion message 20 to 60 characters | conforms (the leaf's count; the longest is 58) | `AsciidocFormatterTest.java:718-815`, `AsciidocLinkCheckerTest.java:478-520,901-935`, `PathConfinementTest.java:659-715`; not re-counted |
| CLAUDE.md § Code Standards | no AAA phase comments | conforms | rationale comments only |
| CLAUDE.md § Code Standards | no new hand-written test double; EasyMock only | conforms | `PathConfinementTest` uses `EasyMock.createMock(ProbeAccess)` |
| CLAUDE.md § Code Standards | test data from `cui-test-generator` | deviates (accepted) | literals such as 49,900 and 1,048,576 are not labelled as contracts; the literals of the new tests are a kept standing constraint |
| CLAUDE.md § Dependencies | no dependency or plugin added; `pom.xml` not edited | conforms | the diff lists no `pom.xml` |
| Spec, Standing Constraints | a test that runs Asciidoctor is not added | conforms | the runs are fixture data |
| Spec, Expected Surface | touched files match the declared surface | deviates | touched, undeclared: `PathConfinementTest.java`, `asciidoctor-2.0.26-observations.txt`; declared, untouched: `doc/Traceability.adoc`, `doc/implementation-watch/domain-extensions.adoc`, `asciidoctor-block-cases.tsv` (re-read: the diff of the first two is empty) |
| Spec, First Instruction | re-trigger the required reviewer after the last code commit and wait for its review of that head | deviates | the lane's `progress.md`; see the process deviation in layer 2 |

## Findings placed (standing rule R22 point 1)

Under R22 point 1 a major, a false claim and a test that cannot fail are deliverable-grade; a minor and an info stay in this record. In this landing that is: D3(a) (major, with its spec defect L1-1), M-1 and M-2 (tests that cannot fail) and M-3 (a false statement in a declared file). No staged plan holds `core.domain.documentation` (PLAN-AR-23 and PLAN-AR-26 work on other packages), so R22 point 3b would put them in one specialised leftover plan. The default plan profile says no follow-up becomes a spec without the operator's word, and **staging is left to the operator** (see Follow-Ups).

| Finding | Class | Carrier |
|---------|-------|---------|
| D3(a) not met: the probe-count test was never shown to fail against the PLAN-AR-20 walk; the method name `longTargetPathIsClassifiedLinearly` over-claims; the spec's D3(a) names a demonstration its own offered form cannot give (L1-1) | major | none yet (proposed leftover plan) |
| M-1 `attributeEntryValueDoesNotCreatePendingExplicitId` passes before and after the change; assert that `custom` is not an anchor | test that cannot fail | none yet |
| M-2 `trackerWorkBudgetIsSharedAcrossTables` cannot tell a shared budget from a per-table reset; only the 2 s timing test guards it | test that cannot fail | none yet |
| M-3 `doc/Traceability.adoc:6277-6287` (the PLAN-AR-21 entry) still says the section id "drops named entity references whose name is letters only … keeps a single-digit reference and a digit-bearing reference literal" and "the block title and metadata grammar is one definition in `BlockTracker`"; no PLAN-AR-24 entry; its Verified-by lists omit `PathConfinementTest` and the observations file | false claim | none yet |

## Minors kept here (no deliverable)

Which severities stay in this record is the epic's plan profile's decision (`default`: "Minors and infos stay in the landing record and are not separately chased").

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-1 the exhausted budget is document-wide, sticky and not visible in the result of `check` (CodeRabbit's note, deferred by the lane; `DocumentVerbOutcome` is a closed three-member sealed interface per ADR 006) | minor | `BlockTracker.java:101-107`, `AsciidocFormatter.java` |
| M-5 `section-ids.tsv` header comment names only the earlier two runs | info | `section-ids.tsv:1` |
| M-6 `asciidoctor-2.0.26-observations.txt` is plain text no test reads; neither the `_2` nor the blank-line split is pinned by a test | info | `asciidoctor-2.0.26-observations.txt` |
| M-7 the lane's word "added" for `PathConfinementTest.java`: the file existed (a method was added to it) | info | `PathConfinementTest.java:616` |
| M-8 an attribute-entry-shaped line in a paragraph preserves a pending id, not covered by a run | info | `AsciidocLinkChecker.java:687-691` |
| M-9 test literals not labelled as contracts (49,900; 1,048,576) | info | `AsciidocFormatterTest.java:732,778` |

## Metrics and Anomalies

- Tokens: `unknown` (the harness `antigravity` measured none; the operator's word of 2026-12-13 says the number is no defect). `model` and `effort` are `unknown` as well and are not covered by that word.
- Duration: the lane loaded its text at 10:14Z (2026-12-21), idled through a 60-minute quota cooldown (resumed 12:19Z), waited 90 minutes for CodeRabbit's quota, merged 13:05Z; the message is stamped 13:06Z.
- Anomalies: the required reviewer did not read the final heads (see layer 2). One local `verify -Ppre-commit` rewrote three unrelated `pm-workflow` files and hit three macOS-only `UnitPlacementTest` failures, as in earlier landings; the rewrites were reverted by hand, the final `pm-core` run at `7ec4a9424` was green with zero rewrites (9,942 tests, the lane's figure). One Maven call was cancelled for an unescaped `$Rules` in zsh and re-run.

## Routing and Merge Behavior

- Review: CodeRabbit (required, quota-limited) refused the first trigger (rate limit), reviewed `1ca30d1d6` after a 90-minute wait, and was not triggered on `9fbf34b2f` or `7ec4a9424`; Sourcery (optional) refused (monthly allowance exhausted until 2027-01-01). The review-gate re-read agrees (0 threads, 0 body findings, `merge_allowed true`).
- CI/merge: 20/20 checks green at the heads the lane names; merged through the merge queue (the lane's `merge_group` run `50805376102`). `origin/main` was merged into the branch at `7ec4a9424`; no conflict recorded. Surface collisions with sibling plans: none observed (the append-only documentation files at weight 2.0 with AR-27).
- Halt-answer provenance: none (no operator question was asked; the mailbox was `no_mailbox` in all three reads).
- Sonar: the landing reads `sonar_open_new_issues 0`, quality gate `OK`, 94.7% coverage at `7ec4a9424` (three issues at `b94d9fbba`, fixed in `1ca30d1d6`); this analysis did not re-read it (the `sonarqube` MCP server failed to connect this session), so the figure stands as the lane's own and is **not re-verified**.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-24 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-AR-24 --field pr --value 1142`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-AR-24 --field landing --value landings/PLAN-AR-24.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-ar-24-documentation-verbs-fifth-leftovers`
- [x] epic.md narrative reconciled against the queue rows (the shipped list, the running and staged annotations, the PLAN-AR-21 findings entry retired, a Decisions entry for this analysis, two Open Defects)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change

## Follow-Ups

Routing applied under the `default` plan profile (`standards/plan-profiles/default.md`, Handling leftovers) and standing rule R22: a layer-3 defect is reported at once and never fixed inline; minors and infos stay in this record; nothing becomes a spec without the operator's word.

- **Layer-3 minor L3-1** (the sticky exhaustion) reported to the operator in the same turn; staged only on the operator's word.
- **Deliverable-grade findings** (D3(a) with L1-1, M-1, M-2, M-3): R22 point 3b places them in ONE new specialised leftover plan of WS-02 for `core.domain.documentation` (no staged plan fits); not staged, pending the operator's word. The spec's own D3(a) needs its demonstration rewritten (a checker-level probe count that runs against both walks, or a stated reason it cannot).
- **Owed outside (R24):** the recompile of `plan-marshall-mcp` for the widened `PathConfinement.Detailed` (three to four components), carried by `doc/plans/owed-outside.adoc`, plus the unchanged rows of PLAN-AR-21.
- **Process:** the required reviewer did not read the heads after `1ca30d1d6`; recorded here and in `epic.md`, no further action.
