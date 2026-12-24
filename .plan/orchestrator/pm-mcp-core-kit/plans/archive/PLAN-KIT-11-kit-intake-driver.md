# PLAN-KIT-11: The intake driver on ports

epic: pm-mcp-core-kit
workstream: WS-05

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Build the engine side of the kit's intake (`kits/02-intake.adoc`) as a driver over ports in `pm-runtime`: fetch at the pin, level 1, level 2 with the server's flag, labels and the operator's confirmation, ending `recorded`, `refused` or `rejected`. Decide first where a release URL comes from. The screener and labeller calls through `ModelCaller` and the operator's screens are adapters owed outside.

## Deliverables

1. Release source (decision, then code): the registry's source record names no release URL and `ReleaseLookup` reads a bespoke `{"latest_release": ...}` document that no forge produces; record in the specification (OPERATOR DECISION 2026-12-21): the intake records the source's `release_url` WHEN THE ITEM IS ADDED (the operator's `kit add` carries it for an archive or release-asset source, or an explicit "none"), `kit check` reads the recorded URL and derives nothing, the released document carries `latest_release` and a required `published` timestamp, and "newer" means published after the recorded pin (never string inequality, never a version comparison); a git source is the providers epic's commit lookup and is not covered.
   - Done when: failing at `2e4b02acc`: the spec rule is written; the registry record member `release_url` (a URL or an explicit none) is added in place (PLAN-KIT-09's schema) and the driver records it at add time, an add of an archive or release-asset source without either is refused; `ReleaseLookup` follows the rule (an older or reformatted latest, and a release published before the pin, read `None`); a source recorded with none reports a named "no_release_source", never "no newer release".
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. Fetch, digest, level 1 and unscreened storage: archive by `ArchiveFetcher`, git through a port owed to the providers epic, local directory and checkout path read in place; digest of every file; level 1 through `IngestionValidator` naming files, rules and refused command lines; files stored only in `kit/intake/<intake_id>/`; `kit check <directory>` runs level 1 with the same report; a failed fetch writes nothing (`source_unreachable`).
   - Done when: failing at `2e4b02acc`: scenario tests per source kind and a refusal leave registry and skill directory unchanged.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. Level 2 handling: screener port returning the closed verdict per file or tool, `IntakeVerdict` flag computed from the cleaned text on every call, `role_unqualified`, a lost task and an invalid verdict count as `suspicious`, verdict cache keyed by the digest of the cleaned text, `suspicious` offers reject or accept as untrusted with a reason (marks `untrusted`).
   - Done when: failing at `2e4b02acc`: a screener stub that returns `clean` for everything still sends each address shape of the PM-WATCH-TOOL-31 guard to the operator wait with its `absolute_url` span; matched twins pass.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. Labels and confirmation: labeller port; the submission schema's closed `enum` per axis built from the machine's ecosystems, `general` and their technologies (PLAN-KIT-06 vocabulary); proposal validation (`provides`, `refines`, `use`, a proposed technology with a detection rule, overlaps), the author's frontmatter labels shown beside, `ecosystem_not_on_machine`, `name_taken`, `provides_conflict`; only the confirmation writes `active` through PLAN-KIT-09's store; a credential is stored only with the confirmed entry.
   - Done when: failing at `2e4b02acc`: each refusal and the `recorded` outcome have scenario tests; a `rejected` ends with nothing written.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. Server intake and the update path: connect with the credential, fetch `tools/list`, level 1 on each tool name, description and schema, two tools mapping to one `pm_up_<server_id>_<tool>` name refused, re-adding a server drops tools no longer offered and names scopes and tools dropped; `kit update` runs the intake on the changed files only and shows PLAN-KIT-09's diff.
   - Done when: failing at `2e4b02acc`: scenario tests with a fake connector.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`runtime-kit.adoc` and one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- `pm-runtime` may not depend on the engine, so `ModelCaller` is reached through ports; the adapters, the call states and units of item 18, the role artifact, the prompt and the screens are owed outside (`plan-marshall-mcp`, `pm-mcp-clients`); the git fetch is owed to `pm-mcp-core-providers`.

## Claim Labels

- OBSERVED: the release document is `latest_release`, equality decides "newer" — `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ReleaseLookup.java:330-337` (at `0d00ff09c`); `Request` takes a `releaseUrl` the registry spec never names — `ReleaseLookup.java:116`.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: held at the base 0d00ff09c: ReleaseLookup.java:336 equality, :116 Request; replaced by the merge dd9efa3e6 (published after the pin)
- OBSERVED: `kit-labeller` is exempt from Qualify — `pm-workflow/src/main/java/de/planmarshall/workflow/model/ModelCaller.java:138`; the constant — `pm-core/src/main/java/de/planmarshall/core/role/RoleCatalog.java:41`.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ModelCaller.java:138, RoleCatalog.java:41
- OBSERVED: `IngestionValidator` exists — `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/IngestionValidator.java`.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: runtime/ingest/IngestionValidator.java:48
- OBSERVED: `IntakeVerdict` and `AbsoluteAddressScan` have no caller outside each other — `doc/implementation-watch/kits.adoc` PM-WATCH-TOOL-31 Remaining.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: no caller outside the pair at the base; KitVerdicts.java:65 used the constants only; the merge adds KitScreenings as the caller
- HYPOTHESIS: a verdict cache keyed by the cleaned-text digest already exists for other screenings — locate at `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/` (verify before you build on it); else this plan adds the store.
  - verdict: contradicted | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: no | evidence: no verdict cache in runtime/ingest; the only one is pm-workflow ScreeningVerdicts, which pm-runtime may not use; the plan added KitVerdictCache as the spec's else-arm says
- Verify-first clause: deliverable 1 starts with the operator's decision (open question) and does not scope code before it.
- OBSERVED (PLAN-KIT-09, #1163): the record already has `release_url` (`KitSource.releaseUrl`, a `KitReleaseUrl` or an explicit none, required for an archive or release asset) and `recordedAt`, and no release identifier — `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitSource.java:33`, `KitItemRecord.java:51`. `ReleaseLookup.Request.recordedRelease` (`ReleaseLookup.java:116`) has no source, so it goes with the equality rule deliverable 1 replaces; the registry schema needs no new member.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: KitSource.java:33, KitItemRecord.java:51
- OBSERVED (PLAN-KIT-09, #1163): `KitRegistryStore.changeStatus` refuses `refused` for an item that replaces a shipped one (`replacement_invalid`), so the replacement is undone first — `KitRegistryStore.java:161,271-279`.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: KitRegistryStore.java:161,270-279
- OBSERVED (PLAN-KIT-09, #1163): `KitRegistryStore.add` checks the registry's revision only, so the driver checks the labels against the vocabulary again right before it records the item — `KitRegistryStore.java:110`.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: KitRegistryStore.java:110 (it also refuses name_taken); the recorder rechecks the labels, KitIntakeRecorder.java:194-195
- OBSERVED (PLAN-KIT-07, #1192): `SourceCredential.credentialFor` returns the sealed `Lookup` (`Found`, `None`, `StoreFailed`), and a failing store ends a fetch or a lookup as `unreachable` without a request — `SourceCredential.java`, `ReleaseLookup.java:211-212`, `ArchiveFetcher.java` at `0d00ff09c`; the driver treats `StoreFailed` as its own case and never as "no credential".
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: SourceCredential.java:161 sealed Lookup; StoreFailed ends without a request
- OBSERVED (PLAN-KIT-07, #1192): `ArchiveFetcher` refuses a time bound above 24 h as `time_bound_invalid` (`ArchiveFetcher.java:270`), takes a digest of 64 lowercase hexadecimal digits only, stores the archive as `<sha256>.archive` and refuses a second fetch of the same pin into the same directory as `unreachable` after its download (`:398-416`); the driver gives each intake its own directory or reads the stored file first.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ArchiveFetcher.java:270 and :398-416
- OBSERVED (PLAN-KIT-07 landing, L3-7): `ReleaseLookup` still converts its bound unguarded — `ReleaseLookup.java:251` (`toMillis`) and `:289` (`toNanos`) at `0d00ff09c`; a huge `Duration` overflows there as it did in `ArchiveFetcher`. Deliverable 1 changes this class: bound it the same way (`Limits.MAX_TIME_BOUND`, a typed refusal), with a test seen failing first.
  - verdict: corroborated | checked_at: dd9efa3e6 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ReleaseLookup.java:251,289 unguarded at 0d00ff09c; bounded by the merge dd9efa3e6 (24 h refusal)

## Expected Surface

- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/` (new driver, ports, outcomes)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ReleaseLookup.java`
- OBSERVED: `doc/specification/kits/01-items-and-registry.adoc`, `doc/specification/kits/02-intake.adoc`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/` (new)
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc` [append]
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/kits.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-06, PLAN-KIT-09, PLAN-KIT-07
- Overlaps with: PLAN-KIT-09 (registry schema member `release_url`)
- Adjacent to: `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/` is called, not changed.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-11-kit-intake-driver.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.