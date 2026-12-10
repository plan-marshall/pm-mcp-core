# PLAN-V2-290: The residue of the PLAN-V2-192 landing in the change-ledger record, its codec, its schema and its parity test

epic: pm-mcp-core-m2-m4-v2
workstream: WS-07
origin: the cut of PLAN-V2-55 (Deliverable 6, the residue of the PLAN-V2-192 landing, `landings/PLAN-V2-192.md`, #745 `3a5bfefe8`); cut on the operator's word of 2026-12-10 ("1": split the six-deliverable specs 03 and 55 now) so that PLAN-V2-55 keeps five deliverables.
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-290-the-change-ledger-record-residue-of-the-192-landing.md` and is queued as one row file, `queue/PLAN-V2-290.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every bound is proved by a test that fails first; R13: format versions stay 1 and a change to the record replaces version 1 in place; R12: no log record expected; R15 and R16 do not apply, only `pm-core` changes.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the `ChangeLedgerRecord` entry, extended) and the ADR directory `pm-core/doc/adr/core-store/` (next free number; one ADR sentence or ADR for the decision of D1(a)); layout: workstream WS-07.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Seven minors were left by the landing of PLAN-V2-192 (the change-ledger row's build members `head`, `dirty_paths`, `test_files` and `failed_tests`, #745 `3a5bfefe8`); PLAN-V2-55 carried them as its Deliverable 6 because it edits the same record, codec and parity test. PLAN-V2-55 is cut under the cap of five deliverables and this plan takes the residue, so it runs without waiting for PLAN-V2-37 and PLAN-V2-55 is rebased on it. Five items are built, one (L2-2, the "written status carries none" clause) is not carried. **Each item is read at the head of `main` first and dropped, with the commit that closed it, when a merge since has settled it.** At `1b9e4e91` each premise holds (`ChangeLedgerRecord.java:412-417` has no kind check, the schema has no `minLength` or `uniqueItems`, `ChangeLedgerSchemaParityTest.java:112-118` checks the required members of `test_files` only, the Javadoc at `:28-29` and `core-store.adoc:1355-1370` do not name the four members, `doc/Traceability.adoc:944` lists ADR `core-store/089` and no ADR `core-store/093`).

## Deliverables

Two deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **The record, codec, schema and parity test agree on the build-only members (L3-1, L3-2, L2-1, L3-4; tests first, R10).** (a) L3-1: `head`, `dirty_paths`, `test_files` and `failed_tests` are accepted on any kind (`ChangeLedgerRecord.java:412-417`) although the schema descriptions call them build-only; decide, and record the decision in one ADR sentence: either the record, the codec and the schema refuse them on another kind, with a negative control, or the descriptions say "meaningful for a build row" and a test pins that a non-build row carrying them is read back unchanged. (b) L3-2 and L2-1: a blank or duplicate path in `test_files`, `dirty_paths` or `failed_tests` and two rows for one test path with different digests are accepted by record, codec and schema (`ChangeLedgerRecord.java:368`; the schema has no `minLength` or `uniqueItems`); either bound them with a negative control in the schema, the record and the codec in one commit, or say in the descriptions that the writer owns them. (c) L3-4: `ChangeLedgerSchemaParityTest` is extended over the nested `test_files` properties and the patterns of `head` and `diff_digest`, with a build row written with a non-empty `test_files`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The statements and the traceability say what the build row carries (L3-3, L2-3).** (d) The class Javadoc of `ChangeLedgerRecord` (`:28-29`) and its entry in `pm-core/doc/developer/core-store.adoc` (`:1355-1370`) name the four members and the refusal of a malformed `head` or digest, as built by D1. (e) `doc/Traceability.adoc:944` lists ADR `core-store/093` beside ADR `core-store/089` (superseded) and records the new members and their tests.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the analysis read `3a5bfefe8`; `1b9e4e91` was re-read on 2026-12-10); drop what a merge since settled and name the commit.
- D1: (a) a non-build row carrying a build-only member fails the refusal test when the decision is a refusal, or is read back unchanged when it is a description; (b) a blank path and a duplicate path in each of the three lists, and two rows for one test path with different digests, fail the negative controls in the schema, the record and the codec, or the descriptions name the writer as the owner; (c) the parity test fails when a nested `test_files` property or the pattern of `head` or `diff_digest` is changed in the schema alone.
- D2: (d) the Javadoc and the guide entry name `head`, `dirty_paths`, `test_files` and `failed_tests` and the refusal of a malformed `head` or digest; (e) the Traceability lines list ADR `core-store/093` and the new members with their tests.
- Preservation: the existing `ChangeLedgerTest` and the schema file keep their current meaning for every row written before this change.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **The record, the codec, the schema and the parity test change together in one pull request** (R10): a schema change alone breaks `main`.
- **No new dependency; `pom.xml` is not edited.** Format version 1 stays (R13).
- Where the head differs from the analysis, the point is re-scoped in the progress note, never silently dropped.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

All points are the findings of the landing analysis of PLAN-V2-192, carried by PLAN-V2-55 D6 and re-read at `origin/main` `1b9e4e91` on 2026-12-10 by the cleanup leaf of the forty-first pass.

- OBSERVED: `ChangeLedgerRecord.java:412-417` accepts `head`, `dirty_paths`, `test_files` and `failed_tests` on any kind; no kind check exists.
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: ChangeLedgerRecord.java:412-417 has no kind check (leaf read of PLAN-V2-55 at 1b9e4e91)
- OBSERVED: `change-ledger-record.schema.json` has no `minLength` and no `uniqueItems` on the three path lists.
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: change-ledger-record.schema.json has no minLength or uniqueItems (leaf read at 1b9e4e91)
- OBSERVED: `ChangeLedgerSchemaParityTest.java:112-118` checks only the required members of `test_files`; it has no nested-property or pattern checks.
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: ChangeLedgerSchemaParityTest.java:112-118 checks only the required members of test_files (leaf read at 1b9e4e91)
- OBSERVED: the Javadoc of `ChangeLedgerRecord` at `:28-29` says a build row "names the gate it proves and its outcome", and the guide entry at `core-store.adoc:1355-1370` does not name the four members or the refusal of a malformed `head` or digest.
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: ChangeLedgerRecord.java:28-29 Javadoc and core-store.adoc:1355-1370 do not name the four members (leaf read at 1b9e4e91)
- OBSERVED: `doc/Traceability.adoc:944` lists ADR `core-store/089` only; no ADR `core-store/093` link exists although the ADR exists.
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: doc/Traceability.adoc:944 lists ADR core-store/089 only; no core-store/093 link anywhere (leaf read at 1b9e4e91)
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.
  - verdict: unverifiable | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: procedural clause: the outline re-reads at the head

## Expected Surface

Declared by file.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`, `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerCodec.java`, `pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json`, `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerSchemaParityTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerTest.java`.
- OBSERVED: `pm-core/doc/developer/core-store.adoc`, `doc/Traceability.adoc`.
- HYPOTHESIS: `pm-core/doc/adr/core-store/` (a new ADR file, or one sentence of ADR 093; the outline decides).

Not surface (R19): `doc/plans/README.adoc`. No module other than `pm-core` changes.

## Dependencies and Sequencing

- Depends on: PLAN-V2-83
- PLAN-V2-83 is shipped. PLAN-V2-192 shipped (#745). PLAN-V2-55 (parked) is rebased on this plan and waits on it: both edit `ChangeLedgerRecord`, its codec and the parity test, and this plan lands first.
- Overlaps with: `ChangeLedgerRecord.java` is also edited by PLAN-V2-55 D3 (the `baseline_red` writer; parked); the gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-290-the-change-ledger-record-residue-of-the-192-landing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
