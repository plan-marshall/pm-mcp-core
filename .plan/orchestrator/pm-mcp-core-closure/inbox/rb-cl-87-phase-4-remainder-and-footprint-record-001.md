envelope_version=1
sender_type=plan
sender_id=rb-cl-87-phase-4-remainder-and-footprint-record
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T23:34:12Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-87-phase-4-remainder-and-footprint-record
epic=pm-mcp-core-closure
pr=#1153
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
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

Standing rules: s5 (2026-12-17), rule ids R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20, R24.
Skills read: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; persona implementer. Self-review persona: code-reviewer.

# PLAN-CL-87 landing — merged

PR #1153 merged by the merge queue as `a4aa8658ca072737b93e70ccb48545f4e442ae6c` (PR head before enqueue `835fcb803`; base `main` before merge `c7ae01734`, which the branch had merged as `30e6b606d`). Deliverables D1–D6 are met; D6 is completed under the operator decision of 2026-12-18 (option 3). The branch worktree was removed after a clean status check, its local and remote refs were pruned, and `switch-and-pull --base main` moved the main checkout from `17295e25e` to `a4aa8658`.

## 1. Deliverables

The PR body's **Test evidence** section carries the same orders and artifacts (durable after the branch is gone).

- **D1 plan-task graph check `TaskGraphValidator`** — order `test-first`; met; tests `TaskGraphValidatorTest`; failing at `5e1cef34e` (detached base worktree, final test tree) log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-172521.log` (exit 1, compile error naming the test); commits `fbb22fbbc` and later fixes, including `9c69c2752` (unknown dependency refused for every task; terminal exemption narrowed to removed/infeasible status check); passed at final head `835fcb803` (pre-commit `.../pm-core,pm-workflow/maven-2026-12-21-225349.log`, coverage `.../225825.log`, integration `.../pm-core/maven-2026-12-21-230027.log`).
- **D2 task derivation and outline dry-run** — order `test-first`; met; tests `TaskDerivationTest`, existing `OutlineValidatorTest`/`OutlineCoverageTest`; failing at `5e1cef34e` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-172548.log` (exit 1, names the test); commit `1127f8935` and later fixes (`cc19738e1`, `d093bac33`, `2dd7cc6de`); passed at `835fcb803` (same final-head logs). The `VerificationDerivation` port is declared in `pm-core`; wiring to the existing `core.discovery.DeriveVerification` is owed to `plan-marshall-mcp` and named in the PR.
- **D3 pure Phase 4 logic and method axis** — order `test-first`; met; tests `TaskDescriptionSubmissionTest`, `TaskRevisionTest`, `PlanQGateVerdictTest`; failing at `5e1cef34e` log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-172610.log` (exit 1, names the tests); commit `b7d5901d5` and later fixes (`fcdcd1450`, `d093bac33`, `5eb022980`); passed at `835fcb803` (same final-head logs). The empty `verifyAndPack` seam is named; plan-instance composition is reported not built because `PlanInstanceComposer` takes no task list.
- **D4 `references.json` record/codec/store and `ChangeSize`** — order `test-first`; met; tests `ReferencesCodecTest`, `ReferencesSchemaParityTest`, `ReferencesStoreTest`, `UnreadSchemaFilesTest`, `ChangeSizeTest`, `ChangeSizeSchemaParityTest`; failing at `5e1cef34e` logs `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-172641.log` and `.../pm-workflow/maven-2026-12-21-172701.log` (exit 1, name the tests); commit `2a86eb6c6` and later fixes; passed at `835fcb803` (same final-head logs). `ChangeSize` stays in `workflow.finalize` as the numstat parser and writes into typed `RealizedState` via `applyTo(RealizedState)`; `references.schema.json` moved to codec-backed.
- **D5 worktree-read port, capture, resolver, reconciliation and statements** — order `test-first`; met; tests `FootprintCaptureTest`, `FootprintResolverTest`, `FootprintReconciliationTest`; failing at `5e1cef34e` log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-172732.log` (exit 1, names the tests); commit `a26875bc5` and later fixes; passed at `835fcb803` (same final-head logs). The one adapter behind `WorktreeGitRead` and the re-capture triggers (Phase 6 entry, after each settle commit, before `branch-cleanup` removes the worktree, after rebase of `sync-baseline`/`branch-cleanup`) have no seam at the head and are reported owed to `plan-marshall-mcp`, never as met. Statements: guides, ADRs `core-store/141`, `core-store/142`, `core-store/143`, `core-spi/025`, `workflow-finalize/016`, `workflow-finalize/017`, ADR `workflow-finalize/005` superseded, spec `02`/`05`/`13` corrected and pointed, all 11 watch items kept with reasons, Traceability rows PM-WF-10/11/13/14.
- **D6 store-tampered live read inside a transition** — order `none` under the operator decision of 2026-12-18 (option 3); met as the documented option-3 completion: `13-leases-integrity-testing.adoc:42` corrected to recovery-time `ScopeIntegrity.verifyAll` in `JournalRollForwardStep`, the verifying transactional `LessonStore` read, and lock-free `PendingEntryStore` reads whose callers invoke `verify` under the workspace lock; live-read verification of every store read inside a transition registered in `doc/plans/owed-outside.adoc` with recipient `pm-mcp-core`; the unparseable `status.json` limitation named (`IntegrityBreachRaise.raise` reads the store, so an unparseable status cannot take the breach; raising without reading is not built); `05:243`/`13:66` disabled-cause wording corrected; committed with the D6/spec correction in `e5a48af4f`.

Per-head test runs (pushed heads, `LANG=C`): `dcaa52a67` pre-commit green (`pm-core,pm-workflow/maven-2026-12-21-173310.log`, 15,330 tests), coverage green (`173712.log`), integration green (`173931.log`); `adad7797e` pre-commit green (`175336.log`, 15,458), coverage green (`175835.log`), integration green (`180041.log`); `3e362f25e` pre-commit green (`183907.log`, 15,469), coverage green (`184324.log`), integration green (`184602.log`); `a7703c93a` pre-commit green (`185830.log`, 15,469), coverage green (`190247.log`), integration green (`190442.log`); `d093bac33` pre-commit green (`194204.log`, 15,474), coverage green (`194602.log`), integration green (`194756.log`); `5f88e3579` pre-commit green (`200016.log`, 15,486), coverage green (`200501.log`), integration green (`200657.log`); `2c7b2e582` pre-commit green (`202813.log`, 15,486), coverage green (`203221.log`), integration green (`203416.log`); `2dd7cc6de` pre-commit green (`210923.log`, 15,493), coverage green (`211342.log`), integration green (`211548.log`); `5eb022980` pre-commit green (`212818.log`, 15,494), coverage green (`213244.log`), integration green (`213528.log`); `30e6b606d` pre-commit green (`215651.log`, 15,494), coverage green (`220107.log`), integration green (`220325.log`); `835fcb803` (final) pre-commit green (`225349.log`, 15,494), coverage green (`225825.log`, 15,494), integration green (`230027.log`, 21 tests), and provider-git regression after the JGit override green (`pm-providers/pm-provider-git/maven-2026-12-21-225141.log`, 11,021 tests). Note: the full-reactor `verify -Ppre-commit` on this host timed out at the 672 s bound (`.../default/maven-2026-12-21-152602.log`, 17,602 tests passed, 0 failed) and was replaced by the spec-permitted targeted module runs; pre-existing German-locale `AsciidocLinkCheckerTest` failures pass under `LANG=C`.

## 2. Personas and skills

- Persona `implementer` for implementation and tests; `code-reviewer` applied by the self-review sub-agent (read-only) across rounds 1–4.
- Domain skills read: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`. D5 also names `pm-documents:ref-asciidoc` for the specification edits; it is not separately recorded as loaded in the progress file. No skill added for surface drift; no new dependency beyond the operator-authorized JGit version override.

## 3. Hypotheses

- PLAN-CL-46 landed `PlanTaskRecord` (`pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java:46`) and `PlanTaskCodec` but no writer — **confirmed**; `PlanTaskWriter` built here (`PlanTaskWriter.java:30`).
- `VerificationDerivation` has no adapter at the branch base `a077bcc3f`/`origin/main` `3268eba95`: `core.discovery.DeriveVerification` (`DeriveVerification.java:51`) exists (PLAN-AR-02) and does not implement the new port (`pm-core/src/main/java/de/planmarshall/core/spi/VerificationDerivation.java:29`); absent at spec base `5e1cef34e` — **confirmed**; adapter/wiring owed to `plan-marshall-mcp`.
- `TaskCostEstimator` (`TaskCostEstimator.java:31`), `EnvelopePacker` (`EnvelopePacker.java:41`) and `PlanInstanceComposer` (`PlanInstanceComposer.java:121`, compose overloads at `:214`, `:229`, `:275`) exist; the composer takes no task list — **confirmed**; composition of the plan event instance is reported not built. The existing fixture `phase-4-plan.pmwf` holds states `plan.derive`, `plan.qgate`, `plan.remediate`, `plan.compose` (`:24`, `:28`, `:33`, `:41`) differing from the catalogue names; tests construct recorded values directly and do not load the fixture.
- No engine hook exists at head for Phase 6 entry, `finalize.settle-commit`, or after the rebase of `sync-baseline`/`branch-cleanup` — **confirmed** at head; capture is built as callable steps and triggers reported owed to `plan-marshall-mcp`.

## 4. Findings

- **Self-review**: round 1 fixed F1–F18 (derived union, watch anchors, `13-leases:42` owner, writer create semantics, malformed git output, loop-back profiles/removed dispositions, qgate profiles, schema parity, resolver live-without-head, duplicate dependency, verification port Javadoc, R10/R05 notes, ledger attribution, surface deltas) in `af7979510`; round 2 fixed F1–F9 (terminal multi-task drop validation, corrected re-read report, stale `ChangeSize` map wording, create/replace wording, stale owed row left per R08, `@Builder` on 3-component record, pre-commit, Sonar/D6 note, arithmetic overflow and two-pass tails/nested codec) in `e06239958`; round 3 fixed O1–O4 (unknown dependency every task, malformed base/commitsBehind, order validation against derived ids, base-fail evidence refresh) in `9c69c2752`; round 4 (operator-authorized after the 3-round limit) reported O1–O4 closed, no new defects, `self-review: clear`.
- **Sonar**: initial read on `adad7797e` reported 50 issues (8 CRITICAL, 35 MAJOR, 7 MINOR) fixed in `3e362f25e`; re-read reported 5 (S107, S3776×2, S6213, S135) fixed in `a7703c93a` → 0 open; after merging main `5f88e3579` 6 issues fixed in `2c7b2e582` → 0; after CodeRabbit round on `2dd7cc6de` one S3776 fixed in `5eb022980` → 0. Final read at `835fcb803`: `open_issue_count: 0`, analysis revision equals head, hotspots 0, gate `OK` (new coverage 89.8%, duplication 0.3%, ratings A, hotspots reviewed 100%); `sonar-gate` `merge_allowed: true` (`no_open_issues`).
- **CI**: green on earlier heads; on `30e6b606d` (only `.plan/orchestrator` ledger merge beyond `5eb022980`) CI failed with `NoClassDefFoundError: org/eclipse/jgit/lib/RefStorageFormat` in `pm-provider-git`: external `git-document-repository` snapshot 54 (2026-12-21T21:42:13Z) moved to JGit 8.0.0 while parent `pm-mcp-parent:0.1.2` pins 7.8.1. Operator selected "Override JGit to 8.0.0"; root POM override `version.jgit=8.0.0.202612020050-r` committed `835fcb803`; local `pm-provider-git` tests green; follow-up issue https://github.com/plan-marshall/pm-mcp-parent/issues/36 filed per operator free-text request. CI on `835fcb803` green (20 checks success: build 25/27, integration tests, SonarCloud Code Analysis, Dependency Review).
- **CodeRabbit first round** (`dcaa52a67`/`adad7797e`): 10 inline threads (pending-entry wording, retained dependent edges, `--untracked-files=all`, protected paths, cycle/Kahn scope, transaction commit assert, nested required sets, ADR links, method-order dependencies, encoded-state member set) all fixed in `fcdcd1450`, replied and resolved.
- **CodeRabbit second round** (`a7703c93a`): 4 inline threads (loop-back method order, prerequisite tails including new task, nested `additionalProperties:false`, optional dependency removal) fixed in `d093bac33`, replied and resolved; architecture findings: dropped-prerequisite stale edge fixed in `d093bac33`; capture-writer live read dispositioned under operator decision 2026-12-18 option 3; cross-deliverable prerequisite and loop-back new-task prerequisite fixed in `d093bac33`.
- **CodeRabbit third round** (`5f88e3579`): 8 inline threads (public result records, nonterminal prerequisite tails, retained profile method order, `derivation_depends_on` ownership, revision stored-set use, nonterminal derivation prerequisites, optional cross-edge removal, fixture consistency) fixed in `2dd7cc6de`, replied and resolved; architecture dispositions posted: temporary edge-ownership overlap accepted as bounded residual, retained verification owed PLAN-CL-44 D3, capture live-read owed under D6 option 3.
- **CodeRabbit fourth thread** (`PRRT_kwDOVBd2NM7HOt7L` on `2dd7cc6de`): `PlanTaskRecord` must reject `derivationDependsOn` outside `dependsOn`; fixture fixed and regression added in `5eb022980`, replied and resolved.
- **Sourcery** (optional): refused at `dcaa52a67` (`PR 7,322 lines over Open Source limit 2,500`); optional, did not gate merge.
- Mailbox: three reads (`no_mailbox`, `delivery_state: never_delivered`, 0 messages), including third/pre-enqueue read. PR body updated to final head `835fcb803` before enqueue.

## 5. Reviewers

- **coderabbit** (required, `quota_limited: true`, `review_complete_after_handling: true`): triggered at `dcaa52a67` via `@coderabbitai review` (comment 7921186526), re-triggered on merged head `adad7797e` (comment 7921605891); reviewed and posted findings across rounds on `dcaa52a67`/`adad7797e`, `a7703c93a`, `5f88e3579` and `2dd7cc6de`. All inline threads replied and resolved; `review-gate` at final head `835fcb803` with `--required-reviewer coderabbit`: `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`, `handled_complete: true`, `merge_allowed: true` (`all_handled`). No quota refusal occurred in this run.
- **sourcery** (optional, quota-limited): refused (7,322 lines > 2,500 Open Source line limit); optional, did not gate merge, no qualifying review.

## 6. Operator questions

Question-tool calls, in order:

1. Text: "Self-review reached its 3-round limit with four Low findings open..." (round-3 O1–O4). Options: "Fix and review round 4" / "Fix, proceed without re-review" / "Proceed as-is". Selected: **"Fix and review round 4"** — round 4 fixed O1–O4 and reported clear.
2. Text: "CI on the final merge head fails repo-wide because git-document-repository deployed snapshot 54 (JGit 8.0.0) while pm-mcp-core still resolves parent pm-mcp-parent 0.1.2, which pins JGit 7.8.1; pm-provider-git tests now fail with NoClassDefFoundError org/eclipse/jgit/lib/RefStorageFormat (all our gates on head 30e6b606d are green). CLAUDE.md forbids dependency changes without your decision. How should I proceed?" Options: "Override JGit to 8.0.0" / "Wait for upstream parent" / "Stop with blocked report". Selected: **"Override JGit to 8.0.0"**.

Free-text operator messages, separately:

- "but why not just removing. don't we get it transitivly?"
- "for later file an issue to remove from the parent then to get it tranisitivly from the git-document library" (issue https://github.com/plan-marshall/pm-mcp-parent/issues/36 filed).

The plan's D6 completion follows the earlier operator decision of 2026-12-18 (option 3), recorded in the spec and PR; it was not a new question-tool call in this run.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`; guard log `.plan/temp/guard.log`; no guard-log lines relied on; no guard refusals.
- `spec_source`: `ledger_worktree`; no `spec_differ` marker. `executor-skew`: `match` (executor `0.1.2304`, lane `0.1.2304`).
- Self-reported deviations by this run (none guard-recorded):
  - Shell file operations instead of file tools, including read-class ones: `ls`, `grep`, `find`, `cat`, `sed`, `head`, `tail`, `stat`, `unzip`, `jar`, `strings`, `sha256sum`, `cp`, `rm`, `mkdir`, `>` redirects, and compound `;`/`&&`/pipe shell reads (base-evidence test copies/owner marker, PR body slot copy, dependency investigation, and the early progress/context reads). Git operations were issued through the shell (`git add`, `commit`, `push`, `fetch`, `merge`, `worktree remove`); no file tool was used for those git commands.
  - Read sibling `../git-document-repository` and queried GitHub `plan-marshall/pm-mcp-parent` (`gh api`, `curl` to Central snapshots) while diagnosing the JGit breakage; no credentials or config secrets read. Created issue #36 via `gh issue create` on the operator's free-text request.
  - Full-reactor `verify -Ppre-commit` was not completed to green locally because of the host 672 s bound (17,602 tests passed before timeout); specification-permitted targeted `pm-core,pm-workflow` pre-commit/coverage and `pm-core` integration runs were used, and `LANG=C` was required for pre-existing locale-dependent `AsciidocLinkCheckerTest`.
  - No restarts, no killed sub-agents; self-review sub-agent dispatched for rounds 1–4 (read-only).
  - Root `pom.xml` JGit `version.jgit` override was made under the operator's explicit answer (second question above); no other dependency added or changed.

## 8. Build server

- Setup preflight: `down` (`reason: unreachable`, project registered); `executor_in_worktree: present` at setup (`execution_mode: auto`).
- Builds: every build resolved with `requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback`; `daemon_longpoll: 0`, `in_process_fallback: 64 recorded build invocations` across D1–D5 targeted tests, base-failure evidence (initial and refreshed), pre-commit/coverage/integration gates, and the provider-git regression. Representative/logged entries: base evidence `maven-2026-12-21-152021/152031/152114/152146/152204/152231` and refreshed `172521/172548/172610/172641/172701/172732`; full pre-commit timeout `152602`; split pre-commit/coverage/integration `153758/154227/154438`, `161545/162051/162322`, `164245/164719/164920`, `172759/173310/173712/173931`, `175336/175835/180041`, `183907/184324/184602`, `185830/190247/190442`, `194204/194602/194756`, `200016/200501/200657`, `202813/203221/203416`, `210923/211342/211548`, `212818/213244/213528`, `215651/220107/220325`, `225349/225825/230027`, and provider-git `225141`. No killed jobs; no `runtime_stamp_reason`; plugin version reported `unknown`.

## 9. Residue

PR #1153 merged as `a4aa8658ca072737b93e70ccb48545f4e442ae6c`; cleanup complete (`cleanup_owed=false`): worktree `.plan/local/worktrees/cl-87-phase-4-remainder-and-footprint-record` was clean and removed with `git worktree remove` (no force), local and remote branch refs pruned, main checkout updated by `switch-and-pull` from `17295e25e` to `a4aa8658`. Owed outside: Phase 4 unit text/routes/links and method variants, `VerificationDerivation` wiring, one `WorktreeGitRead` adapter, and re-capture triggers to `plan-marshall-mcp`; second `derive-verification` over `target_files` and envelope packing to PLAN-CL-44 D3; findings filing seam (`not_filed`) to PLAN-CL-51; plan-instance composition not built; per-deliverable ledger attribution not built; live-read verification of every store read inside a transition remains a future `pm-mcp-core` plan under operator decision 2026-12-18 option 3; stale `doc/plans/owed-outside.adoc:1696` left untouched per R08 with orchestrator update requested; temporary JGit override remains in root `pom.xml` until `pm-mcp-parent` addresses issue #36; Sourcery optional refused. No merge gate blocker remains.
