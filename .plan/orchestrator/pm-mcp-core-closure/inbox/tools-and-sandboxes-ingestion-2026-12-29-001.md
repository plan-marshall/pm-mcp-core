envelope_version=1
sender_type=orchestrator
sender_id=tools-and-sandboxes-ingestion-2026-12-29
epic=pm-mcp-core-closure
kind=finding
created=2026-12-29T23:00:17Z

# Confinement self-check, helper executables of a harness, the isolation decoy and the mutation step (code follow-ups)

From the ingestion of ten sources on tools, sandboxes and MCP servers: analyses `agent-sandboxes.adoc`, `ripgrep.adoc`, `open-source-agent-memory-tencentdb.adoc` and `stryker-mutator.adoc` in `doc/articles/` of `plan-marshall-documentation`. The specifications landed with pm-mcp-core #1355 (`c3bae9e28`) and plan-marshall-documentation #312 (`a8c512d`). No code and no schema file was touched. "Built today" is read at `c3bae9e28`.

## 1. The self-check proves the read-only git metadata and the withheld files (Milestone 4)

Target: two more pairs of refusal and positive control, and the level `git_metadata: unenforced` on a failed refusal. Stated in `doc/specification/job-runtime/02-confinement-and-environment.adoc#confinement-self-check`; watch `PM-WATCH-JOB-45`.

Built today: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SelfCheckResult.java` knows the results filesystem, egress, resolver, seccomp and signal (line 46 shows the report's shape) and has no key for git metadata or a withheld file. The check mode itself is the launcher's, in `pm-mcp-clients`.

## 2. No program a harness runs lies in a worker's write set (Milestone 7)

Target: `headless.helpers[]` and `headless.cache_home` in the profile, the refusal of profile validation, the start refusal `helper_writable`, the eligibility reason `helper_tool_missing`, the last step of the verification stage `paths` with `helper_writable` and `helper_undeclared`. The `claude` profile no longer declares `~/.local/share/claude`, the `opencode` profile no longer `~/.cache/opencode`. Stated in `doc/specification/harness-profiles/01-profile-schema.adoc#headless-helpers` and `04-profile-verification.adoc#profile-verification`; requirement `PM-CLIENT-2`; watch `PM-WATCH-CLIENT-26`.

Built today: `pm-core/src/main/java/de/planmarshall/core/profile/ProfileValidator.java` validates `writable_paths` (lines 114, 683) and knows neither member; `pm-runtime/src/main/java/de/planmarshall/runtime/launch/HeadlessBlock.java` carries `dataHome` only (lines 52, 75); `pm-core/src/main/resources/de/planmarshall/core/profile/harness-profile-v1.schema.json` has neither member. The shipped profile resources are in `pm-mcp-clients`.

## 3. The isolation decoy names the model aliases (Milestone 7)

Target: the decoy `env` block also sets every variable by which the harness's user settings select or alias a model, and the stage records whether every reported model is the launched one. Stated in `doc/specification/harness-profiles/04-profile-verification.adoc#profile-verification`, row `isolation`.

Built today: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationStage.java:489` writes the canary variable and `ANTHROPIC_BASE_URL` only, and the stage compares no model.

## 4. The mutation step in the form of the build system's tool (Milestone 10)

Target: the request argument `changes` (changed production files with line ranges) in place of `classes`; one change placeholder in a `mutation` template; the member `mutation_parser` of a build-system record with the implementations `pit-xml` and `mutation-report-json`; a surviving mutant with `reason: survived | no_coverage`; the report read whatever the exit code; four more markers of the sanity check. Stated in `doc/specification/phase-workflows/03-q-gate-and-execute.adoc#mutation-step`, `doc/specification/job-runtime/02-confinement-and-environment.adoc#mutation-verb`, `doc/specification/job-runtime/03-parsers-and-gates.adoc#mutation-report-parsers`, `doc/specification/domain-extensions/06-configuration.adoc#mutation-change-group`, `doc/specification/domain-extensions/07-catalogues.adoc#catalogue-build-systems`, `doc/specification/phase-workflows/09-sanity-check.adoc#sanity-step-markers`; watch `PM-WATCH-PHASE-135`, `PM-WATCH-PHASE-138`.

Built today: `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/MutationStep.java:84` has `ARGUMENT_CLASSES = "classes"` and joins Java names (line 269); `SurvivingMutant.java:23` is `record SurvivingMutant(String className, int line, String mutator)`, without a file and a reason; `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecord.java:47` has `logParser` and `coverageParser` and no mutation parser, nor has `build-system-v1.schema.json`. No mutation template, parser or placeholder rendering exists.

## Recommended actions

1. Item 4 changes what PLAN-CL-52 deliverable 3 and PLAN-CL-96 deliverable 3 build (`doc/plans/owed-outside.adoc`, rows from line 631): the template and the argument mapping are no longer PIT-only. Re-ground those rows before either is emitted.
2. Items 2 and 3 go to the plan that builds the profile verification stages; it carries `PM-WATCH-CLIENT-26`.
3. Item 1 waits for the check mode of the launcher in `pm-mcp-clients`; the engine's share is the result key and the level.
4. The share of `pm-mcp-clients` (the check mode's two pairs, the profile resources `claude.json` and `opencode.json`) is not sent yet: the operator names its epic.
5. The local code analysis providers of the same ingestion (`doc/specification/job-runtime/03-parsers-and-gates.adoc#local-analysis-provider`) are not in this message: this epic's `epic.md` assigns code scanning to `pm-mcp-core-providers`, which has no directory, so the operator names the epic.
