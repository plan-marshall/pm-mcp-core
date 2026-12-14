# PLAN-CL-35 landing — the qualification digest binds the harness profile

PR #917, merge commit `12dc07672` (2026-12-14). Lane plan id: `rb-cl-35-qualification-digest-binds-harness-profile`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read F7 and F1 at the merge commit
(`HarnessProfile.java:55-68` checks `profileDigest` for non-null only; `GradedConfiguration.java:73` validates the
`sha256:` pattern; `RoleProfileDigestGuardTest.java:92-103`; `owed-outside.adoc:912`). Build, coverage and Sonar figures
of the landing message were not re-run.

## Verdict

The binding is implemented and correct: `HarnessProfile` and `EffectiveRole` carry `profileDigest`, `RoleDigests.qualification`
puts `profile_digest` into the qualification configuration and leaves the configuration digest untouched, the record and its
schema carry the member, a record without it counts as no valid record (`RecordedQualification.java:94`), and nothing under
`core/profile/` changed. Deliverable 3 is partly met, as the landing says: the connection-override clause is not tested
(unsatisfiable in this repository: no Java code merges `harness_profiles.connection`; the landing's rewording "where the
override is modelled" is right). 0 blockers, 0 majors, 8 minors. Nothing is placed in a staged plan; the minors stay here.

## Surface

Touched, not in the Expected Surface (the landing's R19 delta admits all): `RecordedQualification.java` (the spec's hypothesis
named `QualificationRecordStore` and `QualificationCheck`; the refusal escaped in pm-workflow), `doc/plans/owed-outside.adoc`,
`workflow-model.adoc`, the new `RoleProfileDigestGuardTest`, and compile-driven tests in pm-core, pm-workflow and eight in
pm-runtime. Declared and untouched: `RoleCatalog.java`, `QualificationRecordStore`, `QualificationCheck` (conditional
hypotheses).

## Minors (kept in this record only)

- F1: the evidence table's "other-harness control: mutation-after" is partly false. Reverting the `RoleDigests` `profile_digest`
  line makes the digest ignore the profile entirely, and `otherHarnessIsOutside` (`:94`) and `resolutionCarriesItsDocumentDigest`
  (`:66`) stay green; only `threeResolutionsAreDistinct` and `RoleDigestTest.profileChangesQualificationOnly` fail.
- F2: `threeResolutionsAreDistinct` (`:71`) tells the three resolutions apart by a random launch argv; `ProfileSetKind` is a label
  outside the digest, and `assertEquals(kind, loaded.kind())` is a tautology. It proves "a different document gives a different
  digest", not anything specific to compiled, machine or project resolution.
- F3: `machineConfigurationCarriesNoProfileFact` (`:106`) is a reflection tripwire on `MachineConfiguration`'s components; the
  override independence holds by construction. The Done-when clause "a connection override leaves the digest equal" has no test
  (reported as not met).
- F4: `RecordedQualification.java:94` swallows every `StoreRefusal` silently, so any unreadable record becomes "unqualified,
  re-grade" with no trace (fail closed, safe); `QualificationRecords.firstOf` (`:39`) throws on the first source's refusal and
  hides a valid artifact-set record behind a refused project-set one.
- F5 (hand-off to the assembly): `QualificationRecordStore.lookup` (`:62`) still refuses an old-shape record; an unguarded caller
  (the assembly's `GradingPlan.previous()` composition) would fail before the re-grade can overwrite it. Not in the owed-outside
  register.
- F6: the watch's "the run reads the digest once at its start" clause (`model-work.adoc`, PM-WATCH-DISP-88) holds in code
  (`RoleGrader.java:170`, a role fixed at plan time) but no test pins it and the owed list does not name it;
  `RoleGraderTest.writesRecord` is trivially true.
- F7: `HarnessProfile.java:68` and `EffectiveRole.java:64` check non-null only, so a malformed digest is accepted and hashed;
  `GradedConfiguration.of(role)` (`RoleGrader.java:170`) then throws after the whole grading run. `owed-outside.adoc:912` says
  the record "checks only that the digest is present", false for a malformed value. The only production producer,
  `HarnessProfile.of(LoadedProfile)`, passes a well-formed digest.
- F8: `QualificationRecordSchemaParityTest.configurationMembersAreTheFiles` compares member names and the required list, not the
  schema pattern `^sha256:[0-9a-f]{64}$` against `GradedConfiguration.PROFILE_DIGEST`.
