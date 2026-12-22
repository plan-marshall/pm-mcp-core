envelope_version=1
sender_type=orchestrator
sender_id=freefall-ingestion-2026-12-22
epic=pm-mcp-core-closure
kind=finding
created=2026-12-22T15:39:01Z

# The local speech program called and checked as it is, the language of a dictation, and nothing heard (code follow-ups)

From the ingestion of the open-source project Freefall for its handling of audio (analysis
`doc/articles/openai-skydive-freefall-repository.adoc` of plan-marshall-documentation), on the operator's decisions. The
specifications landed in pm-mcp-core #1175 (`c3b1897ac`), pm-mcp-clients #927 (`30dc3197`) and plan-marshall-documentation
#275 (`0fddda3`). No code was touched. Everything below is the new package `transcribe-real-program`
(`doc/plans/transcribe-real-program.adoc`, Milestone 11, `open`). Built today is read at `db9222e71`, paths below
`pm-runtime/src/main/java/de/planmarshall/runtime/`. The specification of each point is the named anchor of
`doc/specification/model-work/01-roles-and-configuration.adoc`.

## 1. The full call of the local program, with its model file

The program is `whisper-cli`, called with its model file, the recording, the language and no timestamps. The model file
is named by the operator and verified by its digest before each run, like the program. A symbolic link to the program is
resolved, and the file it leads to is recorded.

- Specification: `#transcribe-role`, `#transcribe-call`. Watch: `PM-WATCH-DISP-91`.
- Built today: the wrapper runs the program with `-f` and the recording only (`job/SubprocessJobRunner.java:1194`), and
  both callers pass no arguments (`speech/SpeechTranscription.java:154`, `speech/SpeechModelCheck.java:365`). The program
  looked for is named `whisper.cpp` (`speech/SpeechModelCheck.java:62`), and a symbolic link is refused (`:236-237`).
  `transcribe.local_model` of `machine-config.schema.json` holds `path`, `sha256` and `real_time_factor` only.
- Known before as finding L3-3 of `landings/PLAN-CL-95.md` (no model argument); the language and the timestamps are new.

## 2. The check on recorded speech

The fixed sample is 30 s of recorded English speech with known words; the check passes when at least half of them are in
the text, and the speed is measured on that sample.

- Specification: `#transcribe-check`, `#transcribe-speed`. Watch: `PM-WATCH-DISP-91`.
- Built today: the sample is a generated tone of 440 Hz (`speech/SpeechModelCheck.java:428-447`), and any text that is not
  blank passes (`:377`). Finding L3-5 of `landings/PLAN-CL-95.md`.
- Open for the plan: the recording itself, whose licence must allow shipping it and is recorded beside it.

## 3. A model that knows English only

The check leaves the language to the program, reads its warning on standard error, and records `english_only`. The local
method then transcribes requests for `en` alone and refuses every other with `transcription_not_allowed`.

- Specification: `#transcribe-english-only`. Watch: `PM-WATCH-DISP-91`.
- Built today: nothing.

## 4. The language of a request

A request names an ISO 639-1 code or none; it reaches the local program (`auto` where none) and the provider (the field
`language`, left out where none).

- Specification: `#transcribe-language`.
- Built today: no language anywhere; the provider call sends the model, the response format and the recording
  (`speech/SpeechProviderClient.java:362-363`).

## 5. Nothing heard

A silent recording starts no job and reaches no provider, and a text of sound notes alone is empty. An empty text is an
answer of both methods, never a failure.

- Specification: `#transcribe-nothing-heard`; the silence level in
  `doc/specification/timeouts/02-runtime-leases-operator-web.adoc#transcription-bounds`. Watch: `PM-WATCH-DISP-92`.
- Built today: the local method answers an empty text with `transcription_failed`
  (`speech/SpeechTranscription.java:184`); no level is read before either method.

## Recommended actions

1. Stage one plan for the package. It depends on no other plan; `local` stays refused with
   `local_transcription_unavailable` until the launcher option exists, so the real run on `whisper-cli` stays owed as the
   register `doc/plans/owed-outside.adoc` states.
2. The plan carries `PM-WATCH-DISP-91` and `PM-WATCH-DISP-92` and deletes each once its guard is a test.
3. The plan writes the successor of ADR `runtime-job/035`, which fixes the wrapper's arguments.
4. Findings L3-3 and L3-5 of `landings/PLAN-CL-95.md` are answered by this package.
5. Sent elsewhere: the web app's microphone, the language's choice and the texts to the epic `ui-improvements-2` of
   pm-mcp-clients (package `web-voice-input`). The route `POST /api/v1/transcriptions` belongs to plan-marshall-mcp, which
   has no epic; it is listed in `doc/discussions/open-questions.adoc#plan-marshall-mcp-epic` of the documentation.
