# PLAN-KIT-23: The screening of an intake and the kit's levels

epic: pm-mcp-core-kit
workstream: WS-06

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

## Objective

Two gaps of the intake's screening and the leftovers of PLAN-KIT-12 in the kit's levels, all in `runtime.kit` and all decided by the operator on 2026-12-27, and two leftovers of PLAN-KIT-20 in the same package (deliverable 5). Cut out of PLAN-KIT-16 on 2026-12-30 (its deliverables 7 and 6), which works in the records of the task and the plan. Sources: finding `pm-mcp-core-closure-003`, L1-1 of `landings/PLAN-KIT-11.md`, F1 to F5 of `landings/PLAN-KIT-12.md`.

## Deliverables

1. Level 1 reads the texts inside a tool's schemas (operator, 2026-12-27; finding `pm-mcp-core-closure-003`): level 1 runs stages 1 to 3 in refusing mode over the texts inside a tool's input schema, output schema and annotations as well, not over its name and description alone. `KitLevelOne.checkTools` (`:222-245`) checks them for their length only, while `job-runtime/03-parsers-and-gates.adoc:299` promises the stages for schemas, at the intake and on every read (a server has no read that runs level 1: `KitToolComparison` compares its tools by value since PLAN-KIT-20, and the sentence says so); `kits/02-intake.adoc:21` and `runtime-kit.adoc` say bounds and are corrected. Exempt are the technical values, which no model reads as prose (`$schema`, `$id`, `$ref`, `pattern` and the like): an ADR gives the closed list and says what holds for `enum`, `const`, `default` and `examples` and for a description of several lines, checked against real server schemas, so that legitimate servers are not refused in numbers.
   - Done when: tests seen failing first: a tool with a refused character or instruction shape in the `description` of a nested schema property, in the output schema and in an annotation is refused with the tool's name and the place. Matched controls: the same text without it and a schema with `$schema`, `$ref` and `pattern` pass. The three specification places (`job-runtime/03`, `kits/02:21`, `runtime-kit.adoc`) say the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
2. The key of the verdict cache (operator, 2026-12-27; L1-1 of `landings/PLAN-KIT-11.md`): the verdict cache is keyed by the text and the declared purpose of the item (its id and description) together: `KitVerdictCache` (`:62,77`) keys by the text's digest alone, although `model-work/07-untrusted-text-screening.adoc:96-97` judges a text against that purpose. Correct the two sentences that key by the text alone (`kits/02-intake.adoc:29`, `model-work/07-untrusted-text-screening.adoc:98`), `runtime-kit.adoc:104,344-345`, ADR `runtime-kit/014` and the Javadoc of `KitVerdictCache`. No verdict is stored under the old key: the cache is in memory and ends with its instance (`KitVerdictCache.java:34`). For a server the description is its id, so its purpose is the id alone. OPERATOR DECISION 2027-01-02: an update of a skill whose description changed screens every file again, not the changed files alone. `KitIntake.changed` (`:494-502`) leaves out every part whose text is the recorded one, so today such an update never asks the cache for the other files, whatever its key is. The registry holds no description, and its schema stays as it is: the recorded description is read from the installed `SKILL.md` whose digest is the recorded one, and where that file is missing, cannot be read or is another one, every file is screened. An ADR of `runtime-kit` holds the decision; `kits/02-intake.adoc:29` ("on the changed files only") names the exception. A server's update is not touched, because its purpose is its id.
   - Done when: tests seen failing first: the same text in an item of another purpose is screened again. An update that changes the description alone screens every file, and so does one whose installed `SKILL.md` cannot be read or is not the recorded one. Matched controls: the same text and purpose uses the stored verdict; an update that changes the body of `SKILL.md` and keeps the description, and one that changes another file, screen the changed file alone; a server's update screens the changed tools alone. The two sentences, the developer documentation, the ADR and the Javadoc name the purpose as part of the key.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
3. The listing of a checkout's skills (leftover of PLAN-KIT-12, operator 2026-12-27): one link in a checkout must not make the listing of all its skills fail: `CheckoutSkills.present` (`:199-210`) rethrows an access refused behind a link that leads out of the checkout and a target name that is too long, and two links that lead through each other (`a -> b/x`, `b -> a/y`) are not seen as a circle; such an entry is left out and named in the listing, while a directory of the checkout itself that cannot be read still fails it.
   - Done when: tests seen failing first: a checkout with a link to a directory outside that may not be entered, one with a target name over 255 characters and one with two links through each other each list the other skills and name the entry. Matched control: an unreadable skill directory of the checkout itself fails the listing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
4. The kit's levels (leftovers of PLAN-KIT-12, operator 2026-12-27): (a) OPERATOR DECISION 2026-12-27: a skill the project itself brought stays in effect in an epic that holds it when the project denies it, as ADR `runtime-kit/019` and `KitOffer.forEpic` have it; correct the sentence of `kits/04-levels-and-selection.adoc:51` that says the opposite and the Javadoc of `EpicSelectionStore.java:42-43`. (b) An invalid `kit` member of `local-config.json` is repaired by the store's write, as `MachineConfigurationStore` does for `ecosystems` (ADR `runtime-config/014`): `ProjectKitCodec.read` refuses it first, so `allow` and `deny` are blocked until a hand edit.
   - Done when: tests seen failing first: a `kit` with an overlap is repaired by a write at the document's revision with every other member unchanged. Matched controls: another invalid member and an outdated revision are refused and the file is unchanged. The specification, the ADR and the Javadoc say the same about the skill of a project.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. Leftovers of PLAN-KIT-20 (F4 and F7 of `.plan/orchestrator/pm-mcp-core-kit/landings/PLAN-KIT-20.md`), folded under the operator's leftovers rule. (a) A skill directory that is gone and has a file or a link that leads nowhere in its place counts as changed, as a missing one does: `KitSkillRead.read` (`:113-125`) answers `file_unreadable` and leaves the item `active` and offered. A directory that is there and cannot be read still writes no status (ADR `runtime-kit/021`). (b) `KitRegistryStore.refuse` reads again where another writer changed the registry between its read and its write (`:254-259`), and no test fails without it.
   - Done when: tests seen failing first: a skill directory replaced by a regular file and one replaced by a dangling link each refuse the read and leave the entry `refused`; a refusal whose registry is changed between the read and the write is still written, and the other writer's change stays (seen failing with the branch taken out). Matched control: an unreadable directory refuses the read and writes no status.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (one ADR per decision, next free number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double (EasyMock).
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Nothing is owed outside by this plan.

## Claim Labels

- OBSERVED (at `6e1fbab64`): `KitLevelOne.checkTools` (`:222-245`) checks a tool's schemas for their length alone (`schemaText(tool).length()`).
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitLevelOne.java:222-245
- OBSERVED (at `6e1fbab64`): `KitVerdictCache` keys by the digest of the text in `get` (`:62`) and `put` (`:77`) and lives in memory (`:34`).
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitVerdictCache.java:34,62,77
- OBSERVED (at `6e1fbab64`): `CheckoutSkills.present` (`:199-210`) rethrows an `AccessDeniedException` and every failure `leadsNowhere` does not recognise.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: CheckoutSkills.java:199-210
- OBSERVED (at `6e1fbab64`): `EpicSelectionStore.java:42-43` says that an item the project denied afterwards is not in the epic either.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: EpicSelectionStore.java:42-43
- Verify-first clause: none is open. Whether a changed description screens every file again is the operator's answer of 2027-01-02 in deliverable 2.
  - verdict: unverifiable | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: a statement that no question is open; answered by the operator 2027-01-02

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/doc/adr/runtime-kit/`
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- HYPOTHESIS: `doc/LogMessages.adoc` [append] (a new record of deliverable 3)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectKitStore.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectKitCodec.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ProjectKitStoreTest.java`
- OBSERVED: `pm-core/doc/developer/core-store.adoc` [append]
- HYPOTHESIS: `pm-core/doc/adr/core-store/`
- OBSERVED: `doc/specification/kits/04-levels-and-selection.adoc`
- OBSERVED: `doc/specification/kits/02-intake.adoc`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc` [append]
- OBSERVED: `doc/specification/model-work/07-untrusted-text-screening.adoc` [append]
- OBSERVED: `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Overlaps with (read 2027-01-02): PLAN-KIT-24 of this epic works in the same package `runtime.kit`: one after the other, in either order. PLAN-KIT-22 runs; it may run beside this plan, and shares documents and the directory of the ADRs of `runtime-kit` (numbers: the next free one on `origin/main`). PLAN-KIT-20 (#1374), PLAN-KIT-21 (#1391) and PLAN-AR-38 (#1392) have landed. No production source is shared with the plans that run on 2027-01-02; PLAN-CL-121 and PLAN-CL-127 share `RuntimeLogMessages.java` and `doc/Traceability.adoc`. Free WARN identifiers there are few: take the next free one after merging `main` in.
- Adjacent to: PLAN-KIT-16, which these deliverables left; it changes no main source of `pm-runtime`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-23-the-screening-of-an-intake-and-the-kits-levels.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
