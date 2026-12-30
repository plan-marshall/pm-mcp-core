envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-3-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-29T20:59:40Z

Five open points between the contract of the clients and the engine. Read at pm-mcp-core origin/main `6a96ec270`, plan-marshall-documentation `cfcf636` and pm-mcp-clients `6906df1db` on 2026-12-29, by reading only; nothing was run. Filed on the operator's word.

The first two hold a staged plan of the clients back. The others hold nothing back yet.

1. **Tool calls inside a message are not recognised.** `harness-profiles/01-profile-schema.adoc` says that `claude` maps the `tool_use` blocks of an `assistant` line and the `tool_result` blocks of a `user` line. The schema has one `kind_pointer` for the whole line, and `ActivityEventMapper.event` gives at most one kind per line. The mappings in the clients' shipped profiles for `claude` and `opencode` match no recorded line with a tool call, so the activity shows no tool rows. How does a profile select a block inside a line, and how does one line give several entries (a text and two calls; for OpenCode 2.x the call and its result in one `tool_use`)? The clients propose an optional pointer to an array of blocks, with the kind read per block, and more than one kind per line. The profiles are the clients' and follow the answer. Waits for it: `PLAN-UI3-21` of the clients.
2. **The body of an answer.** `question-answer` (`hypermedia-format/02-link-grammar.adoc`) has, per part, the chosen `branch_key` values or the `value`, own words and a note. The clients found no names for the members of the JSON body. What are they called, and is the choice always a list, also for a part of the type `one`? The clients propose `parts[]` with `part_key`, `branch_keys[]` or `value`, `own_words` and `note`. Waits for it: the answer to a part with several options, which the terminal client cannot send today (`PLAN-UI3-9`).
3. **What a drain still waits for.** The status names who asked, whether it can be withdrawn, what follows and when the timeout ends, and `runtime.draining` is announced once. The clients' design shows what still runs, as a list that gets shorter; only their mock runtime serves such a list. Does the status name the work a drain still waits for, and which event tells a client to read it again? The clients propose the list in the status, and `runtime.draining` sent again when it changes. If neither is wanted, they drop the list from their design.
4. **The place of a piece of a reply.** `chat.turn.delta` carries the next piece of the text, and a turn being written is read with its text so far. A client opens the stream before it reads the chat, so a piece can be in both: the web app appends it, the terminal client guesses by the overlap, and only the whole text at the end corrects it. Can the runtime supply an `offset`, the length of the text before the piece, and in which unit? The event catalogue is the clients'; they add the member once the engine can supply it.
5. **The address of the vendor's tracker.** The operator files a released lesson on the vendor's tracker (`store-schemas/10-job-and-lesson-records.adoc`, Upstream Release); no address is named, and the terminal client holds it as a constant. Where is the address stated, or does the answer of a release carry it?

What the contract should state is asked in `doc/input_from_clients.adoc` of the documentation, entries R-2, S-2, U-1, C-4 to C-6, D-2, A-2 and E-2.
