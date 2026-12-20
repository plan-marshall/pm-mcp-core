envelope_version=1
sender_type=plan
sender_id=rb-cl-24-needs-operator-overview-and-ended-work
epic=pm-mcp-core-closure
kind=landing
created=2026-12-20T11:28:39Z

Standing rules: s5, R02, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20.
Guard: guard: none on this harness (unenforced).

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-24-needs-operator-overview-and-ended-work
epic=pm-mcp-core-closure
pr=#1118
merge_state=open
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:open,self-review:clear,pr:done,reviews:open,merge:open
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

## Deliverables

All eight deliverables are implemented and committed in order; each Done-when is proved with `order: mutation-after`
(the committed fix was mutated and the named test failed; matched controls pass on the unmutated code). The PR body's
**Test evidence** section carries the same lines.

1. D1 (`0216cfe1a`) — met: `NeedsOperator`, `PlanNeedsOperator`, `HoldNeedsOperator`; `NeedsOperatorTest`, `PlanNeedsOperatorTest`, `HoldNeedsOperatorTest`; failing run `0216cfe1a` log `maven-2026-12-20-105438.log`. ADR `core-service/002`, `core-service.adoc`.
2. D2 (`e6da16a82`) — met: `RunningWork`, `ProjectDetail`, `InFlightLandingStatePort`; `RunningWorkTest`; failing run `e6da16a82` log `maven-2026-12-20-105516.log`. ADR `workflow-plan/038`.
3. D3 (`1a4577840`) — met: `ScopeEvent`, `ScopeEventStream`; `ScopeEventStreamTest`; failing run `1a4577840` log `maven-2026-12-20-105609.log`. ADR `runtime-web/002`.
4. D4 (`62cde2332`) — met: `EndedWork`; `EndedWorkTest`; failing run `62cde2332` log `maven-2026-12-20-105635.log`; package docs narrowed and README remainder named. ADR `workflow-plan/039`.
5. D5 (`27c08b421`) — met: overdue detector/acts proofs, null-digest catch, factor load, deferral fact, vanished-scope release, port failure contract, nested-object detail and refusal statement; failing runs `27c08b421` logs `maven-2026-12-20-105249.log`, `-105329.log`, `-105403.log`.
6. D6 (`d355ea580`) — met: stable identity-derived timeline sequence; `PlanTimelineTest.lateChangesKeepCursorStable`; failing run `d355ea580` log `maven-2026-12-20-105215.log`. ADR `workflow-plan/040`.
7. D7 (`76a80d5dd`) — met: traceability block (10 types, 8 tests, guides and ADRs `workflow-plan/036`, `core-store/108`, `runtime-metrics/002`), wait-row section in `02-workflow-state-store.adoc`; order `none`.
8. D8 (`df224e849`) — met: `CleanupCheck.reopenedItems` retires a reopened postponed job; `CleanupCheckTest.reopenedPostponedJobIsRetired`; failing run `df224e849` log `maven-2026-12-20-105136.log`; owed-outside rows and ADR `runtime-start/034`.
Follow-up fix `137e90d45` adds `@Builder` to `EndedWork.PlanEnd/EpicEnd` and shortens two test messages after CI scanner findings.

## Personas and skills

- Implementer persona applied for all code; `persona-code-reviewer` lenses applied to the Done-when verdicts and mutations.
- Domain skills named by the spec loaded and applied: `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`, `ref-asciidoc`; per deliverable: D1 `java-core, java-null-safety, java-lombok, junit-core, cui-testing, ref-asciidoc`; D2 `java-core, java-null-safety, junit-core, cui-testing, ref-asciidoc`; D3 `java-core, java-null-safety, java-lombok, junit-core, cui-testing, ref-asciidoc`; D4 `java-core, java-null-safety, junit-core, cui-testing, ref-asciidoc`; D5 `java-core, java-null-safety, junit-core, cui-testing, javadoc, ref-asciidoc`; D6–D8 no Skills/Persona lines in the spec.
- `skills added: none`.

## Hypotheses

- `NeedsOperatorSource`, `OverdueNeedsOperator`, `EpicRegisters` exist while no composer/overview/ended-work type exists — confirmed (`NeedsOperatorSource.java:30`, `OverdueNeedsOperator.java:26`, `EpicRegisters.java:56`; no composer before this change).
- `setup` readable from `pm-workflow`: the workspace scope status and its question log are readable through `WorkflowStatusStore` and `QuestionLog`; `PlanNeedsOperator` contributes `setup` from the workspace scope's open setup questions.
- `credential`/`bundle_drift` have no producer — confirmed; empty state and owed-outside row.
- PLAN-CL-82's in-flight port absent — confirmed; declared `InFlightLandingStatePort` in `core.spi`.
- `PlanLocation` (PLAN-CL-15) existed and is reused for archived plans — confirmed.
- `CleanupCheck.reopenedItems` kept selecting a reopened POSTPONED job — confirmed (`CleanupCheck.java:218-231` before the fix).

## Findings

- Self-review: mutation checks confirmed each named test fails on its mutation; the CI scanners found two assertion messages over 60 characters and two 4-component records without `@Builder`, fixed in `137e90d45`.
- CI run 50617447334 at `137e90d45`: integration-tests passed (21 core ITs, build green), Java 27 build passed, quarkus-alignment passed; Java 25 build failed only at the Sonar scanner step: `Could not find the pullrequest with key '1118'`.
- Local `verify -Ppre-commit` / `verify -Pcoverage`: stop at two pre-existing environment-dependent assertions of `AsciidocLinkCheckerTest` (over-long-name message; file untouched by this plan); all other 9723 pm-core tests pass.
- No PR review comments yet (CodeRabbit has not published a review; no body findings, no unresolved threads).

## Reviewers

- `coderabbit` (required): triggered `@coderabbitai review` at 2026-12-20T10:54 and re-triggered at `137e90d45` (2026-12-20T11:10); not reviewed yet (NEUTRAL/skipping); no qualifying review on record.
- `sourcery` (optional): triggered `@sourcery-ai review` at 2026-12-20T10:54; skipped by the bot.

## Operator questions

none asked.

## Rule check

- Guard: guard: none on this harness (unenforced).
- Section 1 rules kept by the run, with these disclosed deviations: the spec read used `spec_source: ledger_worktree` and no `spec_differ` marker; `executor-skew` verdict `match` (executor 0.1.2304, lane 0.1.2304).
- All commits carry the resolved trailer `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; staging was by path only; no git checkout/restore/stash/rebase; temporary files under `.plan/temp/`; CI and builds through the executor and build seam (shell git commands were used for the git history).
- Shell file operations in the run: file reads/edits by file tools; shell listings (`ls`, `find`, `grep`, `tail`, `sed`, `cat`) were used during reading of the worktree and docs (deviation from the Shell rule's read/search-by-file-tools wording); no source edits outside the worktree.
- Reviewer rule not yet complete: the required reviewer has not reviewed; the run is stopped before the merge as blocked (CI build Sonar step failure and no review).

## Build server

- Setup preflight: `down` (reason `unreachable`). Resolve also reported `build_server: down` (`unreachable`).
- Every build resolved `in_process_fallback` (reason `unreachable`): 17 targeted test runs, 2 quality-gate runs (`verify -Ppre-commit`), 1 coverage run (`verify -Pcoverage`), 2 mutation test runs, plus targeted scanner runs; no `daemon_longpoll`, no killed job, no launch-fault retry. Mechanism taken from the client's `[BUILD-SERVER] resolved build` stderr line.
- `runtime_stamp_reason` absent; `plugin_version: unknown` reported by resolve.

## Residue

- PR #1118 is open, not merged. Blockers: (1) required reviewer `coderabbit` has not published a review (`required_review_missing`); (2) CI Java 25 build fails at the SonarCloud scanner step (`Could not find the pullrequest with key '1118'`); (3) Sonar read is `undecidable` (`analysis_revision_unavailable`), so `sonar-gate` does not admit the merge; (4) local coverage/pre-commit runs hit the two pre-existing `AsciidocLinkCheckerTest` message assertions.
- Owed outside as recorded in `doc/plans/owed-outside.adoc`: routes/transport/event catalogue/machine-wide list and the injected event set (`plan-marshall-mcp`), `credential`/`bundle_drift` producers and cleanup due-check/engine wiring (`plan-marshall-mcp`), client renderings (`pm-mcp-clients`), `roadmap.adoc:706` correction (`plan-marshall-documentation`).
