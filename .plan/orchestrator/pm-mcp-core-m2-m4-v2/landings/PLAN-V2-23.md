# Landing Analysis: PLAN-V2-23 — the decision, its open listing and one answer endpoint

epic: pm-mcp-core-m2-m4-v2
workstream: WS-03
pr: #850 (merge `62684419`, runbook lane, harness opencode, model deepseek-v4.1-flash/high)

> Analyzed 2026-12-11 on the operator's order "analyze landed first", from the inbox message
> `rb-v2-23-decision-engine-001.md`. PR checked (`ci pr view`: merged, merge sha `62684419a985…` equal).
> `landing-check` read `complete: false` (`total_tokens`, `plugin_version` unknown: the standing recurrence).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the decision: structure, revisions, support | shipped-modified | `DecisionStructure`, `DecisionSupport`, `DecisionBlocks.derive` (derived on read, as the 4th-round note says, not "written by the server"); support is fed `Map.of()` in production (`OpenDecisions.java:193`, re-read) |
| D2 the open listing and one answer endpoint | shipped-modified | `OpenDecisions`, `DecisionAnswerEndpoint`, `DecisionEnvelopeReader` are logic only: no production caller in this repository (grep, re-read), `ScopeActivity` has no production implementation; the route is the assembly's |
| D3 the answered line and the chat reference | shipped-modified | `QuestionRecord` gains `ChatReference`; no store-schemas/14 member names it; `decision-record.schema.json:43` keeps `after_chat` boolean |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, by reading only). The orchestrator re-read
`OpenDecisions.java:188-196` and the production references of the three classes.

- **Verdict:** layer 1 minors (stale spec text); layer 2 two majors (logic-only endpoint; fixture-only support),
  minors; layer 3 minors only. No blocker.

### Layer 1 — Specified

Minors: the D1 "blocks written by the server" wording vs the 4th-round note; the struck "Specification Added Since" and
the `rationale_origin` Done-when; the r4 pointer; the cut numbering.

### Layer 2 — Implemented

- **Major:** "one scope-qualified endpoint for both clients" exists as logic only; nothing in this repository calls it,
  and the lock-and-commit caller, the transport and the raising of `noneFitsOffered` live in plan-marshall-mcp. The
  landing says "met" without saying so.
- **Major (known, disclosed):** support per option is shown only on fixture votes; the listing passes no votes.
- Minors: the "record unchanged" assertions of `DecisionAnswerEndpointTest` cannot fail (a refusal never commits);
  ADR `core-store/097` is titled "ADR 094"; the envelope reader is looser than its schema (recommendation not
  required, options not bounded 2-5, `MAX_PARTS` checked after parsing).

### Layer 3 — Correct

No blocker or major. Minors: formatting at `DecisionAnswerEndpoint.java:351` and `DecisionPartReader.java:238-247,
355-356`; a wrong class Javadoc on `recommendation`; `catch NullPointerException` as control flow
(`DecisionEnvelopeReader.java:199`); an `OptionalInt` record component (`AnswerOutcome.java:52`); a dead NONE_FITS arm;
reader/writer asymmetry of confinement and the live-plan test (not shown exploitable); a dependent part the answer
does not take can never be answered.

### Conformance to the Project's Own Rules

Deviates: generators unused although `@EnableGeneratorController` is present; `OptionalInt` component; Javadoc
accuracy; vacuous assertions. Conforms: `@NullMarked`, `@Builder`, EasyMock only, dependency rules, no logging owed.

## Minors kept here (no deliverable)

The formatting and Javadoc defects, the NPE catch, the `OptionalInt` component, the dead arm, the ADR 097 heading, the
generator rule, the vacuous assertions, the stale spec text, the reader/writer asymmetry.

## Metrics and Anomalies

- Tokens: `unknown`. Anomalies: a first failed Sonar gate (22 smells) fixed before merge (lane report).

## Routing and Merge Behavior

- Review: re-read 2026-12-11 by `review-gate --pr-number 850`: 0 unresolved threads, 0 body findings, `merge_allowed:
  true` — equal to the landing.
- CI/merge: merge queue; squash `62684419`. Sonar: landing 0; not re-measured.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` #850; `landing` landings/PLAN-V2-23.md; `plan_marshall_plan_id` v2-23-decision-engine
- [x] inbox message archived; plan archived
- [x] residue routed (Follow-Ups)

## Follow-Ups

- **Support from the real votes, the dependent part left open, the envelope reader's bounds → PLAN-CL-33**
  (`pm-mcp-core-closure`, the decision unit), new deliverable 5, folded 2026-12-11 on the operator's order to
  distribute the findings.
- **Owed outside (plan-marshall-mcp):** the answer route, the transport, the scope-lock transaction around
  `DecisionAnswerEndpoint`, a production `ScopeActivity`, the raising of `noneFitsOffered` — recorded in the closure
  epic's owed-outside list for PLAN-CL-01 deliverable 4.
- The `after_chat` schema/specification disagreement: PLAN-CL-32 (decision-log writer) reads it before it writes the
  record (note added).
