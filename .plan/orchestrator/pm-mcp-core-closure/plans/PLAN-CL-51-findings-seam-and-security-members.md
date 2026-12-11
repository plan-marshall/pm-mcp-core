# PLAN-CL-51: The findings seam: the security members, the ledger codec, located grounding and the disposition write seam

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: remediation-units (Task 6), security-audit-and-code-scanning (Tasks 1 and 2)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20. (R10: every claim is proved by a test that fails first; R13: `format_version` stays 1 and the schema gains members; R14: `core.store` and `core.findings` changes.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-findings.adoc`, `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-core/doc/adr/core-findings/` and `pm-core/doc/adr/core-store/` (next free number at outline time, R11).
- R12 log message holder: `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The findings ledger record `Finding` lacks five members the specification already states: `submitted_severity`, `security` and `reading` (in the schema, not in the record) and `rule_id` and `domain` (in neither), so `FindingSchemaParityTest.componentsInSchemaOrder` has been disabled since the security calibration was specified. Nothing writes or reads the ledger yet, and nothing checks a located finding or a triage disposition at filing. This plan completes the record, gives it its codec and its versioned ledger, and builds the two checks the specification places at the write seam: the grounding of a located finding at the commit it was raised at, and the refusal or derivation of a disposition. It builds no security cap (`PLAN-CL-58`), no remediation unit (`PLAN-CL-41`) and no code scanning provider (`PLAN-PV-06`).

## Provenance

- `remediation-units` Task 6 (the findings write seam): deliverables 1, 2 and 4. Its OPEN question (whether `evidence.class` stays) is decided in deliverable 1.
- `security-audit-and-code-scanning` Task 1 (the finding record with its security members): deliverable 1 (the members) and, for the writing and reading of them, deliverable 2.
- `security-audit-and-code-scanning` Task 2 (located finding grounding): deliverable 3.
- Not carried: the ledger codec and ledger store appear in no package task; deliverable 2 builds them because Task 6's round-trip test (`PM-WATCH-STORE-4`) and every seam check need a record that can be read and written (`core-findings.adoc:34`: "It has no codec"). Reported to the orchestrator as an ownership gap.
- Owed outside: the adapter that reads a file at a commit for the grounding port, and the wiring of the seam into the daemon's filing path: `plan-marshall-mcp`. The `FIX` reply's transmission itself is the providers' (`FindingResponder`).
- Left to others: `PM-WATCH-PHASE-120` and the code scanning provider (`PLAN-PV-06`); the severity cap (`PLAN-CL-58`).

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The finding record carries the security and triage members (tests first, R10, R13).** (a) Verify first: read `Finding`, `finding-record.schema.json`, `FindingSchemaParityTest`, `FindingTest`, `FindingBuilderContractTest` and Store Schemas § Findings Ledger Record (Immutable Severity, Closed Suppression Reason); say in the note which member the specification states and which only the schema holds. (b) `Finding` gains `submittedSeverity`, `security` (a nested record: `ingress` with `filePath` and `line`, `attackerPosition`, `privilegesRequired`, `evidenceLevel`, `capRule`, each enumeration with its `wireName`) and `reading`, in schema order, with the schema's rules (`security` present exactly for source `security_audit`, `submitted_severity` set only there); the schema and the specification text gain `rule_id` and `domain` (the grouping key of triage), and the record gains them. The OPEN question is decided and recorded in an ADR: `evidence.class` stays the one-valued `none` unless the outline finds an operator verb that writes another value (`evidenceClassListsNoRemovedValue` asserts it stays). `FindingSchemaParityTest.componentsInSchemaOrder` is re-enabled. (c) The tests: the re-enabled parity test and a record built with every new member, each failing at `820d9a5c` (the record has no such member), with a failing run id; `PM-WATCH-STORE-4` is rewritten to its remainder in the same commit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The ledger codec and the versioned ledger (tests first, R10, R14).** (a) Verify first: read `JsonlStoreFile`, `EpicHeaderCodec` and `EpicHeaderStore` (the closest codec and store of this repository), `JobRecordStore`, `SchemaValidation` and Store Schemas § Findings Ledger Record (Versioned lines: the current record of a finding is the last readable line with its `finding_id`); say in the note that no codec and no ledger of findings exist. (b) `FindingCodec` (in `core.findings`, JSON only, validating against the schema at write) and `FindingLedger` (in `core.store`, over `JsonlStoreFile`: append the full record with a new `updated_at`, read the current record of a finding, read the history) with a generator in `pm-core:tests`. (c) The tests: a round trip of every member, the new ones included; a record the schema refuses is not written; the last readable line is the current record and an unreadable last line falls back to the previous one; each fails at `820d9a5c` (no such class), with a failing run id. The ledger's file location is the scope's `findings.jsonl` as Filesystem Layout states it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **Located finding grounding at filing (tests first, R10).** (a) Verify first: read Store Schemas § Located Finding Grounding, `PM-WATCH-STORE-57`, `GitOperations.readFile` and `ReadFileInput` (`cache`, `commit`, `path`); say in the note whether the read of a blob at a commit can be addressed at a worktree's git directory (HYPOTHESIS below). (b) A port in `core.findings` reads a file's lines at a commit; `FindingGrounding` refuses, with `invalid_link_args` naming the finding and the cause, a finding of source `self_review`, `security_audit`, `code_review` or `qgate` whose `file_path` does not exist at its `raised_at_head`, whose `line` lies beyond the file's last line there (a file without a final newline accepts its last line; the line count follows the line-ending rule the finding was cited under), or whose `security.ingress` fails the same way; a finding without `file_path` is not checked; a refusal files nothing. (c) The tests, one per case of `PM-WATCH-STORE-57` with its matched controls (a file deleted in the working tree after `raised_at_head` is filed; no `file_path` is filed), each failing at `820d9a5c`, with a failing run id. `PM-WATCH-STORE-57` is deleted where its guard is covered, else rewritten to the part owed to the adapter.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The disposition write seam (tests first, R10) and the statements.** (a) Verify first: read Store Schemas § Server-Written Resolution, § Closed Suppression Reason and § A `FIX` Reply Follows the Fix, Phase Workflows § Normative Step Catalogue (Unified Triage row, "checked at the write seam"), `Disposition`, `Resolution`, `SuppressReason`, `ScopeClass`, `JobRecord` and `PM-WATCH-PHASE-33`; say in the note what "the finding's own detail classification" is in a record that has no `detail` member (HYPOTHESIS below). (b) `DispositionSeam` over a stored `Finding` and a submitted disposition: refuses with `invalid_link_args` naming the finding a `SUPPRESS` without a reason or one whose reason contradicts the record (`claim_refuted` only with an `evidence.ref` that is a job of the plan executed at or after `raised_at_head`, resolved through a port over the job records; `duplicate` only where the named finding shares `file_path` and `line` or `rule_id` and is not itself a duplicate), derives `resolution` by the specification's table (`fixed`, `rejected`, `suppressed`, `accepted`, `taken_into_account`, `pending`), and reports a `FIX` reply as not transmittable until the finding resolves `fixed`. The rules that need delivered skills or git attributes (`rule_exception`, `generated_code`) are ports whose adapters are owed. (c) The tests: a contradicting disposition refused with the finding named and the matched control of a consistent one written (`PM-WATCH-PHASE-33`); `claim_refuted` with a resolvable job id resolves `rejected` and a `file:line` reference resolves `suppressed`; a `FIX` transmits nothing before `fixed`; each fails at `820d9a5c`, with a failing run id. `PM-WATCH-PHASE-33` is deleted with its inbound references, `PM-WATCH-STORE-31` rewritten to its remainder. `core-findings.adoc`, an ADR for the write seam and for the ledger placement, the `doc/Traceability.adoc` rows and the two package files `doc/plans/remediation-units.adoc` and `doc/plans/security-audit-and-code-scanning.adoc` state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1: the parity test is enabled and green, and the record carries every schema member; the decision on `evidence.class` is in an ADR.
- D2: the record round-trips and the ledger returns the current record, each shown by a test that fails at `820d9a5c` with a failing run id.
- D3: every case of `PM-WATCH-STORE-57` is refused or filed as stated, with its matched control.
- D4: the contradiction, the `claim_refuted` resolution and the `FIX` gate are shown by tests that fail at `820d9a5c`; the two watch items are deleted or rewritten as stated.
- **No claim that outruns the evidence:** a Done-when met by form (a fixture the code cannot fail) is reported as met by form; what only the assembly can wire (the commit reader, the filing path) is listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the severity cap and the calibration facts' checks (`PLAN-CL-58`), the six remediation units and their call sites (`PLAN-CL-41`, `PLAN-CL-44`), the Q-Gate's calls into the seam (`PLAN-CL-44`), the code scanning provider (`PLAN-PV-06`), every provider's `FindingResponder` and the change ledger's attribution (`introduced_by`, `PM-WATCH-PHASE-116`, `-126`: no part of the seam).
- Owed outside: the commit-file adapter, the filing route and the wiring of the seam: `plan-marshall-mcp`; the delivered-skills adapter of `rule_exception`: `plan-marshall-mcp`.
- Operator decisions still owed (R07): none. The findings ledger lives in `core.store`, at the scope's `findings.jsonl` as Filesystem Layout states it (Orchestrator (2026-12-11, grilling pass)).
- ADR rule: the next free number of `pm-core/doc/adr/core-findings/` and `core-store/` at outline time (R11); never assume a number.
- `format_version` stays 1; no other shipped `.schema.json` or `.properties` changes. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: `Finding` has 39 components and none of `submittedSeverity`, `security`, `reading`, `ruleId`, `domain` (`Finding.java:80-119`); the schema holds `submitted_severity` (`finding-record.schema.json:63`), `security` (`:64`) and `reading` (`:121`) and neither `rule_id` nor `domain`.
- OBSERVED: the parity test is disabled with the reason "re-enabled by the work package security-audit-and-code-scanning" (`FindingSchemaParityTest.java:143-146`); `evidenceClassListsNoRemovedValue` asserts `none` stays (`:206-218`).
- OBSERVED: no findings codec or ledger exists in `pm-*/src` (`grep` for `FindingCodec`, `FindingStore`, `findings.jsonl` finds only `AuditEventTest` and `JsonlStoreFileTest`); `core-findings.adoc:34` states "It has no codec".
- OBSERVED: `GitOperations.readFile(ReadFileInput)` reads a blob at a commit of a cache repository (`GitOperations.java:163`); `JobRecord` and `JobRecordStore` exist (`JobRecordStore.java:71`).
- OBSERVED: the specification names `rule_id` as the second key of the triage grouping and of the `duplicate` check (`state-catalogue/08-remediation-units.adoc`, Store Schemas § Closed Suppression Reason) without the record holding it.
- HYPOTHESIS: `rule_id` and `domain` are members of the finding record; the schema is the single statement and lacks them (verify first in Store Schemas and the producers' descriptors; if the specification places them elsewhere, the grouping key is read from there and deliverable 1 does not add them).
- HYPOTHESIS: "the finding's own detail classification" means the combination of `disposition`, `suppress_reason`, `evidence` and `scope_class` (the record has no `detail`); verify first, and if the specification reads otherwise, `PM-WATCH-PHASE-33` is rewritten to the part it cannot yet guard.
- HYPOTHESIS: `GitOperations.readFile` can be addressed at a worktree's git directory; verify first, and if not, the port's adapter is owed and the seam is tested over the port only.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/findings/Finding.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingCodec.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingGrounding.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/CommitFileReader.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/DispositionSeam.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/package-info.java`
- `pm-core/src/main/java/de/planmarshall/core/store/FindingLedger.java` (new)
- `pm-core/src/main/resources/de/planmarshall/core/findings/finding-record.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingCodecTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingGroundingTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/findings/DispositionSeamTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/FindingLedgerTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/FindingGenerator.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/adr/core-findings/NNN-the-disposition-seam-derives-the-resolution.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-the-findings-ledger-reads-the-last-readable-line.adoc` (new; number at outline, R11)
- `doc/specification/store-schemas/03-findings-and-review-records.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/remediation-units.adoc`
- `doc/plans/security-audit-and-code-scanning.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/04-finalize-step-bands.adoc`, `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`, `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. Nothing in the other repositories is needed to build the seam over its ports.
- Gate for `PLAN-CL-41`, `PLAN-CL-44` and `PLAN-CL-58`: they call into the seam and the record. Run it first of `WS-09`.
- `PLAN-CL-52` depends on this plan (Operator (2026-12-11, grilling pass 2, H22)): both edit the finding schema (`finding-record.schema.json`), `PLAN-CL-52` adding the member for a surviving mutant's producer and class.
- Overlaps: `finding-record.schema.json`, `FindingPhase` and `FindingSchemaParityTest` are shared with `PLAN-CL-40` (the phase value of the sanity check) and with `PLAN-CL-52` (its dependent, H22); `CoreGenerators` with every plan that adds a generator; `doc/plans/remediation-units.adoc` with `PLAN-CL-41`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-51-findings-seam-and-security-members.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
