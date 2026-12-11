envelope_version=1
sender_type=orchestrator
sender_id=best-coding-harness-ingestion-2026-12-10
epic=pm-mcp-core-m2-m4-v2
kind=finding
created=2026-12-10T15:50:12Z

# best-coding-harness ingestion: the qualification digest binds the harness profile (code follow-ups)

This message comes from an ingestion session of `plan-marshall-documentation`. The operator had the article "So What Actually Is the Best Coding Harness?" analysed (analysis `doc/articles/best-coding-harness.adoc`) and decided which of its ideas to adopt. The documents are merged:
- core #842 (`7664761f`) and #843 (`8df75927`): the engine specifications and watch item PM-WATCH-DISP-88;
- docs #235 (`13e83b4`): requirement PM-WORK-6, a Milestone 4 roadmap item, L-106 (Milestone 9, not for this epic), and the evaluation reference.

The code was not touched. No work package of `doc/plans/` names the change; it belongs to the Milestone 4 roadmap item "Implement role qualification" (`[~]`), whose new sibling item reads "Bind the qualification digest to the digest of the harness profile the role's workers load". The epic decides how to cut and order the work. Line numbers are those of `origin/main` at `8df75927`.

## The decision (the target text is in the merged specifications)

- **The qualification digest binds the harness profile** (Milestone 4). A role's qualification covered harness, model, effort, harness major.minor, tools, class, skills and the weights identity, but not the harness profile. So a profile with another endpoint, launch, environment or inline settings kept an old qualification valid. The profile digest now joins the qualification digest. It is the SHA-256 of the canonical JSON (RFC 8785) of the profile document that the project's effective profile set resolves for the role's harness: compiled, machine, or project. It is the digest a verification record binds, and the same value as the job record's `profile_digest`. The connection overrides of `machine-config.json` stay outside it. The record's `configuration` carries `profile_digest`, and a profile changed by a release or installed by the operator leaves every role on that harness unqualified until it is graded again. The configuration digest is unchanged.
  - Spec: `doc/specification/model-work/01-roles-and-configuration.adoc#role-artifact` (the qualification digest paragraph) and `#qualification-records` (*Invalidated*); `doc/specification/store-schemas/16-task-queue.adoc#qualification-record` (`configuration`); `doc/specification/job-runtime/02-confinement-and-environment.adoc#worker-egress` (*What a worker went through*); watch item `doc/implementation-watch/model-work.adoc#PM-WATCH-DISP-88`.
  - Built today: `RoleDigests.qualification` (`pm-core/src/main/java/de/planmarshall/core/role/RoleDigests.java` l. 67-82) puts `harness`, `harness_version`, `model`, `effort`, `tools`, `class` and `skill_digests` into `configuration`, plus `weights_identity` beside it, and no profile digest. `EffectiveRole` (`pm-core/src/main/java/de/planmarshall/core/role/EffectiveRole.java` l. 47) carries `harnessVersion` and `weightsIdentity` and no profile digest. The record schema (`pm-core/src/main/resources/de/planmarshall/core/role/qualification/qualification-record.schema.json` l. 14) requires the seven members and has no `profile_digest` under `additionalProperties: false`. The canonical digest exists as `CanonicalJson.digest` (`pm-core/src/main/java/de/planmarshall/core/profile/CanonicalJson.java` l. 53), which `ProfileLoader` and `ProfileWorkerEligibility` already compare with a verification record's `profile_digest`.
  - Documents beside the code that state the old member list: ADR `pm-core/doc/adr/core-role/002-two-digests-over-the-effective-values.adoc` l. 33 and the developer guide `pm-core/doc/developer/core-role.adoc` (the digest table near l. 150, `RoleDigestTest` as its table).

## Recommended actions

1. Put the binding into the plan that continues role qualification, or into a small plan of its own. The work: the profile digest on `EffectiveRole`, taken from the resolution its workers are launched with; `RoleDigests.qualification`; `profile_digest` in the record's `configuration` and its schema, with the codec and the schema-parity test; `RoleDigestTest` rows; and ADR 002 and `core-role.adoc` amended.
2. The plan carries watch item PM-WATCH-DISP-88. Its guard: three resolutions (compiled, machine, project) give three digests, each equal to the job record's `profile_digest`; a connection override leaves the digest equal; a grading run binds the digest read at its start. The plan deletes the item once a test covers that guard.
3. A record written before the change has no `profile_digest`. Its digest no longer equals the role's, so it is stale under the specification's *Valid* rule. How the codec reads such a record is the plan's decision.
4. No message goes to `pm-mcp-clients`: the ingestion changed no client specification.
