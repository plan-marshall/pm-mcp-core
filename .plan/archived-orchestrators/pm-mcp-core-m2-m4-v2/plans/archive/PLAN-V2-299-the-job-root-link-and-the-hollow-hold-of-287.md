# PLAN-V2-299: The job-root link and the hollow hold of the PLAN-V2-287 landing

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
origin: the landing of PLAN-V2-287 (#837, `820d9a5c`, 2026-12-10; record `landings/PLAN-V2-287.md`, findings L3-1, L3-2, the layer-2 D2 major and the false D5 statement). Reported to the operator in the turn they were recorded; staged on the operator's word of 2026-12-10 ("stage the fix plan").
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-299-the-job-root-link-and-the-hollow-hold-of-287.md` and is queued as one row file, `queue/PLAN-V2-299.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every fix is proved by a test that fails first; R13 and R16 because the isolation stage deletes files in a worker-writable directory next to the operator's home.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-worker.adoc`; the ADR directory `pm-runtime/doc/adr/runtime-worker/` only if a deliverable takes a new design decision; layout: workstream WS-04.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-security`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Two layer-3 majors and the statements that hide them, left by the PLAN-V2-287 landing. **(1) The isolation cleanup follows a link at the job root.** `IsolationStage.removeStageFiles` and `deleteBelow` (`IsolationStage.java:276-318` at `820d9a5c`) check every component *below* the job root for a link, never the root itself. In the three-launch fallback the job root is `…/job-isolation-N/work` (`ProbeWorkspace.java:176`), the worker's own working directory inside a directory the stage also writes (`placeLaunch`, `:258-263`); a worker that renames `work` and puts a link to `$HOME` in its place makes the cleanup resolve `~/.claude/settings.json`, find no link below the root, and delete the operator's settings file. **(2) The hold form credits a fresh run.** `ResumabilityStage.verdict` measures the hold with `form(observations, 0, canary, window(observations, 0), MAX_HOLD_SECONDS)` (`:182-185`), and `form` (`:246-260`) credits any job that `SUCCEEDED` and whose output contains the workspace canary, over that job's own elapsed time. The specification row (`doc/specification/harness-profiles/01-profile-schema.adoc:420`) asks for an ask through the `ask` link, an answer after each chosen bounded-wait window, and the same generation continuing, applying the answer and naming the canary without reading it again; none of that is observed, so a hold-only draft (the shape the specification and ADR `core-profile/018` require to be legal) passes on a fresh headless run, and `max_hold_seconds` is run time. **(3) Two statements say more than the code:** `doc/implementation-watch/harness-profiles.adoc:378` says the cleanup "follows no link at any component", and the Javadoc of `DecoyPlacement.MANIFEST_NAME` says a killed placement "is recovered by the next run of any stage" while only the isolation and paths stages recover it. **No change outside these defects and the statements about them; every suite that passes today passes with the same test count per class, except the tests this plan adds.**

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **No delete of the isolation cleanup follows a link at the job root (landing 287 L3-1; tests first, R10).** (a) Verify first, at the head of `main`: read `IsolationStage.prepare`, `placeLaunch`, `removeStageFiles`, `deleteBelow` and `ProbeWorkspace.jobDirectory`, and say in the progress note every path component between the workspace root and each deleted entry that a worker can replace, for both the fallback and the non-fallback job root. (b) Every delete of the cleanup is anchored at a directory the stage created and the worker cannot replace without the stage noticing: a job root (or any component between the workspace root and it) that is a link, or that no longer is the directory the stage created, is removed as the link or left alone and reported, and its target is never entered; the instruction files are deleted the same way. (c) The tests: a fallback job root `work` replaced by a link to a directory holding `.claude/settings.json` leaves that file in place after the cleanup — fails at the head (the file is deleted), passes after the change (a failing run id); the same shape for the non-fallback root if (a) finds it replaceable; a real `work` directory is cleaned as before (the matched control). The tests assert that the link itself is gone and its target untouched, not only that the target survives.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The hold form is never credited on a fresh run (landing 287 L3-2 and its layer-2 D2 major; tests first, R10).** (a) Verify first: read `ResumabilityStage` (`HOLD_TASK`, `verdict`, `form`, `window`), the stage's job path (`StageWorkerJobs`, `StageObservation`, `StageFacts`) and the `resumability` row of `01-profile-schema.adoc:420`, and say in the progress note whether the runtime, on the stage's job path in this repository, can observe a worker's ask through the `ask` link, answer it after a chosen window, and see the same generation continue. (b) If it can: the hold is credited only on that observed cycle — the ask observed, the answer given after the window, the same generation continuing and naming the canary — and the recorded seconds are the window the runtime waited, never the job's run time. If it cannot: the hold is reported unmeasured (the same `notMeasured` the resume form uses), the stage never credits `hold=true`, and the live measurement is owed on an operator host and listed so; that outcome is reported in the landing message as the Done-when's second branch, not as the first. (c) The tests: a scripted harness whose fresh headless run reads the canary and succeeds, under a hold-only draft, is credited `hold=true` at the head and is not after the change (a failing run id); a hold-only draft without a measured cycle does not reach `PASSED`; the resume form's tests of PLAN-V2-287 pass unchanged (the matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The statements say what the code does (landing 287 D5 false statement and the `MANIFEST_NAME` Javadoc; documentation).** (a) `doc/implementation-watch/harness-profiles.adoc` states what the cleanup guards after Deliverable 1 (which components, and what happens to a replaced root), and what the hold measures after Deliverable 2; `pm-runtime/doc/developer/runtime-worker.adoc` says the same. (b) The Javadoc of `DecoyPlacement.MANIFEST_NAME` names the stages that recover a killed placement (isolation and paths), or the code does what it says; no other line of `DecoyPlacement` changes. (c) `doc/plans/profile-verification-stages.adoc` lists the hold's live measurement as owed if Deliverable 2 took its second branch. The statements are written with their code, not after it.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the analysis read `820d9a5c`; drop what a merge since then settled and name the commit).
- D1: (a) the note names every replaceable component; (b)(c) a fallback `work` linked to a directory with `.claude/settings.json` leaves that file in place, shown by a test that fails at the head with a failing run id, the link is removed as a link, and a real `work` is cleaned as before.
- D2: (a) the note says whether the ask cycle is observable here; (b)(c) a hold-only draft whose fresh run reads the canary is no longer credited `hold=true`, shown by a test that fails at the head with a failing run id; either the hold is credited only on an observed cycle with the waited window as its seconds, or it is unmeasured and the landing message says the live measurement is owed.
- D3: the watch statement, the developer guide and the `MANIFEST_NAME` Javadoc say what the code does; the package file lists what stays owed.
- **No claim that outruns the evidence:** a Done-when met by form (a scripted harness that cannot fail, a fixture the code cannot meet) and not by a failing run is reported as met by form; the live runs on a real harness stay owed on an operator host and are listed so.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **The operator's home is never left changed by a worker.** No delete of the stage cleanup enters a link at any component from the workspace root down.
- **A stage verdict credits what the runtime measured.** A model's output naming the canary is evidence of what the model read, never of a held or resumed generation.
- **The decoy manifest stays in `java.io.tmpdir`.** Moving it is the operator's deferral of 2026-12-10 ("Keep /tmp and record it as owed"); this plan does not touch it.
- **`pm-runtime` opens no connection outside the exemption map;** `OutboundCallsArchTest` stays green and no `java.net` import is added under `verify/`.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Residue Carried (not deliverables; the minors of the landing)

Fixed in the same pull request only where the file is already open for a deliverable and the change is one line with its test; otherwise left in the landing record `landings/PLAN-V2-287.md`.

- L3-5 (a worker-made entry in the decoy or canary directory makes `close()` throw and the run lose every stage result; `IsolationStage.java:291`), L3-7 (an untrusted session id aborts the run; the id is substituted unescaped into argv), L3-8 (the stale-session refusal measures an unknown id again), L3-9 (the `@Nullable` returns `ResumabilityStage.window` and `StageObservation.measuredNanos`).
- L1-6: the resume form inserts no delay, so `max_age_seconds` is the runner's latency (the row asks "after the chosen delays").
- The test weaknesses of the landing: the monotonic-clock branches untested, `PathsStageTest:131` asserts a name the test chose, `aLinkedCanaryEntryIsRemovedAsTheLink` asserts only the victim.

## Claim Labels

All points are the findings of the landing analysis of PLAN-V2-287; the outline re-reads each before it acts. The orchestrator re-read L3-1 and L3-2 at `820d9a5c` on 2026-12-10.

- OBSERVED: `removeStageFiles` and `deleteBelow` test only the components below the job root for a link (`IsolationStage.java:276-318`); the fallback job root is `job-isolation-N/work` (`ProbeWorkspace.java:176`) and the last fallback launch's instruction file is written to its parent (`IsolationStage.java:258-263`).
- OBSERVED: the hold is measured as `form(observations, 0, canary, window(observations, 0), MAX_HOLD_SECONDS)` (`ResumabilityStage.java:182-185`), and `form` credits a succeeded job whose output contains the canary (`:246-260`).
- OBSERVED: `doc/implementation-watch/harness-profiles.adoc:378` says the cleanup "follows no link at any component"; the `MANIFEST_NAME` Javadoc says recovery happens on "the next run of any stage" while only `IsolationStage` and `PathsStage` call `manifestFor`.
- HYPOTHESIS: a worker can replace its own working directory `work` with a link (the stage writes the launch's parent directory, so the worker has write access there); the outline confirms the directory permissions the confinement grants (verify-at-outline).
- HYPOTHESIS: nothing on the stage's one-shot job path in this repository answers an ask through the `ask` link (the `HOLD_TASK` asks for it, `ResumabilityStage.java:50`); if so, Deliverable 2 takes its second branch (verify-at-outline).
- Verify-first clause: the outline reads the cleanup, the job path and the specification row named above at the head of `main` before it chooses the anchoring of D1 and the branch of D2; a refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationStage.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ProbeWorkspace.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationStageTest.java`.
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/ResumabilityStage.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/verify/FaultsAndResumabilityStageTest.java`.
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/DecoyPlacement.java`, `doc/implementation-watch/harness-profiles.adoc`, `pm-runtime/doc/developer/runtime-worker.adoc`, `doc/plans/profile-verification-stages.adoc`.

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`, `pm-core/src/main/java/de/planmarshall/core/profile/` (the evaluations are right; the stage's measurement is not). No `pom.xml`, no shipped `.properties` or `.schema.json` change.

## Dependencies and Sequencing

- Depends on: PLAN-V2-287
- PLAN-V2-287 is shipped (#837, `820d9a5c`). The plan is independent of the other staged plans; the gate decides the overlap at emit.
- Not here: the decoy manifest's location (operator-deferred), the assembly wiring of `resume.argv` and the session id in `plan-marshall-mcp`, the live runs on a real harness (owed on an operator host).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-299-the-job-root-link-and-the-hollow-hold-of-287.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
