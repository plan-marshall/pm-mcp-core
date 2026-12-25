envelope_version=1
sender_type=plan
sender_id=rb-cl-83-phase-5-execute-remainder
epic=pm-mcp-core-closure
kind=landing
created=2026-12-24T22:54:30Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-83-phase-5-execute-remainder
epic=pm-mcp-core-closure
pr=#1223
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=20
review_body_findings_handled=20
sonar_open_new_issues=0
```

## Standing rules

Revision s6 (2026-12-22), read completely. Rules of the spec: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20; R01 does not apply.
Executor 0.1.2311 against lane 0.1.2316: last number only, distance 5, continued.
An instruction of the session's harness forbade attribution lines, against `CLAUDE.md`. The commits of #1223 up to `7812b1aa9` and the first commit of the documentation pull request carry `Co-Authored-By: plan-marshall` all the same; the later ones do not. Nothing pushed was rewritten.

## Deliverables

#1223, merged as `108e046ee`; its body holds the evidence per "Done when". Documentation: plan-marshall/plan-marshall-documentation#283, merged after it as `d4b5bc9b`; it narrows `PM-WATCH-GEN-25`.

1. `WorktreeInit` over the new port `core.spi.PlanWorktrees`; `worktree_path` and `remediation_cause` typed, `status.schema.json` byte-identical.
2. `ChainTailCommit`, `DeliverableBuildFate`. "Every build fate writes its record" is met by form: every fate but green writes the status record; the ledger row is the job runtime's, and `settle` adds only the row of a job that did not succeed and left none.
3. `VerifySweepVerdict`, with the port `BaselineRedSource`.
4. `LocaliseSweep`. That a real repository is untouched is shown over doubles only and is owed.
5. `ExitBarrier`, with the port `FreshnessVerdictSource`; ADR workflow-execute/001; `PM-WATCH-FS-5`, `-6`, `PM-WATCH-JOB-4`, `PM-WATCH-PHASE-17`, `-96`, `-117` narrowed, none deleted.
6. An unclaimed path never ends `succeeded`; the build map's refusal and unknown deletions have their own answers.
7. `declared_paths` in the task record, read by every later derivation.
8. `build_map_unseeded` and `build_map_invalid` are their own Q-Gate outcome; a glob, a directory form or no affected file does not bypass.

## Hypotheses

The spec labels no claim HYPOTHESIS. Its OBSERVED and SETTLED claims held, with these additions found in the code:

- The build row the runtime writes carries no job id, so "reads that row" cannot match by job: it is found by gate, measured tree, modules and end.
- The runtime withholds the row of a succeeded job whose run does not prove the gate, so `settle` writes none for a succeeded job either.
- Nothing of the spec was settled by a merge since the drafting read.

## Findings

- R18 `sonar_open_issues`: 0 at the final head `defe2b806`; quality gate OK, new coverage 96.9 %. The first read had 8 code smells, a later one 1 (`java:S1144`); all fixed.
- CodeRabbit reviewed three times (`8f54a89bd`, `d0f227d7c`, `e93637000`): 17 threads and 20 body findings by own count; `review-gate` reported 0 for the bodies. The last review found a defect of the second round's fix: a moved hash replaced `last_build_failed` with `tree_modified_since_build`, which Phase Workflows 03 forbids.
- Declined with the reason in the thread or comment: the cause enum generated from the schema (a parity test instead), probing for monotonicity in the bisection (documented), a format-version bump for `declared_paths` (pre-1.0), a marker for the adoption of a re-used branch (`PM-WATCH-FS-6` stays open), one shared contract for the unclearable reasons (the package may compile against no type of `core.build`; an exhaustive switch in a test catches a new reason).
- Sourcery refused the pull request for its size (4,624 changed lines); optional.
- `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` failed once on a loaded machine and was green on every later run; the branch does not touch its code. It may be flaky.
- CI's Java 27 leg failed twice because Adoptium answered HTTP 403; #1228 took it out of the matrix. The final head was built with Java 25 only.

## Decisions taken without asking

- No reviewer saw the last commit, `defe2b806` (the fixes of the third review). `resolve` marks CodeRabbit `review_complete_after_handling`.
- `task-record.schema.json` gains the optional `declared_paths`: deliverable 7 asks for the member, the standing constraint for byte-stable schemas. Every other shipped schema is unchanged.
- Deliverable 7(c), "the gate judges a task's missing commands by the commands the task carries", is not taken literally: it would contradict the kept test `blocksWhollyUnverifiedTask`. The existing rule now runs over the declared paths plus the target files; the "Done when" case passes.
- Failing runs (R10): the classes of deliverables 1 to 5 are new, so their first tests failed by not compiling; the codec tests and those of deliverables 6 to 8 failed at the branch base by assertion.
- A failed build with a covering baseline-red proof is green. `remediation_cause: deliverable` is written for every fate but green.
- A probe is red only by a fingerprint of the sweep. The bisection is a stateless step; the primitive id `build.localise-sweep`, the arguments `worktree`, `revision`, `step` and the worktree name `localise.<plan_id>` are this plan's choice.
- Open tasks behind an answered infeasible task route `guard_indeterminate` (`answered_infeasible_successors_waiting`); a task in progress is `runnable_open`.
- `ChangeLedger.appendAll` added to `pm-core`; `WorktreeInit` keeps the recorded path on `plan_branch_missing`.
- `verify -Pcoverage` served as the full `verify` at the head.
- #283 also removes five dead links already on `main` there: that repository's link check must report 0. It has no CI and no reviewer, and was merged directly.

## Questions asked

None. The user told the run that #1228 had merged.

## Residue

- Owed to the assembly (`doc/plans/owed-outside.adoc`): the unit text, routes and wiring of the Phase 5 states, the adapters of the three ports, the mapping of the probe's arguments. Of note: a build or a sweep constituent whose ledger step failed must be held, and `GateInputs` must be named for every job of a gate; without both, an older baseline-red proof can pass for the proof of that run.
- Owed here: the routers that clear `remediation_cause` (PLAN-CL-88).
- `PM-WATCH-FS-6` stays open: a re-used plan id can adopt a foreign branch.
- Runbook: parallel thread replies ended in PENDING reviews; replies are posted one at a time. `trace.py` of the documentation needs the repositories side by side, which a worktree does not give. The trailer rule of `CLAUDE.md` contradicts the harness.
