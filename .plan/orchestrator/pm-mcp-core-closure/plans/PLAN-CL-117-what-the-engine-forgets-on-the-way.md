# PLAN-CL-117: What the engine forgets on the way: an exit, a return, a guard, a commit, a refused start

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R14 and R15: engine code and trust boundaries.)

Plan parameters:

- R06 developer documentation: `workflow-engine.adoc`, `workflow-verify.adoc`, `workflow-execute.adoc`, `workflow-epic.adoc` and `workflow-land.adoc` of `pm-workflow/doc/developer/`, `core-findings.adoc` and `core-analysis.adoc` of `pm-core/doc/developer/`. ADRs: amend `workflow-engine/042`, `workflow-verify/056`, `workflow-epic/020` and `workflow-land/003`; a new one only for a design decision the constraints below do not settle.
- R12 log message holder: `WorkflowLogMessages`; no new record is expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Three landings of 2026-12-28 left the engine with five statements it does not keep: the window of a revision stays open for a plan that rests on the exit of its phase, a return whose composition was refused goes on as if the pull request had been adopted, a link is offered whatever its configuration clause says, the commit of an interrupted remediation is lost when only leftovers remain, and a row whose project no longer admits starts is refused on every pass with no reason written. The landing of PLAN-CL-113 adds what callers of the short landing, the review and the waivers would build on wrongly.

## Provenance

- `landings/PLAN-CL-116.md`, majors M3 and M4 (deliverable 1); `landings/PLAN-CL-110.md`, majors M1 and M2 (deliverables 2 and 3); `landings/PLAN-CL-108.md`, major M2 and minors 1 to 4 (deliverable 4). `landings/PLAN-CL-113.md`, minors 2 to 7 (deliverable 5). Pull requests #1303, #1304, #1316, #1317, #1318. Every major was re-read by the orchestrator at `0a4367daf` on 2026-12-28.

## Deliverables

5 deliverables, one pull request, one commit per concern, in this order.

1. **Every way out of the run closes the window, and a return is composed however it is resumed (tests first, R10).** (a) Verify first: re-read `WorkflowEngine.Run.chain`, `enter`, `callsTheHandBack`, `composeAtEntry` and `pauseHolds`, `RevisionWindow`, `InstanceComposition.Entry`, ADR `workflow-engine/042`, State Catalogue 03 (`execute.envelope-ready`) and 04 (`finalize.adopt-pr`). (b) A plan paused `after_task` rests on the terminal `hand_back` of its phase: there the caller's route for that exit leads to the call of the hand-back, and the status says `post_run_only` from there on. The same holds for a phase of the land lane that ends so. (c) When the composition of an entry was refused and its condition clears, the advance enters the same state with the entry that was refused (state left and outcome) and asks the port again; the plan never goes on in `finalize.next-step` on the version of an adopted plan. A second composition within the advance that creates the plan is composed in the next advance and not refused for good. (d) Texts: `RevisionWindow` and ADR 042 ("every way out", "needs the operator", and the rule that the entry of the hand-back records a step `failed`, which no engine code does: say whose it is), Store Schemas 02 (`post_run_only`: the call state and the exit), Store Schemas 01 and `core-queue.adoc` (a suspended asker is withdrawn too), State Catalogue 04 and Workflow DSL 03 (`local_only` completes no step on the way into the hand-back), the Javadoc of `TaskProtocol` that no task waits in a stale envelope (a fenced or swept one can).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The configuration clause of a guard acts at run time (tests first, R10).** (a) Verify first: re-read `GuardEvaluator`, the facts it is handed, `WorkflowEngine.linkOf`, `ConfigReachability`, Workflow DSL 01 (_Configuration-dependent guards_) and 04 (the link node and Rule 3), ADR `workflow-verify/056`. (b) A guard with the clause holds only where every key it names has the named value in the effective configuration; a key without a value does not match, a configuration that cannot be read is undecided like any other fact. An act on a link whose clause does not match is refused as for a guard that does not hold. (c) A state in which some combination that reaches it switches off every way on is refused by the verifier, since the plan would rest there with nothing to choose; the default routes and the abort count as today. (d) Texts: ADR 056 (its limit "offered at run time whatever its clause says"), ADR `workflow-verify/037` (a `derived.` key in the clause is refused), the Javadoc of `VerificationRule` (`CONFIG_KEY_BINDING`, `REACHABILITY`), Rule 1 in Workflow DSL 04 (the checks of the clause's keys), the number of rules in `workflow-verify.adoc`, and "512 combinations" in `WorkflowValidatorTest`. The table of links in the diagrams shows the clause, so that two links that differ in it alone can be told apart.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The commit of an interrupted remediation is recorded also when only leftovers remain (tests first, R10).** (a) Verify first: re-read `RemediationCommit.call`, `settle` and `settleLeftovers`, `ChainTailCommit.decide` and `workflow-execute.adoc` (recovered rows, _Committing the Fix_). (b) `settleLeftovers` takes the commit of the earlier attempt and the round of the fix as `settle` does: when the ledger lacks its rows, they are written with the hand-back, with the unplanned changes and the commit in the record of its round; when it has them, none is written again; without an earlier commit nothing changes. (c) The Javadoc and the guide say which of the two ends a resumed attempt takes. ADR `workflow-finalize/013` says when a reordered history lets a new secret take an accepted key (`AddedLinesStep.markCommits`), instead of "only after the accepted line is gone".
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A start that is refused for good is held with its reason (tests first, R10).** (a) Verify first: re-read `RefusedStartHolds`, `EpicReconciliation`, `StartGate.open`, `LifecycleGate.decide`, `EpicRowSourceRead.Refused`, ADR `workflow-epic/020`. (b) `lifecycle_closed` is a reason a row is held with; a pass during a release keeps the hold and the pass after a refused release lifts it; a hold for another reason is not lost because the lifecycle is asked first. (c) Only a live row is asked and lifted, as `PrerequisiteHolds` does: a retired row is not written again. A row whose hold was lifted while automatic is off is reported `epic.launchable` again. (d) One contract for the reason: what `EpicRowSourceRead.Refused.holdReason` returns is either a reason of `REASONS` or named as one that holds nothing, and a test derives the two sets from the code. `row_unknown`, which can never be written, leaves the list or the text says why it stands there. (e) State Catalogue 01, 06 and 09, Model Work 08, ADR 020 and the owed row say the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **What the callers of a short landing, a review and a waiver are told is true (tests first where code changes, R10).** (a) Verify first: re-read `ShortLandingWait`, `ShortLandingStates.ended`, `ShortLandingGitPrimitive.carryingBranch`, `MergeOutcome.Kind`, `ReviewDraft.acceptRemaining`, `ReviewDraftStore.write`, `BarrierPredicates` (the waiver keys), `CodeAnalysisProviderRegistry`, `DecoyPlacement` (the manifest lock), ADR `workflow-land/003`, State Catalogue 18, Store Schemas 13 (_Lock Manager_). (b) ADR 003: a retry on the new head can succeed where the branch still carries the change alone (for example after "Update branch"); the end stays `refused`, the pull request stays open, and a landing started anew goes on with it. The guide and State Catalogue 18 say what the operator does then. The ADR also says that `Exit` names the end and nothing here reads it, so what keeps the release free is that `ended` is called, and where a caller still chooses the exit itself. `InFlightLandingStatePort` names the fifth end. (c) `owed-outside.adoc`: the wait loop maps `MergeOutcome.Kind.HEAD_MOVED` to `mergeRefusedForOtherHead`; the act `accept_remaining` compares the version of every listed item with the register before it calls `acceptRemaining`, and holds the lock of the epic over the read, the decision and the write of the draft. (d) An analysis provider whose id is the wire name of a finding source is refused at the registration, so a waiver of `findings:review` can never mean a provider. (e) Store Schemas 13 names the lock of the decoy manifest as the fourth one outside the lock manager and the evidence failures among the leaf locks, and says that all three actions on the git baseline read the digest, git subprocesses included, under its lock; `LockManager`, `core-service.adoc` and the ADRs that say "every acquisition" follow. (f) The texts that still tell the old source of a review comment: `core-analysis.adoc` and `core-findings.adoc` ("one exemption"), the Javadoc of `BarrierPredicates` (`provider`), ADR `core-findings/001`. (g) `ReviewProposalsTest.rationaleWithAHiddenCharacterRefusesTheSubmit` asserts the code of the refusal, and `ArchiveFetcherTest` the refusal and not the exception alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a plan paused `after_task` whose envelope ends `lost` refuses a revision while it rests, also after a restart; a return whose composition was refused composes the post-run-only version once the condition clears; each fails without the change; (2) a link whose clause does not match the configuration is not offered and its act is refused, the matched control is offered, an unreadable configuration raises `guard_indeterminate`, and a unit with a state that a combination leaves without a way on is refused; (3) an attempt that committed, stopped and finds a kept leftover alone writes both rows, the unplanned changes and the fix commit once; (4) a row of a project enrolled again without `--pilot` is held `lifecycle_closed`, keeps it over a second pass and loses it when the project admits starts again; a row held `project_not_ready` is held, with whichever reason is true, through a release that is refused; a retired row is not written; (5) a provider whose id is a wire name of `FindingSourceKind` is refused by name for each of them, and the shipped ids register as before; the test of the hidden character fails for another refusal code; ADR 003, the guide and State Catalogue 18 say the same about a moved head; no text here says that every lock goes through the lock manager or that `provider` is for `analysis` alone.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-28):** the window closes where the exit is taken, so also at the terminal `hand_back` of a phase, because ADR 042 promises every way out (~88 %). A refused composition is made again for the same entry when its condition clears, as every other composed event is; the entry comes from a lasting record, first the history's last `left` line, and only if that does not serve from a new member of the status with its ADR (~80 %). The clause of a guard acts at run time as the grammar says ("exactly when"), and not the grammar is changed to what the code does, because Rule 3 judges reachability by it (~82 %). `lifecycle_closed` holds a row like every other refusal: every pass asks again and lifts the hold when the release was refused, so the reason ADR 020 gave for the exception does not hold (~85 %). A short landing whose pull request got another head stays `refused` without an act, as State Catalogue 18 has it: a landing started anew finds the branch and goes on, so nothing is lost; the ADR gives the wrong reason for it, and that is what changes (~78 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the routes and the wiring (`owed-outside.adoc`); two sources that wait for each other at a scope of 1 and the other minors in the closing register; the values of a derived fact.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `Run.chain` enters a state, closes the window only at `finalize.hand-back` or at a call state that leads there, and then lets the pause hold at any other state, a terminal of a phase included.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: WorkflowEngine.java Run.chain, enter, callsTheHandBack, pauseHolds
- OBSERVED: The state left and its outcome live in two fields of the advance and are gone when a later advance enters the state again.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: WorkflowEngine.Run leftStateId, leftOutcome; enter
- OBSERVED: `GuardEvaluator` evaluates the expression of a guard and not its clause, and `linkOf` asks no guard.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: GuardEvaluator.raiseUndecided; WorkflowEngine.linkOf; workflow-dsl/01-grammar.adoc:270
- OBSERVED: `settleLeftovers` takes no earlier commit and returns no rows, while the guide owes the recovered rows with the hand-back.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: RemediationCommit.settleLeftovers; workflow-execute.adoc, recovered rows
- OBSERVED: `LifecycleGate.decide` answers `lifecycle_closed` for every project without `pilot` while the gate is closed, and `RefusedStartHolds` writes nothing for it and lifts a hold on any other answer.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: LifecycleGate.decide; RefusedStartHolds.REASONS, stands; StartGate.open
- OBSERVED: `prepare` fetches the branch of the pull request and goes on with its present head when it carries the change alone, so a retry after a moved head can succeed.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ShortLandingGitPrimitive.carryingBranch, land; ADR workflow-land/003 Alternatives
- OBSERVED: A waiver key of a review finding is `findings:review` and one of an analysis finding is built from its provider id, which the registry does not compare with the names of the sources.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: BarrierPredicates waiver keys; CodeAnalysisProviderRegistry
- OBSERVED: The decoy manifest takes its lock with `tryLock` on its own channel, and Store Schemas 13 names three exceptions.
  - verdict: corroborated | checked_at: c433e025b | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: DecoyPlacement.java:1349; store-schemas/13 Lock Manager
- HYPOTHESIS: the last `left` line of the plan history names the state and the outcome an interrupted entry needs; confirm at `PlanHistoryLine` and at the transaction the condition is written in.
- HYPOTHESIS: the caller of the guard evaluation can hand in a read of the effective configuration without a new dependency; confirm at the facts of the guard and at `ConfigKeyRegistry`.
- HYPOTHESIS: no shipped or test unit has a state that the new refusal of deliverable 2 (c) hits; confirm over the unit files.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WorkflowEngineTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RevisionWindow.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RevisionWindowTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RevisionWindowEngineTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/GuardEvaluator.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/GuardEvaluatorTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstanceComposition.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/ConfigReachability.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/ConfigReachabilityTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/WorkflowValidatorTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationRule.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/StateTransitions.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/AsciiDocTableRenderer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/RemediationCommit.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/RemediationCommitTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/RefusedStartHolds.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/RefusedStartHoldsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicReconciliation.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicReconciliationTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicNextWork.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicNextWorkTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicRowSourceRead.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicRowSourceReadTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `pm-workflow/doc/developer/workflow-execute.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-core/doc/developer/core-queue.adoc`
- `pm-workflow/doc/adr/workflow-engine/042-the-engine-clears-a-queued-revision-where-the-plan-leaves-its-window.adoc`
- `pm-workflow/doc/adr/workflow-verify/056-a-guard-names-the-configuration-value-it-needs.adoc`
- `pm-workflow/doc/adr/workflow-verify/037-reads-config-never-names-a-fact.adoc`
- `pm-workflow/doc/adr/workflow-epic/020-a-refused-start-holds-its-row-and-every-run-asks-again.adoc`
- `pm-workflow/doc/adr/workflow-finalize/013-a-sanity-step-reads-only-values.adoc`
- `doc/specification/workflow-dsl/03-reference-excerpt.adoc`
- `doc/specification/workflow-dsl/04-ast-node-model.adoc`
- `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`
- `doc/specification/state-catalogue/04-plan-finalize-terminal.adoc`
- `doc/specification/state-catalogue/06-setup-epic-other.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `doc/specification/store-schemas/01-format-and-session-log.adoc`
- `doc/specification/store-schemas/02-workflow-state-store.adoc`
- `doc/plans/owed-outside.adoc`
- `pm-core/src/main/java/de/planmarshall/core/analysis/CodeAnalysisProviderRegistry.java`
- `pm-core/src/test/java/de/planmarshall/core/analysis/CodeAnalysisProviderRegistryTest.java`
- `pm-core/src/main/java/de/planmarshall/core/service/LockManager.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/BarrierPredicates.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewProposalsTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/kit/ArchiveFetcherTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/InFlightLandingStatePort.java`
- `pm-core/doc/developer/core-analysis.adoc`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-core/doc/developer/core-service.adoc`
- `pm-workflow/doc/developer/workflow-land.adoc`
- `pm-workflow/doc/adr/workflow-land/003-the-observation-decides-a-short-landing-and-one-set-names-its-causes.adoc`
- `pm-core/doc/adr/core-findings/001-registry-keyed-by-the-store-source-vocabulary.adoc`
- `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `WorkflowEngine` with PLAN-SE-02 of `pm-mcp-core-shared-engine`, and `StateTransitions` with its later plans: this plan lands first, because it changes what the interpreter does and the other moves it unchanged. The owed register with every plan.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-117-what-the-engine-forgets-on-the-way.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
