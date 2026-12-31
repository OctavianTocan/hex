# Private Android build 29978842: interaction checks

These are observations from the release-signed APK in a disposable Android 16 (API 36) emulator, 720 × 1280 physical pixels. Input was sent to the virtual touchscreen, into an editor owned by the test. No personal drafts, live microphone or third-party account was used.

| Action | Observed |
|---|---|
| Long-press the middle of the collapsed dictation bar and drag | Docked bounds (16,1112)–(704,1220); after drag (12,487)–(513,595). Existing controls remained. |
| Pinch that floating bar and then drag it to the top right | Width 501 → 376 px; height 108 → 108 px. Bounds at the edge (332,56)–(708,164), clear of the 48 px status bar. |
| Tap the underlying editor outside the bar | The editor received the tap. Tapping the grip docked the bar again. |
| Drag Delete 53 px left with the caret at index 5 in “hello next” | Word snap: the editor reported [0,5), selecting “hello”. Precise mode at the same displacement: [3,5), selecting “lo”. Reversing before lift restored [5,5) and unchanged text in both modes. |

Also exercised on the release branch before its last bounds-only refinement: press-to-record/stop/attach driven by injected synthetic audio; a recipient accepting exactly one read grant received 121,892 bytes, 9.458 seconds of playable audio; refusal did not launch a share or send. When unsupported, only explicitly choosing Share opened Android’s chooser. No commit was attempted in a private field. Live compact Tide extended behind both unchanged control faces; a non-exempt dots scene remained between them and the expanded Tide panel kept its shape. This checks these host paths, not every Android version, host editor, installed keyboard or theme.

Physical on-device speech timing and memory methodology are in [memory/2026-12-31.md](memory/2026-12-31.md). Use the compiled app kernel checks in `scripts/own/verify/app` and the small, source-bound geometry/state checks to reproduce the properties independently of the visual observations.
