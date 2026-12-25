# Landing Analysis: PLAN-KIT-17 — kit-item topic rule, machine qualification checks, generators

epic: pm-mcp-core-kit
workstream: WS-06
pr: #1255 (https://github.com/plan-marshall/pm-mcp-core/pull/1255), merge commit `4ad005890b0cba64db09cf7c8ffb9c7f08015619`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-25 after verifying the
> run's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-17-kit-model-work-leftovers-001` (a `/land-spec` run,
> harness `claude`, model `claude-opus-5-6`, executor `0.1.2311`, lane `0.1.2319`).

## Deliverable Fidelity vs Spec

PR #1255 reads `merged` through `ci pr queue-state`; the merge-group run 51846297067 concluded `success`, and the three push runs
of the merge commit are green. The commit touches 28 files, +734 / -64, no `pom.xml`. `inbox landing-check` reported
`surface_delta: unmeasured`; the figures are from `git show --stat`. Line numbers are lines at `4ad005890`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `kit-item` topic rule | shipped-as-specified, as a rule of the validator; the loader that runs it is owed outside (F4) | `CorpusValidator.java:209,235-241`; `CorpusValidatorTest.java:334,344,571`; `model-work/01-roles-and-configuration.adoc:343`; ADR `core-role/014`; `pm-corpus/README.adoc:63` |
| D2 `MachineQualification` | shipped-as-specified; the tolerance the Done-when allowed is documented against the specification (F1) | `MachineQualification.java:157-190`; `MachineQualificationTest.java:327`; `MachineQualificationSchemaParityTest`; ADR `workflow-model/006` |
| D3 two tests that cannot fail | shipped-as-specified | `MachineQualificationTest.java:91`; `EnvelopePackerTest.java:282,294` |
| D4 generator of `Scope` | shipped-as-specified; one entry of the other exceptions file is now stale (F2) | `QueueTaskScopeGenerator`, `GeneratedBuilderContractTest.java:569`; three lines removed from `generated-builder-refusal-exceptions.txt` |

## Three-Layer Analysis

Read by one read-only leaf, by reading only: no build, no test run, no write. The orchestrator re-read F1, F2, the ADR
texts of F3 to F5 and the absence of a production caller at `4ad005890`; the rest is the leaf's.

- **Dispatch:** one read-only leaf for this landing — reason: every analyze of merged code is read by its own leaf (R21, operator).
- **Verdict:** layer 1 findings (F1, two premises); layer 2 findings (F2); layer 3 findings (F3 to F7, minors and infos only). No blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| F1 | an unknown member of `machine-config.json` may be "refused or its tolerance documented" (deliverable 2) | checked | refutes | `domain-extensions/06-configuration.adoc:171-175` (closed schema, "the file invalid"); `PM-WATCH-STORE-68`, `implementation-watch/store-schemas.adoc:880-891` |
| P1 | claim 2: no type check, unknown members ignored, bounds copied without a parity test | checked | confirms | `MachineQualification.java` before the change |
| P2 | "neither module sees both, so the parity test is owed" (deliverable 2) | checked | refutes | `EffectiveConfigKeysSchemaParityTest.java:73` read the schema by its path already; the parity test does the same |
| P3 | the "other order" test could not fail (deliverable 3) | checked | refutes | `Set.of` of two keeps the order of its arguments on the JDK in use; the test asserts the two orders now |
| P4 | claim 5: the generator is placed in `core.testing.generators` | checked | confirms | `QueueTaskScopeGenerator`, `CoreGenerators` |

**Layer 1 verdict:** findings — 3

### Layer 2 — Implemented

Every deliverable traces to code and to a test; no file of the diff is unexplained. F2 is the one gap. "Seen to fail" is
the run's claim, `not shown by reading`.

**Layer 2 verdict:** findings — 1

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| F1 | ADR `workflow-model/006:28-31`, `workflow-model.adoc:148-150`, `MachineQualification.java:53` | `machine-config.json` with `project_default` and `agreement_level` 95 | the levels fall back to the compiled 80 and 5 in silence; the documents call it chosen, the specification calls the file invalid. PLAN-CL-109 (branch `3031e1d7e`) makes the codec refuse an undeclared top-level member, and then the reason the three places give ("the codec keeps it") is false. A misspelled member INSIDE `project_defaults` stays silent after CL-109 too | minor |
| F2 | `pm-workflow/src/test/resources/generated-builder-null-placeholders.txt:12` | `TaskProtocol$NextAnswerKey` | the entry says `scope` has no placeholder; since D4 it has one, so the entry would hide a later null component; no test finds a stale entry | minor |
| F3 | ADR `core-role/014:40`, `CorpusValidationTest` | an item of the topic `kit-item/deeper` with the role `worker` | the removed check of the test covered topics below `kit-item`, the rule compares the exact topic: such an item loads and is graded as `generic`. No such item exists; the choice is documented | minor |
| F4 | `CorpusValidator` | any item at run time | no production caller here, so "refused at corpus load" is a build check until the assembly's loader runs it; the owed row names the loader of the own items, not a path for further items | info |
| F5 | ADR `core-role/014:54` | a `kit-item` item of the role `judge` | loads and grades nothing; stated, and the operator's "unchanged" | info |
| F6 | `RoleTopics`, `RoleCatalog.SHIPPED_ZERO_TOOL_ROLES` | a `zero_tool` role a project defines | `RoleTopics` judges by the configured class, the validator by the shipped set; stated in the ADR, no harmful case found | info |
| F7 | ADR `workflow-model/006:28-30,37` | — | the codec's parity test names the undeclared top-level member only, not `project_defaults`; "close every machine-scope task" is a propagating `StoreRefusal` | info |

**Layer 3 not shown by reading:** whether the assembly catches a `StoreRefusal` of a machine-scope task; the class of the shipped role artifacts.

**Layer 3 verdict:** findings — 7, no major

## Claims of the landing message corrected

- "A refusal belongs to the codec of `pm-runtime` first; no plan carries it": false. PLAN-CL-109 deliverable 6 carries it and stood on `main` before this merge.
- "Refused at corpus load" (title of the PR): the rule and its build check exist, the load is owed outside, as the message says further down.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21.
- Commits no reviewer read as a whole: the merge of `main` (#1242), `ca81a1b71` and `105efd891` (documents).

## Routing and Merge Behavior

- Review gate re-read 2026-12-25: 0 unresolved threads, `review_body_findings_total: 0`, `merge_allowed: true`; the landing's 2 body findings are its own count, as it says.
- Sonar re-read over HTTP for pull request 1255: 0 open issues, quality gate `OK`, new coverage 100 %.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] claim verdicts 2 and 5 persisted on the spec
- [x] one claim added to PLAN-KIT-16 (F2); its surface holds the file already
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers.

- F1: sent to `pm-mcp-core-closure` for the running PLAN-CL-109, which changes the codec: the three places here follow it. The message (`pm-mcp-core-kit-002.md`) is in that epic's queue, not in the mailbox of the running plan, because the plan's row carries no plan id. One Watch in `epic.md` until that is on `main`.
- F2: an input of PLAN-KIT-16, a claim of its spec.
- F3 to F7: stay in this record.
