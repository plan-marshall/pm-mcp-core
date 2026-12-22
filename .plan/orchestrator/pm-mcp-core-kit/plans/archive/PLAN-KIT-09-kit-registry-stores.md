# PLAN-KIT-09: Registry and vocabulary stores, kit check and update data, imports

epic: pm-mcp-core-kit
workstream: WS-05

## Objective

Build the machine's kit stores in `pm-runtime`: the item record and `kit/registry.json`, the vocabulary store `kit/vocabulary.json`, the pure `kit check` and `kit update` data, and the two import parsers. The intake driver (PLAN-KIT-11) writes through this store; the operator acts and screens stay owed outside.

## Deliverables

1. Item record, closed schema and codec for `kit/registry.json` (kinds `skill`, `server`; origin; source forms with pin; licence; digests; verdicts incl. `untrusted`; labels per axis; `provides`, `refines`, `use`; status `active`, `refused` with reason, `update_available` with new pin; server fields), validated on every read; a source without a pin refused `pin_missing`; the shipped items added from a port on every read, only a switch-off or replacement kept as an entry of origin `shipped`.
   - Done when: failing at `2e4b02acc`: round trip, each refusal and the shipped overlay have fixtures; an undeclared member is refused. The source record carries `release_url` (a URL or an explicit none), the member PLAN-KIT-11 deliverable 1 fills at add time (operator decision 2026-12-21); a source of kind archive or release-asset without either is refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. Registry store under `locks/kit.lock` with `revision` and the first-wins `conflict`: record on confirmation, status changes, shipped switch-off or replacement, removal refused `item_in_use` naming the projects and epics (users passed in by a port) and returning the server credential key `mcp-<server_id>` to delete.
   - Done when: failing at `2e4b02acc`: a concurrent stale write is refused; removal of a used item is refused naming users; removal of an unused server returns its key.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Vocabulary store `kit/vocabulary.json`: operator technologies (ecosystem, parent, implied concerns, detection rule, globs) and aliases, merged with the compiled vocabulary on read via PLAN-KIT-06's `KitVocabulary`, never shadowing a compiled technology.
   - Done when: failing at `2e4b02acc`: round trip, shadowing refused, merge order fixed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Pure `kit check` report (newer commit or release per item, age of the recorded pin, built from `ReleaseLookup.Result` values; read-only) and `kit update` diff (files added, removed, changed by digest; status `update_available` carries the new pin, never applied by itself).
   - Done when: failing at `2e4b02acc`: diff fixtures for each file change class and a check report for `Newer`, `None` and `Failed`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. Import parsers for a `skills-lock.json` of `npx skills` and an `/.well-known/agent-skills/index.json`: each entry becomes an intake request with its locked commit or pin; an entry without a pin is `pin_missing`. First step (verify-first): the specification names the formats but no field names (`kits/01-items-and-registry.adoc:70`); record the accepted subset of each in the specification before coding, confirmed with the operator.
   - Done when: failing at `2e4b02acc`: fixtures for valid, unpinned and malformed documents.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13 (both schemas new under `format_version` 1, pinned by the kind-pin test and an ADR); R11 (`pm-runtime/doc/developer/runtime-kit.adoc` and one ADR per decision; next free ADR number at outline); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module runs, `verify -Pcoverage`, then both integration profiles. Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is 0, or each remaining finding's key is selected for dismissal by the operator; `unknown` for a failed read, never 0.
- Owed outside: `pm-operator kit add|remove|check|update` and their screens (`pm-mcp-clients`), the endpoints (`plan-marshall-mcp`). `pm-runtime` depends on `pm-core` and `pm-api` alone, so no engine type is referenced.

## Claim Labels

- OBSERVED: the stores, their writer lock and fields are fixed — `doc/specification/store-schemas/12-machine-stores.adoc:144-153`; item record — `doc/specification/kits/01-items-and-registry.adoc:62-74`.
  - verdict: corroborated | checked_at: 9d99a84c17b28e8a2ae68a8e870063f128c7f423 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: at 2e4b02acc store-schemas/12 fixes the two stores, the lock and the fields, kits/01 the item record; read at the cited lines
- OBSERVED: `pm-runtime/.../runtime/kit/` holds the fetchers, scan and verdict only; no registry class exists — directory listing at the head.
  - verdict: corroborated | checked_at: 9d99a84c17b28e8a2ae68a8e870063f128c7f423 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: the base tree of runtime/kit holds the fetchers, scan, verdict and package-info only
- OBSERVED: the machine stores are written by a store class under `locks/<name>.lock` — `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationStore.java:38`.
  - verdict: corroborated | checked_at: 9d99a84c17b28e8a2ae68a8e870063f128c7f423 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: MachineConfigurationStore writes under locks/machine-config.lock
- HYPOTHESIS: schema resources live beside the codec in `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/` (ADR core/016 rule; verify at `pm-runtime/src/main/resources/de/planmarshall/runtime/config/`).
  - verdict: corroborated | checked_at: 9d99a84c17b28e8a2ae68a8e870063f128c7f423 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: runtime/config resources hold the schemas beside their codecs; the kit schemas follow
- HYPOTHESIS: the credential delete and the `item_in_use` users are ports because the registry may not see the credential or project stores; verify at `runtime/credentials/` (verify-at-outline).
  - verdict: unverifiable | checked_at: 9d99a84c17b28e8a2ae68a8e870063f128c7f423 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: built as ports; no rule read forbids the access, SecretStore is in the same module (ADR runtime-kit/002)
- HYPOTHESIS: the spec's field names for `skills-lock.json` and the agent-skills index are not in the repository (not_shown_by_reading).
  - verdict: corroborated | checked_at: 9d99a84c17b28e8a2ae68a8e870063f128c7f423 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: kits/01 at the base names both formats and no field names; subsets recorded by the plan

## Expected Surface

- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/` (new registry, vocabulary, check, diff and import classes, and an append to the package's documentation file)
- HYPOTHESIS: `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-registry.schema.json` (new)
- HYPOTHESIS: `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-vocabulary.schema.json` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/` (new tests)
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc` [append]
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-kit/` (ADRs, new directory)
- OBSERVED: `doc/specification/kits/01-items-and-registry.adoc` (import subset)
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/kits.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-06
- Overlaps with: PLAN-KIT-07 and PLAN-KIT-11 (package `runtime/kit`, `runtime-kit.adoc`; disjoint files)
- Adjacent to: `pm-runtime/.../config/MachineConfigurationStore.java` is read, not changed.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-09-kit-registry-stores.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.