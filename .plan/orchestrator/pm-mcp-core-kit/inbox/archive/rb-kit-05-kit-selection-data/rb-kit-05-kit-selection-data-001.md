envelope_version=1
sender_type=plan
sender_id=rb-kit-05-kit-selection-data
epic=pm-mcp-core-kit
kind=landing
created=2026-12-21T12:12:59Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-05-kit-selection-data
epic=pm-mcp-core-kit
pr=#1137
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=1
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

# Landing report: PLAN-KIT-05 (PR #1137, merge commit 407e64e83c7357ed2694ae590566c68eb3d1fb71)

## 1. Deliverables

The PR body's **Test evidence** section is where a later reader checks each order once the branch is gone.

- **D1 (a) schema member and general-holding read/write — met.** Order `test-first`; failing run `7a5d9a50e`, output identifier `pm-runtime/maven-2026-12-21-081713.log`; tests `MachineConfigurationCodecTest.ecosystemsRoundTrip`, `MachineConfigurationCodecTest.ecosystemsWriteAndAbsent`, `MachineConfigurationCodecTest.ecosystemsGeneralAlwaysStored`, `MachineConfigurationSchemaParityTest.ecosystemsMember`; commit `8d291d7d6` (present on final head `2d936f332`).
- **D1 (b) round-trip through codec and schema, member parity, unmatched-key control — met.** Order `test-first`; failing run `7a5d9a50e`, `pm-runtime/maven-2026-12-21-081713.log`; tests `MachineConfigurationCodecTest.ecosystemsRoundTrip`, `MachineConfigurationSchemaParityTest.ecosystemsMember`, `MachineConfigurationSchemaParityTest.undeclaredKeyIsNotACarriedMember`; commit `8d291d7d6`. Caveat: `pm-runtime` has no JSON-schema validator in test scope, so the unmatched-key control asserts the schema's `additionalProperties: false` and absent member structurally; the codec's declared deviation (accepting undeclared keys) is the existing contrast test in `MachineConfigurationSchemaParityTest`.
- **D1 (c) invalid entry, duplicate, non-array, empty array and absent member — met.** Order `test-first`; failing run `7a5d9a50e`, `pm-runtime/maven-2026-12-21-081713.log`; tests `MachineConfigurationCodecTest.ecosystemsNonArrayRefused`, `ecosystemsEntryNotIdRefused`, `ecosystemsDuplicateRefused`, `ecosystemsMissingGeneralReadAddsIt`; commit `8d291d7d6`.
- **D2 (a) closed schema `kit`, typed reader and absent-versus-empty `Optional` — met.** Order `test-first`; failing run `8d291d7d6`, `pm-core/maven-2026-12-21-084413.log`; tests `ProjectKitTest.readsTypedKit`, `ProjectKitTest.absentKitIsEmptyOptional`, `ProjectKitTest.emptyWhitelistIsPresent`; commit `b590a53ff`.
- **D2 (b) refusing fixtures — not met as written for the literal "closed schema refuses" clause (cross-member rules); refusal behaviour is implemented by the closed typed reader.** Order `test-first`; failing run `8d291d7d6`, `pm-core/maven-2026-12-21-084413.log`; fixtures `item-id-invalid.json`, `tool-name-invalid.json`, `replacement-not-id.json`, `replacement-unknown.json`, `duplicate-id.json`, `server-not-switched-on.json`, `switched-off-and-replaced.json`, `unknown-member.json`; test `ProjectKitTest.refusingFixture`; commits `b590a53ff`, `8d1f9bc6c`. JSON Schema 2020-12 cannot express the cross-member rules; the schema refuses the grammar, duplicate and unknown-member fixtures, and `ProjectKit.from` through `ConfigFileReader.admits` refuses the membership/disjointness fixtures (`replacement-unknown.json`, `server-not-switched-on.json`, `switched-off-and-replaced.json`).
- **D2 (c) `kit` is no `project_defaults` member — met.** Order `none` (specification read at the verify-first: `08-project-configuration-local.adoc:42,129`, `local-config.schema.json` `$defs/settings`; no machine-config defaults change); commit `b590a53ff`.
- **D2 (d) reader and schema present, unknown member refused, no writer built — met.** Order `test-first`; failing run `8d291d7d6`, `pm-core/maven-2026-12-21-084413.log`; tests `ProjectKitTest.schemaAcceptsTheValidKitAndRefusesAnUnknownMember`, `ProjectKitTest.unknownKitMemberReportedAtPointer`, `ProjectKitTest.typedReaderRefusesUnknownMember`, fixture `unknown-member.json`; commit `b590a53ff`.
- **D3 (default whitelist without `kit`) — not built, cut at the verify-first.** The shipped-item data (shipped domain records live outside this repository; `catalogues/server-templates.json` has empty `records`) and the detection source (module discovery carries no ecosystems/technologies) do not exist at the head; the orchestrator re-stages the deliverable once its inputs exist. Order `none`.

Per-head test runs (the project publishes `module-tests` and `test-compile`; no separate canonical calls of those two were issued — the full `verify` at each pushed candidate head runs package and all tests): `b590a53ff` quality-gate `verify -Ppre-commit` run `maven-2026-12-21-090803.log` green 22,193 tests (before the later commits; pre-commit profile rewrote unrelated files as noted in §7); `a7af3bb49` `verify` `maven-2026-12-21-101819.log` green 22,197 tests; `8d1f9bc6c` `verify` `maven-2026-12-21-104834.log` green 22,199 tests; `a2b742780` `verify` `maven-2026-12-21-110711.log` green 22,199 tests; final head `2d936f332` `verify` `maven-2026-12-21-113140.log` green 22,205 tests. CI checks green on `4514bec3b`, `a7af3bb49`, `8d1f9bc6c`, `a2b742780` and final `2d936f332` (runs 50773318806/50778489931/50783550360/50788141893/50792696211; final run green). Targeted runs: `094434`, `094717`, `101543`, `104523` logs under `.plan/local/plans/NO_PLAN/build-results/`.

## 2. Personas and skills

- Setup/implement steps: `persona-implementer`; test authoring: `persona-module-tester` semantics from `junit-core`/`cui-testing`; self-review rounds: `persona-code-reviewer` (loaded with `adversarial-refute`).
- Each deliverable named the same domain skills (`pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`); all loaded before work. `skills added: none` (no module outside the spec's surface gained work; no additional domain skills were needed).

## 3. Hypotheses

- `ecosystems` absent from the base machine-config schema and codec — confirmed (`machine-config.schema.json:9-241`, `MachineConfigurationCodec` fields at base `7a5d9a50e`).
- `local-config.schema.json` has no `kit` at base — confirmed (`local-config.schema.json:1-159`); no class or schema read a project `kit` at base — confirmed (search over `pm-*/src/main`).
- Three keys and the default rule are at `store-schemas/12-machine-stores.adoc:20,148`, `store-schemas/08-project-configuration-local.adoc:42`, `kits/04-levels-and-selection.adoc:48` — confirmed.
- `PM-WATCH-STORE-68` guard text — confirmed (`doc/implementation-watch/store-schemas.adoc:866-878`).
- Ecosystem id grammar and technology label form — confirmed (`identifiers/02-registry-stores-to-web.adoc:201-206` kit label `^[a-z][a-z0-9-]{1,31}$`; `kits/03-labels-and-match.adoc:53-65`).
- Shipped items listable from shipped domain records' `kit` members and shipped template records — **refuted as a shipped population at the head**: the types exist (`DomainDescriptor.java:55-64`, `KitDeclaration.java:34-91`, `ServerTemplateCatalogue.java:200-202`) but the shipped domain records are assembly content owed outside (PLAN-AR-15) and `pm-core/src/main/resources/catalogues/server-templates.json:1-5` has empty `records`.
- Project's detected ecosystems and technologies from module discovery — **refuted**: `fact-module-discovery.schema.json:1-57` carries `build_systems`/`facts`/`job_facts` only, `DiscoveredModuleFacts.java:53-56` has no ecosystems/technologies, no Java main source names technologies, and `epic.md:146-151` records that no source exists yet.
- `kit` is no member of `project_defaults` — confirmed: `08-project-configuration-local.adoc:42` is a top-level project key, `:129` lists machine facts without `kit`, and `machine-config.schema.json:228-232` points `project_defaults` at `$defs/settings` (no `kit` in `$defs/settings:120-192`); no machine-config default changed.

## 4. Findings

- **Self-review round 1** on `a7af3bb49` (10 findings, all minor): stale key count (102→109/71) in `core-config.adoc` and ADR `core-config/015`; stale owned-member Javadocs in `MachineConfigurationCodec` and `MachineConfigurationSchemaParityTest`; structurally weak unmatched-key control; unknown-kit-member diagnostic at `/kit` instead of `unknown_config_key` at its pointer; "placeholder" wording in `ProjectKit` Javadoc; missing switched-off-and-replaced fixture; non-validating canonical constructor not stated; `EffectiveConfigKeys` row order vs schema; missing StoreRefusal outcome assertions and inaccurate empty-array message. Disposition: fixed in `8d1f9bc6c` (matched-control limitation documented in the test comment; constructor/from distinction documented in Javadoc). **Round 2** on `8d1f9bc6c`: no open findings.
- **CodeRabbit review on `4514bec3b`**: 3 inline comments (owed-outside table pipe; Traceability guide anchors; epic-scope domain check regression) fixed in `a7af3bb49`, replied and threads resolved; 3 additional review-body comments: ProjectKit member set pinned to schema (`ProjectKit.members` + `ProjectKitTest.membersMatchSchema`, `a7af3bb49`), generated shipped ids in `ProjectKitTest` (`a7af3bb49`), and generating the compiled `EffectiveConfigKeys` table from the schema **declined with reason**: the table is compiled code pinned by `EffectiveConfigKeysSchemaParityTest` (ADR `core-config/004`/`007`), schemas are test input only (`PM-WATCH-STORE-62`). `review-gate` on final head: 0 unresolved threads, 0 review-body findings, `merge_allowed: true`.
- **CI**: all checks green on final head `2d936f332` (build, integration tests, dependency review, SonarCloud).
- **Sonar**: 9 new-code code smells (S1192/S3776/S7467) on the first PR head `b590a53ff`, fixed in `d87ff2631`; re-read confirmed 0 open new-code issues on `a7af3bb49`, `8d1f9bc6c`, `2d936f332`; quality gate OK (new-code coverage 85.5%).

## 5. Reviewers

- **coderabbit** (required; `quota_limited: true`, `review_complete_after_handling: true`): trigger posted 2026-12-21T09:25:17Z; refused because the PR was 319 files (>100-file limit after the pre-commit rewrite); re-triggered 09:46:58Z after the rewrite was reverted (26 files); reviewed head `4514bec3b` at 09:53:50Z with 3 inline comments and 3 additional comments; findings handled in `a7af3bb49` and `8d1f9bc6c`; because the resolve marks `review_complete_after_handling`, the qualifying review stands at any head and no re-trigger was posted after later pushes; `review-gate --required-reviewer coderabbit` answered `merge_allowed: true` on `2d936f332`.
- **sourcery** (optional; `quota_limited: true`, `review_complete_after_handling: false`): trigger posted 09:25:30Z; refused >300 files; re-triggered 09:47:11Z; refused 09:47:16Z because the monthly 10,000 reviewed-lines allowance was exhausted. Optional and not gating; no qualifying review on record. No standing authorization needed.

## 6. Operator questions

None asked. No free-text operator messages beyond the run invocation.

## 7. Rule check

guard: none on this harness (unenforced). No guard log is available to cite; the check below counts the run's own actions, including read-class shell operations and build timeouts.

- **Shell / Stay inside the repository**: issued read-class shell commands (`ls`, `find`, `grep`, `tail`, `head`, `sha256sum`), several with pipes (`| head`, `| tail`) instead of the file tools; one `ls /home/oliver/git` listed sibling directory names outside the repository root. No secret or credential file was read.
- **Executor/builds**: all builds went through `python3 .plan/execute-script.py plan-marshall:build-maven:maven run`; `env LC_MESSAGES=C` was prepended as a locale workaround for German OS error messages in two pre-existing tests (not a command-form change); runs longer than the tool foreground limit were executed as backgrounded in-process builds (build server down, not a routed daemon job). No `javac`/direct Maven, no `gh`/`glab`, no `python3 -c`, no `sleep`.
- **Self-review ordering**: section 5 requires self-review before the PR; round 1 ran after PR #1137 was opened (on `a7af3bb49`) because the ordering was missed. All findings were cleared before merge (round 2 on `8d1f9bc6c` reported none). Reported as a sequence deviation.
- **Pre-commit rewrite**: `verify -Ppre-commit` on `b590a53ff` rewrote 291 unrelated `pm-workflow`/`pm-runtime` test files plus the ADR 035 `RoleGrader` line; committed in `d290864f6`/`63746708c`, then reverted in `4514bec3b` because the 319-file PR exceeded both reviewers' limits. The rewrite remains owed to its own cleanup PR; later local gates ran `verify` (not the rewrites profile).
- **Build profiles**: local `verify -Pcoverage` and the two local integration profiles were not run separately; local `verify` was green at each pushed candidate head, CI integration tests were green, and SonarCloud new-code coverage was 85.5% against the 80% gate.
- **Spec read**: `spec_source: ledger_worktree`; no `spec_differ` marker; `executor-skew: match` (executor 0.1.2304, lane 0.1.2304).
- **No restarts, no killed sub-agents, no re-dispatch kills**: one sub-agent session ran two self-review rounds; background commands that timed out were re-run: quality-gate `maven-2026-12-21-083012.log` (timeout 613s, earlier candidate), `ci checks wait` timeouts (540s) and one `wait-for-queue-settle` timeout (540s, queue entry awaited checks and then merged). No killed daemon jobs. No model switch (deepseek-v4.1-flash/high throughout). No `git restore`/`git checkout --`/`git stash`/`git rebase`/force-push/`git branch -D`; `git revert` was used once.
- **Surface delta**: added `ConfigFileReaderTest` (epic-scope domain regression), fixtures `replacement-not-id.json` and `switched-off-and-replaced.json`, ADR `runtime-config/012`, `doc/plans/owed-outside.adoc`/`README.adoc`/`Traceability.adoc` entries, `core-config/015` count update; the pre-commit rewrites and ADR 035 line fix were reverted; no dependency or POM change; no log record added.

## 8. Build server

Setup preflight: `build_server: down (reason: unreachable)`; resolve also reported `down/unreachable`. `build-routing` on the worktree answered `auto` (executor present). Every local build's stderr `[BUILD-SERVER] resolved build` line reported `requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback`: **daemon_longpoll 0 builds, in_process_fallback 25 builds** (count includes test, targeted and gate runs listed in §1 and the failed/timed-out runs; the build-server client counted `in_process_fallback` for every one). Fallbacks: all 25 fell back in-process with `reason=unreachable` (server down), no `degraded` result, no `launch-fault-retry`, no `executor_absent_from_worktree`; one quality-gate run hit the tool timeout (`status: timeout`, 613s, log `maven-2026-12-21-083012.log`, not a routed job). No killed job. No `runtime_stamp_reason` was carried by resolve.

## 9. Residue

- Deliverable 3 (default whitelist of a project without `kit`) is cut at the verify-first and awaits orchestrator re-stage once the shipped-item and module-detection (ecosystems/technologies) sources exist.
- D2 (b) literal closed-schema clause for cross-member rules is not met as written; `ProjectKit.from`/`ConfigFileReader` enforce those rules instead, as recorded in ADR `core-config/016`.
- The 291-file pre-commit rewrite of `verify -Ppre-commit` remains owed to its own cleanup PR; it was reverted from this PR.
- Sourcery (optional) gave no review: monthly reviewed-lines allowance exhausted; no required reviewer is outstanding (CodeRabbit reviewed and its findings were handled).
- Owed outside (row appended to `doc/plans/owed-outside.adoc`): the onboarding's write of `kit` and `ecosystems`, the default units/call states (item 18), and the machine onboarding's `ecosystems` aspect; `kit`'s default whitelist waits for module discovery.
- No base-sha worktree exists; cleanup_owed=false. Worktree removed, branch pruned locally and remotely, main updated to `407e64e83c7357ed2694ae590566c68eb3d1fb71`.
