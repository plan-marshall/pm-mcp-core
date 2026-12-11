# PLAN-V2-300: The qualification digest binds the harness profile

epic: pm-mcp-core-m2-m4-v2
workstream: WS-05
origin: the inbox finding `best-coding-harness-ingestion-2026-12-10-001` (sender: the documentation repository's ingestion session; specifications merged as core #842 `7664761f` and #843 `8df75927`, docs #235, requirement PM-WORK-6, watch item PM-WATCH-DISP-88). Staged on the operator's word of 2026-12-10 ("yes, stage it", to the recommendation of one small plan, the message's recommendation 1).
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-300-the-qualification-digest-binds-the-harness-profile.md` and is queued as one row file, `queue/PLAN-V2-300.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R14, R15, R17, R19, R20. (R10: the binding is proved by tests that fail first; R12: a log record only if a deliverable needs one.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-role.adoc` and the ADR directory `pm-core/doc/adr/core-role/` (ADR `002-two-digests-over-the-effective-values.adoc` is amended; a new ADR only if Deliverable 2's decision on a record written before the change is a new design decision); layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The specification now binds a role's qualification to the harness profile its workers load (core #842 and #843; requirement PM-WORK-6): the **profile digest** — the SHA-256 of the canonical JSON (RFC 8785) of the profile document the project's effective profile set resolves for the role's harness (compiled, machine or project), the digest a verification record binds and the same value as the job record's `profile_digest`; the connection overrides of `machine-config.json` stay outside it — joins the qualification digest, and the qualification record's `configuration` carries `profile_digest`. A profile changed by a release or installed by the operator therefore leaves every role on that harness unqualified until it is graded again. **The code does not do this yet:** `RoleDigests.qualification` (`pm-core/src/main/java/de/planmarshall/core/role/RoleDigests.java:67-82` at `820d9a5c`) puts `harness`, `harness_version`, `model`, `effort`, `tools`, `class` and `skill_digests` into `configuration`, plus `weights_identity` beside it, and no profile digest; `EffectiveRole` carries no profile digest; the record schema (`qualification-record.schema.json:14`) requires the seven members under `additionalProperties: false`. The configuration digest is unchanged. **No change outside the binding and the statements about it.**

The target text is in the merged specifications: `doc/specification/model-work/01-roles-and-configuration.adoc#role-artifact` (the qualification digest paragraph) and `#qualification-records` (*Invalidated*), `doc/specification/store-schemas/16-task-queue.adoc#qualification-record` (`configuration`), `doc/specification/job-runtime/02-confinement-and-environment.adoc#worker-egress`, and the watch item `doc/implementation-watch/model-work.adoc#PM-WATCH-DISP-88`.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The qualification digest carries the profile digest (tests first, R10).** (a) Verify first, at the head of `main`: read `EffectiveRole` (`of`), `RoleCatalog`, `RoleDigests`, `CanonicalJson.digest`, `ProfileSets` / `ProfileLoader` and the specification paragraph, and say in the progress note where, in this repository, the profile document the role's workers are launched with is resolved, and whether `RoleCatalog` can reach it or the digest must be handed in by the caller (the assembly `plan-marshall-mcp`). (b) `EffectiveRole` carries the profile digest of that resolution, in the same `sha256:` form a verification record binds, and `RoleDigests.qualification` puts `profile_digest` into `configuration`; the configuration digest is unchanged. Every caller of `EffectiveRole.of` in this repository passes it (main and test, `pm-workflow`'s `ModelFixtures` included); a caller outside the repository is listed as owed. (c) The tests: `RoleDigestTest` rows show two roles equal in every member but the profile digest get different qualification digests — fails at the head (the digests are equal), passes after the change (a failing run id); the configuration digest of the same pair stays equal (the matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The qualification record carries `profile_digest` (tests first, R10).** (a) Verify first: read `GradedConfiguration`, `QualificationRecord`, `QualificationRecordCodec` and `qualification-record.schema.json`, and the specification's *Valid* and *Invalidated* rules. (b) `GradedConfiguration` carries `profileDigest`, the codec writes and reads `profile_digest` in `configuration`, and the schema requires it (the one deliberate change of a shipped `.schema.json` in this plan, with its parity test). A record written before the change carries no `profile_digest`: decide how the codec reads it — refused, or read and reported stale under the *Valid* rule because its digest no longer equals the role's — say which and why in the progress note and in ADR `core-role/002`, and test it. (c) The tests: `QualificationRecordCodecTest` round-trips `profile_digest`; `QualificationRecordSchemaParityTest` (or the parity test that covers this schema) reads the new member; a record without `profile_digest` takes the decided path — each fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The guard of PM-WATCH-DISP-88 and the statements (tests and documentation).** (a) The watch item's guard as far as this repository can show it: the same role under a compiled, a machine and a project profile of one `harness_id` gives three qualification digests, each carrying that resolution's profile digest; a change of a connection override leaves the digest equal; a changed profile of another `harness_id` leaves it equal (the matched control). The parts that need the job record of a launched worker or a grading run (the digest read once at the run's start) are built here if the grading path of this repository reads the digest, and otherwise listed as owed by the assembly with the reason; the watch item is deleted only when its guard is covered by a test, otherwise it is amended to say what is still owed. (b) ADR `pm-core/doc/adr/core-role/002-two-digests-over-the-effective-values.adoc` (the member list near l. 33) and `pm-core/doc/developer/core-role.adoc` (the digest table near l. 150) name `profile_digest`, and `doc/Traceability.adoc` records PM-WORK-6's implementation and test. The statements are written with their code, not after it.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `820d9a5c`; drop what a merge since then settled and name the commit).
- D1: (a) the note names where the profile resolution lives; (b)(c) two roles that differ only in the profile digest get different qualification digests and equal configuration digests, shown by a test that fails at the head with a failing run id; every caller in this repository passes the digest.
- D2: the record writes, reads and requires `profile_digest`, each shown by a test that fails at the head with a failing run id; a record without it takes the decided path, and the decision is stated in ADR `core-role/002`.
- D3: the guard's table test covers the three resolutions, the connection override and the other-harness control; the watch item is deleted or amended to name what is owed; ADR 002, `core-role.adoc` and `doc/Traceability.adoc` name the binding.
- **No claim that outruns the evidence:** a Done-when met by form (a fixture the code cannot fail) and not by a failing run is reported as met by form; what only the assembly can wire (the launched worker's job record, the grading run's start) is listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **The configuration digest does not change.** Only the qualification digest and the record's `configuration` gain the profile digest.
- **The connection overrides stay outside the profile digest.** The digest is that of the profile document the effective set resolves, never of the document with `machine-config.json` merged in.
- **One canonical digest.** The profile digest is computed through `CanonicalJson.digest`, the same seam `ProfileLoader` and `ProfileWorkerEligibility` compare a verification record's `profile_digest` with; no second canonicaliser.
- **No change to the `pm-core/src/main/java/de/planmarshall/core/profile/` package** beyond reading it (PLAN-V2-52 is running on it); a needed change there stops the plan and is reported.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable**, except `qualification-record.schema.json`, which Deliverable 2 changes on purpose.
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- No message goes to `pm-mcp-clients`: the ingestion changed no client specification.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the ingestion message's, re-read by the orchestrator at `820d9a5c` on 2026-12-10; the outline re-reads each before it acts.

- OBSERVED: `RoleDigests.qualification` puts the seven members into `configuration` and `weights_identity` beside it, with no profile digest (`RoleDigests.java:67-82`).
- OBSERVED: `qualification-record.schema.json:14` requires the seven `configuration` members, with no `profile_digest`.
- OBSERVED: `EffectiveRole.of` is called in `RoleCatalog` and in the tests `EffectiveRoleFactsTest`, `RoleDigestTest`, `QualificationFixtures` and `pm-workflow`'s `ModelFixtures`; `GradedConfiguration` is used by `QualificationRecord` and `QualificationRecordCodec`.
- OBSERVED: `VerificationRecordWriter` writes `profile_digest` in the form `sha256:` plus 64 hexadecimal digits (`VerificationRecordWriter.java:62, 137`).
- HYPOTHESIS: the resolution of the role's harness profile (compiled, machine, project) is reachable in `pm-core` through `ProfileSets`/`ProfileLoader`, so `RoleCatalog` can compute the digest; otherwise it is handed in by the caller and the assembly's wiring is owed (verify-at-outline).
- HYPOTHESIS: the grading path of this repository does not launch workers, so the "digest read once at the run's start" part of the guard is the assembly's (verify-at-outline).
- Verify-first clause: the outline reads the role, digest, record and profile-resolution code named above at the head of `main` before it chooses where the digest enters `EffectiveRole` and how an old record is read; a refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/EffectiveRole.java`, `pm-core/src/main/java/de/planmarshall/core/role/RoleDigests.java`, `pm-core/src/main/java/de/planmarshall/core/role/RoleCatalog.java`, `pm-core/src/test/java/de/planmarshall/core/role/RoleDigestTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/EffectiveRoleFactsTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/model/ModelFixtures.java`.
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/qualification/GradedConfiguration.java`, `pm-core/src/main/java/de/planmarshall/core/role/qualification/QualificationRecordCodec.java`, `pm-core/src/main/resources/de/planmarshall/core/role/qualification/qualification-record.schema.json`, `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationFixtures.java`, `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationRecordCodecTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationRecordSchemaParityTest.java`.
- OBSERVED: `pm-core/doc/adr/core-role/002-two-digests-over-the-effective-values.adoc`, `pm-core/doc/developer/core-role.adoc`, `doc/implementation-watch/model-work.adoc`, `doc/Traceability.adoc`.

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/profile/` (read only; PLAN-V2-52 runs on it), the specifications named above (merged by #842 and #843), `doc/plans/README.adoc`. No `pom.xml`, no other shipped `.properties` or `.schema.json` change.

## Dependencies and Sequencing

- Depends on: none
- Independent of the other staged plans; the gate decides the overlap at emit. PLAN-V2-52 (running) holds `core/profile/`, which this plan only reads.
- Not here: the assembly `plan-marshall-mcp`'s wiring of the digest into the grading run and the launched worker's job record, if Deliverable 1 finds the resolution there.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-300-the-qualification-digest-binds-the-harness-profile.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
