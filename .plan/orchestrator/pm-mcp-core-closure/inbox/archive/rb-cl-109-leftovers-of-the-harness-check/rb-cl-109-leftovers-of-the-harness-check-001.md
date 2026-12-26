envelope_version=1
sender_type=plan
sender_id=rb-cl-109-leftovers-of-the-harness-check
epic=pm-mcp-core-closure
kind=landing
created=2026-12-26T09:54:27Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-109-leftovers-of-the-harness-check
epic=pm-mcp-core-closure
pr=#1262
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2326
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
```

# PLAN-CL-109: landed

Pull request #1262, merge commit `8fe36a314`, 88 files. The spec expected Fable; the run was made on `claude-opus-5-6`.
Executor 0.1.2311 and lane 0.1.2319 at the start (a distance of 8, continued by the owner's rule of 2026-12-22);
`resolve` answers 0.1.2326 after the merge, so the plugin changed during the run.

## Standing rules

Revision s6 (2026-12-22): R02 R05 R06 R07 R08 R10 R11 R12 R13 R14 R15 R18 R19 R20 R24.

## Deliverables

All 8 are met as written; the body of #1262 names the tests of each "Done when".

1. The decoys' manifest lies in `<PM_MCP_BASE>/state/decoys`, mode 0700 (`RecoveryManifest`).
2. The decoy memory note is placed per launch directory (`HarnessLayout`, `DecoyPlacement.placeHarness`).
3. The decoy user instruction file is placed only where the operator has none; else `user_instruction: not_tested`.
4. A writer's entry inside the project counts by its own path and by the place its links lead to.
5. Every unclaimed item names a kind; three kinds are findings, `other` is rendered under `## Unasked Changes`.
6. An undeclared top-level member of `machine-config.json` is refused by name; the schema admits `http://` proxies only.
7. No instant for a rate limit without a readable reset; four codes for an empty sweep; `held` and `paused` recorded.
8. `INV-FIN-5` covers `pr_merged`; four texts follow the code; names that exist nowhere are gone.

## Hypotheses

- `<PM_MCP_BASE>` lies below the home and no job writes it: confirmed (`JobConfinementComposer`, `requireOutside` and
  `addProbeWrite`); a job writes only the daemon store and `run/jobs/<id>/data` below it.
- The results of a stage admit a further member without a change of the profile schema: confirmed. The closed
  vocabulary is `VerificationStages.results()`; `user_instruction` joined it there.
- The memory directory derives from the workspace's path: confirmed by one observed run of `claude` 2.1.358 only. Every
  character outside `A-Za-z0-9` becomes `-`; a path above 200 characters is refused, because the rule is not known there.

## Findings

- Internal review (gate 2): 16 findings, no blocker. 14 fixed, one an owed row, one declined in part (a directory that
  cannot be listed still fails the sweep step, as in `StaleLeaseSweep`).
- CodeRabbit: 8 threads and 8 findings that stand only in the review body. Threads: 7 fixed, 1 answered (the hold cause
  `refused_push`, which the spec asks for) and withdrawn by the reviewer. Body: 5 fixed, 3 answered (two compatibility
  notes, pre-1.0; the member list of the codec, held by the parity test). The gate's count, 8, is the same as mine.
- One review finding showed a real gap in deliverable 4: the code checked the resolved place alone, while the
  specification asks for both. Another was a major one: the removal followed a link made after the placement.
- R18: `sonar_open_issues` = 0 at 886edfb48, quality gate OK, coverage of new code 94.1 % (read at 04eb2dc6c). One
  finding (`java:S1130`) was fixed on the way, none dismissed.
- Sourcery (optional) refused the size: 3603 changed lines, its limit is 2500.

## Decisions taken without asking

- The harness's directory of a probe workspace is removed with its content, because the harness writes its session there.
- An edited decoy instruction file stays and is logged (`PM_RUNTIME-176`); one that cannot be read stays and fails the
  close.
- The kinds of an unclaimed item are `rewrites_data`, `changes_default`, `changes_callers` and `other`.
- `two_readings` is recognised at the start of a reason in any spelling, not inside `evidence`.
- An entry of the write set that leads out of the project is dropped as well, not only one that leads into the checkout.
- The package `runtime-metrics` is narrowed, not closed.
- ADR `workflow-model/006` of PLAN-KIT-17 said that the codec keeps an undeclared member. It was corrected here, with
  the developer guide and a Javadoc comment, because deliverable 6 changed that.
- Commits no reviewer saw in full: everything after f4add8f6e, that is 2c2aaabb9, 04eb2dc6c, 886edfb48 and two merges of
  `main`. CodeRabbit verified 04eb2dc6c for its major finding only.
- `verify -Pcoverage` and the integration tests ran locally before the review fixes; at the final head they are shown by
  the checks of the pull request. `verify -Ppre-commit` was green at 04eb2dc6c; 886edfb48 adds two blank lines.

## Questions asked

None.

## Residue

- The runs of the merge commit on `main` are green: Maven Build with the `SNAPSHOT` deploy, Integration Tests, Scorecard.
- Owed outside (`doc/plans/owed-outside.adoc`): the assembly hands in the manifest directory and copies
  `user_instruction` into the record; `pm-exec` follows a link that changes after the write set was composed.
- `UpstreamReleaseTest.differentTitlesAreNoDuplicates` (`pm-core`) is unstable: it draws two titles from one generator,
  and the run failed as if they were the same (seed 2782899545731607020). Not touched here; one failure in this run.
- `PM-WATCH-CLIENT-16` stays, narrowed to harnesses other than `claude`.
- The Java 27 job of one head was cancelled after 45 minutes: more than 35 of them lay in Maven's dependency resolution.
- Runbook: the write set of deliverable 4 was read from the spec's sentence but not held against the specification's
  sentence before the first review; the rule "held against the sentences of the specification" stands only for fixes.
