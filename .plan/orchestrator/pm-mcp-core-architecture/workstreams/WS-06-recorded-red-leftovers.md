# WS-06: Recorded-red leftovers

epic: pm-mcp-core-architecture

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-06-recorded-red-leftovers.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns what the re-read of the open layer-3 minors on 2026-12-23 found worth building: how a red gate is recorded when a baseline warning stands beside coverage debt (PLAN-AR-23 L3-2), when a second red run of one tree shows other base failures (PLAN-AR-28 L3-1), and what is kept of the cause when a settlement step fails (PLAN-AR-23 L3-3). It opens no new scope; the other ten findings are accepted in `closing-register.md`. Since 2026-12-24 it also owns PLAN-AR-30, the major the landing of PLAN-AR-29 brought up: a failure that is already on the base is not recognised when the run time or the test counts differ; the same plan corrects three false sentences that reading found. Since the landing of PLAN-AR-30 it also owns PLAN-AR-31: what may explain a red as the base's (the two majors of that landing), and four points the re-read of all older minors of the epic raised on 2026-12-24: the test filter the settlement does not check, a dimension that is named nowhere, the Maven dependency tree that is lost over one line, and the Gradle job key. Since the landing of PLAN-AR-31 it also owns PLAN-AR-32: the proof that every failure of a log is filed, for npm, Python and several failing Maven modules, without which a failure of the base is blamed on the plan. Since the landing of PLAN-AR-32 it also owns PLAN-AR-33: runs that broke off and still look complete, and the shipped npm and Python commands whose output never gives the proof. It closes when the five plans have landed. On 2026-12-26 PLAN-AR-33 also took the gates without tests (the operator's answer: the scope of the command says what they examined), the missing success line of ruff and mypy, and five open minors in the same code.

Since 2026-12-26 it also owns PLAN-AR-34, the last leftovers of the epic: a domain rule on a file, which never holds today, and the tests its landings recorded as too weak.

Since 2026-12-29 it also owns PLAN-AR-36: the tests stop reading the specification, because a specification changed ahead of the code turned `main` red. And PLAN-AR-37: the commands a project names itself, without which no Python project builds. And PLAN-AR-38: a gate that consists of several jobs, for two build systems. Since the split of 2026-12-30 it also owns PLAN-AR-39 (what the parsers and the scan of PLAN-AR-36 miss, out of PLAN-AR-37) and PLAN-AR-40 (standalone npm packages, out of PLAN-AR-38). Since the landing of PLAN-AR-37 it also owns PLAN-AR-41: the check for another package manager stops npm alone, is bounded, and lets the package at the root run. Since the landing of PLAN-AR-39 (2027-01-01) PLAN-AR-38 also takes the forms of ruff that plan did not read. Since 2027-01-02 it also owns PLAN-AR-42 (a red run ends an older green, out of the landing of PLAN-AR-38) and PLAN-AR-43 (a job names its module by its path, out of the landing of PLAN-AR-41). What the landing of PLAN-AR-42 left went into PLAN-AR-40.

## Surface

`core.build` (`BaselineRedRow`, `FailureFingerprint`, `BaselineVerdictEngine`, the output parsers), `runtime.job` (`ChangeLedgerRowStep`, `SubprocessJobRunner`), one Javadoc of `runtime.log`, `core.discovery` (`MavenDiscoveryOutputParser`, `GradleDiscoveryOutputParser`, `DiscoveryJobKey`) and `core.domain` (`DiscoveryJobOutput`), the shipped catalogue `build-systems.json`, their tests, developer guides and ADRs, and the job-runtime specification of the gate honesty.

## Plans

- PLAN-AR-29-recorded-red-leftovers
- PLAN-AR-30-baseline-match-of-timed-lines
- PLAN-AR-31-evidence-of-a-baseline-red-and-honest-discovery
- PLAN-AR-32-completeness-evidence-for-every-build-system
- PLAN-AR-33-failure-evidence-of-the-shipped-npm-and-python-gates
- PLAN-AR-34-domain-file-rules-and-tests-that-pin-their-rule
- PLAN-AR-35-a-gate-is-judged-by-the-command-that-ran
- PLAN-AR-36-no-test-reads-the-specification
- PLAN-AR-37-the-commands-a-project-names-itself
- PLAN-AR-38-a-gate-may-consist-of-several-jobs
- PLAN-AR-39-what-the-parsers-and-the-scan-miss
- PLAN-AR-40-a-standalone-package-has-its-own-commands
- PLAN-AR-41-the-package-manager-check-stops-npm-alone
- PLAN-AR-42-a-red-run-ends-an-older-green
- PLAN-AR-43-a-job-names-its-module-by-its-path
