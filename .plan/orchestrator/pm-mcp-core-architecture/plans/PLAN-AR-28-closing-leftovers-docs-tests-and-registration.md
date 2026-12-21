# PLAN-AR-28: Closing leftovers: the documentation verbs' demonstration and tests, the three schema registrations nothing loads, and the owed domain-narrowing obligation

epic: pm-mcp-core-architecture
workstream: WS-05-closing-leftovers
lane: runbook
package: documentation-verbs, catalogue-records and domain-extensions-and-architecture (all closed or annotated by earlier plans; this plan reopens no package row of `doc/plans/README.adoc` and touches none beyond the wording it corrects)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-28-closing-leftovers-docs-tests-and-registration.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

**The failing-at-base evidence is part of every Done-when, and a test that passes at the base is a pin test and is reported as one.** Two landings before this one listed tests as failing at a head that their own record shows pass at the base: a clause whose test cannot fail at the base says so in the pull request and does not claim a failing run id. Where a Done-when asks for a recorded mutation run, the run is a scratch edit of the production code that is never committed, its failing assertion message is quoted in the pull request, and the restored code passes.

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-catalogue.adoc` (exists, extended where deliverable 4 corrects it); no new ADR is expected, and where a decision is taken (deliverable 4's exemption list) it is recorded in the existing ADR directory `pm-core/doc/adr/core-catalogue/` at the next free number (R11, against `origin/main` at outline time).
- R12: no log record is added or changed.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the head of `main` at `c7ae01734` (2026-12-21); re-read each point at the head you start from before you scope on it, and say in the progress note what you found. A line number here may have moved.

## Objective

Close what the three-layer readings of the landings of PLAN-AR-24 (`landings/PLAN-AR-24.md`) and PLAN-AR-26 (`landings/PLAN-AR-26.md`) found and no plan carries: the demonstration that the probe-count test of the confinement classification catches a linear walk (never shown, and its end-to-end test still named for linearity), two tests of the documentation verbs that cannot fail, a false statement in `doc/Traceability.adoc`, three configuration schemas registered for the native image that no `src/main` class loads, and the obligation of the domain narrowing's caller that lives only in the narrative of the ledger. No behaviour of production code changes except the one native-image registration list.

## Provenance

- `landings/PLAN-AR-24.md` (PR #1142, merge `e924100b2`): D3(a) with the spec defect L1-1, M-1, M-2 and M-3. `landings/PLAN-AR-26.md` (PR #1150, merge `b94e9ae22`): L1-1 with L2-1. `landings/PLAN-AR-07.md` L1-1 (a recorded domain is immune to the narrowing), which the epic's narrative carried as owed outside with no row in `doc/plans/owed-outside.adoc`.
- Staged by the orchestrator under standing rule R22 point 3b (revision s5): no staged plan held `core.domain.documentation` or the catalogue registration, so ONE specialised leftover plan, on the operator's word of 2026-12-21 (`handle-open`, item 1, proposal 1: four deliverables plus one owed row, which this spec numbers 1 to 5; the owed row is deliverable 5). The layer-3 minors of the three landings (PLAN-AR-24 L3-1, PLAN-AR-26 L3-1 to L3-4, the PLAN-AR-27 minors) are NOT taken: they stay in their landing records and are staged only on the operator's word.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The probe-count test is demonstrated against a linear walk, and the end-to-end test is named for what it checks (PLAN-AR-24 D3(a), L1-1).**
   - Done when: (a) re-read at the head first: `PathConfinementTest.longTargetClassificationUsesLogarithmicProbes` (`PathConfinementTest.java:659-674`) counts the probes `PathConfinement.classify` issues through `PathConfinement.ProbeAccess` and bounds the 20,000-deep target by `2·log2(N)`, and `AsciidocLinkCheckerTest.longTargetPathIsClassifiedLinearly` (`AsciidocLinkCheckerTest.java:1033`) is an end-to-end timing test whose display name already says "end-to-end (probe count verified in PathConfinementTest)" while its method name still claims linearity. (b) The demonstration is the form that can be given, and it is recorded: with `PathConfinement.classify` replaced locally by a per-ancestor linear walk (a scratch edit, never committed), `longTargetClassificationUsesLogarithmicProbes` FAILS and the pull request quotes the failing assertion message and its probe count (`"The long target finishes within O(log N) probes"` with the count in the group heading); with the production walk restored it passes. The spec's earlier demand of a failing run against the PLAN-AR-20 walk (`5d640e976`) is NOT repeated: at that commit `PathConfinement.Detailed` had three components and no `classification()`, so a seam test cannot compile there; say so in the progress note and in the pull request, once. (c) The short control asserts its own bound, not only `> 0` (`PathConfinementTest.java:671`): `shortProbes <= 2·log2(16 + root.getNameCount() + 2)`, so a control that probes linearly is visible too. (d) `longTargetPathIsClassifiedLinearly` is renamed to a name that says what it checks (an over-long target finishes end-to-end within the bound), its `@DisplayName` unchanged in meaning; no assertion changes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **Two tests of the documentation verbs can fail (PLAN-AR-24 M-1, M-2).**
   - Done when: (a) re-read at the head first: `AsciidocLinkCheckerTest.attributeEntryValueDoesNotCreatePendingExplicitId` (`AsciidocLinkCheckerTest.java:920-934`) asserts only that `xref:block.adoc#_heading` and `xref:hash.adoc#_heading` resolve, which is also true when the attribute value is promoted to a pending explicit id (the generated id is then still reachable by its own name); before the change of #1142 the pending state was already false for `:foo: [[custom]]`, so the test passes at the base: it is a PIN test and the pull request says so. The test additionally asserts that the anchor-shaped text of the value is NOT an anchor: `xref:block.adoc#custom[x]` and `xref:hash.adoc#custom[x]` each yield an `asciidoc.anchor` finding at its own line, a matched control keeps the generated-id reference unreported, and a recorded mutation run (scratch edit, deliverable 1(b)'s form) of the checker's attribute-entry return (`AsciidocLinkChecker.java:687-691`) to promote the value makes it fail. (b) re-read at the head first: `AsciidocFormatterTest.trackerWorkBudgetIsSharedAcrossTables` (`AsciidocFormatterTest.java:763-775`) feeds 50 tables of `1000000*|x` and asserts `tableWorkSpent() <= TABLE_WORK_BUDGET`; each of those tables alone saturates the budget, so a tracker that reset its spent work per table also ends at the budget and the test passes for it. The test uses tables whose work is a known fraction of the budget and asserts that the spent work after k tables is k times the spent work after one (up to the cap), that the table after exhaustion adds none, and a recorded mutation run that resets `tableWork` per table makes it fail with the spent figures in the message.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **`doc/Traceability.adoc` states what the code does, and PLAN-AR-24 has its entry (PLAN-AR-24 M-3).**
   - Done when: (a) re-read at the head first: the PLAN-AR-21 entry of `doc/Traceability.adoc` (`:6381-6392`) says the section id "drops named entity references whose name is letters only" and "keeps a single-digit reference and a digit-bearing reference literal", and that "the block title and metadata grammar is one definition in `BlockTracker`"; read each clause against `AsciidocLinkChecker.ENTITY_REFERENCE` (`AsciidocLinkChecker.java:96-97`, which now matches a name of two or more letters followed by up to two digits) and `BlockTracker.isBlockTitle`/`isAttributeList` (`BlockTracker.java:430-447`) and against the 15 recorded rows of `pm-core/src/test/resources/asciidoc/section-ids.tsv`; every clause the head contradicts is corrected where it stands, and a clause that still holds is left. (b) The PLAN-AR-24 entry exists: it names the budget per document (`BlockTracker`), the linear escape check, the entity regex and the attribute-entry behaviour, with `Implemented by` the production classes and `Verified by` `AsciidocFormatterTest`, `AsciidocLinkCheckerTest`, `PathConfinementTest`, `section-ids.tsv` and `asciidoctor-2.0.26-observations.txt` (the last two are the files the PLAN-AR-21 entry's list omits). (c) The entry of this plan itself is appended for deliverables 1, 2 and 4 (the tests it fixes and the registration it removes). (d) A test or a one-line check that fails when a Traceability entry names a test class that does not exist is NOT added (no such guard exists and none is owed): this deliverable corrects text only.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
4. **The registration names what `src/main` loads, and the guard says what it exempts and why (PLAN-AR-26 L1-1, L2-1).**
   - Done when: (a) re-read at the head first, and settle the one fact on which the remedy turns, whether the assembly calls the accessor: `ConfigFileReader.Kind.schemaResource()` (`ConfigFileReader.java:79-88,118`) has only test callers (`CompiledDefaultsTest.java:103,105`, `ConfigFileReaderTest.java:237`) and `CompiledDefaults.java:52-58` are owner-label constants, so no `src/main` class of `pm-core` or `pm-runtime` loads `config-project.schema.json`, `config-workflow.schema.json` or `local-config.schema.json`; the sibling checkout `../plan-marshall-mcp` (read-only, at the head of its `origin/main`, fetched first) is searched for `ConfigFileReader`, `Kind`, `schemaResource`, `CompiledDefaults` and the three file names, and the result is stated in the progress note (the orchestrator's read of 2026-12-21 at its checked-out `9a167c2` found no use and its `application.properties` lists only `verification-item.schema.json`; that read is a lead, not a settlement). If the assembly DOES call the accessor, the three registrations stay, the deliverable states the owed-outside row for it and stops here for (b) and (c). (b) Otherwise the three entries are removed from `pm-core/src/main/resources/META-INF/native-image/de.planmarshall/pm-core-catalogues/resource-config.json:8-10`, and `CatalogueNativeImageTest` of `pm-core` carries an exemption map (resource name to the reason, here "read through the public accessor `Kind.schemaResource()` by tests only") that the scan of `loadedSchemas()` applies, so `everyLoadedSchemaIsRegistered` stays red for any other unregistered schema; tests prove that every exempt name is a shipped schema, that every exemption carries a non-blank reason, and a negative control that dropping an exemption reports the schema as unregistered. (c) The guide `pm-core/doc/developer/core-catalogue.adoc` (`:104-120`) no longer says the registration "names what the code loads" while counting `ConfigFileReader.Kind` identifiers as loads: it states the rule (a schema a `src/main` class loads by class path name is registered; a schema only the public accessor names is exempt, with the reason) and drops "the three configuration schemas named by `ConfigFileReader` and `CompiledDefaults`" from the registered list. (d) An owed-outside row of `doc/plans/owed-outside.adoc`: the native build of `pm-mcpd` in `plan-marshall-mcp` against the removed registrations is the verification owed there (R24); the `pm-runtime` guard's empty derived population (PLAN-AR-26 L2-3) is NOT taken, it stays in its landing record.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The domain narrowing's caller obligation is an owed-outside row (PLAN-AR-07 L1-1).**
   - Done when: (a) re-read at the head first: `DomainNarrowing.immune` (`DomainNarrowing.java:83-86`, with `narrow` at `:70-80`) keeps a domain whose evidence is `RECORDED` or `ALWAYS_ON`, so a domain the caller recorded is never removed by the narrowing pass; the status schema (`pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json:352`) says the domains are "narrowed exactly once by outline". (b) `doc/plans/owed-outside.adoc` gains one row (the table's five columns: title, origin, description, owner, package): the phase caller of `plan-marshall-mcp` keeps over-provisioned additions (a domain resolved beyond what the deliverables need) out of the recorded set, because a recorded domain is immune to the narrowing, so "narrowed exactly once" holds only if the caller does; origin `PLAN-AR-07` / `PLAN-AR-03` deliverable 4; owner `plan-marshall-mcp`; package `domain-extensions-and-architecture`. The row names the generic row "The domain detector's wiring" (`owed-outside.adoc:875`) it refines and does not remove it. (c) No production code and no test changes in this deliverable.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- Not taken here, kept in their landing records: the layer-3 minors of PLAN-AR-24 (L3-1, the sticky exhaustion), of PLAN-AR-26 (L3-1 to L3-4: the disabled id masking an enabled one, the technology resolved across domains, another refusal hiding the detection-rule violation, the fallback keyed on the literal file name) and of PLAN-AR-27; the spec defects of those plans (PLAN-AR-26 L1-2 to L1-5, L2-2 to L2-9); the process deviations (the reviewer not re-triggered after the last PLAN-AR-24 commit). Anything the lane finds beyond these is recorded in its landing message, not built.
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: the native build of `pm-mcpd` against the removed registrations (deliverable 4(d)) and the caller obligation of deliverable 5, both as rows of `doc/plans/owed-outside.adoc`; the recompile for the widened `PathConfinement.Detailed` is already a row.
- Operator decisions (R07), put through `handle-open` on 2026-12-21: (1) this plan has five deliverables, with the PLAN-AR-24 D3(a) Done-when rewritten as a recorded mutation run (the operator's answer, proposal 1 at the orchestrator's confidence 70, which is at the threshold of 70); the stronger form, a failing run against the PLAN-AR-20 walk, was not chosen because it is not obtainable (deliverable 1(b)). (2) `total_tokens`, `model` and `effort` of a landing are of no concern for this epic (the operator's word of 2026-12-21): the landing message may state them as unknown without it counting as a gap.
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double (R20, ADR `doc/adr/026`); a test that needs a double uses EasyMock.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), targeted `-Dtest` runs per module, `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green. Every assertion carries a message of 20 to 60 characters (`junit-core`, ADR `doc/adr/012`).
- Review: re-trigger the required reviewer after the last code commit and wait for its review of that head; every thread is replied to and resolved before the merge.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `PathConfinementTest.longTargetClassificationUsesLogarithmicProbes` counts probes through `PathConfinement.ProbeAccess` with a bound `2·log2(N)` for a 20,000-deep target and its short control asserts only `shortProbes > 0` — read at `PathConfinementTest.java:659-674`.
- OBSERVED: `AsciidocLinkCheckerTest.longTargetPathIsClassifiedLinearly` is an end-to-end timing test (5 s bound, a sentinel finding) whose method name claims linearity — read at `AsciidocLinkCheckerTest.java:1033-1051`.
- OBSERVED: `attributeEntryValueDoesNotCreatePendingExplicitId` asserts only that the generated-id references resolve — read at `AsciidocLinkCheckerTest.java:920-934`.
- OBSERVED: `trackerWorkBudgetIsSharedAcrossTables` asserts `tableWorkSpent() <= TABLE_WORK_BUDGET` after 50 tables of `1000000*|x` — read at `AsciidocFormatterTest.java:763-775`; `TABLE_WORK_BUDGET` is `100_000L` (`BlockTracker.java:255`) and `tableWorkSpent()` is at `:393`.
- OBSERVED: the PLAN-AR-21 entry of `doc/Traceability.adoc` at `:6381-6392` carries the three clauses of deliverable 3(a), and no PLAN-AR-24 entry exists (`grep PLAN-AR-24 doc/Traceability.adoc` finds none).
- OBSERVED: `config-project`, `config-workflow` and `local-config` are registered at `resource-config.json:8-10`, `Kind.schemaResource()` has two test callers and no `src/main` caller, and `CatalogueNativeImageTest.loadedSchemas()` derives its population from the quoted `*.schema.json` literals of `src/main/java` — read at those files.
- OBSERVED: the sibling checkout `../plan-marshall-mcp` at `9a167c2` holds no reference to `ConfigFileReader`, `CompiledDefaults` or `EffectiveConfigurationResolver` and its `application.properties:31` lists only `verification-item.schema.json` — read by the orchestrator on 2026-12-21 at a checkout that was not fetched.
  - HYPOTHESIS: the assembly at the head of its `origin/main` does not call `Kind.schemaResource()` — confirm or refute by `grep` over `../plan-marshall-mcp` after `git fetch` (verify-at-outline); refutation keeps the registrations and replaces deliverable 4 by its owed-outside row.
- OBSERVED: `DomainNarrowing.immune` keeps a domain with `RECORDED` or `ALWAYS_ON` evidence (`DomainNarrowing.java:83-86`) and `owed-outside.adoc` holds only the generic row "The domain detector's wiring" for the detector (`:875`).
- HYPOTHESIS: a scratch edit that makes `PathConfinement.classify` probe every ancestor makes `longTargetClassificationUsesLogarithmicProbes` fail — confirm or refute by the run of deliverable 1(b) (verify-at-outline); a refutation means the test does not demonstrate the bound and is itself a finding of the plan.
- Verify-first clause: before deliverable 4 scopes, settle by `grep` after a fetch whether the assembly reads the accessor; before deliverable 3 scopes, re-read each clause of the PLAN-AR-21 entry against the code, because the entry may have been corrected since.

## Expected Surface

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/PathConfinementTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocLinkCheckerTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/documentation/AsciidocFormatterTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueNativeImageTest.java`
- OBSERVED: `pm-core/src/main/resources/META-INF/native-image/de.planmarshall/pm-core-catalogues/resource-config.json`
- OBSERVED: `pm-core/doc/developer/core-catalogue.adoc`
- OBSERVED: `pm-core/doc/adr/core-catalogue/` [append]
- OBSERVED: `doc/Traceability.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc` [append]

Production code outside `resource-config.json` is not touched; a scratch edit of `PathConfinement.java`, `AsciidocLinkChecker.java` or `BlockTracker.java` for a mutation run is never committed. Fixture documents live below `pm-core/src/test/resources/` and are written for the test (R19 allows a new fixture file beside its test).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Overlaps with: PLAN-AR-23 (running, WS-03) on `doc/Traceability.adoc` and `doc/plans/owed-outside.adoc`, appends on both sides, plus `doc/plans/README.adoc` on its side only; the lane reads the head of `main` first and keeps both hunks. The closure epic's plans that append to the same two files (PLAN-CL-55, PLAN-CL-87, PLAN-KIT-06 at the emit of PLAN-AR-23) are the same kind: the overlap prompt at emit decides.
- Adjacent to: the layer-3 minors listed under Standing Constraints (left in their records), the `pm-runtime` guard `CatalogueNativeImageTest` (not touched, its empty population is a recorded minor).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-28-closing-leftovers-docs-tests-and-registration.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
