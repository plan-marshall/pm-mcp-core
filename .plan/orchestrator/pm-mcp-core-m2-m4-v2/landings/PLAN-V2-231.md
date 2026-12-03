# Landing Analysis: PLAN-V2-231 — Runtime schema files without a reader: the completeness test, the credential deviation pin and the decision on record

epic: pm-mcp-core-m2-m4-v2
workstream: WS-12
pr: #716 (merge commit `a518d93778616109540de4ef331156da0f8cb8c5`, 2026-12-03)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, fifth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-231-runtime-schema-files-without-a-reader-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens` unknown), folded into the standing recurrence.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the structural test and the deviation pin | shipped-as-modified (the spec's two clauses contradict; a disclosed two-path exemption resolves them) | `UnreadRuntimeSchemaFilesTest.java:62-67,92-115,193-200,433-440` (14 schema files under `pm-runtime/src/main/resources`, 5 `TESTED`, 9 in the table, the shipped names read by `Files.walk`, set equality in both directions); the matched controls `:229-285`; `CredentialFileSchemaDeviationTest.java:55-90` pins the five required members not yet written and `value` written but undeclared against `FileSecretStore.json()` (`:222-224`) and `credential-file.schema.json:6` |
| D2 — the decision on record | shipped-as-specified | ADR `018-placement-of-schema-files-without-a-codec-of-their-own.adoc` (Consequences `:103-119`, the rejected alternative), `pm-runtime/doc/developer/runtime-credentials.adoc` (FileSecretStore paragraph, Testing list), `doc/adr/README.adoc:45`; the leads of D2(c) are named with their lines |

Files outside the Expected Surface: `doc/adr/README.adoc` (the index line D2(a) requires; the spec lists it as "Not surface (R19)", so the lane's "the surface stayed the four declared paths" is not borne out: the diff has five files).

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), and the orchestrator re-read the decisive points at their lines (`UnreadRuntimeSchemaFilesTest.java:441-458,69-73`, the 14 schema files by `git ls-tree`, `CredentialFileSchemaDeviationTest` annotations, `FileSecretStore.java:23-24,56`, ADR 018 `:103-106`). By reading: no build, no test run, no write.

- **Dispatch:** one read-only leaf per landing — reason: a 462-line structural test with ten matched controls and a pin against production had to be read against its schema files and its ADR.
- **Verdict:** layer 1 findings (1 contradiction in the spec); layer 2 findings (unborne claims, one unreadable run); layer 3 findings (minor only; no test that cannot fail).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | D1(a)'s "no unread name in another test class" contradicts D1(b)'s pin, which names `credential-file.schema.json`, one of the nine; the Done-when "holds at `e58c761a`" is true only because the pin does not exist yet | checked | confirms | spec D1(a), D1(b) |
| L1-2 | The spec lists `doc/adr/README.adoc` under "Not surface (R19)" while D2(a) requires the index line: the four-versus-five mismatch comes from the spec | checked | confirms | spec Expected Surface |
| L1-3 | The premises hold: schema `:6-7`, `:38`; `FileSecretStore.java:222-224`; the `include` lines of the nine in `store-schemas/12-machine-stores.adoc` and `domain-extensions/05-recipes-and-extension-points.adoc` | checked | confirms | as cited |

**Layer 1 verdict:** findings — 2 (minor)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | the table, the directory walk and the path-keyed exemption (`:74-76,446-448`, keyed by the relative path, not the simple name) | `tableCoversEveryUnreadFile` fails for an added or removed file; each of the ten matched-control rows triggers for the stated reason (duplicate member `SchemaResource.parse:147`, `const: 2` and `1.5` by `doubleValue() != 1.0` `:341`, the trailing token by `split('/', -1)` `:410`) | "the surface stayed the four declared paths": five files; "65 tests": reading gives 59 for the structural class and 62 with the pin, a run settles it | checked (refutes two narrative claims) |
| D1 test-first | the empty-table run | not shown by reading | the empty-table run and its job log are not in the repository | not_shown_by_reading |
| D2 | ADR, guide, README line | none (documents) | the ADR sentence "a schema file nothing reads cannot go unlisted" is stronger than the test (see L3-1) and the ADR's Source section names no plan or pull request | checked |
| Leads D2(c) | `domain-extensions/05-recipes-and-extension-points.adoc:135,144,154`; `store-schemas/12-machine-stores.adoc:193,203` (and `:213`, same shape, not reported) | none | the lead on the project-script codec is right for the payload codec (no class reads or writes `project-script-input/output`, `log-parser-facts`), but `JobRequest.ProjectScriptCall` (`JobRequest.java:134`) shows the job-request half exists, so "the job type is not built" is too strong; the lead on `runtime.json` holds (only deletions in this tree), the writer of `upgrade.json` is not visible here | checked |

**Layer 2 verdict:** findings — 3 (narrative claims and ADR wording); the assembly-side claims (`SocketBinding.writeRecord` omitting `format_version`, `RuntimeRecord`) are not readable in this repository (not shown by reading)

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `UnreadRuntimeSchemaFilesTest.java:441-457,69-73` | the guard is a `String.contains` over `.java` files below `src/test/java`: a name built in pieces, kept in `src/test/resources` or a text block outside `.java`, or in one of the two exempt classes | a reader slips past, the file stays in the table, no failure; the Javadoc "a later parity test still moves its file out of the table" and "Both are no reader" are stronger than the guard and the code (the pin loads the schema and reads `required` and `properties`) | minor |
| L3-2 | `:243-244,315,320-324,344-346` | the only failing id is `https://cuioss.de/a b` (fails on the space) and the valid id is https | dropping the `https` scheme test or the host test survives; the `#/required` branch of the format-version rule is never exercised (both `const` documents list `required`); an absent `$id` is untested | minor |
| L3-3 | `CredentialFileSchemaDeviationTest.java:41,86-90` | `FileSecretStore.put` uses `PosixFilePermissions` (`FileSecretStore.java:56`) and the pin has no `@EnabledOnOs` | on Windows it throws instead of skipping; CLAUDE.md requires `@EnabledOnOs` for OS-specific behaviour (the neighbour `FileSecretStoreTest` has none either); the file name is rebuilt (`key + ".json"`) instead of calling the package-private `FileSecretStore.path` | minor |
| L3-4 | `:355-373`, `:184` | the `required` rule inherits every ancestor's `properties`; `idsAreUnique` skips a file with no `$id` | spec-conformant ("an enclosing schema object") but looser than the applicators need; the five tested files' ids are checked for uniqueness only when present | info |

**Layer 3 not shown by reading:** whether surefire runs these classes in parallel; the empty-table run; the assembly's `SocketBinding` and the client's `RuntimeRecord`; the locale draw `toLowerCase()` of the pin under a Turkish default locale (unlikely on CI).

**Layer 3 verdict:** findings — 4 (2 minor, 1 minor, 1 info); no blocker, no test that cannot fail

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | counted 29 to 50; no scanner run |
| CLAUDE.md § Code Standards | generators; literals only where the contract; no `Random`/`UUID` | conforms | the pin draws key and secret; the control documents are fixtures named by the display name "matched control" |
| CLAUDE.md § Code Standards | OS-specific behaviour with `@EnabledOnOs` | deviates | L3-3 |
| CLAUDE.md § Code Standards | no hand-written fakes beyond ADR 026; JUnit 5 only; no AAA phase comments | conforms | none added |
| Javadoc accuracy | no sentence stronger than the code | deviates | L3-1 and the ADR sentence |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none); `plugin_version` is `0.1.2228` (the lane's own).
- Duration: the lane waited 90 minutes on CodeRabbit quota (refused 11:21Z, reviewed 13:02Z) and up to 1119 s on the build directory.
- Anomalies: the installed lane text moved to 0.1.2235 during the run, so a fresh `executor-skew` answers `skew`; the next run must regenerate the executor.

## Routing and Merge Behavior

- Review: `coderabbit` reviewed `3a98d7d5` (three minor findings, all fixed in `c3e957c7`, threads resolved), `sourcery` approved. Re-read: `runbook_lane review-gate --pr-number 716` answers `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, equal to the landing's numbers.
- CI/merge: merged through the merge queue as `a518d937` (`pr view` `state: merged`).
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=716` (issues 0, hotspots 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `716`; `landing` `landings/PLAN-V2-231.md`; `plan_marshall_plan_id` `v2-231-runtime-schema-files-without-a-reader`
- [x] epic.md narrative reconciled
- [x] the minor findings and the lane's residue added to PLAN-V2-250 as deliverable 5 (no new plan: the existing staged test-residue plan fits)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- The guard, the matched control, the `@EnabledOnOs`, the stronger-than-code sentences and the lane's counts: PLAN-V2-250, deliverable 5.
- `SocketBinding.writeRecord` writes `runtime.json` without `format_version` while `runtime.schema.json:6` requires it (the lane's reading of the assembly; owner-register: the assembly): the owner of the record decides it; and the five specification lines the lane left as leads are the operator's.
