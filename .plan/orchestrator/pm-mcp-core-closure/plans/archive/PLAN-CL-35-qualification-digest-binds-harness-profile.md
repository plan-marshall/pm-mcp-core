# PLAN-CL-35: The qualification digest binds the harness profile

epic: pm-mcp-core-closure
workstream: WS-06-decisions-roles-qualification
lane: runbook
package: model-work (requirement PM-WORK-6; watch item PM-WATCH-DISP-88); no work package file

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. Carries `PLAN-V2-300` of the old epic (never started) in substance, re-grounded at `d9f4aa11`.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R19, R20. (R10: the binding is proved by tests that fail first; R12: a log record only if a deliverable needs one; R13: `qualification-record.schema.json` changes in place, its format version stays 1, and no reader of a record written before the change is added.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-role.adoc` and the ADR directory `pm-core/doc/adr/core-role/` (ADR `002-two-digests-over-the-effective-values.adoc` is amended; a new ADR only if deliverable 2's rule for a record written before the change (refused, then no valid record) is a new design decision, next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The specification binds a role's qualification to the harness profile its workers load: the **profile digest** (the SHA-256 of the canonical JSON, RFC 8785, of the profile document the project's effective profile set resolves for the role's harness: compiled, machine or project; the digest a verification record binds and the value of the job record's `profile_digest`) joins the qualification digest, and the qualification record's `configuration` carries `profile_digest`. The connection overrides of `machine-config.json` stay outside it. A profile changed by a release or installed by the operator then leaves every role on that harness unqualified until it is graded again. **The code does not do this yet:** `RoleDigests.qualification` puts `harness`, `harness_version`, `model`, `effort`, `tools`, `class` and `skill_digests` into `configuration`, plus `weights_identity` beside it, and no profile digest; `EffectiveRole` carries none; the record schema requires the seven members under `additionalProperties: false`. The configuration digest is unchanged. **No change outside the binding and the statements about it.**

The target text is in the merged specifications: `doc/specification/model-work/01-roles-and-configuration.adoc` (`#role-artifact`, the qualification digest paragraph at l. 41, and `#qualification-records`, *Valid* and *Invalidated*), `doc/specification/store-schemas/16-task-queue.adoc#qualification-record` (`configuration`), `doc/specification/job-runtime/02-confinement-and-environment.adoc#worker-egress`, and the watch item `doc/implementation-watch/model-work.adoc#PM-WATCH-DISP-88` (l. 84).

## Provenance

- `PLAN-V2-300 D1`, `D2` and `D3` (the three deliverables below, in the same order), staged on the operator's word of 2026-12-10 and never started; replaced by this plan with the same content.
- Requirement `PM-WORK-6`; watch item `PM-WATCH-DISP-88` (the ingestion finding `best-coding-harness-ingestion-2026-12-10-001`, specifications merged as core #842 and #843).
- Owed outside: the assembly's wiring of the digest into the grading run's start and the launched worker's job record, if deliverable 1 finds the resolution there (`plan-marshall-mcp`).

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The qualification digest carries the profile digest (tests first, R10).** (a) Verify first, at the head of `main`: read `EffectiveRole` (`of`, `:78`, already taking a `HarnessProfile`), `RoleCatalog` (`:121`), `RoleDigests`, `CanonicalJson.digest` (`:53`), `HarnessProfile.of(LoadedProfile)` (`HarnessProfile.java:144`, which receives the profile document) and the specification paragraph, and say in the progress note where in this repository the profile document the role's workers are launched with is resolved, and whether `HarnessProfile` can carry the digest (computed once from the document `of` receives) or it must be handed in by the caller. (b) `EffectiveRole` carries the profile digest of that resolution in the `sha256:` form a verification record binds, and `RoleDigests.qualification` puts `profile_digest` into `configuration`; the configuration digest is unchanged. Every caller of `EffectiveRole.of` in this repository passes it (`RoleCatalog.java:121`, `EffectiveRoleFactsTest:192,200`, `QualificationFixtures:381`, `RoleDigestTest:235`, `pm-workflow`'s `ModelFixtures:65`); a caller outside the repository is listed as owed. (c) `RoleDigestTest` rows show two roles equal in every member but the profile digest get different qualification digests (fails at the head: the digests are equal), and the configuration digest of the same pair stays equal (the matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The qualification record carries `profile_digest` (tests first, R10).** (a) Verify first: read `GradedConfiguration` (a record of seven components with `@Builder`), `QualificationRecord`, `QualificationRecordCodec` and `qualification-record.schema.json`, and the specification's *Valid* and *Invalidated* rules. (b) `GradedConfiguration` carries `profileDigest`, the codec writes and reads `profile_digest` in `configuration`, and the schema requires it (the one deliberate change of a shipped `.schema.json` in this plan, with its parity test). A record written before the change carries no `profile_digest`: there is no reader of the old record (R13). The strict codec refuses it naming the missing member, and the qualification check treats a refused record as no valid record, so re-qualification is due (Operator, grilling pass 4, J1; Standing Constraints); verify first how `QualificationRecordStore.lookup` and its caller pass a refusal to the check, make a refusal count as no valid record where it does not, record the reason in ADR `core-role/002`, and test it. (c) `QualificationRecordCodecTest` round-trips `profile_digest`; the schema parity test reads the new member; a record without it is refused by the codec naming `profile_digest`, and the check over that refused record answers re-qualification due, the matched control of a record with the member and an equal digest staying valid; each fails at the head.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The guard of PM-WATCH-DISP-88 and the statements (tests and documentation).** (a) The guard as far as this repository can show it: the same role under a compiled, a machine and a project profile of one `harness_id` gives three qualification digests, each carrying that resolution's profile digest; a change of a connection override leaves the digest equal; a changed profile of another `harness_id` leaves it equal (the matched control). The parts that need the job record of a launched worker or a grading run (the digest read once at the run's start) are built here if the grading path of this repository reads the digest, and otherwise listed as owed by the assembly with the reason; the watch item is deleted only when its guard is covered by a test, otherwise amended to say what is still owed. (b) ADR `core-role/002` (the member list near `:32-34`) and `core-role.adoc` (near `:125` and `:135`) name `profile_digest`, and `doc/Traceability.adoc` records the implementation and test of `PM-WORK-6` (its section `[#PM-WORK-6]` at `:4699`). The statements are written with their code, not after it.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the note names where the profile resolution lives; two roles that differ only in the profile digest get different qualification digests and equal configuration digests, shown by a test that fails at the head; every caller in this repository passes the digest.
- D2: the record writes, reads and requires `profile_digest`, each shown by a test that fails at the head; a record without it is refused by the codec and the check answers re-qualification due (no valid record), stated in ADR `core-role/002`; no reader of the old record exists.
- D3: the guard's table test covers the three resolutions, the connection override and the other-harness control; the watch item is deleted or amended to name what is owed; ADR 002, `core-role.adoc` and `doc/Traceability.adoc` name the binding.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; what only the assembly can wire is listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **The configuration digest does not change.** Only the qualification digest and the record's `configuration` gain the profile digest.
- **The connection overrides stay outside the profile digest.** The digest is that of the profile document the effective set resolves, never of the document with `machine-config.json` merged in.
- **One canonical digest.** Computed through `CanonicalJson.digest`, the seam `ProfileLoader` and `ProfileWorkerEligibility` compare a verification record's `profile_digest` with; no second canonicaliser.
- **No change to `pm-core/src/main/java/de/planmarshall/core/profile/`** beyond reading it (`PLAN-V2-52` landed on it, #851; re-read it at the head of `main`); a needed change there stops the plan and is reported.
- Out of scope: the qualification record's other members, the calibration record (`PLAN-CL-36`), the profile loader, the assembly's wiring.
- Owed outside: see Provenance.
- Operator decisions still owed (R07): none; the old record's path is the operator's decision J1 below, recorded in ADR `core-role/002`.
- ADR rule: amend ADR `002`; a new ADR takes the next free number at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.properties` and `.schema.json` files stay byte-stable, except `qualification-record.schema.json`, which deliverable 2 changes on purpose.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): an old qualification record without `profile_digest` reads as stale (re-qualification due), not as refused (~75 %). Superseded by J1 below: the record is refused, and the refusal counts as no valid record.
- Operator (2026-12-11, grilling pass 4, J1): no reader of the old record: the strict codec refuses a qualification record without `profile_digest`, and the qualification check treats a refused record as no valid record, so re-qualification is due; R13 applies to this plan.
- Orchestrator (2026-12-11, grilling pass 3, C-1, ~95 %): the read-only path of `CanonicalJson.java` is `pm-core/src/main/java/de/planmarshall/core/profile/`, not `core/role/` (corrected in the Expected Surface and the Claim Labels).

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `RoleDigests.qualification` puts the seven members into `configuration` and `weights_identity` beside it, with no profile digest (`RoleDigests.java:67-82`).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at 9b78d1727: RoleDigests.qualification, schema line 14, EffectiveRole.of :78, VerificationRecordWriter, LoadedProfile, QualificationRecordStore.lookup, GradingHarness javadoc
- OBSERVED: `qualification-record.schema.json` requires the seven `configuration` members under `additionalProperties: false`; `GradedConfiguration` has seven components.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at 9b78d1727: RoleDigests.qualification, schema line 14, EffectiveRole.of :78, VerificationRecordWriter, LoadedProfile, QualificationRecordStore.lookup, GradingHarness javadoc
- OBSERVED: `EffectiveRole.of` takes a `HarnessProfile` (`EffectiveRole.java:78`) and `HarnessProfile.of(LoadedProfile)` is at `HarnessProfile.java:144`; callers are those named in deliverable 1.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at 9b78d1727: RoleDigests.qualification, schema line 14, EffectiveRole.of :78, VerificationRecordWriter, LoadedProfile, QualificationRecordStore.lookup, GradingHarness javadoc
- OBSERVED: `VerificationRecordWriter` writes `profile_digest` as `sha256:` plus 64 hexadecimal digits, and `CanonicalJson.digest` (`pm-core/src/main/java/de/planmarshall/core/profile/CanonicalJson.java:53`) produces that form.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at 9b78d1727: RoleDigests.qualification, schema line 14, EffectiveRole.of :78, VerificationRecordWriter, LoadedProfile, QualificationRecordStore.lookup, GradingHarness javadoc
- HYPOTHESIS: `HarnessProfile.of(LoadedProfile)` can carry the digest of the document it receives, so `RoleCatalog` needs no new input (refines `PLAN-V2-300`'s "handed in by the caller"); verify first (deliverable 1).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at 9b78d1727: RoleDigests.qualification, schema line 14, EffectiveRole.of :78, VerificationRecordWriter, LoadedProfile, QualificationRecordStore.lookup, GradingHarness javadoc
- HYPOTHESIS: a codec refusal reaches the qualification check through `QualificationRecordStore.lookup` (`QualificationRecordStore.java:62`) and its caller without being counted as a valid record; whether the check already answers "no valid record" for it is verified first (deliverable 2).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at 9b78d1727: RoleDigests.qualification, schema line 14, EffectiveRole.of :78, VerificationRecordWriter, LoadedProfile, QualificationRecordStore.lookup, GradingHarness javadoc
- HYPOTHESIS: the grading path of this repository launches no workers, so "the digest read once at the run's start" is the assembly's; verify first (deliverable 3).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at 9b78d1727: RoleDigests.qualification, schema line 14, EffectiveRole.of :78, VerificationRecordWriter, LoadedProfile, QualificationRecordStore.lookup, GradingHarness javadoc

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/role/EffectiveRole.java`
- `pm-core/src/main/java/de/planmarshall/core/role/RoleDigests.java`
- `pm-core/src/main/java/de/planmarshall/core/role/RoleCatalog.java`
- `pm-core/src/main/java/de/planmarshall/core/role/HarnessProfile.java`
- `pm-core/src/test/java/de/planmarshall/core/role/RoleDigestTest.java`
- `pm-core/src/test/java/de/planmarshall/core/role/EffectiveRoleFactsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/model/ModelFixtures.java`
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/GradedConfiguration.java`
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/QualificationRecordCodec.java`
- `pm-core/src/main/resources/de/planmarshall/core/role/qualification/qualification-record.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationFixtures.java`
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationRecordCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationRecordSchemaParityTest.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/role/qualification/QualificationRecordStore.java` and `QualificationCheck.java` with `QualificationRecordStoreTest.java` and `QualificationCheckTest.java` (only where a refused record does not yet count as no valid record; J1)
- `pm-core/doc/adr/core-role/002-two-digests-over-the-effective-values.adoc`
- `pm-core/doc/developer/core-role.adoc`
- `doc/implementation-watch/model-work.adoc`
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/profile/` (every file, `CanonicalJson.java` among them: the class lives in `core/profile/`, not `core/role/`).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. `PLAN-V2-52` landed (#851) in `core/profile/`, which this plan only reads; re-read at the head of `main`.
- Overlaps: `GradedConfiguration`, `QualificationFixtures` and the qualification codec with `PLAN-CL-36` (the calibration record shares the `qualification` package and the fixtures) and `PLAN-CL-38`; `doc/Traceability.adoc` and `core-role.adoc` with the other plans of the workstream, each editing only its own lines.
- `PLAN-CL-36` declares calibration digests over qualification digests, which this plan changes in value; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-35-qualification-digest-binds-harness-profile.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
