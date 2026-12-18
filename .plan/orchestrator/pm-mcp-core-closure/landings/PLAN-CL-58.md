# PLAN-CL-58 landing — security calibration: the caps, the threat model, the history, the removed guards, the re-disposition

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1060

PR #1060, merge commit `f484f031f` (squash through the merge queue, 2026-12-18T11:01:29Z). Lane plan id: `rb-cl-58-security-calibration`. Five deliverables; the lane reports D1 to D4 met and D5 "not fully met as written" (`deliverables_done=4` of 5). Self-review `clear` at `2f95ce169`. Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed` true, reason `all_handled`: matches the landing. Sonar: the landing says 0 open at head `18c9df16f`; the read is `undecidable` (merged PR), `analysis_revision` `18c9df16f`, the lane's revision: **not re-verified**. The message was `complete: false` (`total_tokens`, `plugin_version`), the R09 recurrence. Surface: 32 realized paths, 34 declared, 9 undeclared, 6 declared and untouched (the leaf's count; the script's 11 counted read-only entries).

Analysis: one read-only level-3 leaf over the merge (no build, 55 reads), then the orchestrator re-read the evidence-level check, the blame handling, the fix-commit rule and searched `src/main` for a caller of `calibrate` at the merge commit.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 severity caps and evidence level | **shipped-as-specified in form; the filter has a hole** | the cap arithmetic is correct (`isLessSevere` is true when the candidate ordinal is greater, severities run blocker to info, so a cap only lowers; a missing `evidence.ref` records `reasoned`, the lowest level); the table is pinned row by row, a raising cap and the table order fail under mutation; `evidence_level` is a typed enum, so a case or whitespace variant is refused at parse time; but `effectiveEvidenceLevel` lifts the `reasoned` cap when `evidence.ref` equals **any** plan build job with a failing test (`SecurityCalibration.java:274`, re-read), and `PlanBuildJob` carries only a job id and failed test names, so a model can cite an unrelated red job and file a blocker or critical; nothing in `src/main` calls `calibrate` (a content search of `pm-core`, `pm-runtime` and `pm-workflow` found none); the "server sets severity at filing" clause is met by form |
| D2 threat-model facts | shipped-as-specified | four states (present, absent, unreadable, oversized); `threat_model_state` beside the verbatim `threat_model`; unreadable never reads as absent; the 1 MiB UTF-8 bound is on the public constructor (exactly 1 MiB present, plus one byte oversized, multibyte counted in bytes); the class reads no file, so a symlink read of the threat model is the owed adapter's |
| D3 security history | shipped-partial | the archive adapter is sound (plan-id grammar, non-plan entries skipped, no-follow on root and plan entries, an unreadable archive named and never "no history", window pinned: newest first, 20, remainder counted); the round-record half is always empty until PLAN-CL-41; the fix commit comes from the first round that carries a finding (`SecurityHistory.java:253`, re-read: `putIfAbsent`), so the history can name a round whose fix failed |
| D4 removed guards | **shipped-partial, inert in production** | files a blocking finding of type `security_guard_removed` with the earlier finding's severity; the blame revision is the plan's base commit and is pinned; the seam accepts only `FIX`; an unreadable blame answers `Unreadable`, which matches the spec ("left unchanged and reported") but files nothing; an empty blame, or one that does not cover a removed line, ends in `Unchanged` (`SecurityGuardRemoved.java:136-143`, re-read) so a broken adapter fails open; everything D4 files depends on round records that production does not yet produce (PLAN-CL-41); PM-WATCH-PHASE-121 deleted and 122 kept, as the spec allows where tests cover the guard |
| D5 re-disposition and the `claim_refuted` job check | shipped-as-specified, the Done-when conjunct not met for held rows | a sent finding takes a new reply and its resolution is re-derived; a bare re-disposition is refused naming the finding; the refuted-claim and rejected-resolution rules come before the recorded checks; `claim_refuted` refuses a job that ran before `createdAt` and a blank result; the two held rows the lane names held at base (the base diff shows both checks); **a third** (`rejectedResolutionRefusesOtherSubmissions`: only the message differs) and the cited-result half of `claimRefutedChecksExecutedAtAndCitedResult` also held at base, which the landing understates |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 32 files, five deliverables.
- **Verdict:** layer 1 holds; layer 2 findings (minors); layer 3 findings (1 major, minors); 0 blockers.

### Layer 1 — Specified

Every premise checked holds: the section "Security Audit Calibration" at `05-finalize-review-metrics-descriptor.adoc:412-441` matches the six shipped cap rows; `Finding.Security` carries `ingress`, `attackerPosition`, `privilegesRequired`, `evidenceLevel` and `capRule`; `FindingType.SECURITY_GUARD_REMOVED` exists; `PlanArchive` moves the whole plan directory to `archive/<plan_id>/`; `git.blame` exists, follows renames and answers a binary file as `BINARY_FILE` (the port here has only `Lines` and `Unreadable`, so the adapter must map it). Two spec statements outrun the repository: "the server resets `transmit_outcome` to pending and transmits again" (the seam only returns `Accepted(resolution, replyTransmittable)`; the reset and the write are an assembly caller's) and "a missing threat model means every component is taken as exposed" (task text, owed outside).

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| `test_reproduced` is lifted by any failing plan build job (`SecurityCalibration.java:274`, re-read); the data model has no field that binds the job to the weakness, so closing it needs a record-schema change or the filing caller's own check; the landing grades D1 "met" | checked, **refutes (major)** — **placed** (CL-96 D6(a)) |
| `calibrate` has no caller in `src/main`; the filing caller is not in the specification's own "owed outside" list, though the landing, the plan document and Traceability name it | checked, minor — **placed** (CL-96 D6(a), register row) |
| `everyCombinationYieldsTheLowest` builds its expected value with a loop that copies the production comparison: a regression guard that cannot catch an ordinal-direction error (the independent per-cap and "never raises" tests do) | checked, minor — kept here |
| the first fix commit wins in `SecurityHistory.fixCommits`; no test carries a finding in two rounds | checked, **refutes** — **placed** (CL-96 D6(c)) |
| the rules "a refuted claim and a rejected record refuse every submission but `claim_refuted`, transmitted or not" are pinned only for pending findings: a mutation that skips them when `transmitted` is true passes every test (`DispositionSeam.java:272`); the rejected rule is pinned by message text only | checked, **refutes** — **placed** (CL-96 D6(d)) |
| three held rows at base, not two, and the Done-when conjunct "each shown by a test that fails at the head of `main`" is not met for them | checked, an understated landing — **placed** (CL-96 D6(d), named held) |
| the `DirectoryIteratorException` and `readAttributes` branches of `ArchivedFindingsStoreReader` have no test although the landing says the adapter names "directory-iteration failure" | checked — **placed** (CL-96 D6(e)) |
| D4's inertness is reported under D3 (waiting round record) and not under D4 | checked, minor — **placed** (CL-96 D6(a)) |
| the cutoff of `claim_refuted` is `createdAt`, stricter than the spec's `raised_at_head`; disclosed in ADR `core-findings/006` | checked, a recorded deviation |
| failing-at-base run ids, held rows "pass at `cc0afeb53`", Sonar, CI | not_shown_by_reading |

### Layer 3 — Correct

Checked, no defect: no path traversal and no symlink follow at the archive root or a plan entry (no-follow reads, `symbolicLinksAreNotFollowed` pins both), a plan id comes from a directory-stream entry name so it carries no separator; no case or whitespace bypass of an enum; no unknown level read as the strongest; the seam is pure, so there is no audit-trail overwrite in the seam itself (the audit trail of a re-disposition and the reset of `transmit_outcome` are the assembly writer's).

| Defect | File:line (re-read at the merge) | Effect | Severity |
|--------|----------------------------------|--------|----------|
| a cited unrelated red job lifts the cap | `SecurityCalibration.java:274` | see Layer 2; a model escapes the `reasoned` cap and files a blocker or critical | **major** — **placed** (CL-96 D6(a)) |
| an empty or partial blame fails open | `SecurityGuardRemoved.java:136-143` | `commitByLine.get(removed.line())` is null, the loop continues and ends `Unchanged`, with no refusal and no `Unreadable` (`Unreadable` is the port's only error channel) | minor — **placed** (CL-96 D6(b)) |
| the first earlier fix wins, not the strongest | `SecurityGuardRemoved.java:145`, `:158` | when one fix commit carries several earlier findings of different severities, the filed finding takes whichever sorts first by plan id and finding id | minor — **placed** (CL-96 D6(b)) |
| a rename cannot be expressed | `SecurityGuardRemoved.java:92` | one `filePath` is both the blame path at the base commit and the finding path at head; a guard removed through a rename cannot be found, and a whole-file deletion files a finding on a path absent at head (the landing names the deletion case as owed, not the rename) | minor — **placed** (CL-96 D6(b)) |
| the history names the first round's commit | `SecurityHistory.java:253` | `putIfAbsent`; a finding carried by two rounds names the failing fix, or `unknown` when the first record has no commit while the later one has | minor — **placed** (CL-96 D6(c)) |
| a ledger file is read through a symlink without a size bound | `ArchivedFindingsStoreReader.java:138` | `Files.readAllBytes` follows a symlink at `findings.jsonl` and reads the file whole; the content must pass the strict codec and the unreadable list names only the plan id, so it is not an exfiltration channel; the archive is the project's own store | minor — **placed** (CL-96 D6(e)) |
| a whitespace-only change counts as a new reply | `DispositionSeam.java:260` | `hasNewReply` compares the exact string, so the bare-redisposition refusal is trivially sidestepped | info — **placed** (CL-96 D6(d)) |
| the threat-model reason and content are model-facing | `ThreatModelFacts` | the content is untrusted team text handed over verbatim by design, and a caller-supplied reason could carry a path | not shown by reading — kept here |

### Surface delta: undeclared files

Production: `finalize.pmwf` (the fixture) — a **real** change: the new bounds require `security_severity_caps` in the `phase-6-finalize` schema, so the assembly's shipped unit fails the bounds check until it declares the key (documented by the landing; a cross-repository ordering effect). The specification edit (the read-only section loses its watch link) follows the deletion of PM-WATCH-PHASE-121. Neutral: `ArchivedFindingsReaderTest`, `SecurityHistoryRecordsTest`, `SecurityGuardRemovedRecordsTest`, `generated-builder-refusal-exceptions.txt` (two lines), ADRs `workflow-finalize/007`, `workflow-finalize/008`, `workflow-verify/048`, `core-findings/006`. **ADR numbering:** the base `workflow-finalize/` holds two files numbered 006 (PLAN-CL-57's and PLAN-CL-52's); this PR took 007 and 008 and so did not collide again. The landing lists every one of these; none is unreported. Declared and untouched: `WorkflowGenerators.java` (the tests use `CoreGenerators`), `doc/plans/README.adoc` (an append the spec asked for and nothing appended), the two log-message listings (no `LogRecord` added) and two read-only specification files, as expected.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components, `Optional` as a return only, `@UtilityClass`, `@NullMarked` package-info, no new package | conforms | `SecurityGuardRemoved.Candidate` (4) and `SecurityHistory.Entry` (5) carry `@Builder` and are listed in the refusal-exceptions file |
| generators; a literal only as the contract | conforms | test data from `CoreGenerators`; ids, SHAs and cap tokens are commented contract literals |
| no new hand-written double | conforms | EasyMock for the ports |
| no hand-written equals; no `LogRecord`; no pom change; no shim | conforms | records only; no logging added |
| ADR next free number (R11) | conforms | 007, 008, 048, `core-findings/006` |
| assertion messages of 20 to 60 characters | not shown by reading | the scanner guards each module |
| swallowed I/O exceptions lose their cause | minor | only the name is kept (diagnosability, not a rule breach) |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The regression-guard oracle of `everyCombinationYieldsTheLowest`, the `createdAt` cutoff (a recorded deviation), the unvalidated reason string of `ThreatModelFacts`, an empty present threat model rendering `threat_model: ""` with state `present` (the state fact distinguishes it), the unpinned loosening of a project cap by design, and the lost cause of swallowed I/O exceptions.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. Self-review `clear`; merge-group run `50281578729` success; Sonar 0 at the lane's revision (not re-verified). The lane's failing-run claims were not verified.

## Routing and Merge Behavior

`review-gate`: 0 threads, 0 body findings, `merge_allowed` true. `pr_state: merged`, `merge_commit_sha: f484f031f8d984370b4bdbb15d046c3dfe03097c`.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1060`; `landing` `landings/PLAN-CL-58.md`; `plan_marshall_plan_id` `rb-cl-58-security-calibration`
- [x] the major, the fail-open blame, the held-row understatement and the test gaps placed in the staged plan PLAN-CL-96 as deliverable 6 (the WS-09 finalize leftover plan that already lists `workflow/finalize/` and `core/findings/`; a similar location, so the cap of 8 applies: 6 deliverables)
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-41 (remediation units, with an outside wait) writes the round records that D3 and D4 read; until it lands the removed-guard check cannot file. Owed outside (`plan-marshall-mcp`): the filing caller of `SecurityCalibration.calibrate`, the blame adapter, the threat-model reader, the shipped `finalize.pmwf` declaration of `security_severity_caps`, the transmit reset and the re-disposition writer.
