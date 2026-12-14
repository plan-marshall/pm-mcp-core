envelope_version=1
sender_type=orchestrator
sender_id=data-contracts-ingestion-2026-12-14
epic=pm-mcp-core-closure
kind=finding
created=2026-12-14T12:30:48Z

# Configuration file kinds, the version pin and the check of a checkout (code follow-ups)

Where it comes from: the analysis `doc/articles/data-contracts-executable-governance.adoc` of plan-marshall-documentation
(an ingestion of a heise article on data contracts, applied to our configuration files), landed with pm-mcp-core
#926 (`f7efdd78`), pm-mcp-clients #845 (`a7edacec`) and plan-marshall-documentation #241 (`f36c1cc5`). No
code was touched. The specification anchors below state the rules; this message restates none of them.

## Decisions and their code

### 1. The version pin per file kind (Milestone 6)

- Target: one pin test per owning module (`pm-core`, `pm-runtime`) that lists every kind of the table of configuration
  file kinds and every server store it owns with its current `format_version` and the SHA-256 of its schema file (or of
  the canonical serialization of a fixture document where the schema is a type and its codec, as for the enrolment). A
  changed shape under an unchanged version fails, unless the pin names the ADR that decides the change in place.
- Specification: `doc/specification/store-schemas/01-format-and-session-log.adoc#format-versioning` (item 1, "A changed
  shape is a new version"); `doc/specification/domain-extensions/06-configuration.adoc#config-file-kinds`; § 6
  Build-Time Verification of the same file; watch item `PM-WATCH-STORE-65` (its guard names the matched pair and the
  non-vacuity check).
- Built today (`origin/main` at `f7efdd782`): schema-parity tests compare single schemas with their codecs
  (`pm-core/src/test/java/de/planmarshall/core/config/EffectiveConfigKeysSchemaParityTest.java`,
  `.../role/qualification/QualificationRecordSchemaParityTest.java`); no test pins a kind's version with its shape.
  The two cases the pin would have caught are ADR `core-store/085` (decided) and the tightened `commit_identity`
  pattern (`PM-WATCH-STORE-62`).

### 2. A schema and a consequence for the sanity-check team files (Milestone 6, with the sanity-check phase)

- Target: `.marshall/sanity/<check>.json` gets a closed schema file in the module that writes it, a refusing fixture per
  rule, and its consequence class `refuse_lifecycle` like every team file.
- Specification: `domain-extensions/06-configuration.adoc#config-file-kinds` (row "Sanity-check files");
  `phase-workflows/09-sanity-check.adoc#sanity-check-storage`; watch item `PM-WATCH-EXT-43`.
- Built today: no writer or reader of these files exists; `sanity` appears only as the phase id
  (`pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java:130`, `MetricsRow.java:133-134`), and no schema
  file is under `pm-core/src/main/resources/de/planmarshall/core/config/`.

### 3. The consequence class per kind, with the team-file readers (Milestone 6, the configuration model)

- Target: when the closed readers of the team files and the effective configuration are built, each kind's invalid file
  has the consequence class of its row; a reader without a row fails the population test of `PM-WATCH-EXT-43`.
- Specification: `domain-extensions/06-configuration.adoc#config-file-kinds`; requirement `PM-EXT-7`.
- Built today: the package `core.config` holds the machine stores (consents, model catalogue, role assignments) and the
  effective-configuration key table (`EffectiveConfigKeys.java`); the closed readers of `project.json`, `workflow.json`,
  `domains.json`, `build-map.json` and the effective configuration itself are not built yet (no class in
  `pm-core/src/main/java/de/planmarshall/core/config/` reads them).

### 4. The check of a checkout (Milestone 6, after item 3)

- Target: the engine side of `POST /api/v1/config/check`: given a checkout's root, run the team-file readers and the unit
  verification against the compiled invariants and defaults, read no machine level, write nothing, and return every
  finding with file, pointer or line, reason and consequence class.
- Specification: `domain-extensions/06-configuration.adoc#config-check`; requirement `PM-EXT-7`; the route in the local
  API table of plan-marshall-documentation (`doc/specification/runtime-model/01-processes-and-transport.adoc#local-api`);
  the verb in pm-mcp-clients (`cli-and-security/01-cli-and-installer.adoc#config-check-verb`).
- Built today: nothing; it reuses the readers of item 3.

### 5. For information: the runtime precondition of a harness profile (Milestone 14)

- The refusal `profile_requires_newer_runtime` (`harness-profiles/01-profile-schema.adoc#profile-sets`) belongs to the
  machine profile set item of Milestone 14, outside the staging window; nothing to do now. Built today:
  `ProfileValidator.java:396-399` checks only the version pattern of `min_daemon_version`.

## Recommended actions

1. Put items 1 and 2 into the plan that closes the configuration model's package, or into a new closure plan; item 1
   is independent of the readers and can be staged at once.
2. Items 3 and 4 belong to whichever plan builds the team-file readers and the effective configuration; item 4 also
   needs the route in `pm-mcp-server` (plan-marshall-mcp, which has no epic today): record it in the owed-outside
   register (R24).
3. The architecture enrichment's schema went to the inbox of `pm-mcp-core-architecture`; the verb to the inbox of
   `ui-improvements-2` of pm-mcp-clients.
