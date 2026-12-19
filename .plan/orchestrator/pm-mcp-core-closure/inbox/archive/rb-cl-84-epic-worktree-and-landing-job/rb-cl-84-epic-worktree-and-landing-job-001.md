envelope_version=1
sender_type=plan
sender_id=rb-cl-84-epic-worktree-and-landing-job
epic=pm-mcp-core-closure
kind=landing
created=2026-12-19T05:08:21Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-84-epic-worktree-and-landing-job
epic=pm-mcp-core-closure
pr=#1087
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-CL-84 — epic-worktree-and-landing-job (landing)

Standing rules: s5 (2026-12-17), R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. Spec read from `ledger_worktree` (`spec_source=ledger_worktree`, `spec_differ` absent). Executor-skew: `match` (executor 0.1.2304, lane 0.1.2304).

## 1. Deliverables

- **D1 — shared epic worktree and stranded-change guard: met.** Tests `EpicWorktreeTest` (creation, idempotent reuse, wrong-branch refusal, recreation after `.marshall/local/` deletion, uncommitted/unpushed refusals, adopted-change write, clean control, adapters, merge-divergence diff, clean-behind-remote control), `EpicArchiveLedgerTest` and `EpicWorktreeTest` are test-first; failing run at `d78007655` job `2409e1ffa99944588130a0c5558e633a` (missing classes), base evidence at `d9f4aa11` job `ac4210fc17db4893b62b19e6c635b348` (Maven log `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-git/maven-2026-12-18-225453.log`), passed at `cd1089479` job `bf014e7bd8694a57a61f3a73841d27b8`; final head `d4bd4516ae52712a4a2993b3026b1361f49dfff9` (code/prep fixes through `9e13873e8`, `59445739f`, `d4bd4516a`). The operator `adopt`/`teardown` verbs are owed outside to `plan-marshall-mcp`; the test models adoption externally and the guard verdict is real. `order: test-first`.
- **D2 — epic ledger resolver, epics-worktree lock, path rule: met.** Tests `EpicLedgerResolverTest` (confinement, side-effect-free `ledgerDirectory`, `ensureLedgerDirectory`, archived lookup, archived-symlink refusal), `LedgerPathsTest`, `EpicLedgerWriteLocationTest` (all five ledger stores, pre-switch matched control), `StagingSetsTest` agreement table, `EpicArchiveLedgerTest.crashAfterMoveResumesWithRealResolver`; test-first failing run `d78007655` job `18ac3559b70044a5939e67fd2b9a7ea4`, base evidence `d9f4aa11` job `9d3d815f2e304bf3816c883920745904` (Maven log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-18-230109.log`), passed at `0a95facbd` job `2f7726018a0747f9a6bebc4d3958cc43` (62 tests), final head green. `order: test-first`.
- **D3 — landing snapshot, paths rule, pull-request composition: met.** Tests `EpicLandingSnapshotTest`, `EpicLandingPlanTest` (empty snapshot, stray path refused naming it, two epics in one pull request, open PR reuse, variants, dispatch via port, membership derived from `PlanFacts.Axis.LANDING.variants()`); test-first failing run `d78007655` job `2de79ee14a5547339fe38fb78886575d`, base evidence `d9f4aa11` job `eac609fd4e7743e1b4cd4e3aa836caab` (Maven log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-18-230603.log`), passed at `b8d0a3657` job `ceb9ba242b8f4417a1a97feef692b3e1` (12 tests), final head green. PR open/reuse and real dispatch adapters are owed outside; `PLAN-CL-55 merge.dispatch` absent at head, dispatch goes through the declared port. `order: test-first`.
- **D4 — landing outcome, landing-state record/store, resync, `primary_checkout_behind`: met.** Tests `LandingOutcomeTest`, `EpicLandingStateStoreTest` (round-trip across restarted store, restarted failed state directly blocks its head and maps to failed attempt, same-head until new head/retry), `EpicLandingStateSchemaParityTest` (number max/min, canonical instant pattern and fractions, invalid calendar/time bounds, schema pin), `EpicBranchResyncTest`; test-first failing run `d78007655` job `6c291038081c4604abf45f263ac20732`, base evidence `d9f4aa11` job `6a5379cbb6eb45f594db425889eb998d` (Maven log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-18-231258.log`), passed at `7b3ec998b` job `543de5ce2d644eb08673b0884f8b0cb0` (19 tests), final green. The resync is a pure decision value tested as such (git execution adapters owed outside), and the state record deliberately carries no base-branch head: a default-branch advance wakes re-evaluation but does not release the same-head block, which is documented. `order: test-first`.
- **D5 — PLAN-CL-91 landing text corrections: NOT MET AS WRITTEN (deliverable 5).** Operator decision of 2026-12-18 kept `LandingDelivery.reconcile` refusing with `IllegalStateException` naming the plan and writing nothing. Corrected: ADRs `core-store/113` and `114` (principle in their own words, no `core-store/019` citation), `MailboxDelivery` Javadoc and one-status-read behavior, `core-store.adoc`, `08-epic-coordination.adoc` Plan Mailbox, `Traceability.adoc` reconciliation row, `LandingDeliveryTest.corruptStoreRefusesAndNamesThePlan`; caller loop registered in `doc/plans/owed-outside.adoc`. Tests `LandingDeliveryTest`, `MailboxDeliveryTest` green (30 tests) job `a0d6d62b8d2c45579effbd040f7f1e60`; `order: none` (statement/test-name corrections, no failing test required). **The third required text — the Done-when of archived PLAN-CL-91 under `.plan/orchestrator/` — lies outside this lane's write boundary and was not edited; it is owed to the orchestrator.** `deliverables_done=4` of `5`.
- **No claim that outruns the evidence: met, with residue reported.** Git/CI behaviours are tested against the contract's ports (EasyMock) or the real repository fixture; provider/assembly-only behaviours are listed as owed outside. Pre-existing host-dependent `AsciidocLinkCheckerTest` failures are excluded from local green runs and reported below.
- **Build: met on final head `d4bd4516ae52712a4a2993b3026b1361f49dfff9`.** `verify -Ppre-commit -Dtest=*Test,!AsciidocLinkCheckerTest -Dsurefire.failIfNoSpecifiedTests=false` (`--canonical quality-gate`) job `88245693f0004066956220d7c4be7406` green 542s; `verify -Pcoverage -pl pm-core,pm-workflow,pm-providers/pm-provider-git -am -Dtest=*Test,!AsciidocLinkCheckerTest` job `4655cca2324f444ba6f2f8729ff1341d` green (14,795 tests); `verify -Pintegration-tests -pl pm-core -am` job `5a5ef670d64c4dae81c94cf2c33da0b3` green (21 tests). The unfiltered pre-commit still has the two pre-existing host-dependent `AsciidocLinkCheckerTest` failures (`inRootCanonicalizationFailuresAreMissingTargets`, `outsideCanonicalizationFailuresAreOutsideRootWarnings`) that also failed on this host before this run (2026-12-18 21:08 logs); `LC_ALL=C` did not clear them (job `c0a1b0e7959e4921ad603766c5a5200e`). The spec explicitly allows targeted `-Dtest`/per-module runs with `--timeout`; coverage is limited to the touched modules. Per-head runs recorded for `cd1089479` (test-compile `d9c6b94a80e44ab58b6591df7d2066e8`, module-tests `62f1e78a83fb4b65853d0fa0b445d4bc`), `0a95facbd` (`2f7726018a0747f9a6bebc4d3958cc43`, 62 tests), `b8d0a3657` (`ceb9ba242b8f4417a1a97feef692b3e1`, 12), `7b3ec998b` (`543de5ce2d644eb08673b0884f8b0cb0`, 19), `f218852f4` (`a0d6d62b8d2c45579effbd040f7f1e61`, 30), `fc25024eb`/`107d265ea`/`d51ade012`/`89968db79`/`59445739f`/`d4bd4516a` gates and CI green. `verify` was not run unfiltered because of the same pre-existing test failures and the >1,500s host ceiling.
- **Sonar: met.** Read at `d4bd4516ae52712a4a2993b3026b1361f49dfff9` (`sonar read_open_issues`) confirmed 0 open issues, 0 security hotspots, analysis revision == head; `gate-status` OK (new coverage 90.3%, ratings 1, duplication 0.0%, hotspots reviewed 100.0%); `sonar-gate` `merge_allowed: true` (reason `no_open_issues`); `sonar-facts` rendered `sonar_open_new_issues=0`, `step.sonar-roundtrip.open_issue_rules=none`, `step.sonar-roundtrip.quality_gate_status=ok`. Earlier 8 open issues on `107d265ea` were fixed in commits (`d51ade012` and later), and 6 transient S1135 TODO comments introduced into a merged-main file by the quality-gate recipe were removed by moving the recipe suppression markers (`89968db79`); final count is 0.
- **Leftover of the PLAN-CL-91 landing: not fully met as written.** ADRs 113/114, mailbox liveness statements and reconciliation text/display name are corrected in this PR; the archived PLAN-CL-91 Done-when under `.plan/orchestrator/` still says the old wording and is outside the write boundary, owed to the orchestrator.

Per-head test runs are recorded in the progress file; every pushed head after the initial commits was covered by targeted tests and/or green CI; final local gates are green on `d4bd4516a`. The PR body carries the per-Done-when evidence and reference to the progress evidence.

## 2. Personas and skills

- D1: persona `implementer`; skills `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`. D2: `implementer`; same skills. D3: `implementer`; `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`. D4: `implementer`; `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc`. D5: `implementer`; same plus `ref-asciidoc`. `persona-code-reviewer` applied to both self-review rounds and every PR-comment triage; `persona-documenter` applied to the guides/ADRs/spec condensation. No unlisted domain skills were named by the spec; no skill was skipped.
- Surface delta (observations, not failures): new ADRs `core-store/128`, `core-store/129`, `workflow-epic/015` (renumbered from 013 after merging origin/main which took 013), `workflow-land/001`, `provider-git-primitive/015`; `doc/specification/filesystem-layout/03-project-store.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/store-schemas.adoc`, `doc/specification/state-catalogue/06-setup-epic-other.adoc`, `doc/specification/identifiers/01-general-rules-and-registry.adoc`, `doc/specification/store-schemas/...` date/docs merged from main; `ConfigFileKindPinTest` and `generated-builder-refusal-exceptions.txt` for the new schema/record; `EpicArchiveLedgerTest` real-resolver regression; `pm-runtime/.../ChangeLedgerRowStep.java` and main-merged files touched only by quality-gate recipe rebuild/rewrites and by the final marker fix (`89968db79`). Main branch merges (`1dbe8726a`, `731154e34`) brought unrelated main commits into the PR; no source of this plan was placed in `pm-runtime` except that shared rewrite.

## 3. Hypotheses

- "Required CI checks only" carried by `ci.checks`/`ci.pr-observe` — **refuted** at head: `CheckRuns.Check` has no requiredness member and `PullRequestObservation` carries only `mergeQueueRequired`; the required set is an input. D3 takes it as input.
- `PLAN-CL-55`'s `merge.dispatch` may not have landed — **corroborated** at head: absent; dispatch is through `EpicLandingPort.dispatch`.
- Changed paths enter as an input through `EpicLandingPort.BranchObservation`; adapter is `GitOperations.diff` — **confirmed**; adapter wiring owed to assembly.
- `ProjectResolver` recognises `_epics` — **confirmed**; assembly enumeration/orphan-sweep exclusion remains owed.
- The guard's two read ports are served by `GitOperations.status` and path-limited `logRange` plus `diff` (merge-base diff supplement) — **confirmed**; source docs and adapters updated.

## 4. Findings

- Self-review round 1: D2 pre-switch matched control added (`EpicLedgerWriteLocationTest.preSwitchLayoutWritesInPrimaryCheckout`); D4 direct cross-restart same-head readback added; broken links/stale `PM-WATCH-FS-4` references fixed; README updated; owed-outside caller-loop row appended; unused helper removed; Javadoc overclaim corrected; provider-git status-contract wording corrected. All fixed in `fc25024eb`/`107d265ea`.
- Self-review round 2 verified fixes and found three wording gaps (progress mailbox claim, provider status wording, README first-sentence); fixed in `107d265ea` and recorded honestly. It graded D5 not met as written (archived PLAN-CL-91 text outside boundary) and identified the resync pure-decision/adopt-owed form; both reported.
- PR review (CodeRabbit, required; qualifying reviews with marker `kind=reviewed` on prior heads):
  - 9 inline threads: item-number references, `landing.main` procedure reconciliation, archive date format wording, ledger path resolution side effects, archived-header confinement, PR-number schema maximum, worktree branch check, unpushed merge divergence/upstream wording, archived-path identity. Fixed code/docs/tests in `098679476` (or answered with stated reason for upstream base and archived identity); all threads answered and resolved.
  - 4 inline threads on merge head: single status read in `MailboxDelivery`, failed-landing reevaluation vs block wording, schema timestamp canonical fractions, merge-base scope for unpushed diff; fixed in `93e0e6504`/`9e13873e8`/`59445739f`; all threads answered and resolved.
  - 2 later inline threads: schema timestamp component bounds, stale-entry worktree recheck race; fixed in `59445739f` and `d4bd4516a`; answered and resolved.
  - Review-body/additional notes: schema membership hand-list is intentional (runtime schema not consulted; parity test pins); landing integration marked owed to assembly in guide; `queue_required` retry and Mailbox status semantics documented/fixed; variant membership derived from `PlanFacts.Axis.LANDING.variants()`. Response comment posted.
  - Final `review-gate`: `merge_allowed: true`, reason `all_handled`, 0 unresolved threads, 0 review-body findings, 0/0 handled.
- Sonar findings: 8 initial open issues fixed in code (`EpicLandingState` matcher rename, `EpicBranchResync` constant, `EpicLedgerResolver` record/pattern/constant, test throws, assertThrows lambda); later 1 S1858 fixed; transient 6 S1135 TODOs from the merged-main quality-gate recipe removed by moving `cui-rewrite:disable` markers (`89968db79`). Final open count 0.
- No assertion was weakened and no pre-existing assertion was removed; assertion-message scan and schema/parity/builder-contract tests passed.

## 5. Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling=true`): triggered once `@coderabbitai review` (2026-12-19 00:26Z); reviews with `final_review_risk_coverage` markers `kind=reviewed` and covered heads including `107d265ea`, `1dbe8726a`, `ef7adf657`, `89968db79`; every finding handled and every thread answered/resolved; no re-trigger after later heads per policy; final review-gate accepts. No escalated trigger was needed.
- **sourcery** (optional, quota-limited): triggered once `@sourcery-ai review`; refused because PR exceeds its 150,000-character review limit (00:26:46Z); optional, not gating; no further status required.

## 6. Operator questions

None asked in this run. The spec carries the operator decision of 2026-12-18 (keep `LandingDelivery.reconcile` refusal) and the 2026-12-11 orchestrator decisions; no free-text operator messages were received.

## 7. Rule check

- `guard: none on this harness (unenforced)`. No guard refusal exists; all shell/build actions were performed through the resolved executor/CI and git operations; no claim of "all kept" is made.
- One rule deviation to report: merge commit `1dbe8726a` carries git's conflict-note lines after the required trailer (the trailer is present, but not the final line); it was not force-pushed/amended because forced rewrite is forbidden. Subsequent merge commit `731154e34` and all normal commits end with the exact trailer. No other rule break known; `.plan/orchestrator` was not edited by the lane (only brought in by merging origin/main); `.plan/temp` and returned ci-body slots were used; temp/base worktree was removed cleanly (`cleanup_owed=false`).
- `spec_source=ledger_worktree`; `spec_differ` absent; executor-skew `match` (0.1.2304 / 0.1.2304); build server `ready`.
- Residue: D5 archived PLAN-CL-91 text (orchestrator); the pre-existing host `AsciidocLinkCheckerTest` failures; production adapters/wiring/unit text/verbs/CLI variants/assembly completion for `landing.main` and archived-path identity grouping owed outside to `plan-marshall-mcp`/`pm-mcp-clients` and the provider epics.

## 8. Build server

Setup preflight: `ready`. Every routed build used `daemon_longpoll` (mechanism reported on each `[BUILD-SERVER] resolved build` line); no `in_process_fallback` and no degraded build. One quality-gate job (`ca05910225444000bde8716e39a5be17`) timed out at its 580s explicit bound under host load and was retried with `--timeout 900` (`875bd821211642ac9df637f5877a0453`, green 540s); later quality-gate runs also completed green (`67b3ec8a...` 607s, `8772f9c8...` 643s, `f1903681...` 554s, `39b95564...` 555s, `72bd524a...` 541s, `c4ed7a0d...` 587s, `88245693...` 542s). No killed job; no `runtime_stamp_reason` was carried. A base-evidence detached worktree at `d9f4aa11` was used for the failing base runs and removed cleanly; `cleanup_owed=false`.

## 9. Residue

- D5: archived PLAN-CL-91 Done-when text outside `.plan/orchestrator` write boundary — owed to the orchestrator (deliverable reported not fully met as written).
- Owed outside to `plan-marshall-mcp` / `pm-mcp-clients`: unit text and primitive registrations for `epic.commit-ledger`, `epic.landing`, `epic.next-work`'s `ledger_unlanded` branch; `pm-operator epic-worktree adopt` and `teardown` routes; rendering of the hold and `primary_checkout_behind`; assembly worktree-location choice; CLI variant; per-file diff/PR-open/dispatch adapters; caller loop on refused `reconcile`; main-push base-branch completion observation and resync recovery; assembly coordination for archived-path epic identity.
- Pre-existing host-dependent `AsciidocLinkCheckerTest` failures remain unrelated to this plan.
