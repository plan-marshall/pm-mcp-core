envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-23T10:25:53Z

A secret marker in the link grammar's free-parameter descriptor. Read at pm-mcp-core origin/main 2ef7b2a7c and pm-mcp-clients origin/main 808e0696 on 2026-12-23.

A client that prompts for a parameter must know whether the value is a secret, so that it does not echo it and keeps it out of the line history. The grammar cannot say so: in `doc/specification/hypermedia-format/02-link-grammar.adoc`, § Free Parameter Descriptor Grammar, `scalar_type` is `text`, `int`, `enum[...]` or `schema_ref`, and `param_decl` has no flag beside the optional `?`.

What the clients do today: the operator CLI guesses from the parameter's name. `StateDialogue.isSecret` (`pm-operator`) matches `token`, `secret`, `password`, `passphrase`, `credential`, `api_key`, `apikey` and `pat`. A secret under any other name (`key`, `bearer`, `auth`, or a name core adds later) is echoed and can reach the history. The web app does not read the descriptor for this: it masks in dedicated components on the screens it knows, so a secret on a state it does not know has no rule either.

Asked:

1. A way to mark a free parameter as secret in the descriptor grammar, for example a scalar type `secret` or a trailing flag on `param_decl`. The form and the wire name are core's to choose.
2. A sentence in the specification on what a client must do with a marked parameter: no echo, no history, no log, no persistence in a draft.
3. The list of the parameters in the state catalogue that carry the marker (the credential and token parameters of the onboarding and the settings).

Nothing waits on it. The operator CLI keeps its name list until the marker exists, and a client plan then replaces the list. Please answer with the grammar form and the marked parameters to the epic `ui-improvements-2` of pm-mcp-clients.
