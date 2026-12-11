# Landing Analysis: PLAN-V2-192 — The change-ledger build row records what the gate derives from, and the freshness reconcile stamp goes

epic: pm-mcp-core-m2-m4-v2
workstream: WS-07
pr: #745 (merge commit `3a5bfefe861ef6b166f89cafc867625c5b20ccb0`, base `main`)

> Landing record for one shipped plan (runbook lane, sender `rb-v2-192-change-ledger-build-row-and-freshness-reconcile`, message `…-001`, harness opencode, model `deepseek-v4.1-flash/high`, one model throughout). Analyzed 2026-12-04, sixty-fourth run, eighteenth pass.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 — the build row: schema, record, codec, exact-match parity | shipped-as-specified | `change-ledger-record.schema.json` drops `criterion` and `red_tests` and adds `head`, `dirty_paths`, `test_files[{path, diff_digest}]`, `failed_tests`; `ChangeLedgerRecord.java:57-62,403-406` (builder, `head` is SHA-1 checked), `ChangeLedgerCodec.java:129-147` (write) and `:246-249,273-278` (read); `ChangeLedgerSchemaParityTest.java:64-91` `recordMembers`, `commitRowMembers`, `buildRowMembers` assert an empty difference set. The wire names are written at `04-epic-and-change-ledger.adoc:156`. |
| 2 — `FreshnessReconcile` goes | shipped-as-specified | `FreshnessReconcile.java` and `FreshnessReconcileTest.java` deleted; `WorkflowStatus`, `WorkflowStatusCodec`, `package-info.java`, `status.schema.json` and the three tests edited; `WorkflowStatusCodecTest.java:368-371` is the negative control (a stored status carrying `freshness_reconcile` is refused as `undeclared field 'freshness_reconcile'`). `git grep -i freshness_?reconcile` over the merged tree finds it only in ADR 089 (history), the new ADR 093, `core-store.adoc:2799,2804` (supersession notes) and the negative-control tests. |
| 3 — documentation and the ADRs | shipped-modified | ADR core-store/093 is new and supersedes 089, 088 gains one adjusting sentence, `core-store.adoc` drops the Freshness Reconcile section, `provider-git-primitive.adoc` drops the stamp. Not done: the `ChangeLedgerRecord` entry of `core-store.adoc:1309-1321` does not name the four members, and `doc/Traceability.adoc:938-944` still lists ADR 089 and not ADR 093 (L2-3, L3-3). |

Done-when, clause by clause: build row reads back equal (met, `ChangeLedgerTest.buildRowDerivedFacts`); refusal of `criterion`, `red_tests` and `freshness_reconcile` named (met; the status half is the red, the row half a regression pin because the strict codec already refused undeclared fields — the lane says so itself); exact member match (met); other kinds unchanged (met by reading, `ChangeLedgerTest` `roundTrip`, `baselineRedRow`, `taskDiffRow`, `unavailable`). The `fails at e451ed04` evidence is `mutation-after`: the base worktree answered `executor_in_worktree: absent`, which the lane reports (the same fault PLAN-V2-150's lane reports at its two base shas).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing (`execution-context-level-3`, resolved on `orchestrator.analyze` from `plan.effort`) — reason: reading the merged code against a 24-file diff is the depth the Dispatch Decision Rule reserves for a leaf, and the leaf's context stays apart from the PLAN-V2-150 observation drained in the same pass. The leaf wrote nothing. The orchestrator re-read every point recorded below as re-read at `main` HEAD `3a5bfefe8`: `ChangeLedgerRecord.java:20-40,355-410`, `ChangeLedgerCodec.java:80-90,125-150,365-375`, the schema `:12-30`, `04-epic-and-change-ledger.adoc:154-158` before and after the merge, `Traceability.adoc:938-946`, `core-store.adoc:1305-1325`, `WorkflowStatusCodecTest.java:365-372`, `ChangeLedgerSchemaParityTest.java:60-105`, `ChangeLedgerTest.java:355-385`, the diffstat. Points the leaf reported that were not re-read are marked "leaf-reported".
- **Verdict:** layer 1 clean (one wording note); layer 2 findings — 3 minor; layer 3 findings — 4 minor, no blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | `criterion` and `red_tests` were in the schema, not in the record, and pinned file-only by the parity test | checked | confirms | `git show f7f1bd8d5:` schema `:81-97`, `ChangeLedgerRecord`, `ChangeLedgerSchemaParityTest` (leaf-reported at the parent; the merged tree has neither member) |
| L1-2 | `freshness_reconcile` occurs only in the files the record lists (as rescoped by the re-ground records) | checked | confirms | residue grep above, re-read |
| L1-3 | the specification names `head` only; the other three names are fixed by the outline | checked | confirms | `04-epic-and-change-ledger.adoc:156` before: `head` only; after: `head`, `dirty_paths`, `test_files`, `diff_digest`, `failed_tests` (re-read). The leaf marked this `refutes` against the landing's wording "absent before"; the spec's own premise says "names `head` only", which is true, so no spec claim is refuted. |
| L1-4 | no `kind == build` conditional is needed | checked | confirms | schema `:14-27` `allOf` holds the `worktree_sha=unavailable` rule and the `kind=commit` rule only (re-read) |

No claim settled here differs from the verdict Step 2b/cleanup already carries (`corroborated`, `contradicted` rescoped, `corroborated`, `contradicted` rescoped), and the spec moves to `plans/archive/` in the same pass, so no `corpus set-verdict` call is made.

**Layer 1 verdict:** clean — 4 points, all confirm.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `ChangeLedgerCodec.java:129-147,246-249,273-278`; `ChangeLedgerRecord.java:403-406` | `ChangeLedgerTest.buildRowDerivedFacts` (leaf-reported), `ChangeLedgerSchemaParityTest.buildRowMembers` (`:84-91`, re-read), `DeletedMemberRefusalTest` (leaf-reported) | claim "blank-path / schema divergence fixed": not borne out as a check — `TestFile` only `requireNonNull`s the path (`ChangeLedgerRecord.java:368`, re-read), the schema has no `minLength`, no test names a blank path; the two agree by both accepting blank (L2-1) | checked |
| 2 | `WorkflowStatusCodec.java` (member dropped from `MEMBERS` and `TYPED_MEMBERS`, leaf-reported) | `WorkflowStatusCodecTest.java:368-371` (re-read) | "the written status carries none" has no explicit assertion, only the byte-for-byte write of fixtures that no longer hold the member (L2-2, leaf-reported) | checked |
| 3 | ADR 093, `core-store.adoc`, `provider-git-primitive.adoc` | — | `doc/Traceability.adoc:938-944` lists ADR 089 and not 093, and nothing records the new members or their tests: "Traceability updated" holds for removals only (L2-3, re-read) | checked |

The only diff entry outside the Expected Surface and the deliverables is `WorkflowStatusInstanceVersionTest.java` (constructor arity, one argument removed), which the lane names as mechanically forced; the diffstat (24 files) has no other. `ChangeLedgerCodec.TEST_FILE_REQUIRED` is pinned against the schema by `ChangeLedgerSchemaParityTest.testFileRequiredMembers` (`:94-101`, re-read) — a second copy of the list that a test pins, not a derivation.

**Layer 2 not shown by reading:** the commit ids `55d0e2a9`, `5607138`, `0f3defe7`, the 13,723-test `verify`, the coverage and integration runs and the Sonar zero — a squash commit cannot show them.

**Layer 2 verdict:** findings — 3 minor.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ChangeLedgerRecord.java:403-406` (re-read) | a `commit` or `job` row built with `head` set | accepted by record, codec and schema although the schema descriptions call the members build-only; ADR 093 accepts it | minor |
| L3-2 | `ChangeLedgerRecord.java:368,403-406`, schema (re-read) | two `test_files` rows for one path with different digests, an empty-string path, a duplicate in `dirty_paths` or `failed_tests` | accepted (no `uniqueItems`, no `minLength`), so a fix-proof lookup by test-file identity sees an ambiguous or empty identity | minor |
| L3-3 | `ChangeLedgerRecord.java:25-26`, `core-store.adoc:1309-1321` (re-read) | reading the class Javadoc or the guide | the Javadoc still says a build row "names the gate it proves and its outcome"; neither document names `head`, `dirty_paths`, `test_files`, `failed_tests` or the refusal of a malformed `head` or digest | minor |
| L3-4 | `ChangeLedgerSchemaParityTest.java:64-105` (re-read) | a divergence in the nested `test_files` properties or in the `head` / `diff_digest` patterns | the exact match compares top-level members and the required list only, so it would pass; the build row is written with empty lists | minor |

No defect in the round trip: write and read are symmetric for the four members, a null array member is refused as `must be an array`, test-file errors name `test_files[i].path` or `diff_digest`, and the codec catches only `IOException`, `IllegalArgumentException` and `ArithmeticException` (leaf-reported at `ChangeLedgerCodec.java:153,294,370,384`; the `:370` catch re-read). The read path is tolerant of absent new members (they are not in `requireFields`), which keeps every other kind reading unchanged: an old build row reads as a build without facts. That is not a shim, but it means an old row cannot be told from a row written without facts (info, leaf-reported).

**Layer 3 not shown by reading:** whether `verify -Pcoverage` still meets 80 % over the added codec arms — the leaf found `readTestFile`'s malformed-digest arm (through the codec's `IllegalArgumentException` catch, `ChangeLedgerCodec.java:370`) and a non-object or non-string path not exercised through the codec (`ChangeLedgerTest.java:365-385` tests the missing digest and the undeclared member, re-read); a run would show the coverage.

**Layer 3 verdict:** findings — 4 minor.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | every assertion carries a 20-60 character message | conforms | sampled at `ChangeLedgerSchemaParityTest.java:64-101` (re-read), `ChangeLedgerTest.java:355-385` (re-read) |
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | conforms | `ChangeLedgerRecord.java:57`; `TestFile` has two components and keeps its constructor (`:361`, re-read) |
| CLAUDE.md § Code Standards | `@NullMarked`, public types documented, `Optional` only as a return | conforms | leaf-reported (`package-info.java`, `ChangeLedgerRecord.java:62`, `ChangeLedgerCodec.java:273`) |
| CLAUDE.md § Code Standards | no generic `Exception` caught or thrown | conforms | catch clauses listed above |
| CLAUDE.md § Code Standards | JUnit 5 only, no Mockito, no AAA comments, no new LogRecord | conforms | leaf-reported; the diff adds no log statement |
| CLAUDE.md § Code Standards | test data from generators, a literal only where it is the contract | not_shown_by_reading | paths and failed-test identities are generated (`ChangeLedgerTest.java:370`, re-read); digests, `head` and dirty paths are literals (`"c".repeat(64)`, …), plausibly wire-format fixtures — a reviewer's judgement |
| CLAUDE.md § Dependencies | no dependency or plugin | conforms | no `pom.xml` in the diffstat (re-read) |
| CLAUDE.md § Module Documentation | an ADR per decision, the developer documentation updated | deviates | ADR 093 and the `core-store.adoc` edits exist; the `ChangeLedgerRecord` entry and Traceability were not extended (L3-3, L2-3) |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; recorded as unobserved, not as zero). The landing is `complete: false` at `total_tokens` and `plugin_version` only (`inbox landing-check`).
- Duration: the message carries none.
- Anomalies: the `executor_in_worktree: absent` answer at the base sha `e451ed04` (the lane's base-sha evidence became `mutation-after`); the lane's shell reads (`ls`, `grep`) before its file-tool discipline; one stray `noop` message to the self-review sub-agent; the `guard` is `none on this harness (unenforced)`. R19 surface delta: `WorkflowStatusInstanceVersionTest.java`, mechanical.

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed on record after one rate-limit reset, 2 minor findings handled; `sourcery` (optional) re-reviewed each head. The landing's 18 threads are all resolved. Re-read: `runbook_lane review-gate --pr-number 745` at 2026-12-04 (this pass) answers `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`, `merge_allowed: true`, `reason: all_handled` — equal to the landing's three numbers, no difference to classify. `review_body_findings_handled` is a count of 0 on both sides, so there is nothing to re-verify against the progress file.
- CI/merge: `ci pr view --pr-number 745` reads `state: merged` and `merge_commit_sha: 3a5bfefe861ef6b166f89cafc867625c5b20ccb0`, the head of `origin/main` fetched this pass; the landing says `merge_state=merged`.
- Sonar: the landing says `sonar_open_new_issues=0` and `step.sonar-roundtrip.open_issue_rules=none`; five `java:S5778` smells were fixed with scoped suppressions. Not re-read in this pass (the Sonar read is the lane's `sonar_open_new_issues`; the landing's number stands as a claim of the lane, uncontradicted).
- Surface collision: none reported by the landing and none observed here; the file overlap with PLAN-V2-150 (running, #747) was not measured against #747's diff in this pass (its diff is not read; the gate's declared-surface comparison stands).

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-V2-192 --status shipped`
- [x] row `pr` stamped — `#745`
- [x] row `landing` stamped — `landings/PLAN-V2-192.md`
- [x] row `plan_marshall_plan_id` stamped — `v2-192-change-ledger-build-row-and-freshness-reconcile` (from the sender `rb-…`)
- [x] residue L2-1, L2-3, L3-1 to L3-4 (7 minors, no major): appended to PLAN-V2-55 as its sixth deliverable, which rebases on this plan and extends the same record, codec and parity test (see `epic.md` § Decisions)
- [x] PLAN-V2-150's `failing_again` data path is no longer blocked: the failed-test identities of a build row exist on `main` (the writer is still not built, owner `build-parsers-and-gate-honesty`), recorded as a note on PLAN-V2-150
- [x] landing `complete: false` at `total_tokens`, `plugin_version`: Open Defect fold in `epic.md`
