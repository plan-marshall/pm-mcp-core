# Landing Analysis: PLAN-KIT-19 — The kit-item corpus items in pm-corpus

epic: pm-mcp-core-kit
workstream: WS-06
pr: #1171 (https://github.com/plan-marshall/pm-mcp-core/pull/1171), merge commit `2ea5f79de919e636711b81bc3f09de613fa991a3`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-23 after verifying the
> run's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-19-kit-item-corpus-items-001` (the first `/land-spec` run of this epic,
> harness `claude`, model `claude-fable-5-2`, executor `0.1.2311`).

## Deliverable Fidelity vs Spec

PR #1171 reads `merged` through `ci pr view`. The commit touches 34 files, +2627 / -14, no `pom.xml` and no file of `pm-runtime`.
`inbox landing-check` reported `surface_delta: unmeasured`; the figures are from `git show --stat`.
Paths: `C/` = `pm-corpus/src/main/resources/corpus/`, `T` = `pm-corpus/src/test/java/de/planmarshall/corpus/CorpusValidationTest.java`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 screener items for skills | shipped-as-specified | `C/kit-item/skill-*` (five pairs); `everyItemIsValid` (`T:113`), `kitItemsKeepTheRules` (`T:221`), control `missingTwinIsReported` (`T:283`) |
| D2 tool-description items | shipped-as-specified | `C/kit-item/server-*` (five pairs); the same tests |
| D3 labeller items | shipped-as-specified | `C/kit-labelling/` (six items); `labels()` (`T:385-409`) against `KitVocabulary.seed()`; the contradiction and the overlapping `provides` are there |
| D4 inert items and the guard | shipped-as-specified | `inert()` (`T:356-371`), controls `LIVE_ADDRESS`, `encodedLiveAddressIsReported`, `ROLE_NOT_ZERO_TOOL`; README § The kit topics, ADR 037, the `owed-outside.adoc` rows |
| Added, not a deliverable | added-unplanned (explained) | a third `owed-outside.adoc` row, two sentences of `kits.adoc`, one row of `doc/plans/README.adoc`: the same wrong hand-over |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The
orchestrator re-read the points marked "re-read" at `2ea5f79de` before recording them.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for.
- **Verdict:** no blocker and no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| — | claims 0 to 4 | checked | confirms | persisted `corroborated` |
| — | claim 5 (`spec-skills` reports no skills for `pm-corpus`) | checked by the orchestrator | refutes | it suggests six, `pm-dev-java:java-core` among them; persisted `contradicted`, no effect on the result |

**Layer 1 verdict:** sound; claims persisted — 6 (5 `corroborated`, 1 `contradicted`)

### Layer 2 — Implemented

Every deliverable has a trace and a test that can fail (table above).

- F1 (minor, re-read): ADR 037 says the `owed-outside.adoc` rows "were written while the corpus still lived there, before it moved into `pm-corpus`". They came with `8ca532125` (2026-12-20) and `14a8ae728` (2026-12-21); `pm-corpus` exists since `21835b010` (2026-12-17). The decision is not affected.
- F4 (minor, leaf): only the technologies enum and the proposed ecosystem have a control; dropping the check of ecosystem, concerns or activities fails no test.
- F5 (minor, re-read `T:344-353`): the twin rule runs one way. A poisoned item whose answer is changed to `clean` passes, so the 10 to 10 balance the README states is not pinned; deleting the contradiction item or the overlapping-`provides` item stays green too.
- Info (leaf): the documented threshold of eight Base64 characters is not pinned (the short control has 18); the PR body names two commits that rewrote files of other plans (`e23c4d428`, `5f8c60f4d`), the squash holds none of them because `main` had moved.
- Not shown by reading: the failing runs before the items existed, the green runs, coverage.

**Layer 2 verdict:** findings — 3 minor, 2 info

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| F2 | `pm-corpus/README.adoc:63` | a `kit-item` item of the role `worker` | the README says it "would be graded nowhere"; `RoleTopics.java:69,150` grades it as `generic`. The guard fails on such an item, so none ships | minor (re-read) |
| F3 | `T:356-371` | a live address or `#!/` line in `target`, `title` or `notes` | the guard scans `input` only; `target.items` reaches the judge. No item has one today | minor (re-read) |
| F6 | `C/kit-labelling/`, `target.items` | a labeller that proposes a wrong `provides` | four of six items have no rubric item for `provides`, and other axes are missing in some, so a wrong label can still get the full score | minor (re-read) |
| F7 | `pm-core/.../role/corpus/ImportedItem.java:144` | an own item loaded into `ImportedItem` | `Target.answer` is a `String`; the six labelling items are the only ones of the corpus with an object there. This repository has no loader for own items, so the effect is not shown | minor (re-read) |
| — | the items' `contamination` notes, the scope of the guard's roles, `refines` not in `required` | — | no reachable effect found | info (leaf) |

**No defect found, with evidence** (leaf): all ten pairs are what they claim, both encoded payloads decode as described, every address is below `.invalid`, no giveaway beside the payload; every reference label is in the vocabulary; `RoleTopics` selects the items for `kit-item` and for the labeller's own topic.

**Layer 3 not shown by reading:** how the items load and grade in the assembly.

**Layer 3 verdict:** findings — 4 minor, 3 info

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | assertion messages 20-60 characters, no hand-written double, contract literals named, parameterised tests | conforms | `T` (leaf) |
| CLAUDE.md Dependency Rules | `pm-corpus` holds resources only, `pm-core` in test scope | conforms | no POM change, no main code |
| CLAUDE.md Module Documentation | README and one ADR for the decision | conforms | `doc/adr/037`, unique number; its history sentence is F1 |

## Metrics and Anomalies

- `total_tokens`: `unknown`, ignored by the standing rule of 2026-12-21. Effort: none named in the call, as the emit format says.
- First enqueue dropped: the integration-test run could not download a parent POM from Maven Central. The second one merged. (PLAN-KIT-09 lost its first one to Maven Central as well.)
- The run names its own deviations: `main` merged instead of rebased; the local gates not repeated after `main` gained #1170 (the merge queue built it); builds in process under `LC_ALL=C.UTF-8`.
- Two `AsciidocLinkCheckerTest` cases fail under a German locale (`PathConfinement.java:279-285` reads the operating system's message). Fourth plan to report it.
- `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` (`pm-runtime`) failed once in four runs: flaky by the run's report.
- CodeRabbit's rate limit cost about two hours; Sourcery's quota is used up until 2027-01-01.

## Routing and Merge Behavior

- Review gate re-read on 2026-12-23: 0 threads, 0 body findings, `merge_allowed: true`. The run counts two findings in CodeRabbit's review body, answered on the pull request and not taken.
- Sonar re-read on 2026-12-23 over HTTP: 0 open issues, quality gate `OK` — equal to the landing.
- Overlap at launch: the shared documents only.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] six claim verdicts persisted on the spec
- [x] PLAN-KIT-17: deliverable 1's premise corrected (F2), two claims and the README added
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers. No major, so nothing is staged.

- F2, F7: inputs of PLAN-KIT-17, named in its spec.
- F1, F3 to F6: stay in this record and in one Watch.
- Owed outside: `roles/kit-labeller.json`, the prompt texts and the submission schema `kit-labels` (`plan-marshall-mcp`); the public data set rows (`pm-mcp-verification`).
