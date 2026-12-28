envelope_version=1
sender_type=orchestrator
sender_id=t3-code-ingestion-2026-12-28
epic=pm-mcp-core-architecture
kind=finding
created=2026-12-28T21:01:56Z

# The commands a project names itself (code follow-up, a defect)

Source: the comparison with T3 Code (https://github.com/plan-marshall/plan-marshall-documentation/blob/main/doc/articles/t3-code-life-t3code-topics.adoc). The operator decided every point. Documents: pm-mcp-core #1328 (2492d59d3), pm-mcp-clients #1028 (90f341fc2), plan-marshall-documentation #301 (d37323572). No code was touched. The linked sections are the only statement of each rule.

**With the shipped templates no Python project can be built**; only templates enrolled by hand would work. Every `pyproject` template of `pm-core/src/main/resources/catalogues/build-systems.json:88-94` starts with `-m`. A `pw` job runs as `python3 pw <template>` (`ExecutableCheck`, `pm-runtime`), and the argument parser of `pw` refuses that: `error: unrecognized arguments: -m`, exit 2 (the parser run alone, taken from the `pw` of plan-marshall). The npm templates name `lint`, `typecheck` and `test:integration` whether or not the project has them. plan-marshall reads the npm names from each project and calls `pw` by its command names (`_npm_cmd_discover.py`, `_pyproject_cmd_discover.py`); that part was lost in the transfer.

Target (Milestone 6): https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/domain-extensions/07-catalogues.adoc#project-command-names, watch PM-WATCH-EXT-51, package https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/plans/worktree-build-and-wait-gaps.adoc (first task). _Built today_, read at `97b5f0a9c`: `BuildSystemRecord` and `BuildSystemRecordValidator` have no `command_names`; `BuildSystemRecordsParityTest.java:152` pins one of the wrong templates. Two rules of the same section belong to it: a standalone package in a subfolder has its own templates with `--prefix` (`build.package_templates`, new in the enrolment), and a package of pnpm, Yarn or Bun is refused by name.

Recommended actions:

1. A plan for the record member, its schema and validator, the lookup in the descriptor and the two records. Prove it through the real wrapper file, never by comparing templates: the parity test passed with commands that cannot run.
2. Check it against PLAN-AR-35, which judges a gate by the command that ran.
3. `prepare`, the other half of PM-WATCH-EXT-51, went to `pm-mcp-core-closure` and builds on this.
