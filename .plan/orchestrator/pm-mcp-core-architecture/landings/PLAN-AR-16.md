# Landing Analysis: PLAN-AR-16 — The documentation verbs, hardened

epic: pm-mcp-core-architecture
workstream: WS-02
pr: #993 (merge `02f83ff4fea85f88dc3062393dd8752246b6a951`, on `main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-16 from the inbox message `rb-ar-16-documentation-verbs-hardening-001.md` (a runbook-lane landing, no plan directory), after verifying the claims against git, the read-side CI abstraction and the merged code. The facts block is complete except `total_tokens` and `plugin_version`, both `unknown`; the operator's word of 2026-12-13 ("ignore all the token numbers") applies and they are not recorded as a defect.

## Deliverable Fidelity vs Spec

PR #993 is `merged` at `02f83ff4f`, which is an ancestor of `origin/main`; its diff is 28 files, +1951/-345, all in `pm-core` (`core.domain`, `core.domain.documentation`), their tests, the specification, the watch, the traceability, ADR core-domain/006 and `core-domain.adoc`. No file of `pm-runtime` or any `pom.xml` is in it.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Link checker hardening (bounded and confined reads, section id, sanitised messages, intrinsic attributes, linear macro scanner, shared `BlockTracker`, `asciidoc.target-outside-roots`) | shipped-modified | `AsciidocLinkChecker.java:124-185` (bounded read), `:480` (`DiagnosticText`), `:352-363` (linear macro scanner), `:488-501` (outside-roots verdict); the section id and two patterns deviate, see Layer 3 (L3-1, L3-2, L3-3) |
| 2. Formatter (titles, compound closers, line endings, literal blocks) | shipped-modified | `AsciidocFormatter.java:75-111,156-175`, `BlockTracker.literalOrListing`; the blank-line rule keeps a grammar of its own, see L3-4, L3-5 |
| 3. Diagnostics parser and invocation | shipped-as-specified | `AsciidoctorInvocation.java:63-69` (`--`, relative interpreter refused), `AsciidoctorDiagnostics.java:82-102` (exit codes, `asciidoc.unparsed`); `ready()` removed |
| 4. Narrowing evidence, shim, bounded-read seams | shipped-as-specified | `DomainNarrowing.java:96-109`, `DomainDetector.java:158-169`, `WorkspaceDiscoveryContext.java:58-72`; the two-argument constructor is gone; seam tests use EasyMock strict doubles that fail on `readAllBytes` |
| 5. Specification, watch, documentation | shipped-as-specified | `01-four-axis-architecture.adoc` verb table, `PM-WATCH-EXT-37` restored, ADR core-domain/006 extended, `BoundedDocumentReadTest` on `CoreGenerators` |

Surface delta (`landing-check`, declared 27 paths, realized 28): two added, one declared and untouched, all explained. `clean.adoc` is a modified existing fixture (R19 allows it); ADR `core-architecture/003-the-resolvers-are-pure-over-discovery-output.adoc` is the file the lane rightly edited, because the spec named a file `003-axes-a-and-b-are-declarative-over-the-validated-descriptor.adoc` that does not exist (L2-1).

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, level resolved from `orchestrator.analyze`), by reading only: no build, no test run, no write. The orchestrator re-read the points recorded below as `checked` at the merge commit: `AsciidocLinkChecker.java:82,84,567,639` (the two patterns), `:488-501` (the confinement verdict), `:638-646` (`sectionId`), `:124` (the `Optional` record component), `AsciidocFormatter.java:243-287` (the blank-line grammar) and `DomainNarrowing.java:92-112`; the rest of the leaf's `checked` points (the traces of deliverables 3 to 5, the conformance rows) are recorded on the leaf's word and re-read only where this record says so.

- **Dispatch:** one read-only leaf per landing — reason: reading 1951 changed lines of merged code against a five-part spec is the depth the dispatch rule exists for, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 findings (3 minors); layer 2 findings (1 minor, the lane report overstates three points); layer 3 findings (no blocker, no confinement escape; one defect the orchestrator rates major, the rest minor).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | D1(b) says every character outside letters, digits, `_` and `-` is removed and then space, `.` and `-` are translated; space and `.` would already be gone, contradicting its own example `Pre-1.0 Notes` → `_pre_1_0_notes`. The code and ADR 006 keep space and `.` before translating: the spec text is wrong | checked | refutes | spec D1(b); `AsciidocLinkChecker.java:638-646` |
| L2-1 | The Expected Surface names a nonexistent ADR file; the ADR directory holds `003-the-resolvers-are-pure-over-discovery-output.adoc` | checked | refutes | `pm-core/doc/adr/core-architecture/` at `02f83ff4f` |
| L1-2 | D1(f) restricts the new WARNING to `link:`, `image::` and `include::`, while its premise (228 sibling-documentation links) covers `xref:` and `<<file#id>>`, which stay ERROR `asciidoc.xref` | checked | refutes | `AsciidocLinkChecker.java:264-268` |
| L1-3 | D1 bundles six independent concerns in one deliverable; the spec says "operator decisions owed: none" while 1(f) was settled by the orchestrator at 75 | checked | refutes | spec D1 |
| L1-4 | The base-state premises of all five deliverables hold (the removed lines show `Files.readString` at two sites, `NON_SECTION_ID` stripping `.`, the verbatim `BlockTracker` copy, the old regexes and the `cpp-version` entry) | checked | confirms | diff of `02f83ff4f` |

(L2-1 above is the layer-1 face of the layer-2 row below; counted once.) The spec of PLAN-AR-16 is archived with this landing, so no verdict is persisted on its claims: the field has no consumer after the archive, and the layer-1 points are recorded here and in the specification of PLAN-AR-17 where they still matter.

**Layer 1 verdict:** findings — 4

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `AsciidocLinkChecker.java:150-185,78-102,480,105` | `oversizedDocumentIsUnreadable`, `symlinkedDocumentOutsideRootsIsRefused`, `oversizedAnchorTargetIsOversized`, `sectionIdsFollowAsciidoctor`, `macroPatternsFinishAndRespectBoundaries` | "D1(d) macro patterns bounded" is met for the macro scanner and not for the two anchor patterns | checked |
| 2 | `AsciidocFormatter.java:75-111,125-138,156-175` | `cleanFileIsUnchanged`, `crlfAndLoneCrAreReported`, `trailingWhitespaceInsideBlocksIsKept` | "a clean file is unchanged" holds for the cases of `clean.adoc` only (L3-4, L3-5) | checked |
| 3 | `AsciidoctorInvocation.java:63-69`, `AsciidoctorDiagnostics.java:82-102,118-119` | `doubleDashPinsHyphenFile`, `relativeInterpreterPathIsRefused`, `abnormalExitCodeWithParsedLineIsFailedUnparsed` | the "fails at base" evidence is a compile failure against the old private `parse` signature, not a per-claim failure | checked |
| 4 | `DomainNarrowing.java:96-109`, `DomainDetector.java:158-169`, `WorkspaceDiscoveryContext.java:58-72` | `keepsDomainWithEvidenceOutsideDeliverables`, `pathLevelReadUsesReadNBytes`, `streamLongerThanReportedSizeIsOversized` | the seam tests also fail at base by compile error | checked |
| 5 | spec, watch, ADR 006, `core-domain.adoc` | — (text) | none | checked |

The lane's claims on the review threads, the Sonar count and the build-log ids cannot be checked by reading (not shown by reading); the review gate was re-read through the provider (see Routing). The landing report's "all five deliverables fully met" overstates three points: the anchor patterns of D1(d), the clean-file claim of D2(a), and the per-claim base failures of D3 and D4.

**Layer 2 verdict:** findings — 1 (the overstated report); the file the spec misnames is explained.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `AsciidocLinkChecker.java:82,84,567,639` | a 1 MiB line of repeated `anchor:` (`EXPLICIT_ANCHOR_MACRO`), or a heading `== ` followed by a run of `<` (`HTML_TAG`) | quadratic backtracking on every non-block line of the checked document and of every anchor target: minutes of CPU per verb call on a repository that ingests untrusted corpora; the new macro scanner is linear and the lane's long-line tests exercise only that scanner. Orchestrator rating: major (the bound is the plan's own D1(d) claim) | major |
| L3-2 | `AsciidocLinkChecker.java:638-646` | `== _private fields`, `a__b`, `Foo_ Bar`, a title ending in a separator | the prefix `_` is added only when absent where ADR 006 says "prefixed with `_`", every run of `_` is squeezed, every trailing `_` removed where the ADR says a trailing separator: a correct `xref:#__private_fields` is reported missing and a wrong id is accepted. The ADR states an algorithm the code does not implement | minor (a false claim of the ADR) |
| L3-3 | `AsciidocLinkChecker.java:488-501` | `link:README.md/x[]`, a 10 000-character name, a symlink loop | every `CANONICALIZATION_FAILED` is reported as outside the roots (WARNING `asciidoc.target-outside-roots`), so a broken in-root target loses its ERROR; the test at `AsciidocLinkCheckerTest.java:432-452` does not assert the rule | minor |
| L3-4 | `AsciidocFormatter.java:254-259,265-287` | a paragraph line followed by an indented `    ----` | `startsBlock` strips the line before `isBlockDelimiter`, so a blank line is inserted that turns a continuation into a literal paragraph, against `BlockTracker` and ADR 006 (an indented run flips nothing) | minor |
| L3-5 | `AsciidocFormatter.java:243-252,254-259` | a table cell line before `|===`, a `Term::` line before a list, `image::x.png[]` / `include::p.adoc[]` / `ifdef::x[]` before a block or a list | a clean file gains a blank line and `check` reports `format.blank-line`, against D2(a); `clean.adoc` covers none of them | minor |
| L3-6 | `DomainNarrowing.java:96-109` | a domain on the floor kept on narrative or glob evidence | the third branch returns only the `matched()` rows and drops the `ALWAYS_ON` row (count 0) that the previous code kept; a recorded row with count above 0 would be duplicated at `:67-68` (today unreachable) | minor |
| L3-7 | `AsciidocLinkChecker.java:124,135` | — | `record Resolution(Optional<Path> path, boolean outsideRoots)` has an `Optional` record component and `AnchorLookup.failure` uses an empty string as absent, against CLAUDE.md | minor (conformance) |
| L3-8 | `AsciidocLinkCheckerTest.java:338-364` | a fetch added through another class | the external-URL test scans the source text of one class for fixed names and cannot fail for a fetch elsewhere; `externalUrlIsNeverOpened` asserts `size() == 6` over a shared fixture | minor (test that cannot fail) |

**Layer 3 not shown by reading:** the built-in attribute list is complete against Asciidoctor (L3-9: header author and revision attributes such as `{revnumber}` and `{firstname}` would be WARNING `asciidoc.attribute`; only the Asciidoctor reference settles it); idempotence of `format` follows from the code and only a run proves it; the Asciidoctor side of L3-2 and L3-3 (what `Section#generate_id` keeps, what the JDK maps ENOTDIR and ELOOP to) is the leaf's memory of sources not in the tree, so those two rest on the code reading against ADR 006 and the spec, not on Asciidoctor itself.

**Layer 3 verdict:** findings — 8 (no blocker; L3-1 rated major by the orchestrator, L3-2 a false ADR statement, L3-8 a test that cannot fail)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | Absence is `Optional<T>` as a return type only | deviates | `AsciidocLinkChecker.java:124,135` (L3-7) |
| CLAUDE.md § Code Standards | no generic `Exception` catch; logging through `LogRecord`; `@NullMarked`; Javadoc on public types; pre-1.0 no shims | conforms | `AsciidocLinkChecker.java:498`, `AsciidoctorDiagnostics.java:162`, `BoundedDocumentRead.java:169`; no logging added; the two-argument constructor removed |
| CLAUDE.md § Code Standards | no new hand-written double; no dependency; test data from `cui-test-generator` | conforms | EasyMock `createMock(InputStream.class)`; no `pom.xml` in the diff; `BoundedDocumentReadTest` on `CoreGenerators` |
| CLAUDE.md § Code Standards | every assertion carries a message of 20 to 60 characters | not_shown_by_reading | spot-checked 26 to 60; the build's scanner (ADR 012) was part of the green `verify` |
| junit-core | a hardcoded set or cardinality assertion mirroring a set defined elsewhere | deviates | `externalUrlIsNeverOpened` (`size() == 6`), `sourceHasNoNetworkClass` (L3-8) |
| ADR core-domain/006 + spec | patterns bounded; an indented run flips nothing | deviates | L3-1, L3-4 |

## Minors kept here (no deliverable)

The profile (`default`) keeps minors and infos in the landing record; R22 point 3 (revision s3) places a major, a false claim and a test that cannot fail in a staged plan. L3-1 to L3-8 and L1-2 are placed in PLAN-AR-17 (see Follow-Ups). What nothing plans:

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 the anchor derivation ignores `idprefix`, `idseparator` and `sectids` and derives the id from the raw title (an attribute reference in a heading); the set uses `\p{L}\p{N}` for Ruby's `\p{Word}` (taken in PLAN-AR-17 deliverable 2(b) as far as the attributes go; the Unicode class stays here) | minor | `AsciidocLinkChecker.java:545-561,638-646` |
| M-2 the macro target is not bounded by whitespace and `include::` is matched anywhere in a line (the base regexes had the same limit, not a regression) | minor | `AsciidocLinkChecker.java:374-406` |
| M-3 `DocumentFinding.file` is not sanitised (D1(c) asks only for the message) | info | `AsciidocLinkChecker.java:153,483-486` |
| M-4 only the `WARNING|ERROR` prefixes are recognised, so a `FAILED:` line is dropped beside a parsed warning; an exit 1 whose only recognised line has no `: ` is now `Findings`, no longer `failed_unparsed` (follows spec D3(a)) | info | `AsciidoctorDiagnostics.java:97-130` |
| M-5 the documented TOCTOU of the bounded read (open by canonical path, link-following) and the lexical `normalize()` at `:175` | info | `BoundedDocumentRead.java:145-175` |
| M-6 a second `CompoundBlocks` tracker with a duplicate `runLength`, and `StreamOpener` declared twice (partly folded by PLAN-AR-17 deliverable 4(a)) | info | `AsciidocFormatter.java:367-422`, `BoundedDocumentRead.java:98-107`, `DomainOverridesReader.java:128-137` |
| M-7 the relative script path branch and the `InvalidPathException` branch of the invocation have no test (taken in PLAN-AR-17 deliverable 5(c)) | info | `AsciidoctorInvocation.java:77-79,86-87` |
| M-8 the pinned strip of trailing whitespace inside `////` and `++++` blocks may alter passthrough content (taken in PLAN-AR-17 deliverable 4(e) as a re-read) | info | `AsciidocFormatterTest.java` |

## Metrics and Anomalies

- Tokens: `unknown` (not recorded; the operator's word of 2026-12-13).
- Duration: not stated by the lane; the run spans 2026-12-16 09:39Z to 19:52Z by its review waves and message time.
- Anomalies: the merge queue dequeued the PR twice (strict required status checks, the head lacked base `437754479`); a base regression of main (#1014, `OutboundCallsArchTest.specificationNamesEveryListedClass`, fixed on main by #1003) failed the gate once; the lane's own report lists shell-rule violations the unenforced guard did not stop (chained commands, shell `grep`/`find`, a `webfetch` of the GitHub API); the run asked the operator one question and read the free-text answer "Is fixed. rebase and continue" as notice that the base was fixed.

## Routing and Merge Behavior

- Review: CodeRabbit (required), five waves from 2026-12-16 09:54Z; Sourcery refused on quota. The landing says 0 unresolved threads and 0 review-body findings; the re-read through `runbook_lane review-gate --pr-number 993 --required-reviewer coderabbit` returns `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `merge_allowed: true`, `reason: all_handled`: no difference. `review_body_findings_handled` (0) is not re-verified (the lane's progress file is not on this machine).
- CI/merge: merged through the merge queue at `02f83ff4f` after merging base `446ae469e` into the branch; no rebase conflict recorded. Surface collisions with sibling plans: none observed.
- Sonar: the landing says `sonar_open_new_issues=0` with no open rule; this analysis did not re-read Sonar (not re-verified).

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-16 --status shipped`
- [x] row `pr` stamped — `993`
- [x] row `landing` stamped — `landings/PLAN-AR-16.md`
- [x] row `plan_marshall_plan_id` stamped — `ar-16-documentation-verbs-hardening` (the lane name of the sender `rb-ar-16-documentation-verbs-hardening`)
- [x] epic.md narrative reconciled: the PLAN-AR-06 and PLAN-AR-07 findings placed in PLAN-AR-16 are closed by this landing except the residue named above; the PLAN-AR-03 findings are closed; the leftover entry of this landing is added
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated

## Follow-Ups

Routing applied under the `default` profile and standing rule R22 point 3 (revision s3, 2026-12-13): no staged plan holds `core.domain.documentation` (PLAN-AR-16 was the one specialised leftover plan and has landed), so ONE new specialised leftover plan was staged without asking: **PLAN-AR-17** (WS-02, runbook, five deliverables, the cap): d1 the linear anchor patterns (L3-1), d2 the section id and the attributes (L3-2, M-1), d3 the confinement verdict and the `xref` extension (L3-3, L1-2), d4 the formatter grammar (L3-4, L3-5, M-6, M-8), d5 the tests that cannot fail and the conformance deviations (L3-6, L3-7, L3-8, M-7). L1-3 (D1 oversized for one commit per concern) stays here as a note on the spec of PLAN-AR-16, which is archived. The `xref` extension (d3(c)) was settled by the orchestrator at confidence 72 and is reported to the operator, who can reverse it. L2-1 and the lane report's overstated points are recorded here and persist no verdict.
