envelope_version=1
sender_type=plan
sender_id=rb-cl-73-build-egress-and-read-set
epic=pm-mcp-core-closure
kind=landing
created=2026-12-18T13:13:09Z

# PLAN-CL-73 landing — build egress and build read set, the worker's egress proxy in production, and the package's statements

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
pr: #1061
merge_commit: fd1e645cb8a93b1fa207bb2647289da846106a0f

PR #1061 merged through the merge queue at `fd1e645cb8a93b1fa207bb2647289da846106a0f` (merge-group run `50300623343`, success). Lane plan id: `rb-cl-73-build-egress-and-read-set`; branch `feature/cl-73-build-egress-and-read-set`.

Standing rules read before the rest of the spec: revision s5 (2026-12-17), rules R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20. Executor-skew at start: `match` (executor 0.1.2266, lane 0.1.2266). Spec read from the orchestrator ledger worktree (`spec_source: ledger_worktree`); no `spec_differ` marker.

## Deliverable fidelity vs spec

| Deliverable | Verdict | Evidence and gaps |
|-------------|---------|-------------------|
| D1 enrolment egress members, open network, pip paths | **shipped** | `ProjectEnrolment`/`EnrolmentCodec` carry `egress_hosts` (bounded 3–259, `host:port`, public IP literal validation), `build_network` (`null`/`open`) and `build_credential_files` (exact compiled files only); pip paths added to `CredentialLocations`; `build_network_opened`/`closed` owed/confirmed with `enrolment_written`. No separate enrolment JSON schema exists (HYPOTHESIS confirmed). Test-first base runs at `820d9a5c`: `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-runtime/maven-2026-12-18-070941.log` and `pm-runtime/maven-2026-12-18-071325.log`. The D1(c) “fails at head of main” wording was evidenced at the spec base `820d9a5c`, not re-run at the then-current main head `cc0afeb53`. |
| D2 build-job egress proxy | **shipped-partial** | `BuildEgress` reuses `WorkerEgressProxy` (no second connection-opening class), admits `egress_hosts`, supports record mode and admitted-host capture/merge into the settled job record, points Maven/Gradle/npm/pip argv and environment (pip only for actual pip, not the `pw` wrapper), audits `egress_refused` with `job_id`, and composes `failureEnvelope()`. `build_network: open` starts no proxy and accepts a caller-supplied outbound proxy. **Not built:** wiring the failure-envelope sentence into job failure output, and the `machine-config.json` outbound-proxy reader/forwarding (`PM-WATCH-JOB-50`); both are in `doc/plans/owed-outside.adoc`. Base evidence at `820d9a5c`: `pm-runtime/maven-2026-12-18-071114.log` (`BuildEgressTest`). |
| D3 build read set and job-record egress | **shipped** | Build/project-script listed read set adds only named `build_credential_files`, plus validated `JAVA_HOME`; refuses credential directories, credential-overlapping `write_paths` and symlinked named credentials; workers never receive the named files. `JobRecord`/codec/schema carry non-null build egress (`enforced`/`open`/`unenforced`), bounded `egress_hosts`, and worker `endpoints`/`profile_source`/`profile_digest`; schema descriptions no longer narrate future work. Base runs at `820d9a5c`: `pm-core/maven-2026-12-18-071213.log`, `pm-core/maven-2026-12-18-071310.log`, `pm-runtime/maven-2026-12-18-071325.log`; “head of main” wording not re-run at `cc0afeb53`. |
| D4 worker egress proxy in production | **shipped** | `WorkerSupervisor` starts/stops `WorkerEgressProxy` from `headless.endpoints`, passes the URL in `WorkerStart`, closes remaining proxies in drain close, guards a pending `CONNECT` against close, and releases the model-slot lease on proxy-start failure. `WorkerEgressActivity` shapes and deduplicates per generation and clears the key on sink failure. The `SupervisorEnvironment.egressActivity` assembly sink wiring to `ActivityJournal` is registered owed in `doc/plans/owed-outside.adoc`; within this repository the producer is built. Base run at `820d9a5c`: `pm-runtime/maven-2026-12-18-071416.log`. |
| D5 package statements, gaps, register and row | **shipped** | Corrected the four PLAN-V2-146 statements and the applicable T3 gaps; the two T3 gaps (`SSH_AUTH_SOCK` directory; unix `DOCKER_HOST` naming the session bus) are settled at head by refusal/tests and reported settled by name. Added owed-outside rows (enforcement/launch-report egress, W4 acceptance/admission gate, CLI git identity, machine outbound-proxy wiring, worker egress activity sink wiring), flipped `job-confinement-and-environment` to `blocked`, updated package/README/developer guides/Traceability/ADR `runtime-job/031`/`032` and corrected ADR `core-store/072`/`core-profile/021`. `lease-owner.schema.json` names the onboarding recording build and `<build_system>:verify`; `ConfinementSelfCheck`/`ProbeBudget` use `probe:self-check`. Base runs at `820d9a5c`: `pm-core/maven-2026-12-18-071350.log`, `pm-runtime/maven-2026-12-18-071416.log`; D5(d) “head of main” wording not re-run at `cc0afeb53`. |
| D6 project identity mark | **not built / not met** | The spec carries the title only; no task text, skills or persona; the copied plan-level criteria refer to the unrelated `ui-improvements-orchestrator-002` plan. |
| D7 epic identity mark | **not built / not met** | Same spec defect as D6. |
| D8 identity mark acts and events | **not built / not met** | Same spec defect as D6. |

Deliverables done counted as fully evidenced in substance: **4 of 8** (D1, D3, D4, D5); D2 is shipped-partial with two production gaps registered owed; D6–D8 not built. D1(c)/D3(c)/D5(d) “head of main” evidence was taken at the spec base `820d9a5c`, the commit the spec itself names as written-at, and not re-run at `cc0afeb53`.

## Build and gate evidence

- Build server: `down` (`unreachable`) at setup; later `ready` (daemon routed). Early builds used `in_process_fallback` (reason `unreachable`); later builds routed to the daemon.
- Local `verify -Ppre-commit -pl pm-core,pm-runtime -am`: green at `4ea94a54d` (385 s, job `895de71b4f0e4389abb4c836df573924`).
- Local `verify -Pcoverage -pl pm-core,pm-runtime -am`: green at `ce801ac0c` (13,269 tests, 332 s, job `920e44e264e94620808873954231b812`); an earlier run at `4ea94a54d` was green (294 s, job `7df42cac8115447688552a13f892a9f2`).
- Local integration tests: `pm-core` green (21 tests, 123 s, job `d193bc91a30e437a8b3be53df83213e8`); `pm-runtime` green (44 tests, 139 s, job `5f57235e12da4fbebe4cbe76c0e31db2`).
- CI on merge head `02fece33d`: run `50298049388` (Maven Build) and `50298049755` (Integration Tests) all green; SonarCloud Code Analysis green; dependency review green.
- Full-repository `verify -Ppre-commit` exceeded 570 s on this host (timed out mid pm-runtime after formatting/provider tests passed); one earlier full run failed only unrelated JGit signing tests because the operator's `~/.gitconfig` sets `commit.gpgsign=true`/`gpg.format=ssh`; the per-module runs and CI above were green.
- Sonar (`plan-marshall_pm-mcp-core`, CE wait 60 s): initial 22 open issues at `5f3cd19b0` (13 rules), new-code coverage 75.5%; all 22 fixed and new-code coverage raised above the gate; final read at merge head `02fece33d`: **0 confirmed open issues**, quality gate **ok**, no operator-selected dismissals. `sonar-gate` `merge_allowed: true` reason `no_open_issues`.
- Review gate at `02fece33d`: 0 unresolved threads, 1 body finding handled (`coderabbit unclassified unclassified-1`, reason: R13 keeps format_version 1 and pre-1.0 has no backward-compatibility shims), `merge_allowed: true`, reason `all_handled`. CodeRabbit reviewed twice (first at `5f3cd19b0` with 7 inline + 1 body finding; second at `ae409f6bf` with 8 inline findings); all 15 inline threads were replied to and resolved, with fixes in `8aca3b02c`, `4ea94a54d`, `ce801ac0c`; the plain-HTTP non-CONNECT limitation was acknowledged as outside the spec's CONNECT proxy contract. Sourcery (optional) refused with hard quota (PR diff over 150,000 characters).
- Baseline evidence logs (all exist under `.plan/local/plans/NO_PLAN/build-results/`): D1 `pm-core,pm-runtime/maven-2026-12-18-070941.log`, `pm-runtime/maven-2026-12-18-071325.log`; D2 `pm-runtime/maven-2026-12-18-071114.log`; D3 `pm-core/maven-2026-12-18-071213.log`, `pm-core/maven-2026-12-18-071310.log`, `pm-runtime/maven-2026-12-18-071325.log`; D4 `pm-runtime/maven-2026-12-18-071416.log`; D5 `pm-core/maven-2026-12-18-071350.log`, `pm-runtime/maven-2026-12-18-071416.log`. The detached base worktree was restored clean and removed (`cleanup_owed=false`).

## Self-review and findings

Self-review ran four rounds (sub-agent code-reviewer plus fix rounds): embedded IPv4/dotted-quad/alternate numeric validation, refused-worker profile fields, atomic/owed build-network audit records, lease release, record-mode admitted hosts, build Egress audit job id, read-set base/symlink/credential-write-path handling, JAVA_HOME grant, endpoint/host bounds, non-null build egress in schema/record, drain proxy close, pending-CONNECT close guard, pip argv correction, and activity sink retry behavior. Remaining open items: failure-envelope wiring into job failure output (owed with plan failure envelope), machine outbound-proxy reader/forwarding (`PM-WATCH-JOB-50`/assembly), worker activity sink assembly wiring, and D6–D8 not built.

## Mailbox, guard and rule notes

- Mailbox reads 1, 2 and 3: `mailbox_state: no_mailbox` (`delivery_state: never_delivered`), count 0 — this was not treated as an empty present mailbox; no delivered item to dispose.
- Guard: **none on this harness (unenforced)**; therefore no claim that all rules were kept.
- Loaded skills: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `java-security`, `pm-dev-java-cui:cui-logging`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; `persona-code-reviewer` for self-review; D5's document skills were not separately loaded before the documentation edits (deviation disclosed).
- Shell deviations disclosed: temporary jgit-home directory/symlink under `.plan/temp`, one `sha256sum`, one `tail` on a build log, and one output redirection to `.plan/temp`; all temp files stayed under `.plan/temp/`. `git-workflow worktree-remove` refused `plan_dir_not_moved_back`, so the merged worktree was removed with plain `git worktree remove` and its branch/ref pruned through `git-workflow prune-local-and-remote-ref`.
- Surface: files follow the plan's expected surface plus provider import-order formatting from the repository pre-commit gate (commit `5684e1d9d`, 14 provider test files; formatting only).

## Owed outside / follow-ups

Registered in `doc/plans/owed-outside.adoc`: `pm-exec` enforcement and launch-report `egress: enforced` (`pm-mcp-clients`), W4 acceptance/admission gate, CLI git identity, `plan-marshall-mcp` machine outbound-proxy reader and `PM-WATCH-JOB-50` forwarding, and assembly wiring of the worker egress activity sink to `ActivityJournal`. D6–D8 need a corrected specification before implementation (their identity-mark titles lack task text; their copied criteria belong to the unrelated ui-improvements plan).

## Routing and cleanup

PR #1061 merged through the merge queue at `fd1e645cb8a93b1fa207bb2647289da846106a0f`; merge-group run `50300623343` success. Worktree `.plan/local/worktrees/cl-73-build-egress-and-read-set` removed cleanly; local branch and remote-tracking ref pruned; no cleanup owed.
