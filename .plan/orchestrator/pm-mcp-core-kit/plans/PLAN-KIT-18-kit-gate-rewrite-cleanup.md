# PLAN-KIT-18: The dropped gate rewrites in their own commit

epic: pm-mcp-core-kit
workstream: WS-07

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

PLAN-KIT-04 dropped a 288-file `verify -Ppre-commit` rewrite and PLAN-KIT-05 a 291-file one (plus an ADR 035 `RoleGrader` line), because gate rewrites outside a plan's scope go in their own commit. This plan commits what is still left, alone.

## Deliverables

1. Run the quality gate on a clean `main`, review every resulting diff, commit the rewrite alone (leftover import order, e.g. `ModelCallerTest.java:41`, and the ADR 035 `RoleGrader` line), then run the full verify. Verify-first: the open branch `origin/chore/cl-38-pre-commit-rewrites` (commit `495e2f7cd`, 287 files) shares about 275 file names with the dropped KIT-04 rewrite `0fd791d86` (279 files); if it has landed, only the remainder is committed, and if the gate rewrites nothing, record that and make no commit.
   - Done when: `verify -Ppre-commit` rewrites no file at the head of the plan's branch, the rewrite it made being committed alone beforehand (or recorded as empty when it rewrites nothing); the full verify is green.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

## Standing Constraints

- Mechanical and wide: it touches many test files, so it runs only when no other plan is in flight on the `pm-core`, `pm-workflow` or `pm-runtime` test trees (the Expected Surface below makes the disjointness gate sequence it; the closure branch it waited for landed as #1144, `0395cddc2`).
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- File limit: more than 100 changed files means the split of `land-spec`, _Setup_ 1; count the gate's rewrites before the first pull request. A run that rewrites nothing opens no pull request: report that to the operator and stop.
- Workflow rules: R10; no behaviour change; no dependency or POM change.

## Claim Labels

- OBSERVED: `origin/chore/cl-38-pre-commit-rewrites` is not merged into `origin/main` at `2e4b02acc` and its head commit message is "apply the pre-commit rewrites to files outside PLAN-CL-38" — `git log` of the branch.
- OBSERVED: about 275 of the 279 files of `0fd791d86` are also in `495e2f7cd` — by name comparison of the two commits.
- HYPOTHESIS: the KIT-05 291-file rewrite and the ADR 035 line are not in that branch — not shown by reading.
- Verify-first clause: the first step is the gate run at the then-current head; its result decides the content. OPERATOR DECISION 2026-12-21: the plan stays, it no longer waits for the closure branch (its rewrite landed as #1144, `0395cddc2`, one file), and it is closed without a commit, recorded as already clean, if the gate rewrites nothing; it still runs alone.

## Expected Surface

- OBSERVED: `pm-core/src/test/`
- OBSERVED: `pm-runtime/src/test/`
- OBSERVED: `pm-workflow/src/test/`
- HYPOTHESIS: `pm-workflow/doc/adr/` (ADR 035 line)

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: every plan with tests (by design: run it alone)
- Adjacent to: none

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-18-kit-gate-rewrite-cleanup.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.