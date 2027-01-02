# Landing Analysis: PLAN-AR-41 — The package manager check stops npm alone

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1387 (merge `89d29d7a9d37667fbab4f43310842602785d6deb`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2027-01-02 from the plan's inbox message (a runbook-lane run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1387 is `merged` at `89d29d7a9`; 25 files, +1618/-203. The run reports 4 of 4 deliverables and all conditions met. The reading does not agree: condition 4 is not met, and clauses 2(b), 4(d), 4(f) and 4(g) are built in part or not.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 Another manager's package stops npm alone | shipped | `TreeRequirements.install`, two cases of `TreeSetupJobTest` |
| D2 The check is bounded and says what it found | partly: 2(b) still throws (L3-1); L3-2 is new | `OtherPackageManager.java:244,382,496` |
| D3 The package at the root runs without `--workspace` | shipped | `ArgumentCheck.java:286-325` |
| D4 The documents and tests | partly: L2-1, L2-2, L2-4 | below |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no write — reason: a check that reads files of the repository under a lock, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 two small points; layer 2 three clauses short, two false statements, two tests that cannot fail; layer 3 three majors, one of them new and one older than the plan. No blocker.
- **Re-read by the orchestrator** at `2db5405a4`: the check, `ArgumentCheck`, `JobRequest`, `Projection`, both tests, ADR 004, the watch entry and the owed rows. **Tried by the orchestrator:** SnakeYAML 2.7 (L3-1), npm 9.2.0 and Maven 3.9.16 (L3-3).

### Layer 1 — Specified

| Finding | Severity | Claim | Evidence |
|---------|----------|-------|----------|
| L1-1 | info | the claim on the reader's exceptions names two types; there is a third | claim labels |
| L1-2 | info | the hypothesis that the module arrives as a path is refuted: it arrives as the id of discovery | `DeriveVerification` |

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | minor (false claim) | clause 4(d) not built: the Javadoc still says the lines of `start` are read again | `Projection.java:81` |
| L2-2 | minor (cannot fail) | clause 4(g): "another template stays" is read after the lockfile is written, where nothing is replaced anyway | `TreePreparationTest.java:215` |
| L2-3 | minor (false claim) | ADR and watch entry say that whatever the reader throws is `Unchecked` | ADR `core-buildsystem/004:80` |
| L2-4 | minor | no row owes the new `rootModuleId` to the assembly | `owed-outside.adoc` |
| L2-5 | minor (cannot fail) | "the record names the module" asserts a value the test passed in | `TreeSetupJobTest.java:1053` |
| L2-6 | minor | a root package that becomes npm's or stops being it has no test | 1(d) |
| L2-7 | minor | only one guide says that a `pnpm-workspace.yaml` at the package makes it pnpm's | `08-catalogue-records.adoc` |
| L2-8 | minor (false claim) | two Javadoc sentences name fewer files than the code reads | `OtherPackageManager.java:34,266` |

### Layer 3 — Correct

| Defect | Severity | File | Triggering input | Effect |
|--------|----------|------|------------------|--------|
| L3-1 | major | `OtherPackageManager.java:244,382` | a `pnpm-workspace.yaml` with `!!map x` or `packages: !!str [a]` at the root, npm and a setup script enrolled | `ClassCastException`: every start in that tree fails, Maven's too. By running the library and reading the callers |
| L3-2 | major, regression | `OtherPackageManager.VERSION` | `"packageManager": "npm@^10.8.0"` | every npm job is refused as another manager's |
| L3-3 | major, older | `ArgumentCheck.arguments` | a job of a module in a subfolder: Maven `pm-provider-ci`, npm `@acme/web` | the tool does not find the id; it takes the path. It concerns Maven in this repository too |
| L3-4 | minor | `OtherPackageManager.java:527,589` | `/packages/*` or `!!packages/*` | counts as no member, and npm runs in another manager's workspace |
| L3-5 | minor | the caps of 64 patterns and 512 expansions | an npm root with 65 workspaces written out | its members are refused |
| L3-6 | minor | `OtherPackageManager.descriptorReason` | a number that is too large | "not valid JSON" |
| L3-7 | minor | `ArgumentCheck.isRootPackage` | a root named `web-20260101`, no `rootModuleId` | keeps `--workspace` |

**Not shown by reading:** the builds, that a test failed at the merge base, and the run with a small heap.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| First Instruction | what is not built is reported as not built | deviates | 4(d) and 4(g) are reported as met |
| `AGENTS.md` | no compatibility shim | deviates (info) | three constructors of `JobRequest` that leave a member out |
| R24 | owed outside is named | deviates | L2-4 |
| R10, R11 | no test reads the specification; ADR numbers | conforms | the diff |

## Minors kept here (no deliverable)

L1-1, L1-2. Everything else is PLAN-AR-43.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version`; the operator's word covers both.
- The checks of the pull request are green. The review gate read again shows 0 open threads; its one body finding is disposed in the message.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1387, `landing` and `plan_marshall_plan_id` stamped
- [x] PLAN-AR-43 staged with three deliverables; PLAN-AR-40 waits for it
- [x] The Open Defect closed and moved to `history.md`
- [x] `closing-register.md`, `epic.md` and WS-06 reconciled, anchor written, view regenerated, message, row and spec archived
