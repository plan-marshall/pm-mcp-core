envelope_version=1
sender_type=plan
sender_id=rb-kit-07-kit-fetch-hardening
epic=pm-mcp-core-kit
kind=landing
created=2026-12-23T13:42:35Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-07-kit-fetch-hardening
epic=pm-mcp-core-kit
pr=#1192
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not named in the call
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=11
review_body_findings_handled=11
sonar_open_new_issues=0
```

# Landing: PLAN-KIT-07, hardening of the kit's fetchers and credential rule

Pull request #1192, merged through the merge queue as `0d00ff09c`. Final head `a138e675a` (merge of `origin/main`),
commits `bbfe8e5f1`, `a8b0210bd`, `2ef05adc4`, `72d7dbb58`, `858bd929c`. Worktree removed, branch pruned, main pulled.

## Standing rules

The spec has no First Instruction naming an epic `standing-rules.md` of its own; it cites the closure epic's rules.
Read: `pm-mcp-core-closure/standing-rules.md`, revision s6 (2026-12-22). Rules the spec binds: R10, R11, R12, R13. The
runbook applied R01, R02, R18, R20, R21 and R24 (owed outside).

- R11: ADR numbers `runtime-kit/006` to `010` checked against `origin/main` before the first commit and again after
  the merge of `origin/main` (highest there: 005).
- R12: one new record, `PM_RUNTIME-171` (`KIT_CREDENTIAL_STORE_FAILED`, WARN), in `RuntimeLogMessages`, listing
  regenerated.

## Deliverables

1. Credential rule: met. `SourceCredential.Entry` names scheme and host only; `credentialFor` returns the sealed
   `Lookup` (`Found`, `None`, `StoreFailed`), a failing store logs WARN 171 and sends nothing.
2. `ArchiveFetcher`: met. Digest of 64 lowercase hexadecimal digits; a time bound above 24 h is refused as
   `time_bound_invalid`; the archive is stored as `<sha256>.archive` by a hard link that never replaces a file;
   `OperatorProxySelector` is new and tested through a recording proxy fixture.
3. `AbsoluteAddressScan`: met. One linear pass in place of the pattern; offsets and lengths are UTF-16 code units,
   documented and tested with a supplementary character.
4. `KitFetchIT`: met. The guarded section is shared with a matched control in which one kit act moves both counters
   to 1.

All four in pull request #1192.

## Hypotheses

- `cui-http` 3.2 sets no proxy on its client: confirmed (bytecode of `HttpHandler`; the fixture recorded
  `CONNECT <host>.invalid:443`). Correction of the first wording: the JDK client takes the default selector when it is
  built, not per request.
- A huge `Duration` overflows: confirmed (`ArithmeticException: long overflow`; a bound of 300 years fetched with a
  dead deadline).
- The scan is quadratic on a long scheme run and on a long closer run: confirmed (5 s timeouts). The scheme run
  without any letter was linear already.
- Tests seen failing before the change: 21 failures in one run; the D4 guard seen failing with a fetch put into its
  section, then restored.

## Findings

- sonar_open_issues: 0 at `a138e675a`, count confirmed; quality gate OK, 98.4 % coverage on new code. The first
  analysis listed 4 findings of `java:S6878`, fixed in `72d7dbb58`.
- Self-review (fresh agent, code-reviewer persona): no blocker, 2 majors and 5 minors fixed in `2ef05adc4` (the
  selector is read when the client is built; a test that could not fail got a matched control).
- CodeRabbit (required), review of `2ef05adc4`: 1 inline and 5 body findings, all fixed in `72d7dbb58`.
- Sourcery (optional), review of `72d7dbb58`: 5 findings; 3 fixed in `858bd929c` (proxy port range, IPv6 proxy host,
  `select(null)`), 2 answered without a change (the installation is the assembly's part; `reason` is non-null by its
  type).
- `review-gate` reported `review_body_findings_total: 0`; my own count is 11 (6 CodeRabbit, 5 Sourcery), all answered
  in the threads and in one comment on the pull request.
- Builds: `verify -Ppre-commit`, `verify`, `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am`
  green at every pushed head, last at `a138e675a`. One red run before the first push: an assertion message of 16
  characters in `ReleaseLookupTest`.

## Decisions taken without asking

- `ReleaseLookup` and `ReleaseLookupTest`, files of PLAN-KIT-11, were touched at the call site of `credentialFor`
  only: the same defect lived there, and a failing store now fails the lookup without a request.
- A failing store is reported as `unreachable` (no new refusal code); the one new code is `time_bound_invalid`, with
  a largest bound of 24 h.
- The digest is strict lowercase; the archive's name is its digest plus `.archive`.
- Proxy: only `https` targets are proxied; `no_proxy` matches whole host names, case-insensitive and stripped; the
  proxy address is `http://host[:port]` with a port of 1 to 65535. An `https://` proxy address, which the schema of
  the setting allows, is refused, because the JDK client speaks cleartext to a proxy. Without a setting every
  request goes direct, and the selector is still to be installed.
- D4 in its literal reading: a shared section and a matched control.
- WARN identifier 171, the next free one; the gaps 104, 126 and 127 were left alone.
- ADRs `runtime-kit/006` to `010`, one per decision.
- `origin/main` moved in `.github/workflows` and the runbook file before the merge: merged as `a138e675a`, all gates
  passed again.
- Commits no required reviewer saw: `72d7dbb58`, `858bd929c` and the merge `a138e675a` (CodeRabbit is
  `review_complete_after_handling`; its review is of `2ef05adc4`). Sourcery saw `72d7dbb58`, not the two after it.

## Questions asked

None.

## Residue

- Owed outside (row in `doc/plans/owed-outside.adoc`): `plan-marshall-mcp` installs
  `ProxySelector.setDefault(OperatorProxySelector.of(...))` at the daemon's start, before any `HttpHandler` is built,
  also without a proxy setting, and reports an `https://` proxy address. Until then no destination class takes the
  operator's route.
- Owed to the milestone exit: user documentation of the `proxy` setting and of `time_bound_invalid`.
- `KitFetchIT.noKitActMakesNoRequest`: no started part knows the fixture's address, so its zero counts cannot catch a
  call to another host; only the ArchUnit caller check covers that.
- A second fetch of the same pin into the same directory is refused `unreachable` after its download.
- Branches no input reaches: `placeArchive` for an `IOException` other than a taken name and for a filesystem without
  hard links; `withoutBrackets` for a host with an opening bracket only.
- Executor 0.1.2311, lane 0.1.2313 (`skew`, last number only, distance 2).
- `total_tokens` and the effort are not known to the run; the call named no effort.
