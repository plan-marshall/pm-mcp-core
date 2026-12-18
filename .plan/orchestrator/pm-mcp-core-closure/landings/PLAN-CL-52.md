# PLAN-CL-52 landing — finalize prune and step order

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1038

PR #1038, merge commit `2f18acb70` (squash through the merge queue, 20:38:49Z). Lane plan id: `rb-cl-52-finalize-prune-and-step-order`. Six deliverables, all reported met. Self-review `budget-exhausted` after three rounds (cap reached). Review gate re-read: 0 unresolved
threads, 0 body findings, `merge_allowed` true, `all_handled`: matches the landing. Sonar: the landing says 0 open at `09d83ab9d` after fixing 21 earlier issues, gate OK (new coverage 91.7%); the read is `undecidable` (merged PR), `analysis_revision` `09d83ab9d`, the lane's
revision: **not re-verified**. The message was `complete: false` (`total_tokens`, `plugin_version`), the R09 recurrence; every build ran `in_process_fallback` (daemon unreachable). Surface: 76 realized paths, 68 declared, 34 undeclared, 26 declared and untouched.

Analysis: one read-only level-3 leaf over the merge (no build, 81 reads; every ADR 035 row checked against the code), then the orchestrator re-read the audit narrowing, the codec's null write, the ADR row and the prune rule's `except` list at the merge commit. A test "can fail" here means the leaf traced the
assertion to the changed line; no test was run.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 `no-production-delta` prune | **shipped-as-specified, one false claim, edge gaps** | `globs ["**"]` plus `except`; the 2-arg `Disjoint` constructor is gone (callers all 3-arg); unknown suffixes, Gradle and Kotlin scripts and `.mvn/maven.config` keep the step. The landing says "build scripts keep the step": `pom.xml`, `package.json`, `pyproject.toml`, `Dockerfile` and `Containerfile` are in the `except` list (re-read) and PRUNE it, as ADR 034 and `CompositionRuleEvaluatorTest.realizedFootprintWithBuildFileControl` themselves state; only the landing's sentence is wrong |
| D2 landing-step order | shipped-as-specified | `withLandingStepPrune` prunes the unbound landing step only when both paired steps are present; `FinalizeStepOrderTest` covers the three variants, the unpaired roster and the ORDER_UNIQUE control; "the control already held at base" is plausible (the validator pre-existed), not run |
| D3 opt-in mutation step | **shipped-partial: value logic only, wiring built nowhere, defects** | the state logic, `startRequest`, the finding record (`source: mutation`, nullable `finding_type`), the rendering and the double-based start test exist; `MutationStep.FindingFiler` is a seam of the lane's own, not `FindingLedger.append(ScopeTransaction, Finding, Instant)`; the derivation of changed members, the result parser, the binding and the caller exist nowhere and no register row names them (the existing row names the PIT template, unit texts and the `PrimitiveJobs` mapping only); `FindingSchemaParityTest` is unmodified but generic and would fail on a one-sided change |
| D4 `StartRequest` arguments | shipped-as-specified | `@Singular` builder, unmodifiable map, null maps refused; `requestArguments` and `argumentsReachResolve` assert the behaviour; "not red at base" is true (compile failure); the grammar is permissive (below) |
| D5 generic-catch audit | **shipped with one regression and one wrong ADR row** | the two `AuditSink.append` sites narrowed (a regression, below); settle in `finally`; `StageRunner.suppress` guard correct and tested; `IsolationStage` stays NECESSARY with a narrowing test; the `CLAUDE.md` diff is exactly the two-line bullet removal and the `.opencode` mirror is the same removal plus the source sha line; ADR 035: 22 of 23 table rows, all 5 class (b) rows and the ten `SubprocessJobRunner` rows equal the code, `JobSettlement.java:229` does not |
| D6 linked-base fix and register rows | shipped-as-specified | `linkBelow` no longer treats the base as a link; `removesThroughASymbolicLinkBase` fails on the old code; removal never follows a link (`walkFileTree` without `FOLLOW_LINKS`); the three `plan-marshall-mcp` rows exist |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 76 files, six deliverables.
- **Verdict:** layer 1 findings (minors); layer 2 findings (3 majors, minors); layer 3 findings (1 major, minors); 0 blockers.

### Layer 1 — Specified

The premises hold, with one gap: ADR 034 decision 3 rests on "every path matches `**`", but `**` compiles to `.*` without `Pattern.DOTALL` (`CompositionRule.java:201`), so a realized path with a line terminator is not matched and does not block the prune (fail-open in a rule built to fail closed; rare input,
reasoned from the regex semantics, not run). The specification does not define "production source" (`02-planning-lanes`), so the `except` list is the ADR's choice.

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| ADR 035 row `JobSettlement.java:229 run`: line 229 is a closing brace, the catch is at `:256` (re-read; the row was stale at base too), and it cites `JobSettlementTest.ReplacementSteps.runtimeFaultReplacementStopsTheSettlement`, which does not exist (the real test is `runtimeFaultReplacementStillReleasesSlot`, `JobSettlementTest.java:642`). The Done-when "every named line re-derived and agrees with the code" is refuted for this row; the PLAN-CL-94 landing placed that drift here | checked, **refutes (major)** — **placed** (CL-96 D1(d)) |
| the mutation wiring (changed-member derivation from document symbols and the diff, the PIT output parser, the binding of `FindingFiler` to `FindingLedger.append`, the caller of `decide`/`start`/`complete`) is built nowhere and registered nowhere; the ids `build.mutation` and `finalize.mutation` and the comma-joined `classes` argument have no specification anchor; the source cell of the register rows still reads "staged PLAN-CL-52" | checked, **refutes** — **placed** (CL-96 D3(d)(e)) |
| `Result.blocking()` and `sweepFailed()` are constants returning false: the assertions on them (`MutationStepTest:163-224`) cannot fail; the real non-blocking properties (`finding.blocking=false`, no filing on a failed run) are tested | checked, **tests that cannot fail** — **placed** (CL-96 D3(c)) |
| the `try { auditSurvivors } finally { settleEnded }` at `SubprocessJobRunner.java:1651` and `:1874` is not exercised through `terminateAndSettle` or `supervise` with a throwing sink: removing the `finally` fails no test | checked, **refutes "settles in finally" as evidenced** — **placed** (CL-96 D1(c)) |
| the IsolationStage production code gained a test-only `Runnable afterLaunches` overload and a widened package-private `prepare`; the landing says only "preparation hook" | checked, minor, partly reported — **placed** (CL-96 D4(e)) |
| the 13 Javadoc-only edits of undeclared production files (`LockManager`, `SettlementStep`, `GitMetadataChangeSink`, `ProcessGroupSignals`, `ItemWorktrees`, `StageJob`, `EnrolmentCheck`, `GradingHarness`, …) are not pre-commit rewrites or merged main but D5 "port contract corrections" that make the NECESSARY verdicts true by contract text; the same rule was not applied to `AuditSink` (below) | checked, minor (a verdict by decree, inconsistent) — **placed** (CL-96 D1(d)) |
| the landing sentence "unknown suffixes and build scripts keep the step" | checked, **refutes (false claim)** — **placed** (CL-96 D4(b)(f)) |
| `PM-WATCH-DSL-21`'s coverage text moved from Guard into Hazard; `Disjoint`'s compact-constructor Javadoc says "refuses a missing component" but only `List.copyOf` throws | checked, minor — **placed** (CL-96 D4(f)) |
| failing-at-base run ids, the 5 green logs, Sonar, CI | not_shown_by_reading |

### Layer 3 — Correct

| Defect | File:line (re-read at the merge) | Effect | Severity |
|--------|----------------------------------|--------|----------|
| the audit append catch narrowed to `UncheckedIOException \| StoreRefusal` | `SubprocessJobRunner.java:2231` (re-read), `AuditLogSink.append` (opens `lockManager.openTransaction()` and acquires the audit lock; `LockManager.openTransaction` Javadoc: "an implementation may fail with any runtime exception", a text this same PR wrote) | a lock fault now escapes `reportChange` before the WARN, the `GitMetadataChangeSink` call and `raiseGitMetadataChanged` (the integrity breach to every plan); callers `verifyWorkerEnd` and `settleRefused` abort, and a `Refused` result is lost; the old code logged and continued. ADR 035 reasons the verdict LAZY from `AuditSink`'s Javadoc alone and contradicts its own NECESSARY rows for `:2029` and `:2289` that call `LockManager` "any runtime exception"; the pinning test `undeclaredAuditFaultPropagatesFromChangeReport` asserts the regression as intended | **major** — **placed** (CL-96 D1(b); an operator decision is owed) |
| `finding_type: null` written on every finding record | `FindingCodec.java:168` (re-read: `writeNullableWire` for every finding); the old codec refuses an undeclared member; `FindingLedger` keeps a refused line as `Refused` and reads the last readable one | after a rollback or for an old reader every record written since the upgrade, not only mutation ones, is invisible and findings read stale or absent: it does NOT fail closed (silent loss), where the lane calls the in-place version-1 choice "incompatible rollback" | **major** — **placed** (CL-96 D2(b)(d)) |
| the class list is joined into one argument capped at 4096 printable ASCII characters | `MutationStep.java:159`, `:175`; `JobStarter.java:150` | a plan with 100 or more changed classes or one non-ASCII name makes `startRequest`/`start` throw `IllegalArgumentException` out of a step defined as non-blocking; a name containing `,` corrupts the list; no grammar is enforced; no test covers the cap | **major** — **placed** (CL-96 D3(b)) |
| a fault on one survivor stops the audit of the survivors after it | `SubprocessJobRunner.java:1748` | later survivors get no security audit record (the old code logged each and continued); the test uses one survivor | minor — **placed** (CL-96 D1(c)) |
| `finding_type` is tied to nothing | `Finding.java:198`; schema `finding_type` has no `allOf` rule | a `source: mutation` finding without a type, or a `code_review` finding typed `surviving_mutant`, passes the constructor, the codec and the schema; `MutationStep`-built findings (no file path, rule id or head) are never run through the codec or schema in a test | minor — **placed** (CL-96 D2(c)) |
| `SurvivingMutantsSection.render` ignores the run status | `SurvivingMutantsSection.java:37` | a failed or indeterminate run with derived members renders the same empty output as a fully killed run ("never reported clean" is not applied) | minor — **placed** (CL-96 D3(c)) |
| `**` compiled without `DOTALL` | `CompositionRule.java:194-212` | see Layer 1 | minor — **placed** (CL-96 D4(c)) |
| the `except` globs `**/test/**`, `test/**`, `tests/**`, `*Test.java`, `*IT.java` match any path with such a segment or name | `composition-rules.json:122ff` | over-prune of a production file such as `src/main/java/x/test/Foo.java` (skips only a non-blocking step) | minor — **placed** (CL-96 D4(d)) |
| `IsolationStage` catches `RuntimeException` only | `IsolationStage.java:226` | an `Error` in the body leaves decoys in the operator's home; a `placement.close()` failure still replaces the primary fault (the ADR calls this pre-existing) | minor — **placed** (CL-96 D4(e)) |
| the argument grammar of `StartRequest` is permissive | `JobStarter.java:110` | name `^[a-z][a-z0-9_]{0,31}$`, value printable ASCII 1 to 4096; no injection guard beyond that (safety rests on the owed `PrimitiveJobs` mapping using argv, not a shell: not shown by reading); no boundary tests; the ASCII rule would refuse the non-ASCII worktree path `PLAN-CL-83` plans to pass | minor — **placed** (CL-96 D3(d)) |
| mutation findings carry the class only in the summary (`file_path`, `rule_id`, `domain` null) | `MutationStep.java:750` | two mutants of different classes at one line could look like duplicates to triage; whether they enter triage is not shown by reading | not shown by reading |
| `killedCount` subtracts timed-out mutants from the killed figure | `MutationStep.java:590` | right only if the tool's killed figure includes them (PIT's convention, stated in `MutationRun`'s Javadoc); no parser exists | not shown by reading — **placed** (CL-96 D3(c), pin the convention) |

Checked, no defect: `withLandingStepPrune` before `InstancePruner` (no duplicate entry); the two-arg `Disjoint` constructor removal; `StageRunner.suppress` guards `primary != secondary` and its test fails without the guard; `JobPrivateDirectories` removal never follows a link and no loop or escape path exists (a TOCTOU swap of `run/` between check and walk needs write access inside the base and is not shown by reading);
the site count (24 at the start, 26 kept in all) matches a content search of `pm-*/src/main`; no assertion was removed or relaxed.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components (`StartRequest`, `ChangedMember`, `MethodRun`, `NotMutated`, `MutationRun`, `Result`), none below | conforms | leaf |
| Optional for absence; `@UtilityClass`; `package-info` (no new package); EasyMock only; generators; no new `LogRecord` (reuses `WARN.GIT_METADATA_CHANGE_NOT_REPORTED`, `JOB_DESCENDANT_AUDIT_FAILED`); no hand-written equals; no pom change | conforms | leaf |
| no backward-compatibility shim pre-1.0 | conforms | the 2-arg `Disjoint` constructor removed; `StartRequest` has no shim; the schema changes in place |
| assertion messages of 20 to 60 characters | not shown by reading | sampled in range; scan test guards the rest |
| Javadoc accuracy; specification, ADR and guide state what is built; Traceability row | minor | the `Disjoint` Javadoc, the `MutationStep` "comma-separated" without a grammar guard, the wrong ADR 035 row, the `PM-WATCH-DSL-21` misplacement |
| a rewrite of a file that is not this plan's goes in its own commit | conforms in the merge | the undeclared files are D5 contract corrections, not rewrites |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The duplicate coverage of the D2 control, the `FindingSchemaParityTest` being generic, the `OnboardingEntries`-follows-base characterisation test that does not fail at base, the `StageJob` text that records `endObserved()` may mask a primary failure without guarding it, and the harmless double bound of a refusal are kept in this record.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. Self-review three rounds with the cap reached while the defects above passed it; CodeRabbit required, 12 inline threads plus architecture findings handled across four heads, three maintainability notes answered with reasons; Sonar found 21 issues at the first head, all fixed; Sourcery refused (over the 150,000-character limit). Two server restarts interrupted waits and the commands were rerun to green. Two disclosed shell `grep` deviations and one read-only `gh run list`.

## Routing and Merge Behavior

`review-gate`: 0 threads, 0 body findings, `merge_allowed` true. `pr_state: merged`, `merge_commit_sha: 2f18acb70…`.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1038`; `landing` `landings/PLAN-CL-52.md`; `plan_marshall_plan_id` `rb-cl-52-finalize-prune-and-step-order`
- [x] the four majors, the false claims and the minors placed in the new staged plan PLAN-CL-96 (4 deliverables) on the operator's answer "Create PLAN-CL-96" of 2026-12-17
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-96 carries every placed item; its one owed decision (restore the broad catch at the two audit sites or map lock faults in `AuditLogSink`) is in the anchor's OPERATOR DECISIONS block. The `finalize-prune-and-land-files` package stays `blocked` on the owed `default:land-files` work (accurate). Owed outside (`plan-marshall-mcp`): the canonical PIT template, `default:land-files`, the unit texts, the `PrimitiveJobs` argument mapping and the three assembly wiring rows.
