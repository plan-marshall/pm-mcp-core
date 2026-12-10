envelope_version=1
sender_type=plan
sender_id=rb-v2-288-the-landing-pin-for-a-plan-on-the-shipped-variant
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-10T09:29:51Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-288-the-landing-pin-for-a-plan-on-the-shipped-variant
epic=pm-mcp-core-m2-m4-v2
pr=#833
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
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: r8 (2026-12-03), rules applied R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. The spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ`). Executor skew: `match` (executor and lane both 0.1.2266).

## Deliverables

One deliverable (D1), fully met, PR #833, merge commit `4e2de43e`.

- **D1** — **met**, built as branch **(c)**. Order `mutation-after` (not `test-first`: the tripwire is green before and after, so the failing output had to come from a mutation).
  - **Re-read at the head of `main`** — met: the re-read is at `cf5762d9`; the analysis read `13a11420`, and the three merges since (`d55ce439` PLAN-V2-09, `7cc00bfb` and `cf5762d9` ledger lands) touched neither `workflow.plan` nor its docs, so nothing settled the analysis. Recorded in the progress file.
  - **D1(a)** — met: no signal exists. `PlanInstanceHeader` names no bound variant; a landing `plan_default` record exists only at a landing call site (`InstancePruner.bindVariant`) or from the merge (`LandingStepComposition.prunedStates`); the plan template carries no landing call site and `merge` has no `src/main` caller (only `LandingStepCompositionTest`).
  - **D1(b)/(c)** — met as (c): recording the variant in the header would change the shipped `plan-instance-header.schema.json` (Standing Constraint: byte-stable), and the merge itself is "not here". So the skip stays; ADR 021 and the `mergedLandingVariant` Javadoc say the effect is **not** refuted, the plan on the shipped default is unpinned, and the live condition is a production caller of `LandingStepComposition.merge`; the tripwire `LandingStepCompositionTest.noProductionCallerWiresTheMergeYet` names PLAN-V2-288 and fails when such a caller appears.
    Failing runs (the test at its committed content plus an uncommitted probe, deleted after each run; the probe file is named in the failure):
    - `424a0aa4` — `maven-2026-12-10-073056.log` (qualified call);
    - `68e6a90f` — `maven-2026-12-10-075754.log` (widened scan);
    - `d467b008` — `maven-2026-12-10-081952.log` (wildcard static import);
    - `dab1cf7f` — `maven-2026-12-10-090003.log` (call split between type and member).
    The bare same-package call the reviewer suspected is not legal Java without a static import; a compile run refutes it (`maven-2026-12-10-083154.log`).
  - **D1(d)** — met: `PlanInstanceComposerTest` and `PlanFixtures` are untouched by the branch; the 123 tests pass, including `landingImmuneKeepsTheFactsWhenThePhaseHoldsOnlyTheShippedSteps` and the called-variant control.
  - **No claim that outruns the evidence** — met: "the defect is refuted" appears in no changed repository file; the false "the merge records the bound variant", the universal pin claims and the scan's exhaustiveness claim were all corrected during review.
  - **Build** — met: `verify -Ppre-commit`, `verify -Pcoverage` and `verify -Pintegration-tests`, each `-pl pm-workflow -am`, green at `dab1cf7f` (9688 / 9688 / 3353 tests); the pre-commit profile produced no rewrite. Per-head module tests ran on every pushed head (`424a0aa4`, `68e6a90f`, `0e87c69c`, `d467b008`, `5194df3b`, `6cb1e135`, `b878e261`, `dab1cf7f`).
  - **Sonar** — met: the read at `dab1cf7f` is `0` (`confirmed`; issues plus security hotspots), and the quality gate is `OK` on all five conditions.
  - The PR body's **Test evidence** section carries the order and these identifiers.

## Personas and skills

- Production code and Javadoc: `persona-implementer`. Module tests: `persona-module-tester`. Documentation: `persona-documenter`. Every self-review round and the PR triage: `persona-code-reviewer`.
- D1 named `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; the plan parameters add `pm-dev-java:javadoc`. All five were loaded through the installed bundle skill surface, not by reading the marketplace paths the spec names — the lane forbids reading outside the repository.
- **Surface delta (R19):** `pm-workflow/src/main/java/.../CompositionInputs.java`, `doc/specification/workflow-dsl/09-plan-instance.adoc` and `doc/Traceability.adoc` were changed although the Expected Surface names none of them. Reason: `CompositionInputs` carries the pin's `planFactsDigest` Javadoc that the corrected statement made false (Javadoc only); the specification and traceability lines are R05 corrections of a statement this plan proves wrong.

## Hypotheses

- **H1** (the composed header or the plan unit can carry the bound landing variant; the header's `plan_default` pruned records may already distinguish the shapes) — **refuted**: `PlanInstanceHeader.java:47-49` has no bound-variant member, `InstancePruner.java:249-283` writes a landing prune only for a kept axis call site, and `LandingStepComposition.java:91` has no caller. Confirmed by reading at `cf5762d9`.
- **H2** (the assembly `plan-marshall-mcp` is the production caller that will wire `merge`) — **not confirmable from this repository** (outside its tree) and not built upon; the statements say the assembly owes the recorded signal.

## Findings

- **Self-review round 1** (14): F1 (major, the tripwire over-claimed the whole gap), F2 (major, dead ADR link in the specification), F3, F4, F5, F6, F7, F8, F9, F10, F13 fixed; F11, F12, F14 recorded. All closed in `68e6a90f` / `0e87c69c`.
- **Self-review round 2** (7): N1, N3, N4, N6, N7 fixed (`d467b008`, `5194df3b`), N2 documented, N5 recorded.
- **Self-review round 3** (7): N8, N9 fixed (`6cb1e135`); N1's residual refuted by a compile run; N10 recorded; N11 corrected.
- **Self-review round 4** (1): the Info orphan wrap fixed (`b878e261`); D1 graded fully met as written.
- **CodeRabbit** on `b878e261` (4 minors, one thread each) — all handled: `coderabbit minor minor-1` — `dab1cf7f` (merged non-shipped pin states its definition-stability limit); `coderabbit minor minor-2` — `dab1cf7f` (shipped-default exception scoped to a version with no landing call); `coderabbit minor minor-3` — `dab1cf7f` (whitespace normalised; split call and spaced `::` caught); `coderabbit minor minor-4` — answered with its reason (comments are not stripped: a pattern over `//` can hide a real call after a `//` inside a string literal, so the scan matches call shapes only and the `{@link …#merge}` prose form does not match). Threads replied and resolved.

## Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling: true`) — reviewed `b878e261` with the marker `final_review_risk_coverage` (`kind=reviewed`, `coveredCommitId=b878e261`), 4 minors; every finding handled and every thread resolved, so the done exemption applies and no re-trigger was posted for `dab1cf7f` (the check on that head is `NEUTRAL`, the quota notice). Trigger history: `@coderabbitai review` at 2026-12-10T08:47Z.
- **sourcery** (optional) — **refused** on quota ("10,000 reviewed lines for this month; reviews resume 21 December 2026"), triggered at 2026-12-10T08:47Z; optional, so it gates nothing.

## Operator questions

1. "The lane's self-review is capped at 3 rounds… How should I proceed?" — options: "Run one more review round (Recommended)" and "Proceed to the pull request now"; selected **"Run one more review round (Recommended)"**. No other question was asked; no free-text operator message was received.

## Rule check

- **guard: none on this harness (unenforced)** — OpenCode has no pre-tool-use hook here, so nothing was enforced and `{guard_log}` carries no line for this run.
- The run's own actions, counted: 26 builds (all `in_process_fallback`, reason `unreachable`; none submitted, none killed), 9 commits, 1 force-free push sequence, 5 `rm` of a probe file and 1 `cp` of a PR body inside `.plan/` (no `cat`/`ls`/`grep`/`find`/`head`/`sed`), 3 sub-agent sessions (read-only reviews; rounds 2–4 ran the targeted Maven class through the canonical seam).
- Deviations, stated: (1) this progress file was not updated after rounds 2–3 until the reviewer named it (N11); corrected before the landing. (2) The first mutation evidence was produced before the test commit existed, so it is reported as "the tree of `424a0aa4` plus an uncommitted probe", not as a commit-only run. (3) `d467b008`'s body says the "three documented caller shapes are exhaustive" where the scan enumerates four forms; the correction is in the landing and the PR body, history not rewritten (N10). (4) `726970f2`'s subject reads as "ADR 021 refuted" while the body and the change say the opposite; history not rewritten (N5) and the PR title does not repeat it.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ`. Executor skew: `match`.

## Build server

- Setup preflight: **`down`** — reason `unreachable`.
- Per mechanism: `in_process_fallback` 26, `daemon_longpoll` 0. Every build fell back with the reason `unreachable` (`degraded`); the `build-routing` check answered `auto` (executor present in the worktree), and the routing client's per-build preflight produced the fallback. No build was retried as a launch fault and no job was killed.
- The runtime stamp carries no `runtime_stamp_reason`; `plugin_version` is `unknown` (the resolve seam reports none).

## Residue

- `plan-instance-header.schema.json:23` still describes `plan_facts_digest` without the shipped-default case; the file is pinned byte-stable by this plan's Standing Constraints, so the correction belongs to a plan that may change the schema.
- A comment that spells a call with its parenthesis still fails the tripwire by design (documented in the test Javadoc and in the answer to CodeRabbit).
- CodeRabbit's quota check on `dab1cf7f` is `NEUTRAL`; the qualifying review is the one on `b878e261` under the done exemption.
