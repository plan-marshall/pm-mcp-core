envelope_version=1
sender_type=orchestrator
sender_id=secure-local-environment-ingestion-2026-12-22
epic=pm-mcp-core-closure
kind=finding
created=2026-12-22T20:29:08Z

# Ignored secret files withheld from a worker (code follow-ups)

From the ingestion of an article on a stolen API key, whose likely path was an agent's read of a project's `.env`
(analysis `doc/articles/secure-local-environment.adoc` of plan-marshall-documentation), on the operator's decision. The
specifications landed in pm-mcp-core #1181 (`7d7ba1382`), pm-mcp-clients #931 (`2c750cb0c`) and
plan-marshall-documentation #277 (`b41dc51`). No code was touched. The anchors below state the rules; this message
restates none beyond the target. Built today is read at `7d7ba1382`.

## 1. The runtime lists the files and hands them to the launcher (Milestone 4, package `job-confinement-and-environment`)

- Target: at every worker start the runtime lists the files of the worker's project roots and worktrees that git ignores
  and does not track and whose name is on a compiled list, hands them to the launcher as withheld, and logs them with the
  job. A tracked file of such a name stays readable. A directory git ignores as a whole is not searched. A `build` or
  `project_script` job is not concerned.
- Specification: `doc/specification/job-runtime/02-confinement-and-environment.adoc#withheld-secret-files`; test vector 18
  of `doc/specification/job-runtime/03-parsers-and-gates.adoc`; requirement `PM-SEC-5`. Watch: `PM-WATCH-JOB-54`. The
  task is the last of the package's list, _The withheld secret files of a worker_.
- Built today:
  - `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java:337` grants a worker the whole
    project root; `:340` composes the read-only git metadata, the nearest neighbour of the new list. Nothing names a
    file inside the root as withheld, and `JobConfinement` renders no option for it (`JobConfinement.java:69-75` holds
    `--read-only`, `--deny-read` and `--listed-read`; the launcher refuses `--deny-read` beside `--listed-read`, so that
    option does not serve a worker).
  - `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/WorktreeStatusReader.java:56-60` already
    lists the ignored entries of a worktree and marks a directory with a trailing `/`. Whether `runtime.job` uses it or
    lists on its own is the plan's to decide; the guard of the watch item bounds the cost of an ignored directory.

## Recommended actions

1. Stage the task as a small plan, or carry it in the next plan that changes `JobConfinementComposer`. The composition,
   the listing and the log line are buildable and testable here now.
2. Agree the launcher option's name with pm-mcp-clients in that plan; the launcher does not know it yet. The refusal
   itself is `pm-exec`'s and stays owed outside, for the register `doc/plans/owed-outside.adoc`.
3. The plan carries `PM-WATCH-JOB-54`. It is deleted only when the confined runs of its guard exist, which need the
   launcher's share.
4. Sent elsewhere: the launcher's share and the package `npm-release-age` to the epic `ui-improvements-2` of
   pm-mcp-clients.
