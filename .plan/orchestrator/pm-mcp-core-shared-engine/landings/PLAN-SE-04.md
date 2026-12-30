# Landing Analysis: PLAN-SE-04 — The validator is split into checks

epic: pm-mcp-core-shared-engine
workstream: WS-03
pr: #1353 (merge commit `729a6150d`, 2026-12-30T08:57:55Z, 96 files, +7,074 / -3,293)

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 each finding is pinned before anything moves | shipped-as-specified | `f10d907df`; eight golden files, `VerifierGoldenTest`, `UnitGoldenTest`, `ComposedVersionsGoldenTest`; no golden file and no fixture changed after it |
| 2 one class for each rule, the general part apart from the plan part | shipped-modified | `5fff58585`; 19 classes in `verify.check` and `ConfigReachabilityCheck`, listed in `WorkflowValidator`; ADR workflow-verify/057. The order of some findings within one state changed (L2-1), and the split of Rule 11 is one of name (L2-3) |
| 3 the verifier no longer reaches into its callers | shipped-as-specified | `4fa739bbc`; `VerifyImportsTest`; `RemediationAction` and `RemediationOutcome` moved to `verify`; ADR workflow-verify/058 |

## Three-Layer Analysis

By reading, no build, no test run, no write.

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`) — reason: 49 old check methods had to be compared with 20 new classes, apart from every other reading. The orchestrator re-read the points marked (r) at `256b12047`; `pm-workflow/src/main` is unchanged since the merge.
- **Verdict:** layer 1 findings; layer 2 findings; layer 3 clean for the landing, one finding outside it (`SecretRedactor` of `pm-core`).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The golden files show that the order of the findings stays | checked (r) | refutes | No golden unit has a general and a plan finding of one state under one rule, so they cannot show it; ADR 057 point 7 says the same |
| L1-2 | Rules 13 and 14 are checks of the verifier | checked (r) | refutes | They are rules of the composition (`CompositionResult`, `CompositionChecks`) and have no constant in `VerificationRule`. PLAN-SE-05 named them as well and is corrected |
| L1-3 | 49 check methods, each in the new classes | checked | confirms | `WorkflowValidator.java:171-190`; found by name by the leaf, not counted again |

**Layer 1 verdict:** findings — 2. The three claim labels of the spec hold; no verdict is written, because the row is closed.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `GoldenFindings.java:96` | the three golden tests; a fixture without an entry fails the pinned counts | none | checked |
| 2 | `WorkflowValidator.java:171-190` | `RuleChecksTest.java:78` over `VerificationRule`, `:156` each rule reported by a fixture | "no test holds a unit with both" is not true (L2-1) | checked (r) |
| 3 | `VerifyImportsTest.java:45` | the same, with planted cases for the four callers | none | checked |

- **L2-1 (minor) (r).** The spec settles that the order of the findings stays. Within one state and one rule the general findings now come first (Rules 6, 9, 12). ADR 057 point 7 and the landing say that no test holds a unit with both: `RecipeRouteRefusalTest.CALLER` is one. The old validator reported the call of a recipe before the wrong scope (`729a6150d^` `WorkflowValidator.java:1655`, `:1664`), the new one after it (`CallContractCheck.java:166`, then `PlanCallContractCheck.java:140`). The test asks `anyMatch` and does not see it. What changes for a reader: `UnverifiedUnitException` names the first finding, so a call of a recipe is now introduced by "has scope PLAN, expected SUBWORKFLOW". No verdict changes.
- **L2-2 (minor) (r).** ADR 057 point 5 says that a general check names nothing of a plan. `CallContractCheck.java:466-476` asks for a `ModelJob` and says "only a task or an operator wait fills one".
- **L2-3 (minor) (r).** Rule 11: the general check `CycleBoundCheck` holds the limit of cycles alone; the generic rule, a cycle of states that do not rest is bounded, stands in `PlanCycleCheck.java:63-95`. The core has that rule (`verify.cycles`) and not the limit, so for PLAN-SE-05 the two stand the wrong way round. Carried into PLAN-SE-05 and PLAN-SE-07.
- **L2-4 (minor) (r).** ADR 058, first rejected alternative: "`verify` is among those the engine uses already" gives the baseline of `EngineImportsTest` as a permission. PLAN-SE-02 part 2 decides what the engine may import.

**Layer 2 verdict:** findings — 4, all minor.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| none in the landing | | | The leaf found no dropped branch, changed condition, exemption, prune handling, advisory, wording or shared state | |
| L3-1, **outside the landing** (r) | `pm-core/.../queue/SecretRedactor.java:647` `redactGrowing` | `--password "a token='-----BEGIN PRIVATE KEY----------BEGIN '\r\n\r\n-----END PRIVATE KEY-----"Authorization: a', ` (seed `1911197469004562200`) | An answer for the growing text is not the start of a later one, which its Javadoc and ADR core-build/009 promise. `ChatReply` shows these answers as they come | open, minor at least |

**Layer 3 not shown by reading:** whether the part shown too early in L3-1 holds characters of a secret. The landing quotes the text only up to its first line end; the full text and the seed stand in the build log of job `959ebd7b` (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-30-021356.log:670`). The build and the test runs are those of the lane and of CI.

**Layer 3 verdict:** clean for the landing; 1 finding outside it.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| spec, Settled | order and wording of the findings stay | deviates | L2-1; `TYPE_FITS` is ordered now where a hash set printed another order in each JVM, which is no loss |
| spec, Done when 1 to 3 | golden files, checks with their rule, import test | conforms | as above |
| R05, R06, R08, R11 | documents in the pull request, guides and ADRs, own lines, ADR numbers | conforms | ADR 057 and 058; `workflow-verify.adoc`; `Traceability.adoc` |
| CLAUDE.md, Quality | no assertion weakened, no new double, no dependency | conforms | changed tests follow a constructor or a type; no `pom.xml` in the diff |
| R18 | Sonar read at the head | conforms | read again by the orchestrator, 2026-12-30: 0 open for the pull request |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| L2-1, L2-2, L2-4 | minor | as above |
| Eight members of `UnitGraph` are public without a reader outside `verify` | info | `verify/UnitGraph.java:49` |
| The switch that writes the golden files anew asserts nothing; no configuration sets it | info | `verify/GoldenFindings.java:86` |
| Some messages of the verifier match no golden line (the leaf estimates 36 of 143) | info | `verify/golden/` |
| Two unrouted outcomes of a question are listed in an order that changes with the JVM (older than this plan) | info | `verify/QuestionClass.java:33` |

## Metrics and Anomalies

- Tokens: unknown (the harness measured none), so `inbox landing-check` answers `complete: false` for `total_tokens` alone. By the operator's rule of 2026-12-21 this is no defect.
- Model: claude-fable-5-2; plugin 0.1.2361.
- Anomalies: the queue of the build server, 20 to 60 minutes before nearly every build.

## Routing and Merge Behavior

- Review: read again 2026-12-30T09:40:56Z: 0 unresolved threads and 3 findings in bodies, as the landing says. 3 handled: the progress file names one commit for them (`00fe9def1`), without a `finding:` line each; not re-verified one by one. Sourcery declined by size.
- CI/merge: merge queue after #1354, in the order the sessions agreed; the runs of `main` at `729a6150d` are green.
- Collision with PLAN-SE-02 that the gate did not predict: `RemediationAction` moved below the engine's three callers of it, and the import baseline of #1354 got three lines. Both specs named the two types; the sessions settled it.
- Halt-answer provenance: one question, the skew of the executor, answered by the user ("regenerate").
- Sonar: 0 open, as the landing says.

## Reconciliation Actions

- [x] row `status` → `shipped`, `pr` 1353, `landing`, `plan_marshall_plan_id` stamped
- [x] `epic.md` reconciled: the annotation, the watches
- [x] PLAN-SE-05, -06 and -07 corrected at `256b12047`
- [x] resume anchor written, `queue-view.md` regenerated, the pair archived

## Follow-Ups

Routed by the profile `default`, _Handling leftovers_:

- L3-1 is reported to the operator and sent to `pm-mcp-core-closure`, whose plans built the redactor (PLAN-CL-80, -114, -116). No plan is staged.
- L2-3 is folded into PLAN-SE-05 and PLAN-SE-07; no new file surface.
- The turn of the engine's imports of `verify` is PLAN-SE-02 part 2, running.
- PLAN-CL-122 of `pm-mcp-core-closure` waited for this landing; told in the same message.
- A golden entry for the composer without rules (the reviewer's request): stays here.
