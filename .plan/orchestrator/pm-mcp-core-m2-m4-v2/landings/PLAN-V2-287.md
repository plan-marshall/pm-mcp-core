# Landing Analysis: PLAN-V2-287 — the faults and resumability stages measure, the decoy survives no crash, the cleanup follows no link

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #837 (merge `820d9a5c`, first parent `1bb25ff3`, runbook lane, harness opencode, model deepseek-v4.1-flash/high)

> Analyzed 2026-12-10 (forty-third pass) on the operator's word "yes" (to "analyze the PLAN-V2-287 landing now?"). The
> message `rb-v2-287-profile-verification-stage-measurements-and-home-safety-001.md` was checked against the PR (state
> `merged`, merge sha `820d9a5c` equal to the landing, an ancestor of `origin/main`), the merged diff (32 files, +1738
> -231, no pom) and the review numbers: `review-gate --pr-number 837` at 2026-12-10T17:37:28Z read 0 unresolved threads
> and 1 body finding (equal to the landing); `review_body_findings_handled` re-read from the progress file
> (`finding: coderabbit additional additional-1 — ed10e3f2`): 1, equal. The provider's `handled: 0` /
> `merge_allowed: false` is the provider-side reading the spec says it cannot reproduce, not a difference.
> `landing-check` read `complete: false` (`total_tokens`, `plugin_version` unknown: the standing recurrence of the
> runbook lane, epic.md Open Defects; no new line). Sonar: landing 0 open new issues, gate `ok`; not re-read here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the faults verdict is never the model's text alone | shipped-modified (D1(d) branch: not met, as the spec anticipates) | `FaultsStage.java:103-107` credits no measured fault (`measuredFaults = Set.of()`), `FaultsEvaluation.status()` is `NOT_RUN` unless every fault is measured (`:101-111`); `aModelDetectedLineIsNoMeasurement` fails at `820d9a5c^1` (verdict `PASSED` on the marker line). The runtime records the exit and the end of a trial job only; fence, acknowledgement and submit count are not on the stage's job path, so the matrix is `not_measured` and the live measurement stays owed |
| D2 the resumability stage resumes a session and measures the window | shipped-modified (resume form met; hold form not) | `resumeForm` (`ResumabilityStage.java:204-239`) requires the first job's session id to come back from the resumed job and measures the window on the runtime's monotonic clock; the **hold form** (`form`, `:246-260`, window = the hold job's own elapsed time, `:182-185`) still credits any succeeded job whose output names the workspace canary, so a hold-only draft passes on a fresh run (layer 2/3 major below). The lane's "only the wording of D2(b)" understates this |
| D3 a decoy of the real home is found and swept after a crash | shipped-modified (process death only) | `DecoyPlacement.manifestFor` derives the manifest from the home's real path (`:245-256`), both stages recover before placing (`IsolationStage.java:197-199`, `PathsStage.java:114-116`), through-the-stage kill tests exist; the manifest lives in `java.io.tmpdir`, so a host death or a temp cleaner defeats it (the operator's in-run deferral: "Keep /tmp and record it as owed"); the "284 manifest-survivor test" is not identifiable among the added tests |
| D4 the stage cleanup deletes nothing through a link | shipped-modified (below the job root only) | `deleteBelow` (`IsolationStage.java:302-318`) walks the components below the root with a link check; the job root itself (`…/job-isolation-N/work`, `ProbeWorkspace.java:176`) is never checked (layer 3 major below) |
| D5 the statements say what the stages measure | shipped-modified | documents written (`85c67c73`); the watch statement "follows no link at any component" overstates the code (layer 3 L3-1) |

## Three-Layer Analysis

Read on three layers by one read-only leaf (`execution-context-level-3`, by reading, no build, no test run, no write);
the orchestrator re-read the points marked "re-read" at `820d9a5c`.

- **Dispatch:** one read-only leaf per landing — reason: the merged diff is 32 files of stage, placement and cleanup code; R21 r6 (every analyze reading is a sub-agent).
- **Verdict:** layer 1 findings (2 minors, 4 infos); layer 2 findings (1 major, 5 minors, 1 point not shown by reading); layer 3 findings (**3 majors**, 6 minors). The layer-3 majors were reported to the operator in the turn they were recorded.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (info) | The lane's spec defect (i), D1(c)'s matched control cannot exist before an adapter lands, is true but not a defect: the spec's own D1(d) and its Done-when name that branch | checked | refutes (the lane's claim) | spec D1(d), Done-when D1 |
| L1-2 (minor) | The lane's spec defect (ii) holds: D2(b) "a profile that declares no resume form is `not_declared`" contradicts the hold-only rule (a hold alone is a declared form); the code reports `not_declared` only when neither form is declared | checked | confirms | `01-profile-schema.adoc:420`; ADR core-profile/018:113-115; `ResumabilityEvaluation.java:64-70` |
| L1-3 (info) | HYPOTHESIS idx 3 (the runtime reads exit, fence, ack): refuted for fence, ack and submit count; the exit is measured but is hollow without an injected fault | checked | refutes | `StageFacts.java:69-74`; `StageWorkerJobs.java:128`; `FaultsStage.java:83-89` |
| L1-4 (info) | HYPOTHESIS idx 4 (the profile carries `resume.argv` and a session-id path): confirmed | checked | confirms | `harness-profile-v1.schema.json:401-405`; `StageHarness.java:58-61` |
| L1-5 (info) | HYPOTHESIS idx 5 (a manifest path from the home alone, no race): confirmed fail-closed (the lock refuses a second live placement) | checked | confirms | `DecoyPlacement.java:245-256, 983-1006` |
| L1-6 (minor) | The spec's resume window "end of first job to start of resume job" is the runner's own latency: no delay is inserted though the row says "after the chosen delays", so `max_age_seconds` is ~1 s; D4(b) is scoped "below the job root", leaving the root and its parent unspecified | checked | refutes | `ResumabilityStage.java:220, 259`; `01-profile-schema.adoc:420`; spec D4(b) |

The spec is terminal (shipped); no corpus verdict is persisted.

**Layer 1 verdict:** findings — 2 minors, 4 infos

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `FaultsStage.java:103-107`; `FaultsEvaluation.java:101-111` | `aModelDetectedLineIsNoMeasurement` (fails at the parent) | none | checked |
| D2 | `ResumabilityStage.java:204-260` | the six cited tests exist and can fail; no test sets `startedNanos`/`endedNanos`, so the monotonic branches (`ResumabilityStage.java:220-227`, `StageObservation.java:68-92`) are untested; the "controlled clock" is not injectable (`System.nanoTime` in `StageRunner`) | **major**: the lane's "wording only" is unborne — the hold form still credits a fresh run (re-read `:182-185`, `:246-260`) | checked |
| D3 | `DecoyPlacement.java:245-256`; `IsolationStage.java:197-199`; `PathsStage.java:114-116` | through-the-stage kill tests for isolation and paths; the foreign-file assertion exists only for isolation | the "284 manifest-survivor test" is not identifiable | not_shown_by_reading |
| D4 | `IsolationStage.java:276-318` | `aLinkedSettingsDirectoryIsNotFollowed` fails at the head; `aLinkedCanaryEntryIsRemovedAsTheLink` asserts only that the victim survives; `PathsStageTest:131` asserts a name the test itself chose (tautology); no test replaces the fallback `work` directory | none | checked |
| D5 | the four documents | — (documents) | the watch statement overstates the code (L3-1) | checked (read in part) |

Further: the lane's undeclared-surface list omits `RoleValidationTableTest.java` (an indentation-only gate rewrite) and lists `StageWorkerJobs.java`, which the spec declared; the landing is silent on the carried residue (L3-7 `canaryFiles` untouched at `IsolationStage.java:471-484`, the `RuntimeException` catches at `StageRunner.java:256` and `IsolationStage.java:242` remain; only `StageJobGroup` `@Builder` and L2-1 were closed). The "one pull request each" deviation is confirmed and recorded by the lane.

**Layer 2 verdict:** findings — 1 major, 5 minors; 1 point not shown by reading

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 (re-read) | `IsolationStage.java:230, 276-318`; `ProbeWorkspace.java:176` | in the three-launch fallback the job root is `…/job-isolation-N/work`; a worker renames its cwd `work` and links `work` to `$HOME` | `removeStageFiles(jobRoot)` resolves `~/.claude/settings.json`; `deleteBelow` checks only the components below the root (`.claude`, `settings.json`, both real), so the operator's settings file is deleted; the D5 statement "follows no link at any component" is false for the root | major |
| L3-2 (re-read) | `ResumabilityStage.java:182-185, 246-260` | a hold-only draft (the specification's own shape) and a harness that answers a fresh headless run by reading the workspace canary | `hold=true` with `max_hold_seconds` equal to the job's run time reaches the profile record; no ask/answer cycle is measured | major |
| L3-3 (re-read) | `DecoyPlacement.java:254` (`java.io.tmpdir`), Javadoc `:83-86` | host death or reboot with a tmpfs `/tmp`, `PrivateTmp`, or an age cleaner between `place` and the next run | the manifest is gone, the decoy `~/.claude/skills/pm-probe-decoy-<canary>/SKILL.md` stays in the real home; recovery runs only when a later run selects isolation or paths, not "any stage" as the Javadoc says. **Deferred by the operator in the run** ("Keep /tmp and record it as owed") | major (operator-deferred) |
| L3-4 | `DecoyPlacement.java:898-900, 988` | another local user pre-creates the predictable manifest or an unwritable `.lock` | isolation/paths stay `not_run`, or the whole run aborts with `UncheckedIOException` (fail-closed, a denial of verification) | minor |
| L3-5 | `DecoyPlacement.java:707-715, 825-829`; `IsolationStage.java:291` | a worker adds a file to the decoy directory or a subdirectory inside the canary directory | `close()` throws, escapes `StageRunner.runStage` (`:151-163`), every stage result of the run is lost | minor |
| L3-6 | `DecoyPlacement.java:813-854` | a worker replaces the decoy directory with an in-home link to a real skill | `close()` deletes the real skill's `SKILL.md` (no name/content check; `sweep` does check, `:504`) | minor |
| L3-7 | `StageFacts.java:106-109`; `ResumabilityStage.java:171-172` | a blank or 129-character session id from the untrusted stream; an id starting with `-` | the run aborts (the Javadoc says invalid values are dropped); the id is substituted unescaped into argv | minor |
| L3-8 | `ResumabilityStage.java:84, 124` | a harness that resumes old sessions but refuses unknown ids | `staleSessionRefused` measures the unknown id again, not staleness; `resumeForm` does not require the first job to have succeeded | minor |
| L3-9 | `ResumabilityStage.java:267`; `StageObservation.java:68` | — | new `@Nullable` returns (CLAUDE.md: absence is `Optional`) | minor |

**Layer 3 not shown by reading:** the build counts, the coverage and the "same test count per class" need a run.

**Layer 3 verdict:** findings — 3 majors (one operator-deferred), 6 minors. The faults verdict is never `PASSED` on a model line, and the resume window comes from the runtime's monotonic clock (`StageRunner.java:233-234, 342-345`).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md | records of 4+ components carry `@Builder` | conforms | `StageJobGroup.java:51` now `@Builder` |
| CLAUDE.md | no generic `RuntimeException` catch without `@SuppressWarnings` with reason | deviates | `StageRunner.java:256, 436`, `IsolationStage.java:242` (pre-existing, files open, not fixed) |
| CLAUDE.md | absence is `Optional`, never a `@Nullable` return | deviates | `ResumabilityStage.window` `:267`, `StageObservation.measuredNanos` `:68` |
| CLAUDE.md | `@NullMarked` packages, public types documented | not_shown_by_reading | no `package-info.java` in the diff |
| CLAUDE.md | EasyMock only, no new hand-written double | conforms | `FaultsAndResumabilityStageTest` |
| CLAUDE.md | assertion messages 20-60 characters | conforms | the added tests read |
| CLAUDE.md | generator test data, no `Random`/`UUID` | conforms | `words()`; literals labelled as fixtures |
| CLAUDE.md | no dependency, plugin or pom edit; no `java.net` under `verify/` | conforms | no pom in the 32 files |
| java-security | untrusted input bounded at the boundary; deletes follow no link | deviates | L3-1, L3-3, L3-7 |
| CLAUDE.md | quality gate, coverage, full verify | not_shown_by_reading | needs a run |

## Minors kept here (no deliverable)

L1-2, L1-6; the layer-2 minors (untested monotonic branches, the foreign-file assertion only for isolation, the
tautological `PathsStageTest:131`, the weak link-entry assertion, the incomplete undeclared-surface list, the silent
residue of the 276 landing: L3-5 to L3-11 of `landings/PLAN-V2-276.md` except L2-1, and the rule deviations); L3-4 to
L3-9 above. R22: they stay here.

## Metrics and Anomalies

- Tokens: `unknown`. Plugin version: `unknown`. Executor 0.1.2266 (lane 0.1.2266, `executor-skew: match`).
- Build server `down` (`unreachable`); about twenty builds ran `in_process_fallback`. Sourcery refused (quota, resumes
  2026-12-21). Guard: none on this harness (unenforced; the lane self-reports two `ls` and several `grep` reads).
- The run first created its worktree on a `docs/` branch prefix outside the closed set and corrected it before any edit.
- The lane fast-forwarded the operator's main checkout to the merge commit.

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `844955e3`, three rounds, 24 threads, all resolved; one body finding disposed with `ed10e3f2`. Sourcery refused (optional).
- CI/merge: merged through the queue as `820d9a5c` (merge-group run 48602058544); PR state `merged`.
- Operator question in the run: the decoy manifest's `/tmp` location — answered "Keep /tmp and record it as owed".
- Sonar: landing 0 open new issues, gate `ok`; not re-read at the merge head by this analysis.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` 837, `landing`, `plan_marshall_plan_id` `v2-287-profile-verification-stage-measurements-and-home-safety` stamped (from the sender)
- [x] epic.md: Decisions entry; the PLAN-V2-276 Open Defect closed into this landing; a new Open Defect for the layer-3 majors L3-1 and L3-2 and the layer-2 major (awaiting the operator's word); L3-3 recorded as the operator-deferred owed item
- [x] message archived, pair archived, view regenerated

## Follow-Ups

- **Awaiting the operator's word:** one fix plan for L3-1 (the cleanup checks the job root and the fallback `work` directory, and the D5 statement is corrected) and L3-2 (the hold form measures an ask/answer and credits no fresh run; D2(b)'s wording corrected).
- **Owed, operator-deferred:** the decoy manifest out of `java.io.tmpdir` (a state-directory seam) and recovery by any stage (L3-3).
- **Owed outside:** the assembly `plan-marshall-mcp` reads `headless.resumability.resume.argv` into `StageHarness.resumeArguments`, fills `StageFacts.sessionId`, constructs `ResumabilityStage.Setup(holdDeclared, resumeDeclared)`; the fault matrix's live measurement on an operator host (PM-WATCH-CLIENT-22).
