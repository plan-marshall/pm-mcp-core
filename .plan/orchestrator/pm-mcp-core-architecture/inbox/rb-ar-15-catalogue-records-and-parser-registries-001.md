envelope_version=1
sender_type=plan
sender_id=rb-ar-15-catalogue-records-and-parser-registries
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-17T07:13:48Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-15-catalogue-records-and-parser-registries
epic=pm-mcp-core-architecture
pr=n/a
merge_state=n/a
cleanup_owed=false
deliverables_total=8
deliverables_done=0
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:partial,build-gate:not_run,self-review:not_run,pr:not_run,reviews:not_run,merge:not_run
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

# Landing report (partial, stopped before PR)

Standing rules: s4 (2026-12-14); rules read and applying: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R19, R20, R23, R24.

guard: none on this harness (unenforced)

## Deliverables

The session ended after deliverable 1 was committed (9829bbbd2); deliverables 2 to 8 were not built. Deliverable 1's
Done-when was partially met (schema, validator, registry-handing, enabled/kit/language_servers, fixture tests, package
file, ADR and developer-guide note); its base-sha failing-run evidence at `be01375cb` was not captured, so no Done-when
counts as fully met as written and `deliverables_done=0`. The PR body's Test evidence section does not exist because no
PR was opened.

## Personas and skills

Persona `persona-implementer` applied to D1. Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety,
pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing,
pm-documents:ref-asciidoc. No added skills.

## Hypotheses

D1 hypothesis confirmed at `domain-descriptor-v1.schema.json:1-167` and `DomainDescriptorValidator.java:100-109`.

## Findings

None; self-review not run.

## Reviewers

Not triggered: no PR.

## Operator questions

none asked.

## Rule check

- guard: none on this harness (unenforced).
- spec_source: ledger_worktree; spec_differ absent.
- executor-skew: match (0.1.2266/0.1.2266).
- Rules broken/practised short: the base-sha failing-run evidence recipe (§1 Evidence) was not performed; the full
  build gate, self-review, PR, review cycle, Sonar and merge did not run. Mailbox read at setup returned
  `mailbox_state: no_mailbox` (not read as empty).
- No shell file operations or unpermitted writes were issued outside `.plan/temp/` and the worktree.

## Build server

Setup preflight: disabled (project not registered). Builds: in_process_fallback 3 (two red during D1 development, one
green targeted run 2026-12-17-071153.log: 87 tests). No killed jobs.

## Residue

Deliverables 2–8 unbuilt; build gate not run; no PR; no reviews; no Sonar read; no merge.
