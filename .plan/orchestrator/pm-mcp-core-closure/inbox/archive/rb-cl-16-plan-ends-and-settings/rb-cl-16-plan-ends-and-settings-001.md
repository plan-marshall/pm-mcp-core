envelope_version=1
sender_type=plan
sender_id=rb-cl-16-plan-ends-and-settings
epic=pm-mcp-core-closure
kind=landing
created=2026-12-14T13:54:01Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-16-plan-ends-and-settings
epic=pm-mcp-core-closure
pr=#916
merge_state=merged
cleanup_owed=false
deliverables_total=5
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

# PLAN-CL-16: The ends of a plan and a plan's settings — landing

Standing rules: **s2, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20** (read completely at session start).
Merged through the merge queue as **7cee5befe36937a3a2528c73e93b450d01f29c7f** (PR #916).

## Deliverables

1. **D1 — the outcome of an end and the act that chooses it: met.** `PlanOutcome` (eight values, phase, `of`, `classify`), the
   typed `WorkflowStatus.outcome` and codec member, and `PlanEndActs.prepare`. Test: `PlanOutcomeTest` (order `test-first`;
   failing run at `d9f4aa11a601`, log `maven-2026-12-14-085216.log`, `Klasse PlanOutcome` absent; passed at `4f6b9be80`).
   Out-of-list and pre-terminal refusals in `WorkflowStatusCodecTest`.
2. **D2 — the end transaction: met.** `PlanEndActs.end`, the archive, lesson release, worker end, report, `ScopeEnd` for
   plans. Test: `PlanEndActsTest` (order `test-first`; failing run at `d9f4aa11a601`, log `maven-2026-12-14-085307.log`,
   `PlanEndActs` absent; passed at `4f6b9be80`). `ReportSink` is **PLAN-CL-20's** (`9b78d1727`). The lesson release goes through
   `LessonStore.release`, because `PLAN-CL-60`'s `LessonClaimEnd` has not landed.
3. **D3 — settings read with their origin: met.** `PlanSettings.read`, `PlanAxisLevels.postureLevel`. Test:
   `PlanSettingsTest` (order `test-first`; failing run at `d9f4aa11a601`, log `maven-2026-12-14-085340.log`, `PlanSettings`
   absent; passed at `4f6b9be80`). The origins are **derived here** from `PlanAxisLevels`; `PLAN-CL-86`'s resolver has not
   landed. `PlanOverridesStore.write`'s revision rule is kept.
4. **D4 — the settings change: met.** `PlanSettingsChange.change`, the three ADRs, the developer guides, the Traceability
   lines of `PM-WF-23`/`PM-WF-25`, and tasks 2/3 removed from the package file. Test: `PlanSettingsChangeTest` (order
   `test-first`; failing run at `d9f4aa11a601`, log `maven-2026-12-14-085403.log`, `PlanSettingsChange` absent; passed at
   `4f6b9be80`). `PlanInstanceComposer`'s `position_not_contained` check (`:248`) is kept; the act that reaches it is new.
5. **D5 — the `now` pause and the merge section: not fully met.** The refusal is surfaced and the merge section is the
   explicit non-waiting set; order `mutation-after` (reverting `bc44a5e3f` failed `pauseNowSurfacesRefusedWorkerEnd`,
   `pauseNowInMergeSectionKeepsPausing` and `shouldHoldAtOnceInTheMergeEvidenceWait`, log `maven-2026-12-14-085536.log`;
   restored and green at `7351104fd`, log `maven-2026-12-14-085652.log`). **Not evidenced:** the Done-when's clause
   "`PlanWorkerEnding.ending` and `.cancelling` select only the named plan's generations and jobs, each shown by a test that
   fails at the head of `main`" has no failing-run artifact: the existing filters already select by plan, and the new
   `planEndedMaps` test fails at head only because the `PLAN_ENDED` mapping is absent. This leaves D5 not fully met, so
   `deliverables_done` is 4 of 5.

Build gate: `test -pl pm-core,pm-workflow,pm-runtime -am` green at the final head (`15 660` tests, log
`maven-2026-12-14-131733.log` coverage run); `verify -Pcoverage` for the three modules green at `dff50e927` (log
`maven-2026-12-14-131733.log`); `verify -Pintegration-tests -pl pm-core -am` green (log
`maven-2026-12-14-132250.log`); CI green on the merge head. `verify -Ppre-commit` stops in `pm-provider-git` on the host's
`gpg.format=ssh` with no signer (`UnsupportedSigningFormatException`) — environment-dependent, in a module this plan does
not touch; its rewrites were reviewed and committed (`7351104fd`), and the scoped `verify -Ppre-commit -pl
pm-core,pm-workflow,pm-runtime -am` was green.

## Personas and skills

Per step: `persona-implementer` for the production code, `persona-module-tester` for the tests, `persona-code-reviewer` for
the self-review and the PR-comment triage. Per deliverable the spec named `pm-dev-java:java-core`,
`pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core` and `pm-dev-java-cui:cui-testing`; D4 also
named `pm-documents:ref-asciidoc`. No surface drift beyond the declared modules; the one new engine helper (`MergeSection`)
stays in `pm-workflow`.

## Hypotheses

- "The outcome is retained text and a closed type must reconcile with `ScopeEnd.Outcome`'s four values": **confirmed**
  (`WorkflowStatusCodec.java` typed set; `core/spi/ScopeEnd.java` Outcome).
- "A plan's role qualification state can be read through the existing store without a new port": **confirmed**
  (`QualificationRecords`/`QualificationLookup` exist); the read marks an unqualified role and leaves the qualification
  fallback to the tasks.

## Findings

- Self-review round 1 (20 open): all addressed or dispositioned. Fixed: the `pausePlan` re-queue of an ending plan's tasks
  (new `TaskProtocol.endPlan` withdrawing them), a `SettingsConflict` check before composition, providers and integrations
  read, stale Javadoc/guide/ADR claims, S107 suppressions, `S6878`/`S1192`/`S3776`/`S1481` findings. Deferred with reasons:
  the report's `Outcome.Value` duplication (`PLAN-CL-21`'s public type), the resumable post-commit cleanup journal (runtime
  recovery), the consultation-task atomicity (consultation protocol), the effective-pair catalogue check for a partial
  role override (needs the lower layers; the composition refuses where a unit uses the role).
- CodeRabbit (two reviews, 20 + 6 inline): every thread answered with a fixing commit or a stated reason and resolved.
  Fixes include the merge-section Javadoc/ADR wording, `Objects.equals` for the base-branch guard, `@Nullable` parameters
  instead of `Optional` parameters, the attempt-end clamp to the offer, the answer-delivery prune, and generated test data.
- CI: one `quarkus-alignment` failure was a Maven Central `HTTP 429`; the rerun passed. No code cause.
- Sourcery: refused the PR as above its 150 000-character review limit; it is an optional reviewer.

## Reviewers

- `coderabbit` (required, `review_complete_after_handling=true`): reviewed `997094446` and re-reviewed `85fcf7d9` (marker
  `kind=reviewed`), all findings handled, 0 unresolved threads on the merge head; no re-trigger needed.
- `sourcery` (optional): refused on the diff size; not gating.

## Operator questions

None asked. The harness offered the question tool; no decision required it.

## Rule check

- `guard: none on this harness (unenforced)`; `guard_log` is not applicable.
- Rule breaks of this run: (a) two shell `sed` rewrites of the three ADR link lines — a Shell-rule breach (file edits belong
  to the file tools); the result was reviewed and committed in `51eb0a396`; (b) `git add -u` was used once and then
  unstaged with `git reset` before committing by name; (c) three CodeRabbit thread bodies were recovered from this run's own
  saved tool-output artifact outside the repository (`~/.local/share/opencode/shell/...`), because the comment listing was
  truncated — no credential or configuration was read; (d) `git checkout-index` restored one tracked base-tree file that a
  copied test had replaced, instead of the base-evidence recipe's save-and-copy.
- `spec_source: ledger_worktree`, no `spec_differ` marker. `executor-skew: match` (`0.1.2266` both). Head of `main` at
  start `ad823100e`; re-read at `9b78d1727` (PLAN-CL-20 landed, settling `ReportSink`). The base branch moved three times
  during the run (`412c3b39f`, `12dc07672`, `59c1b2d9a`); each was merged and the gate re-run.
- Build server: `down` (`unreachable`) at setup; every build ran `in_process_fallback`; no launch-fault retries; one
  targeted run answered `indeterminate` (`test_run_executed_nothing`) because the named test class did not exist.
- Residue: the D5 selection sub-clause (above); the deferred review findings (above); the owed-outside list of the PR body.
