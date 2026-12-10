envelope_version=1
sender_type=plan
sender_id=rb-v2-09-domain-axes-and-descriptors
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-10T05:18:47Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-09-domain-axes-and-descriptors
epic=pm-mcp-core-m2-m4-v2
pr=#830
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# PLAN-V2-09 landing — the descriptor and Axes A and B

Standing rules: read in full at 2026-12-09T22:02Z, revision r9 (header r8, revision log r9 of 2026-12-08); rules applying:
R01–R13, R17–R20. R17's links check is void for this plan (amended 2026-11-23). The spec was read from the ledger
worktree (`spec_source: ledger_worktree`, no `spec_differ` marker); the executor-skew check answered `match`
(executor 0.1.2266 = lane text 0.1.2266).

## Deliverables

All five are fully met. No Done-when clause says "fails at `<sha>`", so every order is `none`; the PR body's Test
evidence section carries the same lines.

1. **The module facts and the `build_system` decision** — met. `fact-module-discovery.schema.json` carries the
   required `build_systems` array (empty means none), and the decision of 2026-10-29 is recorded in ADR
   core-domain/001 and in `01-four-axis-architecture.adoc`. Test `DiscoveredModuleFactsTest` (accessors, `none` for an
   empty set, the module record array); order `none`; commit `4c859da0`.
2. **The descriptor and its closed validation** — met. `DomainDescriptor`, `DomainDescriptorValidator`,
   `DomainDescriptors`, `DescriptorReader`; every refusal named in the Done-when (unknown key, unknown axis,
   unparsable, `domain_id` mismatch, listed-and-minimal, unknown parent, cycle) is refused with the key and the file,
   nothing partially applied. Tests `DomainDescriptorValidatorTest` and `DomainDescriptorSchemaParityTest` (the schema
   file, its members, enums, grammars, minimum lengths, uniqueness; every fixture validated against the schema; a
   shape violation refused by both); order `none`; commit `4c859da0` (fixes through `5d134790`).
3. **Axis A** — met. `SkillLoadingAxis`/`DeclarativeDomainAxisA`/`DomainCatalog`: the six predicates, AND/OR, the
   empty `when`, the exact packaging comparison, the promotion, the `core` merge (first kept), the minimal and unlisted
   profiles, the verification task's universal core skill, the additive `java-cui` over `java` pair. Test
   `SkillLoadingAxisTest`; the unknown-build-system refusal `DomainDescriptorValidatorTest.unknownBuildSystemRefused`;
   order `none`; commit `71acde86`.
4. **Axis B** — met. `BuildRoutingAxis`/`DeclarativeBuildSystemAxisB` with the role-to-class defaults, the exact-path
   override, `none` for an unknown role, the longest claiming glob with its length as specificity, and the argument
   templates. Test `DeclarativeBuildSystemAxisBTest`; order `none`; commit `6270d487`.
5. **Documentation and the shipped descriptors** — met. `pm-core/doc/developer/core-domain.adoc` and ADRs
   core-domain/001–003; the implemented parts of `01-four-axis-architecture.adoc` condensed to their statement and the
   guide; PM-WATCH-EXT-2 and -36 deleted (EXT-23 kept: its guard needs the shipped skill corpus and the PLAN-V2-52
   renderer); Traceability carries PM-EXT-1 and PM-EXT-2; the package file drops task 1 and the delivered test
   clauses. The `plan-marshall-mcp` shipped-descriptor test is named as owed below. Order `none`; commit `9add12be`.

The Done-when **Build** clauses: `verify -Ppre-commit` green at the merged head `ae90badf` and at the last code head
`5d134790` (14,812 tests; rewrites reviewed and committed), `verify` green at `ed07cfb2`, `verify -Pcoverage` green at
`ed07cfb2`, `verify -Pintegration-tests -pl pm-core -am` green at `ed07cfb2` (21 tests); CI (build 25/27, integration
tests, quarkus-alignment) green on `5d134790`.

## Personas and skills

`persona-implementer` for the production code, `persona-module-tester` for the five test classes,
`persona-code-reviewer` for the two self-review rounds and the PR triage. The spec declares no domain skills
(`skills_note: none named`); the R20 coding skills were read as standards (`java-core`, `java-lombok`,
`java-null-safety`, `javadoc`, `junit-core`, `cui-logging`, `cui-testing`). No skill was added for surface drift.

## Hypotheses

- PM-WATCH-EXT-36's "one required `build_system`, no `none`" — **confirmed**, `fact-module-discovery.schema.json:14-18`
  before the edit.
- The technique preconditions share the Axis-A `when` grammar — **confirmed**,
  `01-four-axis-architecture.adoc:27` and the schema's `technique_preconditions.when` (`$ref` to `$defs.when`); the
  renderer that evaluates them is PLAN-V2-52, not this plan.
- The shipped descriptors are content of `plan-marshall-mcp` — **unverifiable here** (another repository); recorded as
  owed after the `SNAPSHOT` deploy.

## Findings

- Self-review round 1 (code-reviewer sub-agent): a malformed `claim_paths` entry escaped as `IllegalArgumentException`; the
  schema's `minLength: 1` values were accepted (an empty `dependency_contains` matched broadly);
  `resolveProfile` resolved skills for an inapplicable match; the parity test did not prove the minimum lengths; the
  additive-chain catalog's error paths were untested; the invariant replacement's wording and its stale citations;
  duplicate `rule_id`s accepted. All fixed in `08cb18de`.
- Self-review round 2: clear of blockers and majors; the one minor (rule-id uniqueness mis-attributed to the schema's
  prose) fixed in `d2dc86b3`; its infos are in the PR body and in residue below.
- SonarCloud on the pull request: 30 issues and a red reliability rating on the first head (16 duplicated literals, the
  S2637 null return, the S2589 always-true condition, loop-counter assignments, test-lambda invocations), then 3 and
  finally 0. Every issue was fixed in the code — no dashboard dismissal, no operator selection.
- CodeRabbit review 1 (head `84e225a3`): 10 inline findings, all Minor, all fixed in `0ba8b120` except the argument-template
  group, answered with a stated reason (the module-argument group is `ProjectEnrolment.Argv`'s contract, wired by a
  later plan) — CodeRabbit withdrew that finding.
- CodeRabbit review 2 (merge head `ae90badf`): 13 inline findings (1 major, 12 minor), all fixed in `6a97b97f` and
  `5d134790`; each thread answered with its commit and resolved. A body-only note asks to derive `BUILD_SYSTEMS` from
  the schema: not taken — the validator must not parse its own schema at run time, and `DiscoveredModuleFactsTest`
  plus the parity test are the two places that fail until the list and the schema agree (residue 1).
- CI: one `build / quarkus-alignment` failure was an infrastructure throttle (HTTP 429 from `repo1.maven.org` on the
  Quarkus BOM); the workflow was rerun and went green.
- Sourcery (optional): refused on the PR's diff size (>150,000 characters); recorded, not gating.

## Reviewers

- **coderabbit (required, quota-limited, review_complete_after_handling)** — triggered `@coderabbitai review` at
  22:22Z; refused on its free-review quota (22:24Z). Waited the 90 minutes and re-triggered at 23:55Z — refused again
  (23:55:44Z); waited 90 minutes and posted the escalated `@coderabbitai full review` at 03:12Z, which produced a
  review of `84e225a3` (10 findings, all handled). After the base merge it reviewed `ae90badf` (13 findings, all
  handled). Its latest marker names `coveredCommitId: ae90badf`; the later head `5d134790` is covered by the
  `review_complete_after_handling` rule (every finding handled; the last head changed only review-driven fixes), so no
  re-trigger was posted for it.
- **sourcery (optional)** — triggered at 22:22Z; refused on the diff-size limit; not re-triggered (optional, and the
  same limit applies).

## Operator questions

None asked. (The one operator decision in the spec — the `build_systems` array — was taken on 2026-10-29 and is
recorded in the spec's Standing Constraints, so no question was left.)

## Rule check

Guard: none on this harness (unenforced). The guard log `.plan/temp/guard.log` does not exist because nothing was
enforced; the check below is the run's own account.

- Shell slips, both recorded: one call chained `python3 .plan/execute-tool.py 2>/dev/null;` before a legitimate `ci`
  call (a stray no-op with a `;`), and one duplicate `ci pr prepare-comment` line was issued through a malformed
  command that still produced the prepared slot. Neither read or wrote a repository file.
- One write path was mistyped once (`pr-thread-reply` slot prepared after a `resolve-thread`, a harmless extra
  prepare); no body was lost and every reply carried its commit.
- No build was backgrounded; every build ran through the executor's `build` commands from the main checkout against
  the worktree; no `gh`/`glab`, no direct wrapper, no `sleep`.
- Files were read with the file tools except the two `git -C` diffs and the CI logs, which the lane's CI verb returned.
- No `git stash`, `restore`, `checkout --`, `rebase` or forced push; `main` was never moved by hand; the base merge used
  the sanctioned merge commit with the trailer.
- Every commit ends with `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; the PR body carries no footer.
- The executor-skew verdict was `match`; the spec read was the ledger worktree copy (no `spec_differ` marker);
  recorded here because a silent read of the older copy is the failure the default exists to remove.
- Surface: three files the spec's Expected Surface does not name are touched — `02-merge-algorithms.adoc` and
  `03-module-discovery.adoc` (both lost their reference to the deleted invariant 2) and
  `DerivedFactsCodecTest.java` (its module-record fixture follows the schema change). Recorded as expected under R19.
- New classes beyond the spec's names, reported as surface additions: `DomainDescriptor`, `DomainDescriptorValidator`,
  `DomainDescriptors`, `DomainDescriptorRefusal`, `DescriptorReader`, `ProfileSkills`, `WhenPredicate`,
  `ApplicabilityRule`, `TechniquePrecondition`, `ArchGateEngine`, `ArchGateDeclaration`, `PathClaim`,
  `ActivatableProfile`, `DomainCatalog`, `GlobPattern`.

## Build server

Setup preflight: `down` (`unreachable`), project registered. Every build resolved `in_process_fallback` (mechanism
`in_process_fallback`, reason `unreachable`): 3 `test-compile`, 4 targeted `test`, 7 `verify -Ppre-commit`, 5 `verify`,
1 `verify -Pcoverage`, 1 `verify -Pintegration-tests`. No build fell back from a daemon start and no launch fault
needed a retry. No `killed` job. `runtime_stamp_reason` was not carried by resolve.

## Residue

1. The build-system vocabulary is stated twice (`DomainDescriptorValidator.BUILD_SYSTEMS` and the discovery schema
   enum); the two tests that compare them are the synchronization point. Deriving the Java set from the schema at run
   time was rejected (a runtime validator reading its own resource).
2. The additive-chain validation exists twice (`DomainDescriptors` with `DomainDescriptorRefusal`,
   `DomainCatalog` with `IllegalArgumentException`); both are documented and tested, kept as defence in depth.
3. `DomainCatalog.applies` returns the union of the chain's rule ids and profiles; documented, not pinned by a test.
4. No test proves the validator's deliberately stricter rules against the schema (duplicate `edge_resolvers`/
   `domain_verbs`, array caps).
5. The `plan-marshall-mcp` test that every shipped descriptor validates against the closed schema is owed after this
   `SNAPSHOT` deploy; the shipped descriptors are content of that repository.
6. Owed to the milestone exit: none in `plan-marshall-documentation` — PM-EXT-1 already states "a member of the module's
   build systems", which the decided array satisfies.
