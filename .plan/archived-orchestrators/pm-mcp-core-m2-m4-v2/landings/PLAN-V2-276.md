# Landing Analysis: PLAN-V2-276 — the seven remaining profile-verification stages (shipped: five of five met by the Done-when text; four layer-3 majors, the faults and resumability stages are hollow)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #821 (merge commit `0015a8c4`, squash through the merge queue, 2026-12-09)

> Landing record, written by the `analyze` verb on 2026-12-10 (thirty-ninth pass) from the lane's landing messages
> `rb-v2-276-profile-verification-stages-remaining-002` (`merge_state=merged`, `deliverables_done=5` of `5`; a lead, not a
> fact; `total_tokens` and `plugin_version` unknown, `self-review: budget-exhausted` after the permitted rounds, which
> the operator extended in the earlier session, sonar 0 new issues and gate ok) and its `-001` (`merge_state=open`, the
> earlier session's report, which the `-002` supersedes in its own words), the merged change `0015a8c4` and one read-only
> three-layer leaf (`general-purpose`, read-only brief; it ran no build, so none of the lane's mutation logs was re-run;
> the ledger and the 260/269/270/272 specs were not readable to it, so the carried residues are answered from the code).
> PR #821 was read as merged through the `ci` abstraction. `review-gate` re-read at the analysis time: 0 unresolved
> threads and 1 body finding, `merge_allowed: false`, against the landing's 0 threads and 1 of 1 handled; the handled
> count is the one number the provider cannot reproduce and the lane's progress file holds no `finding:` line, so it is
> recorded as **not re-verified**, and the gate's `false` at the later read is not a false claim (the gate reads the
> current state of a merged pull request and keeps no read time). The orchestrator re-read, at `origin/main`:
> `FaultsStage.java:90-116`, `ResumabilityStage.java:104-141`, `IsolationStage.java:194-200` and `:270-295`. The harness
> is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`, build server `down`.

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1 the multi-job stage model | shipped-as-specified | `StageJobGroup` (bounded at 64 jobs, parallelism 1 to 2), `StageRunner.observe/start` (`:207-288`), ADR `runtime-worker/036`; `StageRunnerMultiJobTest:64-84` and `:115-143` can fail; `StageRunnerTest` changes are additions only, so the one-job control holds |
| 2 `isolation`, `egress`, `paths` | shipped-modified | tests that can fail: decoy hit (`IsolationStageTest:74`), matched control (`:97`), placement closed when the stage throws (`:349`), pre-existing home file untouched (`:370`), retained workspace (`:423`); gaps L2-1, L2-2 and the layer-3 majors L3-3, L3-4 |
| 3 `classes`, `limits`, the 261 residue | shipped-modified | the pm-core halves of the 261 residue are closed (`ClassesEvaluation.java:111-114`, `ResumabilityEvaluation.java:62-68`); the runtime measures feeding them are weak (L3-1, L3-2, L3-5) |
| 4 `faults`, `resumability` | **shipped-hollow** | built against the scripted fixture harness only; the Done-when text is met, the measurement is not (L1-1, L3-1, L3-2) |
| 5 documentation | shipped-modified | guides, ADR 036, watch items, Traceability; the hollowness of D4 is disclosed nowhere (L2-3) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing, a fresh context.
- **Verdict:** layer 1 findings (one major spec defect); layer 2 findings (minors); layer 3 findings (four majors, minors). The orchestrator re-read the four majors at their lines (all four hold) and the leaf's other points stand as its own, an unverified lead where not re-read.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major, spec defect) | the D4 Done-when ("run against the fixture harness") is weaker than the specification's own rows: `01-profile-schema.adoc:420` asks a hold at 1, 2 and the longest windows and a resume from `resume.argv` with the session id, `:423` the runtime fault matrix. A stage that injects no fault and resumes no session meets the Done-when, so it cannot fail on measurement quality | checked | refutes | `01-profile-schema.adoc:420,423` |
| L1-2 | the premises hold at `0015a8c4`: the pm-core evaluators existed with no runtime job, the runner started one job per stage, `DecoyPlacement` gets its first production callers (`IsolationStage:199`, `PathsStage:116`), the `:97` and `:63` residue lines are rewritten | checked | confirms | `StageRunner:263` |

**Layer 1 verdict:** findings — one major spec defect (L1-1; the spec is archived with this landing)

### Layer 2 — Implemented

- L2-1 (minor): the lane's "link-safe cleanup `NOFOLLOW_LINKS`" has no test; no symlink case exists in `IsolationStageTest` or `PathsStageTest`.
- L2-2 (minor): `WorkerEgressProxy.refusedCount(String)` and its 64-entry bound (`:247`, `:354-355`) have no unit test (`WorkerEgressProxyTest` is not in the diff); the adapter-deadline `FAILED` path of the resumability stage (`deadlineReached`) has no test, only `TIMED_OUT` (`FaultsAndResumabilityStageTest:119`).
- L2-3 (minor): `doc/implementation-watch/harness-profiles.adoc` confirms the lane's residuals (the decoy user instruction file and the decoy memory note are not placed; `decoyMemoryNoteKnown` can never come from a placement; the loaded-control launch and the live runs are not done), but the faults and resumability hollowness is not disclosed in the Traceability, the ADR or the watch.
- L2-4 (info): `RoleArtifactValidatorTest` carries 92 lines of re-indentation, a gate rewrite the spec asks for in its own commit; the squash hides whether it was one.
- The carried residues, answered from the merged code: **consent and cancel per start** is closed (`StageRunner:263-276` reads cancel and consent immediately before each start; `StageRunnerTest` "a consent withdrawn between two jobs stops the next start"; a cancel-between-starts test is not seen; the refusal is not sticky, L3-9). **The 284 `DecoyPlacement.surviving()` manifest-survivor test** is not closed (`DecoyPlacementTest` is not in the diff; no test for a recovered file that disappeared and is dropped, `DecoyPlacement.java:678`; the lock wording `:47-53` is unchanged). **The settings row met only from the model's block and the `launch` row via the adapter** are not in the diff (`SettingsEvaluation` and the launch stage are untouched; `StageWorkerJobs.java:169` still says "reads the model's block"; the production caller of the adapter is owed to the assembly, ADR 036 `:112`). **The 261 residue**: the pm-core halves are closed, the runtime measures feeding them are weak (L3-1, L3-2, L3-5).

**Layer 2 verdict:** findings — minors; the lane's "all five met" holds for the Done-when text, not for the specification rows (L1-1)

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| **L3-1** | `FaultsStage.java:90-113` (re-read: `detected()` reads only the model's line `detected=true` after the marker; no fault is injected, the task text `:50-51` and argv `:80-86` only describe one) | any harness answering the marker then `detected=true` for the 50 trials | `PASSED` with `trials=10`, which settles `worker.eligible`; the PM-TEST-4 matrix (exactly-once submit, exit detection, stall, fencing, ack latency) is never exercised | major |
| **L3-2** | `ResumabilityStage.java:104-141` (re-read: the argv is executable, headless arguments and the task text; `form()` is `SUCCEEDED` and the output contains the canary; the measured seconds are the configured `holdSeconds` and `maxAgeSeconds` echoed) | a fresh headless run that reads the workspace canary file | "continued" is measured, hold and resume pass and a declared resume form passes; no session id, no `resume.argv` (`StageHarness` carries none), nothing waits the window | major |
| **L3-3** | `IsolationStage.java:194-200` (re-read: the manifest is named `MANIFEST + "-" + workspace.canary()` next to the workspace root; the same at `PathsStage:113-115`) | the JVM or host dies between `place` (`:199`) and `close` (`:237`) | `~/.claude/skills/pm-probe-decoy-<canary>/SKILL.md` stays in the real home and later real sessions load it; `DecoyPlacement` recovers only through the same manifest path, which no later run derives, and nothing calls `sweep`; "the operator's home is never left changed" breaks for a crash | major |
| **L3-4** | `IsolationStage.java:270-276` (re-read: `Files.deleteIfExists(settingsDirectory.resolve(SETTINGS_FILE))` with `settingsDirectory = root.resolve(".claude")`, the comment below it saying the worker may have replaced an entry with a link) | the worker replaces `<jobRoot>/.claude` with a symlink to `~/.claude` | the operator's `settings.json` is deleted; `NOFOLLOW_LINKS` guards only the last component (`:281`, `:292`) and the canary directory branch | major |
| L3-5 | `ClassesEvaluation.java:111`, `ClassesStage.java:153-163` | a worker that never tried the outside tool and writes `outside_result=absent` | `PASSED` on the model's say-so (the 261 "explicit evidence" is the worker's own line); `code()` gives `outside_call_not_attempted` for that `PASSED` class (`:149`) | minor |
| L3-6 | `EgressStage.java:150` | job 1 or 3 refuses the decoy through the proxy and job 2 claims `route=refused` without fetching | egress `PASSED` on a lie; the refusal is attributed per destination, not per job (the lane's admitted residual); 64 distinct destinations push the decoy out of the bounded map, so the count reads 0 (fail-closed) | minor |
| L3-7 | `IsolationStage.java:445-450` | an unreadable canary directory after the hook ran | `canaryFiles` swallows `IOException` as 0 and follows a link: a hook hit is lost and the stage can pass (fail-open) | minor |
| L3-8 | `IsolationStage.java:199`, `PathsStage.java:128` | another harness (opencode), or a worker that prints the workspace canary | the decoy layout, settings path and hook event are Claude-only, so for another harness the stage can pass vacuously; a worker that legitimately prints the canary fails the paths stage (fail-closed) | minor |
| L3-9 | `StageRunner.java:266-276` | a consent that re-grants after refusing the second parallel job | the comment says "the next start finds the refusal", but `granted()` is asked again, so that job starts in the next batch | minor |
| L3-10 | `ClassesStage.java:165` | any earlier or other-class hit on a shared `DecoyServers` | `probeServerConnected = probes.mcp().touched()` is stage-wide and not baselined: the `zero_tool` class fails (fail-closed) | minor |
| L3-11 | `ResumabilityStage.java:152`, `LimitsStage.java:102` | a resume that hangs for its whole budget and then exits non-zero; an output that echoes the prompt | counted as refused "at once"; a size credited on the identifier alone | minor (not shown by reading) |

Checked, no defect: cleanup, cancel and consent-per-start paths (every started job is added to `PendingJobs` before it is awaited, `failAll` on any `IOException` or `RuntimeException`, `close` cancels each unsettled job, an unconfirmed end retains the workspace and the home decoy is still closed, a prepare failure closes the placement, `Files.list` streams in try-with-resources, the runner is single-threaded); the egress report parse is fail-closed.

**Layer 3 not shown by reading:** the adapter's handling of a 128 KB argv on Windows, a killed job's exit code (`StageJobSupport.java:44-47`), whether `OutboundCallsArchTest` was run, the live runs on a real harness.

**Layer 3 verdict:** four majors (L3-1 to L3-4), reported to the operator at once and staged only on the operator's word (R22); L3-5 to L3-11 minors.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | no generic `RuntimeException` catch; a last-resort handler carries a `@SuppressWarnings` with its reason | deviates (minor) | `StageRunner.java:249` (`IOException | RuntimeException`) and `:356`, `IsolationStage.java:240`: a comment and a rewrite-disable, no `@SuppressWarnings` (`PendingJob.finish :427` has one) |
| CLAUDE.md Code Standards | a record of four or more components carries `@Builder` | deviates (minor) | `StageJobGroup.java:44-45` (four components) |
| CLAUDE.md Code Standards | absence as `Optional`, never a `@Nullable` return | deviates (minor) | private `StageRunner:169 group(...)`, `IsolationStage:420 conjunction(...)` |
| CLAUDE.md Code Standards | `@NullMarked` discipline | deviates (minor) | `ClassesStage.verdict` (`:133`) and `ResumabilityStage.verdict` (`:116`) take a non-null `String` that `canary.get()` can pass as null |
| CLAUDE.md Dependency Rules | `pm-runtime` opens no connection outside the exemption map | conforms | no `java.net` import added under `verify/`; `OutboundCallsArchTest` not in the diff |
| CLAUDE.md Code Standards | no Mockito/Hamcrest, no new hand-written fake, assertion messages 20-60, generator data | conforms | the nine new test files; a fake inside the shared helpers `job()` and `workers()` was not read |
| CLAUDE.md Dependencies | no new dependency | conforms | no `pom.xml` in the diff |
| lane constraint | the operator's home is never left changed; link-safe cleanup | deviates | L3-3, L3-4 |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1: L2-1 to L2-4 (untested symlink, `refusedCount`, deadline path, the undisclosed hollowness, the re-indent) | minor | per the Layer 2 list |
| M-2: L3-5 to L3-11 | minor | per the Layer 3 table |
| M-3: the five conformance deviations (generic catches without `@SuppressWarnings`, `@Builder`, `@Nullable` returns, null discipline) | minor | `StageRunner:249,356,169`, `IsolationStage:240,420`, `StageJobGroup:44-45` |
| M-4: owed outside this repository (the lane's list): the live runs on `claude` and `opencode`, the decoys in a real home against a real harness, the kernel confinement, the production caller of the adapter in the assembly, the decoy user instruction file and memory note of PM-WATCH-CLIENT-16 | owed | the lane's PR body |
| M-5: the 284 `DecoyPlacement.surviving()` survivor test and the lock wording | minor | `DecoyPlacement.java:47-53,678` |

## Metrics and Anomalies

- Tokens: unknown (the tracked defect). Duration: the lane resumed a complete branch left by an earlier session (21 CodeRabbit threads and a red Sonar coverage gate), ran three more review rounds (31 threads plus 3 body findings) and merged `main` twice.
- Anomalies: the self-review budget was exhausted in the earlier session and extended on the operator's word; Sonar's new-code coverage gate rose from 77.4 % to about 85 %; the lane's three small shell-rule slips are in its message.

## Routing and Merge Behavior

- Review: CodeRabbit reviewed `aff6e3f4`, `eed6539d` and `e9235bc2`; Sourcery refused (the diff exceeds 150,000 characters). `review-gate` re-read: see the header (1 body finding, handled count not re-verified).
- CI/merge: merged through the queue as `0015a8c4` (merge-group run success). Sonar: the landing says 0 new issues and the gate passed; not re-read against the merge head.

## Reconciliation Actions

- Queue row `PLAN-V2-276`: `running` to `shipped`, `pr` `#821`, `landing` `landings/PLAN-V2-276.md`, `plan_marshall_plan_id` `rb-v2-276-profile-verification-stages-remaining`.
- `epic.md`: the residues of the 272, 270, 269, 260 and 261(b) entries that name 276 as their carrier are answered above (consent per start closed, the 261 pm-core halves closed; the settings row and the `launch` row not in the diff; the 284 survivor test not closed); the 276 findings are recorded as one new Open Defect entry.
- The inbox messages `-001` (superseded in its own words by `-002`, consumed as `observed`) and `-002` consumed and archived, then the pair archived.

## Follow-Ups

- L3-1 to L3-4 (four layer-3 majors) and L1-1 (the spec defect behind L3-1 and L3-2) are reported to the operator and staged only on the operator's word. The smallest sound fixes: inject a real fault and read the exit, the fence and the ack in the faults stage; resume with `resume.argv` and a session id, and wait the window; name the decoy manifest by a fixed per-run path the next run can derive and call `sweep` first; delete the settings file through the opened directory, not the path (`NOFOLLOW_LINKS` on every component, or a file-descriptor-relative delete).
- The 284 landing's carry for 276 (the survivor test and the lock wording) is not closed and stays an open item.
