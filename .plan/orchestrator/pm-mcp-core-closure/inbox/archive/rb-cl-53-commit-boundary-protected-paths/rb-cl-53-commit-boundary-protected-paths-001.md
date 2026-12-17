envelope_version=1
sender_type=plan
sender_id=rb-cl-53-commit-boundary-protected-paths
epic=pm-mcp-core-closure
kind=landing
created=2026-12-17T15:20:28Z

# Landing: PLAN-CL-53 — The protected paths of the commit check: every family and the hold

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-53-commit-boundary-protected-paths
epic=pm-mcp-core-closure
pr=#1036
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: s5 (2026-12-17), R02, R05, R06, R07, R08, R10, R11, R12, R14, R19, R20.

## 1. Deliverables

D1 — The matcher knows every family of the specification — **met**; commit `76a425ae6` (plus review/Sonar follow-ups `a724b3476`, `e2fb99a14`, `389e1544a`, `c44a5c2b9`, `19a4e999c`).
- Every family/path of `PM-WATCH-PHASE-131` matched and controls not — **met**; order `test-first`; tests `ProtectedPathsTest`, `HarnessIntegrationTableTest`; failing run at base `820d9a5c` `maven-2026-12-17-112841.log` (compile-red naming missing `HarnessIntegrationTable`, `MatchInputs`, `AdmittedServerFile`); passing at `19a4e999c` (`maven-2026-12-17-143120.log`) and final head `0889e6af0` (`maven-2026-12-17-144109.log`); checked in PR #1036 **Test evidence**.
- Pin test reads committed golden copy naming source path and commit — **met**; order `test-first`; test `HarnessIntegrationTableTest.pinsCompiledTableAgainstGoldenCopy`; failing run `820d9a5c` `maven-2026-12-17-112841.log`; passing at `0889e6af0` (`maven-2026-12-17-144109.log`); PR **Test evidence**.
- ADR amends `core-store/071`; `core-store.adoc` § Protected Paths rewritten — **met**; ADR `core-store/124` (renumbered from 123 after merging main's ADR 123, R11) and `core-store/071` amended.

D2 — The footprint check holds a commit that changes a protected path, covering exactly the accepted diff — **met**; commit `287f696b6` (plus follow-ups above and `0889e6af0`).
- Touched protected path blocks the plan's commit; accepted diff passes; declared path still raises unless accepted; later different change raises again; epic `.marshall/epics/**` and workspace `.marshall/config/**` controls pass; `ProtectedPaths` production caller; `ProtectedDiffAcceptance` exists — **met**; order `test-first`; tests `FootprintBoundaryTest`, `GitStageAndCommitPrimitiveTest`, `ProtectedDiffAcceptanceTest`, `GitStageAndCommitPrimitiveDeclarationsTest`; failing runs at base `820d9a5c` `maven-2026-12-17-113020.log` (pm-core) and `maven-2026-12-17-113114.log` (pm-provider-git, compile-red naming missing `ProtectedDiffAcceptance`, `ProtectedPathInputs`, `Kind`, `AdmittedServerFile`); passing at `19a4e999c` and final head `0889e6af0` (`maven-2026-12-17-144109.log`); PR **Test evidence**.
- Watch `PM-WATCH-PHASE-130`/`-131` rewritten to assembly-owed work; `PM-WATCH-JOB-48` keeps launcher half — **met**; order `none`; `doc/implementation-watch/phase-workflows.adoc`, `doc/implementation-watch/job-runtime.adoc`; PR **Test evidence**.
- No claim outruns evidence — **met**; order `none`; owed items named in PR and ADRs; HYPOTHESIS resolved below; PR **Test evidence**.
- Build `verify -Ppre-commit`, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green — **met with the baseline environment caveat stated in the PR**; order `none`; at final head `0889e6af0`: pre-commit green with the 3 pre-existing environment-failing JGit test classes excluded (`maven-2026-12-17-144109.log`, 9435 tests; unexcluded run at `8be999ebf` `maven-2026-12-17-121100.log` had 9445 passed and only the same 8 `UnsupportedSigningFormatException` failures reproduced at origin/main `893f07586` in `maven-2026-12-17-115004.log`), coverage green (`maven-2026-12-17-144449.log`, 9435 tests), integration green (`maven-2026-12-17-144642.log`, 22 tests); CI `Maven Build` and `Integration Tests` green at `0889e6af0`; PR **Test evidence**.
- Sonar open-finding read and quality gate — **met**; order `none`; at `0889e6af0` `read_open_issues` confirmed 0 open new-code issues and 0 security hotspots, gate `OK` (new-code coverage 94.7%, duplication 0.0%); PR **Test evidence**.
- Per-head test runs (module tests/test-compile): targeted and gate runs at every pushed head; heads tested by local gates include `ce765bf98`, `8be999ebf`, `389e1544a`, `19a4e999c`, `0889e6af0`; CI `Maven Build` and `Integration Tests` green on every PR head, including final `0889e6af0`.

## 2. Personas and skills

- Persona `persona-implementer` applied as standard for production code, tests and docs of both deliverables; self-review sub-agents applied `persona-code-reviewer`.
- Skills named by both deliverables (`pm-dev-java:java-core`, `java-null-safety`, `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:javadoc`, `pm-documents:ref-asciidoc`): read at setup and applied; progress note records them. `skills added: none` (no surface drift into another module's domain).

## 3. Hypotheses

- D2 HYPOTHESIS: the acceptance of a diff is kept with the pending condition or the plan's decision records — **refuted**: `PendingCondition` carries facts cleared with the condition (`pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java:551`), and the question/decision log records questions, not hold acts (`QuestionRecord.java:32-57,91`). No store keeps accepted protected diffs; `CommitSite` hands `acceptedProtectedDiffs` in, and keeping them is owed to `plan-marshall-mcp`.

## 4. Findings

- Self-review round 1: public-surface assertion strengthened to exact signatures and hooks-directory NFC test added; Traceability link restored and protected-path docs links added; provider doc "nothing staged" attribution corrected; `Violated` got `@Builder` and a BOUNDARY diff invariant + test (`a724b3476`; pre-commit rewrite `8be999ebf`); round 2/3 confirmed clear.
- Sonar reads on PR head: 4 initial findings fixed (`e2fb99a14`); 2 `S5778` findings fixed (`ce8db8b3f`); `S135` fixed (`c44a5c2b9`); `S3776` fixed (`19a4e999c`); final read 0 confirmed, gate OK.
- CodeRabbit review at `ce8db8b3f` (review_complete_after_handling=true): 5 inline threads handled — harness-table drift declined by design (G12/H19/F-10, re-pin owed outside `PLAN-CL-01`); hooks protection after sanity admission fixed `389e1544a`; `./` root fixed `389e1544a`; dot segments fixed `389e1544a`; bounded condition-facts finding declined (workflow contract, complete set owed to operator route `plan-marshall-mcp`), reviewer withdrew it. 2 review-body findings disposed: bounded facts/operator route reason; staged-path union fail-closed fix `389e1544a`. All 5 threads resolved with replies naming commit or reason.
- CI: run `50062767460` at `389e1544a` failed only `quarkus-alignment` on Maven Central HTTP 429 (could not fetch `quarkus-bom`); rerun green. All other CI runs green.

## 5. Reviewers

- `coderabbit` (required, quota_limited=true, review_complete_after_handling=true): triggered `@coderabbitai review` at 12:23:15Z; refused on quota 12:23:06Z; automatic review started 12:46Z and qualifying review recorded at `ce8db8b3f` (`COMMENTED`, readable marker `kind=reviewed`, `coveredCommitId=ce8db8b3f`); all findings handled; per the done exemption no re-trigger posted for later heads (including final `0889e6af0`); subsequent auto notice was rate-limited only, review-gate confirms required review present.
- `sourcery` (optional): triggered 12:23:30Z, refused on quota 12:23:35Z (10,000 free-line allowance exhausted until 1 January 2027); optional, non-gating.

## 6. Operator questions

None asked.

## 7. Rule check

- guard: none on this harness (unenforced) — no guard log exists to read; the run's own actions were checked.
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker. Executor skew verdict: `match` (executor 0.1.2266, lane 0.1.2266).
- No model or effort switch; no restart; no killed sub-agent; self-review re-dispatched twice to the same sub-agent for rounds 2 and 3.
- All `.plan` writes: progress/landing under `.plan/temp/`, `ci` body/reply slots returned by `prepare-body`/`prepare-comment`, base-evidence owner marker inside the detached base tree (removed with the tree), and the one inbox message. Base tree removed clean with `git worktree remove` (never forced).
- No ruled-out forms used: no `git clone`, no raw worktree add, no hand-run executor generator, no harness edit in base copy; no `git grep`, no shell file reads/search (`cat`, `ls`, `grep`, `find`, `head`, `sed`), no `python3 -c`, no `sleep`.
- Cleanup: worktree removed, local and remote branch pruned, main checkout switched/pulled to the merge commit `a9f1006a02`.

## 8. Build server

- Setup preflight: `build_server: down` (`reason: unreachable`); loop preflights remained unreachable throughout; every build resolved `requested=auto, resolved=in_process, mechanism=in_process_fallback, reason=unreachable`.
- Build counts: `daemon_longpoll: 0`, `in_process_fallback: 33`; no launch-fault retries; no killed jobs. One CI `quarkus-alignment` rerun due Maven Central HTTP 429 (not a build-server launch fault).
- `runtime_stamp_reason`: none reported by resolve. `plugin_version` is `unknown` as the resolve result reports.

## 9. Residue

Owed outside (`plan-marshall-mcp`): operator's `accept`/`refuse` act and route, the `fix` task and its facts, question's unit text, and the `CommitSite` implementation (changed path digests, accepted diffs, effective hooks directory, admitted server files, confinement). Re-pinning the golden copy of the Harness Integration Table on `pm-mcp-clients` drift is owed outside (`PLAN-CL-01`'s owed-outside register). Local environment: the 3 JGit test classes fail on this host due global SSH-signing configuration (`UnsupportedSigningFormatException`), confirmed identical on `origin/main`; CI passes them. No other residue; clean merge at `a9f1006a02f157a510b8dbe8d792dae4532c83ec`.
