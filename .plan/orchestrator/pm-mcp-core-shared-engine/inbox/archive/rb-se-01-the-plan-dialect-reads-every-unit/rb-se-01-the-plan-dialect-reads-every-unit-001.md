envelope_version=1
sender_type=plan
sender_id=rb-se-01-the-plan-dialect-reads-every-unit
epic=pm-mcp-core-shared-engine
kind=landing
created=2026-12-30T11:55:22Z

```landing-facts
schema=landing-facts/1
plan_id=rb-se-01-the-plan-dialect-reads-every-unit
epic=pm-mcp-core-shared-engine
pr=#1352
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6,claude-fable-5-2
effort=not-named
plugin_version=0.1.2361
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=15
review_body_findings_handled=15
sonar_open_new_issues=0
```

# Landing PLAN-SE-01: the plan dialect reads every unit

## Standing rules

Revision s6 (2026-12-22), read completely. Rules of the plan: R02 R05 R06 R07 R08 R10 R11 R13 R15 R18 R19 R20 R24.
Executor skew: 0.1.2350 against lane 0.1.2360 at the start, 0.1.2361 against 0.1.2365 at the end (last number only, within 10).

## Deliverables

1. Documentation: `plan-marshall/plan-marshall-documentation#307`, merged (b2f5e2a) before the pull request here.
2. Dependency `de.cuioss:workflow-core` (compile and test JAR) in `pm-workflow` alone; enforcer execution `shared-engine`; three fixtures below `src/guard-controls`; `BuildGuardsIT` asserts the message of the guard (24 tests, 0 failed, locally and in CI).
3. Words, clauses and options of the plan dialect; 78 productions of the grammar, each with its row in `pm-workflow/doc/developer/workflow-dialect.adoc`; `GrammarProductionsHaveAPlaceTest` holds the list.
4. Step kinds, guard atoms and declared actions, for reading only (running one is a fault).
5. `PlanUnitReader`, `Projection`, `Canonical`, `PlanUnitVerifier`: all 171 readable units give the `WorkflowDefinition` of `WorkflowParser`, locations included, and print as `WorkflowPrinter` does; the 35 malformed units and 212 altered lines (`Mutations`) are refused by both with the same rule and place; `CoreTypesStayInTheDialectTest` keeps the types of the core inside the package `dialect`.

All in `plan-marshall/pm-mcp-core#1352`, merge commit f6eb2576a (41 files, 4811 lines added). Head ee2c588b2: `verify -Ppre-commit,coverage` green (33,222 tests), integration tests of `pm-core` green in CI, Sonar 0 open with the quality gate OK, new coverage 92.8 % at the last reading of the figure. The runs of the merge commit on `main` are named under Findings.

## Hypotheses

- "Every production of pm's grammar has a place in the dialect": REFUTED for five. A reserved word as the id of a link, as its suffix and as the name of an entry; `text[low..high]` as an input type; a list as `input_default`; a format other than 1 handed to the dialect; a placeholder other than `<entity>` in the id of a link. Reported as `cuioss/cui-workflow#73` (#70 existed before) and recorded in `doc/plans/owed-outside.adoc`; the guide names the issue in the rows concerned. Nine altered lines (`Mutations.GAPS`) pin the difference. One workaround is in the code: `consult` is left out of the reserved words of the dialect, because the product admits it as a link id, and the projection refuses it where the product does.
- The expected surface (the six paths): CONFIRMED, with these additions: `AGENTS.md` in the place of `CLAUDE.md` (main moved the shared guidance), `doc/adr/038` and `doc/adr/README.adoc`, `plan/ComposedUnitsGenericRulesTest`, `verify/PrimitiveActionTest`, and `dsl/InstanceHeaderReader` made public (class, `read`, `HeaderRefusal`, `column`), which the reader needs from another package.
- "The generic verifier finds the two known defects": the findings differ from the two the spec expected. Defaults (18 units): `verify.graph` at `finalize.pmwf` 10:1, 11:1 and 12:1, and `verify.outcomes` twice at `remediation-merge-conflict.pmwf` 43:5. Composed, per lane: three `verify.graph` at `phase-6-finalize` in every lane; the lane LAND also `verify.calls` at phase-2-refine 27:1, phase-3-outline 32:1, phase-4-plan 27:1 and phase-5-execute 53:1. The composed check covers the lanes; the landing and asking variants use another fixture corpus and are left out.

## Findings

- sonar_open_issues: 0 (confirmed, analysis of ee2c588b2), quality gate OK.
- Two limits, documented in the guide (_Places_) and in ADR 001 of the package: a text with two defects may be refused for the later one, and the column of a refusal of the projection is the start of the construct, since the core keeps one location per construct.
- All scopes of the dialect are `Terminal.OPTIONAL`: the landing variants are sub-workflows without a terminal state.
- `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` (`pm-core`, not touched) failed once in CI at 5f71666f9 (excerpt of 48 lines where 50 are expected) and passed on the rerun: unstable with a generated log.
- Runs of the merge commit f6eb2576a on `main`: Maven Build (52740580092, with the deploy of the SNAPSHOT), Integration Tests and Scorecard, all green.

## Decisions taken without asking

- A production without a place gets a row in the guide that names the issue, as the spec's constraint says; "Done when" (3) is met that way.
- The chain limit is the literal 1,000 in `PlanWords` (the constant of `WorkflowEngine` is package-private); the call depth is `WorkflowStatus.MAX_CALL_DEPTH`.
- Review points declined, each answered in its thread: shared metadata for `Canonical.FIELD_GROUPS`, for the frontmatter keys, for the clause order of `Projection`, and for the punctuation of `TokenCursor` (the spec leaves the parser, printer and lexer of the product untouched; the comparison tests show a drift).
- After PLAN-AR-36 merged, `GrammarProductionsHaveAPlaceTest` holds the 78 names as a list and no longer opens `01-grammar.adoc`.
- Two CI reruns: run 52616030770 (`build (25)` hung at 46 minutes, cancelled, no log) and run 52724938195 (the unstable test above).
- Commits no reviewer saw as a full review: everything after eaa782bd9, the head of CodeRabbit's full review (8d3c00a1f, 56b0c48bd, eb0fa87e0, 5f71666f9, ee2c588b2 and the merges of main dc68a2980, e34c0ce2d, d824bb46f). Sourcery refused the pull request for its size.
- Three merges of `main` went in; after each, the module tests and then the full gate build ran at the merged head.

## Questions asked

- One. The review gate answered `merge_allowed: false`, `thread_concern_remains`, for the threads at `Canonical.java:50` and `Projection.java:100`, although both were answered and resolved: CodeRabbit wrote in both that the point should not hold the merge and that it does not mark it addressed. The operator decided on 2026-12-30: merge as it stands. The pull request merged on that word, with the gate in that state. `review_body_findings_total` is my count (15 inline comments, all handled); the gate's figure is 0.

## Residue

- For the plan that moves the printer of the product onto the core (promised in the threads): the frontmatter order of `Canonical.FIELD_GROUPS` beside `WorkflowPrinter`, and the clause order lists of `Canonical` and `Projection`, become one definition.
- `cuioss/cui-workflow#73`: five productions without a place; the `consult` workaround goes when it is answered.
- The verifier findings above are reported, not fixed (out of scope: no unit and no caller changed).
- `/home/oliver/git/plan-marshall-documentation` keeps the local branch `docs/se-01-shared-core-publication` (squash merge, `git branch -d` refuses, `-D` is not allowed).
- The unstable `BuildLogBoundsTest` case.
- Runbook: see the final report (queue waits, a `throws` clause rewritten by the gate, the reviewer's chat limit, `thread_concern_remains` that an answer does not clear, AR-36 arriving in a merge of main).
