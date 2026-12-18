envelope_version=1
sender_type=plan
sender_id=rb-ar-20-documentation-verbs-third-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-18T16:04:22Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-20-documentation-verbs-third-leftovers
epic=pm-mcp-core-architecture
pr=#1066
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-AR-20 landing report

Standing rules: read s4 (2026-12-14); rules R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24 (R12 not used; no new log record).

## 1. Deliverables

All four deliverables are **met**; each Done-when's order and evidence below is mirrored in the PR body **Test evidence** section.

- **D1 — formatter/table/block grammar/docs: met.**
  - (a) order `test-first`; `AsciidocFormatterTest#listContinuationBeforeDelimitedBlockNeedsNoBlankLine` and `#paragraphBeforeDelimitedBlockStillGainsBlankLine`; failing run `cc0afeb53`, output `maven-2026-12-18-082344.log`; passing at `0855847ef`; commit `0855847ef`.
  - (b) order `test-first`; `AsciidocFormatterTest#multiLineTableCellBeforeClosingTableNeedsNoBlankLine` with opening-table and nested-table controls; failing run `cc0afeb53`, output `maven-2026-12-18-082344.log`; passing at `0855847ef`; commit `0855847ef`.
  - (c) order `none` (structural; no failing behavior claim); `BlockTracker.isTableCellLine` is the single table-cell grammar the formatter calls; verified at `0855847ef`; commit `0855847ef`.
  - (d) order `test-first`; `quotedTableSeparatorIsReadCorrectly`, `separatorAttributeNotFollowedByTableDoesNotLeak`, `separatorAttributeInsideTableDoesNotLeak`, `separatorInsideAttributeValueIsIgnored`, `csvAndDsvTableLinesAreNotParagraphs`; head failure `cc0afeb53`, `maven-2026-12-18-082344.log`; strengthened detectors mutated at `fbe666a35`, outputs `maven-2026-12-18-110248.log` and `maven-2026-12-18-110338.log`; passing `110439.log`; commits `0855847ef`, `fbe666a35`, `ceeff0cbd`.
  - (e) order `test-first`; `asciidoctorBlockLineCases` over `asciidoctor-block-cases.tsv` (Asciidoctor 2.0.26 evidence, including `include::p.adoc[]` in `.plan/temp/rb-ar-20-documentation-verbs-third-leftovers/asciidoctor/include-cases.html`); failing run `cc0afeb53`, output `maven-2026-12-18-082344.log`; passing at `0855847ef`; commits `0855847ef`, `ceeff0cbd`.
  - (f) order `test-first`; `cleanFileIsUnchanged` and `formatIsIdempotent` over the extended `clean.adoc`; failing run `cc0afeb53`, output `maven-2026-12-18-082344.log`; wording at `0855847ef` and `fbe666a35`; passing `0855847ef`.
- **D2 — section id: met.**
  - (a) order `test-first`; `sectionIdAgreesWithRecordedAsciidoctorOutput` over extended `section-ids.tsv` (Asciidoctor 2.0.26 runs in `.plan/temp/.../asciidoctor/ids*.html`, `macro-ids.html`); failing run `0855847ef`, output `maven-2026-12-18-084513.log`; passing at `cd62231c0` (`maven-2026-12-18-094702.log`); commits `cd62231c0`, `ceeff0cbd`.
  - (b) order `test-first`; recorded differing titles fixed in `sectionId` and recorded in ADR core-domain/006 and the guide; failing run `0855847ef`, output `maven-2026-12-18-084513.log`; passing at `cd62231c0`.
  - (c) order `none` (documented difference, no behavior change); `anchor:` scan uses `Character.isWhitespace` and the difference is stated in the guide and ADR 006; commit `cd62231c0`.
- **D3 — confinement messages/severities/ordinal: met.**
  - (a) order `test-first`; `AsciidocLinkCheckerTest#inRootDeniedProbeIsTargetError`, `PathConfinementTest.DeniedProbes` seam tests; failing run `cd62231c0`, output `maven-2026-12-18-094953.log`; passing at `da2d1a537` (`maven-2026-12-18-100443.log`); commits `da2d1a537`, `ceeff0cbd`.
  - (b) order `test-first`; `inRootCanonicalizationFailuresAreMissingTargets`, `outsideCanonicalizationFailuresAreOutsideRootWarnings`; failing run `cd62231c0`, output `maven-2026-12-18-094953.log`; passing at `da2d1a537`; commit `da2d1a537`.
  - (c) order `test-first`; `PathConfinementTest#probeDeniedIsTheLastReason`; failing run `cd62231c0`, output `maven-2026-12-18-094953.log`; passing at `da2d1a537`; commit `da2d1a537`.
  - (d) order `none` (documentation table, no behavior claim); one reason-to-answer table in `core-domain.adoc` and ADR core-domain/006; commits `cd62231c0`, `ceeff0cbd`.
- **D4 — four weak tests: met.**
  - (a) order `mutation-after`; `externalUrlsYieldNoFinding`, `targetAccessSeamDetectsAccess`, `brokenFixtureReportsTheNamedFindings`; mutation at `36ab8eacf` forcing `isExternal` false failed with output `maven-2026-12-18-100918.log`; tests at `36ab8eacf`.
  - (b) order `mutation-after`; `internalRecordsCarryNullableMembers`; mutation at `36ab8eacf` removing `@Nullable` from `Resolution.path` failed with output `maven-2026-12-18-100936.log`; type assertions restored at `fbe666a35`; exact record list removed at `ceeff0cbd`.
  - (c) order `mutation-after`; `deniedProbeXrefAndAngleTargets`, `formatterFourBackticksDoNotOpenFence`; mutations at `36ab8eacf` failed with outputs `maven-2026-12-18-101007.log` and `maven-2026-12-18-101043.log`.
  - (d) order `mutation-after`; `PathConfinementTest.DeniedProbes` and the checker denied-probe tests use the seam; mutation at `36ab8eacf` removing `catch (AccessDeniedException)` failed with output `maven-2026-12-18-100858.log`.
- Per-head test runs on pushed heads: `0855847ef` (D1), `cd62231c0` (D2), `da2d1a537` (D3), `36ab8eacf` (D4), `aac964b4d` (pre-commit/coverage/integration gates green), `32c35de28` (pre-commit `maven-2026-12-18-141454.log`, coverage `maven-2026-12-18-144618.log`, integration `maven-2026-12-18-145704.log`), `6f04b31be` (CI build and integration checks green after merging origin/main). Environment-only timing failures: `maven-2026-12-18-111251.log` / `134055.log` / `150212.log` (`BuildLogBoundsTest`, `SecretRedactorTest`, `StoreSnapshotTest` under shared load; the first two pass alone, `141414.log`; the merged head's CI build passed).

## 2. Personas and skills

- Personas: `persona-implementer` for all four deliverables (declared in each spec entry); `persona-module-tester` loaded as testing standard; self-review used `persona-code-reviewer`.
- Skills read: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- Per deliverable: D1 declares `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc`; D2 the same; D3 adds `java-lombok`; D4 `java-core`, `java-null-safety`, `junit-core`, `cui-testing`. No surface drift additions; every declared skill was loaded.

## 3. Hypotheses

- D1 HYPOTHESIS: a table cell continuation reaches `needsBlankLine` with `|===` as next line and gets a blank line — **confirmed**, `AsciidocFormatter.java:243-245` at head had compound-only protection; `multiLineTableCellBeforeClosingTableNeedsNoBlankLine` failed at `cc0afeb53`.
- D1 HYPOTHESIS: Asciidoctor needs whitespace after `::` for a description term and a block macro starts the line — **confirmed** by Asciidoctor 2.0.26 run (`cases*.html`); `Note::see [x]` is a paragraph, `Note:: see [x]` and `Some text:: value` are description terms; block-macro names verified (`macro-probe.html`).

## 4. Findings

- Self-review round 1: 9 findings fixed in `fbe666a35` (non-detecting separator/leak tests strengthened, inside-table and attribute-boundary leaks fixed, DSV covered, docs/Javadoc narrowed, lost type assertions restored, failure classification hardened, clean.adoc completed); round 2 found one stale Traceability claim and progress bookkeeping, fixed in `aac964b4d`; `self-review: clear`.
- CodeRabbit review at `aac964b4d`: 4 inline threads (formatter macro spaces, linear/escaped macro scan, unlabelled URL scheme, CSV override) and 6 additional comments (reason-inventory table declined with the spec's one-table requirement and no doc generator; nested-record inventory, refused-path attribution, target-text wording, xref rule, block-macro list) — all inline threads fixed in `ceeff0cbd` and resolved; additional fixes in `ceeff0cbd`; dispositions recorded in `progress.md`. Architecture scope finding fixed in `ceeff0cbd` (canonical ancestor scope, conservative unknown).
- CI: green on final merge head `6f04b31be`; Sonar read `0 confirmed` at `6f04b31be`; `sonar-gate` `merge_allowed: true (no_open_issues)`; `review-gate` `merge_allowed: true (all_handled)`, unresolved threads 0, review-body findings 0/0.
- Sonar rounds: 7 at `aac964b4d` fixed `665cfc4b9`; 3 at `ceeff0cbd` fixed `32c35de28`; 0 at `6f04b31be`.

## 5. Reviewers

- **coderabbit (required):** reviewed at `aac964b4d` (qualifying review, COMMENTED; markers `final_review_risk_coverage` covered `aac964b4d`); trigger comment `@coderabbitai review` posted; later rate-limit notice recorded (next included review 45 minutes). Marked `review_complete_after_handling` + `quota_limited`; all findings handled and threads resolved; no re-trigger required for later heads. Standing authorization: reviewed head `aac964b4d`, current merge head `6f04b31be`, every finding handled by commit/reason.
- **sourcery (optional):** triggered at `aac964b4d` and again on merge push `6f04b31be`; refused both times (monthly open-source review line limit); not gating.

## 6. Operator questions

none asked.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`; guard log `.plan/temp/guard.log`. `executor-skew`: match (executor 0.1.2266, lane 0.1.2266). Spec read: `spec_source=ledger_worktree`, no `spec_differ` marker.
- Rule deviations to report: a few exploratory shell reads/pipes were issued by the run (`ps ... | grep`, `grep -n` on worktree/test files, one `sed -n` on the landing record) instead of file tools; no shell cat/ls/find/head; temp files stayed under `.plan/temp/`; no direct build/test binaries except `asciidoctor` for the required verify-first Asciidoctor fixture runs. Restarts: two server restarts; skill re-read at both and recorded; no killed sub-agent; self-review sub-agent dispatched round 1 and re-dispatched round 2 on the same session.

## 8. Build server

- Setup preflight: `disabled` (project not registered — build server disabled); no daemon routing. All builds ran `in_process_fallback`; fallbacks: none (routing `auto` resolved `in_process` with reason `disabled`). Failed/timeout runs recorded above; no `killed` routed job. Runtime stamp reason: none (`plugin_version` reported `unknown` by resolve; `executor_version=0.1.2266`).

## 9. Residue

- No code residue. The local pre-commit gate at the pre-merge head `32c35de28` had one transient timing timeout (`SecretRedactorTest`) that passed alone and on the retry; the merge-head `6f04b31be` local pre-commit had one transient timing timeout (`StoreSnapshotTest.readBesideTheFirstWrite` under shared load) while its CI build and integration checks passed green. PR #1066 merged (merge commit `5d640e97622dbe2a88a56289df80c9d4cb051ed2`).
