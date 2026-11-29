# Landing Analysis: PLAN-V2-194 — a failed or verdict-less judge check refuses the grading with `judge_unfit`

epic: pm-mcp-core-m2-m4-v2
workstream: WS-05
pr: #658 (https://github.com/plan-marshall/pm-mcp-core/pull/658), merge `b46b9ed5` (squash through the merge queue; 20 files, +421/-95), analysed on the forty-eighth run, 2026-11-29

> Landing record. Source: the plan's inbox message `rb-v2-194-judge-check-refuses-grading-001` (landing-facts present, `merge_state=merged`, `complete: false` for tokens and plugin version, both `unknown`; `self-review: budget-exhausted` with every finding fixed; no candidate lesson), read against git by one read-only leaf (`execution-context-level-3`, R21) that was given the spec and the message as data and ran no build. The orchestrator re-read at the line: `JudgeCheck.java:93-109` and `:236-246` (the duplicated predicates), `RoleGrader.java:176-210` (the refusal and the write), `GraderFixtures.java:420` and a repository-wide search for `followsReference()` (only the definition), the squash's file list (two `pm-runtime` files), and `core-role.adoc:333-336`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the record: `failed` can no longer be written | shipped as specified | `qualification-record.schema.json:41` enum `["passed"]`; `QualificationRecord.java:263-267` `JudgeCheckResult` has `PASSED` only; `QualificationRecordCodecTest.java:71-87` refuses a stored `failed` naming the member; the parity test the spec names does not exist, the enum parity is `QualificationSchemaParityTest.java:233-235` |
| D2 the refusal | shipped as specified; the reason code `judge_unfit` is reused for the verdict-less case | `GradingOutcome.java:73-74`; `RoleGrader.java:178-196`: a current non-passing record refuses, an absent or stale one is measured, no `judge/` item gives `Checked(null)`; the operator's decision of 2026-11-28 (the caller reruns the check, no inline rerun) is implemented |
| D3 documents | partly | `core-role.adoc:237-244`, `workflow-model.adoc:105-110`, ADR `core-role/008`, the Traceability row and the watch text are updated; `core-role.adoc:333-336` "See also" lists ADR 001-004 only; ADR `core-role/004` still describes the earlier "records the result instead of refusing" state |

## Three-Layer Analysis

### Layer 1 — Specified

All three deliverables hold. The specification fixes no actor for the verdict-less case: `model-work/01:364,368` says the grading "refuses it until the check is run again" and names neither who runs it nor a distinct code; `:370` says both clients show the oracle, blind and baseline figures beside the recorded result, but a refused grading leaves no record (the figures reach a client only through `Refused.detail`, and only for the failed case, `RoleGrader.java:204-206`). The plan's claim "operator or a new call reruns it" is labelled corroborated and the specification text does not show it. Plan size: "about 14 files" against 17 (epic.md) against 20 merged.

### Layer 2 — Implemented

20 files. Undeclared surface: `JudgeCheck.java` (`hasVerdict`/`current`), `JudgeChecks.java`, `GraderFixtures.java`, `PlantedCnItemTest.java` and `doc/implementation-watch/model-work.adoc` are follow-ons of D2 and D3; `WorkerActivityPump.java:132-171` and `SupervisionPassTest.java:201,1188` of `pm-runtime` are pure re-indentation by the pre-commit gate, in the same pull request (the lane's self-review D10, rejected). The evidence order is `test-first` for Done-when 2 and 3 and `mutation-after` for Done-when 1, the central one (the base tree could not be built, `executor_in_worktree: absent`). The Done-when's `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` runs are not reported.

### Layer 3 — Correct

No major finding.

| Defect | File:line | Reading | Effect | Severity |
|--------|-----------|---------|--------|----------|
| L3-1 | `JudgeCheck.java:93-109` against `:238-244` | **re-read:** `Record.current(digest, corpusRevision)` and `Record.hasVerdict()` duplicate the reasons `stale_digest`, `stale_corpus`, `unscored` of `Verdict.of`; no equivalence test and no direct test of `current()` | a new staleness reason in `Verdict.of` leaves `current()` true and the grading refuses permanently with "the judge check failed" instead of re-measuring | minor |
| L3-2 | `GraderFixtures.java:420-423` | **re-read:** `Judge.followsReference()` has no caller (`git grep 'followsReference()'` finds only the definition); the `FOLLOWS_REFERENCE` constant itself is used (the `score` default, `:412`) | dead test code | minor |
| L3-3 | `RoleGrader.java:191-195` | **re-read:** a freshly measured verdict-less record (a judge task that closed `lost`) is written by `judgeChecks.write` and so becomes permanent for the digest and corpus until the judge configuration or corpus changes; before 194 it was re-measured; the measured verdict-less path is untested (the stored one is, `RoleGraderTest:248-270`) | a transient fault turns sticky; follows the operator decision but the persistence step is a design choice the ADR does not name | minor |
| L3-4 | `JudgeCheckStore` | the judge-check record is project-set wide, one file: a non-passing current record blocks the grading of every role of the set; neither the specification nor ADR 008 says so | an undocumented reach | minor |
| L3-5 | `QualificationValueTest.java:80-84` | loops over a single-valued enum | a trivial round trip, not a control | minor |
| L3-6 | `JudgeCheck.java:108` | `corpusRevision().equals(corpusRevision)` compares the accessor with the same-named parameter | correct, easy to misread | info |
| L3-7 | `GradingOffer` | has no reference to the judge check: the operator consents to a grading that may be refused at once | pre-existing | info |
| L3-8 | the stuck state | **re-read:** nothing in this repository can make a current non-passing record pass or delete it: the only caller of `JudgeInstrumentCheck.run` is `RoleGrader` (`:92`, `:191`), `JudgeChecks` has lookup and write, `JudgeCheckStore` has no delete; the escapes are a changed judge digest or corpus revision, a hand-deleted `judge-check.json`, or an outside caller; ADR 008 Consequences say so | the "caller reruns" has no caller here | info (spec gap, see Follow-Ups) |

**Layer 3 verdict:** findings — 8 points (five minor, three info). Not shown by reading — every build, coverage and integration run, the `test-first` and `mutation-after` evidence runs, Sonar and CodeRabbit state (the message's words), whether `pm-api` or the assembly mirrors the `judge_check` values or the refusal reasons, whether the assembly provides any caller that reruns the check. No major finding, nothing reported at once.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| the spec's own "Test order" lines | tests first | partly deviates | Done-when 1 is `mutation-after` |
| Standing rule R19 | undeclared surface reported | partly | the `pm-runtime` rewrites are named; their commit is not separable after the squash (gate rewrites go in their own commit) |
| Standing rule R11, R13 | next free ADR number, format in place | conforms | ADR 008 is the next number; no version bump, no reader shim |
| CLAUDE.md Code Standards | assertion messages 20-60 characters, no new hand-written fake | conforms | the existing `Judge` fake was extended (L3-2) |

## Metrics and Anomalies

- Harness opencode, model `deepseek-v4.1-flash/high`, effort `high`, plugin `unknown`, executor `0.1.2184`; `total_tokens=unknown`, `plugin_version=unknown` (never 0); `review_body_findings_total=1` handled, `unresolved_review_threads=0`; Sonar three findings fixed, 0 open at the merge head, gate ok.
- The lane hit a saturated machine (queue waits of 10-30 minutes, one pre-commit job expired at 1168 s while queued, re-run at 2400 s); two intermittent environment timeouts (`LspClientTest`, `DiagnosticCollectorRedactionTest`), both untouched code.
- The lane edited the worktree once while an earlier `verify -Ppre-commit` job was still running (the job's result was discarded and the tree rebuilt); reported, no remedy owed.
- CodeRabbit (required) reviewed `a0fd00e6` at 02:57Z, merge risk Low; Sourcery refused on its budget (optional).

## Routing and Merge Behavior

- Merge: through the merge queue as `b46b9ed5`.
- No candidate lesson in the message; none forwarded.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `#658`; `landing` `landings/PLAN-V2-194.md`; `plan_marshall_plan_id` `rb-v2-194-judge-check-refuses-grading`
- [x] the message archived
- [x] L3-1 to L3-5, L3-6 and the document gaps are carried by the staged cleanup plan PLAN-V2-225; L3-3 is an ask-at-refine question there (persist a measured verdict-less record or not; recommendation: not, 70)
- [x] the Decisions entry and the Open Defects written; resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- **Specification gap (an Open Defect, no decision taken):** `model-work/01:364-370` names no actor who reruns a verdict-less check and no code; nothing in this repository runs it for an unchanged configuration (L3-8). Who runs it, and how the clients see the figures of a refused grading, is an owner question for the next handle-open.
- **Owed outside this repository:** whether `pm-api` or the assembly mirrors the `judge_check` values or enumerates the refusal reasons.
- **Staged:** PLAN-V2-225.
