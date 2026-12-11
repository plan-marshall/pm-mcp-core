# Landing Analysis: PLAN-V2-03 — the epic ledger header record, its store and its schema parity

epic: pm-mcp-core-m2-m4-v2
workstream: WS-05
pr: #847 (merge `d9f4aa11`, runbook lane, harness opencode, model deepseek-v4.1-flash/high)

> Analyzed 2026-12-11 on the operator's order "analyze landed first (should be all 5 plans)", from the inbox message
> `rb-v2-03-epic-ledger-header-and-queue-001.md`. The message was checked against the PR (`ci pr view`: merged,
> merge sha `d9f4aa11a6019322a8e86be116151e3aa5901ada` equal). `landing-check` read `complete: false`
> (`total_tokens`, `plugin_version` unknown: the standing runbook-lane recurrence, epic.md Open Defects).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the package `epic-ledger-records` and its row | shipped-as-specified | `doc/plans/epic-ledger-records.adoc`, `doc/plans/README.adoc:150-152` |
| D2 the header record and its codecs | shipped-as-specified | `EpicHeader`, `EpicHeaderCodec`, `EpicIntent` bounds to the schema file; `EpicHeaderCodecTest`, `EpicHeaderTest`, `EpicIntentCodecTest`; coverage gap on non-null `reference` and multi-item lists (layer 2) |
| D3 the header store and the parity test | shipped-modified | store and parity hold; the crash-injection Done-when is met by a hand-written stray temp file only (`EpicHeaderStoreTest.java:243-258`, re-read): no failure is driven into `AtomicStoreFile.write` |
| D4 documentation and bookkeeping | shipped-modified | guide § The Epic Ledger Records (Header), ADRs core-store/094-096, Traceability; the prescribed "Implemented by … Remaining" paragraph replaced under the R05 amendment |

## Three-Layer Analysis

Read on three layers by one read-only leaf (`execution-context-level-3`, by reading, no build, no test run, no write).
Dispatch reason: one landing per leaf, so no landing's read shares context with another's. The orchestrator re-read
`EpicHeaderStore.java:100-120` and `EpicHeaderStoreTest.java:240-258`.

- **Verdict:** layer 1 one major (an unowned seam), minors; layer 2 one major (the crash Done-when), minors; layer 3 one
  major (lost update), minors. No blocker.

### Layer 1 — Specified

- **Major (re-routed):** the leaf found nothing owning the epic ledger resolution seam (`epics/<epic_id>/`). The
  orchestrator found it carried: PLAN-CL-84 of `pm-mcp-core-closure` maps a worktree root and an epic id to
  `.marshall/epics/<epic_id>/` (its deliverable 1). Not a gap.
- Minor: after the cut the spec's Objective, Expected Surface and Amendment still describe the queue-row half; the
  re-ground record's "SchemaValidation resolves `$ref`" is wrong (the lane refuted it and added `compileResolving`).

### Layer 2 — Implemented

- **Major:** D3's crash Done-when ("a crash injected after the temp file and before the rename") is simulated by writing
  a stray temp file; deleting the atomic rename's failure handling fails no test. The lane's own D3 line says `none`;
  the headline "met" overstates it.
- Minor: the generator never produces a non-null source `reference`, several sources or an empty workstream list in
  the codec and parity tests.
- Not shown by reading: the mutation logs, the build counts, Sonar 0, coverage 96.3 %.

### Layer 3 — Correct

- **Major (design gap, re-read):** `EpicHeaderStore.replace` (`:104-119`) takes the lock, checks the identity and
  writes the caller's whole header. A caller that built it from a lock-free `read()` overwrites a concurrent writer's
  change (settings vs decomposition vs archive). No `update(UnaryOperator)`, no revision member. The guide and ADR 095
  do not state the hazard. Spec-literal (`replace`), so a design gap rather than a deviation.
- Minor: `create` needs the ledger directory to exist; a crash leaves an untracked `epic.json.tmp.<uuid>` in the
  git-tracked ledger worktree (stage by name).

### Conformance to the Project's Own Rules

Conforms: `@NullMarked`, Optional returns, `@Builder` on records of 4+, no generic catch, EasyMock only, generators in
`CoreGenerators`, no dependency. Deviates (minor): `AT` and `TEMPORARY_SUFFIX` literals in `EpicHeaderStoreTest` and an
`Instant` literal in the parity test are not contract values.

## Minors kept here (no deliverable)

The generator coverage gap, the test literals, the wrapping of `EpicHeaderCodec:49,81`, the stale spec text, the
pre-existing broken anchors `_workflow_state_store_mcpstatus_json`.

## Metrics and Anomalies

- Tokens: `unknown` (runbook lane, harness measured none).
- Anomalies: one `test-compile` ran against the main checkout instead of the worktree (the lane reports it; no file
  changed). Build daemon unreachable throughout (`in_process_fallback`).

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `a6857ef2`, 3 threads and 1 nitpick fixed; Sourcery refused (quota).
  Re-read 2026-12-11 by `review-gate --pr-number 847`: 0 unresolved threads (equal), 1 body finding (equal);
  `review_body_findings_handled` is **not re-verified** (the gate reads 0 handled; the disposition lives in the run's
  progress file, which died with the worktree), so the gate's `merge_allowed: false` today is no evidence against the
  merge-time state.
- CI/merge: merge queue run green; squash `d9f4aa11`.
- Sonar: landing 0 open, gate ok; not re-measured.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` #847; `landing` landings/PLAN-V2-03.md; `plan_marshall_plan_id` v2-03-epic-ledger-header-and-queue
- [x] inbox message archived; plan archived (`archive-plan`)
- [x] residue routed (Follow-Ups)

## Follow-Ups

- **Lost update and the crash test → PLAN-CL-05** (`pm-mcp-core-closure`), new deliverable 4: the header's
  read-modify-write under the lock (`update(UnaryOperator<EpicHeader>)`), the hazard in the guide and ADR, and a
  driven crash-injection test for the header store and the queue store. Folded 2026-12-11 on the operator's order to
  distribute the findings.
- **The bootstrap creates the ledger directory; the temp file is not swept into a ledger commit →** note on PLAN-CL-84.
- The queue row, inbox and registers: PLAN-CL-05 and PLAN-CL-06 (the old PLAN-V2-291 and PLAN-V2-07).
