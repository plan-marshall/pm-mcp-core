# Landing Analysis: PLAN-V2-281 — change-size capture writer (shipped: the one deliverable met; no blocker, no major in the code; the spec carried defects)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-08
pr: #810 (merge commit `0b1f524d`, squash, 2026-12-08)

> Landing record, written by the `analyze` verb on 2026-12-09 (thirty-seventh pass) from the lane's landing message
> `rb-v2-281-change-size-capture-writer-001` (`merge_state=merged`, `deliverables_done=1` of `1`; a lead, not a fact;
> `total_tokens` and `plugin_version` unknown), the merged change `0b1f524d` and one read-only three-layer leaf
> (`execution-context-level-3`). PR #810 was read as merged with that merge commit through the CI abstraction. The
> orchestrator re-read, at `origin/main` (`22de2da5`): `ChangeSize.java:115-142` (the `fromNumstat` loop: an empty or
> blank-only output falls through with `files = 0` and returns a `ChangeSize` with state-free zero totals, no exit code in
> the signature; `Math.addExact` at `:135,137,138`). The mutation runs and their log ids, the 14,519-test count, Sonar 0
> and the 98.0% coverage of the message were not re-read; no build, test or mutation was repeated. The harness is
> `opencode` (`deepseek-v4.1-flash/high`), `guard: none`. The runbook lane's evidence set (progress file, guard log) was
> not opened.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| 1 — the writer of the change-size capture | shipped-as-specified, graded on the size-writer acceptance only | `pm-workflow/.../finalize/ChangeSize.java` (`fromNumstat` 115-142, `unmeasured()` 147, `applyTo` 169-184); `ChangeSizeTest` (Parse, Update, GitFixture) and `ChangeSizeSchemaParityTest`; ADR `workflow-finalize/005` new, ADR `001` narrowed; developer guide and Traceability updated |

The change-map clauses that spec line 38 carries after "Beyond that:" were voided by the operator during the run (the
lane asked, narrative section 6, question 2); the writer is graded on the first sentence of line 38 and the Done-when at
line 42. `ChangeSizeSchemaParityTest` checks the writer against the schema's declarations member by member, not through a
JSON-Schema engine (none on the class path; operator decision 2026-11-08), and its Javadoc says so.

## Three-Layer Analysis

Read by one read-only leaf per landing. The orchestrator re-read the `checked` points listed in the header and the rest
stand as the leaf's own `checked` readings (unverified leads where not re-read): the leaf ran one `git grep` against the
project's file-operation rule, read-only, and relied on nothing from it.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (spec defects, one major); layer 2 findings (minors only); layer 3 findings (minors only).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major) | Spec line 38 carries PLAN-V2-78 Deliverable 1's change-map acceptance after "Beyond that:" and contradicts line 71 ("Not here: the map") and the Done-when at line 42; the deliverable could not be graded as written | checked | refutes | spec lines 36-42, 71 |
| L1-2 (minor) | Line 38 names `WorkflowStatusSchemaParityTest` for `references.schema.json`; that test reads `status.schema.json` and `waiver-request.schema.json` only; the clause's hedge ("or the parity test of the store the outline names") rescued it | checked | refutes | `WorkflowStatusSchemaParityTest.java` (SCHEMA constant) |
| L1-3 (minor) | The spec's First Instruction names standing rules r4 while the file carries r9 | not_shown_by_reading | none | spec line 19; the standing-rules file was not opened |
| L1-4 (info) | Deliverable numbering is carry-over residue from the PLAN-V2-78 cut ("Deliverable 9" vs "Deliverable 1") | checked | refutes | spec lines 36, 38, 42 |
| L1-5 (info) | The premise holds: the four members exist only in the schema, the specification and `UnreadSchemaFilesTest`; no code wrote them | checked | confirms | `13-leases-integrity-testing.adoc:69`, `UnreadSchemaFilesTest.java:76,182` |

The spec is archived with this landing, so nothing is corrected in it. PLAN-V2-78's own spec (staged) still owns the
change-map acceptance that line 38 copied; nothing here changes it.

**Layer 1 verdict:** findings — 1 major, 2 minor, 2 info (spec defects, none a code defect)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `ChangeSize.java:115-184` | `ChangeSizeTest$GitFixture` (compares with git's own `--shortstat -M`), `ChangeSizeSchemaParityTest.anUnmeasuredStateCarriesNoSize` | ADR `workflow-finalize/001`, `package-info.java`, ADR `005`: not in the Expected Surface, required by R06; the spec-listed `references.schema.json`, `WorkflowStatusSchemaParityTest`, `UnreadSchemaFilesTest`, `LogMessages.adoc` were not touched, consistently (no log record, the schema already carried the members) | checked |

Not shown by reading: the per-commit claims of the narrative (`96c72b46` and four more) and the failing mutation runs —
the squash collapsed the commits and the run logs were not re-read. The `renamed` unit case of `sumsAddedDeletedAndRenamed`
is a plain-path 0/0 line, not a rename form (minor; only the git fixture exercises a real rename).

**Layer 2 verdict:** findings — 1 minor, 1 not shown by reading

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ChangeSize.java:115-142` (re-read) | The caller passes the empty output of a failed or truncated `git diff --numstat` | `fromNumstat` returns `files = 0` as a measured size, the outcome the spec and ADR 005 forbid for an absent size; the API takes stdout only, no exit code, and the guard sits with the caller without being stated in the Javadoc or ADR | minor |
| L3-2 | `ChangeSize.java:135-138` (re-read) | The counts of one output sum past `Integer.MAX_VALUE` | `Math.addExact` throws `ArithmeticException`; the Javadoc lists only `NullPointerException` and `IllegalArgumentException` (a single oversized column becomes `NumberFormatException` then `IllegalArgumentException`) | minor |
| L3-3 | `ChangeSize.java:161,179-182` | A map already holding the size members in another order | `LinkedHashMap.put` on an existing key keeps the earlier position; the "in the schema's order" sentence of the Javadoc and ADR 005 holds only for absent keys; JSON member order carries no meaning | info |
| L3-4 | `ChangeSize.java:115` | `head` is an argument beside the diff | A caller that runs `git diff` and `git rev-parse HEAD` separately can pair a size with a later commit; a caller convention would close it | info |
| L3-5 | `ChangeSizeTest.java:367,379` | Random two-line texts in `gone.txt` and `added.txt` | If git's rename detection pairs them the fixture reports 4 files and the expected `5` fails; very low probability; needs `GIT_CONFIG_GLOBAL` (git 2.32+) | not shown by reading (a run) |

**Layer 3 not shown by reading:** L3-5 (flakiness) and every run claim. **Layer 3 verdict:** findings — 2 minor, 2 info, 1 not shown by reading; no blocker, no major.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md | `package-info` with `@NullMarked`, documented public types, Optional/`@Nullable`, `@Builder` on a four-component record, no generic catch, logging, dependency rules, JUnit 5 only, assertion messages 20-60 characters, developer docs and one ADR in the plan's PR | conforms |
| CLAUDE.md | Test data from `cui-test-generator`; a literal stays only where it is the contract and the test says so | deviates (minor): the size values in `ChangeSizeTest.java:209,238,267,279,310` and the parity test are free literals not marked as contracts |
| Spec R09 | Standing-rules revision named in the spec matches the file | not shown by reading |

## Metrics and Anomalies

The lane ran 16 routed builds, all `in_process_fallback` (the build daemon was unreachable the whole run); four full
`verify` runs; Sonar 0 open new-code issues and quality gate OK by the message (not re-read). CodeRabbit raised one Major
(a git fixture under a global `commit.gpgSign=true`), fixed and resolved; Sourcery refused on quota until 2026-12-21. One
shell violation by the lane (a `cp` between two `ci-bodies` slots; no repository file). The self-review ended
`budget-exhausted` at the operator's word ("Proceed to the PR").

## Routing and Reconciliation

- Row `PLAN-V2-281`: `running` to `shipped`; `pr` #810; `landing` `landings/PLAN-V2-281.md`; `plan_marshall_plan_id` `v2-281-change-size-capture-writer` (the sender's lane name).
- Residue the lane names: the writer has no production caller until the assembly runs the numstat job and hands the output over (owed outside this repository); no clean adoc-validate artifact exists.
- Follow-ups: none is a spec. L3-1 to L3-4 stay in this record (minors and infos).
- No collision with the other three plans of the round (the largest declared overlap was one file).
