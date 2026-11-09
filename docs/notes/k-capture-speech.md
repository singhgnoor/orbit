# (k) Quick capture — speech

**Engine choice (QC0 decision, taken on "go").** `preferOnDeviceSpeech = false` by default: the default service (Speech Services by Google) first, the same as the in-app hold-to-talk, because it keeps names and acronyms better. On-device (`createOnDeviceSpeechRecognizer`) is used when the setting is on, or automatically when the phone is offline or Google fails with a server/network error before any words arrived. `speechServiceComponent` (picker in Settings) overrides the default service. Default language `en-IN`.

**Segments, so a pause really saves.** Engines end themselves ~0.3–0.65 s after the last partial, which is shorter than the brief's 1.5 s. So an engine `Final` is a *segment*: `AndroidSpeechSource` appends it and restarts listening straight away (~150 ms on Google). The session only finishes when our own **1.5 s with no new partial** timer runs out (RMS isn't used: on-device sends ~2 RMS events/s). Then it emits one `Final(allSegments)`. The transcript shown is `segments + current partial`.

**Nothing heard.** No partial within 6 s of the first `Ready` → `Error(NO_MATCH)`. An engine `NO_MATCH`/`SPEECH_TIMEOUT` with nothing heard yet also restarts listening until the 6 s rule fires; with words already heard it finishes as above.

**Errors.**
- Errors arriving *before* `onReadyForSpeech` are held for 500 ms; if a ready follows, they're ignored (QC0: Google's spurious `11 SERVER_DISCONNECTED`).
- Network/server errors (1, 2, 4, 10, 11) and language errors (12, 13) on Google → retry once on-device. 13 on-device → retry on Google. A second failure → `Error(NETWORK|CLIENT)` → typing with the words kept.
- `BUSY` → typing. `INSUFFICIENT_PERMISSIONS` → `PERMISSION`.

**Hygiene.** Main thread only. `destroy()` on stop. Stray trailing `\` trimmed from results. No audio is ever stored, no new network calls by Orbit (the system service may use the network).

**Fake.** `FakeSpeechSource` replays a script (sample sentence / nothing heard / network error) for Debug and tests, picked via a debug-only setting.
