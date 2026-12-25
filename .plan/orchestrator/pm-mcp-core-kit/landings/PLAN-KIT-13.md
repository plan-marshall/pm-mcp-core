# Landing Analysis: PLAN-KIT-13 — Deliverable labels, task kit resolution, bound and explain

epic: pm-mcp-core-kit
workstream: WS-04
pr: #1241 (https://github.com/plan-marshall/pm-mcp-core/pull/1241), merge commit `71bbc472eb8f79f9c2fa0a2c6dc0adf9b61d77fb`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-25 after verifying the
> run's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-13-kit-task-selection-engine-001` (a `/land-spec` run,
> harness `claude`, model `claude-opus-5-6`, executor `0.1.2311`, lane `0.1.2317` to `0.1.2319`).

## Deliverable Fidelity vs Spec

PR #1241 reads `merged` through `ci pr queue-state`; the merge-group run 51813533476 concluded `success`. The commit touches
56 files, +3530 / -52, no `pom.xml`. `inbox landing-check` reported `surface_delta: unmeasured`; the figures are from `git show --stat`.
Paths: `M/` = `pm-core/src/main/java/de/planmarshall/core/kit/`, `T/` = `pm-core/src/test/java/de/planmarshall/core/kit/`.
Line numbers are lines at `71bbc472e`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 deliverable labels | shipped-as-specified, with one major in the gate check (F1) | `M/DeliverableLabeller.java:65-72,81-93,105-129,135-181`; `T/DeliverableLabellerTest.java:86,107,121,140,236,285,338,366,383` |
| D2 task resolution | shipped-as-specified | `M/TaskKitResolver.java:60-81,125-163`, `M/BoundSet.java:32-45`; `T/TaskKitResolverTest.java:98,129,169,191,204` |
| D3 bound and dry run | shipped-as-specified | `M/TaskKitBound.java:32-44`, `M/TaskKitResolver.java:90-116`; `T/TaskKitBoundTest.java:57,80,111` |
| D4 explanation | shipped-as-specified; a narrowed tool is explained by its own label alone (F4) | `M/TaskKitResolver.java:165-234`; `T/TaskKitResolverTest.java:256,271,294,317,344` |
| D5 fixture projects | shipped-as-specified | `T/KitFixtureProjectsTest.java:123,130`, `recorded-kits.txt`; the shipped catalogue's test is owed outside, as the spec says |
| Outside the surface | added-unplanned (explained) | `GitWithheldFiles` of `pm-provider-git` (a `git-core` SNAPSHOT no longer searches parent directories and broke every branch); `UpstreamToolName` moved from `KitLevelOne` of `pm-runtime`, the mapping unchanged; `kits/03`, `kits/04` and `phase-workflows/02` corrected; `FileAttribution.contendingTechnologies` |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The
orchestrator re-read the points marked "re-read" at `71bbc472e` before recording them; the others are the leaf's.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for.
- **Verdict:** no blocker. ONE MAJOR on layer 3 (F1), reported to the operator. Layer 2 has two minors (F6, F7). Nothing in the
  engine calls the new functions, so every layer-3 finding is latent until Phase 3 and Phase 4 call them.

### Layer 1 — Specified

Claim indices are the bullets of the spec's `## Claim Labels` (0 to 4).

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| — | claim 0 (the specification's rules and the bound) | checked | confirms | `timeouts/03-retention-harness-config.adoc:222` re-read; persisted `corroborated` |
| — | claim 1 (no producer of task labels before) | checked | confirms | holds in its reworded form; its settled verdict (`contradicted`, re-scoped) stands |
| — | claim 2 (HYPOTHESIS: pure values in `core.kit`, bytes as a value) | checked | confirms | `M/BoundSkill.java`, `M/TaskKitResolver.java:42`; persisted `corroborated` |
| — | claim 3 (HYPOTHESIS: catalogue from `KitDeclaration` builders) | checked | refutes | built from `KitItem` (`T/KitSelectionFixtures.java:96`, re-read); `KitDeclaration` has no activity and no server; persisted `contradicted` |
| — | claim 4 (four edges of the types of PLAN-KIT-08) | checked | confirms | `M/FileAttributor.java:65-115`, `M/KitVocabulary.java:506,516` re-read; persisted `corroborated` |
| I4 (info) | the edits of the specification | checked | confirms | corrections or clarifications (row 5 lacked `junit`; the globs of the nearest parent are needed for row 2), apart from F7 |

**Layer 1 verdict:** sound — claims persisted: 4 (3 `corroborated`, 1 `contradicted`), 1 kept

### Layer 2 — Implemented

Every "Done when" has a trace and a test that can fail (table above); every file outside the surface is explained in the PR.

- F6 (minor, re-read): work of this repository is booked as owed to `plan-marshall-mcp` (`doc/plans/owed-outside.adoc:84-88`). `OutlineRecord.Deliverable` (`pm-core` `core/store/OutlineRecord.java:270-273`) has no labels, `PlanTaskRecord` (`:69-75`) no `tools` and no explanation; the assembly cannot add members to them. `tools` and the plan's kit are PLAN-KIT-16 (deliverables 1 and 2); the labels with their sources in the outline record and the explanation per task have no plan.
- F7 (minor, re-read): `phase-workflows/02-planning-lanes-phases-3-4.adoc:204` and `kits/04-levels-and-selection.adoc:70` ask for the build file among the `Affected files`; the code asks the changed files only (`M/DeliverableLabeller.java:163-167`), so a `pom.xml` listed to be read gives a finding. The code is the sensible reading; the two sentences are what to correct.
- I2, I3 (info, leaf): the input-order assertion of `T/TaskKitResolverTest.java:112-124` can hardly fail, because both sides sort; the one path claim of the fixture projects changes no recorded kit.
- Not shown by reading: the green builds, "32 of 38 failed first", coverage.

**Layer 2 verdict:** findings — 2 minor, 2 info

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| F1 | `M/DeliverableLabeller.java:153-167` with `:169-174` | the module record detects `svelte` and `sveltekit`, the deliverable changes only a `*.ts` file, the role `outline` adds `sveltekit`, which `LabelChoices` offers | the detection is narrowed out because no `*.svelte` changed, so `held` lacks it and the gate files `introduced_technology_without_file`: a false finding ("introduces the technology 'sveltekit'") that holds the outline. ADR `core-kit/009:44` names exactly this addition as the way to get the `sveltekit` items, ADR `core-kit/010:26` makes it a finding; the specification checks a technology the deliverable introduces. `css` and `svelte` behave the same. No test covers "detected but narrowed" (`T/DeliverableLabellerTest.java:383-394,418-441`) | MAJOR (re-read), latent |
| F2 | `M/DeliverableLabeller.java:117-129`, `M/FileAttributor.java:73-77` | a path claim `doc` of the module `doc`, and a deliverable of `service` that changes `doc/guide.md` | a tie: neither `docs` nor the ecosystems of the claimed module; the only fixture of a tie (`T/DeliverableLabellerTest.java:140`) uses a module that holds `docs` itself | minor (re-read); the specification is silent on ties |
| F3 | `M/DeliverableLabeller.java:176-181` | an operator's child of `svelte` with the glob `+page*.svelte`, a `sveltekit` module, a changed `+page.svelte` | the child takes the file, `sveltekit` is dropped; the closure brings back `svelte` only | minor (re-read) |
| F4 | `M/TaskKitResolver.java:149-163` | a server of `quarkus`, its tool narrowed to `junit` | the explanation names `junit` alone, so a wrongly detected `quarkus` that let the tool in is not shown | minor (re-read); chosen in ADR `core-kit/013:27` |
| F5 | `M/TaskKitResolver.java:73,102-115`, `M/KitOrder.java:51-53` | one item of a lower layer that refines the `provides` of a higher one, both matched | `resolve` and `dryRun` throw, and the union can throw where every task resolves alone; `ShippedLabelsCheck.checkRefines` (`:260-269`) tests only that the target exists, although `kits/01:55` and `kits/03:148` ask for the layer above | minor (re-read); the gap is older (PLAN-KIT-06 L3-4), this is its first caller |
| I1 | `GitWithheldFiles.java:148-153`, `WorktreeStatusReader.java:104-105` of `pm-provider-git` | a project root inside a wholly ignored directory of an enclosing repository, without a `.git` of its own | the walk reports the directory as one entry and does not enter it: no `.env`, `*.pem` or `*.key` of that root is withheld | info for this landing (re-read): older than it (#1229) and not this epic's; sent to `pm-mcp-core-closure`, whose PLAN-CL-107 (#1243) rewrites the class and has the same gap |

**No defect found, with evidence** (leaf): the match rule on every axis; a verification gets no item; the recorded kits agree with rows 1 and 3 to 6 of the
specification's table and row 2 is in `TaskKitResolverTest:69-78`; a tool never widens its server and names cannot collide; the bound is inclusive and
nothing is cut; the parent walk of `GitWithheldFiles` fails closed on an unreadable entry.

**Layer 3 verdict:** findings — 1 major, 4 minor, 1 info

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `@Builder` from four components, `Optional` for absence, assertion messages, generator data | conforms | leaf, over the new records and the five test classes |
| CLAUDE.md Module Documentation | guide, one ADR per decision | conforms | `core-kit.adoc`, ADRs `core-kit/009` to `013`; 009 and 010 contradict each other (F1) |
| CLAUDE.md Dependency Rules | no POM change | conforms | no POM in the diff |
| CLAUDE.md Git Workflow | commit trailer | conforms | the session's instructions forbid attribution lines |
| spec Standing Constraints | tests first; verify, coverage and Sonar gates | not shown by reading | needs a run |

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21.
- The merge queue dropped the PR twice: a documentation conflict with #1246, and `GitWithheldFilesTest.listsFurtherRoots`, broken on every branch by the `git-core` SNAPSHOT of 2026-12-25 15:18 UTC.
- A SNAPSHOT dependency outside the organisation's control of this repository can turn every branch red without a change here (the landing's residue).
- Commits no reviewer saw: `a54c8cf97`, `20a12efce`, `b9eca8b6a` and the merges of `main`; no reviewer named F1.

## Routing and Merge Behavior

- Review gate re-read on 2026-12-25 16:50 UTC: 0 unresolved threads, `review_body_findings_total: 0`, `merge_allowed: true`. The landing's 3 body findings are its own count, as it says.
- Sonar re-read at the same time over HTTP for pull request 1241: 0 open issues, quality gate `OK`, new coverage 98.8 % — equal to the landing.
- The landing says that #1243 has to keep the `GitWithheldFiles` fix: its branch already has an equal one (`enclosingRepository`), so nothing is owed.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] four claim verdicts persisted on the spec
- [x] one claim each added to PLAN-KIT-12 (F5) and PLAN-KIT-16 (F6 and the merged types); no surface added
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers. Nothing is staged by this run without the operator's word.

- F1 (major): reported to the operator on 2026-12-25, one Open Defect in `epic.md`. Proposed carrier: PLAN-KIT-12, the staged plan on
  `core/kit`, as deliverable 7 with F7 (the two sentences) and F2, F3 as edges of the same class.
- F6: the missing owner of the labels in the outline record and of the explanation in the task record is reported to the operator. Proposed carrier: PLAN-KIT-16 as deliverable 5.
- F5: an input of PLAN-KIT-12, a claim of its spec.
- F2, F3, F4, F7, I2, I3: stay in this record and in one Watch.
- I1: sent to `pm-mcp-core-closure` as a finding.
