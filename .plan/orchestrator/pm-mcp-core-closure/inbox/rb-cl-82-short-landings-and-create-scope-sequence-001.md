envelope_version=1
sender_type=plan
sender_id=rb-cl-82-short-landings-and-create-scope-sequence
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T23:11:53Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-82-short-landings-and-create-scope-sequence
epic=pm-mcp-core-closure
pr=#1159
merge_state=open
cleanup_owed=false
deliverables_total=7
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:blocked,merge:blocked
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

guard: none on this harness (unenforced)

PR #1159 is open and **unmerged** (blocked). Standing rules read: s5, R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20, R24.

## 1. Deliverables

- **D1 — short-landing git primitive and sequence — partially met.** The git half and `ShortLanding` are built; the exhaustive kind x landing matrix is not fully covered by tests and the worktree removal on a dirty failure exit is not proved. `order: test-first`; tests `ShortLandingTest`, `ShortLandingGitPrimitiveTest`; failing run commit `d9f4aa11` output `pm-core,pm-workflow,pm-runtime,pm-providers/pm-provider-git/maven-2026-12-21-222737.log` (detached base worktree at `d9f4aa11`, committed tests copied); commits `da5dd224b`, `d33c2d066`, `370c94bae`. PR body **Test evidence** carries the same line.
- **D2 — wait, outcomes, hold, in-flight state — partially met.** `ShortLandingWait` (stamp from observation, hold causes/acts, retry block, `give_up` refused for unit, `EpicLandingPort.dispatch` EasyMock test) built; the in-flight holder's workspace-scope source/callers and a stall-bounded wait are owed. `order: test-first`; test `ShortLandingWaitTest`; failing run commit `d9f4aa11` output same identifier; commits `e56ae3ca3`, `d33c2d066`, `370c94bae`.
- **D3 — create-scope sequence and reconcilers — NOT BUILT.** Only docs, proposed ADR `workflow-start/001` and unused SPI ports `CaptureRefPort`/`ReferencesCreatePort`; commit `5d1b3063f`.
- **D4 — Unicode and bounds stages — met.** `order: test-first`; test `IngestionValidatorStagesTest`; failing run commit `d9f4aa11` output same identifier; commit `eb4a19d79` (+ `d33c2d066`, `370c94bae`). Per-record schema bounds wiring is owed.
- **D5 — cleaning mode, rule table, spotlighting — partially met.** `order: test-first`; tests `RuleTableStageTest`, `SpotlightStageTest`, `IngestionValidatorStagesTest`; failing run commit `d9f4aa11` output same identifier; commit `eb4a19d79`. The specification lists no closed rule patterns and no footer table: the seven patterns and footer regex are this plan's compiled list, reported as a gap; the review-bot catalogue `footer_patterns` and link origin allowlist are owed.
- **D6 — PLAN-CL-84 leftovers — partially met.** Fixed (b) by constructor binding to `.marshall/local/worktrees/_epics` plus a refusal test in `EpicLedgerWriteLocationTest` (pm-core cannot reference `pm-provider-git`'s `EpicWorktree`), (c), (d) value-returning lookup + normalised `LedgerPaths` with `..` rows, (e), (f) decision test, (h), live-text check; deviations: the six `cui-rewrite:disable` markers remain beside `@SuppressWarnings` and the six ADR 035 class (c) rows, and the generator-conversion half of (f) is unchanged. `order: test-first`; tests `EpicLedgerResolverTest`, `EpicLedgerWriteLocationTest`, `LedgerPathsTest`, `EpicLandingStateStoreTest`, `LandingOutcomeTest`, `EpicLandingPlanTest`, `EpicBranchResyncTest`, `EpicWorktreeTest`, `CatchAuditAdrTest`; failing run commit `d9f4aa11` output same identifier; commits `04ec287d4`, `d33c2d066`.
- **D7 — refine evidence-class watch item and wired-caller row — met.** `order: none`; docs only (`doc/implementation-watch/phase-workflows.adoc`, `doc/plans/owed-outside.adoc`), commit `a2bdf8037`.
- **No claim outruns the evidence** — met; owed items named here.
- **Build** — `verify -Ppre-commit` green per module with `LC_ALL=C.utf8`: pm-runtime `maven-2026-12-21-221500.log` (14858), pm-provider-git `maven-2026-12-21-222202.log` (10977), pm-core/pm-workflow in `maven-2026-12-21-220625.log`; final targeted `maven-2026-12-21-225014.log` (118 tests) green after self-review fixes. `verify -Pcoverage` green `maven-2026-12-21-223052.log` (21241 tests, before final doc/record fixes); `verify -Pintegration-tests -pl pm-core -am` green `pm-core/maven-2026-12-21-222845.log` (21 tests). Final four-module pre-commit hit the 550 s bound with 16382 passed / 0 failed (not claimed green).
- **Sonar** — read at PR #1159: `undecidable` (`analysis_revision_unavailable`), quality gate not read; blocker.

## 2. Personas and skills

- Setup/implementation/PR: `persona-implementer`; self-review: `persona-code-reviewer` sub-agent (2 rounds).
- D1/D2/D4/D5/D6: skills named in spec (`java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`, `cui-logging`, `ref-asciidoc`); no surface-drift skills added; D7 docs skills: none named.

## 3. Hypotheses

- D1 change sets per kind — confirmed (State Catalogue § Short Landings, `StagingSets`), unchanged.
- D2 `LandingOutcome`/`EpicLandingPort` landed before this plan — confirmed (`pm-core/.../spi/EpicLandingPort.java:28`, `pm-workflow/.../land/LandingOutcome.java:33`).
- D4/D5 concrete bounds and rule lists stated in the specification — **refuted**: the spec names families only; `BoundsStage` takes bounds as input and `RuleTableStage.java:68-89` is this plan's compiled list.
- CLAIM `no refs/pm-mcp/captures/ written at head` — refuted by existing `CaptureSnapshots.java:57`; port declared for D3 only.

## 4. Findings

- Self-review round 1: fixed in `d33c2d066` (GiveUpRefused, cancelled->closed, dispatch port test, Base64 valid-run quota, item clamps, removal sorting, UnicodeStage changed flag, dead record removal, resolver binding + test, docs honesty).
- Self-review round 2: still open — D3 not built; in-flight state source/callers owed; D6 markers kept per ADR 035 class (c); D6 generator half undone; rule list/footer/allowlist/bounds wiring owed; some test-matrix gaps; accepted for the blocked landing and repeated here.
- CI: runs `50918825200`/`50918825205` (and rerun) fail all `pm-provider-git` tests with `NoClassDefFoundError: org/eclipse/jgit/lib/RefStorageFormat`; PR #1158 is also failing, so this is an environment/upstream snapshot failure not caused by this diff. Blocker.
- PR comments: CodeRabbit rate-limit notice (IC_kwDOVBd2NM8AAAAB2KAfRQ) — handled by quota policy, next trigger not before 2026-12-22T00:21:46Z; Sourcery line-limit refusal (IC_kwDOVBd2NM8AAAAB2KAZpQ) — optional reviewer refused, recorded, no code finding; trigger comments are the lane's own.

## 5. Reviewers

- `coderabbit` (required, quota_limited, review_complete_after_handling): triggered 2026-12-21T22:51:51Z on `370c94bae`; **refused** (free review limit, next included in 22 min); next allowed re-trigger 2026-12-22T00:21:46Z (90 min after refusal). No qualifying review yet; `review-gate` reports `required_review_missing`.
- `sourcery` (optional): triggered 2026-12-21T22:52:03Z on `370c94bae`; **refused** (PR 3,459 lines over the 2,500-line OSS limit); no review.

## 6. Operator questions

none asked.

## 7. Rule check

- Guard: none on this harness (unenforced).
- `spec_source: ledger_worktree`, no `spec_differ`.
- `executor-skew: match` (0.1.2304/0.1.2304).
- Rule deviations: two `tail` shell reads (file-read rule; should have used Read); base-evidence copies used `cp`/`mkdir`/`rm` as the evidence recipe requires; no build wrapper direct, no `gh`/`glab` direct, no temp outside `.plan/temp/`; no commit to `main`; commit trailer on every commit.
- No restarts, killed sub-agents or re-dispatches; sub-agent self-review read-only.

## 8. Build server

- Setup preflight: `down` (unreachable). Every build resolved `in_process_fallback`, reason `unreachable` (`[BUILD-SERVER] resolved build` line on each build); no daemon job, no `killed` job, no `runtime_stamp_reason`.

## 9. Residue

- Blocker 1: CI fails in `pm-provider-git` on `org/eclipse/jgit/lib/RefStorageFormat` for all tests, also on PR #1158 — upstream dependency/classpath state, not this diff.
- Blocker 2: CodeRabbit required review refused on quota; re-trigger not before 2026-12-22T00:21:46Z.
- Blocker 3: Sonar read `undecidable` (no analysis revision).
- D3 not built; D1/D2/D4/D5/D6 partial gaps and owed-outside items as listed in §1 and the PR body.
- Base evidence worktree removed cleanly (`cleanup_owed=false`).
