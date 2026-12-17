# PLAN-CL-53 landing — commit boundary, protected paths

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1036

PR #1036, merge commit `a9f1006a0` (squash through the merge queue, 15:08:08Z). Lane plan id: `rb-cl-53-commit-boundary-protected-paths`. Two deliverables, both reported met. Self-review `clear`. The message was `complete: false`
(`total_tokens`, `plugin_version`), the R09 recurrence; every build ran `in_process_fallback` (daemon unreachable, 33 builds).

Review gate re-read: 0 unresolved threads, but `review_body_findings_handled` is **0 of 2** and `merge_allowed` is `false` with `reason: body_findings_undisposed`; the landing says 2 of 2 handled. The merge is at 15:08:08Z, the lane's
trigger comments (`@coderabbitai review`, sourcery) are dated 12:23Z, before it, so this is not a post-merge change; the gate does not recognise the lane's disposition (the same difference as on PLAN-CL-74). The leaf explains it from
the code: the *staged-path union* finding is fixed and tested; the *bounded facts / operator route reason* finding was **declined with no change in code, ADR or document**, so "handled" rests on a PR reply only (below). Sonar: the landing says 0
open at `0889e6af0` (gate OK, new coverage 94.7%); the read is `undecidable` (merged PR), `analysis_revision` `0889e6af0`, the lane's revision: **not re-verified**.

Analysis: one read-only level-3 leaf over the merge (no build), then the orchestrator re-read the three findings that carry weight at the merge commit (the symlink-root gap, the bounded facts, the ADR sentence) and the merge facts.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 matcher knows every family | shipped-as-specified, one gap | `ProtectedPaths` with `MatchInputs`, `HarnessIntegrationTable`, `AdmittedServerFile`; every family and path of `PM-WATCH-PHASE-131` matched and the controls (`.github/ISSUE_TEMPLATE`, `docs/vscode-tasks.md`, `CLAUDE.md`, `AGENTS.md`) not, by tests that fail when a family is removed or a broad glob is added (leaf); the golden copy equals the source (leaf diffed it against pm-mcp-clients `49b0029d`); the pin test can fail on a compiled-table drift but cannot see drift in the real table (the F-10 design); ADR `core-store/124` (the renumbering from 123 holds) and the amended `071`; `core-store.adoc` rewritten. The path equal to a protected directory is not matched (below) |
| D2 footprint check holds a protected change | shipped-as-specified, owed parts named | `ProtectedPaths` has a production caller (`GitStageAndCommitPrimitive.execute` builds the inputs, `FootprintBoundary.check` matches, and the check runs before staging so nothing is staged on a breach); touched path held, accepted diff passes, later different change raises again, epic/workspace controls pass (a non-PLAN scope skips the check, F-2), hooks directory plus admitted file, staged-path union fail-closed: each test can fail (leaf mutation reads). The hypothesis "acceptance is kept with the pending condition" was refuted by the lane with `file:line` evidence; keeping accepted diffs is owed to `plan-marshall-mcp` |

Surface delta: 23 realized paths, 26 declared entries, 6 undeclared (ADR `core-store/071` and `124`, provider ADR `014`, `job-runtime.adoc` for the `PM-WATCH-JOB-48` half, and two provider test files), 9 declared and not touched (`NNN-` placeholders, the
`.marshall/sanity/<check>.json` pattern, read-only premises, and `GitStageAndCommitPrimitiveDeclarationsTest`, which the merge does not modify — see below). Nothing unexplained. The three JGit test classes the lane excluded as environment failures are not named in the landing and, by the signing-test pattern of earlier landings, are not this plan's surface (not shown by reading).

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 23 files, two deliverables.
- **Verdict:** layer 1 clean; layer 2 findings (1 landing claim refuted, 1 ADR overclaim, test gaps); layer 3 findings (1 major, minors); 0 blockers.

### Layer 1 — Specified

Clean. The `phase-workflows` paragraph lists `.marshall/**` (the sanity file excepted), the harness-table configurations, forge CI, editor files, hook files and the `core.hooksPath` directory; `CLAUDE.md` and `AGENTS.md` stay unprotected; matching ignores case and applies
NFC. The spec's "pinned wrapper file" under `.marshall/**` is served by the pinned-files check of `FootprintBoundary`, not by the matcher. Before the merge `FootprintBoundary.check` had no caller of `ProtectedPaths`.

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| ADR `core-store/124` Consequences (line 66, re-read): "until re-pinned the pin test fails, never silently accepting a different table". The pin compares the compiled table with a committed copy; a change in pm-mcp-clients fails nothing here until someone re-pins (owed to `PLAN-CL-01`). This is the CodeRabbit "harness-table drift" finding the lane declined, and the ADR states the opposite of what the design does | checked, **refutes (an overclaim)** — **placed** (CL-47 D6 (5)) |
| the bounded facts: the 50-name cut still applies to `protected_path_diffs`, and neither provider ADR 014 nor `provider-git-primitive.adoc` records the reason or that the operator route owes the complete set; the lane's "handled" is a PR reply only, which is why the gate reads 0 of 2 | checked, **refutes the landing's "handled"** — **placed** (CL-47 D6 (3)) |
| the test "a declared protected path still raises unless accepted" has no declaration input (the check takes none): it repeats the two tests beside it. The clause rests on the public-surface test and the check's signature | checked, minor (vacuous as a separate claim) — **placed** (CL-47 D6 (4)) |
| nothing tests an acceptance of another path with the same digest, several protected paths with one accepted, or more than 50 protected paths | checked, minor — **placed** (CL-47 D6 (4)) |
| the landing names `GitStageAndCommitPrimitiveDeclarationsTest` among the D2 tests that failed at base; the merge does not modify it (it inherits five stubs through the fixtures; no assertion on `kind` or `protected_path_diffs` lives there) | checked, **refutes (a thin claim)** — kept in the record |
| failing-at-base run ids; Sonar 0; coverage and integration runs; the `package-info`; assertion-message lengths (sampled in range) | not_shown_by_reading |

### Layer 3 — Correct

| Defect | File:line (re-read at the merge) | Effect | Severity |
|--------|----------------------------------|--------|----------|
| a path equal to a protected directory is not matched | `ProtectedPaths.java:217-228` (`underAnyDirectory` tests `startsWith(directory + "/")`; `PROTECTED_FILES` holds exact file names) | a plan commit that adds a symlink or file named `.claude`, `.github/workflows`, `.husky`, `.githooks`, `.devcontainer`, `.marshall` or the hooks directory itself passes the check, and the configuration lives at an unprotected target. No test covers a root entry. Whether a harness follows a symlinked `.claude` is not shown by reading | **major** — **placed** (CL-47 D6 (1)) |
| no lexical normalisation of the changed paths | `ProtectedPaths.java:177-179` (NFC and lower case only) | `./.github/workflows/ci.yml`, `.github//…`, `docs/../.github/…` and backslash forms are unprotected; the review's dot-segment fix covers only the hooks directory. Git does not emit such paths, so exploitability depends on the owed `CommitSite`; a later caller (CL-47) may pass worker-supplied paths | minor — **placed** (CL-47 D6 (2)) |
| the bounded facts can contradict the kind | `FootprintBoundary.java:127-130` (kind `PROTECTED_PATH`, then the 50 sorted names of the union) | with more than 50 boundary offenders sorting ahead, the facts say `protected_path` with an empty `protected_path_diffs`, and `Violated` accepts it | minor — **placed** (CL-47 D6 (3)) |
| an unresolvable hooks input (absolute value, `..` above the root, blank) protects nothing | `ProtectedPaths.java:245-275` | stated as intended in ADR 124; a gap only if the site hands in an absolute `core.hooksPath` inside the checkout; the `CommitSite` is owed outside | not shown by reading |
| rename, delete and mode change of a protected path | `CommitSite.java:138-145` | defined by what `changedPathDiffs` reports and whether the digest covers the mode; the interface gives no rule; the implementation is owed outside | not shown by reading |

Checked, no defect: admission of the sanity team file (path and content digest equal; a different content at the same path stays protected; a hooks directory of `.` protects even the admitted file), case folding and NFC (NFC first, then `toLowerCase(Locale.ROOT)`; acceptance keys by the exact string, so a differently cased accepted path fails closed), the staged-path union fix (a matched path with no digest is a breach with empty evidence; acceptance needs a digest), the scope rule, and the `Violated` invariants.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components (`ProtectedPathInputs`, `Violated`), none below | conforms | leaf |
| Optional for absence; `@Nullable` components; `@UtilityClass`; no new dependency or pom change; EasyMock only; generators; no new `LogRecord`; developer docs and ADRs in the plan's PR | conforms | leaf |
| `package-info` with `@NullMarked`; assertion message lengths | not shown by reading | no new package; scan test in CI |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The `README` row for `commit-boundary` reads `done` for the repository's part only (the operator act, the `fix` task, the question text and the `CommitSite` are owed outside and named); the instruction-file column of the compiled table flattens the table's conditions (acceptable only if PLAN-CL-60
reads them elsewhere); the digest's definition (algorithm, rename, delete, mode change) is not defined anywhere here.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. Self-review three rounds, sub-agent re-dispatched. CI failed once on `quarkus-alignment` (Maven Central HTTP 429), rerun green. CodeRabbit required (quota-limited), five threads handled, two body findings
disposed in the PR; Sourcery refused (quota). The local pre-commit run excluded three JGit classes (host signing configuration).

## Routing and Merge Behavior

`review-gate`: see above (0 threads; 0 of 2 body findings handled; `merge_allowed` false after the merge). `pr_state: merged`, `merge_commit_sha: a9f1006a0…`.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1036`; `landing` `landings/PLAN-CL-53.md`; `plan_marshall_plan_id` `rb-cl-53-commit-boundary-protected-paths`
- [x] the symlink-root major and the minors placed in PLAN-CL-47 as D6 (now 6 deliverables)
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-47 (task diff record) carries D6. Owed outside (`plan-marshall-mcp`): the operator's `accept`/`refuse` act and route, the `fix` task, the question's unit text and the `CommitSite` implementation; the golden-copy re-pin on a table drift is owed to `PLAN-CL-01`'s register.
