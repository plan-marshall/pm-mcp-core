envelope_version=1
sender_type=plan
sender_id=links-and-linux-launch
epic=question-loop-corrections
kind=finding
created=2026-12-18T19:10:57Z

# Finding: the Linux launch of the question-loop driver is fixed in `pm-question-loop`

The finding `question-loop-measurement-here-001` reported that `QuestionDriver` did not run on Linux against the current
`pm-exec` (`{"pm_exec":"error","stage":"usage","message":"--deny-read is mandatory on Linux"}`, every run
`launch_failed`). It is fixed, so PLAN-04 and PLAN-05 drop the Linux launch from their scope.

## The fix

| Repository | Pull request | Merge commit | What |
|---|---|---|---|
| `pm-mcp-verification` | #13 | `0b708c5eaf9e17a9415c277510de9c0d314cb3ea` | on Linux the driver gives `pm-exec` the arguments `JobConfinement` of `pm-runtime` composes (the runtime's denied paths with the stub's directory in the place of `<PM_MCP_BASE>`, the worker directory and the relay's log directory as write set, the stub's socket as a `--read` path); macOS keeps its launch; the module `pm-question-loop` now depends on `pm-runtime` of `pm-mcp-core` at test scope (rule `question-loop` of the root POM and its control updated); ADR 001 of the package `driver` |

`QuestionDriverTest` asserts the argument vector on Linux and on macOS.

## Smoke run on this Linux machine

One item on OpenCode (`-Dpm.experiment.question=Q1 -Dpm.experiment.runs=1 -Dpm.experiment.fixtures=1
-Dpm.experiment.hosts=opencode`, after `-Pcorpus`): `runs.jsonl` holds four runs, `pm-exec` reports
`"confinement":"confined"` (Landlock ABI 8), every worker starts and its relay connects to the stub, and no run is
`launch_failed`. Every run ended as an early exit `Model unavailable: opencode/gpt-5.4-nano`: the default model of
OpenCode on the global data home is not available to the OpenCode login of this machine. That is no launch defect, but
PLAN-04, which measures OpenCode, names a model of the login (`-Dpm.experiment.model.opencode=<model>`) before it runs.

## What PLAN-04 and PLAN-05 do with it

- PLAN-05 no longer owns the Linux launch; its layer-3 defects are unchanged.
- PLAN-04's measured run on this machine is not blocked by the launch any more; its remaining preconditions are the ones
  its spec names (run budget, data home, the OpenCode model of the login).

## Also

The document links of `pm-mcp-core` that named the deleted package file `plan-marshall-mcp/doc/plans/question-loop-follow-up.adoc`
were checked by the package `links-and-linux-launch`: `trace.py` of `plan-marshall-documentation` reports no broken link
over `pm-mcp-core` and `plan-marshall-documentation` now.
