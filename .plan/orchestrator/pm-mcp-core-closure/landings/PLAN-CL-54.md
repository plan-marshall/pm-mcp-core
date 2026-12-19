# PLAN-CL-54 landing — the finalize pipeline records: verdict currency, step records, the composite wait matrix, the `full` verb remedy

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1083

PR #1083, merge commit `2c640a065` (squash through the merge queue, 2026-12-19T08:43:13Z). Lane plan id: `rb-cl-54-finalize-pipeline-records`. Six deliverables, all reported met (`deliverables_done=6` of 6). Review gate re-read: it matches the lane (0 body findings, `merge_allowed: true`, every review predates the merge). Sonar `sonar_open_new_issues=0` per the lane.

Analysis: one read-only level-3 leaf over the merge (67 reads, no build), then the orchestrator re-read the skip-basis writers at `2c640a065`. The surface diff is 46 files. Lane telemetry: harness opencode, model `deepseek-v4.1-flash/high`, `total_tokens` and `plugin_version` `unknown` (the R09 watch).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 verdict currency and anchor | **shipped as a library, one clause not built** | six verdicts, the four scopes, the anchor refusal; `skip_basis` is produced by the evaluator but written nowhere (F1) |
| D2 step records, firings, completeness | **shipped as a library, two clauses not built** | "unsettled outcome emits no completion" is reachable only through a package-private method (F3); "a firing of an earlier remediation round counts as missing" has no code and no test (F4) |
| D3 composite wait matrix | **shipped** | rows, order, the per-bot table and the budget match the spec |
| D4 `full` verb remedy and title bound | **shipped** | a bot without a `full` verb resolves `Refused(no_unreviewed_commit)`; the title bound is met by form (schema `maxLength` 72) |
| D5 landing message | **shipped as a library** | facts take the diff summary and the recorded title; the submit goes through `InputValidator.validateText(CommitMessage)` |
| D6 catalogue guards and first caller | **shipped** | implementation-equals-registry test and schema parity test; EXT-45 and EXT-47 restored; PM-WATCH-PHASE-62 deleted too early (F1) |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf, 46 files, six deliverables.
- **Verdict:** layer 1 holds except one clause and two partials; layer 2 finds nothing wired; layer 3 has one major and minors. 0 blockers.

### Layer 1 — Specified

- **F1 (major):** "a `skip_basis` record is written for every decision" is not built. `VerdictCurrencyEvaluator.SkipBasis` (an enum verdict) and `StepRecord.SkipBasis` (a string verdict) are two parallel types with no converter, and no code writes `StepRecord.skipBasis` from a `Decision` (re-read at `2c640a065`: the only writers of `StepRecord.skipBasis` are the codec's read and write). The package-info, ADR 009, Traceability ("every-decision skip_basis") and the deleted PM-WATCH-PHASE-62 guard say it is.
- **F3, F4 (minor):** the two unbuilt D2 clauses above.
- **F15 (info):** the evaluator is named `StepCompletion`; the specification and PLAN-CL-55 call it `PhaseExitCompleteness`, so CL-55 must call `StepCompletion.shared().evaluatePosition(...)` or the name must be reconciled.

### Layer 2 — Implemented

No production caller of `VerdictCurrencyEvaluator`, `StepCompletion`, `CompositeWaitEvaluator`, `ReviewBotRemedy` or `LandingMessage`; the wiring is owed to plan-marshall-mcp and PLAN-CL-55. `ReviewBotRemedy` is the first production caller of `ReviewBotCatalogue.require`.

### Layer 3 — Correct

- **F2 (minor):** the hand-written closed sets and patterns of `StepRecord` and `Firing` have no parity test against `status.schema.json` `steps.*`; the 40|64 hex head pattern is copied in four classes.
- **F5 (minor, tests that cannot fail):** `Refused.slotValue()` always returns empty; `assertSame(StepCompletion.shared(), StepCompletion.shared())` is a tautology that PHASE-79's Remaining text cites as coverage; `everyBotStateIsMapped` cannot fail at run time; `matrixIsTotal`'s oracle retypes the production switch.
- **F6 (minor):** `normalizeHistoricalAnchor` tolerates a shape no writer produced (a compatibility tolerance in a pre-1.0 repository).
- **F7 (minor):** `open_ended` with a replaying rebase, equal heads with `rebase=true` and mixed neutral and non-neutral paths are untested.
- **F8 (minor):** the codec's read-side strictness for `steps` is claimed by ADR 130 and not tested.
- **F9 (minor):** the D6 red evidence is compile-only.
- **Infos (F10 to F14, R13):** the 64/65-character test does not isolate length; `watch_restarts` is "plan scopes only" in the schema but not refused elsewhere; `passedCi` routes unknown statuses by pass-through; an undocumented class-level `@SuppressWarnings`; the Co-Authored-By test has no positive control. `format_version` stays 1; the head patterns widen from 40 to 40|64 hex; an old status with a non-schema `steps` would now be refused (ADR 130).

### Shape for staged plans

`WorkflowStatus` gained two trailing components, `Map<String,StepRecord> steps` and `long watchRestarts`; every direct constructor call needs two more arguments, and a later component must be appended after `watchRestarts` (affects PLAN-CL-41 and PLAN-CL-42). In `WorkflowStatusCodec`, `steps` and `watch_restarts` moved from retained to typed (`TYPED_MEMBERS`), `readDocument` has an extra branch (`:835-840`) and `writeMember` an early return (`:306-318`), so the line numbers cited by CL-42's spec are stale and a new typed member goes into `MEMBERS`, `TYPED_MEMBERS` and the inner switch. The `retainedVerbatim` expectation in `WorkflowStatusCodecTest` changed from `["main_sha","metadata","steps","facts"]` to `["main_sha","metadata","facts"]`.

### Surface

Undeclared files were all needed (`Firing.java`, `ReviewBotCatalogue.java`, `status.schema.json`, the digest pin and builder-contract tests, the generator, ADRs 009 to 012 and core-findings 008, spec 06 for the deleted watch link). No scope creep.

### Refuted lane claims

`CatalogueLoaderTest` is not in the diff, so it carries no D6 guard; "an issue fixed in the commit it is observed on" is inconsistent; the coverage run was reduced (`-Dsurefire.excludes=**/AsciidocLinkCheckerTest.java`); the pre-commit bullet is honestly reported as not met.

### Unchecked

Sonar, CI, the review-gate states beyond the re-read, the pre-commit rewrites, the two `AsciidocLinkCheckerTest` failures ("same at base"), the full text of the new ADRs and the generated-builder exceptions for `Input`, `Decision` and `BotObservation`.

### Placement

The major and the minors that can be built are carried by **PLAN-CL-55 deliverable 6** (a staged plan that consumes this plan's records, which depends on this plan).
