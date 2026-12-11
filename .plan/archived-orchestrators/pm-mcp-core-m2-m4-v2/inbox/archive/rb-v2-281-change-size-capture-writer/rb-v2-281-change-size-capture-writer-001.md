envelope_version=1
sender_type=plan
sender_id=rb-v2-281-change-size-capture-writer
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-08T23:01:53Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-281-change-size-capture-writer
epic=pm-mcp-core-m2-m4-v2
pr=#810
merge_state=merged
cleanup_owed=false
deliverables_total=1
deliverables_done=1
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules: r9 (the file's revision; the spec's First Instruction still names r4), R01, R02, R03, R04, R05, R06, R07,
R08, R09, R10, R11, R12, R13, R14, R15, R17, R18, R19, R20.

## 1. Deliverables

**Deliverable 1 — the writer of the change-size capture: met.** `ChangeSize` in
`pm-workflow/src/main/java/de/planmarshall/workflow/finalize/` parses the `--numstat -M` output the caller hands over,
writes the four members into `realized_state` and leaves the capture's own members unchanged; the git seam is named at
the outline (the assembly's job runner, or a `GitOperations` read of `pm-provider-git`) and lives outside this module.
The operator voided the carried change-map clauses of spec line 38 before the work began (see section 6); the
deliverable is graded on the size-writer acceptance of spec lines 38 (first sentence) and 42.

- **The four members equal what git prints, for added, deleted and renamed files and a binary file.** Met. Test:
  `ChangeSizeTest$GitFixture.equalsTheNumbersGitPrints` (a fixture repository in a `@TempDir`, compared with git's own
  `--shortstat -M`), plus the parse cases in `ChangeSizeTest$Parse`. order: `mutation-after`; failing run `96c72b46`,
  output `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-08-212012.log` (the mutation wrote
  `files_total` as `0` for an absent size; three tests failed). Green at `306834d7`,
  `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-08-223733.log` (14,519 non-skipped tests, 14,555
  executed, 36 skipped). Commit `96c72b46`.
- **`head` and the three totals are `null` for `unresolved` and `not_captured`, and an absent size is never written as
  `0`.** Met. Tests: `ChangeSizeTest$Update.writesNoSizeForAnUnmeasuredState`, `ChangeSizeTest$Value.unmeasuredCarriesNoSize`
  and `ChangeSizeSchemaParityTest.anUnmeasuredStateCarriesNoSize` (member-less capture, key presence). order:
  `mutation-after`; a second mutation skipped the four writes for an unmeasured state at `9f5dc963`, output
  `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-08-215320.log` (one failure), restored green in
  `…-215340.log`. Commit `561d1a65`.
- **`references.schema.json` accepts the result (the parity test of the store the outline names).** Met by
  `ChangeSizeSchemaParityTest`: the four members are the schema's last four `realized_state` members in order, each is
  nullable, `measured` is the schema's state value, a measured size satisfies each declared type, minimum and pattern,
  and every other state writes `null` to all four. The spec's other named test, `WorkflowStatusSchemaParityTest`, reads
  `status.schema.json` and `waiver-request.schema.json` and cannot read the references schema; the lane is the outline,
  so it named the parity test the clause's hedge allows. The test states its limit: no JSON-Schema engine is on this
  module's class path (operator decision of 2026-11-08), so the document does not run through an engine. order: `none`
  for this clause (no failing-run clause); the test is green in the head `verify`.
- **Sonar.** Met: the pull request's read at `306834d7` is a confirmed `0`, the quality gate is `OK` (new coverage 98.0%),
  and there are 0 hotspots.

Commits on the branch: `96c72b46` (writer, tests, docs, ADR, Traceability), `9f5dc963` (test tightening, ADR 001
narrowed), `561d1a65` (explicit-null presence pinned), `c9fae052` (Sonar findings), `306834d7` (git fixture isolated from
the developer configuration). Merge commit `0b1f524ddbba4a9bd4798f3c1fc729627382c7b2` (PR #810). Per-head test runs:
`96c72b46`, `9f5dc963`, `561d1a65`, `c9fae052`, `306834d7`, each with a full `verify` (the head's log is the one cited
above).

## 2. Personas and skills

`persona-implementer` for the production code and its tests; `persona-code-reviewer` for every self-review round and for
triaging the PR finding. Domain skills read and applied (R20): `pm-dev-java:java-core`, `pm-dev-java:java-lombok`,
`pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`,
`pm-dev-java-cui:cui-logging`, `pm-dev-java-cui:cui-http-testing`, `pm-dev-java:junit-integration`,
`pm-documents:ref-asciidoc` (the last two carry no HTTP or integration surface here and were read for completeness).
`skills: none added` — no surface drift.

## 3. Hypotheses

- The writer belongs in `pm-workflow/.../finalize/` as a pure function over the git output — **confirmed**: the capture
  is codec-less here (`pm-core/src/test/java/de/planmarshall/core/store/UnreadSchemaFilesTest.java:76` lists
  `references.schema.json`), and `pm-workflow` may not read git (CLAUDE.md § Dependency Rules; root POM enforcer). The
  seam is the caller's.
- The claim "no code writes `realized_state`'s size or `head`" — **confirmed** at `96c72b46`'s parent: no hit in any
  `src/main`; the members existed only in the schema, the specification and `UnreadSchemaFilesTest:182`.

## 4. Findings

Self-review round 1 (13 findings): the two spec defects and the revision mismatch are orchestrator-owned (below); the
full-verify record was corrected (the cited `212132` log was another checkout's run); ADR 001's "descriptor and the
validator only" was made false by the change and is fixed; a two-variant parameterized test, two weak tests and an
overclaiming test name were fixed; the README drift, the unknown-state acceptance and the ADR-link preference were
refuted with reasons. Round 2 found the explicit-null presence unpinned (fixed in `561d1a65`) and a vacuity guard
missing (added). Round 3 confirmed both and reported nothing open against the branch.

PR: CodeRabbit raised one Major finding — the git fixture could fail under a global `commit.gpgSign=true` — fixed in
`306834d7` (isolated config, signing disabled), replied with the commit and resolved. Mission: one CI rerun for an
infrastructure HTTP 429 fetching the Quarkus BOM (not this change).

Orchestrator-owned findings (recorded, not fixed in this run): spec line 38 still carries PLAN-V2-78 Deliverable 1's
change-map acceptance (operator-voided here; it belongs to PLAN-V2-78); the spec names `WorkflowStatusSchemaParityTest`
for a schema it cannot read (the lane named `ChangeSizeSchemaParityTest` under the clause's own hedge); the spec's First
Instruction names standing rules r4 while the file carries r9.

## 5. Reviewers

| Reviewer | Required | Result |
|---|---|---|
| `coderabbit` | yes (`review_complete_after_handling: true`) | reviewed `561d1a65` (qualifying review: its summary marker `final_review_risk_coverage` names `sourceCommitId`/`coveredCommitId` `561d1a65`, `kind=reviewed`); one inline finding, fixed in `306834d7` and resolved; not re-triggered for the later head under the done exemption |
| `sourcery` | no (optional) | refused on quota ("10,000 reviewed lines for this month; reviews resume 21 December 2026"), twice; optional, does not gate |

Trigger history: `@coderabbitai review` posted at 22:01Z on `561d1a65`; `@sourcery-ai review` posted at 22:01Z. No
quota wait applied to the required reviewer: it had a qualifying review on record and its single finding was handled.

## 6. Operator questions

1. "The lane text is version 0.1.2266 … the project's executor is version 0.1.2247 … How should I proceed?" — options
   "Regenerate the executor now (Recommended)", "Stop as blocked"; free-text answer: "is regenerated". The executor was
   then 0.1.2266 and `executor-skew` answered `match`.
2. "PLAN-V2-281's package acceptance (spec line 38) carries PLAN-V2-78 Deliverable 1's change-map acceptance after
   'Beyond that:' … How should the lane treat those carried clauses?" — options "Size writer only; void carried clauses
   (Recommended)", "Size writer only; report not met", "Implement change map too", "Stop for spec correction"; selected
   "Size writer only; void carried clauses (Recommended)".
3. "The self-review reached its three-round limit … How should I proceed?" — options "Proceed to the PR (Recommended)",
   "Run a fourth round"; selected "Proceed to the PR (Recommended)".

## 7. Rule check

`guard: none on this harness (unenforced)` — the resolve result reports no tool-call guard for OpenCode, so no guard log
exists and no refusal is recorded.

- **Spec read:** `spec_source: ledger_worktree`; no `spec_differ` marker was reported.
- **Executor skew:** skew at session start (0.1.2247 vs 0.1.2266), the operator regenerated it, then `match`
  (0.1.2266/0.1.2266).
- **Shell:** one violation — a `cp` copied the prepared PR body from the `pr-create` slot to the `pr-edit` slot instead
  of writing it with the file tool. It touched only two `.plan/local/.../ci-bodies/` files; no repository file. Every
  other call was one command; no `git grep`, no inline Python, no heredoc, no `sleep`, no shell file listing or reading.
- **Builds:** 16 routed invocations, all `in_process_fallback` (the daemon was unreachable for the whole run): 5 red
  runs (the first draft's three test failures, two mutation runs, one Sonar-driven iteration) and 11 green; four full
  reactor `verify` runs, the last three at `9f5dc963`, `561d1a65`, `c9fae052`, `306834d7`. No build was backgrounded.
- **Restarts:** none; no killed sub-agent; the self-review sub-agent was re-dispatched twice on the same session (rounds
  2 and 3).
- **`.plan/` writes:** the progress file, the landing file, the ci-body slots the `prepare-*` verbs returned, and this
  one inbox message. The spec and the rest of `.plan/orchestrator/` were not edited.
- **Git:** commits staged by name, no stash, no rebase, no force-push, no `git checkout`/`restore`; one merge-free
  branch; the merge went through the merge queue.

## 8. Build server

Setup preflight: `down` (`unreachable`). The resolved `quality-gate` is `verify`, and every build reported
`requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback`; 16 invocations, 0 daemon jobs,
16 in-process, each with the `reason: unreachable` fallback. No job was killed. `runtime_stamp_reason` was not reported.

## 9. Residue

- The writer has no production caller until the assembly runs the `git diff --numstat -M` job and hands the output over;
  the capture itself is not written by this repository.
- `ChangeSizeSchemaParityTest` checks the writer against the schema's declarations member by member, not through a
  JSON-Schema engine (none on the class path; operator decision 2026-11-08).
- The three orchestrator-owned spec artifacts of section 4 remain for the orchestrator's analysis.
- The adoc validator's required document header is not carried by developer guides or ADRs anywhere in this repository
  (checked against the untouched ADR 004); the edited documents follow the house convention, and no clean validate
  artifact exists.
