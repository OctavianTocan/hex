# Walkie-talkie conversations (2026-12-31)

Owner reference https://x.com/eliagreenberg/status/2138607538514059445 describes a walkie-talkie mode for AI conversations at the user's own pace. The official X oEmbed text was accessible, but the original video was not accessible. This implementation deliberately makes each host-app conversation turn explicit. It does not access a provider, automate the target app, or send messages.

## Design and safety boundary

- Optional keyboard tool, independently selectable/pinnable. Tap or hold the microphone; stop/release; review the transcript before Insert or Copy draft. The editor remains the same throughout. No hidden or continuous listening, no recording export, no automatic copy/transcript storage or learning. Insertion checks both the exact original input connection/session and the normal non-sensitive field gate. Enter/Send in the host app is entirely the user's action.
- Listen to the current selection/field or deliberately tap to read a copied non-sensitive plain-text reply. No clipboard observer, URI reads or host navigation. Existing selected read-aloud voices and actual ReadBar pause/stop/progress animation are reused. The dictation scene uses existing signal rendering and reduced-motion behavior. No competing recorder with meetings or annotations.
- Closing, detaching, changing editor or losing permissions invalidates the active session/generation and cancels capture/playback. A repeated, stale or foreign result cannot become a draft. Failed insertion retains the draft; synchronous editor closure and reentrant callbacks cannot retry automatically. A short keyboard keeps primary controls visible and reads with the existing full-height playback row.

## Verification scope

Actual pure production turn reducer is bound to the app through 11 source checks. `walkie_turn.smt2` has 6 invariant counterexample searches (UNSAT) and one intentionally unsafe witness (SAT). `Walkie.kt` exhausts the ordered five-event finite space, including wrong owner, stale results, silence, failed and reentrant insertions. Exact candidate gates: Kotlin/Android build, bounded reducer replay, settings, dictation and existing background regression. The SMT model is not a Rattle/Android refinement proof. Hardware capture, host-editor UI and real device playback/gesture/visual checks remain pending because the available personal phone and active M5 benchmark emulator were not authorized for this lane. No claims about real-device turn latency or VAD performance are made.
