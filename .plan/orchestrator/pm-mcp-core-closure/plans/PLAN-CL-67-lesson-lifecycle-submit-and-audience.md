# PLAN-CL-67: The lesson lifecycle, first half: the creating submit, the audience, the upstream release, the recurrence of an arch-constraint

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: lesson-lifecycle

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-67-lesson-lifecycle-submit-and-audience.md` and is queued as one row file, `queue/PLAN-CL-67.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22. (R10: each rule of the lesson store is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the lesson store section); ADRs in `pm-core/doc/adr/core-store/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

The lesson store (record, codec, resolver, id allocation, revision, retirement, claim, release, end of a claim) is shipped; this plan builds the first half of what lives around it. A lesson is created by one transition only, `submit:lesson`, which validates its parameters, records the sources from the creating transition and stamps the tool version and the audience; the audience classification and the upstream release (the rendered issue body, duplicate detection, the `promotions[]` entry) follow; an `arch-constraint` add that matches an active lesson reinforces it instead of allocating a new one, and a quiet one retires by the operator's sweep. The operator verbs and the units are owed outside; the second half (maintenance, retention, operator acts, the stalled population) is PLAN-CL-68.

## Provenance

- Package `lesson-lifecycle` T1 = deliverable 1; T2 = deliverables 2 (classification) and 3 (upstream release); T3 = deliverable 4.
- Carried watch guards: PM-WATCH-STORE-19 (no label or override member in the front matter; the precision measure stays the item's), PM-WATCH-CLI-4 (a release renders and makes no provider call), PM-WATCH-STORE-20, PM-WATCH-STORE-34, PM-WATCH-STORE-58 (shared with PLAN-CL-60).
- Package T4 to T7: PLAN-CL-68.
- The calls of `start.create-scope` and of the plan end to the lesson store (the package's own `Left out`): the claim's write and its recovery inside the `start.create-scope` sequence are PLAN-CL-82 deliverable 3's; PLAN-CL-60 deliverable 4 keeps the end of the claim; the refusal states are shipped in `LessonStore.claim` (G-4) (Orchestrator (2026-12-11, grilling pass)).

## Deliverables

1. **The creating transition `submit:lesson` (T1).** The only writer that creates a lesson: it validates the submitted members (`title`, `component`, `category` of `bug|improvement|anti-pattern|arch-constraint`, `rule` required for `arch-constraint` and absent otherwise, `remedy` with its kind, `provenance` where the transition does not determine it, `body` of 1 to 16384 characters), records the lesson's `sources[]` from the creating transition (the plan and the findings, jobs or landing it names, every reference resolved by the server and never a caller path), stamps `tool_version` from the runtime's release version, derives `audience` (deliverable 2), sets `derived_from_untrusted` where the writing task was given untrusted text or the plan counts as having read third-party content, and writes the file atomically as revision 1 through `LessonStore.create` in one transaction with the id allocation. `LessonStore.create` (public at `LessonStore.java:160`) becomes package-private, so that the submission class beside it in `core.store` is its only production caller (its tests are in the same package, and the one test outside it, `PlanEndActsTest.createLesson` of `pm-workflow`, creates its lesson through the submission). No submit parameter chooses a store or a route, `tool_version` or `audience`. Done when: a lesson is created only through the transition (`LessonStore.create` is not public, and no production class outside `core.store` names it) and each refusal (a blank body, a `rule` on a non-arch category, a missing `rule`, a body over the bound, a caller path as a source reference) is returned without a write (fails at `820d9a5c`: no transition class exists, only `LessonStore.create`); the written lesson carries the stamped version and the derived audience; a task given untrusted text writes `derived_from_untrusted: true` and a clean task false (matched control); the front matter carries no `golden_label`, `labelled_at`, `audience_override` or `tool_version_override` (PM-WATCH-STORE-19).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The audience classification (T2).** A lesson's `audience` is `upstream` iff its `component` names a component the distribution ships (a built-in skill, recipe or finalize-step identifier from the compiled-in catalogue); every other component, including a project-prefixed one (`api-sheriff:maven-build`) and one without a bundle prefix (`integration-tests`), is `local`; the classification never inspects the repository layout; an `upstream` lesson is created `upstream_pending`. Done when: a table test over a shipped component, a project-prefixed one, an unprefixed one and a case-variant of a shipped one classifies each as stated (fails at `820d9a5c`: `LessonStore.NewLesson` takes the audience as a caller's input and nothing classifies); a consumer's own prefixed component stays `local`; the classification reads the catalogue it is given and no file of the repository.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The upstream release (T2).** The operator's release of an `upstream` lesson: it renders the issue body from the stored record only (body, `component`, the producing `plan_id`, the recorded `tool_version`, never values sampled at release time), detects duplicates by (`component`, normalised `rule`) for `arch-constraint` lessons and (`component`, normalised `title`) for every other category with the compared population (count and ids) in a `no_duplicate` verdict, appends a `promotions[]` entry, makes no provider call and leaves the lesson `upstream_pending`; a `local` lesson is refused `audience_mismatch` stating its audience and changing nothing; a lesson with a matching destination is reported `already_promoted`. Done when: a release of an `upstream` lesson returns the rendered body and writes the `promotions[]` entry with no provider call (fails at `820d9a5c`), the matched control being the body carrying the lesson's text; a `local` lesson is refused `audience_mismatch` and its file is byte-equal; two lessons on one component with different titles are no duplicates and two with one normalised title are.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The `arch-constraint` recurrence and its quiet-window retirement (T3).** An add whose `rule` matches an active `arch-constraint` lesson reinforces it (increments `recurrence_count`, refreshes `last_seen`) instead of allocating a lesson; the quiet-window retirement, an act of the operator's sweep and never of the automatic one, retires every active `arch-constraint` lesson whose `last_seen` is older than `retention.arch_constraint_quiet_days` with the verdict `obsolete`, leaving a claimed lesson alone. The act is exposed as a function over the lesson store (the candidates with their evidence, and the apply over the same evidence); `PLAN-CL-29` deliverable 3's sweep run surface (`pm-operator sweep`, `--apply`) calls it through a port, with no edge; this deliverable builds no sweep surface. Done when: a second add with the same `rule` reinforces the first and a different `rule` creates a lesson (fails at `820d9a5c`: no recurrence logic exists); a lesson `last_seen` inside the window survives the sweep and one outside is retired `obsolete` (the boundary day both ways); a claimed lesson is refused with its state.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

Documentation inside the deliverables (R06): the lesson-store section of `core-store.adoc`, one ADR per decision taken (the submit as the single writer; the duplicate key), the Traceability rows (PM-WF-31, PM-IMPL-2, PM-ARCH-2), the watch items PM-WATCH-STORE-19 and PM-WATCH-CLI-4 deleted where their guard is a test, the package file `lesson-lifecycle.adoc` trimmed, the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` (targeted `-Dtest`, per-module, with `--timeout`). The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- Out of scope: maintenance submits, the retention sweep, the operator acts, the stalled population (PLAN-CL-68); the claim and its end (PLAN-CL-60); the lesson as a start source (PLAN-CL-59).
- **Owed outside (plan-marshall-mcp):** the units `finalize.lessons-author` and `lessons.pmwf`, the `submit:lesson` link wiring and the `pm-operator lesson release` and `sweep --apply` verbs (the sweep's run surface itself is `PLAN-CL-29` deliverable 3's); the compiled-in catalogue of shipped components that the classification reads (its registry is the assembly's). **Owed outside (pm-mcp-clients):** the verbs' client surface. **Owed outside:** the filing of an upstream lesson by the runtime (later improvement L-87).
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 4, G-20, ~70 %): deliverable 1 makes `LessonStore.create` package-private, so the submission is the single production writer that creates a lesson.
- Orchestrator (2026-12-11, grilling pass 4, G-21, ~70 %): deliverable 4's quiet-window retirement is exposed as a function (candidates with evidence, apply); `PLAN-CL-29` deliverable 3 calls it through a port from the operator's sweep; no edge.
- ADR rule (R11): the next free number of `pm-core/doc/adr/core-store/` at outline time.
- `lesson-front-matter.schema.json` stays byte-stable; no dependency or plugin is added; the lesson store is never wiped or bulk-mutated.

## Claim Labels

- OBSERVED: `LessonStore.create(transaction, lessonId, NewLesson, clock)` (`LessonStore.java:160`, public) writes revision 1 and derives `status` from the given `audience`; it has no production caller, and its callers are tests: those of `core.store` (`LessonStoreTest`, `LessonClaimTest`, `LessonRevisionTest` and others) and three tests in `pm-workflow` — `PlanEndActsTest` (`:581`; its `createLesson` helper was at `:448`), `StartSourceLessonLocalTest` (`:129`) and `StartSourcesTest` (`:537`) — which a package-private `create` stops compiling, so those tests create their lessons through the new submission (re-grounded 2026-12-18 at `a69fa7afc`, cleanup: two more `pm-workflow` callers than first counted); `NewLesson` carries `audience` and `toolVersion` as inputs (`:611`); no class classifies an audience or stamps a version.
  - verdict: contradicted | checked_at: a69fa7afc | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: LessonStore.java:160 public create has no production caller, but test callers outside core.store are PlanEndActsTest:581, StartSourceLessonLocalTest:129 and StartSourcesTest:537 (pm-workflow)
- OBSERVED: the front matter carries `audience`, `promotions`, `recurrenceCount`, `lastSeen` and `lastFilingFailure` (`LessonFrontMatter.java:65-68`); no code reinforces a recurrence (`LessonStore` has no such method) and no class renders an issue body.
  - verdict: corroborated | checked_at: a69fa7afc | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: LessonFrontMatter.java:65-69 members; no reinforce method; no lesson issue-body renderer
- OBSERVED: the retention keys `retention.arch_constraint_quiet_days` and `retired_lesson_bodies_days` are registered (`EffectiveConfigKeys.java:183-184`; `local-config.schema.json:187-188`).
  - verdict: corroborated | checked_at: a69fa7afc | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EffectiveConfigKeys.java:164-165; local-config.schema.json:151; CompiledDefaults.java:93-95
- OBSERVED: `SweepStep` (`pm-runtime/.../start/SweepStep.java`) states that a sweep step selects from positive evidence and never from an age; the quiet-window retirement is the operator's act, not a sweep step.
  - verdict: corroborated | checked_at: a69fa7afc | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SweepStep.java:18-32 evidence rule; quiet-window retirement stays an act of pm-operator sweep --apply
- OBSERVED: the lesson-store tests exist (`LessonStoreTest`, `LessonClaimTest`, `LessonRetirementTest`, `LessonRevisionTest`, `LessonStoreUntrustedCitationTest`).
  - verdict: corroborated | checked_at: a69fa7afc | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: LessonStoreTest, LessonClaimTest, LessonRetirementTest, LessonRevisionTest, LessonStoreUntrustedCitationTest exist
- HYPOTHESIS: the submit's validation and stamping live in `pm-core/.../store/` beside `LessonStore`, taking the creating transition's facts through a record. Verify-first: read `phase-workflows/04-finalize-step-bands.adoc` (the `lessons-capture` rows) and the submit contract in `phase-workflows/02-planning-lanes-phases-3-4.adoc:296-297` for what the gate checks; the Q-Gate's own text is read there, not assumed.
  - verdict: unverifiable | checked_at: a69fa7afc | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: design placement; 04-finalize-step-bands.adoc:122 and 02-planning-lanes-phases-3-4.adoc:296-297 exist, nothing built to read
- HYPOTHESIS: the compiled-in catalogue of shipped components reaches the classification as a set the caller passes. Verify-first: `pm-workflow/src/main/java/de/planmarshall/workflow/model/SkillCatalogue.java` (a port, `boolean resolves(String uri)`, with no component set) and `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/FinalizeStepDescriptor.java`; a set held in `pm-core` is used if one exists.
  - verdict: corroborated | checked_at: a69fa7afc | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SkillCatalogue.java:23-29 boolean resolves(String uri); no shipped-component set in pm-core main

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/LessonSubmission.java` (new) — deliverable 1
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/LessonAudiences.java` (new) — deliverable 2
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/UpstreamRelease.java` (new) — deliverable 3
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ArchConstraintRecurrence.java` (new) — deliverable 4
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java` — called; `create` made package-private (G-20); a method for the reinforcement may be added
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LessonFrontMatter.java` — read
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/LessonSubmissionTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/LessonAudiencesTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/UpstreamReleaseTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ArchConstraintRecurrenceTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LessonFixtures.java` — the fixtures the new tests share
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanEndActsTest.java` — `createLesson` (`:442-453`) moves to the submission (re-grounded 2026-12-16)
- OBSERVED: `pm-core/doc/developer/core-store.adoc` — the lesson store section
- OBSERVED: `doc/implementation-watch/store-schemas.adoc` — covered items deleted
- OBSERVED: `doc/implementation-watch/credentials-and-enrolment.adoc` — PM-WATCH-CLI-4 deleted when covered
- OBSERVED: `doc/plans/lesson-lifecycle.adoc` — trimmed
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/log/CoreLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-core.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none; the lesson store it extends is shipped.
- Sequencing: PLAN-CL-68 builds on this plan (the maintenance and the acts read the submit and the release). `LessonStore.java` is also edited by PLAN-CL-68 (the retirement of `present_unreadable`, the stalled population) and read by PLAN-CL-59 and PLAN-CL-60: this plan adds new classes first and touches `LessonStore.java` only for the reinforcement and the visibility of `create` (G-20).
- Overlap: `pm-core/doc/developer/core-store.adoc` and `CoreLogMessages.java` with other core plans (append only). Adjacent to `PLAN-CL-29` (its deliverable 3 calls deliverable 4's act through a port, G-21; no edge).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-67-lesson-lifecycle-submit-and-audience.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
