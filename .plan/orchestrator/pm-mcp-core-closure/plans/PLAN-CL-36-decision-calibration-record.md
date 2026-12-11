# PLAN-CL-36: The decision calibration record, its digest and its store

epic: pm-mcp-core-closure
workstream: WS-06-decisions-roles-qualification
lane: runbook
package: decision-quorum-and-calibration (Task 8, the decision calibration record)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20. (R10: each claim is proved by a test that fails first; R13: the schema file is already shipped and stays byte-stable; R14: the record is written atomically.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-role.adoc`; ADR directory `pm-core/doc/adr/core-role/` (`001` to `009` exist at `d9f4aa11`; the next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The calibration of a quorum declaration is a measured fact the adjudication reads at every decision: how many corpus items the declaration would decide on its own, how many of those were wrong, and the constant baseline it must beat. The schema of that record has shipped (`decision-calibration-record.schema.json`), but no class reads, writes, digests or stores it. This plan builds the record with its codec, the declaration digest that names it, the store in the project role set and the parity test. It builds no run, no measurement and no validity check (`PLAN-CL-38`) and reads no shipped set.

## Provenance

- `PLAN-V2-60 D1` (the record and its codec), `D2` (the declaration digest), `D3` (the store) and `D4` (the schema parity test and the statements): deliverables 1 to 4 below, in the same order.
- Package `decision-quorum-and-calibration`, Task 8 (the decision calibration record and its codec, the token split included).
- Carried watch: none of its own; the watch items of the calibration's validity and live corrections (`PM-WATCH-DISP-69` among them) read this record and are covered by `PLAN-CL-38`.
- Owed outside: the shipped calibration (the release's records under `classpath:/roles/qualification/decisions/`) and the clients' display: `plan-marshall-mcp`, `pm-mcp-clients`.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The record and its codec (tests first, R10).** (a) Verify first: read `decision-calibration-record.schema.json` (the members `format_version`, `decision_kind` of nine values, `declaration_digest`, `declaration{roles, score}`, `roles[roleConfig]`, `corpus_revision`, `items_graded`, `auto_share`, `false_auto_share`, `constant_baseline`, `graded_at`, `items[]` with `item_id`, `votes`, `decided`, `agreed_option`, `false_auto`, the token split and `duration_ms`), `JudgeCheck`, `JudgeCheckCodec`, `GradedConfiguration` and `TokenTotal`. (b) A record whose components of four or more carry `@Builder`, and a strict codec that writes the schema's members in its order and refuses an unknown member, a missing required one and a value outside a bound, naming it. The token split reuses `TokenTotal` (the split measured as a pair, or `unmeasured`), modelled on `JudgeCheck`. (c) Tests that fail at the head (no record or codec exists): a round-trip, each refusal, the token split's two forms, and the `@Builder` contract.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The declaration digest (tests first, R10).** The digest is the SHA-256 over the decision kind, the listed roles in their declared order with their qualification digests and forms (fresh or warm), and the score; it names the record's file, equals `declaration_digest`, and a record is valid only while the three stay unchanged. Identical declarations of the project's adjudication unit and the binary's default unit share one digest. The specification states no canonical byte form for the input; the operator decided (2026-12-10, Standing Constraints): the canonical JSON of RFC 8785 over an object of `decision_kind`, `roles[{role, qualification_digest, form}]` and `score`, with no second canonicaliser. The digest is the SHA-256 in bare lower-case hex (64 digits) of the bytes `CanonicalJson.write` produces, as `RoleDigests` computes the qualification digest; never `CanonicalJson.digest`, which prefixes `sha256:` (the schema requires `declaration_digest` and every `qualification_digest` to match `^[0-9a-f]{64}$`). Tests that fail at the head: a change of the kind, of a role, of the order, of a qualification digest, of a form or of the score changes the digest; the same declaration read twice gives the same digest; two units with identical declarations give one digest (the matched control); the digest matches `^[0-9a-f]{64}$` and carries no `sha256:` prefix.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The store in the project role set (tests first, R10, R14).** The record lies at `<project role set>/qualification/decisions/<declaration-digest>.json`; a write is atomic (write and rename), a read returns the record, or its absence, or a refusal naming the file and the member; a file whose name is not its record's `declaration_digest` is refused; a second write of the same digest replaces the file whole. The store is modelled on `JudgeCheckStore` and `QualificationRecordStore`, and reads the project set only (the shipped set is `PLAN-CL-38`'s). Tests that fail at the head: write and read, absence, a torn write leaving the old file, a renamed file refused, replacement, and a link in place of the file refused as the other stores refuse it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The schema parity test and the statements (tests and documentation).** A parity test reads `decision-calibration-record.schema.json` (the file stays byte-stable) and fails when the record or the codec departs from it; the schema leaves `UnreadSchemaFilesTest`'s codec-less list (`:69`) in the same commit. The specification says the record "has no codec of its own" (`store-schemas/16-task-queue.adoc:79`) while the package says "the record and its codec": the plan builds the codec and corrects that sentence in the same pull request (operator decision 2026-12-10, Standing Constraints). The `core-role.adoc` section, one ADR per design decision (the digest's canonical form; the store), the `doc/Traceability.adoc` lines of `PM-WORK-6`, and the removal of Task 8 from `doc/plans/decision-quorum-and-calibration.adoc` are written with their code.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the record and codec, shown by tests that fail at `d9f4aa11` (neither exists there).
- D2: the digest and each sensitivity, shown by tests that fail at `d9f4aa11`; the byte form is RFC 8785 canonical JSON through `CanonicalJson.write` (the operator's decision), hashed to SHA-256 bare hex as `RoleDigests` does, matching the schema's `^[0-9a-f]{64}$`.
- D3: the store and its refusals, shown by tests that fail at `d9f4aa11`.
- D4: the parity test, the corrected sentence and the statements; `UnreadSchemaFilesTest` no longer lists the schema.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the run, the validity check and the shipped set are listed as owed to `PLAN-CL-38`.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the calibration run, its measurements and validity (`PLAN-CL-38`), the shipped calibration, the adjudication that records the declaration digest (`PLAN-CL-37`), the clients' display.
- Owed outside: the shipped records and the display: `plan-marshall-mcp`, `pm-mcp-clients`.
- Operator decision (2026-12-10, "yes"): the record gets its own codec, and this plan corrects the sentence "the record has no codec of its own" (`store-schemas/16-task-queue.adoc:79`) and the codec-less listing in `UnreadSchemaFilesTest` (deliverable 4). Operator decision (2026-12-10, "yes"): the digest's input is one JSON object in RFC 8785 canonical form through the existing `CanonicalJson` seam, the form the repository's other digests use (deliverable 2); no second encoding is added. (The seam is `CanonicalJson.write`, corrected by grilling pass 3, C-1, below.)
- Orchestrator (2026-12-11, grilling pass 3, C-1, ~95 %): deliverable 2's declaration digest is SHA-256 in bare hex over the RFC 8785 canonical JSON written by `CanonicalJson.write` (as `RoleDigests` does), not `CanonicalJson.digest`, which adds the `sha256:` prefix; the schema requires `^[0-9a-f]{64}$` (`decision-calibration-record.schema.json:11`).
- Orchestrator (2026-12-11, grilling pass 4, C-18, ~85 %): `PLAN-CL-37` builds on this plan (its deliverable 5 records the declaration digest of deliverable 2); this plan's scope is unchanged.
- Operator decisions still owed (R07): none.
- ADR rule: the next free number of `pm-core/doc/adr/core-role/` at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `decision-calibration-record.schema.json` exists in `pm-core/src/main/resources/de/planmarshall/core/role/qualification/`; no class `DecisionCalibration*` exists in `pm-*/src/main`; the package `core.role.qualification` holds `JudgeCheck`, `JudgeCheckCodec`, `JudgeCheckStore`, `QualificationRecord`, `QualificationRecordCodec`, `QualificationRecordStore`, `GradedConfiguration` and `TokenTotal`.
- OBSERVED: `doc/specification/store-schemas/16-task-queue.adoc:79` says "the record has no codec of its own", and `UnreadSchemaFilesTest` lists the schema as codec-less (`:69`); the package file lists "the decision calibration record and its codec".
- OBSERVED: `pm-core/doc/adr/core-role/` holds `001` to `009` (`005` is "token total carries the split").
- OBSERVED (`origin/main` `5e1cef34`): `CanonicalJson` lives in `pm-core/src/main/java/de/planmarshall/core/profile/`; `CanonicalJson.write` (`:43`) returns the canonical text and `CanonicalJson.digest` (`:53`) returns `sha256:` plus hex; `RoleDigests` hashes `CanonicalJson.write`'s bytes to 64 bare hex digits; the schema's `declaration_digest` and `qualification_digest` require `^[0-9a-f]{64}$`.
- HYPOTHESIS: `JudgeCheckStore` and `QualificationRecordStore` give the atomic-write pattern unchanged; verify first (deliverable 3).
- HYPOTHESIS: the qualification digests of the listed roles are available to the digest function as values (the function takes them in; it resolves no role); verify first (deliverable 2).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/role/qualification/DecisionCalibrationRecord.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/DecisionCalibrationRecordCodec.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/DeclarationDigest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/DecisionCalibrationStore.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/package-info.java`
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/DecisionCalibrationRecordCodecTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/DecisionCalibrationRecordBuilderContractTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/DecisionCalibrationRecordSchemaParityTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/DeclarationDigestTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/DecisionCalibrationStoreTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/DecisionCalibrationRecordGenerator.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java`
- `pm-core/src/test/java/de/planmarshall/core/store/UnreadSchemaFilesTest.java`
- `doc/specification/store-schemas/16-task-queue.adoc`
- `pm-core/doc/developer/core-role.adoc`
- `pm-core/doc/adr/core-role/NNN-the-declaration-digest-input-is-canonical-json.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-role/NNN-the-calibration-store-reads-the-project-set-only.adoc` (new; number at outline, R11)
- `doc/plans/decision-quorum-and-calibration.adoc`
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/resources/de/planmarshall/core/role/qualification/decision-calibration-record.schema.json`, `pm-core/src/main/java/de/planmarshall/core/role/qualification/JudgeCheckStore.java`, `pm-core/src/main/java/de/planmarshall/core/profile/CanonicalJson.java`, `pm-core/src/main/java/de/planmarshall/core/role/RoleDigests.java`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: the package `core.role.qualification`, `QualificationFixtures` and `CoreGenerators` with `PLAN-CL-35` (the qualification digest changes in value; the later plan merges `main` first); `doc/specification/store-schemas/16-task-queue.adoc` with the other plans that correct a store sentence; `doc/plans/decision-quorum-and-calibration.adoc` with `PLAN-CL-37` and `PLAN-CL-38`, each deleting only its own tasks.
- `PLAN-CL-37` (its decision-log record carries this plan's declaration digest of a quorum declaration; grilling pass 4, C-18) and `PLAN-CL-38` (the calibration run, validity and the shipped set) depend on this plan.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-36-decision-calibration-record.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
