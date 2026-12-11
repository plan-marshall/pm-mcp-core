# Landing Analysis: PLAN-V2-52 — render canonical templates by harness profile

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #851 (merge `e2d1bcae`, runbook lane, harness opencode, model deepseek-v4.1-flash/high)

> Analyzed 2026-12-11 on the operator's order "analyze landed first", from the inbox message
> `rb-v2-52-client-profile-renderer-001.md`. PR checked (`ci pr view`: merged, merge sha `e2d1bcae1136…` equal).
> `landing-check` read `complete: false` (`total_tokens`, `plugin_version` unknown: the standing recurrence).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the tool table per profile | shipped-modified | `HarnessProfileRendererTest`; the table-conformance half holds for claude and opencode only (antigravity, codex unchecked; opencode `ask_user` pinned to the known-wrong shipped value) |
| D2 refusal with zero unresolved placeholders and a log record | shipped-as-specified | `HarnessProfileRendererRefusalTest`, `ERROR.TEMPLATE_DEFECT` (PM_CORE-201) |
| D3 variation only inside resolved spans | shipped-as-specified | `variesOnlyInsideTheResolvedSpans` |
| D4 the digest and the marker | shipped-as-specified | `RenderOutcome.Rendered`, digest tests |
| D5 completeness and the documentation | shipped-modified | `RenderingCompletenessTest`; `02-placeholders.adoc` gained pointers but kept the implemented rules (D5 asked to delete them); the guide (`core-profile.adoc:638`, re-read) and Traceability "Verified by" name `HarnessProfileRendererTest` for the refusals, which live in `HarnessProfileRendererRefusalTest` |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, by reading only). The orchestrator re-read
`pm-core/doc/developer/core-profile.adoc:638` and the Traceability "Verified by" lines (`:1258`, `:2501`).

- **Verdict:** layer 1 minors (attribution and table premise); layer 2 one major (the refusal test untraced), minors;
  layer 3 minors only. No blocker.

### Layer 1 — Specified

Minors: D1's "normative table read from the shipped profile documents" cannot be met as written; PM-WATCH-CLIENT-1 and
-2 were attributed to this plan but are reading rules no renderer test covers (kept with "kept" notes, now unowned);
the premise "does not edit `ProfileValidator.java`" was broken by a review-driven change.

### Layer 2 — Implemented

- **Major:** the test that proves D2 (zero unresolved placeholders, the log record) is not traced: the guide and
  Traceability name only `HarnessProfileRendererTest` and `RenderingCompletenessTest`.
- Minors: D1 table conformance for 2 of 4 profiles; "condensed" `02-placeholders.adoc` deleted nothing; the
  ImplementationWatch count 14 → 16 is unlisted surface.

### Layer 3 — Correct

No blocker or major. Minors: an unclosed `{{` stores and logs the whole template remainder unbounded
(`HarnessProfileRenderer.java:150-153,297-300`); `Rendered`'s public constructor does not verify the digest; no escape
for a literal `{{`; placeholders inside a suppressed span still refuse the render (undocumented).

### Conformance to the Project's Own Rules

Deviates: no generators in the four renderer test files. Conforms: `@NullMarked`, Optional, `@UtilityClass`, logging
holder and next free id, LogAsserts, no dependency, no product content.

## Minors kept here (no deliverable)

The unbounded refusal token, the digest constructor, the suppressed-span refusal, the duplicated `shipped()` helper,
the generator deviation, the ImplementationWatch count, the stale spec names.

## Metrics and Anomalies

- Tokens: `unknown`. Anomalies: the lane reports shell file-operation rule breaks on an unenforced guard (a lesson for
  plan-marshall's lessons-routing inbox, not this store).

## Routing and Merge Behavior

- Review: re-read 2026-12-11 by `review-gate --pr-number 851`: 0 unresolved threads, 0 body findings, `merge_allowed:
  true` — equal to the landing.
- CI/merge: merge queue; squash `e2d1bcae`. Sonar: landing 0; not re-measured.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` #851; `landing` landings/PLAN-V2-52.md; `plan_marshall_plan_id` v2-52-client-profile-renderer
- [x] inbox message archived; plan archived
- [x] residue routed (Follow-Ups)

## Follow-Ups

- **The untraced refusal test, the table conformance for antigravity and codex, the spec rules D5 kept, the unbounded
  refusal token → PLAN-CL-02** (`pm-mcp-core-closure`, harness names in code), new deliverable 4, folded 2026-12-11 on
  the operator's order to distribute the findings.
- **Operator questions (closure epic.md Watches):** how a template quotes a literal `{{`; the placeholder form of
  `tools.idioms`; the owner of PM-WATCH-CLIENT-1/-2 (reading rules).
- **Owed outside:** the product-template test, serving the rendered bytes with their digest and the launch-prompt
  wiring (plan-marshall-mcp, PM-WATCH-CLIENT-6, PM-WATCH-EXT-23); pm-api's shipped profiles drift from the normative
  table (`opencode.ask_user`; pm-mcp-clients).
