# PLAN-CL-86 landing — the configuration model

PR #951, merge commit `d12a504cb` (2026-12-15). Lane plan id: `rb-cl-86-configuration-model`. Harness `opencode`, model
`deepseek-v4.1-flash/high`. Eight deliverables, all reported "met"; the lane dispatched no self-review before the PR (open rule break,
honestly reported, `self-review:budget-exhausted`). Operator decisions taken at the outline: the compiled default table approved as listed;
the resolver takes the machine-level values as caller input; the format-version pin covers `pm-workflow`; the checkout check is a port in
`pm-core` for `project.json` and `workflow.json`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read the claimed majors at the merge commit
(`ConfigFileKindPinTest.java:30-114` and a count of the schemas without `format_version`, `ConfigFileReader.java:205-268` with
`EffectiveConfigKeys.find` and `config-workflow.schema.json:75`, `EffectiveConfigurationResolverTest.java:105-140`,
`ConfigHashTest.java:118-142`, ADR `core-config/012` for the operator review and the digest sentence, `CompiledDefaults.java:28-40`,
`ConfigFinding.java:20-28`, `EffectiveConfigurationResolver.java:310-315`, the watch diff, `doc/plans/README.adoc:266`). Build, coverage, Sonar
and the failing-at-base logs were not re-run.

## Verdict

The model exists and is wired in pm-core: 27-row compiled table, closed readers, resolver, `config_hash`, `CleanupSettings` switched to the
table, `ConfigCheck`. Three things the landing reports as met are not: D6 (the pins), the "equals its schema default" half of D1, and the
documentation Done-whens of D5, D7 and D8. 0 blockers, 8 majors (confirmed, grouped below), 18 minors. The package row says `done`.

## Majors, placed in a staged plan (PLAN-CL-59, now 8 deliverables: D6, D7, D8)

- M1 (D6, **not met**): the three `ConfigFileKindPinTest` classes are one file copied three times; one aggregate SHA per module (`:39`), not
  a per-kind (version, digest) pair, so any schema edit passes once the new PIN is pasted; `versionOf` answers `1` for a schema without
  `format_version` (`:96`), and 18 of the 73 `pm-core` schemas declare none (2 of 14 in `pm-runtime`, 5 of 7 in `pm-workflow`); the matched
  pair `shouldFailAnEditUnderAnUnchangedVersion` (`:58-67`) calls a private helper on a local `Map.of` and cannot fail; the population is every
  `*.schema.json`, not the kind table; the spec's "unless the pin names the ADR" is not implemented. Placed: **CL-59 D6**.
- M8: `doc/plans/README.adoc:266` says `done` for the package while D6 and the documentation of D5, D7, D8 are not met. Placed: **CL-59 D6**
  (README) and **CL-59 D8**.
- M2 (D1, by form only): `CompiledDefaultsTest.shouldCarryEveryOwnerValue` re-types the 27 literals; no test reads a schema `default` keyword
  and compares it with the row; the parity test pins only that a default exists. Placed: **CL-59 D7**.
- M3 (defect): `ConfigFileReader.walk` descends into every object (`:244`); `workflow.plan.phase-6-finalize.steps.*.params` is a registered
  OBJECT key (`EffectiveConfigKeys.java:107`) over an open schema node (`config-workflow.schema.json:75`), and `find` matches wildcards by equal
  segment count only, so a schema-valid `params` member is read as `unknown_config_key` with the refuse-lifecycle class. No fixture has a
  `params` member. Placed: **CL-59 D7**.
- M5 (cannot fail): `EffectiveConfigurationResolverTest.shouldNeverResolveOneKeyFromBothChains` (`:118-131`) resolves three keys and both
  assertions hold by construction; `ConfigHashTest.shouldListEveryEntryAndFinding` (`:134-136`) builds `EffectiveConfiguration` itself and
  asserts the size of the list it passed in, and the record has no producer in production. Placed: **CL-59 D7**; also the untested
  `ConfigCheck` branches (dangling link, non-regular entry, directory escape) and the dangling `.marshall` symlink read as clean.
- M4 (Done-when not met): PM-WATCH-STORE-25 and PM-WATCH-EXT-21 were deleted outright, but their guards (every server-owned store refuses
  an outdated format; `setup.reconcile-config` enters `setup.needs-repair`; `setup.check-operator-files` exits `malformed`) are not built or
  tested here; the landing does not name the readers and kinds the plan leaves out (`domains.json`, `build-map.json`, the sanity files, recipe
  descriptors, `enriched.json`), the plan that builds each, the kinds `ConfigCheck` leaves out, or who fills the `UnitVerifier` port (nothing
  implements it). Placed: **CL-59 D8**.
- M6: ADR `core-config/012` does not record the operator's review of the table ("Approve as listed", G15) that the spec requires in an ADR;
  `013` holds only the machine-level decision. Placed: **CL-59 D8**.
- M7 (false statements): `ConfigFinding.java:24` says the pointer is `null` for a resolver finding, while `EffectiveConfigurationResolver.java:310-315`
  always sets it; ADR `012` Consequences says "a changed row fails the digest test", while `CompiledDefaultsTest:109-122` compares two
  constructed copies and pins no digest; `CompiledDefaults.java:35` and PM-WATCH-STORE-13 say the floor row "references" the constant PLAN-CL-51
  D5 declares, while the constant is declared in `CompiledDefaults` itself. Placed: **CL-59 D8**.

## Surface

No undeclared production file reported. `generated-builder-refusal-exceptions.txt` (`pm-core` test resources) and `EnvelopeBudgetTest` were
touched; both are in the spec's surface.

## Minors (kept in this record only)

- `ConfigConsequenceClassTest` compares a hard-coded map with the enum's own constants (no negative control); `ConfigFileReaderTest.shouldKeepTeamKindsRefusingTheLifecycle` repeats it.
- `ConfigHash.units()` keeps caller order, so reordering units changes the hash while maps and files are order-independent.
- `ConfigUnit.origin` and `.verification` are free strings, not closed to `default|machine|project` and `verified|refused`.
- `ConfigFinding.Code.CONFIG_STEP_NOT_IN_UNIT` is declared and produced nowhere.
- `CleanupSettings.java:~275-280, ~379`: `reports_after_days` and `unenrolled_after_days` read the `plans_after_days` row; only the `plans` row is pinned against `CleanupDuration.DEFAULT_DAYS`; the `DEFAULT_*` constants are read only by the pin test.
- `CompiledDefaults.rows()` Javadoc says "in key order"; the rows are in table order.
- `EffectiveConfigurationResolver.keys()` emits container OBJECT keys beside their leaves, so the same data appears twice in entries and the hash.
- The derived map is accepted for any team key; nothing maps `DerivedFactKind` to keys; several allowed merge methods without `squash` still give `squash`.
- `EffectiveConfigKeys.find` matches a literal `*` member name by exact match, so a server named `*` is admitted.
- The spec edit in `07-project-configuration.adoc` dropped the key examples, the `depends_on_config` and `derived.push_remote` mentions and the `units[]` field shapes; they live only in the developer guide.
- Test data are inline JSON literals and fixed strings (CLAUDE.md asks for `cui-test-generator`); the landing defers it.
- Traceability omits `ConfigConsequenceClassTest`, `ConfigFileKindPinTest` (x3) and `ConfigCheckTest` for the PM-EXT-6 line; ADR 012 is not linked from `core-config.adoc`; `core-config.adoc` mentions `ConfigCheck` once and has no section on it.
- Hypothesis 3 of the landing (the machine value of `project_defaults` is not readable from `MachineConfigurationStore`) is confirmed by the leaf's reading of the typed `Snapshot`; hypotheses 1 and 2 hold.
- Owed outside (the landing's list, unchanged): `pm://project/config`, `POST /api/v1/config/check` and the `config_hash` wiring (`plan-marshall-mcp`); `pm-operator config` and `config check` (`pm-mcp-clients`); roadmap and concept documentation (`plan-marshall-documentation`); `PLAN-CL-51` D5's floor owner constant; `PLAN-CL-59` consumes the table and the resolver.
- Not verifiable here: the failing-at-base logs, coverage, Sonar; the local full `verify` fails in the untouched `pm-provider-git` on the host's `gpg.format=ssh`.
