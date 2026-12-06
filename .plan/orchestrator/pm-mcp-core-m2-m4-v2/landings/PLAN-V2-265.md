# Landing Analysis: PLAN-V2-265 — the remainder of PLAN-V2-264 (groups A and B) and the closeout

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #755 (merge `a55b18b08daf829f1b071069c36fb67bd86ad97f`, 2026-12-05T17:16:37Z, parent `4e0ee0cfb`)

> Landing record, written by the `analyze` verb on 2026-12-05 (twenty-third pass, second act) from the lane's
> landing message `rb-v2-265-...-001` (a lead, not a fact), the merged diff read at `a55b18b08`, the PR read through
> the CI abstraction, and one read-only three-layer leaf. The runbook lane left no plan directory; the lane's own
> evidence (progress file, `guard.log`) was not read: the harness is `opencode` with `guard: none`, so the log is no
> evidence, and the message's build job ids were not re-run.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 (group A): 12(a), 34(c), 52(c), 52(d), 79(g), 79(h), 80(e), 1(f) | shipped-modified | 12(a) delivered as the allowed **cut** (ADR `workflow-verify/047`, watch `PM-WATCH-DSL-53`, no code); 34(c) already held at HEAD (`CompiledInvariantsTest.java:697,701,731`); 52(c) classification comments in `EffectiveConfigKeys`; 52(d) left (needs 52(a)); 79(g) not shown on Linux; 79(h) measurement test plus ADR `workflow-input/006`; 80(e) recorded as the allowed statement; 1(f) in the message §9 |
| 2 (group B): 38, 51, 53, 40(f)(h) | shipped-as-specified, with named residue | scenario tests (`ScenarioReplayRunnerTest`), `ExplorerCodecTest`, `ExplorerStoreTest`, `SetupRunDerivation` rule, `ProjectValueProposal` contract, `CheckoutScripts` handle check; 51(h) and 40(h) named open in message §9; 53(c) a declared residual (FIFO swapped in during the window can block) |
| 3 (closeout): (a) to (e) | shipped-as-specified | Traceability and watch rows, ADR 008 link and the direct `requireRevision` test, `input_fallback` sentence, watch counts (DSL 48, STORE 53 as the leaf counted) |

The three-layer leaf could not trace 40(f)(h), 51(h), 53(d), 54(j), 79(g)/(j), 80(e) and 40(d) because it was not given the landing message; the message answers each (met, named, or recorded) and this analysis takes them from there as the lane's statements, not as re-read facts.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`) — reason: reading merged code is the depth the Dispatch Decision Rule exists for, and this landing's read shares no context with another's.
- **Verdict:** layer 1 findings (1 minor); layer 2 findings (2 major, 5 minor); layer 3 findings (1 latent major, 1 minor).
- **Orchestrator re-reads** (at `a55b18b08`): the production diff of `CheckoutScripts.java` and the method list of `CheckoutScriptsTest.java`; `git diff --stat` (files touched and not touched); `SetupRunDerivation.java:52-60`; the diff of `04-ast-node-model.adoc` and `03-q-gate-and-execute.adoc`; `PlanInstanceComposer.java:505-525`; `workflow-plan.adoc:275-276`. **Not re-read, kept as unverified leads:** the ADR 047 citations (test fixture, `LaneEntryIds` precedent), the `ProjectValueProposal` conflation of removal and no-change, the `add --update` CLI wording of ADR `workflow-input/006`, the two untested `SetupRunDerivation` combinations, the cross-repo effect of removing `PolicyCall` and `CeilingChange` constructors, and that `LandingStepComposition` merges a variant without a call.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | Deliverable 1(a) says the operator selected the 12(a) guard and the constraints say the selection is not reopened, yet "record the cut" is offered as an equal alternative; the cut overrides the selection | checked | confirms | staged spec L31, L56 (leaf reading; the lane took the cut) |
| L1-2 | The size valve holds: 59 files against 90/100 | checked | confirms | `git diff --stat 4e0ee0cfb a55b18b08` |
| L1-3 | "Every new test fails on a scratch mutation (a log id each, R10)" | not_shown_by_reading | none | needs a run; the message supplies five log ids |

**Layer 1 verdict:** findings — 1 (minor, L1-1); not shown by reading — 1. No corpus verdict persisted: the spec belongs to the landed plan and is archived with it, so no staged spec carries these claims.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 53(c) checkout script type check | `CheckoutScripts.java` `requireRegularFile` (view read before open and after) | `CheckoutScriptsTest.refusesWhatIsNoRegularFile`: cases are absent, directory, absent intermediate, file as directory; **no FIFO or device case**; the `view == null` branch and the after-open re-read have no failing test | re-read: the method list holds no FIFO test | checked, **major (L2-1)** |
| Setup-run continuation rule | `SetupRunDerivation.java:55` guard `recorded != null && (recorded != ASPECT || entry == ASPECT)` re-read | `interruptedAspectKeepsTheNamedEntry` fails if the old guard returns | recorded=ASPECT with entry=INTEGRATIONS, and with no config directory, now give FIRST_RUN and are untested (lead) | checked, minor (L2-4) |
| Lane claim: `MachineConfigurationStore` production change | none: the diff touches `MachineConfigurationStoreTest` and docs only | `requireRevision` direct test | the claim is **not borne out** | checked, **major (L2-2)** |
| Lane claim: lone-CR behaviour change (3(e)) | none: no `InputValidator` change in the diff; `workflow-input.adoc` (4 lines) only | — | the claim is **not borne out** as a change of this diff | checked, **major (L2-3)** |
| Value-removal contract | `ProjectValueProposal.java` Javadoc plus one test | `acceptingTheMachineRemovesTheOverride` pins "empty", which also means "already following" | no production caller here | lead, info |
| 12(a) cut | no code; ADR 047 + watch | — | ADR 047 reasoning and the L206 / 03-q-gate rewrite (below) | checked, minor (L2-5) |
| 79(h) | `JGitOperationsPathTest.addUpdateStagesTheLiteralDeletion` | measures JGit, guards no production line | ADR words it as the CLI form `add --update` | lead, minor |

Unexplained files: `SessionLogTest.java`, `IconSanitiserTest.java`, `IconStoreTest.java` (whitespace only, pre-commit gate rewrites; re-read in the stat, 2 to 4 lines each) in the same PR as the plan's goal files. The expected surface of deliverable 2 names `ExplorerStore.java`, `status.schema.json`, `WorkflowStatusCodec`, `core-store.adoc`, ADR `core-store/073` and `store-schemas/14`: none is touched (re-read in the stat), so the declaration over-stated the surface; the spec is archived and not corrected.

**Layer 2 verdict:** findings — 3 major (L2-1 to L2-3), minor 3; not shown by reading — the mutation-guard of the named tests.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `PlanInstanceComposer.java:511-519` `landingVariantIn` (re-read), documented at `workflow-plan.adoc:275-276` | an instance version whose landing variant is merged into `finalize.*` states without a `SubWorkflowCall` | the pin returns empty and the landing facts pass unpinned at the seven immune events, so a changed project or machine variant could rebind the landing; the immunity of ADR `workflow-plan/021` is inert for that shape | major (latent: the merge's wiring is owed to the assembly) |
| L3-2 | `CheckoutScripts.java` second `requireRegularFile` | a FIFO swapped in after the second read and before the transfer | the re-read looks at the name through the parent handle, not the opened channel, and does not see a later swap; the open itself stays unbounded; declared in the Javadoc | minor |

**Layer 3 not shown by reading:** compile, test and build state (the message's job ids, 0 open Sonar issues); whether the named tests fail on a mutation.

**Layer 3 verdict:** findings — 2 (1 latent major, 1 minor).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md | assertion messages 20 to 60 characters | conforms | leaf counted every added message, 24 to 59 |
| CLAUDE.md | test data from `cui-test-generator`, a literal only where it is the contract | deviates | `ProjectValueProposalTest.java:24` blanket comment for `text`/`mermaid` |
| CLAUDE.md | no hand-written fake added; LogAsserts; `@NullMarked`; no generic catch; no dependency | conforms | no new double, no log record, no POM in the stat |
| R14 | Javadoc, guide, ADR and test of a changed rule agree | deviates | ADR 047 and the L206 rewrite (below); the after-open re-read claimed in the guide is untested |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 `resolve()` now maps `NoSuchFileException` and `NotDirectoryException` to "is a regular file"; a file deleted between check and open reads as "not a regular file" | minor | `CheckoutScripts.java:106-107` |
| M-2 ADR 047 cites a test fixture as "the specification's own plan unit" and an elided path | minor | `workflow-verify/047-*.adoc` Source |
| M-3 ADR 047 rejects the sub-graph guard "because the compiled invariant reads no lane", though `LaneEntryIds` encodes lanes statically | minor | `workflow-verify/047-*.adoc` Decision |
| M-4 the lane rewrote the specification sentence "every path into Phase 5" to "the plan phase declares that every path ... which passes it" in `04-ast-node-model.adoc:206` and `03-q-gate-and-execute.adoc`; weakening a requirement was not asked by deliverable 1(a) | minor | `doc/specification/workflow-dsl/04-ast-node-model.adoc:206` (re-read) |
| M-5 whitespace-only gate rewrites in the plan's PR | minor | `SessionLogTest.java:112`, `IconSanitiserTest.java:587-589`, `IconStoreTest.java:128` |
| M-6 blanket "every datum is a contract" comments | minor | `ProjectValueProposalTest.java:24`, `CheckoutScriptsTest`, `PendingConsentTest` |
| M-7 public constructors of `PolicyCall` and `CeilingChange` removed; no cross-repo consumer check is shown | minor (lead) | `PolicyCall.java`, `DiffSummary.java` |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none). Model `deepseek-v4.1-flash/high`, harness `opencode`, effort high, `plugin_version` `unknown`, executor 0.1.2241.
- Duration: not measured by this analysis.
- Anomalies: the pre-commit run at `e883caf73` failed once with no error payload and passed on re-run; the landing message is **incomplete** (`total_tokens`, `plugin_version` unknown; recorded as an Open Defect).

## Routing and Merge Behavior

- Review: coderabbit (required) 3 reviews, 13 threads, sourcery (optional) 2 reviews, 14 threads, per the message. The re-read of `runbook_lane review-gate --pr-number 755` at 2026-12-05T17:34Z shows **2 unresolved threads against the landing's 0**: both are CodeRabbit comments (`03-q-gate-and-execute.adoc:95`, an INV-PLAN-1 scope statement; `workflow-scenario.adoc:203`, restart descriptions for a consultation task) created at 17:17:37Z and 17:17:38Z, after the merge at 17:16:37Z. Classified as a **post-merge change, not a false claim**, under the landing-payload spec's re-read rule. `review_body_findings_handled` is **not re-verified** (the progress file was not read).
- CI/merge: merged through the merge queue as `a55b18b08`, `pr_state: merged` read from the PR.
- Sonar: the lane's `0` was not re-read here; recorded as the lane's claim.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-V2-265 --status shipped`
- [x] row `pr` stamped (755)
- [x] row `landing` stamped (`landings/PLAN-V2-265.md`)
- [x] row `plan_marshall_plan_id` stamped from the sender (`v2-265-remainder-of-264-groups-a-and-b-and-the-closeout`)
- [x] epic.md reconciled: Open Defects for the incomplete landing, the latent landing pin, the untested FIFO branch and the refuted lane claims, the two post-merge threads
- [x] resume anchor updated, `queue-view.md` regenerated

## Follow-Ups

Profile `default` (Handling leftovers): minors stay here.

- **L3-1 (latent major)** reported to the operator in this turn; it becomes a staged fix-plan only on the operator's word. Recorded as an Open Defect.
- **L2-1, L2-2, L2-3** recorded as one Open Defect (untested FIFO and device branch, refuted lane claims); proposed for the staged closeout plans, not folded without the operator's word.
- The two post-merge CodeRabbit threads recorded in the same Open Defect; the correction is documentation only.
