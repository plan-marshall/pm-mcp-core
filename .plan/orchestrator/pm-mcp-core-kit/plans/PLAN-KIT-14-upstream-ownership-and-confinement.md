# PLAN-KIT-14: Upstream pool: owner-end hooks, confinement, proxy control

epic: pm-mcp-core-kit
workstream: WS-07

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

The upstream pool's owners never end it: nothing outside `runtime.upstream` calls `workerEnded` or `worktreeRemoved`, a launched server reads more than a job's listed set, and the egress proxy is advisory. This plan adds the hooks the assembly needs in `runtime.worker` and `runtime.workspace`, fixes or records the confinement, and states and pins the proxy's advisory nature.

## Deliverables

1. Worker-end observer: `WorkerEnding` gets an optional end listener (a new constructor overload, the existing one unchanged) called once after `exited` has settled the terminal state, idempotent under a retry of the end, and a listener fault is logged and never escapes the end path. The id passed is the generation id (the worker's generation, equal to its job id), documented (OPERATOR DECISION 2026-12-21: the generation id, not the stable worker name; a restarted worker is a new owner).
   - Done when: failing at `2e4b02acc`: a `per_worker` instance of a fixture template ends when its generation exits; a second `exited` call notifies once; a throwing listener leaves the end complete; a restarted worker's previous-generation instance ends and the new generation starts fresh.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. Worktree-removal observer: a removal seam in `runtime.workspace` that the runtime's own removal sites call (verify-first: enumerate every removal the runtime performs, `ItemWorktrees.release` and the recovery step of scratch worktrees among them, and record that removal of a plan worktree is the assembly's call to the same seam).
   - Done when: failing at `2e4b02acc`: a `shared` instance ends when a removal is observed; an unrelated worktree leaves it alive.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. Late ownership: an owner that ended before a start began is remembered, so a late `per_worker` start does not run unowned.
   - Done when: failing at `2e4b02acc`: a start after the end is refused or ended at once; a start for a live owner is unchanged.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. Confinement (security). Verify-first: read `job-runtime/02-confinement-and-environment.adoc` for the rule an upstream server's read set follows (`01-pipeline-and-subprocesses.adoc:197` says "the confinement of a job of its project"; a `build` job gets a listed read set, line 61 and 183); then make `forUpstreamServer` give a listed read set without the enrolment's `build_credential_files` and home credential locations (OPERATOR DECISION 2026-12-21: a listed read set; if the specification is silent, record the gap as a specification correction in this deliverable and build the listed set regardless).
   - Done when: failing at `2e4b02acc`: a test with an enrolment that names `~/.m2/settings.xml` shows the server's read set cannot reach it nor `~/.ssh`; the project root stays readable (matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert
5. Proxy is advisory: the guide and an ADR state that `HTTPS_PROXY` in the template's `env` allowlist is the only route to the egress proxy and that enforcement is `pm-exec`'s (owed); a matched control fails when a template with `egress_hosts` has no proxy variable in its allowlist (refused or logged, decided before the test is written, recorded in the landing).
   - Done when: failing at `2e4b02acc`: that control exists for both outcomes.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`runtime-upstream`, `runtime-worker` guides and one ADR per decision; next free ADR number on `origin/main`); R12 (records in `RuntimeLogMessages`, `doc/LogMessages.adoc`); no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: registering the hooks to `workerEnded`/`worktreeRemoved`, the `DrainParticipant` registration and the relay offer (`plan-marshall-mcp`); real `pm-exec` enforcement of confinement and `egress_hosts` (`pm-mcp-clients`). Update the existing owed-outside row.

## Claim Labels

- OBSERVED: `workerEnded` and `worktreeRemoved` have no caller in `pm-runtime` main — `UpstreamServerRegistry.java:183-197`; the package says so — `runtime/upstream/package-info.java:19-20`.
- OBSERVED: the supervision pass completes an end with `ending.exited(generation)` — `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisionPass.java:313`; `WorkerEnding.exited` — `WorkerEnding.java:189`; constructor — `:77`.
- OBSERVED: `runtime.workspace` holds only `WorkspaceConfinement` at the head.
- OBSERVED: `forUpstreamServer` builds `new JobConfinement(write, List.of(), List.of(), denied(enrolment))` from the enumerated read set — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java:217-246`.
- OBSERVED: the proxy variables enter the child only through the record's `env` allowlist — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java:170-199`.
- OBSERVED: a generation id equals its job id — `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerGeneration.java:34`; the owner's id is "the worker id" — `UpstreamServerOwner.java:23-25`.
- HYPOTHESIS: the late-owner defect (an owner ended before a start began is not remembered) — carried from the landing analysis; `beginStart` only counts ends from a mark taken at start (`UpstreamServerRegistry.java:121-126`); confirm (verify before you build on it).
- HYPOTHESIS: the listed read set for a build job is composed by `buildReadPaths` (`JobConfinementComposer.java:315`); confirm it can be reused without the credential files.
- Verify-first clause: deliverables 2 and 4 each begin with the reading named in them; deliverable 4's refutation is recorded as a spec gap, not silently fixed.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerEnding.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java` (guide only if unchanged)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerRegistry.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerLauncher.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/workspace/` (new removal seam), `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ItemWorktrees.java` and the recovery step
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/upstream/`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/`, `pm-runtime/src/test/java/de/planmarshall/runtime/worker/`
- OBSERVED: `pm-runtime/doc/developer/runtime-upstream.adoc` [append]
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/job-runtime.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-15 (`runtime/upstream` tests)
- Adjacent to: `SupervisionPass.java` is read only.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-14-upstream-ownership-and-confinement.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.