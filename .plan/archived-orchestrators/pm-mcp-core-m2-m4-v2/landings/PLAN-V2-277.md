# Landing Analysis: PLAN-V2-277 — the limits key escape, the constant tests, the seed order and the sweep statements (shipped: D1 and D2 met, D3 partly, D4 not built, D5 partly; no layer-3 major, no blocker)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #815 (merge commit `3be70470`, squash through the merge queue, 2026-12-09)

> Landing record, written by the `analyze` verb on 2026-12-09 (thirty-seventh pass) from the lane's landing message
> `rb-v2-277-test-sweep-and-limits-remainder-001` (`merge_state=merged`, `deliverables_done=2` of `5`; a lead, not a
> fact; `total_tokens` and `plugin_version` unknown, `self-review: budget-exhausted`), the merged change `3be70470` and one
> read-only three-layer leaf (`execution-context-level-3`; its Grep tool was denied, so its recount of reseed sites is
> partial). PR #815 was read as merged through `git log origin/main`. The orchestrator re-read, at `3be70470`:
> `FindingTest.java:130-162` (the providers `sourceFamilies()`, `headRequiringSources()` and `requiredMembers()` each
> start with `reseed()` under the comment "The provider runs before the consumer's @BeforeEach, so it draws the fixture
> values itself") and `WorkerStateCodecTest.java:160-172` (`variants()` the same). The mutation runs and their log ids,
> the 14,567-test count and the CodeRabbit state were not re-read; no build, test or mutation was repeated. The harness is
> `opencode` (`deepseek-v4.1-flash/high`), `guard: none`, build server `down` (every build in process). The merge went
> through on the operator's selection of "Merge #815 through the queue on this head" although `review-gate` reported
> `required_review_missing` for coderabbit (its only review covers `c9ca8bca`, the merge head is `e7d2b0de`).

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1 | met | `LimitPropertiesTest.aNonHexKeyEscapeFails` and `aTruncatedKeyEscapeFails` fail at the old head (`NumberFormatException` and `StringIndexOutOfBoundsException` against `assertThrows(IllegalStateException)`); `LimitProperties.decodedKey` now uses `consumedByEscape`; `core-config.adoc:49-51` says "kept as written" |
| 2 | met | `LimitConstantsTest.aConstantTakesTheAlternateValueLoadedChildFirst` with the matched control `theShippedResourceGivesTodaysValue` can fail (the loader's parent is the platform loader; the lane's scratch mutation to 80/1048576 failed it); (b) met by form (`aValueAboveTheIntRangeFails` reads the fixture but still calls the package-private `intRanged`, `aResourceValueAboveTheIntRangeFails` covers `readInt`); (c) `workflow-dsl.adoc:29-31` |
| 3 | **partly** | (a) and (b) built by form (see L2-6); (c) the build guard and (d) the complete recount not built; the `DefaultUnitLoaderTest` half of the Test-order clause not met as written, because the test asserts nothing about the written author |
| 4 | not built | the 95 "every datum" statements, the controllers and the per-class table are untouched |
| 5 | partly | (b), (c), (d) built and able to fail (`otherRecord`, the head and index schema negatives, `assertEquals(List.of(...))` for `contains`); (a)'s first clause was stale (`package-info.java` never named `IdentifierGenerator`); (e) not met, the gate reverts the cleanup |

## Three-Layer Analysis

Read by one read-only leaf; the orchestrator re-read the points named in the header, and every other `checked` point
stands as the leaf's own reading (an unverified lead where not re-read). The leaf read the diff `0ea98aa6..3be70470`,
wrote nothing and ran no build.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (one major spec defect, minors); layer 2 findings (two majors that are absences or forms, minors); layer 3 no defect.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major, spec defect) | the Test-order clause of D3 ("`DefaultUnitLoaderTest` alone ... fails when the reseed is removed") asks for a property the test cannot have: it asserts only on loader results, never on the written author | checked | confirms the lane | `UnitFixtures.java:64,79-80`, the `DefaultUnitLoaderTest` diff |
| L1-2 (minor, spec defect) | D5(e) asks for a change `verify -Ppre-commit` enforces back (the double blank line in an import block); the new `LimitConstantsTest.java:23-24` carries the same pair, so the gate accepts it | not shown by reading (needs the gate) | confirms the lane (`ad0e37ee` reverted by `972bdccb`) | `LimitConstantsTest.java:23-24` |
| L1-3 (minor, spec defect) | the spec counts 95 files and 18 controllers in the Objective and D4 and 118 and 30 in the BINDING re-ground record; the head reads 95; D4's Done-when is stated with `git grep`, which the persona forbids | checked | confirms the lane | the spec |
| L1-4 (minor) | the Standing Constraints hold items of another plan (the operator's home decoys, consent for `verify_harness_profile`, runner connections, model-output bounds) that do not apply to a test sweep | checked | neutral | spec lines 58-64 |
| L1-5 (info) | D5(a)'s first clause is stale and the spec says "five PRs, one each" while the lane shipped one PR | not re-verified | confirms the lane | the spec |

**Layer 1 verdict:** findings — one major and two minor spec defects (the spec is archived with this landing), one minor, one info

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `LimitProperties.java:~157-180` | `LimitPropertiesTest:~101-141` fail at the old head | none | checked |
| 2 | `UnitLimits.RESOURCE` equals the copy target `de/planmarshall/workflow/dsl/unit-limits.properties` | `LimitConstantsTest:46-70`; `MAX_FRONTMATTER_LINES` is not covered, which the spec did not require | none | checked |
| 3 | `FindingTest.java:136-160`, `WorkerStateCodecTest.java:165-170` (re-read) | the providers' `reseed()` prevents the null pointer only | see L2-6 | checked (by form) |
| 5 | `otherRecord`, schema negatives | able to fail | none | checked |

Files no deliverable explains: `RoleDigestTest` (named by the lane as undeclared surface), `ChangeLedgerSchemaParityTest` and `MetricsSchemaParityTest` (D5(a) and (d) class), the three new `*-key-*-limits.properties` fixtures (D1).

- **L2-6 (major, by form)** D3(a) and (b) are met by form, not by effect. The providers call `reseed()` and the consumer's `@BeforeEach` reseeds again (re-read), so the arguments the provider yields and the statics the test reads afterwards are two draws; a replay does not reproduce the provider's values; the only guard against a removed reseed is the null pointer, which the lane's check proves and nothing more (`FindingTest.java:136-160`, `WorkerStateCodecTest.java:165-170`). The leaf could not sweep for other `@MethodSource` providers of converted hubs.
- **L2-7 (major, absence)** D3(c) and D3(d) are not built and D4 is entirely unbuilt, as the lane reports; moving `DIGEST` and `HEAD` into `reseed()` is the only D3(d) change.
- L2-2 (minor): `aValidKeyEscapeReads` is not a matched control for the guard, a valid key never reaches `decodedKey`, which is only called on the failure path (`LimitPropertiesTest:~101-141`).
- L2-3 (minor): `aValueAboveTheIntRangeFails` calls the package-private `intRanged`, not `readInt`; the effect is covered by `aResourceValueAboveTheIntRangeFails`.
- L2-8 (minor): the reseeds of `ShippedRolesTest`, `DefaultUnitLoaderTest` and `ProjectStepBindingTest` cannot be shown to fail when removed (`ShippedRolesTest`'s only `RoleFixtures` use is `refusesAReservedKeyword`).

**Layer 2 verdict:** findings — two majors (D3 by form, D3(c)(d) and D4 absent, both reported by the lane), minors

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `LimitProperties.java:~157-180` | `bad\u00ZZ`, a lone trailing backslash | none: the -1 return appends two characters and continues, `index + 2 <= length` holds, a lone backslash falls to the `else` branch | info |
| L3-2 | `LimitProperties.java` (the `consumed == 6` branch) | non-ASCII digits | `parseInt` accepts them like `Character.digit`, no throw | minor |
| L3-3 | `LimitProperties` class Javadoc and `package-info.java` | — | not updated although D1 asked for the package text to be checked | minor |

`decodedKey` is the only production change of the diff. No layer-3 defect is reported to the operator.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md | assertion messages 20-60 characters | conforms; one `requireNonNull` message at `LimitConstantsTest.java:~49` has 61 characters (info) |
| CLAUDE.md | literals only where they are the contract | conforms: the fixtures, class-path strings and 42/1024/80/1048576 carry `// contract:` comments |
| CLAUDE.md | no shared mutable test state (R20 lens) | deviates (minor): `DIGEST` and `HEAD` in `WorkerStateCodecTest` are now non-final package-private statics, like its other hub statics |
| epic rule | the merge needs the required review | exception by the operator's selection on the lane's question (`review-gate` `required_review_missing`) |
| lane rules | no shell file operations; self-review before the PR | deviates by the lane's own account (several `ls`/`find`/`grep`/`date` reads early in the run; `self-review: budget-exhausted`) |

## Metrics and Anomalies

Sonar 0 open new-code issues, 0 unresolved review threads, quality gate `ok` (by the message, not re-read). One question
was asked twice because the first answer was free text; the recorded selection is the option. Gate rewrites landed in
their own commits: `972bdccb` (this plan's imports) and `f78d86aa` (`ChangeSize*`, not this plan's; PLAN-V2-284 later
found that shape to be the gate's canonical output). Executor skew `match` (0.1.2266 against 0.1.2266). The row's lane is
`runbook`, the sender `rb-v2-277-…`.

## Routing and Reconciliation

- Row `PLAN-V2-277`: `running` to `shipped`; `pr` #815; `landing` `landings/PLAN-V2-277.md`; `plan_marshall_plan_id` `v2-277-test-sweep-and-limits-remainder` (the sender's lane name).
- **Residue, staged** (the rule that leftovers go into a staged plan; 141 holds the test-design rework and is held, 276 is at the cap): D3 redone and D4 as **PLAN-V2-285**, two deliverables: the seed order ended and guarded (L2-6, the assertion on the written author, the guard, the recount) and the statements and controllers. D5(e) is dropped (the gate enforces the layout) and the spec defects L1-1 to L1-3 are corrected in the new spec.
- The minors and infos stay in this record (L1-4, L1-5, L2-2, L2-3, L2-8, L3-1 to L3-3, the 61-character message, the mutable statics).
- Collision: none predicted, none observed.
