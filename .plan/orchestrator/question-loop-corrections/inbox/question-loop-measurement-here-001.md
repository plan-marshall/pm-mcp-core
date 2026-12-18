envelope_version=1
sender_type=plan
sender_id=question-loop-measurement-here
epic=question-loop-corrections
kind=finding
created=2026-12-18T15:51:21Z

# Finding: the question-loop measurement code and its follow-up package moved to `pm-mcp-verification`

The code that PLAN-04 and PLAN-05 name as their surface, and the package `question-loop-follow-up`, are no longer in
`plan-marshall-mcp`. They were moved by the package `question-loop-measurement-here` of `pm-mcp-verification`, in
four pull requests, all merged on 2026-12-18.

## What moved, and the merged pull requests

| Repository | Pull request | Merge commit | What |
|---|---|---|---|
| `pm-mcp-verification` | #10 | `cb65e8440dd05be097557d23afbef33a8d7a0ae4` | the new module `pm-question-loop` with the code and its tests; the package `question-loop-follow-up`; ADR 002; the module's README and developer guide |
| `plan-marshall-mcp` | #146 | `3b055dae10f6e206afb713406ac59a0e9c893396` | `pm-e2e/src/test/java/de/planmarshall/e2e/question/` deleted, with the gate properties and the `coverage` profile of `pm-e2e/pom.xml` that served it; `doc/plans/question-loop-follow-up.adoc` and its index row deleted |
| `plan-marshall-documentation` | #272 | `a814b4c1f9646260235a3b8ba25563a2ee330573` | `doc/developer/question-loop-measurement.adoc` deleted (the Developer Guide index links the new guide); Module Structure, Project Setup and the Evaluation Reference name the new places |

The code was moved without history from `plan-marshall-mcp` at `0a190e677cc17ecc439d8c15b1ba3ca9bad100e4`, and its
behaviour is unchanged apart from the two path defaults below.

## The new paths

- Code and tests: `pm-mcp-verification/pm-question-loop/src/test/java/de/planmarshall/verification/question/` (was
  `plan-marshall-mcp/pm-e2e/src/test/java/de/planmarshall/e2e/question/`), with the sub-packages `driver`, `fixture`,
  `result` and `stub`; the package is `de.planmarshall.verification.question`. The code still lives in `src/test/java`.
- The package: `pm-mcp-verification/doc/plans/question-loop-follow-up.adoc` and its row in
  `pm-mcp-verification/doc/plans/README.adoc` (status `open`, depends on `plan-marshall-mcp` /
  `question-loop-verification`, which stays done there and links the new place).
- The developer guide: `pm-mcp-verification/pm-question-loop/doc/developer/question-loop-measurement.adoc`. The
  Evaluation Reference (`plan-marshall-documentation/doc/specification/evaluation.adoc`) stays where it was.
- Build and run: `./mvnw test -pl pm-question-loop -am` (root of `pm-mcp-verification`); a measured run is
  `./mvnw test -pl pm-question-loop -am -Dtest=QuestionLoopMeasurement -Dsurefire.failIfNoSpecifiedTests=false
  -Dpm.experiment.question=<item>`. The gate properties are in `pm-question-loop/pom.xml`; the coverage check is
  `./mvnw verify -Pcoverage` there (the same 80 % bar and the same named exclusion of `QuestionLoopMeasurement.Session`).
- `pm.experiment.corpus-cache` defaults to `pm-corpus-sources/target/corpus-cache` of the checkout of
  `pm-mcp-verification` that runs (`./mvnw verify -Pcorpus` fills it); `pm-exec.jar` is staged by the build in
  `target/pm-exec-lib` (it was `target/e2e-jvm-lib`, staged by `-Pintegration-tests`).
- The repository's required check is `build / conclusion` only; there is no `integration-tests` check.

## Recommendation

PLAN-04 and PLAN-05 work in `pm-mcp-verification`, not in `plan-marshall-mcp`: re-ground their surfaces
(`../plan-marshall-mcp/pm-e2e/src/test/java/de/planmarshall/e2e/question/` and
`../plan-marshall-mcp/doc/plans/question-loop-follow-up.adoc`) on the paths above, and the documents they name
(`../plan-marshall-documentation/doc/developer/question-loop-measurement.adoc`) on the guide of `pm-question-loop`; the
launch in the `pm-mcp-verification` checkout, and a pull request there and, for the Evaluation Reference, in
`plan-marshall-documentation`. PLAN-05's tests are the deterministic tests of `pm-question-loop`.

## Two things the move found that touch the staged plans

- **The driver does not run on Linux against the current `pm-exec`.** The smoke run of one item on OpenCode after the
  move (`-Dpm.experiment.question=Q1 -Dpm.experiment.runs=1 -Dpm.experiment.fixtures=1 -Dpm.experiment.hosts=opencode`)
  read its task from the corpus cache and wrote `runs.jsonl`, but every run is `launch_failed`: exit 64,
  `{"pm_exec":"error","stage":"usage","message":"--deny-read is mandatory on Linux"}`. The `pm-exec` of
  `pm-mcp-clients` now requires `--deny-read` on Linux, and `QuestionDriver` does not pass it (the measurements were made
  on a Mac). PLAN-05 or PLAN-04 has to settle that before a measured run on this machine.
- **Two documents of `pm-mcp-core` link the deleted package file**:
  `doc/plans/client-profile-measured-values.adoc` (line 39) and `doc/plans/question-continuation.adoc` (line 37) link
  `../../../plan-marshall-mcp/doc/plans/question-loop-follow-up.adoc`, which is now
  `../../../pm-mcp-verification/doc/plans/question-loop-follow-up.adoc`. They are not changed by this message.
