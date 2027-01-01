# H4X Anywhere, independent phone styling and local usage stats

## Exact candidate

- Source `e55a2f9fc58cb1e8f70dea01e847a71918de4364`; ordinary isolated `assembleOwn` build29979424. Unsigned private loopback artifact SHA256 `6b171385659c89ab30150e147ff12f2eb1d6f113d2fcdde209ebdf12e6327b63`, 333,760,958 bytes.

## Production checks

- Exact candidate assembled into the ordinary Android package, actual APK parser reported `com.octaviantocan.hex 29`; required native names and callbacks gate found all 48. Uses the already-built API29 arm64 engine/bridge pairs.
- Source adds user-invoked H4X Anywhere with a visible foreground notification, explicit Android overlay setup, one draggable configurable bubble and a five-shortcut radial chooser, safe-screen geometry, native quick settings tile and existing recorder/keyboard handoffs. It uses the active eligible IME for deliberate dictation or a visible private scratchpad otherwise. Overlay, capture, projection and microphone permissions remain user-controlled; no automatic sending or silent background capture. No walkie-talkie route is present.
- Source adds three adaptive keyboard-local painted palettes and independent uniform cap/compact-row/equal-suggestion/language-corner/rounded-top/emoji-search options, using original H4X assets and actual keyboard controls; it preserves ordinary themes, explicit key colors and specialized rows. The compact bottom row leaves address, secure, split, custom voice and specialized layouts alone. Settings preview and actual editable practice field remain available.
- Source adds separately opt-in daily/hourly usage counters and private single-word/spelling-pair aggregation in bounded no-backup storage, with day/week/month/year selection, activity chart, correction and pack/language outcomes, learning/model signals and dictation metrics. Uses the same conservative protected-field predicate as local diagnostics, explicit separate word opt-in, async batched counters, a bounded retention window, reset controls and numerical export that never includes word strings. Backup/import cannot grant consent. Observed outcomes are labelled activity signals, not measured word accuracy.
- Per the owner's explicit no-extra-check instruction, no optional test suite, formal run, physical device, performance or live capture/playback trial was performed for this candidate. This is actual package/native compilation and source description, not real-device visual/capture evidence. Normal exact signed publication must still pass existing private receipt and required release gates.
