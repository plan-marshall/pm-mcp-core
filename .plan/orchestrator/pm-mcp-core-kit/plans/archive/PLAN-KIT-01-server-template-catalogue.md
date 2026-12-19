# PLAN-KIT-01: The catalogue of local MCP server templates

epic: pm-mcp-core-kit
workstream: WS-01

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off.
> Lives at `plans/PLAN-KIT-01-server-template-catalogue.md` and is queued as one row file, `queue/PLAN-KIT-01.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT: the emitted command is a one-line pointer and carries no brief.

## Objective

Build the records a local MCP server starts from: the catalogue `server-templates` (schema `server-template-v1`) on the
one catalogue mechanism `core.catalogue` that PLAN-CL-93 landed, its validator with a refusing fixture per rule, the
shipped file, and the kit item reference `template_id@version` with its verdict (`current`, `update_available`,
`template_unknown`). Nothing here starts a server: the pool process is PLAN-KIT-02. This is item 10 of the message
`pm-mcp-core-closure-001` (Z1, D4), first half.

## Deliverables

1. **The record family `server-templates`: the descriptor, the closed schema `server-template-v1`, the validator and the shipped file (tests first, R10, R13).**
   - Done when: (a) a record carries exactly the members of `domain-extensions/07-catalogues.adoc#catalogue-server-templates` (`template_id` the key, `version`, `package` — a package with its version and SHA-256 digest, or an executable with its SHA-256 digest —, `argv`, `env` the allowlist of variable names, `egress_hosts`, `state` one of `per_worker` and `shared`, `tools_by_role_class`, `enabled` the reserved switch); the schema is closed (`additionalProperties: false`, `format_version` 1, R13: no reader of another version) and the validator refuses, each with its own refusing fixture and its finding naming the member, a missing or malformed digest, an `egress_hosts` entry that is no host, an `env` entry that is no variable name, a `state` outside the two, a `tools_by_role_class` key that is no role class (`RoleClass`), and a duplicate `template_id`; (b) the descriptor is registered with `core.catalogue` through one `CatalogueDescriptor` — levels release and machine only (no project level), every member operator-only (`PM-WATCH-EXT-46`: a record at a team-settable level is refused), the machine file carrying the HMAC sidecar — and an invalid machine record is refused with its finding while the release record of the same `template_id` stays in force (matched control: a valid machine record replaces the release record as a whole); (c) `catalogues/server-templates.json` is shipped with its entry in the module's `resource-config.json`, and holds no record unless `07-catalogues.adoc` names one at the verify-first (the release ships no invented server; a record the spec names is shipped with its pin read from the spec, never from memory); a native-image test shows the resource is reachable the way `CatalogueNativeImageTest` shows it for the other shipped catalogues. Holds at `186abed6b` for the mechanism this builds on, and no class of `pm-*/src/main` reads a template today.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The kit item reference `template_id@version` and its verdict against the effective record (tests first, R10).**
   - Done when: (a) a pure value `TemplateRef` parses `template_id@version` (the `template_id` by the grammar of the key, the `version` by the member's grammar; a text without the `@`, with two, or with an empty side is refused naming which) and prints back the text it was parsed from; (b) a pure function from a `TemplateRef` and the effective catalogue returns one of three verdicts: `current` (the effective record of that `template_id` carries that `version` and the pin the item was recorded with), `update_available` (the effective record carries another `version` or another pin; the item "is not started until `kit update` has run the intake on the effective record", so the verdict carries the effective record's version and pin for the caller's refusal text) and `template_unknown` (no effective record: switched off, removed, or never present), each with a test, and the three are told apart from "the catalogue could not be read" (a refusal of the loader), which is its own result and never one of the three (ADR-019); (c) the edge cases of the consumer-visible set — the field set a caller reads is `template_id`, `version`, `pin`, `verdict`: an empty catalogue, a record switched off at the machine level over a shipped one, two items naming one `template_id` at two versions, and a version that sorts higher or lower than the effective one (any difference is `update_available`; the reference is compared for equality and never ordered), each pinned by a test. The `kit update` act and the intake that re-records the pin are not here (KIT-03 and the assembly).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope and owed: the registration of the catalogue's digest in `config_hash` and its entry in `EffectiveConfiguration.catalogues` have no production caller for any catalogue (closure Open Defect M2); this plan registers the descriptor like `ReviewBotCatalogue` does and adds no caller, and its landing says so. The shipped records' content of the assembly's build test and the native-image registration in `pm-mcpd` are owed to `plan-marshall/plan-marshall-mcp` (R24).
- The package and module of the records are decided at the verify-first by one rule: the validator needs no type of `pm-runtime` (it names no implementation registry), so the records live in `pm-core` beside `core.catalogue`; if the verify-first finds a `pm-runtime` type the validator must be handed, they live beside `ProviderCatalogue` in `pm-runtime` and the plan says why in its ADR.
- Documentation (R11): the developer guide of the package and one ADR for where the records live, the next free ADR number at outline time and renumbered against `origin/main` before finalize, never assumed. Log records (R12): none expected; a new `LogRecord` goes to the module's holder with its `doc/log-messages` listing regenerated.
- Waits outside this epic (R23): none for the start; PLAN-CL-93 landed (#991, `42444d107`).
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double; every assertion carries a message of 20 to 60 characters; test data come from `cui-test-generator`, a literal only where it is the contract (a digest form, a spec member name), said in the display name.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module runs of the module the records live in, `verify -Pcoverage`, then the integration profile of that module.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: no class of `pm-*/src/main` starts an upstream server or reads a template — read at `pm-runtime/src/main/java/de/planmarshall/runtime/` (no `template` or `upstream` symbol outside configuration keys) at `186abed6b`
  - verdict: corroborated | checked_at: 559669a8c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: git grep at 559669a8c^ finds no template reader or upstream starter in pm-*/src/main; PmExecLauncher and LspClient start no template server
- OBSERVED: the catalogue mechanism exists as `core.catalogue` with `CatalogueDescriptor`, `CatalogueLoader`, `CatalogueValidator`, `EffectiveRecord` — read at `pm-core/src/main/java/de/planmarshall/core/catalogue/` at `186abed6b`
  - verdict: corroborated | checked_at: 559669a8c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: CatalogueDescriptor.java, CatalogueLoader.java, CatalogueValidator, EffectiveRecord all present at the base; the merge adds only refuseDuplicateKeys
- OBSERVED: the members, the levels and the reserved switch of the record are the table of `doc/specification/domain-extensions/07-catalogues.adoc` — read at `#catalogue-server-templates`, `:382-415`
  - verdict: corroborated | checked_at: 559669a8c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: 07-catalogues.adoc:380-415 lists the nine members, release and machine levels, every member operator-only, HMAC sidecar; descriptor and schema match
- OBSERVED: the catalogue digest in `config_hash` and `EffectiveConfiguration.catalogues` have no production caller — read in `landings/PLAN-CL-93.md` of `pm-mcp-core-closure` (re-read there at the merge commit)
  - verdict: corroborated | checked_at: 559669a8c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: no production caller of ConfigHash.compute( or new EffectiveConfiguration( in */src/main/* at 559669a8c; the landing adds none
- HYPOTHESIS: the validator needs no type of `pm-runtime`, so the records belong in `pm-core` — confirm/refute at `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueDescriptor.java` § the validator member and `pm-runtime/src/main/java/de/planmarshall/runtime/config/ProviderCatalogue.java` § what it is handed (verify-at-outline)
  - verdict: corroborated | checked_at: 559669a8c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: CatalogueDescriptor.validator takes a JsonNode; ServerTemplateCatalogue.java:24-27 imports only core.role.RoleClass; no pm-runtime import
- HYPOTHESIS: the spec names no shipped template record, so the release ships an empty list — confirm/refute at `doc/specification/domain-extensions/07-catalogues.adoc` § `catalogue-server-templates` and `doc/specification/kits/01-items-and-registry.adoc` § `kit-shipped` (verify-at-outline)
  - verdict: corroborated | checked_at: 559669a8c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: the spec section names no template record; catalogues/server-templates.json ships records and retired as empty arrays
- HYPOTHESIS: the item's recorded pin is available to the caller as a value (`template_id@version` plus a pin) — confirm/refute at `doc/specification/store-schemas/12-machine-stores.adoc` § `kit-registry` (verify-at-outline)
  - verdict: corroborated | checked_at: 559669a8c | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: TemplateVerdict.evaluate takes recordedPin as a String parameter; the future registry writer of the pin is not built, so only the caller-side premise holds
- Verify-first clause: the catalogue's kind registration is what `CatalogueLoader` asks of a descriptor at `186abed6b`; re-read `UnregisteredKindException` and `CatalogueRequest` before writing the descriptor, since the closure epic's follow-ups may have changed them.

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplateCatalogue.java` (new; the descriptor, the validator and the typed reader; module and name decided at the verify-first)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplate.java` (new; the record)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/catalogue/TemplateRef.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/catalogue/TemplateVerdict.java` (new)
- HYPOTHESIS: `pm-core/src/main/resources/de/planmarshall/core/catalogue/server-template-v1.schema.json` (new)
- HYPOTHESIS: `pm-core/src/main/resources/catalogues/server-templates.json` (new)
- OBSERVED: `pm-core/src/main/resources/META-INF/native-image/de.planmarshall/pm-core-catalogues/resource-config.json`
- OBSERVED: `pm-core/src/main/resources/catalogues/review-bots.json` (read only; the shape the shipped file follows)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/catalogue/ServerTemplateCatalogueTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/catalogue/TemplateRefTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/resources/de/planmarshall/core/catalogue/server-templates/` (new; one refusing fixture per rule and the matched controls)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueNativeImageTest.java` (read; extended by one case or a sibling test)
- HYPOTHESIS: `pm-core/doc/developer/core-catalogue.adoc` [append]
- HYPOTHESIS: `pm-core/doc/adr/core-catalogue/NNN-the-server-templates-live-in-pm-core.adoc` (new; number at outline, R11)
- OBSERVED: `doc/implementation-watch/job-runtime.adoc` [append] (the status line of `PM-WATCH-JOB-52`)
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `doc/log-messages/pm-core.adoc` (regenerated by the holder test only if a record is added)

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic (R23): none for the start.
- Overlaps with: PLAN-AR-15 (architecture epic, staged) registers three other catalogues on the same mechanism and edits `core-catalogue.adoc` and the native-image `resource-config.json`, an append on both sides; whichever lands second reads the other's records at its verify-first.
- Adjacent to: `ProviderCatalogue` and `ReviewBotCatalogue`, read as the pattern and not edited; the pool process of a template is PLAN-KIT-02.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-01-server-template-catalogue.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
