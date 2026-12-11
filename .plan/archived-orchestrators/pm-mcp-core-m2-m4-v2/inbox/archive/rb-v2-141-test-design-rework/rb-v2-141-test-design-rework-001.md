envelope_version=1
sender_type=plan
sender_id=rb-v2-141-test-design-rework
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-10T12:02:47Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-141-test-design-rework
epic=pm-mcp-core-m2-m4-v2
pr=#835
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=4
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
```

Standing rules: r9, R02 R05 R06 R07 R08 R11 R17 R18 R19 R20. guard: none on this harness (unenforced).

# PLAN-V2-141 — the test-design rework

Merged with the merge-queue commit `8e294265` (PR #835, head `bd2b9d47`, base `main`).

## Deliverables

- **D1 — the scope read and the retention table.** Met, order `none`. ADR 034 and the 034 row in
  `doc/adr/README.adoc`, committed at `488e2508` before the first deletion (`1678e04c`); the population of F1, F5, F7 and
  S7 at the head with line counts, the empty-by-design table, the ADR numbered 034 (033 was the highest). No failing
  output is possible for a document.
- **D2 — one generated builder check per module.** Met, order `mutation-after`. `GeneratedBuilderContractTest` in
  `pm-core`, `pm-runtime`, `pm-workflow` (321 dynamic cases plus 3 `exclusionsAreNamed` guards); 25 hand-written classes
  (26 tests) removed, 10 kept with their reasons. Failing run: the committed fix mutated by a `CoverageMetrics` builder
  whose `line` setter drops the component — `expected line=3.0, was 0.0` in
  `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-10-094155.log`; passed at
  `a29855cf` (15110 tests) and at the merge head (15111).
- **D3 — the shared fixtures.** Met. `ProjectEnrolment` carries `@Builder(toBuilder = true)` (the operator's decision);
  the five `with…` helpers of `JobEnrolmentFixture` use it; `EnrolmentWiring` is the one home of the enrolment
  composition, held by `JobEnrolmentFixture` (full tree) and `EnrolmentFixture` (value-sized recovery fixture);
  `runtime-enrolment.adoc` and `runtime-job.adoc` updated. Order `none` (a refactor; its guard is the green suite).
- **D4 — the `@Nested` merges.** Met, order `none`. `QuestionLogStoreTest` (7 `@Nested` groups, 34 tests) and
  `ProjectResolverTest` (8 groups, 37 tests) replace 15 subclasses with no test method lost (method counts 34 and 37
  before and after); `JobDrainParticipantTest` and `WebTlsTest` moved to `@TempDir`; `RuntimeDrainTest` and
  `StartupSequenceTest` stay on `TestBases` because they bind the runtime's Unix-domain socket.
- **D5 — the result.** Met in content, **not met as written on one plan-level clause**. ADR 034 § The Result carries
  the three `verify -Ppre-commit` runs (432 s / 481 s / 397 s, median 432 s, host load 0.5–6.1), the `verify -Pcoverage`
  run (269 s), the per-module coverage (no module below ADR 024's figure; every module's JaCoCo check passed), the test
  counts with the explained differences, and the guides. The plan's clause "`verify -Ppre-commit` is not slower than
  about 235 s by more than the run-to-run variance" is **not met**: 432 s median on a host loaded at 3–6 with a suite of
  15111 tests against ADR 024's 10150; this plan adds no measurable time (three dynamic checks under a second), and the
  figure is reported so the regression is visible.

Per-head test runs: `pm-core,pm-runtime,pm-workflow` 13791 at `1678e04c`; `pm-core,pm-runtime` 10402 at `8f9dd40b`;
the gate 15103 at `42f88d7a`, 15110 at `a29855cf`, 15111 at `bd2b9d47`.

## Personas and skills

Per deliverable: `persona-implementer` (the spec's `Persona:` line), with the declared skills
`pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`,
`pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc` (read as standards). Every
self-review round and the PR-comment triage used `persona-code-reviewer`. No skill was added for surface drift; the one
file outside the declared surface is `pm-runtime/doc/developer/runtime-enrolment.adoc`, recorded in ADR 034.

## Hypotheses

- "The generated builder check can find every record with a builder by reflection without a hand-kept list" —
  **confirmed**: 164 `pm-core`, 82 `pm-runtime`, 75 `pm-workflow` records enumerated; three 4-component records are
  outside it (`verify.StageJobGroup` and `verify.UnitGraph.CycleScope` have no builder; `plan.PlanFacts` has a
  hand-written builder) and are named in `WITHOUT_LOMBOK_BUILDER`.
- "A `@TempDir` path stays under the Unix-domain socket limit for the classes that open no socket" — **refuted for the
  two remaining unit users**: `RuntimeDrainTest` and `StartupSequenceTest` bind `MachinePaths.socket()` and keep
  `TestBases`; the other two (`JobDrainParticipantTest`, `WebTlsTest`) moved to `@TempDir` (ADR 034).
- "`toBuilder` lets the guard helpers drop the fifteen-argument constructor" — **confirmed** in
  `JobEnrolmentFixture.java` (the five helpers now delegate).

## Findings

- Self-review round 1: 18 findings (2 blockers, 4 major, 8 minor, 4 info). Fixed in `608392eb`: distinct per-component
  placeholders, the `WITHOUT_LOMBOK_BUILDER` guard, `TestCountsBuilderContractTest` restored, `doc/Traceability.adoc`
  links repointed, the ADR figures corrected, `runtime-job.adoc` and `core-store.adoc` reworded, the `settleQueued`
  `finally` restored. Refuted: the cited log exists (under the hidden `.plan/`), and both `USER` constants are used by
  other tests.
- Self-review round 2: 7 findings. Fixed in `42f88d7a`: `CoverageVerdictBuilderContractTest` removed (the check carries
  it), the distinctness and depth-cap Javadoc corrected, the Result section revision-labelled. The "no build at the
  head" finding was a false positive (the gate at `094341` ran on the fixes).
- CodeRabbit (11 minor findings, head `42f88d7a`): 9 fixed in `a29855cf` (five classes restored where the check cannot
  carry the assertion — `LoadedProfile`, `HarnessProfile`, `WebState`, `InstanceInputs`, `LinkSpec`; the Windows path
  separator; fail-closed class loading; generator-drawn strings; the ADR claim, the 123 s coverage baseline, the shared
  evidence sentence); 1 answered (`inline-10`: the JDK `Proxy` is no hand-written fake); 1 answered with the added
  sentence (`inline-2`). All 11 threads replied to and resolved.
- Sonar on the merge head: 0 open new-code issues, quality gate passed.

## Reviewers

- `coderabbitai` (required, quota-limited, `review_complete_after_handling`): reviewed at `42f88d7a` (review id
  `PRR_kwDOVBd2NM8AAAABdjF5jg`, `final_review_risk_coverage` naming `42f88d7a`, kind `reviewed`); 11 findings, all
  handled; no re-trigger was posted for the later heads, and the quota policy did not apply because a qualifying review
  is on record.
- `sourcery-ai` (optional): refused both triggers — "your pull request is larger than the review limit of 150,000 diff
  characters". Recorded, not a gate.

## Operator questions

1. "Carried Open Item 1: where do the shared fixtures live?" — options: one fixture class per module / publish in
   `pm-core:tests`; selected **one fixture class per module**.
2. "Carried Open Item 2: add `toBuilder` to `ProjectEnrolment`?" — options: add / keep the constructor call; selected
   **add `toBuilder`**.
3. "Carried Open Item 3: how far does the generated builder check go?" — options: delete only where fully carried /
   replace all; selected **delete only where fully carried**.
4. "How should the run continue?" (after D3) — options: hand off at D3 / continue with D4 and D5 / skip D4; selected
   **continue with D4 and D5**.

No free-text operator messages were received.

## Rule check

- guard: none on this harness (unenforced).
- `executor-skew`: `match` (executor 0.1.2266 == lane 0.1.2266).
- `spec_source`: `ledger_worktree`; no `spec_differ` marker.
- Rule breaks by the run itself: one `dedicated` shell `ls` in the early exploration of the worktree (the lane's
  file-operation rule) — the file tools were used afterwards; one `sed`-produced temp file under `/tmp/opencode` for the
  first copy of the generated check, discarded in favour of the write tool. No build was run outside the build seam. No
  routing flag was set: every build reported `mechanism: in_process_fallback` because the daemon was unreachable.
- Restarts, killed sub-agents, re-dispatches: none; two self-review sub-agent rounds, both completed.

## Build server

`build_server: down` at setup (reason `unreachable`). Every build (the per-module test runs, the four measurement runs
and the merge-gate re-run) resolved `requested=auto, resolved=in_process, reason=unreachable`, so the per-mechanism count
is 0 `daemon_longpoll` / 17 `in_process_fallback`; no launch-fault retry and no `killed` job. `runtime_stamp_reason` was
not returned; `plugin_version` resolved as `unknown`.

## Residue

- The plan-level speed clause is not met on this host (432 s median; see D5).
- `verify.StageJobGroup` and `verify.UnitGraph.CycleScope` are 4-component records without a builder — a CLAUDE.md rule
  matter for a later plan, not changed here.
- The mailbox reported `no_mailbox` / `never_delivered` at all three reads: this is not an empty mailbox, and no item was
  delivered to `rb-v2-141-test-design-rework`.
- Sourcery refused the review on the diff size (optional reviewer).
