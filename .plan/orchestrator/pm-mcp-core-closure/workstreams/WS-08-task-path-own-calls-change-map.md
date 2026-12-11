# WS-08: Task Path, Own Calls and Change Map

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-08-task-path-own-calls-change-map.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream builds the path of a task from its envelope to the operator's reading of it: the serial execution of plan tasks in an envelope, the server's independent verification of a submit and its Task Diff Record, the own calls a writer states, and the change map of a large change with the sections that show both to the operator. It starts with a document-only plan that writes the two missing work packages, so the code plans that follow have tasks that name the specification sections that are their single statement.

## Scope

- In scope: the packages `task-envelope-execution` and `task-diff-record` (documents, then code); the plan-task record, the envelope entity unit, the early ends and the return evaluation; the snapshot, the boundary check, the verification re-run's port, the Task Diff Record and `change_attribution`, the unplanned changes; the schema and submission of own calls, their checks and their decision records; the change map's two trees, delta, reach, rendering, hard-to-undo list and result; the sections `## Own Calls` and `## Change Map`, the shortcut facts of the `simplify` review and the self-review's facts.
- Out of scope: the unit text of `phase-5-execute.pmwf` and the routes (`plan-marshall-mcp`); the build job implementation behind the re-run (`plan-marshall-mcp`, `pm-runtime`); the tree listing of the git contract (plan-provider-git, PLAN-PV-01); the module graph (PLAN-V2-14); the positioned layout (PLAN-CL-25); the sanity `dependencies` step (PLAN-CL-57); the protected-path families (PLAN-CL-53); the continuation of a task after its question (PLAN-CL-72); the remainder of the Phase 5 roadmap item that no package covers (reported by PLAN-CL-45 for the operator).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-45-task-envelope-and-diff-packages | staged | Document-only: the two package files, their index rows and the waits of `own-calls`; answers or names the seven open items |
| PLAN-CL-46-task-envelope-execution | staged | Plan-task record, entity unit states and links, early ends with the closed `yield_reason`, the return evaluation, the next envelope |
| PLAN-CL-47-task-diff-record | staged | Snapshot and changed paths, boundary check, the re-run's port, the Task Diff Record and `change_attribution`, the unplanned changes |
| PLAN-CL-48-own-calls | staged | The schema `own-call`, the submission parameter, the server checks and the records at `execute.own-call` |
| PLAN-CL-49-change-map | staged | Two trees over git objects, delta with reach, rendering with the hard-to-undo list, the `change_map` result |
| PLAN-CL-50-own-calls-and-change-map-read-and-judged | staged | The two sections in the body, the landing record and the report, the simplify shortcut facts, the self-review's facts |
| PLAN-CL-83-phase-5-execute-remainder | staged | The Phase 5 worktree init, chain-tail commit and build fates, the verify-sweep verdict, the localising bisection and the exit barrier; the fix balance is left out |

## Sequencing and Surface Notes

- The chain is PLAN-CL-45, then PLAN-CL-46 and PLAN-CL-47 (parallel; they share `TaskProtocol` and the `envelope` package, the `submit` link is integrated by the later plan), then PLAN-CL-48, then PLAN-CL-49, then PLAN-CL-50. PLAN-CL-49 depends on PLAN-CL-48 in the register though it reads none of its output; it can be reordered before PLAN-CL-48 if the gate wants parallel runs.
- PLAN-CL-48 additionally needs the decision-log writer (PLAN-CL-32). The index row of `own-calls` also names the Q-Gate and execute parts of `phase-sub-workflows` (PLAN-CL-44), which the register's Depends line omits; the orchestrator decides whether to add it.
- PLAN-CL-49 waits outside the epic on PLAN-PV-01 (tree listing: its `pm-core` port home must agree with the port PLAN-CL-47 declares for the worktree read) and PLAN-V2-14 (`core.discovery`); it needs the sanity `dependencies` step (PLAN-CL-57) and the decision records (PLAN-CL-32, PLAN-CL-33) for the third-party half and the hard-to-undo list, which the register does not list. It builds those halves over a stub if they are absent and reports itself partial.
- PLAN-CL-47's boundary check is the first caller of `ProtectedPaths`, whose families PLAN-CL-53 completes; neither adds a second matcher. PLAN-CL-47 needs a build-job request port, because `pm-workflow` cannot call the runtime build runner.
- PLAN-CL-50 depends on PLAN-CL-21 (the operator report and completion), PLAN-CL-54 (the finalize records) and PLAN-CL-39 (the submission shape) outside this workstream; no composer of the pull-request body, the landing record or the completion report exists at `820d9a5c`, so it builds the section renderers as pure functions.
- Shared files: `TaskProtocol` (PLAN-CL-46, PLAN-CL-48, PLAN-CL-72), `SchemaRegistry` (PLAN-CL-48 and every plan that adds a named parameter schema), `doc/plans/README.adoc` and `doc/Traceability.adoc` (every plan, one row each, R08), `doc/plans/change-map.adoc` (PLAN-CL-49 removes tasks 1 to 3 and 6, PLAN-CL-50 tasks 4 and 5), `doc/plans/own-calls.adoc` (PLAN-CL-48 and PLAN-CL-50).
- Specification points the package files carry as open (PLAN-CL-45 names them for the operator): the contents of a task snapshot, the ordering of the own-call `site` check against the Task Diff Record appended with the accepting transaction, the verification re-run's route, a read-only task's diff exemption, and the three-versus-four `yield_reason` values of the state catalogue and the phase workflow.
