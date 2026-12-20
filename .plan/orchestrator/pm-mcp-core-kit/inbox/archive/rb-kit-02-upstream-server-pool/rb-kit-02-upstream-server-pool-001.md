envelope_version=1
sender_type=plan
sender_id=rb-kit-02-upstream-server-pool
epic=pm-mcp-core-kit
kind=landing
created=2026-12-20T07:44:19Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-02-upstream-server-pool
epic=pm-mcp-core-kit
pr=#1114
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Report

### Deliverables
All four deliverables are met; the PR body's **Test evidence** section carries the same per-Done-when order facts so they survive squash-merge.

- **D1 — The launch of an upstream server from its template (through `pm-exec`, confined, with its egress hosts, `stdio` only, no job record).** Met. Tests: `UpstreamServerLauncherTest`, `UpstreamRefusalTest`, `UpstreamServerLauncherTest` confinement/egress/no-job assertions; order `test-first`; failing run commit `04a888bb4`, output identifier `maven-2026-12-19-225300.log` (red test-compile before implementation: missing upstream classes, `UpstreamFixture.java:260` etc.); commit `b898fd264` (refined `2b44c13e0`, `994fcb2f1`, `1f7b3e0be`, `0ea1999e3`; review/Sonar refinements through `c03bbe7cd`).
- **D2 — The ownership of an instance and its end with the owner, on drain and on stop.** Met. Tests: `UpstreamServerRegistryTest`, `UpstreamServerInstanceTest`, `UpstreamServerOwnerTest`; order `test-first`; failing run commit `04a888bb4`, output identifier `maven-2026-12-19-225300.log`; commit `b898fd264` (refined same commits; review fixes `7cecdc05a`, `d61eb864c`, `abdab7b8f`, `5a9fbe2d7`, `86812135d`, `417b86d47`, `52b0b824a`, `c03bbe7cd`).
- **D3 — The idle timeout of a `shared` instance and the end after a runtime crash.** Met. Tests: `UpstreamIdleTimerTest`, `UpstreamServerInstanceTest`, `UpstreamServerIT`; order `test-first`; failing run commit `04a888bb4`, output identifier `maven-2026-12-19-225300.log`; commit `b898fd264` (refined same commits).
- **D4 — The integration guard of `PM-WATCH-JOB-52` with a fixture template, and the documents.** Met. Test: `UpstreamServerIT` (10 tests green in integration log `maven-2026-12-20-000601.log`); order `test-first`; failing run commit `04a888bb4`, output identifier `maven-2026-12-19-225300.log` (IT file included in that red tree); docs/watch/traceability/ADRs commit `4b2daa775`.

Per-head `module-tests` and `test-compile` runs against pushed heads:
- `0ea1999e3`: test-compile `maven-2026-12-20-000529.log`, module-tests `maven-2026-12-20-000152.log`
- `05522f520`: test-compile `maven-2026-12-20-003325.log`, module-tests `maven-2026-12-20-002956.log`
- `fa5159638`: test-compile `maven-2026-12-20-004643.log`, module-tests `maven-2026-12-20-004653.log`
- `7cecdc05a`: test-compile `maven-2026-12-20-042442.log`, module-tests `maven-2026-12-20-042457.log`
- `d61eb864c`: test-compile `maven-2026-12-20-044838.log`, module-tests `maven-2026-12-20-044847.log`
- `abdab7b8f`: test-compile `maven-2026-12-20-050256.log`, module-tests `maven-2026-12-20-050307.log`
- `5a9fbe2d7`: test-compile `maven-2026-12-20-053001.log`, module-tests `maven-2026-12-20-053013.log`
- `86812135d`: test-compile `maven-2026-12-20-055434.log`, module-tests `maven-2026-12-20-055445.log`
- `cc07080e5`: test-compile `maven-2026-12-20-061517.log`, module-tests `maven-2026-12-20-061531.log`
- `417b86d47`: test-compile `maven-2026-12-20-063813.log`, module-tests `maven-2026-12-20-063823.log`
- `52b0b824a`: test-compile `maven-2026-12-20-065803.log`, module-tests `maven-2026-12-20-065813.log`
- `c03bbe7cd`: test-compile `maven-2026-12-20-071535.log`, module-tests `maven-2026-12-20-071544.log` (Tests run: 4660, Skipped: 7)

### Personas and skills
- Setup and implementation (D1–D3): persona `persona-implementer`; review triage: `persona-code-reviewer`; D4 integration guard and documents: persona `persona-module-tester`.
- Declared skills per deliverable: D1–D3 `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java-cui:cui-logging`, `pm-documents:ref-asciidoc`; D4 adds `pm-dev-java:junit-integration`. No skills added for surface drift.

### Hypotheses
- **Confirmed:** D1 confinement and egress compose for a non-job process without a new abstraction via `JobConfinementComposer.java:211-241` (`forUpstreamServer`), `WorkerEgressProxy.java:259-286` (`startForBuild`), `JobEnvironmentComposer.java:159-198` (`forUpstreamServer`), `PmExecLauncher.java:165-196` (`Piped`) and `PmExecLauncher.java:231-252` (`launchPiped`); no new abstraction and no `pm-api` change.
- **Refuted:** D2 owner-end events can be delivered to a runtime listener in `runtime.worker`/`runtime.workspace`; `WorkerEnding.java:189-243` is the end path with no event/listener and `runtime/workspace` has no worktree-removal path (`WorkspaceConfinement.java:33-59`). Narrowest seam added: `UpstreamServerRegistry.workerEnded(String)` and `worktreeRemoved(Path)` with tests.
- **Confirmed:** D3 the injected clock drives the idle timer without sleep via `InstantSource`/`WorkerTimers.java:26-83`, `SupervisorEnvironment.java:82`; `VirtualClock.java` widened for cross-package fixtures; `PoolLanguageClient.java:35-97` holds no idle handling; clock type confirmed via worker pool and `TerminationProtocol.java:83-96`.

### Findings
- **Self-review:** round 1 findings F1–F3, F5–F6, F8–F11 fixed in `2b44c13e0`; F4/F7 coverage/final-gate and progress counts addressed after round 2; round 3 confirmed no open findings. No pre-existing assertions removed or relaxed.
- **CI:** Quarkus-alignment Maven Central HTTP 429 on `fa5159638` rerun green; Sonar findings on `05522f520` (21) fixed in `05522f520`/`fa5159638`; Sonar findings on `5a9fbe2d7` (S135/S1192/S2273/S2274/S5778 + gate reliability error) fixed in `86812135d`; Sonar S3776 on `417b86d47` addressed in `52b0b824a`, whose S2273/S2274 wait-outside-loop regression was fixed in `c03bbe7cd`; final head `c03bbe7cd` CI green (all checks success including SonarCloud, integration tests; CodeRabbit neutral/skipping).
- **PR comments:** CodeRabbit review 1 at 04:02:47Z on `fa5159638`: 9 inline threads handled (`7cecdc05a` and follow-ups), body finding `coderabbit unclassified unclassified-1` dispositioned with commits `5a9fbe2d7`/`86812135d` and recorded reasons; review 2 at 05:13:14Z on `abdab7b8f`: 5 inline threads fixed in `5a9fbe2d7` (plus follow-up thread 4 in `abdab7b8f`), replied/resolved; review 3 at 06:28:24Z on `cc07080e5`: 7 inline threads fixed in `417b86d47`, replied/resolved. All explanations name commits/reasons; all threads resolved. `review-gate` at `c03bbe7cd`: unresolved review threads 0, review body findings total 1, handled 1, merge allowed.
- **Sonar:** configured (`plan-marshall_pm-mcp-core`); final read at `c03bbe7cd`: 0 confirmed open findings, gate status `OK`; no operator dismissals.

### Reviewers
- **coderabbit** (required, `quota_limited=true`, `review_complete_after_handling=true`): reviewed `fa5159638` at 04:02:47Z (qualifying marker review), `abdab7b8f` at 05:13:14Z, `cc07080e5` at 06:28:24Z; quota refusals at 00:07:51Z (policy wait 90 min), 02:19:04Z (policy wait 90 min), then review at 04:02:47Z; later auto-reviews handled. All findings fixed/replied/resolved; final head `c03bbe7cd` carries a qualifying review on record and `review_complete_after_handling=true`, so no further trigger was required.
- **sourcery** (optional, `quota_limited=true`, `review_complete_after_handling=false`): triggered 00:08:05Z on `0ea1999e3` and again 06:19:03Z on `cc07080e5`; refused both times (PR exceeds 150,000 diff characters); optional reviewer, no review posted.
- **Standing review authorization:** required reviewer reviewed `fa5159638` and later heads; every finding from each review is fixed/replied; final head `c03bbe7cd` has `review-gate` clean (0 unresolved threads, 1/1 body findings handled).

### Operator questions
None asked; the question tool was not used. No free-text operator messages beyond the initial runbook-lane invocation.

### Rule check
- guard: none on this harness (unenforced); no guard-log refusals applicable.
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker. `executor-skew` verdict: `match` (executor `0.1.2304`, lane `0.1.2304`).
- Run actions: commits carried the required trailer; no dependency/plugin changes; no `pom.xml` edit; no new hand-written test double; no `.plan/orchestrator/` edits; temp files under `.plan/temp/`; no rebase/force-push/stash; merge through the merge queue only; one worktree removed after clean status.

### Build server
Setup preflight: `down`, reason `unreachable`. Per-mechanism counts: `daemon_longpoll=0`, `in_process_fallback=all routed builds` (no server build ran; every build printed `[BUILD-SERVER] resolved build (requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback, serialization=directory-only)`). No `degraded`/`executor_absent_from_worktree`/`launch-fault-retry` fallback reasons and no killed jobs. Per-build fallback entries (each mechanism=`in_process_fallback`, reason=`unreachable`): `maven-2026-12-19-225300.log`, `230205.log`, `234303.log`, `235704.log`, `maven-2026-12-20-000152.log`, `000529.log`, `000601.log`, `002438.log`, `002915.log`, `002956.log`, `003325.log`, `004643.log`, `004653.log`, `041917.log`, `042351.log`, `042442.log`, `042457.log`, `044347.log`, `044758.log`, `044838.log`, `044847.log`, `045743.log`, `050158.log`, `050256.log`, `050307.log`, `052456.log`, `052911.log`, `053001.log`, `053013.log`, `054918.log`, `055347.log`, `055434.log`, `055445.log`, `060715.log`, `061009.log`, `061442.log`, `061517.log`, `061531.log`, `063149.log`, `063206.log`, `063228.log`, `063315.log`, `063723.log`, `063813.log`, `063823.log`, `065300.log`, `065739.log`, `065803.log`, `065813.log`, `071019.log`, `071510.log`, `071535.log`, `071544.log`.

### Residue
- Worktree removed cleanly; branch refs pruned; main checkout updated to `285b83d413655e5b6aa779282901d99d1802d2c2`; `cleanup_owed=false`.
- Deferred outside this repository and recorded in `doc/plans/owed-outside.adoc`: daemon assembly wiring and shipped template content (`plan-marshall-mcp`), real-launcher `pm-exec` network enforcement and crash/orphan-group cleanup (`pm-mcp-clients`).
- Environment note: the macOS `@EnabledOnOs` leg was not run on this Linux host. Full-reactor local `verify -Ppre-commit` had 2 known pre-existing German-locale `AsciidocLinkCheckerTest` failures in untouched `pm-core`; the full CI build on the final head is green.
