# PLAN-CL-71: The host-resident surface inventory (the calculator, the derived bounds and the test that enforces them) and the `tools.idioms` span form

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: client-profile-rendering

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-71-host-resident-surface-inventory.md` and is queued as one row file, `queue/PLAN-CL-71.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-profile.adoc` (extended); the ADR directory `pm-core/doc/adr/core-profile/` (the next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

For each built-in profile, the bytes the harness injects into every turn of a worker (the tool schemas and descriptions of the role's tool set when `schema_residency` is `resident`, the shim skill's description where the bundle installed it, the `pm_skills` catalogue entries once loaded) are to be derived per component and in total, with the population measured, and the length and shape bounds on a description are to come from the measured distribution with their derivation recorded and enforced by a build-time test. This plan delivers the calculation and the enforcement over a measured component set handed to it, proven on a fixture set written for the test; the served set itself and the published figures are produced in other repositories. Nothing of this exists in the engine at `820d9a5c`. Beside it, the plan gives the `tools.idioms` dispositions of a profile their template form, the span `{{#idiom:<name>}}canonical text{{/idiom}}`, rendered by `HarnessProfileRenderer` (landed by PLAN-V2-52, #851) as the technique markers are, and closes the package `client-profile-rendering`.

## Provenance

- PLAN-V2-70 D1 (the calculator): deliverable 1.
- PLAN-V2-70 D2 (the derived bounds and their derivation): deliverable 2.
- PLAN-V2-70 D3 (named runtimes and models; the documentation sentences): code half is deliverable 3; its documentation half (`core-profile.adoc`, ADR, condensing the specification and PM-WATCH-CLIENT-3) is folded into deliverables 1 to 3 (R06).
- Owed outside: the measured population and the published inventory (the PM-MIG-5 baseline) to `plan-marshall-mcp` / `worker-surface-tools` and `plan-marshall`.
- Package `client-profile-rendering`: tasks 1 to 3 were PLAN-V2-52's, which has landed (#851, `e2d1bcae1`) and trimmed the package file to the inventory task; that task is this plan's, so this plan closes the package row (deliverable 4).
- Deliverable 4 (the `tools.idioms` span form): Operator decision (2026-12-11, grilling G14); it answers the open sentence of `doc/specification/harness-profiles/02-placeholders.adoc:116-118`.
- PM-WATCH-CLIENT-1 and PM-WATCH-CLIENT-2 leave the package's Done When at its closing and stay standing watches; their measurement is owed to `plan-marshall-mcp` `pm-conformance` (PM-TEST-6) (Orchestrator (2026-12-11, grilling pass)).
- PM-WATCH-CLIENT-6 and PM-WATCH-EXT-23 leave the package's Done When the same way, after deliverable 4 verifies each (Operator (2026-12-11, grilling pass 2, H25)).
- The reading of an undeclared idiom name (canonical text, as `preserve`): Operator (2026-12-11, grilling pass 2, H24); deliverable 4.

## Deliverables

1. **The calculator (tests first, R10).** (a) Verify first, at the head of `main`: read `ProfileValidator` (the `skill_loading` members), `LoadedProfile`, `ShippedProfiles` and the specification section "Harness-Resident Surface Inventory", and say in the progress note which class holds the profile's `skill_loading` reading and how this calculator sits beside `HarnessProfileRenderer` (landed by PLAN-V2-52, #851). (b) A new type in `core.profile` takes a profile and a measured component set (name, kind, UTF-8 byte length of the description or schema) and returns the resident surface per component and in total with the population it measured (count and criteria: the served set for the profile after domain filtering, never the files in a binary). Residency follows the injection mechanism: `schema_residency: resident` counts the tool schemas, `on_demand` does not; the shim skill's description counts only where `skills_extension` is `false`; the launch prompt and delivered skills are not resident. (c) Tests per shipped profile against a fixture component set written for the test (a generator, not the product's content). Done when: for each shipped profile the per-component and total bytes equal the fixture's rendered surface and the population is recorded; a `resident` and an `on_demand` profile over one component set give different totals, each shown by a test that fails at `820d9a5c` (the type does not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Derived bounds and their derivation (tests first, R10).** (a) Verify first: read PM-WATCH-CLIENT-3 for the form of the distribution (count, mean, median, maximum, the share of the bytes held by the largest components). (b) A length bound and a shape bound on a description are computed from the measured distribution; the result record carries how the bound came from the distribution, and a bound without a recorded derivation is refused. A build-time test fails when a description exceeds its bound. (c) Documentation inside the code: `core-profile.adoc` and an ADR for the calculator's inputs and the bound derivation. Done when: a description over its derived bound fails the test, one under it passes (the matched control), and a bound handed in without its derivation is refused, each shown by a test that fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Named runtimes and models (tests first, R10).** A description shape rule is a record that carries the runtimes and models it was reasoned about, and states that every runtime reads the descriptions byte-identically; a rule without them is refused. The specification subsection "Harness-Resident Surface Inventory" and PM-WATCH-CLIENT-3 are condensed to what the code now enforces and point at it (R05), `doc/Traceability.adoc` records the requirements PM-SKILL-2 and PM-MIG-5 as far as this plan implements them, and the measured population and the published inventory are listed as owed. Done when: a shape rule without named runtimes or models is refused and one with them is accepted, shown by a test that fails at `820d9a5c`; the owed items are listed in the pull request body.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The `tools.idioms` span form, and the package's closing (tests first, R10).** (a) Verify first, at the head of `main`: read `doc/specification/harness-profiles/02-placeholders.adoc:102-127` (Placeholder Rendering and Rendering Invariants 1, 4 and 5), `HarnessProfileRenderer` (the technique markers: `TECHNIQUE_OPEN_PREFIX`, `TECHNIQUE_CLOSE`, `techniqueSection`, `structure`, `emit`), `RenderOutcome.RenderRefusal.Reason`, `ProfileValidator.tools` (`ProfileValidator.java:574-589`: `idioms` is optional, each member has a required `disposition` of `rewrite|preserve|omit` and an optional `replacement` of at most 256 characters), `harness-profile-v1.schema.json:80-91` and ADR `core-profile/024`; say in the progress note what the head already holds and build only the rest. (b) A template marks a tool idiom as the span `{{#idiom:<name>}}canonical text{{/idiom}}`, recognised by the renderer before the placeholder table as the technique markers are (ADR `core-profile/024`), and rendered from the profile's `tools.idioms.<name>`: `rewrite` renders the member's `replacement`, `preserve` renders the span's canonical text as it stands, `omit` renders nothing. A span never nests (in itself or in a technique section's marker) and a stray, unclosed or malformed idiom marker is a template defect refused as a value (ADR `core-profile/023`) with a reason of the closed set; a `rewrite` idiom with no `replacement` is refused `member_absent` naming the token, never rendered raw (Rendering Invariant 1). An idiom span whose name the profile does not declare renders its canonical text, as `preserve` does; `idioms` stays optional (`ProfileValidator.java:574-589`) (Operator (2026-12-11, grilling pass 2, H24)). The rendered bytes carry the result in their digest (Rendering Invariant 2), and two profiles differ only inside resolved spans (Rendering Invariant 4). The span form is carved out of PLAN-CL-02's refusal of a literal `{{` (`02-placeholders.adoc`, CL-02 deliverable 4): if PLAN-CL-02 has landed without that carve-out, this deliverable adds it (the sentence and the renderer test), so that `{{#idiom:<name>}}…{{/idiom}}` is a recognised token and any other literal `{{` is still refused (grilling pass 3, A-6). (c) Documentation: the open sentence of `02-placeholders.adoc:116-118` is replaced by the span form, its three renderings and the sentence that an undeclared idiom name renders the span's canonical text, which answers the specification question there (R05, condensed, pointing at the implementation), `core-profile.adoc` § Placeholder Rendering gains the span, and one ADR in `pm-core/doc/adr/core-profile/` (next free number at outline time, R11) records the notation beside ADR 024. Closing: once deliverables 1 to 4 are built, `doc/plans/client-profile-rendering.adoc` is deleted (no reduced file stays) and its row flipped to `done` without a link in `doc/plans/README.adoc`; PM-WATCH-CLIENT-1 and PM-WATCH-CLIENT-2 are moved out of the package's Done When and stay standing watches in `doc/implementation-watch/harness-profiles.adoc`, their measurement owed to `plan-marshall-mcp` `pm-conformance` (PM-TEST-6; the register line PLAN-CL-01 wrote is checked and added if missing); PM-WATCH-CLIENT-6 and PM-WATCH-EXT-23 are each verified at the head and then moved out of the package's Done When the same way, as standing watches, and their outstanding measurement is written by this plan into the register `doc/plans/owed-outside.adoc` (created by PLAN-CL-01) with its recipient, as G14 did for -1 and -2 (Operator (2026-12-11, grilling pass 2, H25); grilling pass 3, A-4). Every other tail of the package file (the measured population and the published inventory, PM-MIG-5; the use of the idiom span in the canonical templates) is written into the register before the file is deleted. Done when: for one template and three fixture profiles that declare the idiom `rewrite`, `preserve` and `omit`, the render yields the replacement, the canonical text and nothing, each shown by a renderer test that fails at the drafting read (the span is an unknown token today); a span naming an idiom the profile does not declare renders its canonical text (a test pins it); a malformed, stray, unclosed and nested idiom marker and a `rewrite` without `replacement` each return a refusal naming the template and the token (`HarnessProfileRendererRefusalTest`), with nothing rendered; a template without an idiom span renders byte-identically before and after (the matched control); `RenderingCompletenessTest` stays green over every built-in profile; the profile schema and the validator stay byte-stable unless the verify-first finds a validator rule the span needs, which is then named; a literal `{{` outside an idiom or technique span is still refused (PLAN-CL-02's test stays green); the package file is gone, its row reads `done` without a link, and every tail of it (PM-WATCH-CLIENT-6, PM-WATCH-EXT-23, the measured population and inventory, the template use of the span, the measurement of -1 and -2) is a line of `doc/plans/owed-outside.adoc` with its recipient.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` runs and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the renderer's placeholder table and rendering invariants as PLAN-V2-52 landed them (#851; deliverable 4 adds the idiom span and changes nothing else of the renderer), the served-bytes side of `pm_skills` and `pm_skill`, the profile schema, any change to `skill_loading`, any `pom.xml`, `.properties` or `.schema.json` change.
- **Owed outside (recipient):** the measured population and the published inventory with its baseline (PM-MIG-5) to `plan-marshall-mcp` (`worker-surface-tools`) and `plan-marshall`; the tool schemas are registered by `pm-mcp-server` and the skill descriptions are model-facing content, neither is in this repository (CLAUDE.md: no module carries model-facing content), so the fixtures are written for the test; the measurement of PM-WATCH-CLIENT-1 and PM-WATCH-CLIENT-2 to `plan-marshall-mcp` `pm-conformance` (PM-TEST-6); the use of the idiom span in the canonical templates (model-facing content) to `plan-marshall-mcp`; the measurement of PM-WATCH-CLIENT-6 and PM-WATCH-EXT-23. This plan writes each of these items itself into the register `doc/plans/owed-outside.adoc` that PLAN-CL-01 creates (grilling pass 3, A-4).
- Operator decision (2026-12-11, grilling G14): `tools.idioms` gains the span form `{{#idiom:<name>}}canonical text{{/idiom}}` (rewrite → replacement, preserve → span text, omit → nothing), built like the technique markers, as a new deliverable of this plan.
- Operator (2026-12-11, grilling pass 2, H24): an idiom span whose name the profile does not declare renders its canonical text, as `preserve` does; `idioms` stays optional (`ProfileValidator.java:574-589`). Deliverable 4 states it, a test pins it, and the pull request answers the specification question at `02-placeholders.adoc:116-118` with that sentence.
- Operator (2026-12-11, grilling pass 2, H25): deliverable 4 also moves PM-WATCH-CLIENT-6 and PM-WATCH-EXT-23 out of the package's Done When, after verifying each, as standing watches, or records them as owed outside in PLAN-CL-01's register where another repository must measure them, as G14 did for -1 and -2, so that the row can flip to `done`. (Revised by grilling pass 3, A-4: this plan writes those register lines itself.)
- Orchestrator (2026-12-11, grilling pass 3, A-4, ~90 %): deliverable 4 deletes the package file `client-profile-rendering.adoc` (no reduced file) and writes PM-WATCH-CLIENT-6, PM-WATCH-EXT-23 and the package's other tails into `doc/plans/owed-outside.adoc` itself; the register exists only after PLAN-CL-01, so this plan is ordered after it (the dependency line).
- Orchestrator (2026-12-11, grilling pass 3, A-6, ~85 %): this plan overlaps PLAN-CL-02 on `HarnessProfileRenderer`, its tests, `02-placeholders.adoc` and `core-profile.adoc`; soft order: PLAN-CL-02 first. The idiom span is carved out of PLAN-CL-02's refusal of a literal `{{`; deliverable 4 adds the carve-out if PLAN-CL-02 landed without it.
- **Operator decisions still owed (R07):** none; the fixture's form is settled at the outline (a generated set, never a copy of the product's descriptions).
- **ADR rule (R11):** one ADR in `pm-core/doc/adr/core-profile/` for the calculator's inputs and the bound derivation, and one for the idiom span (deliverable 4); their numbers are the next free ones at outline time (never assumed here), renumbered against `origin/main` before finalize; the ADRs are therefore not surface bullets.
- In-repo share only; the calculation is pure and does no I/O. Quality must not fall; no assertion is weakened. No new hand-written double; no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: no inventory calculator and no `HarnessProfileRenderer` exist in `pm-*/src` at `820d9a5c` (path query for `HarnessProfileRenderer` and `ResidentSurface` finds none); `pm-core/src/main/java/de/planmarshall/core/profile/` holds, among others, `ProfileValidator`, `ProfileSets`, `ShippedProfiles`, `LoadedProfile` and `CanonicalJson`.
- OBSERVED (at `5e1cef34e`): PLAN-V2-52 has landed `HarnessProfileRenderer` (`e2d1bcae1`, #851) with the technique markers `{{#technique:<id>}}` / `{{/technique}}` (`HarnessProfileRenderer.java:61-62`, `techniqueSection` `:179-186`) and the closed refusal set `RenderOutcome.RenderRefusal.Reason` (`member_absent`, `malformed_technique_section` among it); its tests are `HarnessProfileRendererTest`, `HarnessProfileRendererRefusalTest` and `RenderingCompletenessTest`. No class reads `tools.idioms` beyond the validator: `ProfileValidator.java:574-589` checks the block, the schema declares it at `harness-profile-v1.schema.json:80-91`, and `02-placeholders.adoc:116-118` says the dispositions have no placeholder form. ADR `core-profile/024` records the technique notation; the package file `client-profile-rendering.adoc` lists the inventory as its one task and PM-WATCH-CLIENT-1, -2, -3, -6 and PM-WATCH-EXT-23 in its Done When.
- OBSERVED: the profile schema carries `skill_loading.schema_residency` and `skills_extension` (`pm-core/src/main/resources/de/planmarshall/core/profile/harness-profile-v1.schema.json:116-125`), and `ProfileValidator` reads `schema_residency` (`ProfileValidator.java:131`, `:601`).
- OBSERVED: the specification section is `doc/specification/harness-profiles/02-placeholders.adoc:119` ("Harness-Resident Surface Inventory": derived bounds, named runtimes), the watch item is `doc/implementation-watch/harness-profiles.adoc:425` (PM-WATCH-CLIENT-3, the baseline fixture: 157 components, 27,354 bytes, mean 174, median 119).
- OBSERVED (settled): the specification at `02-placeholders.adoc:116-118` gives no reading for an idiom name the profile does not declare; the reading is the operator's (grilling pass 2, H24: the canonical text), and deliverable 4 writes it into the specification.
- HYPOTHESIS: PM-WATCH-CLIENT-6 and PM-WATCH-EXT-23 hold no guard this repository can measure beyond what the head carries (verify-first, deliverable 4: each is verified before it leaves the package's Done When).
- Verify-first clause: before editing, read the roadmap item of the milestone for what is covered, list the open pull requests touching `core/profile/`, and check whether `plan-marshall-mcp` `worker-surface-tools` already defines the served-set fixture; a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/ResidentSurface.java` (new; exact names settled at the outline)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/SurfaceBound.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/DescriptionShapeRule.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/ResidentSurfaceTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/SurfaceBoundTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/DescriptionShapeRuleTest.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/HarnessProfileRenderer.java` — the idiom span (deliverable 4)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/RenderOutcome.java` — a refusal reason for a malformed idiom marker
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/HarnessProfileRendererTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/HarnessProfileRendererRefusalTest.java`
- OBSERVED: `pm-core/doc/developer/core-profile.adoc`
- OBSERVED: `doc/specification/harness-profiles/02-placeholders.adoc`
- OBSERVED: `doc/implementation-watch/harness-profiles.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/client-profile-rendering.adoc` (deleted)
- OBSERVED: `doc/plans/README.adoc` (the row of `client-profile-rendering` only)
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append] (created by PLAN-CL-01)

Not surface (R19): `ProfileValidator.java` and `harness-profile-v1.schema.json` (read only, unless deliverable 4(a) names a rule), `doc/specification/harness-profiles/01-profile-schema.adoc`, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-01
- Waits outside this epic: none. PLAN-V2-52 (old epic) has landed (#851) the renderer, `02-placeholders.adoc` § Placeholder Rendering and the trimmed package file; re-read them at the head of `main`. This plan closes the package row.
- Ordering: PLAN-CL-01 creates `doc/plans/owed-outside.adoc`, into which deliverable 4 writes the package's tails.
- Overlaps with: PLAN-CL-02 (`HarnessProfileRenderer.java`, `HarnessProfileRendererTest.java`, `doc/specification/harness-profiles/02-placeholders.adoc`, `pm-core/doc/developer/core-profile.adoc`); soft order, no edge: PLAN-CL-02 first, and the idiom span is carved out of its `{{` refusal (deliverable 4 adds the carve-out if PLAN-CL-02 landed without it); never run concurrently. PLAN-CL-70 and PLAN-CL-72 touch `pm-runtime`, not `core.profile`. `doc/plans/README.adoc` and `doc/plans/owed-outside.adoc` are shared with every plan that flips its own row or writes its own tails: rebase, never hold.
- Adjacent to: `plan-marshall-mcp` `worker-surface-tools` (the served set).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-71-host-resident-surface-inventory.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
