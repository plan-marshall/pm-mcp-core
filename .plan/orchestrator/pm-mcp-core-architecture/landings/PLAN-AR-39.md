# Landing Analysis: PLAN-AR-39 — What the parsers and the scan miss

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1375 (merge `6f4d80d7c8e7f4a8698d2a4b880f8dc3b79d3cd8`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2027-01-01 from the inbox message `rb-ar-39-what-the-parsers-and-the-scan-miss-001.md` (a runbook-lane run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1375 is `merged` at `6f4d80d7c`; 34 files, +443/-70. The run reports 5 of 5 deliverables and all five conditions met. The reading agrees: all five are built.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 A red of ruff in its full form | shipped, with forms missing | `PyprojectOutputParser.java:97-105,612-637`, `recorded/ruff/`; L3-1, L3-2, L3-4 |
| D2 A suite that never ran is not examined | shipped | `JestOutputParser.PendingFailState.finalizeBlock`; both parser cases and the step test |
| D3 The limits of the chain rule | shipped with a wrong sentence | item 4 of _Gate Honesty Verification_ links the guide; L2-2 |
| D4 The scan finds two more documents | shipped | `DocumentReads.DOCUMENTS`; `resolve("doc")` counted (7 findings in 3 classes) and named as a limit |
| D5 The guides say what is checked now | shipped, one clause lost | L2-3 |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no write — reason: two parsers with a state machine and new patterns, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 one minor; layer 2 no missing deliverable, several false statements, no test that cannot fail; layer 3 one major, older in the concise form, no blocker and no green that is wrong.
- **Re-read by the orchestrator:** the whole diff of both parsers and of the scan, and each document named below, at `4d3f4aab5`. **Tried by the orchestrator:** ruff 0.17.8 on a syntax error and with `--preview` (L3-1), Jest 30.5.2 with a throwing `afterAll` (L2-1). The project's parser was not run on these outputs.

### Layer 1 — Specified

| Finding | Severity | Claim | Verdict | Evidence |
|---------|----------|-------|---------|----------|
| L1-1 | minor | the spec takes a suite that shows only `Test suite failed to run` for one that never ran; Jest prints the same where the tests ran and `afterAll` threw | checked, refutes | Jest 30.5.2; `JestOutputParser.java:255`. Such a red can lose its `baseline_red` row: it fails closed |

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | minor (false claim) | ADR, test Javadoc and landing say that the probe refuted the console block inside the suite. Jest 30.5.2 prints exactly it when `afterAll` throws | ADR `core-build/019:242`, `ChangeLedgerRowStepTest.java:2480` |
| L2-2 | minor (false claim) | the guide names a `posttest` script "that failed" and says it has no command line. It prints one; what stays unseen is a `post…` script that never ran because the script before it failed | `core-build.adoc:1336`, ADR `core-build/017:300` |
| L2-3 | minor (false claim) | the guide no longer says that a schema file without a pin fails | `core-config.adoc:394` |
| L2-4 | minor (false claim) | "a project alias gets a red with located findings in either format" and "both forms file the same message": not for L3-1, and not for F811 | `core-build.adoc:1244-1249` |
| L2-5 | info | the watch entry says PLAN-AR-39 built the chain rule; two sentences refer to arguments no longer named; two lists of unread documents and one row of the traceability are behind | `domain-extensions.adoc:133`, `core-buildsystem.adoc:108`, `AGENTS.md:172`, `.github/project.yml:33`, `Traceability.adoc:5986` |

### Layer 3 — Correct

| Defect | Severity | File | Triggering input | Effect |
|--------|----------|------|------------------|--------|
| L3-1 | major, older in the concise form | `PyprojectOutputParser.java:105,111` | a Python file with a syntax error (`invalid-syntax: …`), or any finding in a project with `preview = true` (`unused-import: [*] …`) | no located finding, in either form. The red stays failed, because ruff's count disagrees |
| L3-2 | minor | `PyprojectOutputParser.java:111` | a source line in the excerpt that reads like a concise row | a second finding with the excerpt as its file name; the evidence is lost |
| L3-3 | minor | the same patterns | with `-q` ruff prints no count, so a red without a located finding goes unnoticed beside a known mypy error | could pass as the base's red; by reading, not run |
| L3-4 | minor | `PyprojectOutputParser.java:97-102` | a finding in a `.pyi` file or in `pyproject.toml` | not located |
| L3-5 | minor | `PyprojectOutputParser.java:97-103` | a line of 8192 characters of `-->` and blanks | the time grows with the square of the length (about 0.2 s a line, measured by the leaf); the reason given for suppressing the Sonar rule does not answer that |
| L3-6 | info | `PyprojectOutputParser.add` | the same rule twice on one line | filed once, so the evidence is lost; older |
| L3-7 | info | `JestOutputParser.java:216,223` | console text that looks like `Tests:` or starts with `●` | the suite is read wrongly as before; the red stays red |

**Not shown by reading:** the builds, that a test failed at the merge base, and the Sonar state.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` | no dependency, no new double, assertion messages | conforms | the diff |
| R05, R06 | specification, guides and ADRs in the same pull request | conforms, with L2-1 to L2-5 | the documents |
| R10 | no test reads the specification | conforms | the scan and the diff |
| R19 | the landing names files outside the surface | deviates (info) | it names none; the scan tests of eleven modules and four documents are outside |

## Minors kept here (no deliverable)

L1-1, L3-6 and L3-7, and the missing surface list. Everything else is PLAN-AR-38: L3-1 to L3-5 deliverable 6, L2-1 to L2-5 deliverables 5 and 6.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version`; the operator's word covers both.
- The checks of the pull request are green. The review gate read again shows 0 open threads. It counts the one body finding as open because its disposition is in the run's progress file alone.
- `sonar_open_new_issues=0` is taken from the run. `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` failed once locally and once in CI and passed on retry; not this plan's.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1375, `landing` and `plan_marshall_plan_id` stamped
- [x] PLAN-AR-38 got deliverable 6 and clause 5(d)
- [x] Two Open Defects closed and moved to `history.md`, one opened
- [x] `closing-register.md`, `epic.md` and WS-06 reconciled, anchor written, view regenerated, message, row and spec archived
