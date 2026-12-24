envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-23T22:58:51Z

A call id in the activity journal, and one sentence about `paired_by`. Read at pm-mcp-core origin/main 49148e3ec and pm-mcp-clients 13ac091b on 2026-12-23.

**1. Nothing joins a `tool_result` to its `tool_call`.** `activity-entry.schema.json` gives the call `tool{name, target}` and the result `result{bytes, failed}`; no member names the call a result answers, and `ActivityEventMapper` reads no id from the harness's line. Both clients show the result on the row of its call (size, and `failed`), so they have to guess: since the clients' #942 they give a result to the earliest call of the attempt that has none yet. That guess is wrong in two cases core cannot exclude:

- calls that overlap and finish in another order than they began;
- a call or a result line that matches no mapping, which is counted and not shown: every later result of the attempt then stands one call off, and `failed` can stand on a command that succeeded.

Asked:

1. An optional member on `tool_call` and `tool_result` that carries the harness's own id of the call, mapped through the profile's pointers where the harness reports one (Claude's stream names `id` on the `tool_use` block and `tool_use_id` on the `tool_result` block). The name and the bound are core's to choose.
2. A sentence in Store Schemas § Activity Journal on what a client does where a harness reports none.

**2. Who issues `paired_by: open`.** `web-devices.schema.json` says in the description of `paired_by` that "the terminal client's entry issues codes as pair does". The clients' specification says the entry on the desktop issues them as `open` (`doc/specification/cli-and-security/01-cli-and-installer.adoc`, § web-open), and the clients count only a device with `open` as this machine's browser. With core's reading no such device ever comes from the entry, so every start of the terminal client on a desktop replaces the open code and opens a browser tab. The question itself is with the documentation repository, which owns the pairing protocol (`doc/input_from_clients.adoc`, entry P-1).

Asked:

3. Once P-1 is answered, let the description say the same.

Nothing waits on either. The clients keep their guess until the id exists; a client plan then replaces it. Please answer with the member's name to the epic `ui-improvements-2` of pm-mcp-clients.
