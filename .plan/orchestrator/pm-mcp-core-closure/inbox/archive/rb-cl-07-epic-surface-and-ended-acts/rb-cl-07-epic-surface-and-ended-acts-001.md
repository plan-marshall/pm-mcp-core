envelope_version=1
sender_type=plan
sender_id=rb-cl-07-epic-surface-and-ended-acts
epic=pm-mcp-core-closure
kind=landing
created=2026-12-12T14:48:12Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-07-epic-surface-and-ended-acts
epic=pm-mcp-core-closure
pr=#868
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-CL-07 — The epic's surface check and its acts on an ended epic

PR #868, merged as `900da1fc9a653992be91a640f8da09b7278e2b90`. Standing rules read: **s2 (2026-12-11), R01, R02, R05,
R06, R07, R08, R10, R11, R15, R18, R19, R20.**

## 1. Deliverables

- **D1 — the declared surface — met.** `DeclaredSurfaceTest` (13 tests at the first green, 19 at the head), order
  `test-first`: failing run at `d017641bf` against base `d9f4aa11` (log `maven-2026-12-12-093515.log`, the copied test
  does not compile: `EpicQueueRow`, `WorkspaceView`, `DeclaredSurface` absent), passed at `1a7ff068e`. The later
  refinement behaviours (`**/` zero segments, root module, empty module, `?`/class, padded entry) carry a
  `mutation-after` run: reverting the fix fails exactly `rootModule`, `globZeroSegments`, `emptyModule`
  (`maven-2026-12-12-130650.log`). Commit `1a7ff068e`; docs `374aa8acd`.
- **D2 — the staging check — met.** `EpicStagingCheckTest` (12 tests at first green, 15 at the head), order
  `test-first`: failing run at `073ee9b68` against base `d9f4aa11` (log `maven-2026-12-12-122424.log`), passed at
  `329120106`. Commit `329120106`; docs `56dd16af8`.
- **D3 — an ended epic refuses its acts — not met as written.** The guard, the closed list, the ended test (header
  `terminal` or a machine-scope terminal reason), the completeness test and the docs are delivered and tested
  (`EpicActGuardTest`, 8 tests at the head; order `test-first`: failing `649cd02e0` at `d9f4aa11`, log
  `maven-2026-12-12-123120.log`; passed at `127a833ba`). **Deviation:** the spec says an ended epic refuses *every*
  act; the operator decided (question, below) that chat stays read-only and offered, because the state catalogue
  specifies chat about ended work (`state-catalogue.adoc:97`). Every writing act is refused; chat is the documented
  exception. Commit `127a833ba`; docs `c3fdd12af`.
- **Build — met.** Quality gate (`verify -Ppre-commit`), `verify -Pcoverage` and `verify` of `pm-workflow` green:
  quality gate on the merge head `ae62811b6` (`maven-2026-12-12-142522.log`), coverage and verify on the source head
  `97a4bf758` (`maven-2026-12-12-142012.log`, `maven-2026-12-12-142146.log`); 10661 tests each. The quality-gate
  rewrites were reviewed and committed (`cb1e90116`, `5e593d173`, `22dcb5499`, `ffe2e533a`).
- **Sonar — met.** 0 open new-code findings on the merge head `ae62811b6`; quality gate `OK` (87.1% new-code
  coverage, 0.0% duplication, 0 hotspots).

Per-head test runs: `18a3da6f8` (10658), `97a4bf758` (10661), `ae62811b6` (10661). The PR body's **Test evidence**
section carries the same order per Done-when.

## 2. Personas and skills

Persona `persona-implementer` for D1–D3 (the spec's `Persona:` line). Domain skills read: `java-core`,
`java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc` (D1, D2); the same plus `ref-asciidoc`
(D3). No skill was added for surface drift; the `Expected Surface`'s `DeclaredSurfaceGenerator` hypothesis was not
needed (the tests use `Generators` directly for the generated plan/epic ids and fixture paths for the paths).

## 3. Hypotheses

- `act_not_available` is the code for an act the state does not offer — **confirmed** (`hypermedia-format/01:274`,
  `runtime-lifecycle/02:22`).
- The machine scope's `terminal_reason` is readable through a `pm-core` type — **confirmed**:
  `WorkflowStatus.terminalReason` (String; `TERMINAL_REASONS` = completed/cancelled/released).
- `WorkspaceView` as one value (tracked files, module directories, ignored paths) — **settled** and built.
- The `epic` package holds `EpicTokens` alone at the drafting read — **confirmed**; it still did at the head.

## 4. Findings

Self-review (persona-code-reviewer, 3 rounds, clear): M1 D2 population-contract test, M2 false "another epic" claim,
M3 DISP-16 deletion with an uncovered start-time clause, M4 R20 test data — all fixed in `ac4dd07fb`; minors m1
(`**/`), m2 (empty module), m4 (root module), m6 (guide population), m8 (recovery), m9 (controls), i7 (spec "provides")
fixed; m3/m7 documented. CodeRabbit (head `18a3da6f8`): **Major** chat-on-ended (fixed per the operator's decision,
`16af2e2f6`), Minor whitespace normalization (fixed, padded entries now refused), Minor glob ReDoS (fixed by a
linear-time glob matcher, `16af2e2f6`/`97a4bf758`), Minor derive-the-refusal-set (answered: the explicit set is the
spec's rule the completeness test enforces; deriving it would make the test vacuous). Sonar's own findings were fixed
in `f1c3acd30` and `97a4bf758`. No finding is open.

## 5. Reviewers

- **coderabbit (required, `review_complete_after_handling`):** reviewed head `18a3da6f8` (COMMENTED, formal review with
  a commit id); 4 findings, all handled (3 fixed, 1 answered). Its review is the review at any head of the PR, so no
  re-trigger was posted for the later heads.
- **sourcery (optional):** refused — monthly reviewed-line quota exhausted ("Reviews resume on 21 December 2026").
  Optional, does not gate the merge.

## 6. Operator questions

1. "Chat on an ended epic" — options: "Keep chat offered on an ended epic", "Refuse every act, as D3 says", "Stop and
   report". Selected: **"Keep chat offered on an ended epic"**. Implemented; D3 is reported as not met as written for
   that reason.

## 7. Rule check

- guard: none on this harness (unenforced); the guard log carries no line for this run.
- No rule was broken. `spec_source: ledger_worktree`, no `spec_differ`. `executor-skew: match` (0.1.2266 == 0.1.2266
  at setup; the executor version at landing is 0.1.2268).
- The one non-plan file touched, `pm-core/.../GateFactsSchemaParityTest.java`, is a quality-gate reindent and is in its
  own commit `5e593d173`.
- The base-evidence worktree `cl-07-epic-surface-and-ended-acts-base` was removed after a clean status; the plan
  worktree and branch were removed after the merge; the main checkout is at the merge commit.

## 8. Build server

- Setup preflight: `down` (`reason: unreachable`); the resolve result also reports `down`.
- Every build ran in-process: `mechanism: in_process_fallback` (the `[BUILD-SERVER] resolved build` line names
  `requested=auto, resolved=in_process, reason=unreachable`). No `killed` job, no launch-fault retry.

## 9. Residue

- D3's literal Done-when is not met (chat offered by the operator's decision); the guard and its docs implement the
  decision.
- Owed outside (R24; `doc/plans/owed-outside.adoc` does not exist yet, PLAN-CL-01 collects them): the assembly's
  `WorkspaceView` implementation and the routes/refusal registrations (`plan-marshall-mcp`); the `pm-mcp-clients`
  error-table entries; the admission at start and the `EpicActGuard` callers (PLAN-CL-08/09/10/11).
- CodeRabbit's review used the included allowance; later heads were not re-reviewed by it (the standing
  `review_complete_after_handling` exemption applies).
- ADR dates are `2026-12-12`; the template asks for the merge date.
