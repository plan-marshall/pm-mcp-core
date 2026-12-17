envelope_version=1
sender_type=orchestrator
sender_id=maliciousskillbench-ingestion-2026-12-16
epic=pm-mcp-core-closure
kind=finding
created=2026-12-16T20:32:47Z

# Corpus import out of the release: done, nothing to stage (supersedes message 001)

## Where it comes from

Message 001 of this sender handed over the package `corpus-import-out-of-the-release`. The operator then had it done
outside a plan. It landed as #1020 (merge `9eeaa3b7f`), with plan-marshall/plan-marshall-mcp#140 (merge `21033d71`: the corpus
test on the new module in test scope, and the git-core SNAPSHOT route that plan-marshall-mcp lacked) and
plan-marshall/plan-marshall-documentation#265 (merge `b4441963`: Module Structure lists the new module).

## State

* The package row in `doc/plans/README.adoc` is `done`, and its file is deleted.
* The import, its manifests and overlays, the row readers, item generation and the Hugging Face, Git LFS and JGit
  fetches live in the new module `pm-corpus-sources`. The enforcer execution `corpus-sources` keeps every shipped
  module off it. `pm-core` keeps the item format and the validator of the own items.
* The qualification record has no `missed_sources`, and `RoleGrader` no longer refuses on a failed import.
* `OutboundCallsArchTest` lists no corpus destination. The temporary `PENDING_CORPUS_REMOVAL` set is gone with the
  classes it named.

## Recommended actions

1. Do not stage message 001; archive it with this one.
2. Nothing remains for this epic. The measurement half of the local verification (grading the shipped prompts on the
   generated items) is not built. It waits for the operator's decision on a repository of its own for the verification
   data (plan-marshall-documentation, `doc/discussions/verification-data-repository.adoc`), not for this epic.
