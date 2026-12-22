# PLAN-KIT-12: Default whitelist, level operations, checkout adoption, epic selection store

epic: pm-mcp-core-kit
workstream: WS-04

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Build the levels of the kit as plain values: the default whitelist of a project without `kit` (the deliverable PLAN-KIT-05 cut), the narrowing operations with their refusals and the `provides` check at every level, the discovery of a checkout's own skills, and the epic's selection store.

## Deliverables

1. Default whitelist (the cut KIT-05 deliverable 3): a pure function over `DetectedKit` (PLAN-KIT-08), the shipped items and the machine's ecosystems answering three states (absent `kit` gives the proposal default, present with empty `items` is the operator's choice of none, present with items) plus a distinct empty default for a project that detects nothing; never an item from outside the release. Edge set, one criterion each: no detection, a module of an unlisted ecosystem, `general` always, `docs` off on the machine, duplicate detection, a shipped item switched off at the machine.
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

## Standing Constraints

- Workflow rules: tests first; R10; R13 (the epic schema is new under `format_version` 1, a `local-config` change stays in place); R11 (`core-kit.adoc`, `core-config.adoc`, one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: the operator acts `pm-operator kit allow|deny`, the onboarding and epic-start forms and the default units (item 18) (`plan-marshall-mcp`, `pm-mcp-clients`). A change reaching a running plan is PLAN-KIT-16.

## Claim Labels

- OBSERVED: an absent `kit` is `Optional.empty()`, present-empty is the operator's choice — `pm-core/src/main/java/de/planmarshall/core/config/ProjectKit.java:25-35` and `ConfigFileReader.java:244-251`; ADR `pm-core/doc/adr/core-config/016-an-absent-kit-is-not-an-empty-kit.adoc`.
- OBSERVED: the default whitelist was cut because no typed source existed — `doc/Traceability.adoc:3207-3212` and ADR core-config/016 Consequences.
- OBSERVED: the levels table and the adoption rules — `doc/specification/kits/04-levels-and-selection.adoc:17-59`.
- OBSERVED: the machine's `ecosystems` default is `["general"]` — `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json:105-112`; the Kits spec says `docs` is chosen by default (`kits/03-labels-and-match.adoc:93`): see the open question.
- HYPOTHESIS: no writer of `local-config.json` exists in this repository (`ConfigFileReader` only reads); confirm by searching `core/config` and `runtime/config` (verify before you build on it). If none exists, serialisation yields the member only.
- HYPOTHESIS: the checkout is read through a confined file port of `pm-runtime` (`runtime/workspace/WorkspaceConfinement.java`); confirm (verify before you build on it).

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/kit/` (new files: default whitelist, level operations, checkout listing)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ProjectKit.java`, `pm-core/src/main/java/de/planmarshall/core/config/ConfigFileReader.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/EpicSelectionStore.java` and `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-epic-selection.schema.json` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/kit/`, `pm-runtime/src/test/java/de/planmarshall/runtime/kit/` (new)
- OBSERVED: `pm-core/doc/developer/core-config.adoc` [append]
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/kits.adoc`, `doc/implementation-watch/store-schemas.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-06, PLAN-KIT-08, PLAN-KIT-10
- Overlaps with: PLAN-KIT-10 (`ProjectKit`, `ConfigFileReader`), PLAN-KIT-09 (package `runtime/kit`)
- Adjacent to: `local-config.schema.json` is unchanged unless deliverable 2's serialisation needs it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-12-kit-levels-engine.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.