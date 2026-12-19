envelope_version=1
sender_type=plan
sender_id=rb-cl-96-finalize-prune-and-mutation-completion
epic=pm-mcp-core-closure
kind=landing
created=2026-12-19T16:34:59Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-96-finalize-prune-and-mutation-completion
epic=pm-mcp-core-closure
pr=#1098
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Deliverables

- **D1 — met.** `SubprocessJobRunnerTest`, `GitMetadataJobTest`, `CatchAuditAdrTest`; order `mutation-after`; failing run at `14a9f064d` with both audit catches narrowed to `Error`, log `maven-2026-12-19-134624.log`; commit `845f17f7e`. PR body Test evidence carries the line.
- **D2 — not met as written.** Codec, type-to-source tie, golden bytes and ADR 009 are in place (`FindingCodecTest`, `FindingSchemaParityTest`, `FindingTest`, `ConfigFileKindPinTest`, order `mutation-after`, log `maven-2026-12-19-134720.log`, commit `4585a5dcf`), but the literal schema validation of a `MutationStep`-built finding is not in a `pm-workflow` test: `SchemaValidation` needs the `networknt` test dependency that `pm-workflow` does not declare, so `FindingCodecTest.mutationStepShapeRoundTripsAndValidates` validates the hand-built MutationStep-shaped finding and `MutationStepTest` round-trips the actual built finding.
- **D3 — met.** `SurvivingMutantsSectionTest`, `MutationStepTest`, `EnginePortsTest`; order `mutation-after`; failing run at `14a9f064d` with `SurvivingMutantsSection` ignoring failed status, log `maven-2026-12-19-134755.log`; commit `8f01fb470`.
- **D4 — met (preference: wider fail-closed globs than the five build files).** `CompositionRuleEvaluatorTest`, `CompositionRulesTest`, `NoProductionDeltaPruneTest`, `IsolationStageTest`, `CatchAuditAdrTest`; order `mutation-after`; failing run at `14a9f064d` with `**.md` dropped from the except list, log `maven-2026-12-19-134842.log`; commit `56c4b0b10`.
- **D5 — not fully met as written.** All claims, links, ADR 013, hidden-character path and character class, emoji exemption, per-step keys, symlink refusals, schema numeric/size tests, baseline lines, nested `BuildRowMembers` and generators are in (`AddedLinesStepTest`, `MarkersStepTest`, `SanityRunTest`, `SanityTeamFilesTest`, `LedgerTextCheckTest`, `ConfigConsequenceClassTest`, `BuildRowMembersTest`, `FixProofStepTest`, `DecompositionSubmitsTest`; order `mutation-after`; failing runs `maven-2026-12-19-134914.log` and `maven-2026-12-19-140117.log`; commit `6a8c39054`). Residual: the credential key hashes the redacted line text and its position (never the credential-bearing text, per the no-low-entropy-digest clause); a change only in the secret value at the same redacted line keeps the key, and the PR body names no separate mutation for the consequence-class label (label-only stated in ADR 125 and the guide).
- **D6 — met in code/tests.** `SecurityCalibrationTest`, `SecurityGuardRemovedTest`, `SecurityHistoryTest`, `DispositionSeamTest`, `ArchivedFindingsStoreReaderTest`; order `mutation-after`; failing run at `14a9f064d` with the calibration lifting on any red job, log `maven-2026-12-19-134951.log`; commit `8140fa453`. Register rows and the "D4 inert until PLAN-CL-41" guide statement are in; a separate mutation run for the transmitted-seam guard was not captured (the tests pin the transmitted refuted/rejected refusals).
- **D7 — met.** `CoverageVerdictTest#itemHelperDrawsOnlyNonBlankNames`, `CoverageItemTest`; order `mutation-after`; failing run at `14a9f064d` with `item()` back on `nonEmptyStrings()`, log `maven-2026-12-19-135019.log`; commit `e1e98fb89`. The PR body carries the complete `nonEmptyStrings()` audit (37 remaining safe calls, 3 fixed).

Per-head test runs: `14a9f064d` pre-commit (`maven-2026-12-19-133513.log`, only the two base `AsciidocLinkCheckerTest` failures), targeted after fixes (`maven-2026-12-19-142701.log`, `142727.log`, `143233.log`, `150227.log`, `150403.log`); PR #1098 CI on merge head `f8420f567` green (Build 25/27, Integration Tests, SonarCloud, dependency review; the first Quarkus alignment 429 was rerun green). Base merge commit `f8420f567`; merge queue merged as `01ddc944c79e7fe4a6efeb34b3eb190c2c5765a1`.

## Personas and skills

Personas: `persona-implementer` for every deliverable; `persona-code-reviewer` for the three self-review rounds and comment triage. Skills: each deliverable's declared skills were loaded as standards (java-core, java-null-safety, java-lombok, cui-logging, junit-core, cui-testing, java-security, javadoc, ref-asciidoc); no skills added outside the spec's declarations.

## Hypotheses

- HYPOTHESIS: mapping a lock fault to `UncheckedIOException` in `AuditLogSink` is sound for every caller of `AuditSink` — **refuted**: `AuditLogSink.append` opens the lock transaction without mapping runtime faults (`pm-core/src/main/java/de/planmarshall/core/store/AuditLogSink.java:64-69`); the broad catch was restored at `SubprocessJobRunner.java:1809,2299`.

## Findings

- Self-review round 1: 7 major, 12 minor; fixed in `a02d7420b` (credential redacted-line digest + matched control, hidden-character parameterised test/class evidence, duplicate-ADR test, schema numeric/size validation, tautological assertion removal, docs, null-list handling).
- Self-review round 2: false audit-deferral doc statements, `OutboxSend`/`EpicRegisters` class carry, label check, stale marker docs fixed in `5189f2b41`.
- Self-review round 3: residual preference/comment/generator fixes in `069ae29b1`; open items D2 literal schema-test dependency, D5 credential-key interpretation, local coverage/full-runtime 300 s timeouts; self-review reported `budget-exhausted`.
- CodeRabbit: 1 major (message acceptance key now hashes redacted message content), 6 minor inline (Unicode whitespace, writer linked-directory refusal, schema non-whitespace pattern, Isolation `Error` suppression, trailing table pipe, variation-selector emoji), 1 outside-diff and additional body findings (manual class-name check, 4096 contract pin, ADR 034/Traceability exception qualification, SubprocessJobRunner Javadoc) all fixed in `52b8abe31`; 7 inline threads replied and resolved. Sourcery refused the PR as larger than its 150,000-character limit (optional reviewer).
- SonarCloud: 19 new-code findings on `0eae34a5b` fixed in `52b8abe31`/`f1f8cd769`; final read at `f8420f567` is 0 confirmed, 0 hotspots, gate OK (90.2 % new coverage, 0.0 % duplication).
- CI findings: assertion-message scan violation in `CatchAuditAdrTest` fixed in `0eae34a5b`; assertion-message length in `SanityTeamFilesTest` fixed in `8998ed464`; ADR 035 catch-table row drift fixed in `affbee8eb`; transient Maven Central 429 on `quarkus-alignment` reran green.
- Local base failures: `AsciidocLinkCheckerTest` canonicalization pair failed locally on every head and on `origin/main` checkout environment as well; CI was green.

## Reviewers

- **coderabbit** (required): triggered 2026-12-19 14:33, qualifying summary review at `0eae34a5b` (`final_review_risk_coverage` names `0eae34a5b`, kind `reviewed`); later pushes are covered by `review_complete_after_handling`; later review notice was a rate-limit notice at `f1f8cd769` (not a finding); all 7 inline threads replied and resolved, all body/additional findings fixed in `52b8abe31`.
- **sourcery** (optional): triggered 2026-12-19 14:33; refused with "larger than the review limit of 150,000 diff characters"; skipped.

## Operator questions

None asked. No free-text operator messages.

## Rule check

`guard: none on this harness (unenforced)`. The run reports its own breaks: two `python3 -c` directory inspections and one shell `grep` for the HYPOTHESIS line (the remaining searches used the Grep/Read tools); `sha256sum` was used twice for schema digests; all builds were routed `in_process_fallback` because the build server was unreachable; `.plan/` writes were limited to `.plan/temp/` and `ci` body slots. Spec read: `spec_source=ledger_worktree`, no `spec_differ`; executor-skew verdict `match` (executor 0.1.2304); no restarts or killed subagents. Base merge `f8420f567` was clean.

## Build server

Setup preflight: `down` (reason `unreachable`). Every build resolved `in_process_fallback` (mechanism `in_process_fallback`; fallback reason `unreachable` on each); no daemon-longpoll builds. Local coverage and full `pm-runtime` runs hit the default 300 s build-client bound (`maven-2026-12-19-134028.log`, `135429.log`); no killed daemon jobs. `runtime_stamp_reason`: none; `plugin_version` is `unknown`.

## Residue

Open: D2 literal `MutationStep` schema-validation test needs a `networknt` test-scope dependency in `pm-workflow` (not added without the operator's word); D5 credential-key interpretation (redacted-line digest + position, no digest of credential-bearing text) is stated in ADR 013 and this report; D6 transmitted-seam mutation run not captured separately; D4 globs are wider than the named five build files, fail-closed and documented; local `AsciidocLinkCheckerTest` canonicalization pair remains an environment failure on every head. Worktree removed, branch pruned, main pulled to `01ddc944c`; no base worktree used (`cleanup_owed=false`).
