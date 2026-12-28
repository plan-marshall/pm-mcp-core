# PLAN-KIT-14: Upstream pool: owner-end hooks, confinement, proxy control

epic: pm-mcp-core-kit
workstream: WS-07

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

The upstream pool's owners never end it: nothing outside `runtime.upstream` calls `workerEnded` or `worktreeRemoved`, a launched server reads more than a job's listed set, and the egress proxy is advisory. This plan adds the hooks the assembly needs in `runtime.worker` and `runtime.workspace`, fixes or records the confinement, and states and pins the proxy's advisory nature.

## Deliverables

1. Worker-end observer: `WorkerEnding` gets an optional end listener (a new constructor overload, the existing one unchanged) called once after `exited` has settled the terminal state, idempotent under a retry of the end, and a listener fault is logged and never escapes the end path. The id passed is the generation id (the worker's generation, equal to its job id), documented (OPERATOR DECISION 2026-12-21: the generation id, not the stable worker name; a restarted worker is a new owner). It fits as an effect of the end that runs before the successor starts; `completed(generationId)` (`WorkerEnding.java:260`) removes the request, so "once" holds until then, and the guide says so. ADR `runtime-upstream/001:57-62` rejected exactly this change ("Change `WorkerEnding` and add a worktree removal event"), so the new ADR supersedes that part, and the sentences of `runtime.upstream`'s `package-info` and guide that no such event exists are corrected.
   - Done when: failing at `2e4b02acc`: a `per_worker` instance of a fixture template ends when its generation exits; a second `exited` call notifies once; a throwing listener leaves the end complete; a restarted worker's previous-generation instance ends and the new generation starts fresh.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. Worktree-removal observer: a removal seam in `runtime.workspace` that the runtime's own removal sites call (verify-first: enumerate every removal the runtime performs, `ItemWorktrees.release` and the recovery step of scratch worktrees among them, and the port `PlanWorktrees.removeDetached` of #1223 (`pm-core/src/main/java/de/planmarshall/core/spi/PlanWorktrees.java:86`, called by `LocaliseSweep.java:322` of `pm-workflow`, adapter in the assembly), and record that removal of a plan worktree is the assembly's call to the same seam). Read 2026-12-27: the only removal inside `pm-runtime` is `WorkerGradingHarness.release`; the others lie in modules that cannot see `pm-runtime` (`BaselineWorktrees`, `PlanWorktrees.removeDetached`, `JGitOperations.worktreeRemove`, `ShortLandingGitPrimitive`, `EpicWorktree`), so the assembly calls the seam for them, in the owed row. ADR 035 cites `WorkerGradingHarness.java:299` and `:378`: add code below them or re-derive the rows.
   - Done when: failing at `2e4b02acc`: a `shared` instance ends when a removal is observed; an unrelated worktree leaves it alive.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. Late ownership: an owner that ended before a start began is remembered, so a late `per_worker` start does not run unowned. Only `worker` owners are remembered: a generation id is never used again, a worktree path is (`ItemWorktrees` Javadoc), and remembering it would refuse a legitimate later start. State how the memory stays bounded.
   - Done when: failing at `2e4b02acc`: a start after the end is refused or ended at once; a start for a live owner is unchanged; a worktree removed and created again at the same path starts its server.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. Confinement (security). The specification is not silent: `job-runtime/02-confinement-and-environment.adoc:17,61` gives every kind but a worker, a `build` and a `project_script` job the enumerated read set, and `01-pipeline-and-subprocesses.adoc:198` says "the confinement of a job of its project". Correct both places in this deliverable and make `forUpstreamServer` give a listed read set without the enrolment's `build_credential_files` and home credential locations (OPERATOR DECISION 2026-12-21: a listed read set). A listed set must grant the template's program and the owner's worktree, which `forUpstreamServer(ProjectEnrolment)` does not know, so its signature and the call in `UpstreamServerLauncher.java:213-218` change. An enrolment `write_paths` entry that holds a credential location (such as `~/.m2`) must leave the write set too; `readPathsFor` refuses it for reading only. `launchPassesArgvEnvironmentConfinementAndOwnGroup` of `UpstreamServerLauncherTest` asserts equality with `forJob(CI)` and changes with it. Decide and record whether the ignored secret files a worker is refused since #1229 (`JobConfinement.withheldPaths`, `JobConfinement.java:56-64`) are withheld from an upstream server too: a listed read set with the project root still holds them.
   - Done when: failing at `2e4b02acc`: a test with an enrolment that names `~/.m2/settings.xml` shows the server's read set cannot reach it nor `~/.ssh`; the project root stays readable (matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert
5. Proxy is advisory: the guide and an ADR state that `HTTPS_PROXY` in the template's `env` allowlist is the only route to the egress proxy and that enforcement is `pm-exec`'s (owed); a matched control fails when a template with `egress_hosts` has no proxy variable in its allowlist (refused or logged, decided before the test is written, recorded in the landing). The guide says most of this already; what is left is the ADR and the control. A refusal needs a new `UpstreamRefusal.Reason` or a rule of `ServerTemplateCatalogue`, a log a WARN record.
   - Done when: failing at `2e4b02acc`: that control exists for both outcomes, a template with and one without the proxy variable in its allowlist.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`runtime-upstream`, `runtime-worker` guides and one ADR per decision; next free ADR number on `origin/main`); R12 (records in `RuntimeLogMessages`, `doc/LogMessages.adoc`); no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: registering the hooks to `workerEnded`/`worktreeRemoved`, the `DrainParticipant` registration and the relay offer (`plan-marshall-mcp`); real `pm-exec` enforcement of confinement and `egress_hosts` (`pm-mcp-clients`). Update the existing owed-outside row.

## Claim Labels

- OBSERVED: `workerEnded` and `worktreeRemoved` have no caller in `pm-runtime` main — `UpstreamServerRegistry.java:183-197`; the package says so — `runtime/upstream/package-info.java:19-20`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: UpstreamServerRegistry.java:182,193; package-info.java:19-22
- OBSERVED: the supervision pass completes an end with `ending.exited(generation)` — `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisionPass.java:368`; `WorkerEnding.exited` — `WorkerEnding.java:197`; constructor — `:80`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: SupervisionPass.java:368; WorkerEnding.java:197, :80
- OBSERVED (re-grounded 2026-12-24 at `6cb93821a`): `runtime.workspace` holds `WorkspaceConfinement` and `AccessGrantCheck` (added by PLAN-CL-69, #1208, `300bc92df`); the removal seam is a third class beside them. The first wording ("holds only `WorkspaceConfinement`") held at `2e4b02acc` only.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: runtime.workspace: AccessGrantCheck, WorkspaceConfinement
- OBSERVED: `forUpstreamServer` builds `new JobConfinement(write, List.of(), List.of(), denied(enrolment))` from the enumerated read set — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java:217-246`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: JobConfinementComposer.java:227-247
- OBSERVED: the proxy variables enter the child only through the record's `env` allowlist — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java:170-199`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: JobEnvironmentComposer.java:170-199
- OBSERVED: a generation id equals its job id — `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerGeneration.java:35`; the owner's id is "the worker id" — `UpstreamServerOwner.java:23-25`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: WorkerGeneration.java:35; UpstreamServerOwner.java:23
- OBSERVED (by reading, 2026-12-27; the failing test is still owed): an end before `beginStart` is forgotten — `UpstreamServerRegistry.java`: `beginStart` (`:120-125`) creates the tracking, `ownerEnded` counts an end only if the tracking exists, `endStart` (`:132-142`) drops it.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: as reworded: UpstreamServerRegistry.java:120-160 re-read
- OBSERVED (by reading, 2026-12-27): the listed read set for a build job is composed by `buildReadPaths` (`JobConfinementComposer.java:319`, defined at `:374`); the credential files are a step of their own (`addCredentialReads`, `:426-436`), so it can be reused without them. It takes a `JobId` for its log lines, which an upstream server does not have.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: as reworded: JobConfinementComposer.java:319,374,426-436
- Verify-first clause: deliverable 2 begins with the reading named in it.
  - verdict: unverifiable | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: an instruction
- OBSERVED (re-grounded 2026-12-24, by reading): `pm-runtime` main has no removal of scratch worktrees of its own — `RecoveryStep.java:61` names `BASELINE_WORKTREE_SWEEP` without an implementation, and the removal is the port `pm-core/src/main/java/de/planmarshall/core/build/BaselineWorktrees`; `ItemWorktrees.release` is called from `WorkerGradingHarness.java:179,263,292-297,382`. Deliverable 2's enumeration starts from these. Deliverable 4 conflicts with `doc/specification/job-runtime/02` (lines 17 and 61) and carries the correction of that specification.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: RecoveryStep.java:61; BaselineWorktrees.java:43; WorkerGradingHarness.java:179,263,292-297,382

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerEnding.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java` (guide only if unchanged)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerRegistry.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerLauncher.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/workspace/` (new removal seam), `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ItemWorktrees.java` and the recovery step
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/upstream/`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/`, `pm-runtime/src/test/java/de/planmarshall/runtime/worker/`
- OBSERVED: `pm-runtime/doc/developer/runtime-upstream.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerGradingHarness.java` (the caller of `ItemWorktrees.release`)
- HYPOTHESIS: `pm-runtime/doc/developer/runtime-worker.adoc` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc`, `pm-runtime/doc/developer/runtime-workspace.adoc` [append]
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-workspace/`, `pm-runtime/doc/adr/runtime-job/`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/package-info.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamRefusal.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/workspace/`
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-upstream/`, `pm-runtime/doc/adr/runtime-worker/` (deliverable 5 and R11)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`, `doc/LogMessages.adoc`, `doc/log-messages/pm-runtime.adoc` [append] (the logged listener fault of deliverable 1, R12)
- HYPOTHESIS: `doc/specification/job-runtime/` (the specification correction of deliverable 4)
- HYPOTHESIS: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` [append] (its rows cite `WorkerGradingHarness.java:299` and `:378`; `CatchAuditAdrTest` fails when they move)
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/job-runtime.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-15 (`runtime/upstream` tests)
- Adjacent to: `SupervisionPass.java` is read only.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-14-upstream-ownership-and-confinement.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.