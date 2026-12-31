# WS-11: Worker and Job Runtime

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-11-worker-and-job-runtime.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream closes what the worker and the job runtime of `pm-runtime` still owe at `820d9a5c`: the verification of a harness profile that follows no link out of its job root and credits a hold only when measured, the calculator of the host-resident surface, the resume of a task after a question and the inline settings of the launch, the build jobs' egress and read set with the worker's egress proxy in production, and the speech role `transcribe`. It closes when each of the five plans has landed and the packages `profile-verification-stages`, `client-profile-rendering`, `question-continuation`, `client-profile-measured-values`, `job-confinement-and-environment` and `transcribe` carry what is built and what stays owed to other repositories, by name.

## Scope

- In scope: the verification stages and the isolation of the job root (`pm-runtime` `verify/`), the profile calculators and validator (`pm-core` `profile/`), the worker supervisor, the resume gate and the launch (`pm-runtime` `worker/` and `launch/`), the build and worker egress and the build read set (`pm-runtime` `job/`, the enrolment and job record of `pm-core`), the speech role (machine value, consents, job kind `speech`, local and provider transcription).
- Out of scope: the enforcement of confinement and the launch report (`pm-exec` in `pm-mcp-clients`), the measured values of the shipped profiles and the shipped profile documents (`pm-api`), the routes, the `.pmwf` unit text and the onboarding unit (`plan-marshall-mcp`), the microphone and the browser's recognition (`pm-mcp-clients`), the harness-names rename (PLAN-CL-02), the `catch` sweep of `job/` and `verify/` (PLAN-CL-04), and the chat (WS-12).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-70-profile-verification-job-root-and-hold | staged | The isolation cleanup follows no link at or above the job root; the hold credited only on a measured cycle; the resume-form residue; no dependency. |
| PLAN-CL-71-host-resident-surface-inventory | staged | The calculator of the host-resident surface, derived bounds with their derivation, named runtimes and models, the `tools.idioms` span form (G14, new D4); closes `client-profile-rendering` (PLAN-V2-52 landed #851); PM-WATCH-CLIENT-1/-2 stay standing watches, measured by plan-marshall-mcp; no dependency. |
| PLAN-CL-72-question-continuation-resume-gate-and-inline-settings | staged | The resume gate with its six unproduced fallback reasons, the losses of a continuing worker and the restart sweep, the scenario matrix, and `headless.inline_settings` validated and merged; no dependency (nothing uses PLAN-CL-82). |
| PLAN-CL-73-build-egress-and-read-set | staged | Enrolment members, the build job's egress proxy, the build read set and the job record's egress, the worker proxy's production caller, and the package's statements; the operator's acceptance of unenforced egress is recorded as blocked outside. |
| PLAN-CL-74-transcribe | staged | The role's machine value and three consent kinds, the job kind `speech`, local transcription, and the provider's call on the closed outbound list. |
| PLAN-CL-102-transcribe-real-program-and-withheld-files | shipped | The local speech program with its model file, language and a check on recorded speech, silence as an empty answer, and the ignored secret files listed for the launcher at every worker start; no dependency. |
| PLAN-CL-120-a-new-tree-a-short-disk-and-a-process-that-stays | shipped (#1351, #1359, #1365) | Added 2026-12-29 (package `worktree-build-and-wait-gaps`): the kill settle bound, the short disk, `prepare`, `tree_setup`, the planning tree; no dependency |
| PLAN-CL-121-waits-that-know-their-limit | staged | Added 2026-12-29 (the same package): the CI start window, the rate limit by text, the usage-limit hold, the report marked unread, what the reviews of December say about waits; after PLAN-CL-120 and PLAN-SE-02 |
| PLAN-CL-127-what-earlier-landings-left | staged | Added 2026-12-30 (cut from PLAN-CL-121 and PLAN-CL-124; at most six deliverables): the planning tree, a tree its script sets up, `npm ci` in the operator's checkout, a waiting state and the diagrams, an epic behind its tombstone; the ONE leftover plan; after PLAN-CL-122 (`EpicCancel`); not beside PLAN-SE-03 or PLAN-SE-06 |
| PLAN-CL-122-the-code-follows-the-reviews-of-december | staged | Added 2026-12-29 (the document reviews #1305 to #1339 and documentation #292 to #305): the end of an epic, `expected_overrides`, `judge_no_verdict`, three closed lists, the reasons of a disabled act, one form for a provider; after PLAN-CL-120 |
| PLAN-CL-123-no-worker-can-replace-a-program | staged | Added 2026-12-30 (#1356): the programs a harness keeps, the refusal of a write set that holds one, the stages `paths` and `isolation`, two checks of the self-check; after PLAN-CL-120 |
| PLAN-CL-125-a-code-analysis-that-runs-before-the-push | staged | Added 2026-12-30 (#1356): the SARIF reader, the local provider record, the package pin, the job and the step `default:local-analysis`, and the setting for the tracker of a released lesson (D6); after PLAN-CL-120 and PLAN-KIT-20 |
| PLAN-CL-126-what-the-clients-wait-for-and-a-text-that-grows | staged | Added 2026-12-30 (#1366 and the messages beside it): the redactor of a growing text, several activities per line, the body of an answer, the list of a drain, the register for documentation #314; after PLAN-CL-120 |

## Sequencing and Surface Notes

- No plan of this workstream depends on another plan of the epic; the five can be emitted in any order from the point of view of dependencies. PLAN-CL-73 waits outside on `pm-mcp-clients` `exec-hardening` only for an `enforced` claim, not for its code. The overlaps below decide the order of a parallel launch.
- PLAN-CL-71 (deliverable 4, `HarnessProfileRenderer`) and PLAN-CL-72 (deliverable 4, `ProfileValidator`) both edit `pm-core` `core.profile`, which PLAN-V2-52 of the old epic touched and which has landed (#851); each re-reads it at the head of `main`. They touch different classes of the package and can run in parallel with each other. PLAN-CL-02 deliverable 4 (WS-01) edits the renderer's tests, `core-profile.adoc` and `02-placeholders.adoc`, which PLAN-CL-71 also edits: the later plan merges the base branch first.
- PLAN-CL-70 (`runtime.verify`, `ProbeWorkspace`), PLAN-CL-72 (`runtime.worker`, `runtime.launch`) and PLAN-CL-73 (`runtime.job`, `runtime.worker.WorkerSupervisor`) touch different classes of `pm-runtime`; PLAN-CL-72 and PLAN-CL-73 both edit `WorkerSupervisor` (a resume session and the `egressProxy(null)` start request): run them one after the other, or merge the base branch before the merge gate.
- PLAN-CL-73 and PLAN-CL-74 both change `JobRecord`, `JobRecordCodec` and `job-record.schema.json` (egress members, the kind `speech`): run CL-73 first, or merge the base branch.
- PLAN-CL-02 (the harness-names rename), PLAN-CL-04 (the `catch (RuntimeException ...)` sweep and the `JobConfinementComposer` link entry) and PLAN-CL-70, 72, 73 overlap in `runtime.worker`, `runtime.verify` and `runtime.job`: the orchestrator runs CL-02 first or last, and CL-04 before PLAN-CL-73.
- Both PLAN-CL-71 and PLAN-CL-70 flip or close a package row in `doc/plans/README.adoc` (appended only); the registers of the packages `profile-verification-stages` (CL-70) and `client-profile-rendering` (CL-71; PLAN-V2-52 has landed) are flipped by those plans, not by PLAN-CL-01.
- The measured values of the profiles (package `client-profile-measured-values` T1, T3 to T5) are blocked outside; PLAN-CL-01 records them and PLAN-CL-72 builds only the member `inline_settings`.
