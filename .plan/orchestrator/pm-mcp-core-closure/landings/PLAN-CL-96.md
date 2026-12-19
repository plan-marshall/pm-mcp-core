# Landing Analysis: PLAN-CL-96 — Finalize prune and mutation completion

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1098 (merged by the merge queue as 01ddc944c79e7fe4a6efeb34b3eb190c2c5765a1, 2026-12-19)

> Landing record for PLAN-CL-96, a runbook-lane run (sender `rb-cl-96-finalize-prune-and-mutation-completion`, message `-001`).
> The lane's message is a lead: PR state, merge commit and the surface were re-read against git and the `ci` abstraction.

## Corroborated against ground truth

- PR #1098: `pr_state: merged`, `merge_commit_sha` 01ddc944c, merge-group run 50510572245 `completed` / `success` (read through `ci pr queue-state`).
- The squash is 88 files in `01ddc944c^..01ddc944c`. The leaf's own reading was the 26-file diff of the PR head against the merge base.
- `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (both `unknown`: the harness measured none, a failed read, not an answered absence). The landing is still reconciled; the incompleteness is an Open Defect.
- The review numbers (0 unresolved threads, 0 body findings, Sonar 0 / gate OK) are the lane's own and were not re-read: `review-gate` was not run in this pass. They are recorded as not re-verified.
- Harness `opencode`, model `deepseek-v4.1-flash/high`, build server unreachable (every build `in_process_fallback`), self-review step `budget-exhausted`, guard unenforced on this harness.

## Surface delta (declared 55, realized 88)

`expansion_detected`. Added (40, never declared): the ADRs core-findings 009 and 010, core-store 125 and 131, runtime-worker 040, workflow-finalize 013 and 014, workflow-verify 049; the developer guides core-findings, core-service, core-store, runtime-enrolment, runtime-job, workflow-finalize, workflow-plan, workflow-sanity, workflow-verify; doc/Traceability.adoc, doc/adr/README.adoc, two implementation-watch files, two specification files; `DecompositionSubmits`, `EpicRegisters`, `OutboxSend`, `ReviewCommit` in `workflow/epic`; and the tests `BuildRowMembersTest`, `ConfigFileKindPinTest`, `FindingGroundingTest`, `FindingTest`, `FindingGenerator`, `CatchAuditAdrTest`, `GitMetadataJobTest`, `AdrNumberUniquenessTest`, `DecompositionSubmitsTest`, `OutboxSendTest`, `SecurityGuardRemovedRecordsTest`, `CompositionRuleEvaluatorTest`, `CompositionRulesTest`. Missing (7, declared but untouched): `LockManager.java`, `FindingSchemaParityTest`, `LedgerTextCheckTest`, `JobSettlement.java`, `JobSettlementTest`, `workflow-finalize/006-…adoc` (the sanity ADR moved to 013), `FixProofStepTest`. The leaf found no file that no deliverable explains.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 audit catch | shipped-as-specified | both audit catches are `RuntimeException` again (`SubprocessJobRunner.java:1809`, `:2299`); the lane's refuted hypothesis holds (`AuditLogSink.append` is unchanged but for Javadoc); ADR 035 rows point at catch lines; `SubprocessJobRunnerTest`, `GitMetadataJobTest`, `CatchAuditAdrTest` |
| D2 finding codec | shipped-modified, **not met as written** | codec, type-to-source tie, golden bytes, ADR 009 in place; the literal schema validation of a `MutationStep`-built finding is not in a `pm-workflow` test (networknt is declared in `pm-core` only; the spec also forbade a pom edit). `FindingCodecTest.mutationStepShapeRoundTripsAndValidates` validates a hand-built finding; the PR body labels D2 "met" |
| D3 mutation step | shipped-as-specified | `MutationStep.startRequest` never throws and returns `not_derived`; `SurvivingMutantsSection` renders failed and indeterminate; boundary tests at 4096/4097 and 32/33 |
| D4 prune rule | shipped-modified | wider fail-closed globs than the five named build files, and the broad `**.xml` / `**.json` / `**.toml` entries removed (the spec premise was partly false: deleting five names alone would have left pom.xml pruned) |
| D5 sanity step | shipped-modified, **not fully met** | step edges traced to tests; the credential key hashes the redacted line, position and path; the consequence-class test still compares a constant with itself (`ConfigConsequenceClassTest.java:46`); PR body labels D5 "met" |
| D6 security | shipped-modified | code and tests present; the evidence binding is cosmetic (L3 major below); no separate mutation for the transmitted-seam guard |
| D7 coverage item | shipped-as-specified | `CoverageVerdictTest#itemHelperDrawsOnlyNonBlankNames`; 37 remaining `nonEmptyStrings()` calls audited in the PR body (the per-target column was not verified) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing — the rule says every full ship gets its own leaf, so one landing's read does not share context with another's. The leaf read the merge diff and the files at head; it read ADRs core-findings 009 and 010, workflow-verify 049, workflow-finalize 014 and core-store 131 only through the diff and the PR body, and ran no build.
- **Verdict:** layer 1 findings (4, spec defects); layer 2 findings (D2, D5, two untested branches); layer 3 findings (one major, nine minors, one not shown by reading). The orchestrator re-read findings 1, 2, 3, 8 and 16 at their `file:line` (the others are the leaf's reading, recorded as such).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | D2(c) wants a schema validation of a `MutationStep`-built finding in `pm-workflow` while the constraints forbid a dependency or pom edit; networknt is a `pm-core` test dependency only, so the spec cannot be met as worded | checked | refutes | `pm-core/pom.xml`, no pom in the diff |
| L1-2 | D2(c) "a finding of any other source carries none" is false at main: `SecurityGuardRemoved` files `security_guard_removed` with source `self_review`; the lane carved an exception into `Finding`, the schema and the codec | checked | refutes | spec line 43 |
| L1-3 | D4(b) "remove five names" would not have changed the behaviour: the broad `**.xml`, `**.json`, `**.toml` globs also matched the build files | checked | refutes | `composition-rules.json` |
| L1-4 | the header says four deliverables above seven; the only Done-when block covers D5 to D7 and ends "No production class changes", which is true of D7 alone; D1(b) says "the operator decides" where the Standing Constraints already record the decision | checked | refutes | spec lines 38, 62 |

**Layer 1 verdict:** findings — 4. They name the spec of a shipped plan, so no verdict is persisted to the corpus: the spec is archived with this reconciliation and `plans/archive/` is outside the gate.

### Layer 2 — Implemented

D1, D3, D4, D7 trace to code and to a test that fails at base. D6 traces to code and tests, with finding 22 as the only caveat. D2 and D5 are the two deliverables not met as written. Open items:

- L2-1 (D2): no test refutes the third branch added to `Finding.checkFindingType` and the schema `allOf` (`security_guard_removed` with a source other than `self_review` or `security_audit`) — `FindingCodecTest.java:257`.
- L2-2 (D1): the second `try`-with-resources of `supervise()` (`SubprocessJobRunner.java:1938`) has no test; removing it would not fail one (re-read: the block is present at the cited line).
- L2-3 (D4): the suppression branch of `IsolationStage` (`:262-266`) has no test in this diff (the untouched `IsolationStageTest` was not searched).
- L2-4 (D5): `validateKeys` throws `IllegalArgumentException` out of `SanityRun.run` on a bad step key, where an indeterminate result was possible; fail-loud, effect on callers not shown by reading.
- Standing rule: the PR body labels D2 and D5 "met" and states the shortfall only in the self-review notes; an unbuilt deliverable is reported not built.

**Layer 2 verdict:** findings — 5.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `SecurityCalibration.java:274` | the reproduced-test binding only requires the model-named `reproduced_test` to be an exact string in the cited job's `failedTests` | a model that can read the red job's failed-test list copies an unrelated failing test name and still lifts to `test_reproduced`, so a blocker or critical finding stays reachable; the test covers only "job red but name absent". Re-read: confirmed. Whether the model sees that list is not shown by reading | **major** |
| L3-2 | `BuildRowMembers.java:179` | `FooTests$InnerTest.method:42` (an outer class not ending in `Test`) | the new `([\w.]+Test)(?:\$[\w$]+)?\.(\w+):(\d+)` has no match where the old `[\w.$]+Test` matched, so the failure does not resolve to its test path. Re-read: confirmed | minor |
| L3-3 | `doc/adr/035-…adoc:94` | the `reportChange:2299` row cites `PM_RUNTIME-151` | the record `GIT_METADATA_CHANGE_NOT_REPORTED` has identifier 148 (re-read); the ADR repeats the wrong claim it was written to correct; `CatchAuditAdrTest` checks no log ids | minor |
| L3-4 | `CatchAuditAdrTest.java:120` | any call site of the cited method within 120 lines above | the drift guard accepts a call, not the enclosing declaration, and any catch line | minor |
| L3-5 | `MutationStep.java:252` | a class name `x\n## injected` or a very long name | the `not_derived` reason echoes it unbounded and unfiltered; exactly 4096 joined characters has no test | minor |
| L3-6 | `FindingCodec.java:583` | every `security_audit` record | `reproduced_test:null` is always written, which a pre-upgrade reader refuses as an undeclared member; the "write only when present" rule of D2 is not applied here | minor |
| L3-7 | `AddedLinesStep.java:219` | a rebase that shifts lines | the credential key contains the line number and changes; the `hidden-characters:` and `model-instruction:` keys still hash the raw line text, which can carry a credential | minor |
| L3-8 | `ConfigConsequenceClassTest.java:46` | — | compares the constant `REFUSE_LIFECYCLE` with the literal `refuse_lifecycle`; a pin only. Re-read: confirmed | minor |
| L3-9 | `composition-rules.json:123` | docs plus a production `.properties` / `.yml` (for example `native-image.properties`) | `**.yml`, `**.yaml`, `**.properties` still prune the mutation step | minor |
| L3-10 | `Finding.java:241` | — | `@SuppressWarnings("javabugs:S6416")` on the shared `requireThat` helper suppresses the rule for every caller | minor |

Not shown by reading: L3-11 (`SecurityGuardRemoved.java:180`, `SecurityHistory.fixCommits`): "the fixing round is the highest-numbered round that carried the finding" rests on a per-round record whose writer is owed to PLAN-CL-41 and does not exist; L3-12 the failing-run logs, the 9415-test pm-core run, coverage and the full `pm-runtime` run (the lane itself reports 300 s bounds); the squash hides whether the gate rewrites sit in their own commit.

**Layer 3 verdict:** findings — 1 major, 9 minor; not shown by reading — 2.

### Conformance to the Project's Own Rules

Conforms: `@Builder` on records of four or more components, `Optional` as return type only, log records documented and asserted, an ADR per design decision, pre-1.0 (no shims), the dependency rules (no pom in the diff), assertion messages (about 40 read), JUnit 5 and EasyMock only. Deviates: warning suppression (`javabugs:S6416` on the shared helper, `java:S112` on `auditSurvivors`), Javadoc accuracy (ADR 035 line 94 cites 151, `DecompositionSubmits.Refused` `@param` block misaligned), import order in `GitMetadataJobTest` and `SanityRunTest` (cosmetic; the gate evidently does not enforce it), a deliverable not built reported not built (D2 and D5). Not shown by reading: whether gate rewrites sit in a separate commit.

## Metrics and anomalies

`total_tokens` and `plugin_version` unknown; build server unreachable (all builds in process); self-review `budget-exhausted` after three rounds; Sourcery refused the PR as above its 150,000-character limit; one transient Maven Central 429 rerun green; the lane left `.plan/temp/rb-…` evidence and removed its worktree and branch.

## Routing and merge behavior

Merged by the merge queue at 01ddc944c after CI green on `f8420f567`. `cleanup_owed: false` (the lane reports its worktree removed and its branch pruned; the local `main` already sits at 01ddc944c).

## Reconciliation actions

- Row `PLAN-CL-96`: `shipped`, `pr` #1098, `landing` this file, `plan_marshall_plan_id` `rb-cl-96-finalize-prune-and-mutation-completion`.
- L3-1 (the one major): placed as a deliverable of PLAN-CL-41, the plan that owes the per-round record the binding should read.
- D2's literal schema test (needs a test dependency in `pm-workflow`, which needs the operator's word) and the D5 consequence-class test (L3-8): Open Defects in `epic.md`.
- Minors L3-2 to L3-10 stay in this record and are not chased; L3-2 and L3-3 are one-line fixes for any plan touching those files.
- Incomplete landing (`total_tokens`, `plugin_version`): Open Defect.
