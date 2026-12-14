envelope_version=1
sender_type=orchestrator
sender_id=ssh-keys-ingestion-2026-12-14
epic=pm-mcp-core-closure
kind=finding
created=2026-12-14T20:39:07Z

# SSH signing of a CLI-variant git job (code follow-ups)

Where it comes from: the analysis `doc/articles/ssh-keys-ai-era.adoc` of plan-marshall-documentation, an ingestion of
a Medium article that recommends keeping SSH keys in a password manager's agent or in secure hardware instead of
`~/.ssh`. It landed with pm-mcp-core #936 (`7d1c3642`) and plan-marshall-documentation #243 (`2396053b`). No code was
touched. The specification anchors below state the rules; this message restates none of them.

## The decision and its code

### SSH signing reaches the agent `ssh` resolves (Milestone 4, package `job-confinement-and-environment`)

- Target: a CLI-variant `git` job that signs with SSH has on its socket list the agent socket that `ssh` resolves for
  the remote's host (the `IdentityAgent` socket where the operator's SSH configuration names one, `SSH_AUTH_SOCK`
  otherwise), which the enrolment records from `ssh -G <host>` run as a job. A signing path that needs a device node or
  an OS service the confinement does not grant fails the verification job, and the setup names the cause. A presence
  wait is bounded by the job budget.
- Specification: `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc#cli-ssh-signing`;
  `doc/specification/job-runtime/02-confinement-and-environment.adoc#pathname-sockets` (the socket list of a `git`
  job) and the `SSH_AUTH_SOCK` row of the Job Environment; watch item `PM-WATCH-CLI-32` (its guard lists the value
  forms of `IdentityAgent`, the missing socket and the FIDO key without an agent); roadmap item of Milestone 4 in
  plan-marshall-documentation.
- Built today (`origin/main` at `7d1c36422`):
  - `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java:381-394`: `addAgentSockets`
    lists only the `SSH_AUTH_SOCK` of the enrolment's captured login environment (`:383`). Its Javadoc names a
    repository that signs through an agent the login does not name as the residue of ADR `runtime-job/022`
    (`pm-runtime/doc/adr/runtime-job/022-the-socket-list-bounds-connect.adoc`). That residue is now specified.
  - `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java:262-265`: the `git` rows pass
    `SSH_AUTH_SOCK` as captured.
  - No Java code runs `ssh -G`, reads `IdentityAgent`, or runs the CLI variant's verification command
    `git ls-remote`.

## Recommended actions

1. Carry the socket-list part (recording the resolved agent socket at enrolment, and composing it in
   `addAgentSockets`) in the plan that owns the open tasks of `job-confinement-and-environment`, or stage it as a small
   plan of its own beside PLAN-CL-73. The epic decides the cut.
2. The plan carries `PM-WATCH-CLI-32` and deletes it when its guard test is in place.
3. Naming the cause in the setup belongs with the verification command of the CLI-variant git integration. Where no
   plan builds it yet, the item waits for that plan and is recorded as owed; it holds no emit.
4. Nothing is owed to `pm-mcp-clients`: the launcher applies the socket list it is given (`exec-socket-list`), and the
   Seatbelt profile uses the same list.
