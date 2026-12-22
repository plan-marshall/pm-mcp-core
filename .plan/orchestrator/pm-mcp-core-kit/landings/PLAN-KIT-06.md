# Landing Analysis: PLAN-KIT-06 — Plain-name labels, the kit vocabulary, the match rule and the `provides` check

epic: pm-mcp-core-kit
workstream: WS-04
pr: #1151 (https://github.com/plan-marshall/pm-mcp-core/pull/1151), merge commit `b08c54128a4dec21a4e26722aa265ba1c6c7a385`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-22 after verifying the
> lane's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate).
> Source: inbox message `rb-kit-06-kit-labels-and-match-engine-001` (runbook lane, harness `opencode`, model
> `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2304`).

## Deliverable Fidelity vs Spec

PR #1151 reads `merged` through `ci pr view`, merge commit `b08c54128` (squash on `main`). The commit touches 34 files,
+2940 / -26, and no `pom.xml`. `inbox landing-check` reported `surface_delta: unmeasured`; the figures are measured from
`git show --stat`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 specification correction (a shipped skill's plain name is its id) | shipped-as-specified | `identifiers/02-registry-stores-to-web.adoc:195`, `kits/04-levels-and-selection.adoc:48`, `store-schemas/08-project-configuration-local.adoc:42`, `doc/plans/README.adoc` (`kit-selection-data` no longer wholly done, new `kit-levels-engine` row of PLAN-KIT-12, which the spec asks for), `doc/plans/owed-outside.adoc` (two new rows). Test `KitSpecificationTest` would fail on the parent. The id grammar and the schema patterns are unchanged and pinned |
| D2 plain-name rules in `ShippedLabelsCheck` | shipped as specified for the id rule; **the duplicate rule keys on the short name and the descriptor, not on the skill (L3-1, major)** | `ShippedLabelsCheck.java:78-85` (constants, shared `ProjectKit.ITEM_ID_PATTERN`), `:132` (call), `:386-406`. Tests `shippedNameStartingWithDigitIsReported`, `shippedNameOfFortyNineCharactersIsReported`, `sameShortNameInTwoDomainsIsReported`, control `distinctShortNamesInTwoDomainsAreClean`. The old pin `sameShortNameInTwoDomainsDoesNotCollide` was reversed on purpose |
| D3 `KitVocabulary` | shipped-as-specified | `KitVocabulary.java`: two axes `:278-301`, two ecosystems `:156,:188`, parent outside the ecosystem `:209-221`, cycle `:222-236`, no detection rule `:147,:201`, alias `:249,:253`, shadow `:182`, duplicate `:169`; seed `:499-517` equals the table of `kits/03`. Test `KitVocabularyTest` (fixture and matched control per refusal) |
| D4 match rule and layer order | shipped-as-specified | `TaskLabels.java:60-79,100-133`, `ItemLabels`, `KitOrder.java:45-137`. Test `TaskLabelsTest`: the six table rows as parameterised fixtures with exact set equality, per-axis, universal, order, and a generator-driven property test |
| D5 `provides` check | shipped-as-specified | `ProvidesCheck.java:51-151`, `ProvidesConflict`, `ProvidesVerdict`. Test `ProvidesCheckTest`: conflicting switch-on at registry, project and epic level, replacement, whole-set re-check, sorted complete pairs, controls without `provides` and `refines` |
| Added, not a deliverable | added-unplanned (explained) | none unexplained: the other 21 files are the package documentation the project rules ask for (five ADRs `core-kit/001-005`, `core-kit.adoc`, `core-domain.adoc`, `pm-core/README.adoc`, `Traceability`, `implementation-watch/kits.adoc`) |

The levels are one pure call: `ProvidesCheck.check` has no level parameter, so "registry, project and epic" in the tests
are three display names for the same function. KIT-12 owns the per-level wiring.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze`
surface), by reading only: no build, no test run, no write. The orchestrator re-read the points marked "re-read" at their
`file:line` at `b08c54128` (or its parent) before recording them.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for, and the landing is a single full ship.
- **Verdict:** the leaf returned one **major** (L3-1) and the rest minor or info. No blocker. The leaf's L1-1 (the README row of PLAN-KIT-12 "invented") was refuted by the orchestrator: the spec's own deliverable 1 asks for that row.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | the `kit-levels-engine` row is "invented" | refuted | not a defect | re-read: the parent README has no such row, and deliverable 1 asks for it; PR body: "the new row is added" |
| L1-2 | "the three `kit` schema patterns" | checked | refutes (minor) | re-read: `local-config.schema.json:69,74,85,90,91` carry the grammar five times. The lane pins five in `KitSpecificationTest.grammarAndSchemaPatternsAreNotWidened` without saying so in its report |
| L1-3 | a shipped plain name against a server id | checked | gap (minor) | the item id space includes `server_id`; only the extension-skill `name_taken` case is specified (`identifiers/02:195,237`) |
| L1-4 | "the build check FAILS on a violation" | checked | tension (minor) | `ShippedLabelsCheck.check` returns violations and throws nothing; ADR `core-kit/005` and the owed-outside row say the failure exists once the assembly's build test calls it |
| L1-5 | a refiner whose target lies in a higher layer | checked | spec silent (minor) | the spec names no rule; see L3-4 |
| — | claims 0-6, 9 | checked | confirms | persisted `corroborated` |
| — | claims 7, 8 | not shown by reading | — | persisted `unverifiable`: the descriptors live in `plan-marshall-mcp`; `module-structure.adoc` lives in the documentation repository and was not read |

**Layer 1 verdict:** findings — 4 minor, 1 refuted; claims persisted — 10 (8 `corroborated`, 2 `unverifiable`)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | the five documents above | `KitSpecificationTest` | none | checked |
| D2 | `ShippedLabelsCheck.java:78-85,386-406` | four tests above | none | checked, with L3-1 and weak boundaries (L2-1) |
| D3 | `KitVocabulary.java` | `KitVocabularyTest` | none | checked, with gaps (L2-2) |
| D4 | `TaskLabels`, `ItemLabels`, `KitOrder` | `TaskLabelsTest` | none | checked, no `KitOrderTest` (L2-3) |
| D5 | `ProvidesCheck` | `ProvidesCheckTest` | none | checked |

- L2-1 (minor): `ShippedLabelsCheckTest` has no exactly-48-character control and no one- or two-character fixture, so tightening `{1,47}` to `{1,46}` or widening the minimum would survive. It has no control for a skill listed by two descriptors and none for two same-short-name skills inside one descriptor, the two shapes of L3-1.
- L2-2 (minor): `KitVocabularyTest` has no test for `UNKNOWN_LABEL`, `ALIAS_TARGET_UNKNOWN` or `PARENT_CYCLE`, for a missing detection rule on the declaration path (only the operator path), for the cross-ecosystem operator conflict (`:188`), or for the ecosystem of a seed technology (the seed test asserts names only).
- L2-3 (minor): there is no `KitOrderTest`; the duplicate-id and the cycle exceptions are untested. In `TaskLabelsTest` the property test has no non-vacuity guard and is probabilistic; the wrong-axis `IllegalArgumentException`, alias canonicalisation, and an activity-only item are unpinned.
- L2-4 (minor): `ProvidesCheckTest` has no multi-holder switch-on case (`firstEntry` against `lastEntry` would survive), no replacement cycle or self-replacement case, and no duplicate-id case. It has no `@EnableGeneratorController` and uses literal ids such as `alpha-holder`, which are not wire contracts (CLAUDE.md test data rule).
- L2-5 (info): the lane's citation `ShippedLabelsCheck.java:84,379-410` is off by a few lines (`:78-85`, `:383-406`).
- Not shown by reading: test-first order and the failing runs (the PR body's Test evidence carries them), the full verify, coverage, the integration profiles.

**Layer 2 verdict:** findings — 4 minor, 1 info; not shown by reading — 3

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ShippedLabelsCheck.java:386-405` (compare `:397-398`), `:285` | a skill listed by two descriptors (`checkedSkills` at `:285` and the `owners` index by full URI exist to dedupe exactly that); or two skills `…/a/x` and `…/b/x` listed by ONE descriptor | `owners` is keyed by short name and guarded by `previous.descriptor().equals(descriptor)`: the shared skill reports a false `shipped_name_duplicate` (and `shipped_name_not_an_id` once per listing descriptor), the same-descriptor collision is not reported. Once the assembly's build test enforces an empty result, a legitimately shared skill fails the build and a real collision passes. Latent today: the assembly does not call the check yet (owed outside). The shared-skill premise rests on the dedupe at `:285`, not on a test | **major** (re-read) |
| L3-2 | `KitVocabulary.java:72-75,119-120` | the seed concerns and activities come from `Set.of(...)` | the insertion order of `concerns()` and `activities()` differs per JVM run; unstable if a consumer lists or serialises the labels | minor (re-read) |
| L3-3 | `KitVocabulary.java:135-144` | a concern named by a descriptor skill or a declared technology; an ecosystem on a directly built `KitDeclaration` | `addLabel` adds a concern instead of validating it against the five seed concerns, so a typo extends the closed vocabulary; the ecosystem is not checked against `KitDeclaration.ECOSYSTEMS` outside the descriptor validator | minor |
| L3-4 | `KitOrder.java:113-137` | a refiner in a lower layer than its target (a `general` item refining a `technology` provides) | every item waits for every lower-layer item, so the two form a false two-node cycle and `order` throws "form a cycle" at ordering time; `checkRefines` only checks that the target exists, so nothing rejects the shape earlier | minor (re-read) |
| L3-5 | `ProvidesCheck.java:110-127` | replacements `A->A` or `A->B, B->A` with both enabled and one `provides`; duplicate ids in `enabled` | self-replacement drops A, a replacement cycle drops both and reports no conflict; duplicates are deduped silently while `KitOrder.index` throws on them. Reachable only through a malformed map, which KIT-12 should validate | minor (re-read) |
| L3-6 | `ProvidesCheck.java:43-44` | the Javadoc of `check` | says every item whose id is a replacement key is dropped; the code drops it only when the replacement is enabled and holds the same `provides` (the class Javadoc and the test say it right) | minor (re-read) |
| L3-7 | `KitVocabulary.java:456-457` | `aliasesCopy.putAll(newAliases)` | an existing alias is silently re-pointed to a new target; the spec says only "never a second label" | minor |
| L3-8 | `ProvidesCheckTest` | see L2-4 | a project-rule deviation in a test, not in production code | minor |

**No defect found, with evidence** (leaf, not re-read): `@NullMarked` at `package-info.java:33`; `Optional` only as a return and `@Nullable` components; records of four or more components carry `@Builder`; `KitOrder` and `ProvidesCheck` are `@UtilityClass`; every returned collection is unmodifiable or copied; no logging; `^…$` with `matcher.matches()` rejects a trailing newline; the parent-cycle guard catches a self-parent; the closure terminates; the `general` ecosystem passes the ecosystem axis (`TaskLabels.java:126-127`); an unlabelled item matches none (`:102`); the layer assignment matches the spec.

**Layer 3 not shown by reading:** Sonar, CI at the merge head, coverage, the assertion-message scanner, the native build of `pm-mcpd`.

**Layer 3 verdict:** findings — 8 (1 major, 7 minor)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | absence is `Optional`, `@Nullable` for absent parameters, `@NullMarked` | conforms | see above |
| CLAUDE.md Code Standards | a record of four or more components carries `@Builder`; `@UtilityClass` for static-only classes | conforms | `KitItem`, `KitTechnology`, `ItemLabels`, `TaskLabels`; `KitOrder`, `ProvidesCheck` |
| CLAUDE.md Code Standards | test data from `cui-test-generator`, literals only where contract | deviates (minor) | `ProvidesCheckTest` (L2-4); `TaskLabelsTest` literals are the spec's labels |
| CLAUDE.md Dependencies | no dependency or `pom.xml` change | conforms | no `pom.xml` in the diff |
| CLAUDE.md Module Documentation | developer guide and one ADR per decision | conforms | `core-kit.adoc`, ADRs `core-kit/001-005` |
| Package cycle | `domain` imports `config` | conforms | `ShippedLabelsCheck.java:27`; no reverse import |
| Identifiers `id-kit-item` | `ShippedLabelsCheck` pattern equals `ProjectKit.ITEM_ID_PATTERN` | conforms | one constant, anchored, `matches()` |
| CLAUDE.md Build | `failOnWarning`, 80 percent coverage, Sonar, full verify | not shown by reading | the lane reports full verify, coverage and both integration profiles green at `e2fc38d86` |

## Minors kept here (no deliverable)

Per the `default` plan profile (Handling leftovers), minors and infos stay in this record and are one Watch in `epic.md`:
L1-2 to L1-5, L2-1 to L2-5, L3-2 to L3-8. L3-4 and L3-5 name behaviour that PLAN-KIT-12 and PLAN-KIT-13 build on (the
levels engine validates a replacement map; the ordering of a selection); they are noted in the Watch, not staged.

**One major, reported to the operator and not fixed inline:** L3-1. The duplicate rule of `ShippedLabelsCheck` compares
short names and guards on the descriptor, so a skill shared by two descriptors is a false duplicate and a collision inside
one descriptor is missed. The fix is to compare the skill id (the same skill is no violation) and drop the descriptor
guard, with a shared-skill control and a same-descriptor collision. Nothing is staged: no staged plan of this epic has
`ShippedLabelsCheck` on its surface.

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; an unobserved fact, not a zero)
- Plugin version: `unknown` (executor `0.1.2304`)
- Duration: not supplied; the landing message is stamped 2026-12-22T01:47:37Z
- Anomalies: the lane did not load its declared persona and domain skills with the skill tool (standards applied from `CLAUDE.md`); the build server was `down` (`unreachable`), every build ran in process; `env LC_MESSAGES=C` was needed for two pre-existing locale-dependent `AsciidocLinkCheckerTest` failures (also noted by PLAN-KIT-05); a pre-commit run failed in untouched `pm-provider-git` on a local JGit `RefStorageFormat` classpath error that also fails at the base `2e4b02acc`; one pre-commit run hit the 706 s timeout and was split; CodeRabbit refused on quota repeatedly (waits of 90 minutes) and reviewed `6e385fbe8` and `6644d68cb`; `sourcery` refused on its monthly allowance (optional); the first CI run failed the Sonar quality gate (25 issues, fixed)

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` (3 + 4 inline threads, 13 body comments, 2 architecture findings; all handled in `0bddff369` and `e2fc38d86`, threads resolved). Re-read on 2026-12-22 with `runbook_lane review-gate --pr-number 1151 --required-reviewer coderabbit`: `unresolved_review_threads` 0, `review_body_findings_total` 0, `merge_allowed: true`, `reason: all_handled` — equal to the landing.
- CI/merge: merged through the merge queue as `b08c54128`; the lane reports CI run `50940100369` green on `e2fc38d86`. Not re-read by this analysis.
- Halt-answer provenance: none (the landing records no operator question).
- Sonar: the landing reports `sonar_open_new_issues=0`, quality gate `ok`. **Not re-verified here.**
- Overlap at launch: the operator emitted this plan despite a weighted 2.0 overlap with PLAN-CL-87 (append against rewrite in `doc/Traceability.adoc` and `doc/plans/README.adoc`). CL-87 merged afterwards as #1153; the lane reports no collision.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-KIT-06 --status shipped`
- [x] row `pr` stamped — `1151`
- [x] row `landing` stamped — `landings/PLAN-KIT-06.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-kit-06-kit-labels-and-match-engine`
- [x] ten layer-1 verdicts persisted on the spec (`corpus set-verdict`, claims 0-6 and 9 `corroborated`, claims 7 and 8 `unverifiable`)
- [x] epic.md narrative reconciled (queue annotation, Watch for the minors, Open Defect for the major)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`), Handling leftovers. No follow-up
became a spec; none is staged without the operator's word.

- **L3-1 (major):** reported to the operator; the fix touches only `ShippedLabelsCheck` and its test.
- L1-2 to L1-5, L2-1 to L2-5, L3-2 to L3-8: stay in this record and in one Watch. L3-4 and L3-5 are relevant to PLAN-KIT-12 and PLAN-KIT-13.
- Owed outside, as the spec says: the shipped descriptors' real labels, `provides` and short names and the assembly build test (`plan-marshall-mcp`); the cross-repository specification cells (`plan-marshall-documentation`); both are in `doc/plans/owed-outside.adoc`.
