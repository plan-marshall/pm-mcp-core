envelope_version=1
sender_type=plan
sender_id=rb-ar-03-documentation-domain-verbs
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-16T00:06:13Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-03-documentation-domain-verbs
epic=pm-mcp-core-architecture
pr=#985
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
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

Guard: none on this harness (unenforced).

Standing rules: s4 (2026-12-14), R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20.

# Landing Report: PLAN-AR-03

## 1. Deliverables

- **D1 — `asciidoc.verify-links` — met.** Done-when: four defect classes reported with file, line, severity and rule; clean control; external URL never opened. Test: `AsciidocLinkCheckerTest`. Order: `test-first`. Failing run: branch base `c49620c4c` (no checker), log `/Users/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-15-181014.log`; passed at `116598ec` (log `maven-2026-12-15-181347.log`). Commit: `116598ec`; later hardened in `425124d0`/`6d1c3e0a` (attribute expansion, bare local ids, imagesdir, angle refs, invalid target syntax, cross-document refs, delimiter/attribute state). Evidence order and test names are in PR #985's **Test evidence** section.
- **D2 — `asciidoc.format` — met.** Done-when: each of the four rules reports its changed lines with `format.<rule>`, clean file unchanged, `check` returns findings and no formatted text. Test: `AsciidocFormatterTest`. Order: `test-first`. Failing run: `116598ec`, log `maven-2026-12-15-181927.log`; passed at `6854bcb1` (log `maven-2026-12-15-182045.log`). Commit: `6854bcb1`; hardened in `425124d0`/`6d1c3e0a` (CRLF, newline-only/whitespace-only, complete tab prefix, repeated list markers, exact delimiter length, shared block delimiter rules). Evidence order in PR #985 **Test evidence**.
- **D3 — `asciidoc.validate` parts and documentation — met.** Done-when: four diagnostic forms with file/line/severity, `failed_unparsed`, `capability_missing` naming the command while compiled verbs still report, vector starts with enrolled interpreter, clean control. Tests: `AsciidoctorInvocationTest`, `AsciidoctorDiagnosticsTest`. Order: `test-first`. Failing run: `6854bcb1`, log `maven-2026-12-15-182503.log`; passed at `b3710f98` (log `maven-2026-12-15-182615.log`). Commit: `b3710f98`; diagnostics parsing hardened in `425124d0`/`6d1c3e0a`. Guide, ADR `core-domain/006`, condensed spec section, deleted `PM-WATCH-EXT-37`, Traceability rows and package task file are included. Evidence order in PR #985 **Test evidence**.
- **D4 — narrowing/bounded-read/false docs — met.** Done-when (a) mixed deliverables keep both domains with deliverable evidence rows; (b) non-over-provisioned evidence clause pinned; (c) bounded read test fails under `readAllBytes()`; (d) Javadoc/ADR/guide/Decisions corrected. Tests: `DomainNarrowingTest`, `DomainOverridesReaderTest`. Order: `mutation-after`. Test-first failing run log `maven-2026-12-15-183128.log`; mutations: clause deletion log `maven-2026-12-15-183624.log`, `readAllBytes()` log `maven-2026-12-15-183748.log`; passed at `a14d7f15` (log `maven-2026-12-15-184003.log`). Commit: `a14d7f15`. Evidence order in PR #985 **Test evidence**.
- **D5 — resolver bounds/sanitiser/reported/slug — met.** Done-when (a)-(f): `BoundedDocumentRead` 1 MiB strict UTF-8 read; `NOT_RUN`/`ABSENT` for non-directory root and missing/escaping documentation directory (added in `36b4ddb2`); `DiagnosticText` sanitiser applied to resolver notes/diagnostics; underscore slug preserved with underscore-free form; root module does not capture undiscovered bundle; `DiscoveryJobOutput.reported` and qualified-key-only context with empty builder defaults. Tests: `DiagnosticTextTest`, `BoundedDocumentReadTest`, `CrossRefResolversTest`, `LspAndProjectScriptResolversTest`, `BuildSystemEdgeResolversTest`, `DiscoveryJobOutputTest`. Order: `test-first`. Failing run: `a14d7f15`, log `maven-2026-12-15-184757.log`; passed at `ebd71298` (log `maven-2026-12-15-185129.log`); round-1 gaps closed in `36b4ddb2`. Commit: `ebd71298`. Evidence order in PR #985 **Test evidence**.
- **D6 — spec/ADRs/tests truthful and fail-capable — met.** Done-when (a)-(d): full merge rules restored (`drive letter`, `Deliberate hardening` in `02-merge-algorithms.adoc`); false claims corrected; ADRs `core-architecture/004-006` added and ADR `002` names the unchecked failure; component-reference fixtures, full coherence table and non-empty filter guards pinned. Order: `mutation-after`. Mutation runs: `droppedAnchorTargets` deletion log `maven-2026-12-15-190410.log`; coherence clause deletion log `maven-2026-12-15-190513.log`; unknown-module note mutation log `maven-2026-12-15-190759.log`; base greps absent at `c49620c4c` and present after `a2beb5c7`; passed at `a2beb5c7` (log `maven-2026-12-15-185934.log`). Commit: `a2beb5c7`. Evidence order in PR #985 **Test evidence**.
- **Per-head test runs:** targeted tests passed at `116598ec`, `6854bcb1`, `b3710f98`, `a14d7f15`, `ebd71298`, `a2beb5c7`, `36b4ddb2`, `1e3cd0d4`; full `verify` green at `da1c3602` (log `maven-2026-12-15-193644.log`), `88dc1dc1` (`maven-2026-12-15-202950.log`), `ada2c9a7` (`maven-2026-12-15-211132.log`), `d11693a0` (`maven-2026-12-15-215958.log`), `6d1c3e0a` (`maven-2026-12-15-231603.log`) and after merging `origin/main` at `c601435ca` (`maven-2026-12-15-233012.log`, 18572 tests, 0 failures). The pushed head `425124d0` failed CI `GeneratedBuilderContractTest` (a new private record without builder exception); fixed in `1e3cd0d4`, after which CI was green on every head. CI green on final head `c601435ca` (build 25/27, integration tests, Sonar).

## 2. Personas and skills

- **D1/D2:** declared `Persona: implementer`; skills `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing` loaded.
- **D3/D4:** declared `Persona: implementer`; skills as above plus `pm-documents:ref-asciidoc` for D3/D4 documentation.
- **D5:** declared `Persona: implementer`; skills `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` loaded.
- **D6:** declared `Persona: implementer`; skills `java-core`, `javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc` loaded.
- Self-review and PR-comment triage: `plan-marshall-persona-code-reviewer` loaded and applied. No domain skill was added for surface drift: `skills added: none`; no deliverable declared `Skills: none`. Deviation: the `persona-implementer`/`persona-documenter` shell skills were not separately loaded; the task's concrete coding/documentation skills were loaded and applied.

## 3. Hypotheses (Claim Labels)

- Verb table/`pm-operator project add`: **confirmed** — `doc/specification/domain-extensions/01-four-axis-architecture.adoc` § Documentation Domain Verbs (now condensed at lines 111-131; verbs and enrolment command hold).
- `ProjectEnrolment` knows `ASCIIDOCTOR`: **confirmed** — `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java:222`; `AsciiDocValidator` holds only its six listed rules (`.../spi/validation/AsciiDocValidator.java:34-49`).
- No checker/formatter/capability_missing before this plan; `PathConfinement.confine`: **confirmed** — `PathConfinement.java:84`; no prior implementation in `pm-*/src/main` at `c49620c4c`.
- `core.domain` has no verb implementation; `ContentViolation`/`Finding` shapes exist: **confirmed** — `core/spi/validation/ContentViolation.java:23`, `core/findings/Finding.java:81`.
- Package `de.planmarshall.core.domain.documentation`, no process in `pm-core`, no AsciidoctorJ: **confirmed** — new package has no process API; `SubprocessJobRunner` is in `pm-runtime`; no AsciidoctorJ dependency.
- Closed `DocumentVerbOutcome` with `capability_missing`/`failed_unparsed`; `DocumentFinding` five members: **confirmed** — `DocumentVerbOutcome.java`, `DocumentFinding.java`; `Finding` has no rule member.

## 4. Findings

- **Self-review round 1:** 10 findings (F1 root-not-directory/missing-doc-dir `RAN`; F2 sanitiser bypasses; F3 cross-document `<<>>` skipped; F4-F10 minor doc/test gaps) — all fixed in `36b4ddb2`; round 2 found 2 new minor findings (N1 formatter trailing blank line number; N2 `CrossRefDocuments` Javadoc absent contract) — fixed in `88dc1dc1`; round 3: no open findings.
- **CI/Sonar:** first head `88dc1dc1` failed Sonar gate with 29 new issues — fixed in `ada2c9a7` (28 issues) and `d11693a0` (remaining `S3776`); second-round 5 Sonar issues fixed in `6d1c3e0a`; final head Sonar open issues 0, quality gate OK.
- **CodeRabbit inline findings (handler: coderabbit):**
  - `AsciidocLinkChecker` line 122 attribute expansion — fixed `425124d0` (`AsciidocLinkCheckerTest.attributesLocalIdsAndImagesDirectory`), thread replied and resolved.
  - `AsciidocLinkChecker` line 132 bare local xref — fixed `425124d0`, thread replied and resolved.
  - `AsciidocLinkChecker` line 197 `imagesdir` — fixed `425124d0`, thread replied and resolved.
  - Round-2 inline minors (7): whitespace-only input, intrinsic built-ins, labeled shorthand local IDs, natural section-title refs, diagnostics filename with spaces, generated image payload, `@Nullable expectedLine` — fixed `6d1c3e0a`, each thread replied and resolved.
- **CodeRabbit review-body additional comments:** all substantive correctness items fixed in `425124d0`/`6d1c3e0a` (exact delimiter length, attribute unset state, includes inside listing blocks, invalid target syntax, absolute source path, no pre-confinement normalization, comment-line anchor exclusion, newline-only/CRLF/tabs/repeated markers, unlocated diagnostics, located-before-fallback, nullability, failure-note bound, ADR links, `reported` wording, coherence-table derivation, EasyMock stream double, intrinsic attributes). Remaining low-value/residue minors: not every test-data generation suggestion (CrossRefResolversTest/BoundedDocumentReadTest arbitrary bodies), `WorkspaceDiscoveryContext` canonical constructor nullness Javadoc, `GeneratedBuilderContractTest` registry derivation, long-line regex quadratic scanning, and the dropped-component-edge note/scope item were left for residual cleanup; review-gate reported body findings 0/0 and all inline threads were resolved.

## 5. Reviewers

- **coderabbit (required, quota_limited, review_complete_after_handling):** triggered at 20:48Z; rate-limit refusal (next included 42 min); auto-review on later pushes reviewed `d11693a0` (3 inline major + nitpick + 31 additional) and `1e3cd0d4` (7 inline minor); all findings handled/resolved; rate-limited again at `6d1c3e0a` (rate-limit notice only); qualifying review on record (`1e3cd0d4`, `kind=reviewed`); final review-gate `merge_allowed: true` with `required-reviewer coderabbit` and 0 unresolved threads; no re-trigger posted after `review_complete_after_handling` review on record.
- **sourcery (optional):** triggered at 20:48Z; refused twice with the 150,000-diff-character limit; not gating.

## 6. Operator questions

- None asked. No free-text operator messages or model switches during the run.

## 7. Rule check

- Guard: `none` on this harness (unenforced); no guard refusals recorded.
- `executor-skew`: `match` (executor `0.1.2266`, lane `0.1.2266`).
- Spec read: `spec_source: ledger_worktree`, `spec_differ: true` (main checkout copy at start had 4 deliverables; ledger copy read had 6 and is authoritative; main was later updated by the base merge).
- Deviations recorded by the run itself: one `git grep` shell call (used to locate `isBlockDelimiter`; no other shell file listing/read commands); reviewed PR review/comment JSON also fetched from the public GitHub API because the provider output was truncated in the tool view; `pgrep`/`date` used for diagnostics; no temp writes outside `.plan/temp/`, no edits outside the worktree, no edits to `.plan/orchestrator/`.
- No stashes, restores, rebases, forced pushes, or direct CI CLI calls. No restarts, no killed sub-agents, no re-dispatches of the self-review sub-agent.

## 8. Build server

- Setup preflight: `disabled` — project not registered, no daemon probe.
- Local build invocations: 37 recorded build commands, all `in_process_fallback` (`requested=auto`, `resolved=in_process`, reason `disabled`); 0 `daemon_longpoll`; no degraded route beyond the disabled server, no launch-fault retry; no `killed` jobs. All builds were run through the resolved Maven build command against the worktree (with targeted `-Dtest` for iteration, full `verify` for gates). CI independently ran Maven Build green.
- `runtime_stamp_reason` was not present in resolve; `plugin_version` is `unknown` (resolve returned unknown).

## 9. Residue

- Low-value CodeRabbit minors listed in section 4 remain open as residue (test-data generation for a few arbitrary fixture bodies, `WorkspaceDiscoveryContext` canonical constructor nullness Javadoc, registry-derivation suggestion, regex quadratic performance, dropped-component-edge note scope).
- Owed outside to `plan-marshall/plan-marshall-mcp`: primitive registration of the three verbs, the confined job that writes the plan worktree for `asciidoc.format`, the job run of `asciidoc.validate`, and the documentation review role/vocabulary skills.
