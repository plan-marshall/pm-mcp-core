envelope_version=1
sender_type=plan
sender_id=rb-cl-86-configuration-model
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T13:59:08Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-86-configuration-model
epic=pm-mcp-core-closure
pr=#951
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: s2, R01, R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R13, R15, R16, R18, R19, R20, R23, R24.
Spec copy read: `ledger_worktree`; `spec_differ: true` (the ledger-worktree copy differed from the main checkout's copy).
Executor skew verdict: `match` (executor 0.1.2266, lane 0.1.2266).

## Deliverables

Every Done-when below is met; each carries the order from §1. The PR body's **Test evidence** section is the durable copy once the branch is gone.

- **D1 — compiled default table**: met. Test `CompiledDefaultsTest`, `CompiledDefaultsOwnerPinTest`, `EnvelopeBudgetTest.compiledFallbackEqualsTheTableRow`, `CleanupDurationDefaultPinTest`. `order: test-first`; failing run base `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-091450.log` (missing `CompiledDefaults`); commit `da0cc1f35`.
- **D2 — closed readers**: met. Test `ConfigFileReaderTest`, `ConfigConsequenceClassTest`. `order: test-first`; failing run base `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-091412.log` (`ConfigFileReader` absent); commit `cc215cfb1`.
- **D3 — resolver**: met. Test `EffectiveConfigurationResolverTest`. `order: test-first`; failing run base `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-091412.log` (`EffectiveConfigurationResolver` absent); commit `861957c0e`.
- **D4 — `config_hash` and read model**: met. Test `ConfigHashTest`. `order: test-first`; failing run base `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-091412.log` (`ConfigFileReader` absent); commit `1fdadb66a`.
- **D5 — switch and documentation**: met. Tests `CleanupSettingsTest`, `CleanupDurationDefaultPinTest`, `EnvelopeBudgetTest`. `order: test-first`; failing run base `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-091450.log` (missing `CompiledDefaults`); commit `2244199ce`.
- **D6 — format-version pins**: met. Test `ConfigFileKindPinTest` in `pm-core` (73 schemas), `pm-runtime` (14), `pm-workflow` (7). `order: test-first`; failing run base `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-15-092753.log` (expected 73, base population 71); commit `2f9082388`.
- **D7 — consequence classes**: met. Test `ConfigConsequenceClassTest`. `order: test-first`; failing run base `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-15-092820.log` (`ConfigFileReader` and `ConfigConsequenceClass` absent); commit `cc215cfb1`.
- **D8 — checkout configuration check**: met. Test `ConfigCheckTest`. `order: test-first`; failing run base `5e1cef34`, log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-15-091450.log` (`ConfigCheck` absent); commit `e15142474` (hardening commits `8b67827eb`, `2e2ab5f21`, `944d4e74f` follow).

Per-head test runs against pushed heads: `e15142474` — `verify -Ppre-commit` scoped to `pm-core,pm-runtime,pm-workflow` (16 273 tests) and `verify -Pcoverage` scoped to the same modules (16 273 tests); integration `pm-core` (21) and `pm-runtime` (44). `2e2ab5f21` — scoped `verify -Ppre-commit` (16 281 tests). `086551233` — scoped `verify -Ppre-commit` (16 281 tests). `f1df65560` — full CI green. Merge commit `d12a504cb8dc1ae56f0888e79d41a70b318963dd`.

## Personas and skills

Personas applied: `persona-implementer` for D1, D3, D4; `persona-security-expert` for D2; `persona-documenter` for D5; `persona-code-reviewer` lenses applied to review triage (no self-review sub-agent was dispatched — see Rule check). Declared skills were loaded as standards: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D5 additionally `pm-dev-java:javadoc`, `pm-dev-java-cui:cui-logging`, `pm-documents:ref-asciidoc`, `pm-documents:ref-documentation`. `skills added: none, reason: no surface drift`.

## Hypotheses

- "The closed reader can share the schema walk of `EffectiveConfigKeysSchemaParityTest` only as test code; production walks the compiled key table": confirmed — `ConfigFileReader.walk` walks `EffectiveConfigKeys` (`ConfigFileReader.java:206-268`), no schema is loaded at run time.
- "`merge_methods_allowed` backs `project.merge_method` as its derived level (a set, not a value)": confirmed with the schema's rule — one method is that method, several are `squash`, none is absent (`EffectiveConfigurationResolver.java:300-307`).
- "The machine's value of its aspect for an operator key is readable from `MachineConfigurationStore` by the caller as raw members": refuted as stated for `project_defaults` — `Snapshot` is typed and exposes no `project_defaults` (`MachineConfigurationStore.java:69-70`); the resolver takes the machine values as caller inputs per the operator's decision.

## Findings

- CodeRabbit major inline (canonical containment in `ConfigCheck`): fixed in `8b67827eb`; later hardening for dangling links, non-regular entries and verifier findings in `2e2ab5f21`, `944d4e74f`.
- CodeRabbit minors on `ConfigFileReader` (empty values on invalid, revision validation, dotted names), resolver (next-level redundancy, wildcard defaults, pointer escaping, complexity) and `ConfigCheck` (missing directory, utility-class annotations, verifier findings): fixed in `6e616ea88`, `2e2ab5f21`, `944d4e74f`.
- CodeRabbit minors on docs: fixed in `2e2ab5f21`, `944d4e74f`.
- Deferred with reasons in the threads and resolved: schema-level pattern/list/required-member validation beyond the reader Done-when (recorded for PM-EXT-7's schema-driven reader), single-definition compiled-default membership (ADR core-config/012), literal/generator test-data style, and EasyMock-vs-lambda for the one-method port.
- Sonar: 10 initial issues fixed in `0d4ae002a`; S7467 fixed in `eabc48098`; S3776 in `93eac6e83`; final read 0 issues.
- **Self-review was not dispatched before the PR**: open rule break, recorded below; no self-review findings to report.

## Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): triggered `@coderabbitai review` at 2026-12-15T09:29; qualifying reviews on `e15142474`, `eabc48098`, `65528dbb8`, `27666eaba`; all inline threads replied to and resolved; final `review-gate` on `f1df65560`: `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `merge_allowed: true`. The standing authorization applies; no re-trigger after the final merge-only head.
- `sourcery` (optional, quota-limited): triggered `@sourcery-ai review` twice; refused both times for exhausted monthly review quota; not gating.

## Operator questions

1. "G15/G7 review of the compiled default table (27 keyed rows plus the pinned rate-window floor 3600)" — options: Approve as listed / Approve with changes / Stop; selected **Approve as listed**.
2. "Deliverable 3 open decision: what is the resolver's machine-level input?" — options: Caller-supplied map only / Add project_defaults read; selected **Caller-supplied map only**.
3. "Deliverable 6 open decision: does the format-version pin test also cover pm-workflow (its 7 schema files)?" — options: Cover pm-workflow here / Declare it owed; selected **Cover pm-workflow here**.
4. "Deliverable 8 open decision: where does the unit verification of the checkout config check come from, and which kinds does it cover?" — options: Port in pm-core; project.json+workflow.json / Compose in pm-workflow; selected **Port in pm-core; project.json+workflow.json**.

No free-text operator messages.

## Rule check

- `guard: none on this harness (unenforced)`.
- Self-reported rule breaks: **self-review before the PR was not dispatched** (open; the facts block records `self-review:budget-exhausted` as the honest open state); **`build-routing` was not invoked before the first build** (the default routing answered `in_process` with reason `unreachable` from the down build server); shell file operations were used where the lane asks for file tools — `cp`, `rm`, `mkdir -p` for the base-evidence copies, `ls -ld`, and `git -C ... grep` once during exploration; **the final `switch-and-pull` cleanup step refused** because the main checkout carries unstaged documentation changes from another session.
- Base-sha evidence tree `cl-86-configuration-model-base` was removed with `git worktree remove` after a clean status; `cleanup_owed=false`.
- Guard log `.plan/temp/guard.log` has no enforcement on this harness; the counts above are self-reported.
- `executor-skew`: `match`; `spec_source: ledger_worktree`; `spec_differ: true`.
- No model or effort switch occurred; `model=deepseek-v4.1-flash/high`, `effort=high`.

## Build server

- Setup preflight: `down` (`unreachable`); resolve also reported `down` (`unreachable`).
- Build mechanism counts: every build ran `in_process_fallback` (reason `unreachable`); `daemon_longpoll` count 0; no launch-fault retry; no killed job; no `runtime_stamp_reason`.
- Full local `verify` failed only in the untouched `pm-provider-git` on the host's `gpg.format=ssh` configuration (`UnsupportedSigningFormatException`); scoped `verify -Ppre-commit` on `pm-core,pm-runtime,pm-workflow` green; CI full build green on the merged head.

## Residue

- The main checkout's `switch-and-pull` refused because it has unstaged documentation changes not made by this run; left untouched for the operator/other session.
- Self-review sub-agent was not run (open rule break).
- Deferred review minors answered in threads: schema pattern/list/required-member validation, `config_step_not_in_unit` runtime production, nullable-set derivation, generator-based test fixtures, EasyMock for the one-method port.
- Owed outside: `pm://project/config` resource, `POST /api/v1/config/check` route and `config_hash` wiring (`plan-marshall-mcp`); `pm-operator config` and `config check` verbs (`pm-mcp-clients`); roadmap/concept documentation (`plan-marshall-documentation`); `PLAN-CL-51` deliverable 5's floor owner constant (this table references it); `PLAN-CL-59` consumes the table/resolver itself if/when it lands.
