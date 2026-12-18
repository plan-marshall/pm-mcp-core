envelope_version=1
sender_type=plan
sender_id=rb-ar-17-documentation-verbs-second-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-18T00:28:28Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-17-documentation-verbs-second-leftovers
epic=pm-mcp-core-architecture
pr=#1049
merge_state=merged
cleanup_owed=false
deliverables_total=5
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

Standing rules: s4 (2026-12-14), R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24 (R12 not needed; no log record added).

Spec read: spec_source ledger_worktree; no spec_differ marker. Executor skew: match (executor 0.1.2266, lane 0.1.2266).

## 1. Deliverables

Per-Done-when evidence (the PR body's **Test evidence** section carries the same lines so the order survives the squash merge):

- **D1(a)** met — tests `anchorMacroScanIsLinear`, `headingHtmlTagScanIsLinear`; order `test-first`; failing run `cd5790278` `maven-2026-12-17-171214.log` (1 MiB lines, timed out after 5000 ms; Time elapsed 5.168 s / 5.093 s); passed at `66d83c789` `maven-2026-12-17-171343.log` (37 tests); commit `66d83c789`.
- **D1(b)** met — the same two tests fail at head with the quadratic patterns; order `test-first`; failing run `cd5790278` `maven-2026-12-17-171214.log`; commit `66d83c789`.
- **D1(c)** met — docs only (ADR core-domain/006, `core-domain.adoc`); order `none`; commit `66d83c789`.
- **D2(a)** met — real Asciidoctor 2.0.26 run recorded in `pm-core/src/test/resources/asciidoc/section-ids.tsv`; test `sectionIdAgreesWithRecordedAsciidoctorOutput` (6 titles); order `none` (the run confirmed the code; ADR corrected); passed at `b1b249cdb` `maven-2026-12-17-171950.log` (43 tests); commit `b1b249cdb`.
- **D2(b)** met — `idprefix`, `idseparator`, `sectids` and heading attribute references named outside scope in ADR 006 and `PM-WATCH-EXT-50`; order `none`; commit `b1b249cdb`.
- **D2(c)** **not met as written** — the recorded real Asciidoctor run refuted code disagreement for all six titles, so no title makes a test fail at head; test `sectionIdAgreesWithRecordedAsciidoctorOutput` passes at head; order `none`; commit `b1b249cdb`. Deliverable 2 is therefore not fully met; `deliverables_done=4` of 5.
- **D3(a)** met — tests `inRootCanonicalizationFailuresAreMissingTargets`, `nameTooLongIsCanonicalizationFailure`, `symlinkLoopIsCanonicalizationFailure`, `pathThroughRegularFileIsConfined`, `deniedProbeIsTyped`; order `test-first`; failing run `b1b249cdb` `maven-2026-12-17-172223.log` (2 failures); passed at `cb18e8c4f` `maven-2026-12-17-172901.log` (137 tests); commit `cb18e8c4f`.
- **D3(b)** met — tests `inRootCanonicalizationFailuresAreMissingTargets` (three cases) and `deniedOutsideTargetProbeIsOutsideTheRoots` (refused probe); order `test-first`; failing run `b1b249cdb` `maven-2026-12-17-172223.log`; commit `cb18e8c4f`.
- **D3(c)** met — test `xrefTargetsOutsideTheRootsAreWarnings`; order `test-first`; failing run `b1b249cdb` `maven-2026-12-17-172223.log`; commit `cb18e8c4f`.
- **D3(d)** met — docs only (ADR 006, verb table of `01-four-axis-architecture.adoc`, `core-domain.adoc`); order `none`; commit `cb18e8c4f`.
- **D4(a)** met — tests `indentedLiteralParagraphDelimiterNeedsNoBlankLine` (4 cases); order `test-first`; failing run `cb18e8c4f` `maven-2026-12-17-173122.log` (15 failures); passed at `7c8d93037` `maven-2026-12-17-173405.log` (80 tests); commit `7c8d93037`.
- **D4(b)** met — tests `nonParagraphLinesNeedNoBlankLine` (8 cases, extended for later review findings), `cleanFileIsUnchanged`, `paragraphWithPipeBeforeListNeedsBlankLine`, `paragraphInsideTableCellNeedsBlankLine`, `tableWithDeclaredSeparatorNeedsNoBlankLine`, `defaultCellDelimiterTextDoesNotHideOuterTableCloser`; order `test-first`; failing run `cb18e8c4f` `maven-2026-12-17-173122.log`; commits `7c8d93037`, `9012d3f8f`, `cacb78c15`, `16a18b910`, `b2ba11a25`.
- **D4(c)** met — test `fourBackticksDoNotOpenFence`; order `test-first`; failing run `cb18e8c4f` `maven-2026-12-17-173122.log`; commit `7c8d93037`.
- **D4(d)** met — test `formatIsIdempotent` over all format fixtures; order `none` (passed at head); commit `7c8d93037`.
- **D4(e)** met — test `trailingWhitespaceInCommentBlocksIsStrippedAndPassthroughIsVerbatim`; order `test-first`; failing run `cb18e8c4f` `maven-2026-12-17-173122.log`; commit `7c8d93037`.
- **D5(a)** met — tests `externalUrlsYieldNoFinding`, `brokenFixtureReportsTheNamedFindings`; guard reference to `OutboundCallsArchTest` in test and checker Javadoc; order `none`; commit `3753dd18c`.
- **D5(b)** met — test `internalRecordsCarryNullableMembers`; order `test-first`; failing run `7c8d93037` `maven-2026-12-17-173809.log` (4 failures); passed at `3753dd18c` `maven-2026-12-17-173911.log` (78 tests); commit `3753dd18c`.
- **D5(c)** met — tests `relativeScriptPathIsRefused`, `invalidInterpreterPathIsRefused`; order `mutation-after`; failing run `3753dd18c` `maven-2026-12-17-174032.log` (branches removed; 2 failures); restored green `maven-2026-12-17-174154.log` (8 tests); commit `3753dd18c`.
- **D5(d)** met — tests `floorDomainKeptOnGlobEvidenceKeepsAlwaysOnRow`, `floorDomainKeptOnNarrativeEvidenceKeepsAlwaysOnRow`, `recordedRowWithPositiveCountIsNotDuplicated`; order `test-first`; failing run `7c8d93037` `maven-2026-12-17-173809.log`; passed at `3753dd18c` `maven-2026-12-17-173911.log`; commit `3753dd18c`.

Per-head test runs on pushed heads: `66d83c789` targeted `AsciidocLinkCheckerTest` green (`maven-2026-12-17-171343.log`); `b1b249cdb` targeted green (`171950.log`); `cb18e8c4f` targeted `AsciidocLinkCheckerTest,PathConfinementTest` green (`172901.log`); `7c8d93037` targeted `AsciidocFormatterTest,AsciidocLinkCheckerTest` green (`173405.log`); `3753dd18c` targeted green (`173911.log`, `174154.log`); `1660ed6ce` `verify -Ppre-commit` green (`175455.log`, 19534 tests); `7710382c0` `verify` green (`182337.log`, 19534 tests), `verify -Pcoverage -pl pm-core -am` green (`185523.log`, 8616 tests), `verify -Pintegration-tests -pl pm-core -am` green (`185237.log`, 22 tests); `cacb78c15` targeted `AsciidocFormatterTest` green (`192818.log`, 36 tests), CI green; `fa99742b0` targeted `AsciidocFormatterTest,AsciidocLinkCheckerTest` green (`205038.log`, 83 tests), CI green; `8271b70e5` targeted `AsciidocFormatterTest` green (`211335.log`, 40 tests), CI green; `cb89c7779` targeted `AsciidocFormatterTest` green (`213352.log`, 40 tests), local `verify` green (`223114.log`, 19540 tests), CI green; `9d48022d5` local `verify` green (`230329.log`, 19083 tests), CI green; `b2ba11a25` local `verify` green (`233728.log`, 19088 tests), CI green; `e7e2470de` local `verify` green (`235406.log`, 19198 tests), CI green, merged as `5d89d139f`.

Build gate detail: full `verify -Pcoverage` failed only at `pm-runtime` jacoco branch ratio 0.79 < 0.80 with 136 pm-runtime tests skipped on macOS (no pm-runtime logic changed; `maven-2026-12-17-183708.log`); `verify -Pcoverage -pl pm-core -am` green. `verify -Ppre-commit` hit the 2325 s bound after 12668 tests with 0 failed (`maven-2026-12-17-193620.log`), and two `verify` runs failed unrelated timing-bound tests under concurrent machine load (`DiagnosticCollectorRedactionTest` 120 s, `maven-2026-12-17-201524.log`; `BuildLogBoundsTest` 1000 ms, `maven-2026-12-17-221408.log`); each targeted test passed standalone and the final full `verify` on `e7e2470de` is green.

## 2. Personas and skills

- Personas applied: `persona-implementer` for implementation; `persona-module-tester` for unit/module tests; `persona-code-reviewer` for self-review and PR-comment triage (all deliverables declared Persona: implementer).
- Per deliverable declared skills loaded as standards: D1 `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`; D2 + `pm-documents:ref-asciidoc`; D3 + `pm-dev-java:java-lombok`, `ref-asciidoc`; D4 + `ref-asciidoc`; D5 + `java-lombok`.
- Surface drift: none for domain skills; the same pm-dev-java domain skills cover the pre-commit-touched `pm-core/build` and `pm-runtime` files. `skills added: none`.

## 3. Hypotheses and claim labels

- OBSERVED `EXPLICIT_ANCHOR_MACRO` and `HTML_TAG` are quadratic scans — corroborated at base `AsciidocLinkChecker.java:82,84,567,639`.
- OBSERVED `sectionId` deviates from ADR core-domain/006 — corroborated at base `AsciidocLinkChecker.java:638-646`; the real Asciidoctor 2.0.26 run showed the code agrees with Asciidoctor on all six titles (`pm-core/src/test/resources/asciidoc/section-ids.tsv`), so the ADR was corrected.
- OBSERVED `resolve` reports `CANONICALIZATION_FAILED` as outside the roots and `startsBlock` strips the line — corroborated at base `AsciidocLinkChecker.java:488-501`, `AsciidocFormatter.java:254-259`.
- HYPOTHESIS the JDK maps name-too-long, path through a regular file and symlink loop to plain `FileSystemException` reported as `CANONICALIZATION_FAILED` — **refuted in part**: `PathConfinementTest` confirms name-too-long and symlink-loop are `CANONICALIZATION_FAILED` and the path through a regular file is `Confined` to a missing name (`PathConfinement.java:105-108`; `PathConfinementTest.pathThroughRegularFileIsConfined`), which stays ERROR `asciidoc.target` in the checker.
- HYPOTHESIS Asciidoctor keeps an underscore it did not translate and prefixes `_` always — **refuted** by the recorded real Asciidoctor 2.0.26 run (`section-ids.tsv`: `_private fields` → `_private_fields`, `a__b` → `_a_b`, `Foo_ Bar` → `_foo_bar`); code matches (`AsciidocLinkChecker.java:673-681`); ADR corrected.
- Settled D3(c) — implemented: `xref:` and `<<file.adoc#id>>` refused by confinement are WARNING `asciidoc.target-outside-roots` (`AsciidocLinkChecker.java:264-267`), pinned by `xrefTargetsOutsideTheRootsAreWarnings`.

## 4. Findings

- Self-review round 1: D2(c) not met as written (reported above); class Javadoc canonicalization rule, RuntimeLogMessages Javadoc, AsciidocFormatterTest Javadoc/method name, sectionId Javadoc, ADR 006 heading/Source, README.md/x wording, assertion messages >60 chars, table-cell heuristic — all fixed in `9012d3f8f`; pre-commit-only files and ConfinementOutcome surface delta explained.
- Self-review round 2: insideTable over-suppression narrowed to `insideTable && isTableCellLine` with regression test — fixed in `cacb78c15`; scope/surface notes accepted as deltas.
- Self-review round 3: no open findings.
- PR inline comments (CodeRabbit, 4 on `fa99742b0`): active table separator, description-list term forms, verbatim from classification, Javadoc link to Reason enum — fixed in `8271b70e5`; all threads replied and resolved.
- PR inline comments (CodeRabbit, 4 on `9d48022d5`): description term with space before delimiter, block macro opening bracket, declared cell separator, default cell text hiding outer closer — fixed in `16a18b910` and follow-up `b2ba11a25`; all threads replied and resolved.
- Sonar: 2 issues at `cacb78c15` fixed in `fa99742b0`; 1 issue at `8271b70e5` fixed in `cb89c7779`; final read at `e7e2470de` 0 confirmed, gate OK. Post-merge read returned `undecidable` (`head_revision_unavailable`) with `analysis_revision: e7e2470de`; merge commit `5d89d139f` has the identical tree.
- Sourcery optional bot: quota refusal (optional, not gating). CodeRabbit rate-limit notices: informational.

## 5. Reviewers

- `coderabbit` (required, quota_limited, review_complete_after_handling): triggered 2026-12-17T20:33:42Z; initial quota refusal; reviewed `fa99742b0` at 21:10:42Z (COMMENTED, 4 inline findings) and `9d48022d5` at 23:14:04Z (COMMENTED, 4 inline findings); qualifying review on record (`final_review_risk_coverage` coveredCommitId `fa99742b0`, kind `reviewed`; formal review at `fa99742b0`); every finding handled; no re-trigger owed on later heads. No standing-authorization exception was needed.
- `sourcery` (optional, quota_limited): triggered 2026-12-17T20:34:09Z; refused on monthly quota at 20:49:57Z / 20:51:11Z; optional, not retried.

## 6. Operator questions

none asked. No free-text operator messages.

## 7. Rule check

- guard: none on this harness (unenforced).
- Own-action rule breaks: one `python3 -c` call (finding the next free watch-item number); two early shell calls chained commands (`test -f ... && echo ... || echo ...`, and `command -v asciidoctor; command -v ruby`). No repository file was read with shell `cat`/`ls`/`grep`/`find`/`head`/`sed`; temp files were under `.plan/temp/`; repository edits were inside the worktree. The operator's `asciidoctor` 2.0.26 was run directly to record the deliverable-2 fixture as the spec directs.
- Sub-agent self-review: read-only; reported no shell file operations or guard refusals.
- No restarts, killed sub-agents or re-dispatches.
- spec read: `spec_source: ledger_worktree`; no `spec_differ` marker.
- executor-skew verdict: `match` (executor 0.1.2266, lane 0.1.2266).

## 8. Build server

- Setup preflight: `disabled` (project not enrolled; no daemon probe).
- Per-mechanism build count: `in_process_fallback: 39`, `daemon_longpoll: 0` (build server disabled).
- Fallbacks: every build ran in-process with reason `disabled`; no launch-fault retries; no killed jobs.
- `runtime_stamp_reason`: none.

## 9. Residue

- D2(c) not met as written (real Asciidoctor run refuted code disagreement; no fail-at-head test possible) — deliverable 2 not fully met; deliverables_done=4 of 5.
- Out-of-scope pre-commit rewrites committed as required by the build (`BaselineRedRow.java`, `UncoveredChangesTest.java`, `ChangeLedgerRowStep.java`, `ChangeLedgerRowStepTest.java`) and the `RuntimeLogMessages` Javadoc sync (now links `ConfinementOutcome.Reason`); `ConfinementOutcome.java` `PROBE_DENIED` is an Expected-Surface delta implied by D3(a).
- Full `verify -Pcoverage` fails locally only at `pm-runtime` branch ratio 0.79 with 136 pm-runtime tests skipped on macOS; `pm-core` coverage is green and no pm-runtime logic was changed.
- The final `verify -Ppre-commit` was not rerun after the review/merge commits (earlier run green at `1660ed6ce`); final full `verify` is green on `e7e2470de`.
- Mailbox state: `no_mailbox` (never delivered) at all three reads; recorded as could-not-look, not as an empty mailbox.
- `idprefix`, `idseparator`, `sectids` and heading attribute references remain outside the checker's scope by decision, recorded as `PM-WATCH-EXT-50`.
