envelope_version=1
sender_type=plan
sender_id=rb-cl-128-an-act-names-the-revision-it-was-made-on
epic=pm-mcp-core-closure
kind=landing
created=2027-01-01T08:05:13Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-128-an-act-names-the-revision-it-was-made-on
epic=pm-mcp-core-closure
pr=#1386
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=4
review_body_findings_handled=4
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Deliverables

Standing rules read: revision s8, rule ids R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. Commit order: none — the spec carries no commit-order constraint; one commit per deliverable as ordered, with review-fix commits after.

1. **D1 — The draft of a decomposition carries a revision** (`2977b223a`; final implementation amended in `77d24cc8b`, `21b88b489`, `354166199`, `a811fba91`). Met. Done-when (1): two writes from the same revision leave the first and refuse the second as `conflict` with the current one; a draft made after a commit refuses an act of the earlier draft; the ended-plan reaction recognises its own proposal by content (`DecompositionDraftStoreTest`, `DecompositionSubmitsTest`, `EpicEndedPlanReactionTest`, `DecompositionDraftSchemaParityTest`). Order: `test-first`; failing run at merge base `1716a14e9d1ca6094f96c9c195e2c09b4d57e387`, output identifier `maven-2027-01-01-013532` (new tests did not compile on the missing revision API); passed at the head of `2977b223a`. See the PR body **Test evidence** section.
2. **D2 — What is committed is the stored draft** (`664549347`; amended in `77d24cc8b`, `21b88b489`, `354166199`). Met. Done-when (2): an edit between review and agreement makes the agreement a `conflict` with ledger and draft unchanged; a commit stopped after each step ends complete on repeat, including `DRAFT_DELETE` (`DecompositionCommitTest`). Order: `test-first`; failing run `1716a14e9`, output `maven-2027-01-01-013532`; passed at `664549347`. See the PR body **Test evidence** section.
3. **D3 — The draft of a register's review does the same** (`3a190e272`; amended in `77d24cc8b`, `21b88b489`, `354166199`, `a811fba91`, `559e4dc20`). Met. Done-when (3): a disposition changed in the other client is refused as `conflict` with the current revision, not `IllegalStateException`; the commit resume and item guards remain (`ReviewDraftStoreTest`, `ReviewCommitTest`, `ReviewDraftSchemaParityTest`). Order: `test-first`; failing run `1716a14e9`, output `maven-2027-01-01-013532`; passed at `3a190e272`. See the PR body **Test evidence** section.
4. **D4 — A refused start offers a free name** (`50cdb3547`; amended in `77d24cc8b`, `36c5c5a55`, `354166199`, `559e4dc20`, `bea204198`, `1501a522a`). Met. Done-when (4): a taken name gives a free one inside the slug grammar (eight parts, 64 characters, skipping taken alternatives, rejecting reserved phantom shapes), a recipe, pull request, epic row and unreadable place get none, and a create without a name can take the shown one (`StartGateTest`). Order: `test-first`; failing run `1716a14e9`, output `maven-2027-01-01-013532`; passed at `50cdb3547`. See the PR body **Test evidence** section.
5. **D5 — The documents answer the clients** (`4aedf914e`; docs amended in `77d24cc8b`, `354166199`, `59e21ab74`). Met. Done-when (5): no document names `set_slug`; consent-kind link ids are held by `WorkflowParserTest.consentKindLinkId` and `OperatorLinksTest.findsConsentKindLink`; questions 3 to 8 are answered in the named sections and the merge with `origin/main` kept both PM-WF-15 traceability blocks. Order: `none` (documents; the parser and `OperatorLinks.linkOf` already accepted the colon id, now held by tests). See the PR body **Test evidence** section.
6. **Per-head runs.** Heads with canonical local runs: `4aedf914e` (`test-compile` `maven-2027-01-01-013648`, `module-tests` `maven-2027-01-01-013708`, quality gate 34,781 tests `maven-2027-01-01-010809`), `77d24cc8b` (quality gate 34,781 tests `maven-2027-01-01-023418`), `59e21ab74` (quality gate 34,919 tests `maven-2027-01-01-032726`, `test-compile` `maven-2027-01-01-035816`, `module-tests` `maven-2027-01-01-035834`), and final head `1501a522a` (quality gate 35,015 tests and coverage `maven-2027-01-01-070506`, `test-compile` `maven-2027-01-01-070421`, `module-tests` 35,015 tests `maven-2027-01-01-072817`). Intermediate review-fix pushes ran targeted tests and CI, with the quality gate or module-tests cancelled after new findings; the final head has all three canonicals green. CI run `53104434774` on `1501a522a` passed Maven Build, Integration Tests and SonarCloud Code Analysis; merge-group run `53108713872` passed before merge.

## Personas and skills

- Setup, implementation and documentation used `plan-marshall:persona-implementer`; the review cycles used the code-reviewer lenses from the runbook lane.
- D1–D4 named and loaded skills: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- D5 named the same document and test skills; no additional surface-drift skill was added.

## Hypotheses

- HYPOTHESIS: the grammar of a workflow unit takes a link whose id names a consent kind behind a colon — confirmed. The parser accepts the colon id (`WorkflowParserTest.java:1014`, `consentKindLinkId`) and `OperatorLinks.linkOf` finds the matching link by its whole id (`pm-workflow/src/main/java/de/planmarshall/workflow/engine/OperatorLinks.java:43`; test `OperatorLinksTest.java:36`).

## Findings

- Self-review: no open self-review findings recorded after the review rounds; `self-review: clear`.
- Initial CodeRabbit and Sourcery reviews: 29 CodeRabbit threads plus 2 CodeRabbit body findings, and the Sourcery reviews, handled in `77d24cc8b` and later fixes. Fixed: journal recovery, durable revision conflicts, exact committed-draft digest and ledger witness, strict row/origin/dropped/section checks, ReviewCommit revision preflight and durable revision, required identifier mutability, recipe alternative, Optional conflict values, canonical section compare, docs wording and link ids, stronger tests. Declined with reasons recorded on the threads: legacy draft reader (spec settled point: product pre-release), StartGate queue failure handling (fail-closed; no generic catch per ADR 035), same-revision content mismatch (store raises revision; `SettingsConflict` requires different revisions), epic-pointer refusal alternative (deliverable 4b limits alternatives to `plan_id_taken`), fixed mirror identifiers in StartGateTest.
- Sourcery on `943599373`: 7 findings; fixed in `21b88b489` (ledger witness for intent/origin/lifecycle replay, durable review revision when absent, recipe-prefix eligibility, deterministic same-revision test) and the queue-failure finding declined for the same fail-closed/ADR-035 reason. `bea204198` kept StartGate's private string prefixes out of the refusal-reason reflection.
- CodeRabbit on `943599373`: 3 inline threads and 2 body findings fixed in `354166199` (slug-grammar candidate normalization, `ReviewDraft` `toBuilder` and derived copies, `EpicEndedPlanReaction.proposal` journal recovery with regression test, first-write doc wording, stronger `MachineSettingsStatesTest` conflict snapshot assertion). Body findings recorded in the progress file: `coderabbit additional additional-1 — 77d24cc8b`, `coderabbit additional additional-2 — 77d24cc8b`, `coderabbit nitpick nitpick-1 — 354166199`, `coderabbit additional additional-3 — 354166199`.
- CodeRabbit on `a811fba919`: 2 threads fixed in `559e4dc20` (unsaved revision-zero review refused; derived alternatives reject reserved phantom shapes).
- CI/Sonar findings on intermediate heads: Sonar S1128/S3776 fixed in `36c5c5a55`, new-code coverage raised to 85–97% with tests, S1130/S1192 fixed in `a811fba91`, S6353 regex fixed in `1501a522a`; AssertionMessageScan violation fixed in `354166199`; `RefusedStartHoldsTest` reflection failure fixed in `bea204198`. Final Sonar read at `1501a522a`: 0 open new-code issues, quality gate OK (85.4% new-code coverage). Final `review-gate`: 0 unresolved threads, 4/4 body findings handled, `merge_allowed: true`.

## Reviewers

- **coderabbit (required, `review_complete_after_handling=true`)**: qualifying reviews on record at `4aedf914e`, `943599373`, and `a811fba919`; all findings handled. After the later tiny fixes, higher heads were neutral/skipped and no re-trigger was required under `review_complete_after_handling`; `review-gate --required-reviewer coderabbit` answered `merge_allowed: true`.
- **sourcery (optional)**: triggered initially and again at `943599373`; reviewed the PR heads through `943599373`, with 7 findings handled in `21b88b489` (one declined with reason). Its check was skipped on the final regex-only fix; it never blocked the merge gate.

## Operator questions

None asked. The run used the standing authorization of the plan and the runbook lane; no free-text operator instruction was given.

## Rule check

- Guard: none on this harness (unenforced); no guard log exists for this run.
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker was reported.
- Executor skew: `match` (executor 0.1.2371, lane text 0.1.2371).
- Rule deviations recorded: intermediate pushed review-fix heads were covered by targeted tests and CI but not by separate canonical `module-tests`/`test-compile` runs; the canonical runs are recorded for `4aedf914e`, `59e21ab74` and the final `1501a522a`. Several local full-gate/module-test builds were started and intentionally cancelled when a new review/Sonar/CI finding required another commit (progress file lists each cancellation); failures that surfaced (assertion-message scan, Sonar rules, refusal-reason reflection) were kept and fixed. No generic catch, dependency, plugin, hand-written test double or weakened assertion was added. The pre-commit quality gate, test-compile and module-tests are green on the final head. Sub-agents: reply/resolve dispatches for the CodeRabbit and Sourcery threads were used and completed; no sub-agent was killed. Local shell file operations were confined to reading/status/log capture under `.plan/temp/`; the guard was absent, so no guard-log count is claimed.

## Build server

Setup preflight state: `ready`. Build routing: `auto`; all local builds in this run took the `in_process_fallback` mechanism (daemon_longpoll: 0) because the default-routed preflight job was cancelled behind another session's `no_parallel` verify and subsequent builds were run in-process. Fallback entries: setup preflight `package -DskipTests` degraded (queue blocked by another session); all subsequent targeted tests, quality gates, test-compile and module-tests used `in_process_fallback` (their `[BUILD-SERVER] resolved build` lines name the mechanism). Killed jobs, each after a new finding required another commit: `36c5c5a55` gate, `bb40d7545` gate, `943599373` gate and module-tests, `21b88b489` gate, `354166199` gate, `a811fba91` gate, `559e4dc20` gate, `bea204198` gate and module-tests. Final green builds: quality gate `maven-2027-01-01-070506` (35,015 tests), test-compile `maven-2027-01-01-070421`, module-tests `maven-2027-01-01-072817` (35,015 tests). No `runtime_stamp_reason` was reported; plugin version is unknown.

## Residue

None open. Worktree removed without force, branch pruned locally and remotely, `main` switched and pulled to merge commit `4a82cc25e7e209fa45b394ad69e12d77c00d3b66`; no base worktree remains. Owed outside is recorded in `doc/plans/owed-outside.adoc` for `plan-marshall-mcp`.
