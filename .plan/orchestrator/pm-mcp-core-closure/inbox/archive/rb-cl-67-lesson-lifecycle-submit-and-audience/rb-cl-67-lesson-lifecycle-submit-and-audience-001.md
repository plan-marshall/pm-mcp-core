envelope_version=1
sender_type=plan
sender_id=rb-cl-67-lesson-lifecycle-submit-and-audience
epic=pm-mcp-core-closure
kind=landing
created=2026-12-20T19:43:13Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-67-lesson-lifecycle-submit-and-audience
epic=pm-mcp-core-closure
pr=#1120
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
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## 1. Deliverables

All four deliverables are **met**. The test order is recorded in the PR body's **Test evidence** section; the copied tests failed at the detached base worktree `820d9a5c` with build output log `maven-2026-12-20-102821.log` (the pre-implementation run at branch base `6ba08951c` is log `maven-2026-12-20-092606.log`).

- **D1 `submit:lesson` creating transition — met.** Test: `LessonSubmissionTest` (visibility, refusals without staged targets, stamped version, derived audience, untrusted true/false control, no label/override member); `order: test-first`; failing run at `820d9a5c` output `maven-2026-12-20-102821.log`; commits `6c98911bb`, `4b2bdf863`, `a02405055`, `d58dc4be8`.
- **D2 audience classification — met.** Test: `LessonAudiencesTest`; `order: test-first`; failing run at `820d9a5c` output `maven-2026-12-20-102821.log`; commits `9bbfb76ac`, `4b2bdf863`, `a02405055`, `d58dc4be8`.
- **D3 upstream release — met.** Test: `UpstreamReleaseTest`; `order: test-first`; failing run at `820d9a5c` output `maven-2026-12-20-102821.log`; commits `7aa6f0976`, `4b2bdf863`, `ab59e983d`, `a02405055`, `d58dc4be8`.
- **D4 `arch-constraint` recurrence and quiet-window retirement — met.** Test: `ArchConstraintRecurrenceTest`; `order: test-first`; failing run at `820d9a5c` output `maven-2026-12-20-102821.log`; commits `fcab4ba38`, `4b2bdf863`, `ab59e983d`, `a02405055`, `d58dc4be8`.

Per-head test runs recorded against pushed heads: `ab59e983d` module-tests `maven-2026-12-20-114841.log` and test-compile `maven-2026-12-20-115531.log`; `3d6793aa0` test-compile `120841` and focused 37-test run `121952` (full module-tests blocked by external `WorkerParametersTest` drift, resolved in `2dc44a109`); `a02405055` module-tests `155708` and test-compile `160343`; `1ad2e99e4` module-tests `163943` and test-compile `164719`; `578034e31` module-tests `171701` and test-compile `172359`; `705d069f4` module-tests `174236` and test-compile `174913`; `d58dc4be8` module-tests `183721` and test-compile `184407`; final merge head `ec062f77` module-tests `185658` and test-compile `191121`. Final-head gates on `ec062f77`: quality-gate `maven-2026-12-20-184623.log` (625s, 21,815 tests), module-tests `185658` (417s), verify `190400` (431s), test-compile `191121`, coverage `191132` (438s), integration-tests pm-core `191855` (100s, 21 tests).

## 2. Personas and skills

- Setup and orchestration: runbook-lane contract (no implementation persona; no subagents dispatched).
- Implementation D1–D4: `persona-implementer` per the deliverable lines; unit/module tests: `persona-module-tester`; integration tests: `persona-integration-tester`; documentation: `persona-documenter`; review/comment triage: `persona-code-reviewer`.
- Domain skills named for each of D1–D4: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- Skills added for surface drift: `pm-dev-java:java-lombok` (record/builder conventions of the new core.store types).

## 3. Hypotheses

- D1 hypothesis — confirmed: validation/stamping belongs in `core.store` beside `LessonStore` through records; `LessonSubmission.java` was added with `Submission` and `CreatingTransition`; read `phase-workflows` `02:296-297` and `04:122-124`.
- D2 hypothesis — confirmed: the shipped catalogue reaches classification as a caller-supplied set; `SkillCatalogue.java:23` is a boolean resolves port with no component set and `FinalizeStepDescriptor.java:55` holds no catalogue; `LessonAudiences.classify` takes `Set<String>`.

## 4. Findings

- **Self-review round 1 (commit `4b2bdf863`):** F1 recurrence validation bypass fixed; F2 untrusted facts on recurrence fixed; F3 path-like reference documented as identifier-only contract; F4 refusal tests assert no staged targets; F5 forged `Candidates` evidence refuted; F6 `null` return replaced with `Optional`; F7 stale deleted-watch references removed; F8 CLI-4 structural no-provider-call evidence noted; F9 submit-vs-recurrence wiring documented in Javadoc; F10 package-info and clock Javadoc fixed; F11 UTF-16 bound refuted.
- **Self-review round 2 (commit `ab59e983d`):** F12 flaky distinct destinations in render test fixed; F13 submit source-reference wording documented; F14 untrusted reinforcement documented.
- **Self-review round 3:** verified resolved, no new findings; self-review clear.
- **CodeRabbit review 1 (`2026-12-20T15:11:51Z` on `2dc44a109`, review `6430900376`):** 4 inline threads — UTF-16 code points (`codePointCount`), unencodable body refusal, NBSP strip after collapse, `Locale.ROOT` uppercase — fixed in `a02405055`, replied and resolved; 6 additional comments — generate plan ids, generate instant/version, `@Nullable` rule, recover journal before listing, citation trust documented, `WorkerParameters` Javadoc/main — fixed/documented; architecture promotion-timing finding disposition: spec deliverable 3 defines the promotion entry at release preparation per Store Schemas; transaction-batching finding fixed by staged-target reinforcement with a test.
- **CodeRabbit review 2 (`2026-12-20T17:44:54Z` on `705d069f4`, review `6431595845`):** 3 inline threads — exclude staged lesson paths from committed fallback, single clock instant for allocation/creation, `Locale.ROOT` test variant — fixed in `d58dc4be8` and replied/resolved; 2 additional comments — producing plan from creation revision and generated server version — fixed in `d58dc4be8`; `review-gate` on the final head reports 0 unresolved threads and 0 body findings.
- **Later CodeRabbit review (`6431774473`, `18:24:10Z` on `d58dc4be8`):** empty review body, no findings; on merger head `ec062f77` CodeRabbit was rate-limited (summary updated `19:11:24Z`), prior qualifying reviews remained on record and `review-gate` reported `merge_allowed: true`.
- **Sonar:** 5 issues on `ab59e983d` (`S3776 LessonSubmission:126`, `S1192 UpstreamRelease:65/110`, `S3457 UpstreamRelease:117`, `S135 UpstreamRelease:140`) fixed in `3d6793aa0`; 2 `S1135` TODO markers in `EndedWork.java:237,276` found on `578034e31` fixed in `705d069f4`; final read on `ec062f77` confirmed 0 open issues, quality gate OK (new coverage 85.3%, 0 new issues/hotspots).
- **CI:** on `705d069f4` Integration Tests failed on external Maven Central HTTP 429 resolving `de.cuioss:cui-java-parent:1.8.0`; rerun `50657520616` green. Final head `ec062f77` all 20 CI checks success including SonarCloud and Dependency Review.
- **External test drift:** `WorkerParametersTest.claude` expected the old null deadline while the shipped pm-api snapshot declared 15 seconds; operator question selected "Allow out-of-scope test update", committed in `2dc44a109`; main later landed the same update and the merge resolved to main's message.
- **Optional Sourcery:** trigger at `11:55:53Z` refused `11:55:59Z` (free open-source allowance exhausted); skipped, optional and non-blocking.

## 5. Reviewers

- **coderabbit (required; quota-limited, `review_complete_after_handling: true`).** Triggered `11:55:43Z`, refused (quota) with next allowed time `13:25:52Z`; re-triggered `13:26:49Z`, refused `13:26:57Z`; re-triggered `15:03:19Z`; review `6430900376` received `15:11:51Z` on `2dc44a109`; findings handled in `a02405055` (replies/resolutions plus architecture dispositions). Auto-review `6431595845` received `17:44:54Z` on `705d069f4`; findings handled in `d58dc4be8` (3 threads replied/resolved, 2 additional comments fixed). Auto-review `6431774473` received `18:24:10Z` on `d58dc4be8` with empty body/no findings. On current merge head `ec062f77` a rate-limit notice was posted at `19:11:24Z` with previous coverage `705d069f4`; standing authorization applies because qualifying reviews were on record and `review_complete_after_handling` is true, and `review-gate` on `ec062f77` reports `merge_allowed: true` with `unresolved_review_threads: 0` and `review_body_findings_total: 0`.
- **sourcery (optional).** Triggered `11:55:53Z`, refused `11:55:59Z` on quota; not reviewed, skipped.

## 6. Operator questions

One question-tool call: header "External test break"; text asked how to handle `WorkerParametersTest.claude` failing because the shipped `pm-api` snapshot declares a 15-second acknowledgement deadline while the branch test expected the old null value. Options: "Wait for upstream fix (Recommended)", "Allow out-of-scope test update", "Stop run and report blocked". Selected: **"Allow out-of-scope test update"**. Free-text operator messages: none.

## 7. Rule check

- `guard: none on this harness (unenforced)`.
- Spec read: `spec_source: ledger_worktree`, `spec_differ` absent.
- Executor skew: `match` (executor `0.1.2304`, lane `0.1.2304`).
- No subagents or restarts were used. The local quality-gate invocation `maven-2026-12-20-180149.log` was killed by the shell 600s timeout while tests were still running; it was rerun as `181159` (green). Earlier build bounds hit (`verify` 330s, quality-gate learned bound 572s) were raised to 1200s; all local gates used `LC_ALL=C.UTF-8` because of the pre-existing German-locale `AsciidocLinkCheckerTest` failure.
- The run issued shell commands for git operations (status/log/diff/fetch/merge/push/worktree remove/rev-parse/ls-remote) and read-only log/progress inspection (`tail`, `sed`, `grep`, `ls`), plus the sanctioned script wrappers; repository edits went through the edit/write tools. No guard log lines or guard refusals exist because the harness reports `guard: none`. The one operator question and its selection are recorded above; the build-gate retry and CI rerun are recorded below.

## 8. Build server

- Setup preflight: `down` with reason `unreachable`; `build_server: down`.
- Mechanism counts across the run: `daemon_longpoll: 0`, `in_process_fallback: 54` (including the deliberately failing test-first runs, the failed targeted compile `180032`, and the shell-killed quality-gate `180149`). Every build reported `requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback, serialization=directory-only`; no `degraded`, `executor_absent_from_worktree` or launch-fault retry occurred.
- Final merge-head (`ec062f77`) gates: quality-gate `maven-2026-12-20-184623.log` green (625s, 21,815 tests), module-tests `185658` green (417s), verify `190400` green (431s), test-compile `191121` green (5s), coverage `191132` green (438s), integration-tests pm-core `191855` green (100s, 21 tests). No daemon-killed jobs; the shell-killed local gate was discarded and rerun.

## 9. Residue

- Outside this plan (PR body "Owed outside"): `plan-marshall-mcp` wiring units `finalize.lessons-author` and `lessons.pmwf`, the `submit:lesson` link wiring, `pm-operator lesson release`, the `sweep --apply` run surface (PLAN-CL-29 deliverable 3 calls the recurrence function through a port), and the compiled-in shipped-component catalogue; `pm-mcp-clients` client surface for those verbs; later improvement L-87 (filing an upstream lesson by the runtime).
- Optional Sourcery has no review due monthly quota; required CodeRabbit was rate-limited on the final merge head `ec062f77` after qualifying reviews on prior heads, and `review-gate` admitted the merge under the standing authorization.
- Cleanup complete: feature worktree removed cleanly, local and remote branch pruned, main checkout switched and pulled to merge commit `83d41e9e26ff83dc54a75d329d9c92c5b577c687`; no base worktree remains (`cleanup_owed=false`).
