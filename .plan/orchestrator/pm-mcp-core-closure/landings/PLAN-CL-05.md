# Landing Analysis: PLAN-CL-05 — The epic queue row record, codec and store

epic: pm-mcp-core-closure
workstream: WS-02
pr: #859 (merge commit `0a000e689`)

> Landing record, written by `analyze` on 2026-12-12 from the inbox message `rb-cl-05-epic-queue-row-record-store-001.md`
> after the claims were checked against git, the CI abstraction and the merged code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the row record, codec and `position` in the schema | shipped-as-specified | `EpicQueueRow` (17 components, `@Builder`), `EpicQueueRowCodec`, `queue-row.schema.json` (14 required + 3 optional); `EpicQueueRowTest`, `EpicQueueRowCodecTest`, `EpicQueueRowSchemaParityTest` |
| D2 — the store: create as an absent check, replace, read, list | shipped-as-specified | `EpicQueueStore.java:96-125` (create under the epic lock, position = greatest + 1, `CREATE_NEW` replaced by an absent check); `EpicQueueStoreTest` |
| D3 — specification, guide, ADR, Traceability | shipped-modified | `store-schemas/04:73` corrected as specified; `model-work/08:301` also corrected (found in self-review round 1, not named by the spec); ADR `core-store/099` takes the next free number; `position` bounds `0..2147483647` added to the schema on a CodeRabbit finding |
| D4 — header update under one transaction | shipped-as-specified | `EpicHeaderStore.update(UnaryOperator)` (`:146-160`); `EpicHeaderStoreTest.interleavedUpdatesKeepBothChanges` (`:303`) |

Surface delta (`landing-check`, declared 23 / realized 22): `expansion_detected` — added `EpicHeaderCodecTest`, `EpicHeaderSchemaParityTest`
and the concrete ADR file (the spec declared `NNN-…`); declared but untouched: `doc/implementation-watch/store-schemas.adoc`
(deliberately kept, PM-WATCH-STORE-53 stays), `RemovedSchemaMembersTest`, `EpicHeaderGenerator`, and the `NNN-` ADR placeholder.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, one leaf per landing), by reading only: no build, no test run, no
write. The orchestrator re-read the points marked below at `0a000e689` before recording them: the parity-test bound
(`EpicQueueRowSchemaParityTest.java:233-239`, `:312-318`), the `list()` catch (`EpicQueueStore.java:186-195`), the create
(`:104-110`), the crash-test guard (`EpicQueueStoreTest.java:270-274`) and `model-work/08:301`. Points not re-read are
unverified leads.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (2 minor); layer 2 findings (2 minor); layer 3 findings (minors only, no defect above minor).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | Only `store-schemas/04:73` states `CREATE_NEW` (spec D3) | checked | refutes | `model-work/08-epic-coordination.adoc:301` stated it too; corrected in this landing |
| L1-2 | D2 "the create input carries no position and the caller never passes it" beside D1's required `position` | checked | refutes | the landing resolves it as `create(IntFunction<EpicQueueRow>)`; the store overwrites the callback's position (`EpicQueueStore.java:96,106`) |
| L1-3 | Premise: 13 required members, no `position`, no class read a queue row at the base | checked | confirms | `queue-row.schema.json:6` at `0a000e689^1` |
| L1-4 | `store-schemas/04` Staging Order sentences unchanged; PM-WATCH-STORE-53 stays | checked | confirms | the watch file is not in the diff |

**Layer 1 verdict:** findings — 2. Persisting the two refuted claims as corpus verdicts is skipped: the spec moves to
`plans/archive/` in this same act and no admission test reads an archived spec.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `EpicQueueRow.java:92` | status × optional cross product, schema parity | none | checked |
| D2 | `EpicQueueStore.java:96-125` | `EpicQueueStoreTest` | none | checked |
| D3 | `core-store.adoc`, ADR 099, Traceability PM-WF-15 | doc | none | checked |
| D4 | `EpicHeaderStore.java:146` | interleave test (50 rounds, barrier) | none | checked |

- **L2-1 (minor):** the parity test half-pins `position.maximum`. The beyond-ceiling case is the hard-coded
  `Integer.MAX_VALUE + 1` (`EpicQueueRowSchemaParityTest.java:317`); lowering the maximum in the schema alone fails no test, so
  the D3 Done-when "fails when a bound is changed in the schema alone" holds for the enumerations and not for this bound.
- **L2-2 (minor):** `replace` refuses a stored row that states another `plan_id` with `IllegalArgumentException`, while `read`
  and `list` treat the same file as unreadable (`StoreRefusal`); `replace` cannot repair such a file.
- The narrative's "nine unrelated decision files committed on their own (366c43d0f)" is not visible in the squash diff; the
  content is on `main` unchanged.

**Layer 2 verdict:** findings — 2.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `EpicQueueStore.java:125` | a torn `queue/X.json` that holds the highest position, then `create` | `create` assigns greatest + 1 over readable rows only, so the new row can duplicate that file's position once repaired | minor |
| L3-2 | `EpicQueueStore.java:211` | a row file replaced by a symlink or directory | `list()` skips it silently, `read` follows it, `create` refuses it | minor |
| L3-3 | `EpicQueueStore.java:181-191` | one row file that throws `UncheckedIOException` | `list()` promises the other rows stay readable but aborts, and so aborts `create`'s `greatestPosition` | minor |

**Layer 3 not shown by reading:** whether the driven crash tests (`EpicQueueStoreTest.java:272`, `EpicHeaderStoreTest.java:404`)
ran or skipped in CI — both are guarded by `assumeFalse(Files.isWritable(...))` and skip silently as root; whether the
interleave test fails on a replace-only path (probabilistic, needs a run).

**Layer 3 verdict:** findings — 3 minor; not shown by reading — 2.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | `@Builder` on 4+ components, `@UtilityClass`, Optional as return only, `@NullMarked` | conforms | `EpicQueueRow`, `EpicQueueRowCodec` |
| CLAUDE.md § Code Standards | Test data from `cui-test-generator`; literals only where contract | deviates | fixed `plan-1`, `plan-2`, `plan-9999` (`EpicQueueStoreTest.java:191,204,386`), hand-built rows (`EpicQueueRowTest.java:61`) without a contract note |
| CLAUDE.md § Code Standards | `@ParameterizedTest` for 3+ variants | deviates | `EpicQueueRowTest.patternsAreRefused` (9 variants) and the codec refusal tests use one `assertAll` |
| CLAUDE.md § Code Standards | `@Nested` | deviates | none used in the new test classes (minor style) |
| CLAUDE.md § Dependency Rules | no pom edit, no forbidden dependency | conforms | `pom.xml` not in the diff |
| CLAUDE.md § Module Documentation | guide and ADR in the plan's PR | conforms | `core-store.adoc`, ADR 099 |
| CLAUDE.md § Code Standards | assertion messages 20–60 characters | not_shown_by_reading | spot-read in range; the scanner was not run |

## Minors kept here (no deliverable)

Layer 1 and 2 minors above (L1-1 through L2-2) and layer 3 minors L3-1 to L3-3, plus the three test-style deviations. Per the
`default` plan profile, minors and infos stay in the landing record and are not chased.

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, not zero). Model `deepseek-v4.1-flash/high` on `opencode`.
- Anomalies: `total_tokens` and `plugin_version` are `unknown`; the landing is `complete: false` on those two keys (recurrence of the carried runbook-lane watch).

## Routing and Merge Behavior

- Review: re-read with `runbook_lane review-gate --pr-number 859 --required-reviewer coderabbit` at 2026-12-12: 0 unresolved threads, 0 body findings, `merge_allowed: true` — equal to the landing's numbers. `review_body_findings_handled` is **not re-verified** (the progress file was not read).
- CI/merge: `ci pr view` reads `merged`; `0a000e689` is on `origin/main`.
- Sonar: the landing claims `0`; the re-read (`read_open_issues --pr 859`) answered `undecidable` (`head_revision_unavailable`, the PR already merged), so the claim is **not re-verified**.
- Collision: `PLAN-CL-22` and `PLAN-CL-15` merged beside this plan with no rebase conflict reported.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `859`
- [x] row `landing` stamped `landings/PLAN-CL-05.md`
- [x] row `plan_marshall_plan_id` stamped from the sender `rb-cl-05-epic-queue-row-record-store`
- [x] epic.md: recurrence recorded on the runbook-lane `unknown` watch
- [x] resume anchor and `queue-view.md` updated at the end of the pass

## Follow-Ups

- None staged. L2-1 (the half-pinned `position.maximum`) and L3-1 to L3-3 stay in this record; the operator may fold any of them into a staged spec on their word.
