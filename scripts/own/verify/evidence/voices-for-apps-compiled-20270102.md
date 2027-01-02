# Downloaded reading voices for other apps: compiled and packaged, never run

## Exact candidate

`7bf3550ce9d24cf5fd98372a0a4ef45c89b8c2df`, ordinary build29981037 (`0.2.4-2027.01.02-0357`), predecessor live29980994 at `25451d0f4a9a8d60451ae03720ec41fb92fc130b`. `TtsService` offers the downloaded reading voices as an Android speech engine (`TTS_SERVICE`, exported). `PhoneVoicing` no longer asks h4x's own engine when it is the phone's chosen one. Contract `voices-for-apps`.

The owner asked for this release knowing that it has not been tried on a phone.

## Production checks

- `assembleOwn` with the release flags (changelog, Blood ears) finished on the builder and produced a 335,460,413 byte APK, SHA256 `a8b89f6b862343b5064854015ceb9151d3f44582c097894993bec7e22727f5de`: package com.octaviantocan.hex, min29 target36.
- On that APK: `native_names.py` found all 48 native functions and callbacks, `zipalign -c -P 16` passed, the manifest holds the exported `ly.anoma.hex.own.TtsService` with its `TTS_SERVICE` filter and none of the refused permissions, the class is still in the dex after R8, and `libhexvoice.so` and `libears.so` are packed.
- `read-aloud-hub-source.py` passed.
- `playback_contracts.py` fails two assertions (lines 12 and 23: notification text and reader retirement). Both fail the same way on the predecessor `25451d0f`; its other assertions, including those on `Voicing.kt`, pass when run one by one.
- Correction: this report first called that APK unsigned. The builder holds the release key, and `apksigner` shows the APK was signed with it (certificate SHA256 `ca7a7497b0a891f3de2550a00e115f0cb90a9bd91bd6d2cf9ca24f1b640a14ed`). It was built for checking only, and was never published or installed. It is not the released artifact: signing, receipt and served bytes are checked by the ordinary release steps.

## Not checked

Nothing was run on a phone or an emulator. Unverified: another app binding the engine, listing and choosing voices, any sound, word places (estimated from letters), speed, stopping, behaviour while h4x reads itself, h4x's own reading with h4x as the phone's chosen engine, and Android's speech settings page (there is no voice-data check activity). No unit tests, SMT checks or host replays were run for this change.
