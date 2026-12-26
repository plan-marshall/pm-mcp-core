envelope_version=1
sender_type=plan
sender_id=rb-kit-10-kit-data-layer-leftovers
epic=pm-mcp-core-kit
kind=landing
created=2026-12-26T14:06:41Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-10-kit-data-layer-leftovers
epic=pm-mcp-core-kit
pr=#1264
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2339
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=11
review_body_findings_handled=11
sonar_open_new_issues=0
```

# Landing: PLAN-KIT-10, leftovers of the kit data layer

Pull request #1264, merge commit `c0e897abe`. 74 files.

## Standing rules

Revision s6 (2026-12-22), read whole. Bound: R10, R11, R12, R13 (spec) and R01, R02, R18, R20 (runbook).
R18: `sonar_open_issues` = 0 at the merged head `093ce3524`, quality gate OK, coverage of new code 98.5 %.

## Deliverables

All eight are met; the body of #1264 names the test for each "Done when".

1. `TemplateVerdict`: a refused entry blames only the key it names (`CatalogueFinding.key`). ADR core-catalogue/006.
2. Catalogue merge: no semantics changed. Required members are ordered lists. The same pattern was fixed in the validators of the domain descriptors, build systems, review bots, role artifacts, profiles, verification records, providers and language servers.
3. Ecosystems codec: the write repairs its own invalid member. ADR runtime-config/013, one sentence in `kits/03-labels-and-match.adoc`. After PLAN-CL-109 (#1262) an undeclared member still refuses the repair, with a test.
4. Schema parity tests: each was seen failing with its schema changed. `pm-core` no longer reads `../pm-runtime/...`; it holds a copy of one definition as a test resource.
5. `ProjectKit`: three new rules, a finding names the broken rule. ADR core-config/017.
6. Shipped names collide between skills, not descriptors. ADR core-kit/016.
7. `file_exists` rules hold on a crawled project. ADR core-discovery/014, core-kit/014.
8. A project's ecosystems come from its build systems and its files. ADR core-kit/015.

Surface: `DiscoveryParsers.java` was declared and not changed. Not declared and changed: `CatalogueFinding`, `CatalogueLoader`, `DiscoveryOutcome`, `ModuleCrawl`, `ProjectFiles` (new), `DetectedKit`, `ProviderCatalogue`, `UpstreamRefusal`, `RoleValidation` and the validators of deliverable 2.

## Hypotheses

- The `$id` differed, the parity assertion was vacuous, the overlap and the self-replacement were accepted: CONFIRMED and fixed.
- "The specification says replaces as a whole": REFUTED, as the spec already records (it says `patch`).
- Axis A has the same `file_exists` gap: CONFIRMED at `DeclarativeDomainAxisA.java:102-103`. Not covered by this plan (ADR core-discovery/014), see Residue.

## Findings

- Self-review by one fresh agent: no blocker, 1 major (replacements in a circle would leave none of the items), 10 minor. The major and the minors that held are fixed; the rest are limits in the ADRs.
- CodeRabbit, three reviews: 3 threads and 11 body findings by my own count, the same as the gate's figure. Fixed or answered, all threads resolved.
- One finding is declined and CodeRabbit did not mark it as addressed: the copy of `cleanup_duration` in the test resources of `pm-core` stays a copy, because `pm-core` is built before `pm-runtime`. It said it does not insist. The default value of the copy is not compared.
- Sourcery (optional) did not review: its monthly line limit is used up.

## Decisions taken without asking

- A replacement circle is refused, beyond the wording of deliverable 5: `ProvidesCheck` takes every replaced item out.
- `requirements` needs `Requirements.adoc`, `cui` detects `cuioss`, `sveltekit` detects `@sveltejs/kit`; `jest` and `plantuml` stay (ADR core-kit/014).
- At most 256 files per technology are kept.
- Commits no full review saw: `093ce3524` (Javadoc, documents, two tests; CodeRabbit answered on it) and the merge of `main` before it.
- The gate and the coverage build ran as one build, `verify -Ppre-commit,coverage`, from `e291d4881` on.
- Deviation: the pull request was opened on a head merged with #1257 before a green coverage build of it. That build failed first on an unstable test (Residue) and passed on the repeat, before any review.

## Questions asked

One: the executor was 0.1.2311 and the lane 0.1.2326, a distance of 15. Answer: "Regenerate it". Both were 0.1.2339 at the end.

## Residue

- Axis A: a domain's applicability rule with `file_exists` reads the stored files and does not see a file the crawl does not read. It needs a place in the module record.
- `MachineQualificationSchemaParityTest.java:52` of `pm-workflow` still reads a schema of `pm-runtime` by relative path.
- Two unstable tests, both older than this plan:
  - `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` (`pm-core`), seed `-2926314963060185132`: `colouredLogOf` cuts the log at a fixed length, and a cut after `\r` leaves an empty last line.
  - `OffTrackDetectorTest.editChurn` (`pm-runtime`), seed `8947026320465393895`: `target` and `other` are both drawn from `letterStrings(1, 12)` and can be equal.
- The order tests of the build-system and the language-server record were never seen failing: the old set order differs per JVM and was right by chance.
- CI: the Java 27 leg of run 51936610884 stood in its Maven step for 33 minutes, ignored the cancel, was force-cancelled and left no log. The one rerun was green. Cause unknown.
- Owed outside: the row of the assembly's caller in `doc/plans/owed-outside.adoc` names the crawl's `files` and the `FileAttributor`; its path claims are relative to the project root.
