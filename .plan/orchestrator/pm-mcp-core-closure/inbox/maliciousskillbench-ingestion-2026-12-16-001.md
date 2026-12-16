envelope_version=1
sender_type=orchestrator
sender_id=maliciousskillbench-ingestion-2026-12-16
epic=pm-mcp-core-closure
kind=finding
created=2026-12-16T16:53:31Z

# Corpus: no public dataset on an operator's machine (code follow-ups)

## Where it comes from

The ingestion of MaliciousSkillBench, analysed in plan-marshall-documentation `doc/articles/maliciousskillbench.adoc`
(candidate 5, the operator's decision). The documents landed as pm-mcp-core#1014 (merge `de92c42ba`),
plan-marshall-mcp#139 (merge `91f001a0`) and plan-marshall-documentation#264 (merge `2bd7307c`). No code was
touched.

## Decision: the release ships only the corpus's own items

Milestone 4 (role qualification). The daemon fetched each corpus source's public dataset into a cache on the operator's
machine when a role was graded, so a dataset of poisoned skills or injections would be loaded onto every client. The
release now ships only the corpus's own items, and a grading on an operator's machine reads them alone. Public datasets
are read only by the local verification of the project's own development. No shipped module holds the import, and the
runtime makes no fetch for the corpus.

This message hands over the new package `corpus-import-out-of-the-release` (`doc/plans/`, index row `open`, Milestone 4).
It falls in this epic's Vision, which requires every package of the index to be done or dropped.

Specification:

- `doc/specification/model-work/01-roles-and-configuration.adoc#corpus-sources` (the two parts; _What it measures_)
- `doc/specification/credentials-and-enrolment/03-audit-and-outbound-https.adoc#no-corpus-fetch` and
  `#closed-outbound-list`
- `doc/specification/timeouts/03-retention-harness-config.adoc#outbound-http-timeouts` and `#corpus-file-bound`
- Requirement `PM-WORK-6` (plan-marshall-documentation)

_Built today_ (pm-mcp-core `origin/main` at `de92c42ba`):

- `pm-core/src/main/java/de/planmarshall/core/role/corpus/CorpusImport.java:62`, with the source formats, row readers
  and item generation of the same package, in a shipped module.
- `pm-runtime/src/main/java/de/planmarshall/runtime/corpus/HuggingFaceSourceRepository.java:58` and
  `LfsBatchClient.java:70`, and `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitSourceRepository.java:43`:
  the three fetch implementations, all in shipped modules.
- `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java:170` and `:173` admit the two
  `pm-runtime` classes as destination classes, and `:331` and `:420` use `HuggingFaceSourceRepository` as the guard's
  non-vacuity anchor.
- `pm-core/src/main/resources/de/planmarshall/core/role/qualification/qualification-record.schema.json:6` and `:29`
  require `missed_sources`; `QualificationRecordCodec.java:75` reads it.

## Recommended actions

1. Stage the package `corpus-import-out-of-the-release` as a plan of this epic. Its tasks name the anchors above, and the
   trace decides where the local verification's code lives: a module that is built but never released, or the test
   sources of `pm-mcp-server` in plan-marshall-mcp beside `CorpusSourcesTest`.
2. When the two destination classes leave `pm-runtime`, the guard needs another non-vacuity anchor. Otherwise
   `OutboundCallsArchTest` passes vacuously (its `:331` and `:420`). The package's Done When names the guard test that
   fails on a fixture class reaching a corpus destination.
3. plan-marshall-mcp's package `qualification-corpus-in-the-build` now depends on this package: the release ships no
   manifest, overlay or dataset. That repository has no orchestrator epic, so nothing was sent there.
