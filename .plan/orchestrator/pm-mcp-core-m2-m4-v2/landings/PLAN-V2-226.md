# Landing Analysis: PLAN-V2-226 — The closeout of PLAN-V2-193: the worker write set states the temp exception and follows a symlinked layout

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #707 (merge commit `de590ba588f700e7a78d8e2ac95ef0613aaed827`, 2026-12-03)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-226-worker-write-set-closeout-of-193-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — every passage that gave the system temp to every job or write set carries its exception; ADR dates `2026-11-29` | shipped-as-modified (two sweep hits outside the surface corrected; three sentences of the same class missed) | ADR `runtime-job/020`:42-54, ADR 014 amendment `:38-41`, watch `job-runtime.adoc` `:228,:357,:422`, `02-confinement-and-environment.adoc` `:18,:20,:220`, `runtime-job.adoc` `:345,:366-375` say one thing and agree with `JobConfinementComposer.java:205-210,376-380`; the ADR dates equal #653's merge date per `doc/adr/template.adoc`; missed: `05-primitives.adoc:81`, `state-catalogue/01-conventions-generic-conditions.adoc:240`, `implementation-watch/phase-workflows.adoc:225` |
| D2 — the project root reached through a symlink: the worker omits the temp, a writer's `TMPDIR` is the project temp | shipped-as-specified, plus an unplanned `write_paths` containment filter (not in the spec's D2, Done-when or surface; it fits the Objective) | `JobConfinementComposer.java:311-327,344-362,376-380`; tests `JobConfinementComposerTest` ~`:441-573`, `JobEnvironmentComposerTest` ~`:275-335` |
| D3 — the tests that guard nothing or are dead | shipped-as-specified | `GitStageAndCommitPrimitiveTest.java:107-123` (can fail: `mainCheckoutBreaches` → `List.of()` sends the commit to the strict mock); `FootprintBoundaryTest.java:97-115` (no coverage lost); `WorkerStartRecordsTest.java:84-97` (both arms, a distinct path); no definition of `workerStartWithoutPlanWorktree` remains under `pm-runtime/src` |

Files outside the Expected Surface: `06-reusable-sub-workflows.adoc:276` and ADR `runtime-job/014` (sweep hits of the same false sentence, justified); `WorkflowValidator.java`, `RoleKeywordsSpecificationParityTest`, `OnboardRunSchemaParityTest`, `ConfigKeyRegistryTest` (gate rewrites, committed separately before the squash; `WorkflowValidator.java:1447` only splits `{        for (` onto two lines).

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), and the orchestrator re-read every point recorded below at its `file:line` (listed under Layer 3 and Layer 2). By reading: no build, no test run, no write.

- **Dispatch:** one read-only leaf per landing — reason: the merged composer, its six new tests and the sweep over the repository are the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (2); layer 2 findings (3); layer 3 findings (minor only; no defect that opens a write).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The spec's own sweep list was incomplete: three sentences of the corrected class were not in it | checked | refutes | `05-primitives.adoc:81` ("holds only its plan worktree and `.marshall/local/temp/`"), `state-catalogue/01-conventions-generic-conditions.adoc:240` ("Under confinement a worker cannot write the main checkout"), `implementation-watch/phase-workflows.adoc:225` |
| L1-2 | D2 did not name the `write_paths` containment filter the implementation changed; the protected-tree checks were "only a lead" | checked | confirms | `JobConfinementComposer.java:260-300,311-327` |
| L1-3 | ADR dates `2026-11-29` are correct per the template (the merge date of #653) | checked | confirms | `doc/adr/template.adoc`; `runtime-job/020:10`, `provider-git-primitive/012:10` |

**Layer 1 verdict:** findings — 2

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | the ADRs, watch, specification and guide above | none (documents) | the lane's "a repeat of the sweep finds no sentence" holds only for the patterns it listed: three sentences remain (named above) | checked (refutes the claim) |
| D2 | `JobConfinementComposer.java:344-362,376-380` (`projectUnderSystemTemp` reads the normalized and the real-path comparison) | `workerOmitsTempWhenRootIsReachedThroughASymlink`, `workerOmitsTempWhenSystemTempIsASymlink`, `writerOfLinkedRootUsesProjectTemp`, `writerOfLinkedSystemTempUsesProjectTemp`, `writerDropsEntryReachingTheLinkedRoot`, `nonWriterDropsEntriesReachingTheLinkedRoot`, `nonWriterDropsMissingEntryBelowALink` each fail at the base by reading; `buildJobKeepsSystemTempInSymlinkedLayouts` pins the kinds the rule never touched; all carry `@EnabledOnOs({LINUX, MAC})` over `@TempDir` | the `write_paths` filter (above) | checked; "8 failures at the unfixed base" is plausible (3 + 3 + 2) and not shown by reading as a run |
| D3 | as above | as above | none | checked |
| Lane narrative | — | — | "self-review: clear after three rounds" is `budget-exhausted` in the facts and four rounds in the message — consistent; the lane's `grep -n` once and `ls`/`tail` outside the root are its own rule breaks, recorded | checked |

**Layer 2 verdict:** findings — 3

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `JobConfinementComposer.java:311-327` against `:344-362` | a project root that does not exist yet and lies below a link into the system temp | `contains` resolves it through the longest existing ancestor (dropped from `write_paths`) while `projectUnderSystemTemp` falls back to the unresolved path, so the worker keeps the temp; theoretical (an enrolled root exists) | minor |
| L3-2 | `JobConfinementComposer.java:420-428` | a `write_paths` entry that is a symlink to the runtime base or `~/.plan-marshall` | `requireOutside` compares normalized paths and passes it; the Landlock rule then covers the base inode; the spec named it a lead only | minor |
| L3-3 | `JobConfinementComposer.java:235-238` against its `forJob` Javadoc | `forJob` with a probe kind | the Javadoc says a probe does not reach the method; the `case PROBE` branch exists and no caller reaches it (`SubprocessJobRunner.java:625,1031`) | minor |
| L3-4 | `SubprocessJobRunner.java:768-769` | `startProbe` | passes `List.of()` for the toolchain caches and harness writable paths; the specification (`02-confinement…:131`) and `forProbe`'s contract name both; the guide states the gap (`runtime-job.adoc:345`) but calls it "owed to the caller", which is this same module | minor (pre-existing lead) |
| L3-5 | `JobConfinementComposerTest` ~`:560-573`, ~`:490-515` | one missing segment; two names drawn from `words()` into one `@TempDir` | a reversed `addFirst` passes; a name collision fails nondeterministically (about 0.2 %) | minor |
| L3-6 | `JobConfinementComposer.java:91,276,378` | a writer starts with `TMPDIR` = `<root>/.marshall/local/temp` | nothing in a `src/main` tree of this repository creates the directory; the launcher skips an unopenable path; the guide and ADR 020 state it and name the assembly | minor (an assembly owner, E28) |

**Layer 3 not shown by reading:** the retarget of a link between compose and launch (non-actionable); the case-insensitive filesystem behaviour of `Path.startsWith` on macOS; the compiler's `failOnWarning` on the new `catch (IOException _)`.

**Layer 3 verdict:** findings — 6 (all minor)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no generic `Exception` in production code | conforms | `JobConfinementComposer.java:320,359` catch `IOException` only |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters; generators; no `Random`/`UUID` | conforms | 29 to 54 characters counted |
| CLAUDE.md § Code Standards | OS-specific behaviour with `@EnabledOnOs` | conforms | the symlink tests |
| CLAUDE.md § Code Standards | no AAA phase comments; no new fakes beyond ADR 026 | conforms | real symlinks over `@TempDir`, EasyMock |
| CLAUDE.md § Build | compiler `failOnWarning` | not_shown_by_reading | no build run |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none).
- Duration: the lane ran across 2026-12-02 and merged 2026-12-03; full `verify` 1298 s, pre-commit 1658 s.
- Anomalies: self-review reached its three-round limit and the operator extended it to a fourth round (`self-review: budget-exhausted`); CodeRabbit raised two majors (the symlinked root bypassing the `write_paths` filter, a declared-but-absent entry below a link), both fixed with failing controls.

## Routing and Merge Behavior

- Review: `coderabbit` reviewed three heads, three threads resolved; `sourcery` optional, quota-refused. Re-read: `runbook_lane review-gate --pr-number 707` answers `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, equal to the landing's numbers.
- CI/merge: merged through the merge queue as `de590ba5` (`pr view` `state: merged`).
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=707` (issues 0, hotspots 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `707`; `landing` `landings/PLAN-V2-226.md`; `plan_marshall_plan_id` `v2-226-worker-write-set-closeout-of-193`
- [x] epic.md narrative reconciled; owner-register E28 already names the owner (the assembly creates the writer's temp directory); no new row
- [x] the minor findings staged as PLAN-V2-247 (one ask at refine: the probe's lists)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- The three residual sentences, the helper disagreement, the dead `PROBE` branch, `requireOutside`, the two cells and the probe lists: PLAN-V2-247.
- `.marshall/local/temp` creation: owner-register E28 (assembly).
