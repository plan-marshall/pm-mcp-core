envelope_version=1
sender_type=plan
sender_id=rb-cl-10-epic-decomposition
epic=pm-mcp-core-closure
kind=landing
created=2026-12-16T01:27:14Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-10-epic-decomposition
epic=pm-mcp-core-closure
pr=#987
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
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

# Landing report — PLAN-CL-10 epic-decomposition

Standing rules read: revision s2 (2026-12-11), rules R01, R02, R05, R06, R07, R08, R10, R11, R12, R13,
R14, R15, R18, R19, R20. Coding skills read at setup: `java-core`, `java-null-safety`, `java-lombok`,
`junit-core`, `cui-testing`, `cui-logging`; javadoc applied per the deliverables' skills. Spec source:
`ledger_worktree`, no `spec_differ`. Executor skew: match.

## 1. Deliverables

Every Done-when below is met; the PR body's **Test evidence** section carries the same order and failing-run
identifiers.

1. **D1 — intent `source_claims` and the decomposition draft (`d1744eaaf`, tests-first commit `abd672865`).**
   Met. Order: **test-first** (failing run at `abd672865`, log
   `maven-2026-12-15-194159.log`, compile failure: `DecompositionDraft`, `SourceClaim` absent). Tests:
   `EpicIntentCodecTest`, `EpicHeaderSchemaParityTest`, `DecompositionDraftSchemaParityTest`,
   `DecompositionDraftStoreTest`. The base run failed at `d9f4aa11` (`maven-2026-12-15-201910.log`). The
   intent round-trips through codec and header; the parity test fails on a schema/record difference; the draft
   round-trips, survives a simulated restart, refuses unreadable content, and is gone after commit.
2. **D2 — staged specification and submits (`9e215d849`, tests-first commit `7b399b0a1`).**
   Met. Order: **test-first** (failing run at `7b399b0a1`, log `maven-2026-12-15-194909.log`, compile failure:
   `EpicSpec` absent). Tests: `EpicSpecTest`, `DecompositionSubmitsTest`. Every submit is refused with its reason
   and accepted in its matched control; every claim-section state is covered; ledger files compare byte-for-byte
   unchanged after submits.
3. **D3 — checks and ready condition (`122565a6f`, tests-first commit `e1903531f`).**
   Met. Order: **test-first** (failing run at `e1903531f`, log `maven-2026-12-15-195601.log`, compile failure:
   `DecompositionChecks` absent). Tests: `DecompositionChecksTest`. Each check fails alone with row and cause and
   leaves the draft intact; an unplaced claim refuses agree and does so again after the named row is dropped; no
   state asks `parallelization_scope`.
4. **D4 — agreement, later run and recut (`d43c9e7cf`, tests-first commit `c36b796b0`).**
   Met. Order: **test-first** (failing run at `c36b796b0`, log `maven-2026-12-15-200112.log`, compile failure:
   `DecompositionCommit`/`RecutEvaluation` absent). Tests: `DecompositionCommitTest`, `RecutEvaluationTest`.
   First and later decompositions commit only through agreement; a crash at every step before draft deletion
   resumes to the same ledger; duplicate positions in a crash window stay readable and resume to the agreed order;
   a later run changes staged rows only; an applied recut hands `epic.recut_applied` to `ReportSink` once (EasyMock)
   with automatic on and off; add/drop/rescope waits for review with no report; decompose-again is refused by
   `EpicActGuard` on terminal/released epics and offered on active; `decomposition_pending` matches draft/proposal
   states and the negative control.
5. **D5 — operator work on redraft (`980489071`, tests-first commit `7bc70c572`).**
   Met. Order: **test-first** (failing run at `7bc70c572`, log `maven-2026-12-15-200627.log`, compile failure:
   `planC` field; matched-control assertions failed in logs of 200659/200731). Tests: `DecompositionSubmitsTest`.
   Editing an operator-edited row is refused `operator_edited`; staging a dropped plan is refused
   `operator_dropped`; the draft stays byte-identical; an instruction naming the row/plan accepts the change.

Per-head pushed test runs (`verify -Pcoverage -pl pm-core,pm-workflow -am`): `909a58daa` (12311 tests),
`5dbb5794d` (12317), `e02e11692` (12467), `521e36864` (12467), `070d98240` (12468), `676cecc24` (12468),
`90f72e96a` (12632), `25c810427` (12635). Integration (`verify -Pintegration-tests -pl pm-core -am`): 21 tests,
green at the final head `25c810427` (log `maven-2026-12-16-010117.log`). Final gate at `25c810427`:
`verify -Ppre-commit` (log `maven-2026-12-16-005507.log`), `verify -Pcoverage`
(`maven-2026-12-16-005941.log`), integration (`maven-2026-12-16-010117.log`), `verify -pl pm-workflow -am`
(`maven-2026-12-16-010256.log`), all green. Full-repository `verify` is >1,500 s on this host, so the spec's
targeted per-module commands were used with timeouts.

## 2. Personas and skills

- Implementation and build gate: `persona-implementer`; self-review and PR-comment triage:
  `persona-code-reviewer`.
- Declared skills: D1-D4 `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`,
  `javadoc`; D5 `java-core`, `java-null-safety`, `junit-core`, `cui-testing`, `javadoc`. Skills added: none.

## 3. Hypotheses

- `EpicIntent` had four members and no `source_claims`, with `requiredClaims(rowDoneWhen)` present —
  **confirmed**, base `EpicIntent.java:37-38,59`; now `EpicIntent.java` carries `SourceClaim` and
  `sourceClaims`.
- `decomposition-draft.schema.json` existed with `edited_by_operator` and `dropped` and had no Java reader/writer —
  **confirmed**; now `DecompositionDraft`/`DecompositionDraftCodec`/`DecompositionDraftStore` read it.
- The machine store has an `epics` directory kind — **confirmed**, `ProjectStore.java:61`.
- `EpicHeader.withDecomposition` and `EpicHeaderStore.update(...)` exist — **confirmed**, `EpicHeader.java:121`,
  `EpicHeaderStore.java:146`; `DecompositionCommit` consumes `update(...)`.
- No `spec.md` reader/writer or claim-section producer existed and `EpicLaunchability.ClaimSectionState` lacked
  `EMPTY` — **confirmed** at base, `EpicLaunchability.java:40,46`; now `EpicSpec` produces the four states and
  `EpicLaunchability` uses `EpicSpec.ClaimSectionState`.
- The link-grammar row already named `source_claims` — **confirmed**;
  `doc/specification/hypermedia-format/02-link-grammar.adoc:141-142` required no edit.
- HYPOTHESIS: adding `source_claims` is compatible with `epic.schema.json` embedding the intent — **confirmed** by
  `EpicHeaderSchemaParityTest` green at `d1744eaaf`.
- HYPOTHESIS: commit writes resume to the same ledger in the specification's order — **confirmed** by
  `DecompositionCommitTest.crashResumesToSameLedger` and `DecompositionCommit.java:170-198`.

## 4. Findings

- **Self-review:** round 1 fixed 14 findings; round 2 fixed 4 residuals and the draft-store delete minor; round 3
  found no blocker/major and fixed one guide wording minor; self-review **clear**.
- **Sonar:** first read at `8ad1abe03` had 41 new-code issues, all fixed in `1b916de2c`/`295a05ab5` (0 at
  `15b8a83b9`); new findings after later heads fixed in `521e36864` and `676cecc24`; final confirmed read at
  `25c810427`: **0** open issues/hotspots, gate OK (85.3% new coverage, 0.7% duplication, 100% hotspots reviewed).
- **CodeRabbit first pass (8ad1abe03):** 7 inline major threads fixed in `e02e11692` (section boundary invariant,
  committed-claim placement, workstream merge, section ownership validation, restage/drop overlap, proposal-only
  drop, recut intent/workstream review routing) and resolved; 18 additional body findings fixed or answered (member
  lists follow the repository's static-constant plus parity-test convention; report dedup deferred to a durable
  proposal/report identity follow-up).
- **CodeRabbit follow-up:** reordering an operator-dropped row or using it as an `after` anchor is refused
  `operator_dropped` unless named by the instruction (fixed in `070d98240`, tested in
  `DecompositionSubmitsTest.reorderOperatorDroppedGuard`).
- **CodeRabbit second pass (90f72e96a):** 9 inline threads; 7 fixed in `25c810427` (dangling-symlink read via
  `StoreSnapshot`, forced file/directory for `spec.md` durability, deliverables counting through deeper
  subsections, generated contract fixtures, required-field parity comparison, position-sorted effective order,
  generated fixture timestamps/criteria) and resolved; 2 answered and resolved with stated reasons (report
  deduplication across report-append/return crash and persisted recut target order need a new durable record/port
  outside PLAN-CL-10's schema).
- **Sourcery:** optional reviewer refused at `8ad1abe03` because the diff exceeded its 150,000-character limit.
- **CI:** final head `25c810427` green across Maven build (25/27), integration-tests, SonarCloud, config, gate,
  dependency-review.

## 5. Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling=true`): triggered
  `2026-12-15T21:38:19+01:00` on `8ad1abe03`; reviewed `2026-12-15T21:57:21Z` on `8ad1abe03`, then reviewed later
  pushes as quota allowed. A qualifying review is on record; no re-trigger was required after `070d98240`,
  `676cecc24`, `1cb5bc3ae` and `25c810427`. Review gate at `25c810427`: `merge_allowed: true`, `all_handled`.
- `sourcery` (optional): triggered `2026-12-15T21:38:35+01:00` on `8ad1abe03`; refused
  `2026-12-15T21:38:41Z` (review limit 150,000 diff characters).

## 6. Operator questions

None asked.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`; no guard-log line exists for the run.
- Shell operations issued: git worktree/commit/push commands, `git fetch`/merge/ancestor checks, CI/provider
  commands through `execute-script.py`, build commands through `execute-script.py`, and `python3` shell one-liners
  used to read build logs and parse TOON comment output. No direct `main` push and no force-push/rebase was used;
  every commit carries `Co-Authored-By: plan-marshall <noreply@cuioss.de>`.
- Spec read: `spec_source=ledger_worktree`, no `spec_differ`; executor skew: match.

## 8. Build server

- Setup preflight: `build_server: down (unreachable)`.
- Every build resolved `mechanism=in_process_fallback` because `marshalld` was unreachable
  (`reason=unreachable`, `serialization=directory-only`); no daemon-longpoll build ran. Builds degraded to the
  in-process fallback throughout; final gate logs: `maven-2026-12-16-005507.log` (quality gate),
  `maven-2026-12-16-005941.log` (coverage/module-tests), `maven-2026-12-16-010117.log` (integration),
  `maven-2026-12-16-010256.log` (pm-workflow verify). No killed jobs.
- Runtime stamp re-resolved at landing: `harness=opencode`, `model=deepseek-v4.1-flash/high`, `effort=high`,
  `plugin_version=unknown`, `executor_version=0.1.2268`, `runtime_stamp_reason` absent.

## 9. Residue

- Two heavy-lift CodeRabbit findings are deferred rather than built in PLAN-CL-10: (1) deduplicating
  `epic.recut_applied` across a crash after report append but before `evaluate` returns, which needs a durable
  proposal/report identity beyond `ReportSink`'s current contract; (2) persisting the complete recut target order
  before row moves for partial-proposal crash recovery, which needs a new machine-store record outside
  PLAN-CL-10's `decomposition.json` schema. Both are recorded in the PR threads as residue.
- PR #987 merged through the merge queue at merge commit `9a112dd567f9526da737a26016dacd61a07ad00a`; worktree
  removed, local and remote branch pruned, main switched and pulled; base evidence worktree removed earlier
  (`cleanup_owed=false`).
