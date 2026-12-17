# PLAN-CL-02 landing — harness names in code

epic: pm-mcp-core-closure
workstream: WS-01
pr: #1034

PR #1034, merge commit `53ea718d3` (squash through the merge queue, 18:13:26Z). Lane plan id: `rb-cl-02-harness-names-in-code`. Five deliverables; the lane reports `deliverables_done=4` (D4 "not met as written on one conjunct").
Self-review `budget-exhausted` at the three-round limit, with the operator's answer "Continue and report" recorded by the lane. Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed` true, `all_handled`: matches the landing. Sonar: the landing says
0 open at `91474f3cc`, gate OK (new coverage 89.7%); the read is `undecidable` (merged PR), `analysis_revision` `91474f3cc`, the lane's revision: **not re-verified**. The message was `complete: false` (`total_tokens`, `plugin_version`), the R09 recurrence; every
build ran `in_process_fallback` (daemon unreachable, 42 builds).

The operator's choice for D5 ("Connect it to the bound") was asked twice by the lane (the first reply was a question on consequences) and is recorded here as given.

Analysis: one read-only level-3 leaf over the merge (no build; `git show`, `git diff`, `git grep` at the merge commit). The orchestrator re-read the merge facts (review gate, merge time, surface).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 refusal messages | shipped-as-specified | `ProfileValidator.java:1291` and `WorkerParameters.java:115,126` say harness; `headlessBlockRefusalWording`, `silenceGrace`, `ackInformational` assert the exact detail and fail on the old text (leaf); the base-failure run ids are the lane's, not shown by reading |
| D2 Javadoc and module document | shipped-as-specified | the sites the lane lists; `runtime-worker.adoc` formula; two hypotheses refuted by the lane (`HarnessVerification`, `ProbeCandidate`), though `HarnessVerification` was edited for the verb |
| D3 test names and package closure | shipped-as-specified | `git grep -i` for the five old phrases over `pm-core`, `pm-workflow`, `pm-runtime` `src` at the merge returns nothing (leaf); every remaining `host` means the machine, a host tool, a URL or `host:port`; the package file deleted, the README row `done`, no link to the deleted file |
| D4 renderer trace, table, reserved `{{`, bounded token | **shipped, one conjunct not met as written** | every refusal path is bounded (`refusal()`, `residualToken`, `unclosed`); the bound tests fail on the old code; `refusesALiteralOpeningBraces` pins existing behaviour (a `{{` was already refused) and cannot fail on the old code, which the Done-when allowed; seven antigravity/codex cells assert the shipped value, not the specification table — the lane's report is accurate, and the Done-when's own parenthetical accepts a pinned drift |
| D5 derived bound carries the rule | shipped-as-specified; **no production caller** | `ShapeBound` and `Derivation` require a `DescriptionShapeRule`; the constructor rejects two different rules; the three named tests can fail; `derive` has no production caller in this repository or the local sibling checkouts, and `check()` never reads the rule: the rule is carried and audited, not applied. The caller is owed to `plan-marshall-mcp` `worker-surface-tools` (ADR 025, Traceability). The ADR names "the eight largest lie over it" where the Done-when asked for the count |

Surface delta: 39 realized paths, 39 declared entries (several declared by short name), 9 undeclared (`RenderOutcome`, `HarnessProfileRendererRefusalTest`, `WorkerCalls`, `SupervisorCalls`, `doc/plans/owed-outside.adoc`, and four unrelated pre-commit rewrites below),
9 declared and not touched (short-name entries and read-only premises). The lane named the additions (R19).

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 39 files, five deliverables.
- **Verdict:** layer 1 clean; layer 2 findings (stale register row, a pin that blocks a fix, false landing claims); layer 3 findings (one minor); 0 blockers, 0 majors.

### Layer 1 — Specified

Clean. The old `worker host` text sat at the sites the spec named; the D5 premise held (no type referred to `DescriptionShapeRule` at `62aaa8838`); exactly seven antigravity/codex cells drift from the provisional placeholders table, as the lane counts.

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| the register row "The harness renames" (`owed-outside.adoc:321`) still names the staged PLAN-CL-02 and the file-less package as waiting, although the package is done | checked, refutes — **placed** (CL-95 D6 (1)) |
| the seven-cell drift row sits at `owed-outside.adoc:1117-1121`, not `:1099-1103` as the landing cites; it says "either the shipped tools or the provisional table is corrected there", but the provisional table is `02-placeholders.adoc` in THIS repository, so the table's correction is not the clients' to make; it gives the waiting package as none and does not call the clients' fix and this repository's re-pin one pair | checked, refutes — **placed** (CL-95 D6 (2)) |
| the drift pin (`HarnessProfileRendererTest.java:112-167`) blocks the fix without saying so: `ShippedProfiles` reads the `pm-api` SNAPSHOT, so the clients' correcting merge turns this repository's main red with "the known drift holds: <member>", and the message and comments do not say the pin is to be updated; the guide (`core-profile.adoc:707`) does not either | checked, refutes — **placed** (CL-95 D6 (3)) |
| the landing says the gate rewrites were "committed separately"; true on the branch, but the squash carries four unrelated files (`BaselineRedRow.java:129`, `ChangeLedgerRowStep.java:233,384`, `UncoveredChangesTest.java:263`, `ChangeLedgerRowStepTest.java:181,378`), all behaviour-neutral by reading | checked, refutes the separation claim (squash makes it invisible); kept in the record |
| the landing's D2 criterion "src/main non-comment changes in D1–D3 are only the two refusal message strings" is not exact: the `BaselineRedRow` and `ChangeLedgerRowStep` rewrites are also in `src/main` (neutral) | checked, refutes (a false claim); kept in the record |
| ADR `core-profile/025:51` names "the eight largest (501 to 721 bytes)" where D5 asked for the count; the source lists only the top eight, so the count is at least eight | checked, minor — **placed** (CL-95 D6 (5)) |
| `refusesALiteralOpeningBraces` pins existing behaviour (cannot fail on old code); `}}` alone has no test; the duplicate `aDerivedBoundCarriesTheNamingRule` and the literal distribution at `DescriptionShapeRuleTest.java:84` | checked, info |
| no assertion was removed or relaxed: the claude and opencode column tests were replaced by a strictly stronger helper (`ToolPlaceholder.values()`, each member in exactly one map); other test edits are display names and messages | checked, confirms the landing |
| failing-at-base runs, Sonar, CI, the pre-commit runs | not_shown_by_reading |

### Layer 3 — Correct

| Defect | File:line | Effect | Severity |
|--------|-----------|--------|----------|
| the surrogate-pair guard of the 256-unit bound has no test; the bound is UTF-16 units while the Javadoc and the guide say "characters" | `HarnessProfileRenderer.java:164` (guard correct by reading, cannot read out of bounds) | a regression in the guard would split a pair unnoticed | minor — **placed** (CL-95 D6 (4)) |
| a resolved value ending in `{` next to a literal `{` forms `{{` and is refused as `residual_placeholder` | `HarnessProfileRenderer.java:143` | fail-closed, not triggered by a shipped profile | info |

Checked, no defect: every refusal path bounded; an empty `{{}}` token refused `unknown_placeholder`; `nested_token`/`unclosed` for stray braces; `member_absent`; no overflow or empty case in `derive` (`SurfaceDistribution` refuses count under 1; the multiplication is clamped to `Integer.MAX_VALUE`; no inverted range); the mismatch guard (`shape.rule().equals(derivation.rule())`), though its message states the invariant instead of the failure.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components (`Derivation` went 3 to 4 and gained it); Optional/`@Nullable`; `@UtilityClass`; assertion messages 20 to 60 (35 to 56 measured); generators; no new test double; LogAsserts; Javadoc | conforms | leaf |
| no backward-compatibility shim pre-1.0 (the `derive`/`ShapeBound`/`Derivation` API break) | conforms | no overload; no consumer in the local sibling checkouts |
| a rewrite of a file that is not this plan's goes in its own commit | not met in the merge: the squash carries four unrelated files (neutral) | |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The squash carrying the gate rewrites, the inexact D2 criterion claim, the duplicate coverage test, the literal distribution, the one-sided `}}` test, the partial verb consistency (`hosts` at `HarnessProfileRenderer.java:34` in an excepted file) and the guard message that states the invariant stay in this record.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. Self-review three rounds, the third at the limit. CodeRabbit required (quota-limited, three 90-minute waits), one inline minor fixed, one architecture observation answered; Sourcery refused (quota). A server restart interrupted a pre-commit run and one operator question
(re-asked, never treated as answered). Two load-induced unrelated test flakes passed on retry.

## Routing and Merge Behavior

`review-gate`: 0 threads, 0 body findings, `merge_allowed` true. `pr_state: merged`, `merge_commit_sha: 53ea718d3…`.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1034`; `landing` `landings/PLAN-CL-02.md`; `plan_marshall_plan_id` `rb-cl-02-harness-names-in-code`
- [x] the register rows, the drift pin's message, the surrogate test and the ADR count placed in PLAN-CL-95 as D6 (now 6 deliverables; `owed-outside.adoc` is the shared location of its deliverable 5)
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-95 deliverable 6 carries the register and pin items. Owed outside: the seven `pm-api` cells (pm-mcp-clients), and the caller of `SurfaceBound.derive` with a loaded `DescriptionShapeRule` (`plan-marshall-mcp` `worker-surface-tools`).
