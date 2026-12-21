# Landing Analysis: PLAN-CL-41 — Remediation units: policy runtime, call sites and the per-round record

epic: pm-mcp-core-closure
workstream: WS-07
pr: #1139 (merged by the merge queue as 874ed1c038944ed58971e4dd60546ad3fb9fc917, 2026-12-21)

> Landing record for PLAN-CL-41, a runbook-lane run (sender `rb-cl-41-remediation-units`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1139 merged: 69 files, 4,525 insertions, 217 deletions. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane). Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:clear`; lane: `deliverables_done=6` of 6, Sonar 0 open new issues, one review body finding handled.
- The gate's import-order rewrite went into its own PR (#1144, "apply the pre-commit rewrites to files outside PLAN-CL-38"), so for the first time the whole merge is substantive.
- The leaf read git only (no build, no test run); the cited run logs, CI, Sonar and coverage were not verified. The orchestrator re-read M1, M3, M5, M7 and M9 at the merge; M2, M4, M6, M8 and M10 are the leaf's reading.

## Surface delta (declared 51, realized 69)

Declared and not realized (six), all explained: `doc/log-messages/pm-workflow.adoc` (no LogRecord added), `state-catalogue/08` and `timeouts/01` (read-only in the spec; the declined/cancelled waiver-wait row is already at `:134`), `FailureEnvelope.java` (read only), the ADR placeholder `NNN` (numbered `workflow-engine/031`), `AdditionalRulesTest` (dropped; no gap shown). Added and explained: ADRs `workflow-engine/032` and `033`, `workflow-screening/001`, `workflow-verify/052` and `053`, `core-store/140`, the screening developer page, the schema parity test, three builder and contract test updates, the `CheckResult` builder exception, fixture counts, three `.pmwf` unit fixtures. Added and **not** explained: `pm-workflow/src/test/resources/hand-written-doubles.txt:66` (M9).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 policy types, outcome admission, waiver-wait entry | partial | types, outcome admission, the declined/cancelled and `waiver_wait_seconds` removal done; the per-class action table is not enforced by the verifier (M5) |
| D2 evidence gathering, screening, base routing | partial | five gatherings, screening and base routing built; envelope kinds are off-schema (M4), empty input resolves (M6), no owed row for the cache (M8); the lane says met |
| D3 offer, choice, conservative logic, decision-log port | partial (by form) | pure logic and the port exist; the primitives `check-budgets`, `offer-actions` and `conservative-*` are unbuilt, the choice has no offered set (M7, M8) |
| D4 call sites, effective ceiling, wait-region order, exhausted exits | shipped by form | some tests are tautological (minor 2); `PM-WATCH-DSL-31` was deleted with its guard not covered (M10) |
| D5 per-round record, codec, schema parity, renewal | shipped | the commit of an in-branch round can never be attached (M3) |
| D6 evidence binding of TEST_REPRODUCED | partial | the binding is to the finding and its fix round, not to the test (M1, M2); the lane says met |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `874ed1c03`; five majors re-read by the orchestrator.
- **Verdict:** **0 blockers, 10 majors, 8 minor groups.** The new classes have no `src/main` caller (the assembly's). Every traced test calls production code and could fail; the weak ones are M2, M5 and the tautologies. The lane reports `order: none` for all six deliverables and cites "failing base 820d9a5c" logs: for D2 to D5 a run at that base fails because the new classes do not exist, which shows nothing about behaviour (the known unmeetable `820d9a5c` pin awaits the operator).

### Majors

- **M1 (layer 3, cause in layer 1) the D6 binding is cosmetic for the test (re-read).** `SecurityCalibration.java:280-289`: the finding is tied to a fix round with a non-null `fixCommit`, but `reproducedTest` is still the model-named string matched against `failedTests`; `RoundRecord` (`WorkflowStatus.java:727`) has no test member, and the spec Done-when assumes one. A model can copy any failing test name for a finding a round carried. No round carries a finding at filing, so `TEST_REPRODUCED` is unreachable then (ADR `workflow-verify/053` admits it).
- **M2 (layer 2)** `SecurityCalibrationTest.java` (`:84-95`, `:175-200`): the helper always supplies a matching round with a commit; only removing the whole `bound` clause fails a test. Reducing it to `!rounds.isEmpty()`, or dropping the commit or finding-id test, fails none.
- **M3 (layer 2, re-read)** `LoopBackBudget.java:222-246`, `:291-307`: a round is appended at the charge and the record is append-only; in-branch fixes are charged before `commit-fix` (spec item 9), so `fixCommit` is null and nothing attaches it. The M1 binding and the PLAN-CL-58 history are unsatisfiable for in-branch rounds.
- **M4 (layer 3, with a spec and schema disagreement)** `EvidenceGathering.java:350,390,395,418,430,436,462,499`: kinds outside the closed per-class set of `failure-envelope.schema.json:14` (`timed_out`, which the schema says is never a kind, `gate_failed`, `findings`, `not_wired`, `refused_hard`, free-text finding kinds, the merge-conflict and qgate no-verdict kinds); `FailureEnvelope` validates the kind for BUILD only; the fingerprint includes the kind (`:551`), so base-verdict matching (`BaseVerdict.shows`, `:133`) breaks against any schema-following producer.
- **M5 (layer 2, re-read)** `RemediationInvariants.java:262-272`: actions are checked only against the bindable set and the default unit's list; the per-class table (`RemediationAction.admittedBy`) is used only at `RemediationCallSites.java:197`. `remediation-qgate-findings.pmwf` declares `retry|fix|loop_back` although the class admits `fix` and `request_waiver`, and passes; `RemediationPolicyContractTest.java:137-148` is refused because `request_waiver` is unbindable for every unit.
- **M6 (layer 3)** `EvidenceGathering.java:322-329`, `:526-527`, `:457-459`, `:388-399`: an empty `CheckResults` gives no envelope and routes RESOLVED; `rebaseClean=true` wins over a non-empty conflicts list; analysis with no conditions or findings resolves.
- **M7 (layer 3, re-read)** `RemediationChoice.java:123-136`: `validate` takes no offered set, so a spent, unbound or not-offered action is Accepted when its detail text is valid; `artifactUnchanged` is a plain boolean, so an indeterminate comparison reads as changed; nothing in the repo checks the choice against the offered set.
- **M8 (layer 2)** no `src/main` caller for `RemediationChoice`, `RemediationCallSites`, `ScreeningVerdicts`, `RemediationOffer.decide/conservative/appendChoose`, `LoopBackBudget.policyFix/policyLoopBack` or the new `calibrate` signature; `doc/plans/owed-outside.adoc` (`:26-37`) has rows only for the gather jobs, the unit texts and the `DecisionLog` wiring; the row near `:1313` says `LoopBackBudget` "writes the record in the charging transaction" but nothing charges; the primitives `remediation.check-budgets`, `offer-actions` and `conservative-*` are unbuilt.
- **M9 (conformance, re-read)** `hand-written-doubles.txt:66` adds `InvariantFixtures#MergeDecisionOutcome#1`; the debt may only fall and a new double needs ADR 026 amended; ADR 026 is not in the diff.
- **M10 (layer 2)** `PM-WATCH-DSL-31` was deleted although its guard (check-budgets with no action settling `exhausted`, every remediation unit, a matched control) is not covered; the plan has only three fixture-unit verifier mutations. The DSL-35 deletion and the DSL-30 and PHASE-13 remainders are fine.

**Placement (operator's standing leftover rule):** M1 to M3 are **PLAN-CL-85 deliverable 7** (the round binding), M5, M7 and the choice and verifier rules are **PLAN-CL-85 deliverable 8** (CL-85 now at 8, the cap for additions); M4 and M6 are **PLAN-CL-88 deliverable 5**, M8 to M10 are **PLAN-CL-88 deliverable 6** (CL-88 now at 6).

### Minors (kept in the record)

1. **Spec:** "Five deliverables" lists six; the spec's gloss of R10 ("tests fail first") differs from the standing rule R10 ("Specifications can be test input"); item 5 names two ceiling sources where the code and the Call Sites section have three; "Pending" in the spec against `waiverPendingOrDeclined` (`RemediationOffer.java:235`).
2. **Tautological tests:** `RemediationCallSitesTest.java:96-107` (the CALL_ARGUMENT source is always true) and `:193-196` (hard-coded rule value 0, hand-built spent counter, constant exit compare).
3. **Untested refuse branches:** `conservative` with a spent or absent retry counter, an offer with a bound action lacking a counter, a choice with a null action or a loop-back summary, and the rounds codec negatives (unknown member in a round, malformed round, missing `fix_commit`); the backward read is covered only incidentally by the DOCUMENT fixture (`WorkflowStatusCodecTest.java:106`).
4. **Round integrity:** no monotonic, duplicate or `rounds <= fix_used` check (`WorkflowStatusCodec.java:1358-1379`).
5. **Budget cap at the charge seam:** `policyFix`, `policyRetry` and `policyLoopBack` take any non-negative budget (`LoopBackBudget.java:222,291,342`); `effectiveCeiling` takes `hardLimit` as a public parameter; `HARD_LIMIT` duplicates `RemediationInvariants.BUDGET_CAP`.
6. **`ScreeningVerdicts`** is an in-memory, non-thread-safe, non-persisted cache.
7. **External text in the envelope:** review and analysis text enters `FailureEnvelope.message` (`EvidenceGathering.java:396,436-438`) unlinked from the withheld flag; whether the assembly uses it is not shown by reading.
8. **Leftovers:** `exhausted_wait` remains in the fixtures and `TestPrimitives`; `CompiledInvariantsTest.java:1109` still binds `waiver_wait_seconds`; `new RoundRecord(1, ...)` is built and discarded (`LoopBackBudget.java:227,297`; in PLAN-CL-85 D7(d)); a refused `fix_unchanged` returns Granted even with a spent budget (`:298`); two `RoundRecord` types exist (pm-core spi and `WorkflowStatus`).

Not verified by the leaf: build and test results and the cited logs; Sonar and coverage; whether any test fails at `820d9a5c`; `Mutation.apply` anchor uniqueness; `StrictJson.stringList` null-element handling; ADRs 031 to 033 and the developer docs beyond headings; the PLAN-CL-96 D6 leftover consistency; whether `FailureFingerprint` treats `kind` as closed.
