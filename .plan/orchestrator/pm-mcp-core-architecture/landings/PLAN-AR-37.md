# Landing Analysis: PLAN-AR-37 — The commands a project names itself

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1376 (merge `9799d9192c6fecfa2d9aceaaaed04fa2e498c82a`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-31 from the inbox message `rb-ar-37-the-commands-a-project-names-itself-001.md` (a runbook-lane run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1376 is `merged` at `9799d9192`; 52 files, +3110/-238. The run reports 5 of 5 deliverables and all five conditions met. The reading agrees on the deliverables and finds condition 4 met in part.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The record holds names | shipped | `BuildSystemRecordValidator`, the schema, `build-systems.json`, ADR `core-buildsystem/004` |
| D2 The TOML reader reads real descriptors | shipped | `TomlSubsetReader.java:261-284`, `:532-610`; no library |
| D3 The lookup proposes what the project has | shipped | `CommandNameLookup`, `PyprojectParser`; the copied `pw` equals pyprojectx 4.0.0, has its licence and notice and is in no JAR |
| D4 Another package manager is refused by name | shipped; 4(c) stops more than npm | `OtherPackageManager`, `ArgumentCheck.packageManagerRefusal`; L3-1 |
| D5 The documents say what is built | shipped with false statements | L2-1 to L2-5 |

Condition 4 asks for the manager's name and that no process was started. The name is in the log line of the refusal and not in what the caller gets (L2-6), and the assertion on `package-lock.json` cannot fail (L2-7).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write — reason: 52 files with a new check of 471 lines, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 two minors, one major shared with layer 3, one info; layer 2 no missing deliverable, five false statements, two tests that cannot fail; layer 3 three majors, four minors, three info. No blocker.
- **Re-read by the orchestrator:** `TreeRequirements`, `TreePreparation`, `ArgumentCheck`, the whole of `OtherPackageManager`, `Projection.entryBindings`, both tests, the guides, both ADR places, the watch entry and the section of Domain Extensions 08, each at `origin/main`. **Tried by the orchestrator:** npm 9.2.0 with `--workspace` (L3-3) and SnakeYAML 2.7 (L3-4).

### Layer 1 — Specified

| Finding | Severity | Claim | Verdict | Evidence |
|---------|----------|-------|---------|----------|
| L1-1 | major, with L3-1 | 4(c) refuses the server's own `prepare` and does not say what the preparation of the other build systems and the setup script then does | checked, refutes | spec, deliverable 4(c) |
| L1-2 | major, with L3-3 | 3(a) gives every npm template the group `--workspace {module}`, also for the package at the root, which is no workspace | checked, refutes | spec, deliverable 3(a); Domain Extensions 08, line 100 |
| L1-3 | minor | the section says "a package that tracks" a lockfile, the spec "with" one; the code looks whether the file is there | checked, refutes | `08-catalogue-records.adoc:102` |
| L1-4 | info | the spec cites R10 for "tests first", which R10 has not said since s7 | checked, refutes | deliverables 1 to 4 |

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | minor (false claim) | two guides and the hand-over row for `plan-marshall-mcp` name a method `OtherPackageManager.check` that does not exist; the guide gives `lookup` without its parameter `workspaceRoot` | `core-buildsystem.adoc:66,70`, `runtime-job.adoc:97`, `owed-outside.adoc:1882` |
| L2-2 | minor (false claim) | the ADR names `PLAN-37` as its source | ADR `core-build/017:307` |
| L2-3 | minor (false claim) | the guide no longer says that the place of an `entry` binding is read from the text again, which the code does; the Javadoc still says it of `start`, which it no longer does | `workflow-dialect.adoc:477-479`, `Projection.java:81-83,225-248` |
| L2-4 | minor (false claim) | the Javadoc says the enrolment bounds the time stage 3 holds the lock; since this plan the stage reads files of the repository | `VerifyNotResolvePipeline.java:63-66` |
| L2-5 | minor | no document names `pnpm-workspace.yaml`, which can refuse a job; the watch entry lost its guard text and holds a garbled sentence on what remains | `core-buildsystem.adoc:70-74`, `domain-extensions.adoc:124-139` |
| L2-6 | minor | the caller and the job record get `verb_not_supported` alone, as for every refusal; the documents say "naming the manager" | `SubprocessJobRunner.java:903`, `VerifyNotResolvePipeline.java:273` |
| L2-7 | minor (cannot fail) | "no `package-lock.json` appears" is asserted after a check that never starts a process | `PackageManagerRefusalTest.java:95,149,162` |
| L2-8 | minor (cannot fail) | "another template stays" is asserted with a template that no longer exists | `TreePreparationTest.java:228` |
| L2-9 | info | most changes to `pm-workflow` that the message lists had reached `main` before with #1379 and are not in this diff | the diff |

### Layer 3 — Correct

| Defect | Severity | File | Triggering input | Effect |
|--------|----------|------|------------------|--------|
| L3-1 | major | `TreeRequirements.java:130-134`, `ArgumentCheck.java:161-176` | a project with npm and a `tree_setup` script enrolled, whose root package belongs to Yarn, pnpm or Bun or cannot be checked, and a new product worktree | the npm step of the preparation is refused, is never done and stands before the script: every build, Maven's too, and every worker in that tree is refused for good, and the script never runs. Before this plan the step ran npm |
| L3-2 | major | `OtherPackageManager.expandBraces` | a `workspaces` glob or a `pnpm-workspace.yaml` entry with thirty groups like `{a,b}`, about 160 bytes, above a package an npm job runs in | 2^30 strings are built in the daemon, under the lock of the enrolment and outside any confinement. A plan can write such a file |
| L3-3 | major, older for `module-tests` | `CommandNameLookup.java:117`, `ArgumentCheck.build` | a job scoped to the npm package at the root, which `derive-verification` asks for in every project of one package | npm ends with `No workspaces found: --workspace=.`, with the path and with the name of the package alike. Before this plan `module-tests` alone had the group; now every proposed verb has it |
| L3-4 | minor | `OtherPackageManager.ownerFromPnpmWorkspace` | `packages: !!int x` | `NumberFormatException`, which is no `YAMLException`: the start throws instead of being refused |
| L3-5 | minor | `OtherPackageManager.declaredManager` | `"packageManager": "x\nWARN forged@1"` | repository text of any length and form reaches the log and the onboarding; `@pnpm/exe@9` counts as npm |
| L3-6 | minor | `OtherPackageManager.readPackageJson` | a `package.json` with a member twice, which npm reads | every npm job is refused with the reason "not valid JSON", which is not true |
| L3-7 | minor | `OtherPackageManager.matchesSegment` | the workspace glob `packages/[ab]` in a pnpm project | the member counts as independent and npm runs in it |
| L3-8 | info | `ArgumentCheck.java:163` | a `HostToolCall` of npm `install` | runs in a pnpm project; nothing here builds such a call |
| L3-9 | info | `TomlSubsetReader.java:685` | `"\u+041"`, `.5`, `01` | read although TOML refuses them; older than this plan |

**Not shown by reading:** the builds, that a test failed at the merge base, and the memory L3-2 takes, which is arithmetic.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` | no dependency without asking; schema pin with its ADR; `Optional` for absence | conforms | no POM changed; ADR 004 names the digest of the file |
| `AGENTS.md` | no compatibility shim | deviates (info) | the old four-argument constructor `Pin` stays in the test class `SchemaPins` |
| R06, R24 | guides, ADRs and the rows owed outside | conforms, with L2-1 and L2-5 | the documents |
| R10 | no test reads the specification | conforms | the scan and the diff |

## Minors kept here (no deliverable)

L1-4, L2-9, L3-8, L3-9 and the constructor of `SchemaPins`. Everything else is PLAN-AR-41.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version`; the operator's word covers both.
- The checks of the pull request are green. The review gate read again shows 0 open threads. It counts the two body findings as open because their dispositions are in the run's progress file alone.
- `sonar_open_new_issues=0` is taken from the run; the comment of SonarCloud on the pull request says the same.
- The operator let the run repair the drift against `workflow-core` in this pull request.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1376, `landing` and `plan_marshall_plan_id` stamped
- [x] PLAN-AR-41 staged with four deliverables; PLAN-AR-40 waits for it
- [x] The Open Defect of the project's commands closed and moved to `history.md`
- [x] `closing-register.md`, `epic.md` and WS-06 reconciled, anchor written, view regenerated, message, row and spec archived
