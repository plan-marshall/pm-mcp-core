envelope_version=1
sender_type=orchestrator
sender_id=spec-code-deltas
epic=pm-mcp-core-closure
kind=finding
created=2026-12-25T15:28:14Z

# Leftovers of the documentation alignment (pm-mcp-core #1246): outdated comments and class names

Minor. Each point was re-read on 2026-12-25 at `402609c59`. Nothing changes behaviour; no point needs a plan of its own. They fit as text work beside a deliverable that touches the same file.

## Comments that are wrong

1. `GitHubOperation.RUNS_CANCEL`: says the App's permission list in the specification lacks `actions: write` and names `actions: read` only. Credentials & Enrolment 01 lists `actions: write` for exactly this cancel.
2. `GitHubOperation.GRANTED_READ`: speaks of four granted reads and counts `ci.labels` among them. `LABELS_READ`, right below, carries `ci.labels` with its own permissions; three reads are left.
3. `ReportKind`: the owner of each kind is a plan id, in the Javadoc and as the third constructor argument. Ten of the plans named are archived; PLAN-CL-13 and PLAN-CL-60 are open. "This plan" in the class comment has no referent any more. The argument is code: whether it is dropped or names the producing class is the plan's to settle.
4. `core.profile.stage` package-info: "the runner of PLAN-V2-148" should name the runner's package, `runtime.verify` of `pm-runtime`.
5. `SshAgentResolverTest.realSshGOutputFixture`: display name, method name and message say "real", while the fixture `ssh-g-example-test.txt` is for the invented host `example.test`. The fixture also holds the line `user oliver`, a real user name; a neutral one does.
6. ADR `workflow-verify/047`: cites `CompiledInvariants` by line (`:924`, `:926`) and names `reference.startingStates()`. The method stands at `:1125` and starts from `referenceStartingKeys()`.

Wider: 163 lines in 99 production Java files carry a plan id. Most are only a reference to where a rule came from (`HoldActs`, `SubprocessJobRunner`). Whether they go is a rule for the epic, not decided here. The refusal text of `MetricsRecorder` is in the message `spec-code-deltas-001.md`, point 8.

## Class names in the documents that exist nowhere

No file of these names is in pm-mcp-core or on `main` of plan-marshall-mcp (`e4ee442`).

7. `ConfidenceAggregator` (Phase Workflows 01 and 03, Model Work 11): the computation is built, as `RefineSubmission` with its fixed weights. The documents take that name.
8. `PricingWeights` and `MigrationTriggerMinimums` (Phase Workflows 05, Workflow DSL 07, a guard in the phase-workflows watch): no code computes priced units or evaluates the migration triggers. The documents describe the constants without a class name until there is one.
9. `MergeOutcomeMappingTest` (Store Schemas 02, watch items in store-schemas and model-work) and `ReleasedStatesMigrationTest` (Workflow DSL 07): tests stated as if they ran. Either they are written or the sentence says what has to be tested.
10. `DefaultUnitInvariantTest` (Workflow DSL 04 and 08, Store Schemas 13, workflow-dsl watch): owed to plan-marshall-mcp and registered in `owed-outside.adoc`. The name is right, but the present tense "verifies at build time" is not true yet.
