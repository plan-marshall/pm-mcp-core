envelope_version=1
sender_type=plan
sender_id=rb-v2-283-watch-cuts-265-closeout-landing-pin-parser-vocabulary-and-question-log-scope
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-09T04:06:02Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-283-watch-cuts-265-closeout-landing-pin-parser-vocabulary-and-question-log-scope
epic=pm-mcp-core-m2-m4-v2
pr=#812
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

# Landing — PLAN-V2-283

Standing rules: r9, R05, R06, R08, R10, R11, R12 (no record), R14, R19, R20. Guard: none on this harness (unenforced). Merge commit `22de2da59f7e6a23e5d94a52d7fe1afcfdeead43` (squash of the merge head `712e5054`), PR #812.

## Deliverables

- **D12 — met**, order `none` (docs). The `PM-WATCH-DISP-85` Guard now states the matched control (`WorkerVectorCheckTest` pins the template shapes, `ShippedProfilesTest` validates the shipped profiles) and its pointer names only what the ADR and § Launch Contract hold. Read at the head: #813 (`2a79f3b1`) rewrote the Guard and fixed the residual, so the deliverable shrank to the matched control and the provenance; the merge conflict was resolved by keeping #813's Guard and restoring the matched control. `PM-WATCH-DISP-29`'s two clauses are already in the sections the Guard names (`06-envelopes-questions-deadlines.adoc:168`, `timeouts/01-job-budgets-and-waits.adoc:558`), so nothing was restored. The `Source::` paths and the two `evaluation.adoc#results` links and the PM-MIG-5 intro sentence are restored; the header states that no size limit is recorded in the repository. Anchors 71 (70 `382035ee^1` + `PM-WATCH-DISP-87`), `Fixture::` 20.
- **D13 — met.** (a) order `mutation-after`: `CheckoutScriptsTest.refusesAFifo`, `refusesADevice`, `refusesANameWithoutAnAttributeView`, `refusesATypeChangeAfterTheOpen`; failing runs `maven-2026-12-08-211533` (refusal type mutated) and `maven-2026-12-08-211605` (after-open re-read deleted) at `8bcf842c`, passed `maven-2026-12-08-210619`. The seam (package-private `requireRegularFile`/`digest`) was the operator's selection. L3-2 and M-1 are in the class Javadoc. (b) order `mutation-after`: `SetupRunDerivationTest.recordedAspectYieldsToTheEntryAndTheMissingDirectory[1]`/`[2]`; failing `maven-2026-12-08-211644` (aspect exception reverted) and `maven-2026-12-08-211718` (missing-config branch removed), passed `maven-2026-12-08-211420`. (c) `04-ast-node-model.adoc:206` and `03-q-gate-and-execute.adoc:95` record the operator's 2026-12-01 cut with its reason and the invariant's enforced scope; ADR `workflow-verify/047` now names `plan.pmwf` as the fixture and acknowledges `LaneEntryIds`. (d) the two #755 threads are answered at the named lines; `kill_worker` is limited to work tasks. (e) no repository document repeats the two refuted lane claims. Commit `948051fd` plus review fixes `44431527`, `a00d575f`, `0c3a428d`, `70122827`.
- **D14 — met**, order `test-first`. `PlanInstanceComposerTest.landingImmunePinsAVariantMergedWithoutACall` failed at `8bcf842c` (`maven-2026-12-08-211047`) and passed at `maven-2026-12-08-211141`; the called-variant control still holds; the seven-event test count is unchanged. The review found the state-containment could match the shipped variant's own state, so only a non-shipped merged variant is read, with a regression test (`landingImmuneKeepsTheFactsWhenThePhaseHoldsOnlyTheShippedSteps`). Guide and ADR 021 stamped 2026-12-08. Commits `8834acbc`, `0108c0e2`, `e0e65b4a`, `6a756d99`/`d7fef2c0`.
- **D15 — met**, order `mutation-after`. `WorkflowParserTest.questionClasses(String)[6]` failed at `maven-2026-12-08-211755` (parser hardcoded plus enum member `EXTRA`) and passed at `maven-2026-12-08-211420`; the parser derives the set from `QuestionRecord.QuestionClass.wireName()`, and `init` is still refused. Commit `ec056921`.
- **D16 — met.** (a) order `none`: dropped as settled by #804 — the entry form is reserved at `JournalScope.plan/epic` and `LockKey.plan/epic/mailbox`, pinned by `JournalScopeTest.entryFormRefused` and `LockKeyTest.entryFormIsReservedForAnEntry`; the entry-first order is the standing not-reopened decision, and the shadowing limit is the assembly's owed derivation refusal (E31). (b) order `none`: `JobLog.readWhole(FileChannel,long)` points at `readWhole(long)` for the three size comparisons; no behaviour change. Commit `ab2a856e`.

Build gate: `verify` at the merge head `712e5054` green (14,549 tests, log `maven-2026-12-09-034032`); `verify -Ppre-commit` green at `a0ed08f1`/working tree (log `maven-2026-12-08-215338`); `package` green at `ab2a856e` (log `maven-2026-12-08-213339`). Every pushed head carried a test run.

## Personas and skills

- D12: `persona-documenter`; skills `pm-documents:ref-asciidoc`, `pm-documents:ref-documentation`.
- D13: `persona-implementer`; skills `java-core`, `junit-core`, `javadoc`, `ref-asciidoc`.
- D14: `persona-implementer`; skills `java-core`, `junit-core`, `javadoc`.
- D15: `persona-implementer`; skills `java-core`, `junit-core`, `cui-testing`.
- D16: `persona-implementer`; skills `java-core`, `javadoc`, `junit-core`, `cui-testing`.
- Read at start: `java-core`, `javadoc`, `junit-core`, `cui-testing`, `java-null-safety`. No skill added for surface drift.

## Hypotheses

- A legacy record with an entry-form scope fails at the lock-key step and, for an LLM job, inside the settlement transaction — **confirmed**: `SettlementStep.withTerminalWorker` acquires `store.lockKey(job.scope())` (`SettlementStep.java:249`), and `JobRecordStore.lockKey` routes a plan/epic scope to `LockKey.plan`/`LockKey.epic` (`JobRecordStore.java:164-168`), which refuse the entry form (ADR `core-store/092`).
- The verify-first clause for D12: a merge corrected a statement of deliverable 12 — **met**: #813 (`2a79f3b1`) rewrote the `PM-WATCH-DISP-85` Guard and fixed the residual; the deliverable shrank to the matched control and the provenance, and the merge conflict was resolved accordingly.

## Findings

- Self-review round 1: 10 findings; 7 fixed (the pin's "calls only" wording, two `@link` targets, `§ Faults` → `§ Failure Modes`, the watch attribution, a Javadoc `@link` nit, a 61-character message, the `StageRunner` TODO marker → the standard suppression), 3 refuted (the pre-commit log exists as `maven-2026-12-08-211849`; the R07 seam was the operator's selection; the anchor count is 71 total). Round 2: nothing open; one ADR-dating nit fixed in `e0e65b4a`.
- CodeRabbit (review of `70122827`): 7 findings in 5 threads, all fixed in `d7fef2c0` and each thread replied and resolved — merged-variant evidence restricted to non-shipped variants, `INV-PLAN-1`'s dominance and blocking-route limits, ADR 047's alternative sub-graph, the vector guard's residual and matched control, and the setup-run display name.
- Sonar: 4 issues on the first head (`S5778` ×2, `S1130`, `S7467`), fixed in `0c3a428d`/`70122827`; 0 open on the merge head.
- CI: green on every head after the conflict was resolved; the pre-merge head `712e5054` green.

## Reviewers

- coderabbit (required): reviewed `70122827` at 2026-12-09T03:06 (COMMENTED); 7 findings fixed and resolved; `review_complete_after_handling` held after the review, so no re-trigger was posted for the later merge head. Trigger history: rate-limited at 22:14, 23:54 and 01:25; the escalated `@coderabbitai full review` at 02:57 produced the review.
- sourcery (optional): refused (10,000 reviewed lines/month, resumes 2026-12-21); optional, never gating.

## Operator questions

1. "The executor (v0.1.2247) is older than the lane text (v0.1.2266). How should I proceed?" — options Regenerate and continue / Stop; selected **Regenerate and continue**.
2. "Deliverable 13(a) requires a test of the `view == null` branch and a test that fails when the after-open re-read is deleted … a test seam is needed. R07 says ask before a seam." — options Add minimal seam / Javadoc only; selected **Add minimal seam**.

No free-text operator messages.

## Rule check

- Guard: none on this harness (unenforced). No guard-log line was read as evidence.
- Shell file operations: the run used the file tools for reads and searches; the only shell calls were the executor, git, and the build/CI commands. No `git grep`, no `gh`/`glab`, no direct test binary.
- Build server: `down` (unreachable) at setup and for every build; all builds ran `in_process_fallback` with reason `unreachable`. No `killed` job, no launch-fault retry, no bound expiry.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ`. `executor-skew`: `skew` (0.1.2247 < 0.1.2266) at the start, regenerated with the operator's selection, re-check `match` 0.1.2266.
- Mailbox: `mailbox_state: no_mailbox`, `delivery_state: never_delivered` at every read; no item was delivered, so no disposition line was owed.

## Build server

Setup preflight: `down`, reason `unreachable`. Per-`mechanism`: every build `in_process_fallback` (the daemon was unreachable throughout); fallbacks: one entry per build, all `degraded` with reason `unreachable`. No `killed` job.

## Residue

- The assembly's plan-id derivation refusal of the entry form is owed in `plan-marshall-mcp` (owner-register E31); D16(a) depends on it for the shadowing limit.
- `LandingStepComposition`'s merge is still not wired into the assembly; the pin's merged-variant read is dormant until that wiring composes the phase (the guide and ADR 021 state it).
- The `StageRunner` suppression is the pre-commit gate's rewrite, committed on its own (`a68c64bc`), corrected to the standard line form (`a0ed08f1`).
- Sonar's PR analysis and the merge-queue merge-group run are recorded above; the quality gate passed (93.3% new-code coverage, 0 new issues).
