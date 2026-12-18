envelope_version=1
sender_type=plan
sender_id=rb-cl-52-finalize-prune-and-step-order
epic=pm-mcp-core-closure
kind=landing
created=2026-12-17T20:51:49Z

# PLAN-CL-52 landing — finalize prune and step order

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-52-finalize-prune-and-step-order
epic=pm-mcp-core-closure
pr=#1038
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

PR #1038, merge commit `2f18acb705a0dc0cb7ff9e773b968032e61975b2` (merge queue, lane plan id
`rb-cl-52-finalize-prune-and-step-order`). All six deliverables are met. The run used standing rules
`.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` revision **s5 (2026-12-17)**; rules applied: R02, R05, R06,
R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20.

## Deliverables

The PR body's **Test evidence** section is the durable per-Done-when record.

- **D1 — met.** Tests `NoProductionDeltaPruneTest`, `CompositionRulesTest`, `CompositionRuleEvaluatorTest`; order
  `test-first`; failing at `820d9a5c` (`maven-2026-12-17-094949.log`, `maven-2026-12-17-094755.log`); passed at
  `19ed096d5` (`maven-2026-12-17-095107.log`). Commit `19ed096d5`. `no-production-delta` revision 6 now prunes only when
  the realized footprint is fully matched by known non-production globs (`globs: ["**"]` + `except`), so unknown suffixes
  and build scripts keep the step; ADR workflow-plan/034, guide, Traceability and package watch links updated; package
  row `blocked` on owed `default:land-files`.
- **D2 — met.** Test `FinalizeStepOrderTest`; order `test-first`; failing at `820d9a5c`
  (`maven-2026-12-17-100142.log`); the two-kept-steps control already held at `820d9a5c` (reported **held**); passed at
  `9bee22db1` (`maven-2026-12-17-095905.log`). Commit `9bee22db1`. `PlanInstanceComposer.withLandingStepPrune` prunes
  the unbound landing step only when both paired steps are present.
- **D4 — met.** Tests `EnginePortsTest.requestArguments`,
  `SubprocessJobRunnerTest.EnginePort.argumentsReachResolve`, `EngineEventTest`; order `test-first`; base failure at
  `820d9a5c` was compile-time (`maven-2026-12-17-100724.log`: `StartRequest` had three components and no builder;
  pm-workflow and pm-runtime were skipped in that base run — honest limit), so `argumentsReachResolve` was not
  individually red at base; passed at `b25e8d53b` (`maven-2026-12-17-100629.log`) and in the final gates. Commit
  `b25e8d53b`. `StartRequest` carries the validated argument map; assembly mapping into the verified job target is
  listed as owed to `plan-marshall-mcp`.
- **D3 — met.** Tests `MutationStepTest`, `SurvivingMutantsSectionTest`, `FindingCodecTest`,
  `FindingSchemaParityTest`; order `test-first`; failing at `820d9a5c` (`maven-2026-12-17-102333.log` no `MutationStep`,
  `maven-2026-12-17-102417.log` no `FindingCodec`/`FindingType`) — both compile-time failures with runtime tests skipped
  because the step and member did not exist at base (honest limit); passed at `5018f97a3`
  (`maven-2026-12-17-102216.log`) and in the final gates. Commit `5018f97a3`. The finding record adds `source: mutation`
  and nullable `finding_type`; `MutationStep` starts the verb only over an **EasyMock `JobStarter` double** (no real
  mutation build job was run), files non-blocking findings through the `FindingFiler` seam, returns `not_derived` on the
  result without filing it, preserves exclusions and overload signature/start line, and renders `## Surviving Mutants`.
- **D5 — met.** Order `test-first` for the narrowed LAZY audit sites: failing at pre-change tree `5018f97a3`
  (`maven-2026-12-17-103816.log`: 2 propagation tests fail, 5 evidence tests pass); passed at `abcee192a`
  (`maven-2026-12-17-103910.log`, `maven-2026-12-17-104113.log`). Commit `abcee192a`. `CLAUDE.md` diff is only the
  two-line bullet removal and `.opencode` mirror refresh; ADR 035 no longer cites `CLAUDE.md`/R20 and records every
  kept site's verdict, class, method, current line and evidence. The two `AuditSink.append` sites are narrowed to
  `UncheckedIOException | StoreRefusal`; `SubprocessJobRunner` settles in `finally`; `StageRunner` guards
  self-suppression; `IsolationStage` stays NECESSARY with a real narrowing test; port contracts corrected.
- **D6 — met.** Order `test-first`; `JobPrivateDirectoriesTest.removesThroughASymbolicLinkBase` fails at `abcee192a`
  (`maven-2026-12-17-104358.log`) and passes at `078c1e9f2` (`maven-2026-12-17-104501.log`). Commit `078c1e9f2`. ADR 035
  `SubprocessJobRunner` lines/classes/methods re-derived (updated again after the runtime merge: final rows
  `1692/1760/2020/2029/2055/2231/2240/2272/2289/2606`); the three `plan-marshall-mcp` register rows added; linked-base
  behavior agrees and is tested.

Final head `09d83ab9d` build gate (after merging `origin/main` `c1bbb979e`): `verify -Ppre-commit` pm-core+pm-workflow+
pm-runtime `maven-2026-12-17-195842.log` green (17,040 tests); `verify -Pcoverage` same modules
`maven-2026-12-17-200657.log` green (17,040 tests); `verify -Pintegration-tests -pl pm-core -am`
`maven-2026-12-17-201246.log` green (22 tests); `verify -pl pm-workflow -am`
`maven-2026-12-17-201455.log` green (12,701 tests); `test -pl pm-runtime -am`
`maven-2026-12-17-201759.log` green (12,933 tests). CI runs `50144453751`/`50144454017`/`50144454648` all green on
`09d83ab9d`. Earlier merged head `3f6019f1b` had the same five green logs (`192310/193200/193714/193934/194211`).

**No claim outruns evidence:** the mutation start is proved only over an EasyMock double; D2 control is reported held;
D3/D4 base failures, including the skipped modules in the D4 base run, are reported as compile-time limits; D5's
`AuditSink`/`SubprocessJobRunner` tests are the evidence; the canonical PIT template, `default:land-files` descriptor,
`finalize.land-files` unit text, mutation/`review-code` unit text, `PrimitiveJobs` argument mapping and the three
assembly wiring rows remain owed outside.

## Personas and skills

Persona `plan-marshall:persona-implementer` was applied for deliverables 1–4; deliverables 5–6 followed the same
implementer lane. Skills read/loaded: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`,
`pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc` (and the
lane contract `plan-marshall-runbook-lane`). No extra skills were added beyond the declared sets.

## Hypotheses

- D1: `default:mutation` is the composed element id and `Disjoint` took positive globs only at `820d9a5c` —
  **confirmed** (later inverted to the fail-closed `globs: ["**"]` + known non-production `except`).
- D2: `header.steps().phase6()` already omits the unbound landing step — **refuted** at base; `PlanInstanceComposer`
  both steps stayed kept and `ORDER_UNIQUE` fired, so `withLandingStepPrune` was added; the two-kept-steps control held.
- D4: no argument reached a job through the port at `820d9a5c` and `SubprocessJobRunner.start` already handed the whole
  request to `PrimitiveJobs.resolve` — **confirmed** (`JobStarter.java`, `SubprocessJobRunner.java`).
- D3: no `mutation`/`mutant`/`surviving_mutant` symbol and no mutation finding source existed at `820d9a5c` —
  **confirmed**; the finding schema/enum extension was built.
- D5: the ADR catch table was stale and `IsolationStage`/port-contract verdicts needed real evidence — **confirmed**;
  two LAZY `AuditSink.append` sites narrowed to `UncheckedIOException | StoreRefusal`, `IsolationStage` restored to
  NECESSARY with a narrowing test, other rows recorded with current lines.
- D6: the owed-outside register lacked the onboarding/archive/event-announcer rows and `JobPrivateDirectories` skipped a
  linked base while `OnboardingEntries` followed it — **confirmed**; both fixed and tested.

## Findings

- Self-review: 3 rounds (cap reached; `self-review: budget-exhausted`), recorded in the progress file. Round 1 fixed
  `IsolationStage` classification, added StageRunner narrowing test, `NOT_DERIVED` marker, D4/D5 port contracts, removed
  the 2-arg `Disjoint` compatibility ctor, documented the argument grammar, removed tautological assertions and stale
  docs. Round 2 restored `IsolationStage` as NECESSARY with the preparation-hook test, corrected `Disjoint` root globs
  and rule revision 6, `.opencode` mirror, package index `blocked`, and compile-only base limits. Round 3 fixed the
  unpaired landing-step prune guard, ADR 034/035 prose, and generated test data; fixed in `d850fd170`.
- CodeRabbit review on `d850fd170` (12 inline + architecture findings): all inline threads fixed or answered in
  `6634cc7ff` and resolved; direct fixes included `StoreRefusal` handling, unknown-suffix fail-closed rule (inverted
  globs), StageJob/SupervisorEnvironment contracts, ADR wording, and all 21 Sonar issues. Unfixed maintainability notes
  (derive catch inventory, derive mirrored finding vocabularies, derive builder refusal classification) were answered
  with stated reasons (operator review-maintained ADR, parity tests already guard mirrors, no build plugin/scope change).
  Architecture FindingCodec rollback was answered as the R13/plan in-place version-1 decision under pre-1.0 no-shim
  policy; the compatible rollback view is an operator-upgrade concern recorded in the review response.
- CodeRabbit reviews on `4b4028fa3`, `261ea05fd`, `0ce2401f9`: all inline threads fixed and resolved across
  `2229a065d`, `3ef6dd964`, `0ce2401f9`, `c95f39fdf` (settlement in `finally`, `StageRunner` self-suppression,
  killed-timeout convention Javadoc, exclusions kept when not derived, overload signature/start-line preservation and
  rendering, ADR enforcement wording, Sonar S3776/S3358). Final `review-gate` reports 0 unresolved threads, 0 body
  findings, 0 handled, `merge_allowed: true` (`all_handled`), with `--required-reviewer coderabbit`.
- Sonar: initial read at `d850fd170` had 21 open new-code issues (all fixed in `6634cc7ff`/`029a0a8fe`); final read at
  `09d83ab9d` is `count_status: confirmed`, `open_issue_count: 0`, `open_issue_rules: none`, gate OK (91.7% new-code
  coverage, 0 hotspots); no dismissal was made.

## Reviewers

- **coderabbit** (required; `quota_limited=true`, `review_complete_after_handling=true`): qualifying reviews on record
  for `d850fd170`, `4b4028fa3`, `261ea05fd` and `0ce2401f9` (marker `kind=reviewed` and formal reviews); every finding
  handled; thread replies resolved with commits; no re-trigger was posted after the last push because the qualifying
  review + handled findings satisfy the standing authorization (`review_complete_after_handling`); final head
  `09d83ab9d` has the same content in the reviewed files apart from merge commits and pipeline fix; `review-gate`
  allows merge. Trigger comment `@coderabbitai review` posted at PR creation (comment `7808268579`).
- **sourcery** (optional; quota-limited): refused with "larger than the review limit of 150,000 diff characters"; not
  required, so no wait/retry applied; recorded.

## Operator questions

None asked. No free-text operator messages were received.

## Rule check

`guard: none on this harness (unenforced)`. `resolve` read the spec from `spec_source: ledger_worktree`; no
`spec_differ`. `executor-skew`: `match` (`executor 0.1.2268`, lane `0.1.2268`). File edits used the Write/Edit tools and
reads used Read/Grep/Glob; builds used the Maven helper verbs; CI used the `ci` verbs; Sonar used `sonar`/`sonar_rest`
verbs. Disclosed deviations: two shell `grep` invocations during early D3/D5 investigation (instead of Grep tool) and
one read-only `gh run list` diagnosis when a conflicting PR showed no new Actions run; no shell `cat`/`find`/`ls`/temp
redirects, no `git grep`, no prohibited git commands (merges used merge commits with trailer; no rebase/reset/stash/
force push; staged explicit paths only). All commits carry
`Co-Authored-By: plan-marshall <noreply@cuioss.de>`. Base evidence worktree was clean before non-force removal;
worktree and branch were cleaned with the sanctioned verbs and main updated to `7abe37b4dd`.

## Build server

`build_server: down` (`reason: unreachable`). Every routed build used `in_process_fallback` (`mechanism` from the
`[BUILD-SERVER] resolved build` lines); no `daemon_longpoll` build. No killed build job remained; the two server
restarts interrupted a background coverage/pre-commit wait and the commands were rerun to green.

## Residue

Owed outside `plan-marshall-mcp`: `default:land-files` roster descriptor, `finalize.land-files` unit text, canonical
PIT template, mutation-step unit text, `review-code` unit text, mapping `StartRequest` arguments into the verified job
target in `PrimitiveJobs`, and assembly wiring of `ProjectRecovery.withOnboardingEntries`, `PlanArchiveRecoveryStep`
and the two-argument `RuntimeControl.EventAnnouncer` (three rows in `doc/plans/owed-outside.adoc`).
`finalize-prune-and-land-files` remains `blocked` on the owed `default:land-files` work. The `review-gate` and `sonar`
facts at the merge head are 0 unresolved threads, 0 body findings and 0 open issues. The `.plan/local` base worktree
and branch were removed.
