# Landing Analysis: PLAN-V2-288 — the landing pin for a plan on the shipped default variant (shipped: one of one met, as branch (c); no blocker, no major, minors only)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #833 (merge commit `4e2de43e`, squash through the merge queue, 2026-12-10)

> Landing record, written by the `analyze` verb on 2026-12-10 (forty-first pass) from the lane's landing message
> `rb-v2-288-the-landing-pin-for-a-plan-on-the-shipped-variant-001` (`merge_state=merged`, `deliverables_done=1` of `1`; a
> lead, not a fact; `total_tokens` and `plugin_version` unknown, so `landing-check` reports `complete: false` with those two
> keys missing; `self-review: clear` after four rounds, sonar 0 open new issues and quality gate ok on `dab1cf7f`, 0
> unresolved threads), the merged change `4e2de43e` (7 files, +164 −37) and one read-only three-layer leaf
> (`general-purpose`, read-only brief; it ran no build). The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard:
> none`, build server `down` (26 builds in process). The staging of this spec was the operator's word of 2026-12-10
> ("as recommended"), for the latent layer-3 major L3-1 of the PLAN-V2-286 landing.

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1 | shipped-as-specified (branch (c), met by a failing run) | verify-first found no signal (`PlanInstanceHeader` names no bound variant; `LandingStepComposition.merge` `:91` has no `src/main` caller); the skip stays; ADR `workflow-plan/021` `:86-103`, the `mergedLandingVariant` Javadoc (`PlanInstanceComposer.java:540-547`), `workflow-plan.adoc:262-296`, `09-plan-instance.adoc:128` and the Traceability lines say the effect is **not refuted**; the tripwire `LandingStepCompositionTest.noProductionCallerWiresTheMergeYet` (`:286-350`) names PLAN-V2-288 and fails when a production caller appears (four failing probe runs, `424a0aa4`, `68e6a90f`, `d467b008`, `dab1cf7f`); `PlanInstanceComposerTest` and `PlanFixtures` untouched |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing, a fresh context.
- **Verdict:** no blocker, no major. The orchestrator re-read at `origin/main` the points the verdict rests on: the caller grep (`git grep LandingStepComposition` over every `src/main` finds only the class itself and the `PlanInstanceComposer` Javadoc and `holdsLandingSteps`/`stepStates` uses, `:532,543,547,553,564`), the tripwire's body, the "refut" grep, the `CompositionInputs` diff (Javadoc only) and `plan-instance-header.schema.json:23`. The leaf's line-level points not re-read stand as its own, an unverified lead.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | the tripwire watches `pm-workflow/src/main/java` only; the "cannot become live unseen" promise covers this repository, while the spec's own hypothesis names the assembly `plan-marshall-mcp` as the expected caller of `merge` | checked | confirms | the PR, ADR 021 and the Javadoc state the limit; no other module of this repository depends on `pm-workflow`, so no caller can exist here outside the module |
| L1-2 | branch (c) leaves the effect open; the source finding L3-1 asked for a fix or a stated limit | checked | confirms | allowed by D1(c), honestly labelled |

**Layer 1 verdict:** findings — two minor notes; the spec's premises held at `main`

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `PlanInstanceComposer` hunks are Javadoc only (no executable line changed), `CompositionInputs` Javadoc only, ADR 021, `workflow-plan.adoc`, specification, Traceability | `LandingStepCompositionTest.noProductionCallerWiresTheMergeYet`; four failing probe runs cited by the lane (logs not opened) | `CompositionInputs.java`, `09-plan-instance.adoc`, `Traceability.adoc` outside the declared surface, explained (R19: Javadoc and statements the corrected claim made false) | checked |

- L2-1 (minor): the method-reference and the single-member static-import shapes were not probed with a failing run; they go through the same `contains` check on the whitespace-stripped source, so the risk is low.
- L2-2 (minor): the scan asserts no minimum number of files read; a wrong working directory with no `src/main/java` fails loudly (`UncheckedIOException`), one that holds another `src/main/java` would pass vacuously. Surefire's basedir and the sibling `HandWrittenDoubleScanTest` use the same idiom.
- No pom, `.properties` or `.schema.json` change; the byte-stable constraint holds. Done-when (d) holds: the two existing pin tests are untouched and pass.

**Layer 2 verdict:** findings — two minors

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | ADR `workflow-plan/021` Status line `:10` | any reader | "pins the landing axis to the variant the previous version binds, so none can change it" is unconditional, while the same ADR's later bullets (`:86-103`) state the shipped-default exception | minor |
| L3-2 | ADR 021 wiring statement | the plan that wires `merge` in the assembly | a merge of a plan bound to the shipped variant throws ("declared twice") on the real phase, so the wiring must special-case it; the ADR says the wiring plan "owes the recorded signal" and does not note the special case | minor |
| L3-3 | `plan-instance-header.schema.json:23` | any reader of the schema | the `plan_facts_digest` description still lacks the shipped-default case that the `CompositionInputs` Javadoc now states; the file is pinned byte-stable by this plan, so it belongs to a plan that may change the schema | minor |
| L3-4 | tripwire `LandingStepCompositionTest.java:333-337` | a wildcard import of `LandingStepComposition.*` for the nested `Merged` type, or a comment spelling `LandingStepComposition.merge(` | fails the test (false positive), documented as deliberate; reflection and an inline `/*c*/` comment inside the call slip through (negligible) | minor (info) |

Checked, no defect: no changed statement says "the defect/effect is refuted" (the only "refut" hits are the negations at ADR `:86,:88`, `workflow-plan.adoc:283`, Javadoc `:540`); nothing says the immunity holds for the shipped default without "where it can read one"; `merge` records no variant id (`Merged` holds the phase and the prunes, `LandingStepComposition.java:60-67`); "inert" holds (without a landing call site and without a merge, the landing axis changes only the digest and the prunes through `InstancePruner.bindVariant`).

**Open, disclosed and not fixed (the point of the plan):** the real effect, a plan bound to the shipped `landing.pull-request`, with no landing call, rebinding to `landing.main` at an immune event when the project or machine variant changes, stays OPEN: unpinned and untested (`landingImmuneKeepsTheFactsWhenThePhaseHoldsOnlyTheShippedSteps` asserts the gap, not a fix). It is inert only while `LandingStepComposition.merge` has no production caller; the tripwire watches this repository, the assembly is outside it. An unweighed alternative for the plan that adds the signal: the header schema describes `templates` as including "the bound axis variants the instance was composed from", and the composer fills it only for variants reached through a call (`composedUnits`, `PlanInstanceComposer.java:296-345`); recording the bound landing variant there would need no schema change.

**Layer 3 not shown by reading:** the lane's four failing-run logs, Sonar at the merged head, coverage and `verify` (the lane reports them green).

**Layer 3 verdict:** findings — four minors, no blocker, no major

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Dependencies | no new dependency, no `pom.xml` edit | conforms | not in the diff |
| CLAUDE.md Code Standards | no hand-written test double, no AAA comments, assertion messages 20-60 characters | conforms (read) | the tripwire uses no double; its message "PLAN-V2-288: a production caller of merge appeared" is 50 characters |
| Spec Standing Constraints | shipped `.properties` and `.schema.json` byte-stable | conforms | not in the diff |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1: L1-1, L2-1, L2-2, L3-4 (the tripwire's reach and probe coverage) | minor | `LandingStepCompositionTest:286-350` |
| M-2: L3-1 and L3-2 (the ADR Status line and the shipped-variant special case of the wiring) | minor | ADR `workflow-plan/021` |
| M-3: L3-3 (the schema description), owed to a plan that may edit the schema | minor | `plan-instance-header.schema.json:23` |
| M-4: the lane's rule-check deviations: the progress file lagged two review rounds, one mutation run was produced before the test commit existed, two commit subjects overstate (`d467b008` "exhaustive", `726970f2` "ADR 021 refuted") with history not rewritten | info | the landing message |
| M-5: the 286 landing's carried minors (vacuous control 2, "for that operation only" statements, guard-level interrupt test, stale baseline after a lost advance) and 278 L3-2 / L3-3, files untouched | minor | `landings/PLAN-V2-286.md` |

## Metrics and Anomalies

- Tokens: unknown (the harness measured none; the defect already tracked in `epic.md`).
- Duration: staged 2026-12-10, merged 2026-12-10 09:19 (about three hours of lane time); the lane's self-review ran four rounds and asked the operator once to continue past its three-round cap.
- Anomalies: every one of the 26 builds fell back to in-process (`unreachable`); CodeRabbit's check on the last head is `NEUTRAL` (quota), the qualifying review is on `b878e261` under the done exemption; Sourcery refused on quota.

## Routing and Merge Behavior

- Review: CodeRabbit reviewed `b878e261` (4 minors, every thread replied and resolved); optional Sourcery refused on quota. `unresolved_review_threads=0`, `review_body_findings_total=0`.
- CI/merge: merged through the queue as `4e2de43e`, read as the head of `origin/main` at the analysis time.
- Sonar: the landing says 0 open new issues and gate ok on `dab1cf7f`; not re-read against the merge head by this analysis (the Sonar read of merged heads stays an open point of the epic).

## Reconciliation Actions

- Queue row `PLAN-V2-288`: transitioned `running` to `shipped`, `pr` `#833`, `landing` `landings/PLAN-V2-288.md`, `plan_marshall_plan_id` `rb-v2-288-the-landing-pin-for-a-plan-on-the-shipped-variant`.
- `epic.md`: the landing-pin Open Defect entry (the PLAN-V2-265 latent defect) rewritten: PLAN-V2-288 shipped as branch (c), the effect stays open and latent, `[keep: owed_outside …]` (the assembly owes the signal and the production caller of the merge).
- The inbox message `rb-v2-288-the-landing-pin-for-a-plan-on-the-shipped-variant-001` consumed and archived, then the pair archived by `archive-plan`.

## Follow-Ups

- No fix plan: no blocker and no major. The one live exposure is disclosed in the code and the ADR, latent, and owed outside this repository (the assembly's wiring plan owes the recorded landing signal and must special-case the shipped variant).
- Surface drift: none unpredicted; 288 shared test trees with PLAN-V2-141 only as a directory prefix, no collision reported.
