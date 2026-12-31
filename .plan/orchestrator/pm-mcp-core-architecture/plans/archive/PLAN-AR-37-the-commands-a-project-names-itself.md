# PLAN-AR-37: The commands a project names itself

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
package: `worktree-build-and-wait-gaps`, task 1 without its standalone packages; the row of `doc/plans/README.adoc` stays `open`

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-37-the-commands-a-project-names-itself.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s8), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `core-buildsystem.adoc`, `core-discovery.adoc`, `core-build.adoc`, `runtime-job.adoc`. ADRs: a new one in `core-buildsystem` (the names of the commands), which also names the new digest of the schema; `core-discovery/002` amended (the TOML reader); `core-build/017` and `runtime-job/045` corrected (deliverable 5).
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Verify first.** Every claim below was read again at `main` `6e1fbab64` (2026-12-30), after PLAN-CL-120 had landed in full (#1351, #1359, #1365). Re-read them at your start. The section on the names moved with the split of the catalogue specification (#1363) to `08-catalogue-records.adoc`.

## Objective

No Python project can be built with the shipped commands: every template of the `pyproject` record starts with `-m`, and the wrapper `pw`, which runs them, refuses that option. The npm record calls `lint`, `typecheck` and `test:integration` whether or not the project has such a script. npm runs the scripts of `package.json` and `pw` the aliases of `pyproject.toml`, so only the project knows the names. This plan gives the build-system record the names to look for, the lookup that proposes the template a project really has, and a clear refusal for a package manager that is not npm.

## Provenance

- Message `t3-code-ingestion-2026-12-28-001.md` of this epic's inbox (operator's decisions of 2026-12-28, #1328); corroborated by a read-only sub-agent on 2026-12-29, the points this plan rests on re-read by the orchestrator.
- PLAN-CL-120 of `pm-mcp-core-closure` leaves task 1 of the package to this epic.
- Split on 2026-12-30 (operator: at most six deliverables, a soft cap, for the runbook lane; a further plan where necessary): the ruff form, the Jest suite that never ran, the chain rule and the leftovers of PLAN-AR-36 are PLAN-AR-39 now. No condition was dropped.

## Deliverables

Five deliverables, one commit per concern, in this order. The single statement of the rules is Domain Extensions 08, _Commands a Project Names Itself_ (`08-catalogue-records.adoc#project-command-names`).

1. **The record holds names, not guesses (tests first, R10; `PM-WATCH-EXT-51`).** (a) Verify first: re-read the section, `BuildSystemRecord`, its validator and codec, the schema, and who reads `canonical_templates`. (b) The record gets `command_names`: per canonical verb the names in their order. The member is required and is empty for Maven and Gradle; a verb outside the closed set, an empty list, a repeated name and a name npm or `pw` could read as an option are refused. (c) The lists of npm and pyproject are those of the section. (d) No template of the two records calls a name of the project any more. What stays for npm is the `prepare` of PLAN-CL-120 (`ci`; the runner itself takes `install --no-package-lock` where no lockfile is tracked), and the record gets `install` as `install`, which it does not hold today; the pyproject record keeps none. (e) `prepare` gets no name: `pw` has no such step, and a project's own alias of that name is never run as one.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The TOML reader reads real descriptors (tests first, R10).** `TomlSubsetReader` reads arrays of tables and multi-line strings, which real descriptors hold beside the aliases (`[[tool.mypy.overrides]]`); today one of them makes the whole file unread. Every construct it still does not know makes the file unread as before, never guessed. No library is added.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The lookup proposes what the project has (tests first, R10).** (a) A pure function of `core.buildsystem` takes the record and the names a descriptor defines and answers the proposed template per verb: the first name the project has, `run <name>` with the group `--workspace {module}` for npm, `<name>` with the group `{module}` for `pw`; a verb without a name is not in the answer. (b) The names come from the parsers of the descriptors: the `scripts` of `package.json` and the keys of `[tool.pyprojectx.aliases]`, of which only the name is read, never the command. An alias that `pw` reads as something else than a command of that name (its documentation names the forms, a system or a context in the key) is taken as `pw` takes it. (c) A project without an enrolled `pw` gets no proposal for Python.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Another package manager is refused by name (tests first, R10).** (a) A package with `pnpm-lock.yaml`, `yarn.lock`, `bun.lock` or `bun.lockb`, or whose `packageManager` names another tool than npm, is told by one check that both the lookup and the job ask. (b) The lookup proposes nothing for it and answers which manager it found, for the onboarding to say. (c) A job of npm in it is refused `verb_not_supported` with the name of the manager before anything is started, for every verb and every source of the template, an enrolled one, `install` and the server's own `prepare` included. The working tree is read at the start of the job, because a plan can change it. (d) A `packageManager` that names npm, and a descriptor without the member, change nothing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The documents say what is built.** (a) The guide `core-build.adoc` and ADR `core-build/017` say that every Python command is an alias now, that `pw` prints no command line of it, and that an alias that chains commands is one of the known limits. (b) `PM-WATCH-EXT-51` and the first task of the package say what is built and what is not (the standalone packages); ADR `runtime-job/045` names the right owner of the templates of standalone packages, which is this epic and not PLAN-CL-121. (c) `owed-outside.adoc` gets the rows for `plan-marshall-mcp`: the onboarding calls the lookup, proposes its templates and shows the package manager.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter

**Done when:** (1) a test over the shipped catalogue finds no template of `npm` or `pyproject` that calls a name, and fails at the merge base; an npm `compile` and a Python `verify` without an enrolled template are refused `verb_not_supported`; the schema's pin names its ADR; (2) a `pyproject.toml` with an array of tables and a multi-line string beside its aliases gives the aliases, and one with a construct the reader does not know is still read as nothing; (3) a `package.json` with only `test` and `check` gives `quality-gate` as `run check` and `verify` as `run test` and no `compile`; a `pyproject.toml` with an array of tables beside its aliases gives its templates; each template proposed for `pw` is accepted by the argument parser of the real wrapper file, and the old `-m pytest` is refused by it; (4) each of the four lockfiles and a `packageManager` of pnpm refuses every verb, `install` and `prepare` too, with the manager's name, and no process was started and no `package-lock.json` appears; the same package without them runs; (5) no sentence of the guide, of ADR `core-build/017` or of `runtime-job/045` says otherwise than the code, and `owed-outside.adoc` has the rows.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (the skill `runbook-lane` of `plan-marshall`), not `land-spec`. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Settled (Orchestrator, 2026-12-29):** `command_names` is required, because an absent list reads like a forgotten one (~75 %). The TOML reader is extended instead of reading one table by itself, so that there is one reader (~75 %; the operator's decision 11B, no library, holds). The package manager is read at the job's start (~80 %).
- **The wrapper as a test input:** a copy of `pw` of pyprojectx (MIT licence, one file of about 10 KB) is a test resource of `pm-core` (operator, 2026-12-29). Its header with the copyright line stays unchanged, the full licence text lies beside it, and a note names the version and the source. It is in no JAR that is deployed, the `tests` JAR included, and the licence check of the build leaves its header alone. The test asks the argument parser of that file alone, without the network. The word covers this one file, no dependency.
- **No Done-when asks for `succeeded`:** a clean ESLint, `tsc`, ruff or mypy run may stay `indeterminate` by ADR `runtime-job/016`. That is not changed here.
- Out of scope: the parsers of ruff and Jest and the chain rule (PLAN-AR-39); the standalone packages (`build.package_templates`, their `prepare`, PLAN-AR-40) and the gate that consists of several jobs (PLAN-AR-38); `e2e` as a gate that claims tests (PLAN-CL-122); the onboarding itself (R24).
- A schema that changes under its version: its pin becomes the changed form with the ADR and the new digest in `ConfigFileKindPinTest`; the format version stays 1 (R13).
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- No dependency or plugin is added; no new hand-written test double. No test reads the specification (R10): the scan `DocumentReadScanTest` of each module fails for one, and a list this plan changes in the specification is changed in the test that holds it, such as the verbs of `BuildSystemRecordValidatorTest`. Quality must not fall; no assertion is weakened.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, beside the build gate of the lane at the head. Where this line and the lane differ on how a build is started, waited for or combined, the lane holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux. A full build on macOS whose log names these alone counts as green; any other failure is judged as the lane says.
- Review: the lane says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: each of the seven templates of the `pyproject` record starts with `-m` — read at `build-systems.json`.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 256b12047, where the claim was read, and 6e1fbab64
- OBSERVED: a job of the wrapper `pw` runs as the interpreter, the wrapper's path and the template — read at `ExecutableCheck.wrapper`.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 256b12047, where the claim was read, and 6e1fbab64
- OBSERVED: the argument parser of `pw` declares no option `-m` and takes the command as the rest — read at the `pw` of `plan-marshall`.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: pw of plan-marshall read again at its origin/main 897b2e3d5: no option -m is declared, the command is taken as the rest
- OBSERVED: the npm record names `build`, `typecheck`, `test:integration` and `lint` — read at `build-systems.json`.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 256b12047, where the claim was read, and 6e1fbab64
- OBSERVED: neither the record nor its schema has a member `command_names` — read at `BuildSystemRecord.java`.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the files read are unchanged between 256b12047, where the claim was read, and 6e1fbab64
- OBSERVED: a verb without an enrolled and without a default template is refused `verb_not_supported` — read at `ArgumentCheck.build`.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: ArgumentCheck changed with #1359 (the kind tree_setup is refused to a caller); the refusal of a verb without a template is as before
- OBSERVED: `TomlSubsetReader` reads nothing from a file with an array of tables or a multi-line string, and the `pyproject.toml` of `plan-marshall` holds two such tables beside its aliases — read at both files.
  - verdict: corroborated | checked_at: 6e1fbab64 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: TomlSubsetReader unchanged since 256b12047; pyproject.toml of plan-marshall read again at its origin/main 897b2e3d5
- HYPOTHESIS: the schema and the validator admit a record without any canonical template — confirm at `BuildSystemRecordValidator.java` before deliverable 1 (verify-at-outline).

## Expected Surface

- OBSERVED: `pm-core/src/main/resources/catalogues/build-systems.json`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/buildsystem/build-system-v1.schema.json`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecord.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidator.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/PackageJsonParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/PyprojectParser.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/TomlSubsetReader.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/VerifyNotResolvePipeline.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordsParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidatorTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleDiscoveryCatalogueTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/PackageJsonParserTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/PyprojectParserTest.java`
- OBSERVED: `pm-core/src/test/resources/buildsystem/build-system.json`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/RecordDefaultTemplatesTest.java`
- OBSERVED: `doc/implementation-watch/domain-extensions.adoc`
- OBSERVED: `doc/plans/worktree-build-and-wait-gaps.adoc`

New files the text implies: the lookup and its test in `core.buildsystem`, the check of the package manager, the wrapper file as a test resource, one ADR. Guides, ADR directories, `doc/Traceability.adoc` and `owed-outside.adoc` are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- Waits outside this epic (R23): none left. PLAN-CL-120 of `pm-mcp-core-closure` has landed in full (#1351, #1359, #1365).
- Runs beside PLAN-AR-39: no declared file is shared; both write to the guide `core-build.adoc` and ADR `core-build/017`, in different sentences.
- Overlaps with: PLAN-CL-121, PLAN-CL-122, PLAN-CL-126 and PLAN-KIT-20 (`ConfigFileKindPinTest` alone); PLAN-KIT-16 and PLAN-KIT-18. The pairing is checked at the emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-37-the-commands-a-project-names-itself.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
