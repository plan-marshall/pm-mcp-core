envelope_version=1
sender_type=plan
sender_id=rb-v2-168-harness-icon-and-rename-closeout
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-01T01:10:05Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-168-harness-icon-and-rename-closeout
epic=pm-mcp-core-m2-m4-v2
pr=#690
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=5
review_body_findings_handled=5
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced).

# PLAN-V2-168 — the closeout of the harness icon store and the harness rename

PR #690 merged through the merge queue as `e9540494c419e26136abea46b18bbfe6ff2515c6` (branch `fix/v2-168-harness-icon-and-rename-closeout`). Standing rules read: **r7** (the spec's First Instruction names r6; the file is r7). Rules that bound this plan: R02, R05, R06, R07, R08, R10, R11, R13, R17, R18, R19, R20.

## 1. Deliverables

The spec's Done-when is one clause: "Deliverables 1 to 4; every carried item below has its recorded outcome; no behaviour change beyond the corrections the items state." Every deliverable is met; the carried items are recorded below. Evidence order is `mutation-after` throughout: the failing output came from mutating the committed fix, and the mutation was then reverted (`git status` clean).

| D | Done-when | Order | Test | Failing run | Commit |
|---|---|---|---|---|---|
| 1 | pixel bound, `iCCP`/`sPLT`, UTF-16 DOCTYPE, unsigned sniffer, U+0130 slice, style deny-list | mutation-after | `IconSanitiserTest.refusesHugeDimensions`, `stripsIccpAndSplt`, `refusesUtf16LittleEndianDoctype`, `refusesHighByteLead`, `refusesIndexShiftedUrl`, `refusesStyleSourceAndFixed`, `boundsPixelsAtTheBoundary` | `5e6b738cf79d4f4c9d95336b3b85f415` (`refusesHugeDimensions` fails without the bound) | `6e323735`, `959020cd` |
| 2 | userinfo, no echoed id, write order, `recover`/`remove`/sweep, race Javadoc | mutation-after | `IconStoreTest.refusesSourceWithUserinfo`, `recoversAnUnreadableIndex`, `quarantinesAnUnreadableIndex`, `sweepsOrphansAndStaged`, `removesOneHarness`, `excludesTwoAccepts`, `writesIndexAndDirectoryOwnerOnly` | `5e6b738cf79d4f4c9d95336b3b85f415` (`refusesSourceWithUserinfo` fails without the check) | `2730b30d`, `0c31639b`, `aa5011ba` |
| 3 | wording, neither-member pointer, listing order, missing tests, fixture sweep | mutation-after | `VerificationRecordTest.neitherIdMemberPointsAtTheCanonicalMember`, `ProfileValidatorTest.harnessIdIsRead`, `EndpointProfileSchemaParityTest.bothIdMembersRefused`, `AuditEventTest.harnessEventsNameTheHarnessId`, `HarnessListingsTest.missingRowKeepsTheOrder` | `2d22daeaa8bd48579b02d6fec728a86e` (neither-member fails: `/client_id`) | `4472a502`, `12c76243`, `2084268f` |
| 4 | align the harness-id grammar copies with the registry (operator decision) | mutation-after | `HarnessIdGrammarParityTest`, `ProfileValidatorTest.oneCharacterHarnessIdRefused`, `RoleArtifactValidatorTest.oneCharacterHarnessRefused` | `2d22daeaa8bd48579b02d6fec728a86e` (`harnessProfileSchema` fails on `{0,31}`) | `f5b6b229` |

Gates: `verify -Ppre-commit` green (13,325 tests) and `verify` green on the pre-merge head `f9f78691`; `verify` green on the merged head `ab340af7` (13,366 tests, compile/lint/test examined). CI run `46544486719` green on `ab340af7`. Per-head test runs: 13,320/13,321/13,324/13,325 at the successive heads, 13,366 after the `origin/main` merge.

## 2. Personas and skills

- D1–D4: `persona-implementer` (declared). Domain skills loaded and applied: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc` (all deliverables declare the same set).
- Self-review and PR-comment triage: `persona-code-reviewer` (adversarial-refute lenses).
- Skills added for surface drift: none; the endpoint-profile schema (a seventh grammar copy) was edited because the shared-block parity test reads it and the operator's "align in one step" covers it. Declared in the PR body.

## 3. Hypotheses

- D1 PNG header accepts ~2^31 dimensions — **confirmed** (`PngSanitiser` header check, pre-change).
- D1 `STRIPPED` lacks `iCCP`/`sPLT` — **confirmed**.
- D1 UTF-16 DOCTYPE missed by the ISO-8859-1 scan — **confirmed**; the BOM-less variant is refused by the StAX path (asserted, not formally measured).
- D1 sniffer skips bytes ≥ 0x80 — **confirmed**.
- D1 `requireLocalUrls` shares lower-case indices — **confirmed** (the U+0130 case was accepted pre-change).
- D2 unreadable index wedges `accept`; `isHttpsUrl` accepts userinfo; the id is echoed; `find` has a same-user race — **confirmed**.
- D3 stale wording, the `/client_id` pointer, the listing remove-and-append, the missing tests — **confirmed**.
- D4 six grammar copies (plus `BUNDLED_ICON` and the endpoint `bundled` pattern) accept a one-character id — **confirmed**; all now read the registry.

## 4. Findings

- Self-review round 1: 17 findings. Fixed: stale `core-id.adoc` paragraph; residual spec-listed "client id" names; whitespace/comment/tab bypass of `position:fixed` (now quote- and CSS-whitespace-aware); `HarnessListings` order test; crash-window wording after the reorder; sweep Javadoc; pixel-bound boundary test; neither-member message assertion; BOM-less UTF-16 control. Recorded as notes: D4 permission (operator answered, below); the "carrier" reading of the old-name fixtures (reader-level legacy retained); the endpoint schema copy; `recover`/`remove` have no production caller yet; `accept` can throw after the durable writes; some incidental runtime-test Javadoc still says "client id".
- CodeRabbit (head `601b44fb`): 3 Minor — `recover()` missed `UncheckedIOException`; the sweep deleted unrelated dotted files; `position:fixed` survived a tab/comment separator. All fixed in `0c31639b`.
- CodeRabbit (head `c97145ba`): 1 Minor — a quoted `/*` could hide `position:fixed`; fixed in `aa5011ba` (quote-aware stripper). Nitpick: the recovery test used a malformed index; fixed in `aa5011ba` (valid index + assumption).
- Sonar (new code): 6 findings at `2084268f` (S5778 ×4, S1192, S1130) fixed in `601b44fb`; S135 at `c97145ba` fixed in `c97145ba`; S3776 at `aa5011ba` fixed in `f9f78691`. Final read at `ab340af7`: **0 open, 0 hotspots, gate OK**.
- One local `verify` run failed two unrelated `DiagnosticCollectorRedactionTest` performance tests (120 s timeouts under load); the immediate re-run was green, so they are environment-dependent, not this change.

## 5. Reviewers

- **coderabbit** (required, quota-limited, review-complete-after-handling): reviewed `601b44fb` (COMMENTED, 3 findings) and `c97145ba` (1 finding + 1 nitpick). Every finding is fixed in a pushed commit, answered on its thread, and the thread resolved; `review-gate` on `ab340af7` reports `merge_allowed: true`, 5/5 findings handled, 0 unresolved threads. Triggered at 20:58Z; the first trigger was rate-limited, the review landed at 21:36Z.
- **sourcery** (optional): triggered at 20:59Z, refused on quota ("3 days 21 hours"). Optional; does not gate.

## 6. Operator questions

1. Asked: "Deliverable 4 (ask-at-refine): the harness-id pattern has six copies that disagree … How should I proceed?" Options: **Align all six against the registry (Recommended)** / **Leave the copies unchanged**. Selected: **Align all six against the registry**. The alignment is implemented in D4 and the endpoint-profile `icon.bundled` copy was included for the shared-block parity.

No free-text operator messages beyond the answer.

## 7. Rule check

- `guard: none on this harness (unenforced)`; `.plan/temp/guard.log` was not written.
- Shell file operations: none issued; files were read and edited with the file tools. No `cat`/`grep`/`find`/`ls`/`sed` for file content.
- Every build went through `plan-marshall:build-maven:maven run`; every CI action through `plan-marshall:tools-integration-ci:ci`; every script through `.plan/execute-script.py`.
- Two pre-commit runs: the first on `12c76243` (13,320 tests), the second on `2084268f` (13,324 tests); both reviewed (no rewrite diff; `git status` clean after).
- Build-server: setup preflight `ready`; every build resolved `routed`/`daemon_longpoll`; no degraded fallback and no launch-fault retry. One `timeout` at the daemon's 915 s learned bound on the first full `package`; the gate was re-run with `--timeout 1196` (later `1808`), and the merge-group run was green.
- `.plan/` state: only `.plan/temp/` (progress, landing, mutation logs) and the `ci` body slots; no spec or orchestrator file was edited by hand (the merge brought `origin/main`'s ledger as a normal merge).
- Spec read: `spec_source: ledger_worktree`; no `spec_differ` marker. `executor-skew`: `skew` (0.1.2209 vs 0.1.2216) regenerated to `match` before `resolve`.
- Base-sha evidence: not used; evidence is `mutation-after` on the plan worktree (logs above).

## 8. Build server

Setup preflight `ready`. Builds by mechanism: `daemon_longpoll` for every routed build; `in_process_fallback`: 0. Fallbacks/retries: one `timeout` at the learned bound (recorded; re-run with a raised `--timeout`), no launch-fault retry, no `killed` job.

## 9. Residue

- `recover()`/`remove()` are implemented and tested but have no production caller; wiring them to an operator surface belongs to the assembly (`plan-marshall-mcp`).
- The `origin/main` merge added PLAN-V2-216/220 code; its own `DiagnosticCollectorRedactionTest` performance tests are environment-sensitive (one local timeout, green on re-run).
- The lane does not claim the StAX `SUPPORT_DTD=false` behaviour for a BOM-less UTF-16 DOCTYPE was measured beyond the test's asserted refusal (`icon_svg_doctype` or `icon_svg_malformed`).
- `cleanup_owed=false`; the worktree and the local/remote branch were removed, and the main checkout is at `e9540494`.
