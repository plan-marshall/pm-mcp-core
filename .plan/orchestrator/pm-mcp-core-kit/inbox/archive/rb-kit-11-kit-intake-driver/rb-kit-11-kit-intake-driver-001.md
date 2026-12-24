envelope_version=1
sender_type=plan
sender_id=rb-kit-11-kit-intake-driver
epic=pm-mcp-core-kit
kind=landing
created=2026-12-23T23:26:05Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-11-kit-intake-driver
epic=pm-mcp-core-kit
pr=#1206
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=5
review_body_findings_handled=5
sonar_open_new_issues=0
```

# Landing: PLAN-KIT-11, the intake driver on ports

Merged as `dd9efa3e6` through the merge queue: https://github.com/plan-marshall/pm-mcp-core/pull/1206

## Standing rules

Revision s6 (2026-12-22) of `pm-mcp-core-closure/standing-rules.md`. Rules the spec binds: R10, R11, R12, R13. Cited by
the runbook: R01, R02, R18, R20, R21. Executor 0.1.2311, lane 0.1.2313 (distance 2 in the last number, continued as the
owner's decision of 2026-12-22 allows).

## Deliverables

All five in pull request #1206, package `de.planmarshall.runtime.kit` of `pm-runtime`.

1. Release source rule: `release_url` recorded at add time, `ReleaseLookup` follows it, time bound. Done.
2. Fetch, digest, level 1, unscreened storage under `kit/intake/<intake_id>/`, `kit check <directory>`. Done.
3. Level 2 behind the screener port, the `IntakeVerdict` flag, fail-closed, verdict cache, reject and
   accept-as-untrusted. Done.
4. Labels and confirmation, the refusals, only a confirmation writes `active`, a credential only with a confirmed entry.
   Done.
5. Server intake and the update path. Done.

Builds at the merged head `496e00db1`: `verify -Ppre-commit` green with no rewrite; CI checks green. `verify -Pcoverage`
and `verify -Pintegration-tests -pl pm-runtime -am` (61 tests) ran green before the review fixes and were not run again
locally afterwards; the CI build and Sonar (new coverage 90.9 %) covered the later heads.

## Hypotheses

- H1 (a verdict cache exists in `runtime/ingest/`): refuted. The only one is in memory in `pm-workflow`
  (`workflow/screening/ScreeningVerdicts.java:137`), which `pm-runtime` may not depend on. The plan adds `KitVerdictCache`.
- H2 (surface `runtime/kit/`: new driver, ports, outcomes): confirmed.
- Premise "level 1 through the skill rule checker": the checker does not exist in this repository; it is the port
  `SkillRules`.
- No archive format is specified anywhere; unpacking is the port `ArchiveUnpacker`. No tool bounds are specified; they
  are the value `ToolBounds`.
- Premise "`release_url` is new": the field existed already (PLAN-KIT-09); this plan records and follows it.

## Findings

- `sonar_open_issues`: 0 at `496e00db1`, count confirmed, no hotspot; quality gate OK, new coverage 90.9 %. The first
  analysis listed 6 findings (S6213 twice, S2147 twice, S2326, S1130), all fixed, none dismissed.
- Internal review (fresh agent): its findings were fixed before the pull request.
- CodeRabbit: one review (2026-12-23 18:24Z) with 9 inline threads and 5 findings in the body. All 9 threads answered
  and resolved; the 5 body findings answered in one comment. `review-gate` reported `review_body_findings_total: 0`; the
  5 are my own count of the body. One thread (the recovery after a registry write that fails) took five rounds: the
  recorder now never undoes a registry write that threw, answers `registry_unwritable` only while the registry is at the
  revision the operator saw, and `take_back_failed` at any other.
- Sourcery (optional) refused the size of the pull request.
- One unrelated test, `GitConfigurationListingTest.shouldRemoveThePrivateCopyWhenGitRefuses`, failed once in a module
  run and passed in every later run.

## Decisions taken without asking

- The driver is step methods over ports, one per state; rule checker, archive unpacking, git fetch, server connection,
  screener and labeller are ports. ADRs `pm-runtime/doc/adr/runtime-kit/011` to `016`.
- "Newer" release means published after the recorded pin's time; a time bound above 24 h is refused.
- The verdict cache is in memory, by digest of the cleaned text; a fail-closed verdict is never cached.
- A new reason code `registry_unwritable`, and `take_back_failed` for an unknown outcome of the registry write.
- `KitIntakeCase` got the component `recorded` instead of loosening `KitUpdate` of PLAN-KIT-09.
- A stored credential is used and kept only for a server at the same destination.
- Two rows for the recorder's kept generic catches in ADR `doc/adr/035`.
- Commits no reviewer saw in a full review: everything after `ab64f062c`, that is `6ee24911e`, `03d302e84`, `caa4a8cc8`,
  `1a44d11a8`, `8dae0f958`, `c0bb256bc` and the merges of `main` (`9073120c3`, `e256ad85d`, `496e00db1`). CodeRabbit
  read `6ee24911e`, `caa4a8cc8`, `1a44d11a8` and `8dae0f958` in its thread follow-ups; it did not answer the reply for
  `c0bb256bc` (a test only) before the merge. It is marked `review_complete_after_handling`, and it was rate limited
  again from 20:16Z.

## Questions asked

None.

## Residue

- The reconciliation of an interrupted confirmation at start belongs to the assembly (`plan-marshall-mcp`); recorded in
  `doc/plans/owed-outside.adoc`.
- `FileSecretStore.put` order (credentials package) is outside this plan's surface.
- Not covered by a test: the race of a link or a growing file between the level-1 read and the move, a failure of the
  second rename of a move, and a failure of the replacement of a shipped item after the commit.
- The store cannot be made to fail after its replacement of the document (no seam, ADR 026 closes the hand-written
  doubles); `replacedThenFailedThenAdvanced` simulates it through the mocked lock manager.
- Runbook: `main` moved four times under the gates of this run; each move cost a gate of about 12 minutes plus the
  checks. Twice a gate was started before the merge of `main` and was lost.
