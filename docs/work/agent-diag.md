# Pomo cloud chat: what really answered, and what changed

Branch `local/agent-tools` (local only, never pushed). Phone: Redmi Note 8 Pro, serial 79orjjxczl79lj75, installed v1.7 release build.

## How this was measured

The installed app is a signed release build, so a debug build cannot update it (INSTALL_FAILED_UPDATE_INCOMPATIBLE) and `run-as` is closed.
So the diagnosis build is the release build made with `-PaiDiag=true`. That flag turns on `AiDiag` (tag `PomoAi`, level W, because the release rules strip Log.v/d/i). Without the flag nothing is logged.
It never writes the person's words: only lane names, model names, sources, exception types, row counts.
In a diagnosis build, each app start also runs a probe with fixed test sentences (App Check token, a plain call, a tool call, a Live connect without microphone, and the agent loop against a stand-in phone). Nothing from the real phone is sent.

## Findings

1. The cloud is reachable and answers. Probe on the phone: App Check token `ok=true`, plain request answered by `In Cloud`, a tool request returned a function call (`open_app`), Live connect with `gemini-2.5-flash-native-audio-preview-12-2025` succeeded.
2. App Check: logcat shows `Debug token was rejected by server` and `403 App attestation failed` for token 82935747-8af1-49c2-a7ef-7686f64d6188. That token is not registered in the project. Requests still go through today, so the project is not enforcing App Check yet. If enforcement is switched on, chat, widget builds and Live all fail at once.
3. This phone has no Gemini Nano, so the on-device lane answers "unavailable" at once. Every ask then went one of these ways, none of them a model answer:
   - LocalParser (lane 1) took it. It also took requests it misread: "set a 20 minute limit on it" matched the timer rule and would have started a 20 minute timer.
   - The consent card `Warm.ASK_CLOUD` ("I'd need my cloud helper for this. Send just this question?"), instant and fixed text.
   - `HINT` when the on-device JSON was unreadable.
   - After consent, the cloud lane read only the first function call, never sent a result back, cut the text to 400 characters, and the persona said "one or two short sentences".
4. Any cloud failure (App Check, offline, quota, timeout) was turned into the fixed line `Warm.CANT_REACH` with an "on phone" chip, so an error looked like a reply.
5. Row counts, kept across every `install -r` (counts logged by the new build at start; the build before it logged nothing, so there is no count from before the first install): `events` 11202 to 11279 (the phone kept collecting), `messages` 26, `threads` 1, `memories` 2, `limits` 1, `haunted` 1 to 2 and `widget` 0 to 3 (the owner used the phone between installs). Nothing was lost.
6. Live voice (Talk in the quick menu): `VoiceSession.start()` returned a fixed line on any exception and logged nothing, and the quick menu has no place to show that line (it only went to Settings). Fixed: the reason is logged (diagnosis builds), failures are told apart (refused by the cloud, offline, other) and said on home. The model id `gemini-2.5-flash-native-audio-preview-12-2025` is listed in the Firebase AI Logic Live API docs and the connect probe worked, so the id is not the cause. The remaining step (audio session and microphone) needs the owner to tap Talk once; see the report.

## Fixes

- Cloud failures are classified (`CloudFail`: denied, offline, quota, timeout, model, other) and shown as an error with the reason, without an "on phone" chip.
- The cloud lane is now a real agent loop (`AgentLoop`): model call, run the tool on the phone, send a `FunctionResponsePart` back, repeat up to 6 rounds, then the model's own final text, up to 2000 characters. System instruction in `ChatPrompts.AGENT_SYSTEM` lets it answer real questions in full.
- Requests with several parts skip the offline parser and go to the agent when the cloud is set up.
- Privacy: the model only ever hears `CloudResult` (a fixed status word and a count). Usage, notes, memories, notifications, app, widget and connection names are drawn on the phone and never returned.
- Every tool that changes something becomes a Confirm card; the loop never runs it. The same card is never posted twice.
- Found by the live probe, not by unit tests: the Gemini Developer API rejects the role `function` for tool results ("Role 'function' is not supported"). Results go back with role `user`.
- 23 new tools (36 declared with the old ones), see the report for the list.
