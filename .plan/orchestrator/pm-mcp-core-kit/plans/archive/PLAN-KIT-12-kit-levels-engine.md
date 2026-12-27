# PLAN-KIT-12: Default whitelist, level operations, checkout adoption, epic selection store

epic: pm-mcp-core-kit
workstream: WS-04

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Build the levels of the kit as plain values: the default whitelist of a project without `kit` (the deliverable PLAN-KIT-05 cut), the narrowing operations with their refusals and the `provides` check at every level, the discovery of a checkout's own skills, and the epic's selection store. Since 2026-12-25 (operator) it also carries the three majors of the intake driver of PLAN-KIT-11 (deliverables 5 and 6) and the major of the deliverable labels of PLAN-KIT-13 (deliverable 7), and since 2026-12-26 (operator) two leftovers of PLAN-KIT-10 (deliverable 8).

## Deliverables

1. Default whitelist (the cut KIT-05 deliverable 3): a pure function over `DetectedKit` (PLAN-KIT-08), the shipped items and the machine's ecosystems answering three states (absent `kit` gives the proposal default, present with empty `items` is the operator's choice of none, present with items) with a project that detects nothing kept apart in the result type: it is `DetectedKit.empty()`, which holds `general`, so its default is the shipped items that match `general` (`doc/specification/kits/04-levels-and-selection.adoc:48`, re-worded 2026-12-25; the first wording asked for an empty default); never an item from outside the release. The function takes `KitItem`s (`pm-core` cannot see `ShippedItem` of `pm-runtime`), and its caller passes the facts of a current crawl (ADR `core-discovery/013`). Correct the sentences that say the default waits for the detection: `doc/plans/owed-outside.adoc:98`, `doc/Traceability.adoc:4337-4339` and `:8558-8560`, ADR `core-config/016` (Consequences). Edge set, one criterion each: no detection, a module of an unlisted ecosystem, `general` always, `docs` off on the machine, duplicate detection, a shipped item switched off at the machine.
   - Done when: failing at `2e4b02acc`: every edge has a fixture and the three states are distinguishable in the result type.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. Level operations: `allow` and `deny` as pure transitions of `ProjectKit` with `item_not_registered`, `tool_not_offered`, `provides_conflict` (PLAN-KIT-06) and `ecosystem_not_on_machine`; an epic's selection never exceeds the project's whitelist plus its own adopted items; a shipped item switched off at the machine is absent below; `ProjectKit` serialises back to its `kit` member.
   - Done when: failing at `2e4b02acc`: each refusal, the narrowing rule and a round trip.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Checkout skill discovery: a pure listing of the skill directories of a checkout (`.claude/skills/`, `.opencode/skills/`, `.agents/skills/`, `.marshall/skills/`) with the harness of each and, where a `skills-lock.json` names it, its source; adoption yields an intake request with `checkout:<path>@<commit>` and origin `project:<id>`; a project item is never offered to another project; a later commit marks it `update_available`.
   - Done when: failing at `2e4b02acc`: fixtures per directory, lock source, other-project refusal.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Epic selection store `epics/<epic_id>/kit.json` of the project's machine store: closed schema, codec, writer under the epic's lock, absent means the project's `kit`, never in the git-tracked ledger.
   - Done when: failing at `2e4b02acc`: round trip, absent reading, a selection outside the whitelist refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. An unchanged pin refuses only an unchanged item (major L3-1 of `landings/PLAN-KIT-11.md`): `KitIntake` answers `pin_unchanged` when pin and digests are equal, and the pin of a `remote` server is the digest of its tool list, so a registered server gets no new credential and no new address unless its tools change, and a skill's corrected release URL, location or licence is refused as well. The specification refuses only where nothing differs from what is recorded and installed (`doc/specification/kits/02-intake.adoc`, An update at the recorded pin). Compare what the request states with the record: destination, a stated credential, location, release URL, licence and the other recorded members of the source; a server added again at another destination is recorded as not authenticated and its stored credential is deleted with the confirmation, as the specification says.
   - Done when: tests seen failing first, all with an unchanged tool list or content: a new credential reaches the confirmation and is stored, a new address reaches it and drops the old credential, a corrected release URL of a skill is recorded; the matched control, a request that states nothing new, is still `pin_unchanged`; no message or log holds a secret.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
6. The take-back of a failed confirmation restores what it found and says what it did (majors L3-2 and L3-3 of `landings/PLAN-KIT-11.md`, `KitIntakeRecorder.commit`, `takenBack` and `undone`): (a) the entry it restores is the one the registry held at the commit, not `intake.recorded()` from the start of the intake, so another writer's change in between (a `refused` status, another update) survives; (b) each step of the take-back runs although another one failed, the files are restored also when the credential store fails, and the refusal names what was not taken back instead of `the entry could not be taken back` for an entry that was. Edges of the same method: the shipped override is restored before the entry it points at is reverted (L3-4), a fault between the registry write and the credential write leaves no old secret under an entry that names a new destination (L3-5), and an invalid verdict of the screener has a test that reaches the closed list (L2-1).
   - Done when: tests seen failing first: a status another writer set between the start of the intake and its confirmation is there after a failed confirmation; a credential store that fails on the write and on the take-back leaves the files restored and a refusal that names the credential alone; a failed update that newly replaces a shipped item restores the override; an answer outside the closed verdict list, given for every file, counts as `suspicious`; the matched control of a take-back in which nothing else fails is unchanged.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
7. A technology the module record detects is never an introduced one (major F1 of `landings/PLAN-KIT-13.md`, operator 2026-12-25): `DeliverableLabeller.introductions` asks the labels left after the narrowing by files, so a `sveltekit` detected on the module and added by the role `outline` for a deliverable that changes only `*.ts` files gives `introduced_technology_without_file`, although ADR `core-kit/009` names that addition as the way to the `sveltekit` items. Count the module's detected technologies and their parents as held; a new ADR settles 009 against 010. With it, in the same class: (F2) decide what a tie between a path claim and a technology's glob brings into a deliverable of a module without that ecosystem, today neither side, and record it in the specification, which is silent; (F3) an operator's child technology with a narrower glob does not remove a detected technology that shares its parent; (F7) the two sentences that ask for the build file or a file of the globs among the affected files say the changed ones, as the code does (`phase-workflows/02-planning-lanes-phases-3-4.adoc:204`, `kits/04-levels-and-selection.adoc:70`).
   - Done when: tests seen failing first: a detected and narrowed-out technology the role adds gives no finding and keeps its reason as a source, for one with own globs (`css`) and one without (`sveltekit`); the matched control, a technology the module does not detect and no changed file shows, still gives the finding; the decided outcome of the tie; the operator's child beside `sveltekit`; the two sentences say changed files.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
8. Two leftovers of PLAN-KIT-10 (F1 and F2 of `landings/PLAN-KIT-10.md`, operator 2026-12-26): (a) the machine's ecosystems are written through the store. `MachineConfigurationStore` has no write for them, and its `transact` reads the document with the codec first (`MachineConfigurationStore.java:331-344`), which refuses an invalid `ecosystems` member before `MachineConfigurationCodec.writeEcosystems` could repair it; add the write to the store so that the repair of ADR `runtime-config/013` is reachable, and settle in an ADR how the caller learns the revision of a document whose only fault is this member. Every other invalid member still refuses the write. (b) the files of a test root are no files of the project. `ModuleDiscovery.isReactorOnly` (`:995`) leaves out build output and fixtures only, while the crawl for modules also leaves out test roots (`:586-606`), so a `site.css` below `src/test/resources` gives a Java project `javascript` and `css` and with them the default whitelist of deliverable 1. Decide in the same ADR directory whether the files of a module a reactor names below such a directory count, today they are never listed.
   - Done when: tests seen failing first: the store's write repairs a document whose `ecosystems` is a string, and the document reads back with every other member unchanged; the matched controls, another invalid member and an outdated revision, are refused and the file is unchanged; `pom.xml` with `src/test/resources/site.css` on a machine with `javascript` gives neither `javascript` nor `css`; the matched control, the same file below `src/main/resources`, gives both.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13 (the epic schema is new under `format_version` 1, a `local-config` change stays in place); R11 (`core-kit.adoc`, `core-config.adoc`, `runtime-kit.adoc`, one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: the operator acts `pm-operator kit allow|deny`, the onboarding and epic-start forms and the default units (item 18) (`plan-marshall-mcp`, `pm-mcp-clients`). A change reaching a running plan is PLAN-KIT-16.

## Claim Labels

- OBSERVED: an absent `kit` is `Optional.empty()`, present-empty is the operator's choice — `pm-core/src/main/java/de/planmarshall/core/config/ProjectKit.java:27-41` and `ConfigFileReader.java:248-259`; ADR `pm-core/doc/adr/core-config/016-an-absent-kit-is-not-an-empty-kit.adoc`.
  - verdict: corroborated | checked_at: 25dbf1c4e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ProjectKit.java:27-41; ConfigFileReader.java:248-259 re-read
- OBSERVED: the default whitelist was cut because no typed source existed — `doc/Traceability.adoc:4337-4339`, `:8558-8560` and ADR core-config/016 Consequences.
  - verdict: corroborated | checked_at: 25dbf1c4e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: Traceability.adoc:4337-4339,8558-8560; owed-outside.adoc:98; ADR core-config/016 re-read
- OBSERVED: the levels table and the adoption rules — `doc/specification/kits/04-levels-and-selection.adoc:17-59`.
  - verdict: corroborated | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: kits/04:17-59
- OBSERVED: the machine's `ecosystems` default is `["general"]` — `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json:105-112`; the Kits spec says `docs` is chosen by default (`kits/03-labels-and-match.adoc:93`): decided 2026-12-21, the compiled default stays `general` alone and PLAN-KIT-10 deliverable 3 states it.
  - verdict: corroborated | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: machine-config.schema.json:105-113; kits/03:93
- OBSERVED (re-grounded 2026-12-24 at `6cb93821a`; the first wording, "no writer of `local-config.json` exists", is refuted): writers of `local-config.json` exist for other members — `pm-core/src/main/java/de/planmarshall/core/store/EpicSettingsStore.java:26-40,116-127` (the `epic` member, under the local-configuration lock) and `QualificationSettingsStore`; no writer of the `kit` member exists. Write `kit` the way `EpicSettingsStore` writes its member, never as a whole-file serialisation.
  - verdict: corroborated | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: as reworded: EpicSettingsStore.java:44, QualificationSettingsStore.java:32; no writer of kit
- HYPOTHESIS (not supported by reading on 2026-12-24): the checkout is read through a confined file port of `pm-runtime`; `runtime/workspace/WorkspaceConfinement.java:33,53` only confines a path string and reads nothing, `pm-core/src/main/java/de/planmarshall/core/discovery/ConfinedFiles.java` exists; settle the port before you build on it.
  - verdict: unverifiable | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: hypothesis, not supported: WorkspaceConfinement.java:33,53 confines a string; ConfinedFiles.java:33 is package-private
- OBSERVED (PLAN-KIT-11, #1206, `dd9efa3e6`): part of deliverable 3 exists — the `CHECKOUT` source kind, the form `checkout:<loc>@<pin>` and the origin `project:<id>` (`pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitSourceKind.java:35-36`, `KitSource.java:90-93`, `KitOrigin.java:25-40`), `SkillsLockReader` (PLAN-KIT-09), and the intake reads a checkout source in place (`KitIntake.java:335`) and takes a `KitIntakeRequest`, which `pm-core` cannot build. Missing: the listing of the four directories, the mapping of a lock source, the refusal for another project, `update_available` for a checkout.
  - verdict: corroborated | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitSourceKind.java:36, KitSource.java:92, KitIntake.java:335, SkillsLockReader.java:36; no listing of the four directories
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/kit/KitSpecificationTest.java:93-108` asserts the rows `kit-selection-data` and `kit-levels-engine` of `doc/plans/README.adoc`; a change of those rows changes that test with it.
  - verdict: corroborated | checked_at: 25dbf1c4e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: KitSpecificationTest.java:93-108; plans/README.adoc:515,545
- OBSERVED (re-worded 2026-12-26 after PLAN-KIT-10, #1264, `c0e897abe`; the first wording, "it reads the build systems only", no longer holds): `DetectedKit.of(modules, files, machineEcosystems, attributor)` (`pm-core/src/main/java/de/planmarshall/core/kit/DetectedKit.java`) gives `general` always, each ecosystem once and none the machine lacks, the unlisted modules (never for `docs`), and the ecosystems and technologies of the project's files with one file as evidence. The files are those of the crawl's answer (`DiscoveryOutcome.Discovered.files()`), relative to the project root; no stored record holds them. No main code calls it.
  - verdict: corroborated | checked_at: 25dbf1c4e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: as reworded: DetectedKit.java re-read after #1264
- OBSERVED (deliverable 5): `pin_unchanged` where pin and digests are equal and `installed` — `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitIntake.java:276-279`; `installed` answers `true` for a server (`:319-322`), the pin of a `remote` or `directory` source is a content digest (`:462-469`). The specification: refused "only where nothing differs from what is recorded and installed" — `doc/specification/kits/02-intake.adoc` (An update at the recorded pin).
  - verdict: corroborated | checked_at: 25dbf1c4e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: KitIntake.java:276-279,319-322,462-469 re-read
- OBSERVED (deliverable 6): the snapshot `intake.recorded()` is the entry a take-back restores — `KitIntakeRecorder.java:223,326-327`; `undone` reverts the entry before the override and the credential (`:326-336`), and a throwing credential call skips `staged.restore()` and gives the one refusal text (`:281-287`); ADR `doc/adr/035` cites the lines 237 and 284 of the class.
  - verdict: corroborated | checked_at: 25dbf1c4e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: KitIntakeRecorder.java:221-226,281-287,321-337 re-read; ADR 035:118-119
- OBSERVED (landing of PLAN-KIT-13, #1241, `71bbc472e`; an input of deliverable 2): nothing checks that a `refines` names the `provides` of an item of the layer above, as `doc/specification/kits/03-labels-and-match.adoc:148` and `kits/01-items-and-registry.adoc:55` ask. `KitOrder.order` (`pm-core/src/main/java/de/planmarshall/core/kit/KitOrder.java:51-53`) then throws "form a cycle" for one such edge, and so do `TaskKitResolver.resolve` and `dryRun` (`TaskKitResolver.java:73,102-115`), without a kit and without a finding; the union of a plan can throw where every task resolves alone. Decide where the level operations refuse or report it, and record it in the ADR of deliverable 2.
  - verdict: corroborated | checked_at: 25dbf1c4e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: KitOrder.java:46-53; TaskKitResolver.java:70-75; kits/03:148 re-read
- OBSERVED (PLAN-KIT-10, #1264; an input of deliverable 2): `ProjectKit.from` also refuses an item both switched on and switched off, a replacement of an item by itself and replacements in a circle, each named by its rule (ADR `core-config/017`), while the canonical constructor copies without those rules. The transitions of `allow` and `deny` must not build a value that this reader refuses.
  - verdict: corroborated | checked_at: 25dbf1c4e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ProjectKit.java:30-41 and its javadoc on the constructor; ADR core-config/017

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/kit/` (new files: default whitelist, level operations, checkout listing)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ProjectKit.java`, `pm-core/src/main/java/de/planmarshall/core/config/ConfigFileReader.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/EpicSelectionStore.java` and `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-epic-selection.schema.json` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/kit/`, `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java` (deliverable 4: every schema file of the module is pinned there; the running PLAN-CL-13 replaces the pin form by `SchemaPins` of `pm-core` and adds `schema-first-digests.txt`: once it is on `main`, pin the new schema in that form)
- OBSERVED: `pm-core/doc/developer/core-config.adoc` [append]
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/` (the adoption of deliverable 3 builds a `KitIntakeRequest`, a type of `pm-runtime`)
- HYPOTHESIS: `pm-core/doc/developer/core-kit.adoc`, `pm-runtime/doc/developer/runtime-kit.adoc` [append]
- HYPOTHESIS: `pm-core/doc/adr/core-kit/`, `pm-core/doc/adr/core-config/`, `pm-runtime/doc/adr/runtime-kit/` (R11)
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/kits.adoc`, `doc/implementation-watch/store-schemas.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitIntake.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitIntakeCase.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/KitIntakeServerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/KitIntakeUpdateTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitIntakeRecorder.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/KitIntakeConfirmationTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/KitIntakeScreeningTest.java`
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/kit/DeliverableLabeller.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/kit/DeliverableLabellerTest.java`
- OBSERVED: `doc/specification/kits/04-levels-and-selection.adoc` [append]
- OBSERVED: `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationStore.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationStoreTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleFileRulesTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-config/`
- OBSERVED: `pm-core/doc/adr/core-discovery/`
- OBSERVED: `pm-runtime/doc/developer/runtime-config.adoc` [append]
- OBSERVED: `pm-core/doc/developer/core-discovery.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-06, PLAN-KIT-08, PLAN-KIT-10
- Overlaps with: the closure epic's PLAN-CL-13 (`ConfigFileKindPinTest` and `KitFetchIT` of `pm-runtime`; its branch takes ADR `core-config/018`)
- Adjacent to: `local-config.schema.json` is unchanged unless deliverable 2's serialisation needs it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-12-kit-levels-engine.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
