# Landing Analysis: PLAN-V2-149 — the rest of the confinement package: proxy rules, record and report, self-check (shipped; one layer-3 defect reported, residue staged in PLAN-V2-198 D5)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #765 (merge commit `69595c5c5`, 2026-12-06T00:35:30Z; 41 files, +2418 -158)

> Landing record, written by the `analyze` verb on 2026-12-06 (twenty-sixth pass) from the lane's landing message
> `rb-v2-149-confinement-records-and-checks-001` (a lead, not a fact), the merged diff at `69595c5c5`, the review numbers
> re-read through `runbook_lane review-gate --pr-number 765` (0 unresolved threads, 0 body findings, `merge_allowed: true`,
> equal to the landing) and one read-only three-layer leaf. The orchestrator re-read the defect and the load-bearing
> majors at their lines (below). The harness is `opencode` with `guard: none`; no mutation log id and no build job id was
> re-run. The message is incomplete: `total_tokens` and `plugin_version` are `unknown`. `pm-mcp-clients` was not read.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the proxy's name and address rules | shipped; **"name before resolution" is not true for colon text (L3-1)**; the tests do not meet "each refusal class with a matched control" (L1-2) | `WorkerEgressProxy` Resolver seam, `address_not_public`, connect to the checked address (`:74-75`), `AuditEvent.egressRefused` with a reason; refusal vectors correct at `:491-511` |
| D2 the record and the report | shipped-as-specified in code | `JobRecord.java:675-682` (confined needs ABI 3, `partial(abi=2)` needs 2), `seccomp` in record, codec and schema (`:199-200`); `LaunchReport` real shape; the real-output test is a synthetic shape, not a recorded `pm-exec` output (minor) |
| D3 the self-check runner | shipped as a port with no caller | `SelfCheckResult`, `ConfinementSelfCheck`; zero-line, budget and cleanup-after-failure paths untested (minor) |
| D4 the CLI git identity | **removed from the package by the operator's answer; the commit `4b7e65646` changes only the package file** | no `pm-provider-git` change in the diff; the CLI half is owed to "the plan that builds that variant", which does not exist |
| D5 documentation and bookkeeping | shipped, one false sentence (L2-1) | ADRs `runtime-job/023`-`025`, guides, watch items, Traceability, log doc |
| D6 (a)-(e) the PLAN-V2-146 residue | shipped | credential rule on the write set, project-root grant, hook flag cell, socket values, single `finally` in `warm`; (f) stays residue in the package file, as the spec allows |

`OutboundCallsArchTest` and its exception map are untouched (true). The diff is 41 files, under the valve. About ten files
are outside the spec's Expected Surface (the two new production classes and their tests, `WorkerEgressProxyAddressTest`,
`SubprocessJobRunnerTest`, `BuildOutputParserTest`, `core-store.adoc`, `runtime-worker.adoc`, `store-schemas/10`,
`doc/log-messages/pm-runtime.adoc`); none is problematic in kind.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`); it read the code, tests, ADRs
  and guides, ran no build and did not read `pm-mcp-clients`.
- **Verdict:** layer 1 and 2 findings (six majors in all with layer 3; no blocker), one security-relevant defect.
- **Orchestrator re-reads** (at `69595c5c5`): `WorkerEgressProxy.java:250-270, 295-320, 545-580, 485-512`, `:74-75`;
  `JobRecordSchemaParityTest` (`allOf` size at `:158`); the package file's Remaining bullet; the public controls of
  `WorkerEgressProxyAddressTest` (`:60-86`); the review numbers.

### Layer 3 — Correct (the defect; reported at once, not staged)

**L3-1 (major, security, confidence 70). Colon-containing request text is passed to `InetAddress.getByName` before admission.**
`Destination.parse` (`:558`) calls `asLiteral`, which for any host containing `:` runs `InetAddress.getByName(host)`
(`:570`); `handle` parses at `:258` and admits only at `:263`. A text such as `a:b.attacker.example:443` that is no IPv6
literal falls through, in the JDK, to a name lookup, so a worker can send a chosen label to the machine's resolver even
though the destination is then refused as not admitted. That is the channel the specification
(`job-runtime/02` § Name Resolution) says to close ("never resolves a refused name"), and the landing's "colon text as an
address ... no name fallback" and the guide's "matches by name before it resolves anything" are false for this input
class. No test sends colon text that is not an IPv6 literal. The JDK behaviour is the leaf's reading of the JDK source,
not a run. **Recommendation** (confidence 70): parse IPv6 literals without `getByName` (a literal parser of the eight
groups and the IPv4 tail), or refuse a colon host that is not bracketed or not a valid literal before any lookup, with a
test through a recording resolver and a system-resolver observation. A plan only on the operator's word.

### Layer 1 and 2 majors (kept as residue, PLAN-V2-198 D5)

| Id | Claim | Verdict | Evidence |
|----|-------|---------|----------|
| M2 | Each embedded-IPv4 class has no matched public control; the guide's "every non-public class with its matched public control" is stronger than the tests | checked, **major: tests that cannot fail** (confidence 80): deleting `invert(...)` at `:496` keeps the suite green (the vector reads 245.255.255.254 uninverted and is refused anyway); IPv4-compatible `::/96` (`:507-509`) and IPv6 multicast (`:478`) have no vector; the CIDR edges have no control | `WorkerEgressProxyAddressTest` controls `:85-86`; the mutation cited (15 failures) matches no vector count (16) |
| M3 | "Connects to the address it checked, never the name again" is proven only at the `TunnelConnector` seam | checked, **major** (70): `DIRECT_CONNECTOR` (`:74-75`) is used by no admitted-tunnel test; changing it to `address.getHostName()` stays green | `WorkerEgressProxyTest.connectorTo` ignores its address |
| M4 | The non-public IP-literal path has no cell | checked, **major** (75): `checkAddress :301-303`; only the public `2001:db8::1` is exercised | `ipLiteralSpellings` |
| M5 | The two new ABI rules are not parity-tested in either schema file | checked, **major** (60): `assertEquals(4, allOf.size())` at `JobRecordSchemaParityTest:158` is the only read; `LaunchReportSchemaParityTest` has none; the `egress` enum is compared with a test literal | the two schema files `:199-200`, `:20-21` |
| M6 | The package file says Task 8 and the git identity are "staged and delivered as PLAN-V2-149" | checked, **major: false claim** (85): Task 8 is "Not here" in the spec and the identity was removed in the same PR | `doc/plans/job-confinement-and-environment.adoc` Remaining, first bullet |

## Minors kept here (no deliverable)

L1-4 (the real-output test parses a synthetic shape), L1-5 (ADR 024 decides "runtime accepts, clients are told" with no
operator answer and no record that the clients were told; the spec called it ask-at-refine), L1-6 (D3 zero-line, budget
and cleanup-after-failure paths untested; evidence order `none`), L1-7 (the D4 commit is documentation only), L1-9, L2-4
(`toLowerCase(Locale.ROOT)` against "ASCII case-insensitive"; no collision is reachable), L2-5 (the guide says
`partial(abi=1)` is no report of the current launcher, ADR 024 says `pm-exec` still emits it and the report is refused as "no
report": "fail-closed" is at best fail-unrecorded; `pm-mcp-clients` unread), L2-6 (`ConfinementSelfCheck` creates `read/`
and `write/` and never passes them to the launcher), L2-7 (the `signal` check has no accessor and no effect; the result
line's shape exists only in Javadoc and ADR), L2-8 (`egressRefused` accepts any reason string; no `pm-core` test covers
the overload), L2-9 ("no failure path leaks a worktree" is over-strong when `offers.offer` throws after a start), L3-8 (no
test with a public and a private address in one answer; folded into D5 (a) as the two-address cell), L3-9 (IPv4-translated
`::ffff:0:a.b.c.d`, 192.0.0.0/24, 198.18.0.0/15 and the documentation ranges are admitted as public; none is in the
spec's list), L3-10, L3-11 (`destroyForcibly` kills only the launcher; the log is read unbounded), L3-12 (`refusesSocket`
shared by `denied()` removes a carve-out for a directory or bus `DOCKER_HOST`), L3-13 (D6 test gaps: no symlink cell, no
"contains ~/.ssh" cell, the warm-owner branch for an empty start untested), L3-14 (`PM_RUNTIME-158` is shared by four
sites; the three new write-set tests do not assert it), L3-15 (`drainHeaders` has no total bound; availability only).
Evidence form (R10): the credential/hook mutation log `db57671934…` covers three mutations with three failures where at
least five cells are expected; D1 has one mutation (15 failures against 16 vectors) and the NAT64 /48 fix of the review has
none; D2's ABI rules have none; D3 has none.

## Conformance to the Project's Own Rules

- **R10** met in part: the proxy and the schema rules rest on one whole-check mutation each (M2, M5). **R14**: the guide and
  the package-file sentences of M2, M6 and L3-1 are stronger than the code. **R19**: about ten undeclared files. No other
  break found; the lane's shell use (`grep`, `ls`, one chained `git add && git commit`, one daemon-log read) is named in
  its own message.

## Metrics and Anomalies

- Review numbers 0/0/0, Sonar 0 at the final head (25 findings fixed earlier); CodeRabbit (required) refused on its quota
  four times and reviewed after a reopen (PR #758 closed and reopened as #765); Sourcery refused (diff over its limit).
- Tests at the final head 14 092 (up from 14 022); one `LspClientTest.stubborn` timeout green on retry. Self-review:
  round 1 `budget-exhausted` per the step list, round 3 found no merge blocker.

## Routing and Merge Behavior

Merged through the queue after `merge_allowed: true` at `ccb8eb71b`.

## Reconciliation Actions

- [x] Landing record written; review numbers re-read; the defect and the load-bearing majors re-read at their lines.
- [x] The five majors M2 to M6 staged as PLAN-V2-198 D5 (tests and one document; no production change).
- [x] Row set to `shipped`, message archived, pair moved to `queue/archive/`, `plans/archive/`.
- [ ] **Pending with the operator:** whether to stage the fix of L3-1 (the colon-text lookup), and where.

## Follow-Ups

- PLAN-V2-198 D5 (staged, not emitted). 198 now has five deliverables and carries an ask-at-refine decision of its own.
- L3-1: the fix touches `WorkerEgressProxy`, which PLAN-V2-148 (running) reads for its egress stage.
