envelope_version=1
sender_type=plan
sender_id=rb-cl-04-conformance-sweep-and-closing-minors
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T07:50:51Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-04-conformance-sweep-and-closing-minors
epic=pm-mcp-core-closure
pr=#944
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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

# Landing report — PLAN-CL-04

Standing rules: s2, R02, R06, R07, R08, R10, R11, R12, R14, R16, R18, R19, R20, R22. Read standing rules s2 in full at run start. All four deliverables are fully met; PR #944 merged as `59935bcf07afb22797aa6f79c0d912dcb9744db3` (PR #941 was closed unmerged under the reviewer-quota policy before #944 was opened from the same branch).

## 1. Deliverables

- **Re-read at head** — met, order none: re-read at head of main `4805bf456`; all 24 generic-catch sites present; `IsolationStage` moved `:242`→`:246`; no merge settled a site; recorded in `doc/adr/035` and the PR body Test evidence section.
- **D1** — met. Done-when: search of `src/main` of `pm-core`, `pm-workflow`, `pm-runtime`, `pm-providers` finds 23 kept generic catches, each with `@SuppressWarnings` and reason and each in ADR 035's table; one narrowed site `GitConfigurationListing.java:273` fails closed for a malformed `PATH` entry reached before a match. Test `GitConfigurationListingTest.shouldFailClosedOnAMalformedPathVariableEntry`, order `test-first`, failing run at `d9f4aa11` output `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-14-212006.log`, passed at `e27320453`; commit `bc4a370df` (classification/ADR), `e27320453` (narrowing/test/ADR alignment). PR body Test evidence carries the per-Done-when line.
- **D2** — met. D2(a) `SvgSanitiser` declaration check (`icon_not_svg_or_png`) and D2(b) transient `UncheckedIOException` propagation (`IconStoreTest.transientIndexReadFailureDoesNotQuarantine` shows index kept, no corrupt file, icon kept and served) are order `test-first`, failing at `d9f4aa11` output `.../pm-runtime/maven-2026-12-14-203113.log`, passed at `a6acb00fc`; D2(c) `closed (reason)`: the icon directory belongs to the store, so an unnamed regular `.svg`/`.png` is debris (operator decision 2026-12-11 H12), stated in ADR runtime-launch/015 and the developer guide and pinned by existing sweep tests; order `none`. Commit `a6acb00fc`.
- **D3** — met. D3(a) `GitMetadataIncludeScanTest.shouldFailClosedOnAUserHomeInclude`, order `test-first`, failing at `d9f4aa11` output `.../pm-runtime/maven-2026-12-14-203113.log`, passed at `d22e1997e`; `closed`/pinned D3(b) test `JobConfinementComposerTest.writerKeepsAnInsideWorktreeLinkEntry`, order `none`, pins current keep behaviour and the watch stays open (not closed as accepted); D3(c) `ProfileWorkerEligibilityTest.theRefusalDoesNotDependOnStageOrder`, order `mutation-after`, scratch order-dependent mutation failed at `d22e1997e` output `.../pm-runtime/maven-2026-12-14-203224.log`, passed after revert. Commit `d22e1997e`. PR body Test evidence carries the lines.
- **D4** — met. D4(a) `closed (reason)`: not reproducible at head — `Heartbeat.java:172` raises `episodes++`, Javadoc `:162-166` and the runtime lifecycle spec/watch updated by PLAN-V2-284 D2, `RuntimeSelfWatchTest.java:459-481` covers hang-after-touch; order `none`. D4(b) survivor tests `DecoyPlacementTest.aFailedCloseKeepsItsSurvivorsInTheManifest` and `aRollbackKeepsItsSurvivorsInTheManifest`, order `mutation-after` (surviving-loop mutation failed at `aa2ec3c5d` output `.../pm-runtime/maven-2026-12-14-203322.log`, passed after revert) and lock wording corrected in Javadoc, ADR runtime-worker/034 and developer guide. D4(c) `QuestionLogRecordReaderReadTest.refusesAnOutOfBandEdit`, order `test-first`, failing at `d9f4aa11` output `.../pm-runtime/maven-2026-12-14-203113.log`, passed at `aa2ec3c5d`; ADR runtime-question/003 states the residual. Commit `aa2ec3c5d` and follow-up docs. PR body Test evidence carries the lines.
- **Build** — met: gates green (`verify -Ppre-commit` at merge code head `4420f1791`/`537348302`, module-tests at `2b9456e50`, `9bd4d1ddb`, `771f763ce`, `3e7138ecb`, `537348302`, `4420f1791`, coverage at `d93a4ae36`/`771f763ce`/`3e7138ecb`/`537348302`, integration at same; logs in PR body and progress file). Per-head module-tests runs recorded for every pushed PR head: `9bd4d1ddb` (15861), `771f763ce` (15863), `3e7138ecb` (16217), `537348302` (16217), `4420f1791` (16217).
- **Sonar** — met: final read at `4420f1791` confirmed 0 open issues and 0 hotspots; gate `OK`; one earlier `java:S1192` fixed in `9bd4d1ddb`. PR body Test evidence records it.

No Done-when is reported `not evidenced`; no deliverable is reported not met.

## 2. Personas and skills

- Production changes: `persona-implementer` (all deliverables' declared persona). Unit/module tests: `persona-module-tester` standards; every self-review round and PR-comment triage: `persona-code-reviewer`. Documentation: `persona-documenter` standards for guides/ADRs.
- Domain skills per deliverable: D1 `java-core`, `cui-logging`, `junit-core`, `cui-testing`; D2 `java-core`, `java-security`, `junit-core`, `cui-testing`, `javadoc`; D3 `java-core`, `java-security`, `junit-core`, `cui-testing`; D4 `java-core`, `junit-core`, `cui-testing`. All loaded as standards before work.
- Surface delta (R19 observation): `QuestionLogRecordReaderReadTest.java` and `QuestionFixtures.java` were edited for D4(c) where the Expected Surface listed `QuestionLogRecordReaderTest.java`; `doc/specification/model-work/01-roles-and-configuration.adoc` and `pm-core/doc/adr/core-role/009-...adoc` were amended to name the handler; `pm-runtime/src/test/resources/generated-builder-null-placeholders.txt` gained `PartAnswer` to keep the merge-head build green. No skill added for surface drift.

## 3. Hypotheses

- Five `Throwable` sites forced by `MethodHandle` downcalls — **confirmed**: `BootTimeTicker.java:152-158`, `Posix.java:36-42`, `MacSecurity.java:312-324`, `SystemProcessExecutables.java:163-169`, `KillBinding.java:70-76`.
- `recover()` deletes every icon after a quarantine — **confirmed**: `IconStore.java:235-242,309-343`; `IconStoreTest.unreadableIndexSweepsIntactIcons`.
- git expands `~user/…` in an include to that user's home — **confirmed** by git-config(5) and the operator-delegated decision; old `expandHome` left it relative; ADR runtime-job/029 records the fail-closed outcome.
- D4(a) `Heartbeat.touch()` does not raise the episode counter — **refuted** at head: `Heartbeat.java:172` raises `episodes++`; Javadoc `:162-166`; spec/watch updated by PLAN-V2-284 D2.
- D4(b) survivor test missing and lock wording false — **confirmed**: tests absent and `DecoyPlacement.java:57`/ADR 034 said "for as long as it is open".
- D4(c) reader never consulted `ScopeIntegrity` and ADR 003 omitted residual — **confirmed**: `QuestionLogRecordReader.java:142-162`; ADR 003; both fixed.

## 4. Findings

- Self-review round 1 (general sub-agent, `persona-code-reviewer`): D1 narrowed test not failing at base; false lock wording in developer guide; stale ADR line locators; runtime-question guide missing digest; SvgSanitiser 256-byte prefix/loose regex; JobSettlement Javadoc contradiction — all fixed in `e27320453`, `ff63c1614`, `346cfa9a1`, `1b59fdc39`, `f978f73b6`, `ee57c7d95`, `d93a4ae36`.
- Self-review round 2: stale internal lock comments, stale suppression comment, over-broad fail-closed wording, ADR 019 cross-reference — fixed and round 3 reported **clear**.
- Model review (CodeRabbit on #944): 7 inline findings on `9bd4d1ddb` — 1 declined (derive inventory from source; operator decision rejected standing scan guard; ADR records manual review) and 6 fixed (`771f763ce`, `6e67d8b2b`, `e44e571be`, `07c08f036`, `771f763ce`); all 7 threads replied and resolved. After merge, 4 further inline threads (5 minor findings) — all fixed (`08d2aebe9`, `0c59a010b`, `537348302`); replied and resolved. Final review-gate: 0 unresolved threads, 0 body findings, merge_allowed true.
- CI: one Sonar `java:S1192` fixed in `9bd4d1ddb`; one merge-induced `GeneratedBuilderContractTest` placeholder baseline for `PartAnswer` recorded in `3e7138ecb`; all CI runs green on final heads.

## 5. Reviewers

- **coderabbit** (required): triggered `2026-12-14T21:39:49Z` on #941 at `d93a4ae36`; refused on quota repeatedly (21:39:49Z, 23:11:26Z, 00:44:30Z, 03:51:06Z; escalated `@coderabbitai full review` at 02:17:14Z also refused) — 90-minute waits observed between refusals; #941 closed unmerged and #944 opened from the same branch. Reviewed #944 at `2026-12-15T05:53:35Z` on `9bd4d1ddb` (7 inline findings; qualifying review), then auto-reviewed `3e7138ecb` at `2026-12-15T06:51:43Z` (4 threads / 5 minor findings); standing review authorization applies (qualifying review on record, all findings fixed/declined and all threads resolved, current merge head `4420f1791` covered by review-gate all_handled). Final read on merge head: 0 unresolved threads, 0 body findings.
- **sourcery** (optional, not gating): triggered on #941 and #944; refused on monthly free quota (optional, so no quota-policy wait).

## 6. Operator questions

none asked. No free-text operator messages were received beyond the initial run invocation.

## 7. Rule check

- guard: none on this harness (unenforced); no guard log lines were relied on.
- Spec read: `spec_source: ledger_worktree`; `spec_differ: true` (main-checkout copy differed from the ledger copy read). `executor-skew`: match (executor/lane 0.1.2266 at start; landing resolve reports executor version 0.1.2268).
- Own actions and deviations: every build went through the resolved Maven executor canonical (39 builds, all `auto` → `in_process_fallback`); no direct `gh`/`glab`, wrapper, test binary or inline Python; no `sleep`, no shell loops/pipes except one failed `git show … | diff` diagnostic command (reported here); no source edits in the main checkout; no `git checkout/restore`, `git stash` or `git rebase`; I did not call `runbook_lane build-routing` before the first build (worktree executor was present; default routing ran all builds in-process because the build server was down); I used `rm -f` three times (base-evidence owner marker twice, one stray unreturned `.plan` temp reply file once — removed); I read the saved skill tool-output file outside the repository once to obtain the full lane text; I briefly wrote a `.txt` reply path outside the returned slot once (removed). No `.plan/orchestrator` edits were made; the one inbox landing message is written below.
- Cleanup: worktree removed with `git worktree remove` after clean status; refs pruned (local deleted, remote-tracking already absent); `switch-and-pull --base main` succeeded (`1496efb28`); base evidence worktree was removed clean earlier; `cleanup_owed=false`.

## 8. Build server

Setup preflight on the worktree: `down` (`unreachable`). Per-build mechanism count from the client's resolved-build lines: `in_process_fallback: 39`, `daemon_longpoll: 0`; every build requested `auto`, resolved `in_process`, reason `unreachable` (recorded for each targeted/module/base/mutation/gate run in the progress file); no launch-fault retries, no `executor_absent_from_worktree` degradation (worktree executor present), no killed jobs. No `runtime_stamp_reason` was present in the landing resolve.

## 9. Residue

- D3(b) watch "does a sandbox follow a link entry?" stays open as required.
- D2(c) sweep deletion kept as written by operator decision 2026-12-11 H12.
- D4(a) recorded not reproducible at head; no code change.
- PR #941 remains closed unmerged (superseded by merged #944); optional Sourcery quota remains exhausted until its monthly reset.
- No base worktree or cleanup debt remains.
