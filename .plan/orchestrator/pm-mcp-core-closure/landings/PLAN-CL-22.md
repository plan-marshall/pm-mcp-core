# Landing Analysis: PLAN-CL-22 — The status members and the pruned node state

epic: pm-mcp-core-closure
workstream: WS-05
pr: #862 (merge commit `378f42a3a`)

> Landing record, written by `analyze` on 2026-12-12 from the inbox message `rb-cl-22-plan-status-parity-001.md`
> (revision 1) after the claims were checked against git, the CI abstraction and the merged code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the typed members `title`, `terminal_reason`, `setup_aspect`, `created_at`, `phase_entered_at` in the codec, record and engine | shipped-modified | `WorkflowStatus` (24 components), `WorkflowStatusCodec`, `WorkflowEngine.initialStatus` (`:414`) sets both instants; `membersEqualSchema` enabled with the two owed exclusions applied dynamically (`WorkflowStatusSchemaParityTest.java:90`); `terminal_reason` refused on a non-epic scope on read and write; the schema file is byte-stable |
| D2 — `NOT_IN_THIS_PLAN` renamed to `NOT_IN_PLAN` | shipped-as-specified | `PlanProcessStates.java:229`; no `not_in_this_plan` left outside `.plan/` (grep at the merge commit) |

Surface delta (`landing-check`, declared 13 / realized 27): `expansion_detected`, 15 added — one ADR (`core-store/100`; the
narrative still says 098→099, the repository holds 100), `09-plan-instance.adoc` (the D2 prose correction), and 13 **fixture and
test files that build a `WorkflowStatus`** (`MachineScopeStoreTest`, `PlanArchiveFixtures`, `StalledScopeDetector*`,
`EngineFixtures`, `SetupGateTest`, `WaiverDeclineTest`, …). The spec's overlap note named this ("every plan that builds a
`WorkflowStatus` in a test"), but its `## Expected Surface` did not declare the files. Declared but untouched:
`doc/specification/store-schemas/02-workflow-state-store.adoc`.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The orchestrator
re-read at `378f42a3a`: `InstanceVersionEngineTest.java:585-592`, `WorkflowStatus.java:204-208` and `:700-712`,
`WorkflowEngine.java:954-960`, the phase-instant assertions in `pm-workflow/src/test` and the schema's `title` member. Points
not re-read are unverified leads.

- **Dispatch:** one read-only leaf per landing — reason: the codec, record and engine paths are read for invariants.
- **Verdict:** layer 1 findings (1 minor); layer 2 findings (3 minor); layer 3 findings (minors only).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | Spec premise: `title` is null for non-plan scopes | checked | refutes | conflicts with Store Schemas § Titles and Names (a live epic's title comes from its header); ADR 100 and the narrative defer it to PLAN-CL-09 / 13 / 24, so the scope rule for `title` stays open |
| L1-2 | Premise: the schema already requires `created_at` and `phase_entered_at`; the codec neither read nor wrote them | checked | confirms | `status.schema.json:6` |
| L1-3 | Premise: `membersEqualSchema` was `@Disabled` | checked | confirms | the diff removes the annotation |
| L1-4 | HYPOTHESIS: the status phase is set at three sites plus `initialStatus` | checked | confirms | `ended` `:958`, `enter` `:1537`, `returnFromFrame` `:2099`; the old `:1352` was the history line's phase |
| L1-5 | D2's absence check across the whole tree | checked | confirms | no `not_in_this_plan` outside `.plan/` |

**Layer 1 verdict:** findings — 1 refuting. Verdict persistence is skipped: the spec moves to `plans/archive/` in this act.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 (a)–(c) | `WorkflowStatus.java:172`, `WorkflowStatusCodec.java:235` | `WorkflowStatusCodecTest` (round trips, refusals, `terminalReasonIsEpicOnly[…]`), `WorkflowStatusSchemaParityTest` | none | checked |
| D1 (d) | `WorkflowEngine.java:414,1531` | `WorkflowEngineTest.java:414` (enter only) | see below | partly checked |
| D2 | `PlanProcessStates.java:229` | `PlanProcessWireStatesTest.java:62` (written against the wire name) | none | checked |

- **L2-1 (minor):** `acceptedStartWritesTheTitleAndTheInstants` asserts both instants with `assertNotNull` only
  (`InstanceVersionEngineTest.java:590-591`); the `WorkflowStatus` constructor already requires both non-null
  (`WorkflowStatus.java:206-207`), so those two assertions cannot fail. Only the title assertion has teeth.
- **L2-2 (minor):** "a phase change moves only `phase_entered_at`" is proved at one of three sites. No test asserts
  `phaseEnteredAt` after `ended()` (`WorkflowEngine.java:956-958`) or after `returnFromFrame` (`:2097-2100`); reverting either
  site fails no test. The narrative's mutation evidence covers `enter` only.
- **L2-3 (minor):** `ended()` also stamps `updatedAt` with the same clock read as `phaseEnteredAt` (`:958`, the CodeRabbit
  monotone-instants fix); no test pins it.
- The narrative's ADR number (099) is stale; the merged ADR is 100 and is consistent across the ADR, Traceability and the guide.

**Layer 2 verdict:** findings — 3 minor.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `WorkflowStatus.java:172` | a plan carrying `setup_aspect`, or an epic or machine scope carrying a `title` | the record enforces the epic-only rule for `terminal_reason` only; the other schema scope rules ("title: plan scopes only", "setup_aspect: workspace scope only") are not checked, and `WorkflowEngine.start(scope,id,title)` accepts a title for any scope; `core-store.adoc` reads as though it were checked | minor |
| L3-2 | `WorkflowStatus.java:707-708` | a schema-valid status with a blank title (`"   "`, schema `minLength: 1`) | `requireTitle` calls `requireNonBlank`, so a foreign- or hand-written valid document becomes a `StoreRefusal` on read and the scope's status cannot be loaded; the stricter-than-schema rule is documented | minor |
| L3-3 | `WorkflowStatus.java:47` | the class Javadoc | Markdown backticks around `pause` and `outline_review_revisions` instead of `{@code}` render literally (re-read: confirmed at `:47`) | minor |
| L3-4 | `WorkflowStatusSchemaParityTest.java:110` | a failing assertion | the terminal-reason comparison passes expected and actual in the opposite order from the aspect pattern, so a failure message labels them backwards | nit |

**Layer 3 not shown by reading:** the cited failing runs and mutants, `verify` / `-Ppre-commit` / `-Pcoverage` / integration
results, the Sonar `0`, `BuildGuardsIT`, and the `CoverageItemTest` flake claim. Also whether any persisted status exists
outside tests: `requireFields` now makes `created_at` and `phase_entered_at` mandatory, so a status written before the
change fails as unreadable (the stated R13 effect; replace-in-place).

**Layer 3 verdict:** findings — 3 minor, 1 nit; not shown by reading — 1.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | Optional only as return; `@Nullable` components; `@Builder` on 4+ | conforms | `WorkflowStatus.java:87-109` |
| CLAUDE.md § Code Standards | every public type documented, Javadoc standard | deviates | `WorkflowStatus.java:47` Markdown backticks; line 44 overlong |
| CLAUDE.md § Dependency Rules | no pom or schema change; `pm-workflow` depends on `pm-core` only | conforms | neither is in the diff |
| CLAUDE.md § Code Standards | no generic throw; messages name the member | conforms | `requireTerminalReason` / `requireTitle` → `StoreRefusal` at `WorkflowStatusCodec.java:235-237` |
| CLAUDE.md § Code Standards | EasyMock, no new fake; generators; assertion messages 20–60 | conforms | new messages 25–59 characters; `InstanceVersionEngineTest.java:590-591` are vacuous (L2-1) |
| standing rule R11 | at most one ADR at the next free number | conforms | `core-store/100` after 099 and 098 |

## Minors kept here (no deliverable)

L1-1, L2-1 to L2-3, L3-1 to L3-4. Per the `default` plan profile minors stay in this record. L1-1 is also entered as a Watch
(the scope rule for `title` is open and three plans decide it).

## Metrics and Anomalies

- Tokens: `unknown` (unobserved, not zero). Model `deepseek-v4.1-flash/high` on `opencode`; `plugin_version` `unknown`; `complete: false` on those two keys.
- Anomalies: the self-review state is **`budget-exhausted`** — four rounds (11 + 6 + 10 + 5 findings), the fourth on the operator's selection, and round 4's five fixes (`ca11882ef`) had no fifth review; the parts of that round that survive in the merge were read by the leaf and show no defect beyond the minors above.

## Routing and Merge Behavior

- Review: `review-gate --pr-number 862 --required-reviewer coderabbit` at 2026-12-12: 0 unresolved threads, 0 body findings, `merge_allowed: true` — equal to the landing. `review_body_findings_handled` **not re-verified**.
- CI/merge: `ci pr view` reads `merged`; `378f42a3a` is on `origin/main`.
- Sonar: the landing claims `0`; the re-read answered `undecidable` (`head_revision_unavailable`), so it is **not re-verified**.
- Collision: this plan rewrote fixtures of PLAN-CL-15 (`PlanArchiveFixtures`, `PlanArchiveRecoveryStepTest`) after that plan merged; no conflict reported. The two plans' declared surfaces did not name the shared fixtures.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `862`
- [x] row `landing` stamped `landings/PLAN-CL-22.md`
- [x] row `plan_marshall_plan_id` stamped from the sender `rb-cl-22-plan-status-parity`
- [x] epic.md: a Watch for the open `title` scope rule; recurrence recorded on the `unknown`-keys watch
- [x] resume anchor and `queue-view.md` updated at the end of the pass

## Follow-Ups

- The staged specs PLAN-CL-23, PLAN-CL-21, PLAN-CL-13, PLAN-CL-16 and PLAN-CL-18 follow this plan; PLAN-CL-23 reads the renamed `PlanProcessStates` constant. PLAN-CL-32 and PLAN-CL-40 can now be gated against the merged `WorkflowStatus*` surface (they conflicted with this plan while it ran).
- No spec is staged or edited by this landing.
