envelope_version=1
sender_type=plan
sender_id=rb-kit-08-kit-technology-detection-evidence
epic=pm-mcp-core-kit
kind=landing
created=2026-12-24T23:41:44Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-08-kit-technology-detection-evidence
epic=pm-mcp-core-kit
pr=#1221
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2,claude-opus-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

## Standing rules

Revision s6 (2026-12-22), read completely. Rules of the spec: R10, R11, R12, R13; applied through the runbook: R01, R02, R18, R20.
Executor 0.1.2311 against lane 0.1.2316: last number only, distance 5, continued.
An instruction of the session's harness forbade attribution lines, against `CLAUDE.md`: the commits and the pull request carry no `Co-Authored-By`.

## Deliverables

#1221, merged as `b862ef79d`; its body holds the evidence per "Done when". No documentation pull request: no requirement and no specification of that repository changed.

1. `core.kit.TechnologyDetector` with `core.domain.TechnologyEvidence` and `WhenPredicate.evidence`.
2. The module record carries `ecosystems` and `technologies`; the schema grew in place under format version 1 (R13); `ModuleDiscoveryFact.moduleKits` reads them.
3. `core.kit.FileAttributor` and `FileAttribution`.
4. `core.kit.DetectedKit`.

ADRs: core-discovery/013, core-kit/006, 007, 008.

## Hypotheses

- Schema resource: confirmed, `fact-module-discovery.schema.json` (`ModuleDiscoveryFact.java:60` at the start of the run).
- `TechnologyDetector` in `core/domain`: refuted. `core.kit` imports `core.domain`, so it lives in `core.kit`.
- The Axis-D claims attribute a file to one technology: refuted in part. A path claim names a module, so it takes part as a rival claim.
- The rules run in `ModuleDiscovery`: confirmed. The drift report compares named facts only (`DriftReport.java:150-175`): its classifications are unchanged.
- No `PLAN-AR-*` plan worked `core/discovery`; #1219 touched no file of it.

## Findings

- Review agent: no blocker, 3 major and 8 minor. All fixed except that `doc/implementation-watch/kits.adoc`, in the expected surface, needed no change: no item is anchored to the implemented statements.
- CodeRabbit on `5519c29cb`: 3 inline and 2 in the review body, all accepted. Two were bugs, each seen failing first: `DetectedKit` answered a stored alias beside its label, and a build-system record with an id of its own (`mvnd`, family `maven`) gave its modules no ecosystem. Three corrected the contract for callers. `review-gate` reports 0 body findings; the 2 are my own count and are answered in a comment.
- Sourcery (optional) did not review: its monthly allowance is used up.
- Sonar: `sonar_open_issues` 0 at the final head `cfe70c0e2`, quality gate OK, 99.0 % coverage of new code. Seven findings on the way, all fixed; two of the type bug (`java:S2637`) came from the fix of the first five and turned the gate red once.
- CI run 51627193333 needed three attempts at `9ae5bb0bd`. Attempt 1: the Java 25 leg was cancelled after 45 minutes; its log could not be fetched, cause unknown. Attempt 2: `JGitOperationsTest.stagedDriftKeepsTheIndex` failed, cause not found. Attempt 3 was green. I started attempt 3 before looking for the cause of attempt 2, against the runbook's one rerun.
- CI run 51655104668 failed at the JDK 27 setup: Adoptium's API was offline during a security incident. #1228 took Java 27 out of the matrix, so the final head was built by CI with Java 25 only.

## Decisions taken without asking

- The seven design decisions of the ADRs: the carrier is `DiscoveredModuleFacts`; a rule holds as a whole and its first present predicate is the evidence; ecosystems come from the build systems; the more literal claim takes a file and a tie takes none; `DetectedKit` reads the vocabulary; the three-argument `discover` detects with the seed; the schema members are optional.
- Specification `kits/03-labels-and-match.adoc`: the packaging is named among what a predicate matches (correction).
- Merged with commits no reviewer saw: `5d54f23c4` (the review fixes; CodeRabbit confirmed two of the three thread answers) and the merge of `main` `cfe70c0e2`. CodeRabbit is marked `review_complete_after_handling`.

## Questions asked

None. The user said that Java 27 was out of the CI builds (#1228).

## Residue

- The crawl reads no dependency of a Maven or Gradle descriptor, so `junit`, `quarkus`, `lombok` and `java-cui` are not detected on such a module until the assembly feeds a discovery job's facts to the detector (`doc/plans/owed-outside.adoc`).
- Stored kit facts are a cache of the last write: a vocabulary change or a `Dockerfile` does not refresh them. Callers take them from a current crawl, with one vocabulary for every stored crawl.
- A module of two build systems has one list of dependencies, so an npm coordinate can show a `java` technology on it.
- An operator's technology with an empty rule is accepted by the vocabulary and never detected.
- `JGitOperationsTest.stagedDriftKeepsTheIndex` failed once in CI (seed `-526250337917854207`). The replay with that seed passed locally. Two equal draws of `JGitOperationsFixtures.text()` (`letterStrings(1, 40)`) would explain it, but that is not confirmed.
- The one CI build of the final head ran without Java 27; its return is re-checked on 2026-12-26 (#1228).
