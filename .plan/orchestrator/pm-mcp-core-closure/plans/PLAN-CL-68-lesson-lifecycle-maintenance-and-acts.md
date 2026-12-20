# PLAN-CL-68: The lesson lifecycle, second half: maintenance submits, the retention sweep, the operator acts, the stalled population

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: lesson-lifecycle

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-68-lesson-lifecycle-maintenance-and-acts.md` and is queued as one row file, `queue/PLAN-CL-68.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R16, R19, R20, R22. (R10: each act and its refusal is proved by a test that fails first; R12: a record for a removal or an act that logs; R16: `RetiredLessonBodiesSweep` and `PeriodicSweep` are `pm-runtime`.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the lesson store section), `pm-runtime/doc/developer/runtime-start.adoc` (the retention step); ADRs in `pm-core/doc/adr/core-store/` and `pm-runtime/doc/adr/runtime-start/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the second half of the lesson lifecycle on top of PLAN-CL-67: the maintenance submits that only a recipe the operator starts may issue (merge, supersede, retire), the retention removal of the body of a retired lesson, the operator's acts on a lesson that the store cannot decide alone (accept an out-of-band edit, retire a `present_unreadable` lesson, release a stale claim once the repaired lesson resolves `found`), and the population of lessons with a stale claim that the lesson-cleanup recipe works over. The verbs, the recipe unit and its review task are owed outside.

## Provenance

- Package `lesson-lifecycle` T4 (maintenance submits) = deliverable 1; T5 (retention sweep) = deliverable 2; T6 (operator acts) = deliverable 3; T7 (`stalled_lessons`) = deliverable 4.
- The upstream release, the audience and the recurrence (T1 to T3): PLAN-CL-67.
- Carried watch guards: PM-WATCH-STORE-14, PM-WATCH-STORE-15, PM-WATCH-STORE-16, PM-WATCH-STORE-34 (an explicit, tombstone-preserving retirement of an unreadable lesson; a release or retirement never acts on a lesson read as absent).

## Deliverables

1. **The maintenance submits (T4).** `submit merge (ids, into)` appends the merged lessons to `merged_from[]` of `into`, replaces its body as a new revision and retires each merged lesson with the verdict `merged` and `into`; `submit supersede (id, by)` retires `id` with the verdict `superseded` and `into: by`; `submit retire (id, verdict)` retires with the given verdict from the closed set (`completely_covered` also requires its `covering_clause` and a concrete `covering_input`). Each is one transaction under the lesson store lock on unclaimed lessons resolved `found`; a claimed lesson is refused `lesson_unavailable` naming its state. The corpus routing campaign records one disposition per lesson (`routed`, `reclassified`, `retired`), is a no-op on unchanged input keyed on the duplicate key, and reports the population delta when it differs between derivation and action. Done when: each submit changes exactly the files the specification states (fails at `820d9a5c`: only `revise` and `retire` of a single lesson exist), a claimed lesson and a lesson not resolved `found` refuse with their state and change nothing, the re-run on unchanged input changes nothing, and a population that differs reports added and removed ids without adopting them.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The retention sweep of a retired lesson's body (T5).** This deliverable is the single owner of the sweep of retired lesson bodies (`RetiredLessonBodiesSweep`); `PLAN-CL-29` no longer builds or lists it. After `retention.retired_lesson_bodies_days` the body of a retired lesson is removed whatever the verdict, the front matter and the file staying; the removal is a step of the periodic sweep that selects by the recorded retirement, not by a file's age, and never touches an active, claimed or unreadable lesson. The step follows `PLAN-CL-29`'s evidence and list-apply contract: it names each removal with its evidence for the listing of `pm-operator sweep`, the run removes exactly what the listing named over the same evidence, and each removal is its own transaction with one audit record. Done when: a retired lesson older than the window loses its body and keeps its front matter and its digest entry consistent, a younger one and an active one keep theirs (the boundary day both ways; fails at `820d9a5c`: no retention step exists, `SweepStep.Name` has `PENDING_ENTRY_RECORDS` only); a body removed once is not removed again and the sweep reports it as done; every removal is logged by its `LogRecord` and the audit record is written; the listing of the step names exactly the bodies its run removes (the list-apply equality).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java-cui:cui-logging, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The operator's acts on a lesson (T6).** `accept-edit` of a lesson whose file differs from its sidecar entry: it shows the path and the recorded and the current size and SHA-256, re-baselines that lesson's entry (`ScopeIntegrity.rebaseline`) and records the action in the audit log; the retirement of a `present_unreadable` lesson by an explicit act, which replaces the unparseable front matter by a minimal valid one (`lesson_id` from the file name, `title` and `component` `unknown`, `retired.lesson_state: present_unreadable`) and keeps the original bytes as the body; the release of a stale claim accepted only once the repaired lesson resolves `found`, refused before. Done when: an edited lesson is listed as a breach until the act, `source-lesson` style reads fail for it with its state, and after the act it resolves `found` with an audit record (fails at `820d9a5c`: `LessonStore.retire` acts on `found` lessons only, `LessonStore.java:431-450`, and no acceptance exists); the retirement of an unreadable lesson keeps its original bytes verbatim and a retirement of a lesson that is not unreadable refuses; a release before the repair is refused and the control after the repair is accepted.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The `stalled_lessons` population (T7).** The lessons with a stale claim (a claim of a `present_unreadable` lesson), listed with the claiming plan and the raw file, the population the recipe `lesson-cleanup` decides per lesson; a lesson whose file presence differs from its listing is reported by its own state and never omitted or read as absent; the store-resolution discriminator accompanies every zero result so that an empty list says whether the store was resolved and scanned. Done when: a store with one stale claim, one healthy claim and one unclaimed lesson lists exactly the first (fails at `820d9a5c`: `LessonStore.claims()` returns the unreadable ids unseparated from the claimed lessons), an empty result carries the discriminator, and a lesson the claim of a ended plan still names is listed with that plan.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. An upstream arch-constraint lesson recurs, and a duplicate pair stays releasable (leftover of PLAN-CL-67, verify first, tests first R10). (a) Verify first: re-read ArchConstraintRecurrence.matches (ArchConstraintRecurrence.java:249-251, which accepts status active only) and UpstreamRelease's duplicate refusal (UpstreamRelease.java:92-94 and the comparison at :168-180, which excludes only retired) at the head of main; say in the progress note what they cover now and build only the rest. (b) A second add of an arch-constraint with the same (component, rule) reinforces the existing lesson when that lesson is upstream_pending as well as when it is active, so one upstream-bound rule never yields two upstream_pending lessons; a retired lesson is never reinforced. (c) The duplicate refusal of a release names the other lesson and leaves one way out that is built here: releasing the first of a duplicate pair is refused while the second is live, and retiring one releases the other (state which of the two is the way out in the ADR; the pair must never be unreleasable for both). (d) One ADR records both decisions (R11: the next free number of pm-core/doc/adr/core-store at outline time, the number 133 is already used twice).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

Done when: a second add with the same component and rule, on a shipped component, reinforces the upstream_pending lesson created by the first (recurrence count 2, one lesson in the store) (fails at 83d41e9e2: matches() accepts status active only, so a second upstream_pending lesson is created); the same add against a retired lesson creates a new one (matched control); with two duplicate lessons live, releasing either is refused with the other named, and after retiring one the other releases (fails at 83d41e9e2: both stay refused); the tests use a catalogue that classifies the component as shipped, not the empty catalogue of the existing recurrence test; the ADR number is unique in its directory.

Documentation inside the deliverables (R06): the lesson-store section of `core-store.adoc`, the retention step in `runtime-start.adoc`, one ADR per decision (the retention step selects by the recorded retirement, within the retention kind of step that `PLAN-CL-29`'s ADR records; the explicit retirement's tombstone), the Traceability rows (PM-WF-31, PM-IMPL-7, PM-SEC-1), the watch items PM-WATCH-STORE-14 to 16 and 34 deleted where covered, the package file `lesson-lifecycle.adoc` deleted when T1 to T7 are built, the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` and the integration tests of `pm-core` and `pm-runtime` (targeted `-Dtest`, per-module, with `--timeout`). The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- Out of scope: the creating submit, the audience, the upstream release and the recurrence (PLAN-CL-67); the lesson claim and its end (PLAN-CL-60); the lesson as a start source (PLAN-CL-59).
- **Owed outside (plan-marshall-mcp):** the recipe `lesson-cleanup` and its review task unit, `lessons.pmwf` and its `lessons.review` task, the `pm-operator accept-edit lesson` verb and the sweep verb `pm-operator sweep --apply`. **Owed outside (pm-mcp-clients):** the clients' act surface.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 3, D-2/G-5, ~85 %): Deliverable 2 is the single owner of the retired-lesson-bodies sweep (`RetiredLessonBodiesSweep`); `PLAN-CL-29` no longer lists it (its deliverable 1 drops the retired lesson bodies).
- Orchestrator (2026-12-11, grilling pass 4, G-22, ~70 %): deliverable 2's step follows `PLAN-CL-29`'s evidence and list-apply contract (one evidence pass for listing and run, one audit record per removal); the overlap with `PLAN-CL-29` (`SweepStep`, `PeriodicSweep`, `runtime-start.adoc`) is declared (the "no edge" of this line is revised by K-4 below).
- Orchestrator (2026-12-11, grilling pass 5, K-4, ~80 %): hard edge PLAN-CL-68 → PLAN-CL-29; deliverable 2's list-apply equality needs `PLAN-CL-29` deliverable 3's sweep run surface and listing, which `SweepStep` lacks at the head (`name()` and `run(projectId, at)` only).
- ADR rule (R11): the next free number of each directory at outline time.
- The lesson store is never wiped or bulk-mutated; a removal answering `absent` is reported with the store-resolution discriminator and never retried automatically.
- `lesson-front-matter.schema.json` stays byte-stable; no dependency or plugin is added.

## Claim Labels

- OBSERVED: `LessonStore` offers `revise` (`:381`), `retire` for a lesson resolving `found` and unclaimed (`:431`), `claim`, `release`, `endClaimApplied`, `claims()` with `Claims(claimed, unreadable)` (`:345, 639`); no merge, supersede, acceptance, retention or stalled-population method exists.
- OBSERVED: `Retired.LessonState` already has `FOUND` and `PRESENT_UNREADABLE` (`LessonFrontMatter.java:752`) and the codec carries the member; `ScopeIntegrity.rebaseline` exists in `core.store` (`PendingEntryStore.java:52` cites it as the re-baseline).
- OBSERVED: `SweepStep.Name` has the single member `PENDING_ENTRY_RECORDS` (`pm-runtime/.../start/SweepStep.java`), and the step's contract selects from positive evidence of the end and never from an age; a retention step selects from the recorded retirement; the amendment of the `SweepStep` contract for the retention kind (positive end evidence plus a recorded instant older than the window) is `PLAN-CL-29` deliverable 1's, recorded in its ADR (D-10), and deliverable 2's step is of that kind.
- OBSERVED: `retention.retired_lesson_bodies_days` is a registered key (`EffectiveConfigKeys.java:183`).
- HYPOTHESIS: the removal of a body leaves a front matter that the codec still reads and a digest entry that stays consistent. Verify-first: `LessonCodec`, the schema (`body` is not required after retirement?) and `doc/specification/store-schemas/10-job-and-lesson-records.adoc` Retirement; if the schema requires a non-blank body, the specification and the codec are corrected in this plan and the correction is named.
- HYPOTHESIS: the periodic sweep can host a retention step beside the residue steps. Verify-first: `PeriodicSweep.java`, `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc#periodic-sweep` and the retention kind `PLAN-CL-29` deliverable 1 added to the `SweepStep` contract (landed first by the edge, D-10); this plan does not amend the contract itself.
- HYPOTHESIS: the stale claim population is a read of `claims()` split by state. Verify-first: `LessonStore.Claims` and the resolver's four states.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java` — acceptance, explicit retirement, stalled population
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/LessonMaintenance.java` (new) — deliverable 1
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/LessonOperatorActs.java` (new) — deliverable 3
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/StalledLessons.java` (new) — deliverable 4
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LessonCodec.java` — a body-less retired record, if the verify-first requires it
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LessonResolution.java` — read
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/RetiredLessonBodiesSweep.java` (new) — deliverable 2, its single owner (D-2/G-5)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/SweepStep.java` — the step name
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/PeriodicSweep.java` — the step registered
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/LessonMaintenanceTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/LessonOperatorActsTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/StalledLessonsTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/RetiredLessonBodiesSweepTest.java` (new)
- OBSERVED: `pm-core/doc/developer/core-store.adoc` — the lesson store section
- OBSERVED: `pm-runtime/doc/developer/runtime-start.adoc` — the retention step
- OBSERVED: `doc/implementation-watch/store-schemas.adoc` — covered items deleted
- OBSERVED: `doc/plans/lesson-lifecycle.adoc` — deleted when done
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/log/CoreLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-core.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ArchConstraintRecurrence.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/UpstreamRelease.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ArchConstraintRecurrenceTest.java` [append]
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/UpstreamReleaseTest.java` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-67, PLAN-CL-29
- Waits outside this epic: none.
- Sequencing: PLAN-CL-67 edits `LessonStore.java` for the reinforcement only; this plan adds the acts and the stalled population there and rebases on it. PLAN-CL-60 deliverable 4 (the end of the claim; the refusal states are `LessonStore.claim`'s, shipped, grilling pass 3 G-4) and PLAN-CL-82 deliverable 3 (the claim's write and recovery in `start.create-scope`, `LessonClaimReconciler`) read `claims()`: the stalled population (deliverable 4) must keep `Claims` backward-readable for their use.
- Overlap: `LessonStore.java` with PLAN-CL-67, PLAN-CL-59, PLAN-CL-60, PLAN-CL-82; `RuntimeLogMessages.java` and `PeriodicSweep.java` with every plan that adds a sweep step; `SweepStep.java`, `PeriodicSweep.java` and `runtime-start.adoc` with PLAN-CL-29 (its residue steps and its run surface, whose evidence and list-apply contract and amended `SweepStep` contract deliverable 2 follows, G-22, D-10; PLAN-CL-29 lands first by the edge, K-4).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-68-lesson-lifecycle-maintenance-and-acts.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
