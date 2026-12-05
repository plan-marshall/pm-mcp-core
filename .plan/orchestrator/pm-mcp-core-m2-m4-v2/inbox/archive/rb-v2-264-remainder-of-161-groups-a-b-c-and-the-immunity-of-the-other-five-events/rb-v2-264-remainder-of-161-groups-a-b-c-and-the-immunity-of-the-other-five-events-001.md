envelope_version=1
sender_type=plan
sender_id=rb-v2-264-remainder-of-161-groups-a-b-c-and-the-immunity-of-the-other-five-events
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T22:43:27Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-264-remainder-of-161-groups-a-b-c-and-the-immunity-of-the-other-five-events
epic=pm-mcp-core-m2-m4-v2
pr=#749
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=1
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced).

## Deliverables

Deliverable 1 is fully met; deliverables 2 to 4 are not. The partial landing was merged on the operator's explicit
selection ("merge partial, then continue").

### D1 — the immunity of the seven events and the residue of the 263 landing (met)

| Done-when | Verdict | Test | Order | Failing run | Commit |
|---|---|---|---|---|---|
| The pin covers the five other events, with a test per event | met | `PlanInstanceComposerTest.landingImmuneKeepsTheAdmittedVariant` (7 literal events) | mutation-after | `c07ee6c61`, log `5f67470d678746d1aa343e0ab09ef640` | `c07ee6c61` |
| The texts agree with the code (R14) | met | `09-plan-instance.adoc`, ADR `workflow-plan/021`, `workflow-plan.adoc`, class Javadoc, `plan-instance-header.schema.json` | none | — | `c07ee6c61` |
| The two side effects are stated | met | the three documents and `PlanFacts.withBoundVariant` | none | — | `c07ee6c61` |
| The composed-files branch has a test | met | `PlanInstanceComposerTest.previousLandingVariantReadsComposedFiles` | mutation-after | `c07ee6c61`, log `9ec24c8586394bd792d703aaf44adbc5` | `c07ee6c61` |
| `nextFreeTaskId` is driven by a test | met | `ScenarioReplayRunnerTest.shouldSkipAnOccupiedId` / `shouldWrapAboveTheUnsignedTop` | mutation-after | `c07ee6c61`, log `71b102b7a8b84c59a0f5662981d0cc32` | `c07ee6c61` |

### D2 — group A (not fully met)

| Item | Verdict | Evidence |
|---|---|---|
| 54(j) | met | two fixes (`PlanInstanceVersions.subUnit` digest check; `WorkflowEngine` constant) with `PlanInstanceResourcesTest.mismatchedTextReadsEmpty` (mutation-after, failing log `43e719badd9542ca9334068a976f5de4`), and four leads read and recorded |
| 34(c) | met | `AdditionalRulesTest.subWorkflowOptionalAndFallbackInputsMayBeOmitted` (mutation-after, failing log `b161219b074d46599b3006c69825d81d`); the `?` omission was already covered through `message`/`files`; the `attempts` default makes the assertion correct |
| 52(c) | met | the walk model documented; `base_branch`/`envelope_budget_tokens` classification is consistent; the `../pm-runtime` path is documented as the module-base read |
| 79(a) | met | already stated in `09-plan-instance.adoc:24` |
| 79(b) | met | `InputBindingTest.shouldRefuseOneSlotBoundTwice` (mutation-after, failing log `9f4f545f21cb416da5d3c59f61223ac6`) |
| 79(c) | met | ADR `workflow-verify/039` states the k=1 measurement and that the k² path is not measured |
| 79(d) | met | `WorkflowValidatorTest.shouldPassTwoReadersOnExclusiveBranches` (mutation-after, failing log `cf3856aaee994ec0b34c9c99bf6ce27e`) and the role-name test already at head |
| 79(e) | met | lone CR refused, CRLF admitted, ADR `workflow-input/006` and the tests agree |
| 79(f), 79(i) | met | the staging-set contract in ADR 006 and the skipped optional fallback in `workflow-engine.adoc` |
| 79(j) | met | read and recorded: the double report and the contains-style assertions are test-quality items; the undeclared surfaces are history |
| 12(a) | cut, with its reason | the operator's 2026-12-01 guard selection is named; `requireDominatorsOf` takes dominance over every starting state, so no plan-phase state dominates every execute target (`phases.init`'s land lane and finalize's re-entry) — the substantive reason of the 243 landing holds |
| 52(b) | owed outside | PLAN-V2-15's spec (the ledger) |
| 52(d) | cut | needs 52(a), a DSL decision outside this deliverable |
| 79(g), 79(h) | not shown by reading | Windows-only path forms and a real JGit deletion measurement |
| 80(e) | not measured | a crafted worst-case cycle unit is owed; the lead stands in ADR 043/045 |

### D3 — group B (partial)

Met: `51(d)` (duplicate call-site refusal in `store-schemas/14` and the guide), `51(f)` (unit-naming message with
`DiffSummaryTest.unchangedNestedCeilingNamesItsUnit`, order none), `40(c)` (`OnboardingAspect` documented), `40(d)`
(`PlanAxisLevels` dead checks removed; the `MachineSettingsStates` constants recorded, not deleted), `40(e)`
(`MachineSettingsStatesTest.verifyProvidersConflict` mutation-after, failing log `4d49e879833d44ac8a4d3754cc7eb91d`,
ADR `runtime-config/008`), `53(f)` (the enrolment-primitive wording), `40(g)` (no statement falsified by this diff).

Not started: `38(d)(e)(g)(h)`, `51(a)(b)(c)(e)(g)`, `53(c)(e)(g)`, `40(f)`.

### D4 — group C

Not started: `71(a)-(e)`, `78(a)-(g)`, `84(a)-(f)(h)(i)`.

### Build

`verify -pl pm-core` 6021 tests (log `f7a929138d5f4c9ca7dcfb61b3282732`), `verify -pl pm-workflow` 3263 tests
(log `875e9f51ab9b4853909ff070aac61708`), `verify -pl pm-runtime` 3165 tests (log `9c87ca5ea9ec488a931e1c7d9f0a40c5`),
`verify -Ppre-commit -DskipTests` (log `4964c409b04a4b659f90671e3f5bca81`); CI green at `047c4da1f`.

## Personas and skills

- Persona applied: `persona-implementer` for every deliverable (the spec's own declaration); `persona-code-reviewer`
  was not applied through the lane's self-review (see the rule check).
- Skills loaded as standards: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`,
  `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- Skills added for surface drift: none.

## Hypotheses

- The assembly supplies facts pinned to the version in force at the five other events — not shown by reading in this
  repository (owed outside, `plan-marshall-mcp`); the answer (A) does not rest on it.

## Findings

- The lane's self-review round was not dispatched (rule break, below); the review bots' findings were triaged and
  handled: 14 threads, all answered and resolved.
- Sourcery's `PlanAxisLevels` null-handling finding was refuted (the builder guards null; the tests pass).
- Sourcery's production-ID finding is answered: the item names `ScenarioFixtures.nextQueueTaskId`'s fixture, not the
  production creator.
- Sourcery's corrupt-sub-unit finding is answered: the fail-closed read is the item; repairing a corrupt
  content-addressed file is a separate store concern.
- The traceability/watch update is owed with the remainder (the pull request is partial).

## Reviewers

| Reviewer | Result | Head | History |
|---|---|---|---|
| coderabbit (required) | reviewed | `f22be3e8b` | reviewed with 2 minor findings, both fixed in `047c4da1f`; the `review_complete_after_handling` exemption applies; the 14 threads are resolved |
| sourcery (optional) | reviewed | `f22be3e8b` / `047c4da1f` | 6 findings, triaged: fixed or answered with a reason |

## Operator questions

1. "PLAN-V2-264 question 1 — how should the immunity of the five other events be made true?" options (A) Enforce it
   [Recommended], (B) State it; selected "(A) Enforce it".
2. "How should I proceed?" options continue group A, land the partial, stop; selected "Continue group A to completion".
3. "Remaining D3/D4 work" options continue, land the partial; selected "Continue D3 then D4".
4. "Merge the partial?" options merge partial, keep working, stop; answered "merge partial, then continue".

## Rule check

- **The lane's self-review round (section 5) was not dispatched.** The review bots covered the diff, but the required
  `persona-code-reviewer` sub-agent round was skipped; the facts block reports `self-review:budget-exhausted` rather
  than a false `clear`.
- Shell file operations that the rules forbid: two `ls` calls (listing `.plan/temp/...` and
  `pm-runtime/doc/adr/runtime-config/`) and one `wc -l` over four files. The file contents were read with the Read tool.
  No `cat`, `grep`, `find` or `sed` was used on repository files.
- Build-server: one bound expiry on the full `verify -Ppre-commit` (502 s) and one on the full-reactor `package`
  (302 s); both continued with the split form (per-module `verify` and `verify -Ppre-commit -DskipTests`).
- No restarts, no killed sub-agent, no re-dispatch; no sub-agent was dispatched at all.
- `spec_source=ledger_worktree`, no `spec_differ`; `executor-skew` verdict `match` (0.1.2235).
- Guard: none on this harness (unenforced).

## Build server

Setup preflight `ready` (registered, version 1). Builds: 1 `daemon_longpoll` test-compile, 1 `daemon_longpoll`
module-tests bound expiry, 1 `daemon_longpoll` quality-gate bound expiry, 3 routed per-module `verify` runs, 1 routed
`verify -Ppre-commit -DskipTests`, plus the earlier targeted runs. No killed job. Fallbacks: `degraded` for the two
bound expiries, with the split form named above.

## Residue

The remainder is staged for the orchestrator: group A's recorded cuts (`12(a)`, `52(b)`, `52(d)`, `79(g)(h)`, `80(e)`),
group B's unstarted code items (`38`, `51(a)(b)(c)(e)(g)`, `53(c)(e)(g)`, `40(f)`), and all of group C (`71`, `78`,
`84(a)-(f)(h)(i)`). The operator asked to continue after the partial merge; that continuation needs a new branch from
the merged `55ca80ef`.
