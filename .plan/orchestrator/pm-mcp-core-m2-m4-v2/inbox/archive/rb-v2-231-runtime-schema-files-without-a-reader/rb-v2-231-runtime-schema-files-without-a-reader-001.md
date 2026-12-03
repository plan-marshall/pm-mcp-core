envelope_version=1
sender_type=plan
sender_id=rb-v2-231-runtime-schema-files-without-a-reader
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-03T14:40:34Z
revision=1
amended=2026-12-03T14:41:41Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-231-runtime-schema-files-without-a-reader
epic=pm-mcp-core-m2-m4-v2
pr=#716
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=0.1.2228
executor_version=0.1.2228
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: r7, R02, R05, R06, R07, R08, R10, R11, R13, R18, R19, R20 (read in full at session start from `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`).

## Deliverables

**D1 — the structural test and the deviation pin** (`0ef0c656`, recipe rewrite `87ee3d25`, self-review fixes `78c98cb4`/`3a98d7d5`/`c3e957c7`)

- "neither test class exists at `e58c761a`" — met; both classes are additions in `0ef0c656`.
- "the first run of the completeness check with an empty table fails and names the nine files … and holds after the table lists them" — met, **test-first**: at `0212b36d` with an empty table, `tableCoversEveryUnreadFile` failed and its expected set named all nine files; output identifier `pm-runtime/target/surefire-reports/TEST-de.planmarshall.runtime.testing.UnreadRuntimeSchemaFilesTest.xml` (lines 100/102) and build log `0f490044dfaa4fdbb1d49fd6b84af786.log`; green at `0ef0c656` (65 tests).
- "the 14-file listing minus `TESTED` equals the nine table keys and no table file name occurs in another test class (holds at `e58c761a`)" — met at `e58c761a`, with one **stated deviation**: `credential-file.schema.json` is one of the nine and is named by the pin that D1(b) requires, so the in-tree guard allows exactly two classes by `src/test/java`-relative path (this test and `CredentialFileSchemaDeviationTest`) and says so in its Javadoc. At `e58c761a` no test class named any of the nine (verified before the pin existed). The spec's two clauses pull against each other; the wording is the orchestrator's to correct.
- "each matched control reports its broken document; the credential control an empty difference" — met; `matchedControlReportsBrokenDocuments` (duplicate member, undeclared required, dangling ref, resolving ref, empty pointer token, `const: 2`, `const: 1.5`, broken id, valid id, open object) and `matchedControlReportsNoDifference`.
- "the pin asserts the five required members and `value`" — met; `NOT_YET_WRITTEN` = `credential_key, url, auth_type, written_at, verified_at`, `UNDECLARED_IN_SCHEMA` = `value`, written members read from a `FileSecretStore.put` file in a `@TempDir`.

**D2 — the decision on record** (`195e458e`, revised `78c98cb4`)

- "ADR 018 names `UnreadRuntimeSchemaFilesTest`; the guide names the pin" — met; ADR 018 Consequences and `runtime-credentials.adoc` (FileSecretStore paragraph, Testing list).
- "the landing names the leads of 2(c) with their lines and the answer to the question" — met; see Findings and Operator questions.
- "`verify -Ppre-commit` (rewrites reviewed; those of a file that is not this plan's not shipped) and `test -pl pm-runtime -am` green" — met; `verify` green at `195e458e`, `87ee3d25`, `3a98d7d5`, `c3e957c7` and the merge head `09dd200c`; `verify -Ppre-commit` green at `195e458e`, its rewrite touched only the two new test classes and is `87ee3d25`; iteration used targeted `-Dtest` runs of the same build seam.
- "the open Sonar issues of the pull request are fixed or dismissed with a reason" — met; 0 open new-code issues at `c3e957c7` and at `09dd200c`, gate passed, no dismissal needed.

Per-head test runs: all module tests (the whole reactor's) ran inside `verify` at `195e458e`, `87ee3d25`, `3a98d7d5`, `c3e957c7`, `09dd200c`; targeted runs of the two new classes at `0ef0c656` and `c3e957c7`.

## Personas and skills

- D1: persona `module-tester`; skills `pm-dev-java:junit-core`, `pm-dev-java:java-core`, `pm-dev-java-cui:cui-testing` (read as standards).
- D2: persona `documenter`; skills `pm-documents:ref-asciidoc`, `pm-documents:ref-documentation` (read as standards).
- Self-review rounds: persona `code-reviewer` (dispatched sub-agent, three rounds).
- skills added: none; reason: the surface stayed the four declared paths.

## Hypotheses

- "the writer of `runtime.json` is `SocketBinding.writeRecord` and its reader `RuntimeRecord`" — **confirmed**: `plan-marshall-mcp` `pm-mcp-server/.../runtime/SocketBinding.java:91` (writes `pid`, `start_instant`, `version`, `listener`, `socket_path`, `started_at`) and `pm-mcp-clients` `pm-api/.../runtime/RuntimeRecord.java:35` (reads `pid`, `start_instant`, `version`). Read at the local checkouts (`a4b5aaf`, `bac0222a2`), not at their `origin/main`, as the spec directs.
- "the roadmap owners are `roadmap.adoc:438`, `:443`, `:763`" — **confirmed** at `plan-marshall-documentation` `origin/main` `6661b0d` (the local checkout lagged at `37bbf57`; fetched and read at `origin/main`): `:438` the credential provider with the `pm-operator credentials` verbs, `:443` the `project_script` job type, `:763` the device store.
- "no writer of `upgrade`, `login-environment`, `host-tools`, `web-devices` or `install-records` exists in the assembly" — **confirmed**: no match in `plan-marshall-mcp`; `pm-mcp-clients` reads `install-records.json` read-only (`pm-operator/DirectFileAccess.java:56`) and writes none of the five. The table says `none yet` for four of them and `PLAN-V2-146` for `login-environment`.

## Findings

**Self-review (3 rounds, persona-code-reviewer, `clear` after round 3).** Round 1: M1 the UNREAD-name guard vs the pin (reported, documented carve-out, the spec's own clause tension); M2 hard-coded 14 (`78c98cb4`); M3 ADR wording on what the pin does when the verbs land (`78c98cb4`); M4 the rejected alternative missing (`78c98cb4`); M5 no positive control for `$ref` resolution (`78c98cb4`); M6 cross-repository facts to cite here (`closed by this report`); N1 the parse diagnostic losing its cause (`78c98cb4`); N3 the naming allowance keyed by simple file name (`78c98cb4`); N4 the guide's ambiguity (`78c98cb4`); N2 the spec-required credential control is a tautology by design (no change). Round 2 residual: display name/message overstated (`3a98d7d5`). Round 3: `open: none`.

**CI:** green at `3a98d7d5`, `c3e957c7` and `09dd200c` (Maven Build, Integration Tests, SonarCloud, Dependency Review).

**Pull-request comments:**

- `finding: coderabbit inline inline-1 — c3e957c7` (id validated as an `https` URI, not a prefix) — fixed, replied, thread resolved.
- `finding: coderabbit inline inline-2 — c3e957c7` (`format_version.const` compared as a whole number) — fixed, replied, thread resolved.
- `finding: coderabbit inline inline-3 — c3e957c7` (JSON Pointer keeps its trailing empty token) — fixed, replied, thread resolved.
- `review_body_findings_total=0` for the CodeRabbit body and the Sourcery "Approved" body; the two rate-limit notices are no finding.

**Leads reported, not edited (D2c):** `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc:135`, `:144` and `:154` say the project-script schema files lie beside a project-script codec of `de.planmarshall.runtime.job` that does not exist (`JobRequest.ProjectScriptCall` carries a generic value; no production class reads a schema file); `doc/specification/store-schemas/12-machine-stores.adoc:193` and `:203` say `runtime.json`/`upgrade.json` lie beside the runtime lifecycle that writes them, while the writer of `runtime.json` is the assembly's `SocketBinding` and the writer of `upgrade.json` is unconfirmed. The specification is the operator's to change.

**Carried items, outcomes:** the "Owed outside this plan" note (writers of `upgrade`, `login-environment`, `host-tools`, `web-devices`, `install-records` in the assembly) — carried as reported, no plan created (not this plan's work); the comments naming "the work package `runtime-schema-validation`" — left with PLAN-V2-217 D5(a); `ProjectScriptInputSchemaParityTest` and `FileSecretStore` — untouched, as the spec's *Not this plan's work* requires. The refine question's option (A) was adopted; option (B) is recorded as rejected in ADR 018 Alternatives Considered.

## Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling`): refused on quota at `2026-12-03T11:21:14Z` ("next included review available in 15 minutes"); the lane waited 90 minutes with `ci pr wait-for-comments` (7 × ~566 s) and re-triggered at `12:56Z`; **reviewed `3a98d7d5` at `13:02:55Z`** (marker `sourceCommitId=coveredCommitId=3a98d7d5…, kind=reviewed`, merge risk low) with three minor inline findings, all handled in `c3e957c7` and all threads resolved. A later head was not put to it: the `review_complete_after_handling` exemption applies (qualifying review on record, every finding handled), so no re-trigger was posted. Its second rate-limit notice (51-minute wait, `13:04Z`) is a refusal, not a review.
- **sourcery** (optional, quota-limited): refused on quota at `11:21:31Z` (hard quota, 1 day 6 hours); the optional reviewer's check passed on every head, and it posted **"Sourcery assessment — Approved." at `c3e957c7`** (`13:05:06Z`); re-triggered once after the merge head (`13:41Z`), no gate.

## Operator questions

1. Executor skew (executor `0.1.2216` < lane `0.1.2228`): options "regenerate executor, then run" / "stop as blocked"; the operator answered **"is regenerated"**; the re-run of `executor-skew` answered `match` at `0.1.2228`.
2. Refine (R07, one question, asked once): where a schema whose codec lies outside this repository belongs (`start/runtime.schema.json`); options (A) keep it here with a codec-elsewhere clause (recommended, 70 % at staging) / (B) move or retire it; the operator selected **(A)**. Free text: none.

## Rule check

- `guard: none` on this harness (unenforced) — nothing was enforced, so nothing is claimed as kept by a guard.
- `executor-skew`: `match` at `0.1.2228` before `resolve`; recorded here (an answered verdict, no question asked the second time). **The installed lane text moved to `0.1.2235` while this run was in progress** (a sync during the run), so a fresh `executor-skew` after the merge answers `skew` against `0.1.2235`; the next run must regenerate the executor. The version recorded above is the one this run executed.
- `spec_source`: `ledger_worktree`, with **no** `spec_differ` marker.
- Shell rule, breaks by this run: two directory listings with shell `ls` (`.plan/orchestrator/`, `.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/`), one `wc -l` over the schema files, and one command issued with `|| true` and a redirect (`sonar-facts-placeholder`, a non-existent notation, no effect on any file). Every other file read and search went through the file tools; no `cat`/`grep`/`find`/`head`/`sed` was used on files.
- Reads outside the repository root: the three sibling checkouts of the spec's hypotheses (`plan-marshall-mcp`, `pm-mcp-clients`, `plan-marshall-documentation`) and, in `plan-marshall-documentation`, `git show origin/main:doc/roadmap.adoc` because its checkout lagged — all instructed by the spec; no credential file, config directory or environment dump was read.
- Every build went through the resolved build seam with the default routing; the targeted iteration runs used the same seam with `-Dtest` (the spec's own allowance). No `javac`, no direct Maven, no `gh`/`glab`.

## Build server

- Setup preflight: `ready` (registered, version 1).
- Builds: **10, all `daemon_longpoll`** (targeted `package -pl pm-runtime -am -Dtest=…` ×4, `verify` ×5, `verify -Ppre-commit` ×1); `in_process_fallback` 0; degraded 0; launch-fault retries 0; `killed` jobs 0. Longest queue wait: 1119 s (build `81822250909f45b895a83adff0f0bbf9`), then 928 s (build `1b166001deaf432aa9396a035479d309`).
- `runtime_stamp_reason`: none reported by `resolve`, yet the runtime-info seam answered `plugin_version: unknown`; the bundle version in the facts is therefore read from the lane text's own version (`executor-skew`), which is the version this run executed.

## Residue

- **Reported, not fixed (outside the spec):** the assembly's `SocketBinding.writeRecord` writes `runtime.json` without `format_version`, while `runtime.schema.json` requires it and its only reader ignores it — the same class of deviation the credential file has, but not this plan's deliverable and not in its surface. A later plan that owns the record should decide it.
- The spec's "no `UNREAD` name in another test class" clause cannot hold once the pin that D1(b) requires exists; the ADR and the test Javadoc record the carve-out. The wording is the orchestrator's to correct.
- The five specification lines named in Findings stay as leads for the operator.
- `total_tokens` is `unknown`: this harness measured no token total, so the landing-check reports that one fact as missing by design (a verdict, not a fault). Every other required fact is supplied.
- The lane left one useless command in its own audit trail (see Rule check); no file was touched by it.
