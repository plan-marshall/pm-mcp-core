# Landing Analysis: PLAN-CL-36 — The decision calibration record, its digest and its store

epic: pm-mcp-core-closure
workstream: WS-06
pr: #869 (merge commit `c0a416139`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message `rb-cl-36-decision-calibration-record-001.md`
> (revision 1 — the lane amended its first, open-PR message once the PR merged) after the claims were checked against git,
> the CI abstraction and the merged files. `landing-check`: `complete: false` — `total_tokens` and `plugin_version` are
> `unknown` in the lane's facts, so those two figures are not measured here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| Re-read at the head of `main` | shipped-as-specified | the lane re-read at `cd9537259` and names the unchanged files and the reused `DecisionKind` |
| D1 — the record and its strict codec | shipped-modified | `DecisionCalibrationRecord` (`@Builder` on the three records of four or more components), `DecisionCalibrationRecordCodec` (strict read and write, refusals naming the file), `DecisionCalibrationRecordGenerator` registered in `CoreGenerators`. **Deviation:** the spec says the codec "writes the schema's members in its order"; the codec writes through `CanonicalJson.write` (`DecisionCalibrationRecordCodec.java:119`), which sorts members, so the schema order is not the output order (L2-1). The lane reports D1 met without saying so. |
| D2 — the declaration digest | shipped-modified | `DeclarationDigest.of(record)` and `of(decisionKind, roles, score)`; SHA-256 over `CanonicalJson` bytes as 64 bare hex digits. The spec's "equals `declaration_digest`, and a record is valid only while the three stay unchanged" has no owner in this plan (L1-2, L3-1). |
| D3 — the project-set store | shipped-modified | `DecisionCalibrationStore`: atomic write under the lock, lookup by digest, a file whose name is not its record's digest is refused (`named`, `:112`). Two of its tests do not exercise what their names say (L2-3). |
| D4 — the parity test and the two corrections | shipped-as-specified | `DecisionCalibrationRecordSchemaParityTest`; ADR 018 and the developer guide corrected; `UnreadSchemaFilesTest` moves one entry from codec-less to codec-backed. |
| No claim that outruns the evidence | shipped-as-specified | the run, the validity and the shipped set are stated owed to `PLAN-CL-38`; the spec and the lane word the failing-run lines as met by form |

Surface delta (`landing-check`, declared 23 / realized 20, `expansion_detected`): three added paths — ADR
`doc/adr/018-placement-of-schema-files-without-a-codec-of-their-own.adoc` (not declared; the lane's round-1 correction of
"no codec" and D4's codec-less listing explain it) and the two `core-role` ADRs 010 and 011 (the spec's `NNN`
placeholders, filled as R11 requires). The six declared-but-untouched paths are the two `NNN` placeholder entries,
`CanonicalJson.java`, `RoleDigests.java`, `JudgeCheckStore.java` (read as models) and the shipped schema file, which stays
byte-stable as the spec requires.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, target resolved from `orchestrator.analyze`), by reading only:
no build, no test run, no write. The orchestrator re-read at `c0a416139`: `DecisionCalibrationStore.java:80-92` and
`:112`, `DecisionCalibrationRecord.java:64-80`, `DecisionCalibrationRecordCodec.java:119`,
`DecisionCalibrationStoreTest.java:90-128`, the assertion shapes of `DeclarationDigestTest`, and the two spec phrases at
D1(b) and D2. Points not re-read are unverified leads. The 7,175 to 7,196 test counts, the coverage, Sonar and CI figures
and the base-run log are the lane's, `not_shown_by_reading`.

- **Verdict:** layer 1 — 2 minor; layer 2 — 4 minor, 3 info; layer 3 — 3 minor, 3 info (one `not_shown_by_reading`).
  No blocker, no major.

### Layer 1 — Specified

- **L1-1 (minor, checked by the leaf, `CanonicalJson` ordering not re-read):** D1(b) says the codec "writes the schema's
  members in its order" and is "modelled on `JudgeCheck…`"; both sibling codecs write through `CanonicalJson.write`, which
  orders members alphabetically. The order requirement cannot be met under the spec's own model and was never reconciled.
- **L1-2 (minor, checked):** D2 states the digest "equals `declaration_digest`, and a record is valid only while the three
  stay unchanged". No deliverable binds the stored member to the digest function, and D3 checks only that the file name
  equals the member. The validity half is `PLAN-CL-38`'s, but the spec does not say the equality half is deferred too.

### Layer 2 — Implemented

- **L2-1 (minor, checked):** the schema-order clause is not met and not tested (the parity test compares member sets, the
  codec test locates members by sorted text); the landing says D1 is met (L1-1).
- **L2-2 (minor, checked by the leaf):** every `DeclarationDigestTest` case is relational — equality and inequality
  between digests, and a shape check; no known-answer vector pins the canonical input. Renaming a key in
  `DeclarationDigest.java:75-83` or dropping the object wrapper leaves all six tests green and changes every stored digest;
  ADR 010 calls the digest input "a contract of the package".
- **L2-3 (minor, checked):** `tornWriteLeavesTheOldRecord` stages a stray temporary file and asserts the old record is read;
  no write runs (`test:114-128`), so any implementation passes. The only test that makes a write fail,
  `writeFailureLeavesTheOldRecord`, is guarded by `assumeFalse(Files.isWritable(...))` (`:95`) and is skipped for a user
  who ignores directory permissions. The lane lists the torn-write behaviour as covered.
- **L2-4 (minor, checked by the leaf):** the codec refusal table covers top-level members only; no row refuses an unknown
  or missing member, a zero token total, a bad confidence or a bad pattern inside `declaration`, `roles`, `items` or
  `votes`. D1(c) says "each refusal".
- **L2-5 (info, checked):** the one file outside the declaration, ADR 018, is explained; the count "eight of the 26 files"
  matches the table's remaining rows.
- **L2-6 (info, checked by the leaf):** the lane's coderabbit-finding claims (`decimal()` overflow refusal, share
  normalisation, the `UnreadSchemaFilesTest` change) are borne out by the diff.
- **L2-7 (info):** the "formatter rewrite of a foreign file" the lane commits separately leaves no trace in the squash.

### Layer 3 — Correct

- **L3-1 (minor, checked):** `DecisionCalibrationStore.write` never compares `entry.declarationDigest()` with
  `DeclarationDigest.of(entry)` (`:80-92`), and neither the record constructor (`:64-80`, shape check only) nor the codec
  does. Input: a record whose `declaration_digest` is any 64-hex string unrelated to its kind, roles and score. Effect: it
  is stored at `<that digest>.json` and `lookup` returns it as the calibration of that declaration, because `named()`
  compares only the file name with the member. Correctness rests wholly on `PLAN-CL-37` and `PLAN-CL-38` recomputing the
  digest; neither the code nor the tests say so.
- **L3-2 (minor, checked by the leaf):** the record constructor does not tie `declaration.roles` to `roles[].role` or its
  order, while the digest covers `roles[]` and the score but not `declaration.roles`; two records with different
  `declaration.roles` and the same `roles[]` share one digest and one file. The schema leaves the invariant open.
- **L3-3 (minor, not shown by reading):** `decimal()` accepts any exponent that fits an `int`
  (for example `auto_share=1e-999999999`); the next write would build a string of about 10^9 characters in
  `CanonicalJson.decimal`. Whether Jackson accepts it and what the heap does is a run's question.
- **L3-4 (info):** `DeclarationDigest.of(decisionKind, roles, score)` validates nothing (empty or more than three roles, a
  zero score and duplicate roles all digest).
- **L3-5 (info):** item semantics are not enforced (`decided=false` with an `agreedOption`, `itemsGraded` unequal to
  `items.size()`, a vote whose role is not listed); the schema does not express them either.
- **L3-6 (info):** the SHA-256 to hex step now exists in three places, and the `CanonicalJson` Javadoc ("hold no decimal")
  is stale because the calibration record is the first stored document to write decimals through it.

### Conformance to the Project's Own Rules

The leaf reports 11 of 14 rules conforming (`@Builder` at four components, `@UtilityClass`, `Optional`, `@NullMarked`, no
dependency or schema change, assertion messages 20–60 characters, no AAA comments, generator registered, atomic write,
ADR and Traceability) and two deviations: test data (the digest and store tests use fixed literals without saying they are
contracts) and `junit-core` (relational digest assertions, the two store tests above). Coverage and Sonar are
`not_shown_by_reading`.

## Minors kept here (no deliverable)

All findings above stay in this record under the default plan profile. Three carry forward by name and owner:

- **L3-1 and L3-2** — the digest-to-content binding and the `declaration.roles` tie: `PLAN-CL-37` (records the digest) and
  `PLAN-CL-38` (validity) must recompute it; they should say so in their outlines.
- **L2-2** — a known-answer vector for the digest input; a plan that touches `DeclarationDigest` should add it.

## Metrics and Anomalies

- Lane harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2268`; `total_tokens` and
  `plugin_version` `unknown`.
- Review gate (`runbook_lane review-gate --pr-number 869`): 0 unresolved threads, 0 body findings, `merge_allowed: true`.
  Sonar: 0 open new-code issues after 24 fixed in `a46fb78f7`, quality gate `ok` per the lane (not re-read).
- 22 builds, all `in_process_fallback` (build daemon unreachable). One CI run failed once on `build / quarkus-alignment`
  with `HTTP 429` from Maven Central and passed on re-run.
- The lane recorded about 16 shell `grep` reads against the file-tool rule and says so; no write was made by them.

## Routing and Merge Behavior

PR #869 merged as `c0a416139` through the merge queue after `coderabbit`, rate-limited four times, finally reviewed the
head; `sourcery` was refused on quota and is optional. No operator question was asked. The first inbox message was filed
while the PR was open (`merge_state=open`) and was amended to revision 1 after the merge.

## Reconciliation Actions

- [x] queue row `PLAN-CL-36` → `shipped`; `pr` 869; `landing` `landings/PLAN-CL-36.md`;
  `plan_marshall_plan_id` `cl-36-decision-calibration-record`.
- [x] inbox message archived; row and spec archived with `archive-plan`.

## Follow-Ups

None staged. Open for the operator's word: whether L1-1, L1-2 and L3-1 become R07 notes in the `PLAN-CL-37` and
`PLAN-CL-38` specs (both read this record), a deliverable, or stay in this record.
