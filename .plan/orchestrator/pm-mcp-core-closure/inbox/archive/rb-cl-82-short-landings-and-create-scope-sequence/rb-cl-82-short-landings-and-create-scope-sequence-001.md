envelope_version=1
sender_type=plan
sender_id=rb-cl-82-short-landings-and-create-scope-sequence
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T23:11:53Z
revision=1
amended=2026-12-22T14:06:08Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-82-short-landings-and-create-scope-sequence
epic=pm-mcp-core-closure
pr=#1159
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

PR #1159 was merged through the merge queue at head `dc0f14491e30e2d65b6540156fa059ac90660e69`; merge commit `0b71cd46abfb0ddc8f74adb5f07fd47b82ceb1a2`. `main` now points at the merge commit. The worktree was removed on a clean status, the local and remote branch were pruned, and no base-evidence worktree remains (`cleanup_owed=false`).

## 1. Deliverables

- **D1 — short-landing git primitive and decision sequence — partially met.** The primitive, `ShortLanding`, pull-request handoff and the refusal codes are built and reviewed. The exhaustive kind x landing test matrix remains incomplete and `ShortLandingGitPrimitiveTest` now covers setup on a branch, unit on the base, removal under `landing.files`, base-equal replay refusal, path refusal, worktree cleanup and primary-checkout preservation. `order: test-first`; tests `ShortLandingTest`, `ShortLandingGitPrimitiveTest`; failing run commit `d9f4aa11`, output identifier `pm-core,pm-workflow,pm-runtime,pm-providers/pm-provider-git/maven-2026-12-21-222737.log` (detached base worktree, committed tests copied); commits `da5dd224b`, `d33c2d066`, `370c94bae`, later review fixes in `6c5b07d7d`, `85e4f1b7c`, `76d181fe1`, `a469fac32`, `e0fbc382a`. The PR body's **Test evidence** section is the durable record.
- **D2 — wait, outcomes, hold and in-flight state — partially met.** `ShortLandingWait` (observation-stamped `LandingOutcome`, `landing_failed` hold causes and acts, failed-head retry block, `give_up` refused for `unit`, `EpicLandingPort.dispatch` EasyMock test), `LandingOutcome` cancelled/no-merge-commit handling and the framework-free `ShortLandingStates` holder are built. The workspace-scope instance source/callers and a stall-bounded queue wait are owed to the assembly. `order: test-first`; tests `ShortLandingWaitTest`, `LandingOutcomeTest`; failing run commit `d9f4aa11`, same output identifier; commits `e56ae3ca3`, `d33c2d066`, `370c94bae`.
- **D3 — create-scope sequence and reconcilers — NOT BUILT / not met.** Only the documented disclosure and the two SPI declarations (`CaptureRefPort`, `ReferencesCreatePort`) exist (`pm-workflow/doc/developer/workflow-start.adoc`, ADR `workflow-start/001`, PR body); commit `5d1b3063f`.
- **D4 — Unicode and bounds stages — met for the built stages.** `UnicodeStage` removes hidden characters once, normalises NFC and keeps the NFKC copy for detection only; `BoundsStage` clamps with reports. Per-record schema bounds wiring is owed. `order: test-first`; test `IngestionValidatorStagesTest`; failing run commit `d9f4aa11`, same output identifier; commit `eb4a19d79`, later hosted clamp/regex fixes in `a469fac32`, `e0fbc382a`.
- **D5 — cleaning mode, rule table and spotlighting — partially met.** Cleaning/refusing modes, the compiled seven-pattern rule table, Base64 first-ten valid-UTF-8 runs, removed-content scan with review-bot skip, per-delivery nonce and untrusted wrapping are built. The delivery's seven patterns are this plan's compiled placeholder because the specification names rule families and no patterns; the effective review-bot catalogue `footer_patterns`, server-derived link origins and record-schema bounds wiring are documented as owed. `order: test-first`; tests `RuleTableStageTest`, `SpotlightStageTest`, `IngestionValidatorStagesTest`; failing run commit `d9f4aa11`, same output identifier; commit `eb4a19d79`, earlier review/Sonar fixes in `6c5b07d7d`, `85e4f1b7c`, `a469fac32`, `e426e6d16`, `0dcd6bc9e`, `e0fbc382a`.
- **D6 — PLAN-CL-84 landing leftovers — partially met.** `EpicLedgerResolver` is bound to the shared epic worktree and exposes indeterminate archived lookups; `LedgerPaths` normalises and rejects non-normal paths; `EpicLandingPlan`, `EpicLandingState`, `EpicBranchResync`, `EpicWorktree` and `ChangeLedgerRowStep` fixes and ADR 035 rows are built (deviations: six `cui-rewrite:disable` markers remain with ADR 035 class (c) reasons and `@SuppressWarnings`; generator conversion half unchanged). `order: test-first`; tests `EpicLedgerResolverTest`, `EpicLedgerWriteLocationTest`, `LedgerPathsTest`, `EpicLandingStateStoreTest`, `LandingOutcomeTest`, `EpicLandingPlanTest`, `EpicBranchResyncTest`, `EpicWorktreeTest`, `CatchAuditAdrTest`; failing run commit `d9f4aa11`, same output identifier; commits `04ec287d4`, `d33c2d066`, later merge/row re-derivation in `603284f0a`, `f188d20d3`.
- **D7 — watch item and wired-caller register — met.** Docs only (`doc/implementation-watch/phase-workflows.adoc`, `doc/plans/owed-outside.adoc`); `order: none`; commit `a2bdf8037`.
- **No claim outruns the evidence — met.** Owed items are named in the PR body, implementation watch and this report.

Per-head verification evidence: targeted tests on pushed/reviewed heads used `6b24a8ed...log` (42), `a7c89295...log` (5 assertion scan), `e92d4c66...log` (33), `a099aa26...log` (11), `a0584713...log` (49), `2fcaa862...log` (212 after main merge), `95324890...log` (3 CatchAuditAdr), `53b9af0d...log` (14 SpeechTranscription); CI runs `51054862700` on `0dcd6bc9e`, `51065614196` on `f188d20d3` (rerun after unrelated SpeechTranscription race), and `51071711173` on `dc0f14491` all passed full build, integration tests, quarkus alignment and Sonar check; merge-group run `51074846066` passed. The PR body's **Test evidence** section is the durable record.

## 2. Personas and skills

- Implementation and PR: `persona-implementer`; self-review rounds: `persona-code-reviewer` sub-agent; reviewer triage: `persona-code-reviewer`.
- D1/D2/D4/D5/D6 skills named by the spec: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`, `cui-logging` (D2/D5) and `pm-documents:ref-asciidoc` (D5); D7 names none. No surface-drift skill was added.

## 3. Hypotheses

- D1 change sets per kind — confirmed (`ShortLandingKind`, State Catalogue § Short Landings).
- D2 `LandingOutcome`/`EpicLandingPort` landed — confirmed (`LandingOutcome`, `EpicLandingPort` in `pm-core`).
- D3 `CreateScopeSequence` and reconcilers — not built by this plan, disclosed.
- D4/D5 concrete bounds and rule lists stated by the spec — refuted: the spec states families only; `BoundsStage` takes bounds as input and `RuleTableStage` compiles this plan's seven patterns; catalogue footer/allowlist wiring is owed.
- D6 resolver/ledger/landing-state changes — implemented with the recorded deviations above.

## 4. Findings and review cycle

- Self-review rounds recorded in the progress file: round 1 fixes in `d33c2d066`; remaining open items at the round limit were D3 not built, in-flight workspace source/callers owed, D6 marker/deviation items, and the rule/footer/allowlist/bounds wiring owed; `self-review: budget-exhausted` is reported, not `clear`.
- CodeRabbit (quota-limited, `review_complete_after_handling`) produced qualifying reviews across the current review cycle; every inline thread was triaged, replied to with a fix commit or stated reason, and resolved (0 unresolved threads). Review-body finding total 1, handled 1; `review-gate` at `dc0f14491` reported `merge_allowed: true` (`all_handled`). Fixes: branch resume/application and base-equal refusal; clearing pre-commit originals after commit; code-span-preserving cleaning and post-clamp re-clean/re-clamp; checked nonce suffix termination; footer regex simplification; symlink and worktree confinement, PR head binding and ADR/line audits. The effective review-bot catalogue `footer_patterns` injection, workspace freshness/footprint enforcement and remaining archive/state/base-binding contracts are recorded as owed/architecture follow-ups rather than claimed built.
- Sourcery (optional) refused on the PR line limit; recorded as an optional refusal with no code finding.
- Sonar final read at `dc0f14491`: `open_issue_count: 0` confirmed; quality gate `OK`; new-code coverage `81.8%`; final review-gate body disposition supplied and handled.

## 5. Reviewers

- `coderabbit` (required): quota policy elapsed and re-triggered on a later head; qualifying review on record; all findings handled and threads resolved; `review-gate` `merge_allowed: true` on the merge head.
- `sourcery` (optional): refused on line limit; non-gating, recorded.

## 6. Operator questions

None asked. No merge-authorization question was needed once CI, Sonar and the review gate were green.

## 7. Rule check

- Guard: `none` on this harness (`unenforced`).
- `spec_source: ledger_worktree`; no `spec_differ`.
- `executor-skew: match` at setup (`0.1.2304`); landing resolve reports executor `0.1.2311`.
- Base integration used `git merge origin/main` (including `619c1a451`, `603284f0a`, `dc0f14491`) and never rebase or force-push; every commit carries the resolved trailer; temporary material stayed under `.plan/temp/`; no direct `gh`/`glab` and no direct Maven wrapper/build invocation in the final run (one command per executor call).
- Earlier shell-read deviations recorded in the prior progress record remain recorded there.

## 8. Build server

Initial preflight reported `down` (`unreachable`) and early builds fell back in-process; the runtime later became ready and the final routed builds completed through the daemon (`daemon_longpoll`), with CI green on the merge head.

## 9. Residue

- No merged-worktree or base-evidence residue; worktree removed, branch pruned local and remote, main at `0b71cd46abfb0ddc8f74adb5f07fd47b82ceb1a2`, `cleanup_owed=false`.
- Remaining product gaps are intentional and recorded: D3 `CreateScopeSequence`/reconcilers not built; D1 kind x landing test matrix partial; D2 workspace-scope in-flight source/callers and stall-bounded wait owed; D4 per-record bounds wiring; D5 effective review-bot `footer_patterns`, server-derived link origins and bounds wiring owed; D6 ADR 035 suppression deviations/generator half; all assembly wiring (short-landing sub-workflows/registration/routes, hold rendering, CLI variants) recorded in the PR body **Owed outside** and the implementation watch.
