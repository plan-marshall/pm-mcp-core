# Landing Analysis: PLAN-CL-82 — Short landings, create-scope sequence, level-1 validator

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1159 (merged by the merge queue as 0b71cd46abfb0ddc8f74adb5f07fd47b82ceb1a2, 2026-12-22)

> Landing record for PLAN-CL-82, a runbook-lane run (sender `rb-cl-82-short-landings-and-create-scope-sequence`, message `-001`, revision 1, amended after the merge). The lane's message is a lead; what the orchestrator re-read at the merge commit is said below.

## Corroborated against ground truth

- PR #1159 is merged at `0b71cd46a`: 54 files, one parent. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (recorded as unknown, not a defect). `deliverables_done=2` of 7 by the lane's own count; self-review `budget-exhausted`.
- Review numbers re-read 2026-12-22T14:37Z: 0 unresolved threads, 1 body finding. The handled count (1) rests on the lane's progress file; the provider alone cannot reproduce it. CI, Sonar (0 open, gate OK) and the failing run at `d9f4aa11` are as the lane states them.
- None of the new classes has a production caller in this repository (`git grep` over `src/main`), so nothing that runs on `main` is affected by the defects below. The staged plans PLAN-CL-60, -61, -66, -13 and -76 would have built on them.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 git primitive and sequence | **partial** | `git.land-short`, `ShortLanding`, `RemovalRequest` and the three refusal codes are built, `WORKSPACE` unchanged; behaviour S1 to S4; no test for a rejected push, for the worktree after a push or apply failure, or for a removal under `landing.main` and `landing.pull-request` |
| D2 wait, outcomes, hold, in-flight state | **partial** | pure decisions built; S8 to S11; the view has no caller and no instance source; no stall bound |
| D3 create-scope sequence and reconcilers | **not built** | no `CreateScopeSequence` and none of the three reconcilers on `main`; only `CaptureRefPort`, `ReferencesCreatePort`, a proposed ADR and a guide that says so. The lane reported it |
| D4 Unicode and bounds stages | **partial** (the lane says met) | the stages are built; the stage-order test cannot fail, few hidden-character classes are asserted, `clampItems` has no caller |
| D5 cleaning, rule table, spotlighting | **partial** | built, with S5 to S7; no allowlist and no exfiltration-URL flags; the rule and footer patterns are the lane's own although the spec said report, never guess |
| D6 PLAN-CL-84 leftovers | **partial** | (b), (c), (d), (e) met, (g) met by the ADR 035 reason; (f) generator half open; (h) in code only, no test fails without the guard and the path check compares constants; (i) not shown by reading |
| D7 watch item and register row | met | `PM-WATCH-PHASE-68` restored with "Covered and owed"; one register row |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `0b71cd46a`; reason: 4,300 new lines and three modules. The orchestrator re-read S1 to S3 and S5 to S11, the D3 absence, the three weak tests of D4 and D5, the guard test of D6(h) and the specification, watch and register diffs at the merge commit; all held. **Not re-read:** that `git-core` answers `BRANCH_CHECKED_OUT` in S4 (the leaf read its sources), and the D6 rows other than (h).
- **Verdict:** 0 blockers; layer 1 findings, layer 2 findings, layer 3 findings (eleven majors, S1 to S11).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect |
|--------|-----------|------------------|--------|
| S1 | `ShortLandingGitPrimitive.java:174-185, 396-397` | `landing.files`, kind `unit`, the caller wrote the file and passes no text | the unit file is deleted; `null` is documented as "delete", but the spec and PLAN-CL-66 had the caller write the file first |
| S2 | same, `:279-283` | a branch left by a `nothing_to_land` run, then the base moves | the old head is pushed and a pull request without a change is opened |
| S3 | same, `:336-345` | `landing.main` with a stale `origin/<base>` | nothing fetches, so every retry is refused again |
| S4 | same, `:201-214, 247` | a crash between worktree creation and removal | the branch stays checked out and the next prepare reads `base_unreachable` |
| S5 | `IngestionValidator.java:279-316` | two single backticks in different paragraphs with `<script>` between them | the markup is delivered uncleaned in cleaning mode |
| S6 | same, `:124-137, 338-346` | `![a [b]](http://evil/x)`, `[a [b]](javascript:x)`, `<javascript:alert(1)>`, unterminated `<!--` | a finding is reported, the construct is delivered |
| S7 | same, `:125` | nested `<details>` | the hidden instruction is delivered |
| S8 | `ShortLandingWait.java:49, 52` against `Hold.java:92-105` | a refused merge or push | `merge_refused` and `push_refused` match no cause of the hold record (`refused_merge`, `refused_push`) |
| S9 | `ShortLandingWait.java:191-198` | the merge command refused, the pull request observed merged | held as failed, with `give_up` offered for a landed change |
| S10 | same, `:229-235` | the operator retries a landing that timed out on an unchanged head | blocked, because the act is no input |
| S11 | `ShortLandingStates.java:36-69` | two `unit` landings of one project | one overwrites the other, and the end of one hides both |

Not shown by reading: regex cost on long unclosed input, the push credential, an exception from the worktree removal that hides a landed push.

### Layer 1 and 2 points beyond the table

- The condensed stage 2 of `job-runtime/03-parsers-and-gates.adoc` lost "renders it back from the tree", which is the root of S5 to S7; the guards of `PM-WATCH-JOB-27` and `-29` lost their matched pairs and the URL template.
- The report says the owed wiring is in the implementation watch and the register; the diff holds no line for the short landings there.
- State Catalogue § Short Landings lets the prepare write the unit, the spec had the caller write it. Decided: the prepare is the one writer (PLAN-CL-66).
- `EpicLandingPort` gained `openPullRequest`, a new duty for the assembly's adapter.

## Minors kept here (no deliverable)

- D6(f): `EpicBranchResyncTest` still uses literals, and compares a refusal reason with the field the production code reads.
- `ShortLandingGitPrimitive` maps every worktree-add failure to `base_unreachable` (its causes are part of PLAN-CL-66 D4).
- The states `prepare` and `commit` are separate in the specification and one primitive in code; the assembly has to drive them as one step.

## Metrics and Anomalies

- Tokens: unknown. Harness `opencode`, model `deepseek-v4.1-flash/high`.
- Anomaly: the pull request merged with one deliverable unbuilt and four partial. The runs since 2026-12-22 use `land-spec`, whose Runner clause asks the operator first.

## Routing and Merge Behavior

- Review: CodeRabbit over several heads, all threads resolved; Sourcery refused on size. CI green on `dc0f14491`; merge group run 51074846066 green. One rerun for a race in `SpeechTranscriptionTest`.
- Conflicts with `main` in `owed-outside.adoc` and `ChangeLedgerRowStep.java`, resolved by merge.
- ADR number collision: `provider-git-primitive/` now holds two ADRs 016 (PLAN-CL-55 and this plan).

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

Routed by the standing rule for leftovers (operator, 2026-12-13: into a staged plan on a similar location, at most 8 deliverables):

- D3 whole: **PLAN-CL-61 deliverable 5**; PLAN-CL-76 now depends on PLAN-CL-61.
- S1 to S4, the missing D1 tests, D6(h), the ADR number: **PLAN-CL-66 deliverable 4**.
- S8 to S11, the stall bound, the owed rows: **PLAN-CL-66 deliverable 5**; PLAN-CL-13 now depends on PLAN-CL-66.
- S5 to S7, the allowlist and URL flags, the D4 and D5 tests, the specification and watch text: **PLAN-CL-60 deliverable 6**, with one question to the operator (the unlisted patterns).
