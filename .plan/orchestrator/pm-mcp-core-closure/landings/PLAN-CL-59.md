# PLAN-CL-59 landing — start from clients: the gate, the sources, the options and the configuration model

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1053

PR #1053, merge commit `c1bf4a912` (squash through the merge queue, 2026-12-18T09:37:01Z). Lane plan id: `rb-cl-59-start-from-clients`. Eight deliverables, all reported met. Self-review `budget-exhausted` after three rounds. Review gate re-read: 0 unresolved threads, `review_body_findings_total` 2, **`handled` 0**, `merge_allowed` false, reason `body_findings_undisposed`; the lane reports 2 of 2 handled and `merge_allowed: true` from two `finding:` disposition lines in its progress file. All 30 reviews were submitted before the merge (the last at 08:16:51Z, the merge at 09:37:01Z), so this is not a post-merge change: the lane's disposition is **not reproduced** by the gate, which cannot see a progress file after the merge (the same pattern as PLAN-CL-53). Sonar: the landing says 0 open at head `d2f26e85d` (7 earlier findings fixed); the read is `undecidable` (merged PR), `analysis_revision` `d2f26e85d`, the lane's revision: **not re-verified**. The message was `complete: false` (`total_tokens`, `plugin_version`), the R09 recurrence. Surface: 77 realized paths, 46 declared, 43 undeclared, 12 declared and untouched by the script's count (the leaf identifies 10: read-only entries and the unchanged `CompiledDefaults`, `EffectiveConfigKeys`).

Analysis: one read-only level-3 leaf over the merge (no build, 64 reads), then the orchestrator re-read the pin test's own Javadoc, the two fail-open ports, the ADR's fail-closed sentence, the port-443 drop and the lesson-mapping test at the merge commit.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 start gate and re-checks | shipped-as-specified, with untested clauses | `StartGate.open` and `recheck` call `SetupGate` for START_PLAN and START_EPIC (`StartGate.java:260`, `:277`); the lesson refusal mapping (`RETIRED`, `CLAIMED`, non-`Found`) is built (`:372-390`) but the test maps only `Absent` (`StartGateTest.java:210-216`, re-read) and passes `"claimed"` as a string (`:244`); "each re-check cause writes nothing" and "a repeated check changes nothing" are `assertEquals` of two results of a pure static function from equal input (`:263`), which cannot fail; the `!fromEpicRow` exemption (`StartGate.java:293-295`) is untested; the spec's `deleted` plan-location answer cannot be expressed (`PlanLocationPort.isFree` is a boolean) |
| D2 sources as a list | shipped-partial in test breadth | the offer, store, remove and back logic exists; the offered set is tested for about eight hand-picked cases, not "every combination" (gaps: `epic_row` stored, issue with lesson, local changes with lesson); "removeSource leaves empty nested directories" is harmless (the manifest check skips directories) but nested removal is untested |
| D3 issue and pull request as sources | shipped-as-specified, one scope gap | URL grammar, credential naming (by forge, never a value), grant request built before any read and not cached, operator-authored branch, foreign-PR refusal are real and tested; a pull request of another repository is refused `not_readable` with no grant call while the spec reads "another repository is read only under the operator's grant" for both kinds (`grant_missing` is tested for issues only); a malformed URL, an `http` scheme, userinfo and a dotted segment all map to the cause `unknown_forge` and the tests pin that mislabel (`StartSourceNetworkTest.java:218-229`) |
| D4 lesson and local changes | shipped-partial in test breadth | the claim refusals map as `LessonStore.claim` does; the REMOVE branch asserts only `StoreOutcome.None`, the RETIRE-fails branch is untested, `USE` stores the lesson without re-checking availability (only the creation re-check protects) |
| D5 options and `EpicSettingsStore` | shipped-as-specified | the write is sound: the revision is compared inside the local-configuration lock, bounds are checked in the constructor before the write, one atomic replace, BOM and other root members kept byte equal (leaf re-read); the coexistence clause is met only for the old layout (below) |
| D6 config pin | **shipped-partial** | the per-kind table and the spec-mention population scan are real; `ConfigFileKindPinTest`'s own Javadoc says "the table holds only the current digest, so the test cannot detect a rebaselined digest on its own" (`:36-42`, re-read), while the leftover's headline defect (an edit passes after the new pin is pasted whether or not the version was bumped) is exactly that; the `adr` field is optional; the same holds for the runtime and workflow copies; the landing says "met" |
| D7 configuration-model leftovers | shipped-as-specified | open-object parity, per-key resolver chains, schema defaults and each `ConfigCheck` case can fail; `ConfigHashTest` echoes builder input (the spec's escape clause: no production producer exists) |
| D8 documents | shipped-as-specified, one wrong sentence | watch rows PM-WATCH-STORE-25 and PM-WATCH-EXT-21 restored with the uncovered halves named; ADR `core-config/012` records the review; ADR `workflow-primitive/001` says "a port without an adapter fails closed" while only `GrantCheckPort.none()` does (below) |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 77 files, eight deliverables.
- **Verdict:** layer 1 holds except one layout premise; layer 2 findings (3 majors, minors); layer 3 findings (minors, security checks mostly sound); 0 blockers.

### Layer 1 — Specified

Premises hold: `SetupGate` decides START_PLAN and START_EPIC; `LessonStore.claim` refuses `RETIRED`, `CLAIMED` (naming the plan) and any non-`Found` resolution; `PullRequest.author` exists, so PLAN-PV-02 landed. One does not: the schema `local-config.schema.json` places `epic` and `qualification` at the document root, the new `EpicSettingsCodec` writes `epic` there (schema-correct), but the unchanged `QualificationSettingsCodec` reads and writes `qualification` under a root `settings` member (`:50`) that the root schema does not declare; `EpicSettingsStoreTest.coexistsWithQualification` (`:124`) proves coexistence in the layout the schema rejects, and the reading of a root-level qualification block by its own store is untested.

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| D6 pin cannot catch a rebaselined digest, in all three copies; the Javadoc concedes it (`ConfigFileKindPinTest.java:36-42`, re-read); the population is derived from the module's schema files and a grep of the spec `.adoc` paths, not from the `config-file-kinds` table, and has no non-vacuity guard | checked, **refutes "met" (major)** — **placed** (CL-13 D6(a)) |
| D1 lesson refusal mapping untested for `RETIRED`, `CLAIMED` and `EmptyShell` (`StartGateTest.java:210-216`, `:244`, re-read); duplicate logic in `StartSources.available` and `StartGate.frontMatterRefusal`; the writes-nothing proof is vacuous; the epic-row exemption untested | checked, **refutes in part (major)** — **placed** (CL-13 D6(b)) |
| the register has no row for the adapters of `ProviderReadPort` (over `CiProvider.issueView`, `prView`, `whoami`), `PlanLocationPort` and `EpicQueueRowPort`, the gathering of every `RecheckInput` fact, the wrapping of the pure functions as primitives (ADR `workflow-primitive/001` chose pure `@UtilityClass`es, so this is more than "registration"), or the feeding of `EpicSettingsStore.MachineDefaults`; the existing row names units, routes and registration only; the landing's sentence on provider adapters has no matching row (`GrantCheckPort` has the PLAN-CL-69 row at `owed-outside.adoc:634`) | checked, **refutes in part (major)** — **placed** (CL-13 D6(e)) |
| `PlanLocationPort.free()` answers free for every id and `EpicQueueRowPort.empty()` answers no rows (`PlanLocationPort.java:35-37`, `EpicQueueRowPort.java:43`, re-read): both fail open, are used only by tests and live in main sources; ADR `workflow-primitive/001:42-43` says an unadapted port fails closed (only `GrantCheckPort.none()` does) | checked, **refutes a document claim** — **placed** (CL-13 D6(d)) |
| D2 offered set is eight cases, not an enumeration; `epic_row` stored still offers PR, issue and lesson; `back` is tested for a pull request only | checked, test breadth — **placed** (CL-13 D6(c)) |
| D3 a pull request of another repository takes no grant call; a malformed URL, `http`, userinfo and a dotted segment are all `unknown_forge`; the hostile-URL cases are tested through `ForgeUrlTest` of the provider module and not `SourceUrlTest` or `StartSourceNetworkTest` | checked — **placed** (CL-13 D6(c)(f)) |
| D4 REMOVE asserts `None` only; RETIRE-fails and nested `removeSource` untested | checked, test breadth — **placed** (CL-13 D6(c)) |
| the pull-request cases lack case-insensitive equality, a missing credential identity, a blank author with a blank login, a bot author; `changed_files_trusted` is only a sidecar flag, the manifest source stays untrusted either way (whether a later screener honours it is not shown by reading) | checked, minor — **placed** in part (CL-13 D6(c)) |
| `QualificationSettingsCodec` layout (above) | checked, a premise gap — kept here, in `epic.md` Open Defects |
| the 14 test classes named in the Traceability diff all exist | checked |
| failing-at-base run ids, Sonar, CI, coverage | not_shown_by_reading |

### Layer 3 — Correct

Security first. URL parsing is sound (`SourceUrl.java:231-263`): `https` only (scheme compared ignoring case), userinfo refused, a host that does not parse is refused, a trailing-dot host is treated as another repository and needs a grant (fail closed), the path is decoded so `%2e%2e` becomes `..` and is refused, owner and name are letters, digits, `.`, `-`, `_`, the number is 1 to 9 digits with no leading zero, the canonical URL is rebuilt from the parsed parts and query and fragment are dropped. The grant request is built before any read, not cached, carries exactly one of plan id or entry id, and the default port fails closed. The credential is named by forge only; the directory key is the lower-cased target and number hashed plus a bounded slug (case-equivalent, collision-resistant, path-safe); path traversal through source or lesson ids is closed at three points (`SourceManifest.java:393-398`, `LessonId.java:38`, `PendingEntryStore.createSourceParent`); a symlinked `issues` directory is tested; `removeSource` deletes only manifest-listed paths. The epic-settings write is sound (the leaf's re-read).

| Defect | File:line | Effect | Severity |
|--------|-----------|--------|----------|
| `ForgeUrl.resolve` now delegates to `SourceUrl`; a `:443` port is dropped from the origin | `SourceUrl.java:262-264` (re-read), `ForgeUrl.java:187-205` | `https://github.com:443/...` used to give origin `https://github.com:443` and now gives `https://github.com`: `RepositoryRef` equality and any key derived from it change; the repository and owner pass an extra `isPlainSegment` check; the landing does not report it; `ForgeUrlTest` has no 443 case; an improvement, dependency-legal (pm-core only) | minor, an unreported behaviour change — **placed** (CL-13 D6(f)) |
| a blank login or author is judged operator-authored | `StartSources.java:611` | `effectiveOperatorLogin().equalsIgnoreCase(author)` with neither `CredentialIdentity` nor `PullRequestView` validating non-blank: an adapter that emits blank values marks the changed files trusted; a GitHub App without `operatorLogin` makes the bot login the operator's, by the spec's own rule | minor — **placed** (CL-13 D6(c)) |
| the returned view's URL is never compared with the granted reference | `StartSources.java:497-513`, `:563-588` | if an adapter follows a redirect (an issue transferred to another repository), content of an ungranted repository is stored under the granted reference and the sidecar carries the foreign URL; the adapter does not exist yet | not shown by reading — **placed** (CL-13 D6(c)) |
| `EpicSettingsStore.write` takes all three values | `EpicSettingsStore.java:172-184`, `:83-98` | a caller that reads the resolved snapshot, changes one value and writes persists the machine and compiled fallbacks of the other two into the project file, freezing the chain; an out-of-bound machine default makes `read()` throw `IllegalArgumentException` from `Settings` (`:88`) instead of a `StoreRefusal`, untested | minor — kept here |
| `Optional` as a parameter and `@Nullable` returns | `StartSources.java:608` (public `isOperatorAuthored(PullRequestView, Optional<CredentialIdentity>)`), private `localChangesRefusal`, `sourceRefusal`, `prReason`, `incompatibleReason` | a CLAUDE.md rule deviation | minor — **placed** (CL-13 D6(c), the public method) |
| `truncate` can split a surrogate pair | `StartSources.java:1058-1060`, `:858-859` | at 2048 or 512 characters; the failure would come before the file writes are staged | not shown by reading — kept here |
| the base branch of a pull request is written without a ref-name syntax check | `StartSources.java:626-639` | a leading `-` reaches later git calls; whether a forge returns such a name is not shown | not shown by reading — kept here |
| a one-off special case in the generic reader | `ConfigFileReader.java:319-322` | `local-config.epic.parallelization_scope` above `Integer.MAX_VALUE` is checked in `admits`, not in the key's domain; works and is tested | minor — kept here |
| the epic-settings source port was rewritten | `EpicSettingsSource.java:19-38` | three accessors became one `values()` snapshot; behaviour-neutral in the repository but a real SPI change the landing does not name; the assembly must adapt; pre-1.0 so no shim | info |
| dead and no-op code | `StartGate.java:286`, `EpicQueueRowPort.hasNonTerminalRow`, `CredentialIdentity.reportedOperatorLogin`, `ProviderReadResult.valueIfPresent` | a no-op `var` and three methods with no caller in main | info |

### Surface delta: undeclared production files

`ForgeUrl.java` (real, above); `EpicSettingsSource.java` and `EpicSettings.java` (a real SPI change, above); `PlanLocationPort`, `GrantCheckPort`, `EpicQueueRowPort`, `ProviderReadPort`, `CredentialIdentity`, `IssueView`, `PullRequestView`, `SourceUrl` (the new value types and ports the deliverables need); the other pm-provider-ci test and generator files and `UnreadRuntimeSchemaFilesTest` (import order, or an allow-list line for the new pin test); `CleanupDurationDefaultPinTest` (two added assertions); `package-info.java` and three Javadoc lines (neutral); `generated-builder-refusal-exceptions.txt` gets `GrantCheckPort$Request` inserted out of alphabetical order. No module-dependency rule is violated: `pm-workflow` imports no provider or runtime class (the ports and views are pm-core data types in `core.spi`), and providers depend on pm-core only.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `Optional` is a return type only; no `@Nullable` return | **violated** | the public method and four private methods above |
| `@Builder` at 4+ components; `@UtilityClass`; `@NullMarked` package-info; absence as `Optional`/`@Nullable` components; no hand-written equals; no log record; no pom or schema change; no shim | conforms | leaf, each record read |
| test data from generators, a literal only where it is the contract | partial | `StartSourcesTest` and `StartGateTest` use literal titles, authors, branches, `abc123`, `plan-one` with no stated reason; the landing admits it |
| no new hand-written test double | partial | tests use EasyMock; `PlanLocationPort.free()` and `EpicQueueRowPort.empty()` are test conveniences in main sources |
| assertion messages of 20 to 60 characters | not shown by reading | `EffectiveConfigurationResolverTest` concatenates a key into the message, so its length depends on the key |
| test method naming | minor | a method `LessonResolutionState` with a capital letter at `StartSourcesTest.java:589` |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The `EpicSettingsStore` fallback-freeze and the out-of-bound default, the `truncate` surrogate case, the unchecked base-branch name, the special case in `ConfigFileReader`, the three-copy pin rationale (plausible: `pm-core:tests` carries only the generator, assertion and routing packages and the plan may not edit a pom), the `EpicSettingsSource` rewrite, the dead methods, the generated-builder file order, and the consolidated D4 test.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. Self-review `budget-exhausted`; CodeRabbit four review rounds with every inline thread replied and resolved and the body findings disposed in the lane's progress file; Sonar 7 findings at an earlier head, all fixed (not re-verified); Sourcery refused (diff over 150,000 characters); one transient `quarkus-alignment` HTTP 429, rerun green. Lane rule breaks disclosed: shell file operations and inline Python for log and temporary inspection, temporary files under `/tmp/opencode`, relative executor paths before switching to the main checkout. Builds ran `in_process_fallback` until the daemon came up.

## Routing and Merge Behavior

`review-gate` on the merged PR: 0 unresolved threads, 2 body findings, 0 handled, `merge_allowed` false (`body_findings_undisposed`); the lane's progress file disposed both; all reviews predate the merge. `pr_state: merged`, `merge_commit_sha: c1bf4a9121f25dfcf1e861c7ce712088e2a456c3`.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1053`; `landing` `landings/PLAN-CL-59.md`; `plan_marshall_plan_id` `rb-cl-59-start-from-clients`
- [x] the three majors, the document claim and the test-breadth findings placed in the staged plan PLAN-CL-13 as deliverable 6 (a plan that already lists `StartGate` and `workflow/primitive/` and that the ADR names as the one connecting the lifecycle gate; 6 deliverables)
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-60 (source intake, external sources) and PLAN-CL-76 depend on this plan and now have their prerequisite. Owed outside: the provider adapters, the grant and plan-location adapters, the primitives' registration, the units and routes, and the assembly's feeding of the machine defaults. The `QualificationSettingsCodec` layout question (root versus `settings.qualification`) is open in `epic.md`.
