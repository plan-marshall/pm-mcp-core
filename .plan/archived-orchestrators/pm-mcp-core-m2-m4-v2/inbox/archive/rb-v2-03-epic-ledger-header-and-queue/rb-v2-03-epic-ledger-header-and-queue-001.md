envelope_version=1
sender_type=plan
sender_id=rb-v2-03-epic-ledger-header-and-queue
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-10T20:20:06Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-03-epic-ledger-header-and-queue
epic=pm-mcp-core-m2-m4-v2
pr=#847
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-03 — the epic ledger's header half

Standing rules: **r9 (2026-12-08)**, the file's revision (the spec's First Instruction names r4; the file is later and governs). Rules applied: R01–R14, R17–R20. PR #847, merge commit `d9f4aa11a6019322a8e86be116151e3aa5901ada` (merge-queue run 48636881894, success). Spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ` marker).

## Deliverables

**D1 — the package (met).** File `doc/plans/epic-ledger-records.adoc` and its row (`doc/plans/README.adoc:150-152`, before `plan-and-epic-control`); seven rows name the package (`:93,99,159,165,171,177,183`). Done-whens: file + row + five-or-more rows — `order: none`, verified by reading; "say which in the pull request body" — `none`, the PR body names `start-source-intake` (tasks 3/4 write the header's sources) and `start-from-clients` (tasks 2/7 build the epic bootstrap and ask `epic.parallelization_scope`); the R17 links clause is void under the 2026-11-23 amendment. Commit `e2184e05`.

**D2 — the header record and its codecs (met).** Tests `EpicHeaderCodecTest`, `EpicHeaderTest`, `EpicIntentCodecTest`. Round trip byte-stable with intent null and set — `mutation-after`, failing run `16c82416` `maven-2026-12-10-175129.log` (writer emitted `overlap_max_files + 1`). Each refusal a test — `mutation-after`, failing runs `-175310.log` (undeclared member skipped), `-175446.log` (digest pattern relaxed), `-175606.log` (scope bound relaxed). `terminal_reason` coupling — `mutation-after`, `-175341.log` (invariant weakened). Code-point bounds (added in the review cycle) — `none`, see the PR body. Commits `16c82416`, `b783c10a`, `a6857ef2`, `8c211464`.

**D3 — the header store and the parity test (met).** Tests `EpicHeaderStoreTest`, `EpicHeaderSchemaParityTest`. Round trips — `none`. Second create refused and byte-identical — `mutation-after`, `6a5e061f` `maven-2026-12-10-180809.log`. Replace of a changed identity, absent, unreadable — `mutation-after`, `-180839.log`. Write without the epic lock — `mutation-after`, `-180912.log` (`StoreLockGuard` disabled). Crash before the rename — `none` (the crash state a stopped write leaves is built). Parity fails on a schema-only member/enum/bound/pattern change — `mutation-after`, `-180941.log`, `-181011.log`, `-181024.log`, and `be89f59e` `-184046.log` (intent destination floor), `-184100.log` (source_id floor), `-184116.log` (epic_id pattern). Store refuses another epic's header — `mutation-after`, `be89f59e` `-184134.log`. Correction (a) — `none`, stated in the PR body and in the tree. Commits `6a5e061f`, `be89f59e`, `ea89fde1`, `8c211464`, `959881e3`.

**D4 — documentation and bookkeeping (met).** Guide section `core-store.adoc` § The Epic Ledger Records (Header); ADRs core-store/094, 095, 096; the condensed § Epic Header (anchors and both includes kept); `Traceability.adoc:712-733` with Implementation / Verified by / Documentation. Existence — `none` (verified by reading); the R17 links clause is void; the check reports no new broken link. Commits `c10bb71c`, `be89f59e`, `ea89fde1`, `8c211464`.

**Build and tests:** full-reactor `verify` green at `959881e3` (15200 tests, `maven-2026-12-10-200323.log`); `verify -Ppre-commit -pl pm-core` green (6580 tests, `maven-2026-12-10-193927.log`); `verify -Pcoverage -pl pm-core` green (`-182119.log`); `verify -Pintegration-tests -pl pm-core -am` green, 21 integration tests (`-182238.log`). CI green at `959881e3`; CodeRabbit reviewed `a6857ef2` (risk low); SonarCloud quality gate green, 0 new issues, 96.3% new-code coverage.

## Personas and skills

* D1/D4: `persona-documenter`; skills `pm-documents:ref-asciidoc`, `pm-documents:ref-documentation`.
* D2/D3: `persona-implementer`; skills `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`, plus R20's `java-lombok`; `cui-logging`/`cui-http-testing`/`junit-integration` were read as the R20 set (no logging and no HTTP in this change).
* Self-review rounds and PR triage: `persona-code-reviewer`.
* Skills added for surface drift: none (the additions are test helpers and generators, covered by the declared Java skills).

## Hypotheses

* The `EpicIntent` bounds differ from the intent schema file — **confirmed**, `EpicIntent.java:41,45` against `epic-intent-v1.schema.json:9,11` (the file's 10..300 and 1..20 items of 5..500 now govern).
* A cross-file `$ref` is resolved by `SchemaValidation` — **refuted** for the shared registry: it fetches the id over the network and fails (`FileNotFoundException`); the helper gained `compileResolving(schemas, text)`, which pre-registers the intent schema by its `$id`. The second-pass re-ground record's "SchemaValidation resolves $ref across schemas" is wrong as written.
* The consuming rows that write the header — **confirmed by reading** `start-source-intake` (tasks 3/4) and `start-from-clients` (tasks 2/7); both got the dependency.
* Claim 7 (the epic lock exists and `JournalScope.epic` addresses the machine store), claim 8 (the store building blocks), claim 11 (the parity pattern reads class-path schema files) — **confirmed** at HEAD.

## Findings

* Self-review round 1 (10 items): the intent bounds and three header bounds/patterns were not derived while the Javadoc/ADR claimed they were; a wrong ADR filename; an over-claiming guide sentence; the store accepted a foreign `epic_id`; an unused import; plus info items. Fixed in `be89f59e`.
* Self-review round 2 (3 items): three intent item ceilings asserted only positively; the identity rule missing from the guide/ADR 095; the parity class Javadoc stale. Fixed in `ea89fde1`.
* Self-review round 3: nothing open.
* PR (CodeRabbit, reviewed `a6857ef2`): 3 inline findings — the guide promised an automatic removal of the crash leftover; `String.length()` used for schema bounds (UTF-16 units, not code points) in `EpicHeader`; the same in `EpicIntent`; 1 nitpick — no test reached the stored-identity comparison; 1 unverified additional — the `model-work/08` cell repeated the schema's enum. All fixed: `8c211464` (code points + supplementary-character tests + the stored-identity case + the guide wording), `959881e3` (the cell names the schema's enum). Threads replied and resolved; body finding disposed at `959881e3`.
* Sonar (first head): 19 findings — 16× S5778 (accepted by the package's `@SuppressWarnings` pattern for a value built inside the assertion), S1192 (constant), S2147 (combined catch), S7158 (`isEmpty`/code points). Fixed in `a6857ef2` and `8c211464`; 0 open at `959881e3`.

## Reviewers

| Reviewer | State | Head | History |
|---|---|---|---|
| coderabbit (required) | reviewed | `a6857ef2` (covered by the `final_review_risk_coverage` marker, kind `reviewed`) | triggered `@coderabbitai review` at the PR's opening; one review; 3 threads and 1 nitpick fixed in `8c211464`, the additional comment in `959881e3`; its later check is NEUTRAL (monthly allowance spent), and the standing authorization applies: every finding handled |
| sourcery (optional) | refused (quota) | — | `@sourcery-ai review` posted; refused: 10,000 reviewed lines/month used, resumes 2026-12-21; optional, gates nothing |

`review-gate`: `merge_allowed: true`, 0 unresolved threads, 1/1 body findings handled.

## Operator questions

None asked. The spec's R05 (r7) and R17 (void) supersessions were applied as the standing rules state them; no rule was bent, so no question arose.

## Rule check

* **Guard: `none` on this harness (unenforced).** No guard log exists; this section reports the run's own actions.
* **Shell file operations the run issued** (rule breaks, stated): `ls` at setup to check the absence of the progress file and the worktree, and `ls -a .plan` to resolve the report path; `wc -l` once; `grep -n` twice and `sed -n` once on Maven log/surefire files. All were reads; none changed a repository file.
* **Builds**: every build ran through `plan-marshall:build-maven:maven` from the main checkout against the worktree, except the very first `test-compile -pl pm-core -am` of the session, which ran without `--project-dir` against the main checkout and therefore compiled the main tree, not the worktree; it changed no file and every later build passed `--project-dir`. Recorded as a rule break.
* **Executor**: every script through `python3 .plan/execute-script.py`; every CI action through `plan-marshall:tools-integration-ci:ci`; no `gh`, `glab`, `mvn`, `javac` or `python3 -c`.
* **Git**: commits staged by name; no stash, restore, rebase or forced push; the branch went through the merge queue; every commit carries only the resolved trailer.
* **Spec read**: `spec_source: ledger_worktree`, no `spec_differ`; the executor-skew verdict was `match` (executor and lane 0.1.2266).
* **`.plan/` writes**: only `.plan/temp/` (the progress file, the link reports, the PR-body draft, the `.keep` of the worktree's temp directory, which died with the worktree) and the `ci` body slots.
* **Surface**: the declared-surface additions are named in the PR body (`SchemaValidation.compileResolving`, `EpicHeaderTest`, `CoreGenerators`, `EpicHeaderGenerator`, `EpicIntentGenerator`).

## Build server

Setup preflight: `down` (`unreachable`); the landing resolve reports `down` too. Every build ran `mechanism: in_process_fallback` (the daemon was unreachable throughout): 8 builds — the discarded main-checkout `test-compile`, and against the worktree: `test-compile` ×2, targeted `test` ×14, `verify -Ppre-commit -pl pm-core` ×5, `verify` (whole reactor) ×4, `verify -Pcoverage`, `verify -Pintegration-tests`, and the mutation runs. No daemon job, no `killed` job, no launch-fault retry, no timeout.

## Residue

* The package's remaining work is PLAN-V2-291 (the queue row) and PLAN-V2-07 (the inbox, the registers and the package's closure); this plan leaves the package file and its row in place, by design.
* The specification's own `store-schemas/04` § Epic Header states that the header is written by the bootstrap and changed by the operator; the writers themselves remain the consumer packages' work (the decomposition, the settings, the archive).
* The link-check artifacts under `.plan/temp/` record the absent sibling checkout and two pre-existing broken anchors (`_workflow_state_store_mcpstatus_json`), neither introduced here.
* No cleanup owed: the worktree was removed clean, the branch and its remote ref pruned, the main checkout fast-forwarded to `d9f4aa11`.
