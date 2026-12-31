# Disposable h4x editor

The editor is a separate APK with no permissions or history. Use only its synthetic examples. The subject is the installed production IME. The runner never fills the field to simulate keyboard input. Buttons seed the editor. Its selection label makes trailing spaces observable even when accessibility trims them.

## Compatibility

| Capability | TinyDroid 0.11.4 Linux x86_64 | Pixel 6 API 36 Google APIs lab |
| --- | --- | --- |
| Service and IME | API 30 is below the app minimum of 31. Empty installed and enabled IME lists, returns tinydroid/.Ime with no external session | Android binds HexKeyboard |
| Editor | Host sends commitText to its own input context | Actual EditText, selection and InputConnection including configurable delayed, rejected and short reads |
| Native models | Advertises arm64-v8a. No h4x load established | x86_64 with arm64-v8a translation. Verify each model separately. Never infer phone speed |
| Screenshots | screencap documented, no h4x run | Bound agent-device screenshots |
| E2E | Partial adb, automation restricted to debuggable apps. Cannot drive h4x as IME | e2e 0.26.1 custom target with T3 bound agent-device. Mobile 0.13.1 separately installed, its independent device lease conflicts with T3 |

[Tagged input manager](https://github.com/zhinea/tinydroid/blob/v0.11.4/java/tinydroid/Misc.java#L188-L216) at c965f9a1717b89d2f06f5e654f3affa1d0648c6a. [Usage](https://github.com/zhinea/tinydroid/blob/v0.11.4/docs/usage.md). [PolyForm Noncommercial](https://github.com/zhinea/tinydroid/blob/v0.11.4/LICENSE) applies to this pin. Business use needs a paid license. Keep bundled LICENSE and NOTICE. No paid use or daemon started. A future personal debug Activity could mount shared key drawing, gestures and animation views using a narrow host interface. KeyboardView and StripView currently require HexKeyboard. A standalone surface could check geometry and motion only. Never count that as service binding, editor, permission or model evidence.

## Reproduce

Use Node 24.24, JDK 21, SDK 36 and build-tools 36.0.0. Set LAB to a new, dedicated SSD directory below home. Run bash setup.sh. It installs the [official runner](https://e2e.com/docs/mobile) from the lockfile under LAB/runner and verifies the TinyDroid release archive. No global installation. Do not reuse the directory for another project.

Create a disposable AVD only if absent. Use a unique h4xLab29975082 name with avdmanager create avd -n h4xLab29975082 -p "$LAB/h4xLab29975082.avd" -k 'system-images;android-36;google_apis;x86_64' -d pixel_6. Open only that AVD in T3. Export AD as the absolute bound agent-device path and ANDROID_SERIAL as its emulator serial. Check that the device and binding match. Use a fresh portrait 1080×2400 display at 420 dpi, English QWERTY defaults. Coordinates depend on that profile.

Install the h4x APK and LAB/editor/editor.apk on that emulator only. Enable and select com.octaviantocan.hex/ly.anoma.hex.keyboard.HexKeyboard via Android ime enable and ime set. Enable show_ime_with_hard_keyboard on the AVD. Grant microphone permission only on this disposable AVD to expose the suggestion strip. Do not record user audio. Run the bound driver with open local.h4x.editor --no-test-ime. Verify the visible keyboard and focused editor with keyboard status. Run inside LAB/runner:

    E2E_TELEMETRY_DISABLED=1 DO_NOT_TRACK=1 node_modules/.bin/e2e run keyboard.e2e.ts --retries 0 --reporter list

The custom target avoids a second lease and the headless test keyboard. Stop on focus, IME or AVD mismatch. Refresh the TypeScript files before a rerun. Keep traces in LAB. The Spanish samples check Spanish surrounding text under the same keyboard. Language switching needs a separate run. A failure from a missing key, setup, permissions or different geometry is an infrastructure failure.

## Additional settings run

Use an onboarded lab instance only. In Writing tools → Models → Dictation, explicitly select and download Cohere Transcribe 2 Nano, confirm the 528 MB file has finished, then update in place using the same disposable lab key. Exercise silent capture with emulator host audio disabled. Return to the app’s settings home, close any expanded groups, then run the following separately from the editor tests. It checks persistence and defaults without enabling collection.

    E2E_TELEMETRY_DISABLED=1 DO_NOT_TRACK=1 node_modules/.bin/e2e run settings.e2e.ts --retries 0 --reporter list

A successful silent capture cannot establish recognition accuracy, loading of every weight or physical device latency. Confirm any speech performance claim with known synthetic speech and editor-visible text on a supported device. Never package the editor or its signing key in h4x.

## Next-word suggestions

Use the same editor and runner as the keyboard cases, with h4x in the foreground as the active input method and the editor field focused. Keep analytics disabled. Run the following separately from the settings cases.

    E2E_TELEMETRY_DISABLED=1 DO_NOT_TRACK=1 node_modules/.bin/e2e run predictions.e2e.ts --retries 0 --reporter list

Three English prompts use real Space, two consecutive accessibility snapshots and a tap on the center suggestion. The editor must contain exactly the expected completion plus one trailing space and the correct caret. The snapshots sample stability after Space. They cannot detect a change before the first snapshot. These cases assume the built-in predictor and an unpersonalized vocabulary. Inspect the active model in Settings before comparing results. On the x86_64 lab image the ARM dot-product and half-precision checks prevent using the downloaded model. Never override those checks. For an explicitly selected downloaded engine on supported
hardware, set H4X_PREDICTOR=downloaded. This run checks that the expected word remains
available in any slot and taps that slot. Verify serving source separately in the reviewed
measurements before attributing a hit to the downloaded engine.

## History checkpoints

Only on a separately authorized disposable installation, start with empty histories. Enable
both switches yourself. Run history.e2e.ts with H4X_HISTORY=ordinary in the foreground
editor 13 times for 130 real comma presses. Use Refresh to note both counts. Keep recording
past ten minutes, repeat one ordinary batch and confirm both grow. Run H4X_HISTORY=restricted
once. This uses the same prompt with no personalized learning. Neither count may grow.
Stop both switches. With Local analytics visible at the top, run H4X_HISTORY=review.
Restart the process, return to that page and run H4X_HISTORY=restart with H4X_EXPECTED_COUNT
set to the stopped spacing count. Close the preview and scroll to the performance controls.
Repeat with H4X_HISTORY=performance and H4X_EXPECTED_COUNT set to the performance count.

Review each report. Cancel the picker first, then save to a private disposable destination.
Confirm the JSON Lines counts match the reviewed boundaries and newer events stay out.
Delete only spacing, confirm performance and the exported documents remain, then run
H4X_HISTORY=deleted. Delete performance and recheck both after restart. Also cover low
storage and failed exports. A failed operation must be visible and leave prior rows reviewable.
The runner never turns on collection, chooses a destination or deletes history.

## Dictation handoff

The five cases in `dictation.e2e.ts` use the real IME, Android editor and local
speech model. Rebuild the editor with `bash editor.sh` for the refuse-write case.
Use the isolated AVD and bound driver described above, Standard recording view,
Radiance, English, an installed model slow enough to observe transcription,
host microphone disabled and the editor in front. Keep the system animations on
for the initial recording. Use a public speech sample, never a personal recording.
The lab uses the first 3.2 seconds of `samples/fleurs-en.wav` from transcribe.cpp.

With a lab-only Python 3.13 environment in H4X_PYTHON, install grpcio-tools 1.76.0
and grpcio 1.86.1 there. Generate the Android emulator client using the installed
SDK. The helper uses only the matching emulator's local microphone RPC. The
bound agent-device driver handles the UI. No code or sample enters the app.

    cd "$LAB/runner"
    "$H4X_PYTHON" -m grpc_tools.protoc -I "$ANDROID_HOME/emulator/lib" --python_out=. --grpc_python_out=. "$ANDROID_HOME/emulator/lib/emulator_controller.proto"
    export H4X_SPEECH="$LAB/asr/samples/fleurs-en.wav"
    E2E_TELEMETRY_DISABLED=1 DO_NOT_TRACK=1 node_modules/.bin/e2e run dictation.e2e.ts --retries 0 --reporter list

A missing pending state or failed audio stream is inconclusive. The success case
requires nonempty editor text and an Undo tap that restores the empty field.
For the visual check, capture the transition with the bound driver and inspect
the frames from Finish until the idle row returns. Confirm the right check
changes in place, the left cancel target stays fixed, and the glow clears before
Undo appears. Repeat with Compact, Expanded, the voice bar and animations off.
Accessibility snapshots alone cannot rule out a one-frame overlap.

## Rich audio attachment and floating dictation

`AudioEditor` is an additional disposable activity in the same **lab-only** APK. It has no network permission, no upload, no persistent audio or message sending; it reads the attachment through a temporary grant, validates the container and duration, and leaves its synthetic draft untouched. Its on-screen status reports actual commit calls, accepted attachments, whether a grant was requested successfully, bytes read, playback-capable audio metadata, unchanged draft, and attempted editor actions or Enter presses. Launch only on the reserved **isolated Android emulator**:

```sh
# Build the existing disposable APK with editor.sh (LAB must be an SSD-backed private directory).
adb -s "$ANDROID_SERIAL" install -r "$LAB/editor/editor.apk"
adb -s "$ANDROID_SERIAL" shell am start -n local.h4x.editor/.AudioEditor --es mode accept
# The existing virtual-microphone helper validates the specific disposable AVD and refuses host mic access.
"$H4X_PYTHON" speech-input.py
```

Only after the helper succeeds (host microphone disabled), tap Hex menu → **Record audio**. Inject synthetic silence (`"$H4X_PYTHON" speech-input.py --silence`), then tap Stop recording. Play/pause, Record again and Stop may be exercised; no real microphone is needed. Tap **Attach audio**. The report should show `calls=1 accepted=1 grant=true` with nonzero bytes/duration, `hasAudio=true draftUnchanged=true editorActions=0 enterKeys=0`. Recheck with the other modes using their buttons: `unsupported` advertises no MIME, offers **Share audio…**, with `calls=0`; `refuse` advertises `audio/mp4` but rejects it, reports `calls=1 accepted=0 grant=false`, and offers **Share audio…** only as a separate user action. The chooser can be opened and cancelled without picking any recipient. `secure` hides recording tools. A cancel, field change, or hide must not deliver audio. Use only a short synthetic sample; the host refuses samples larger than 1 MiB. Never run this microphone path on a personal or physical phone.

For floating dictation, enable Floating dictation in Dictation animation settings, choose Standard and enable Preview at the cursor (and explicitly enable Let the message box grow for editor-native composing). Use the disposable multiline text editor and a **public** existing lab speech fixture; verify the mic becomes Cancel/waveform/Confirm while recording, partials appear, cancellation leaves the fixture unchanged, and confirmation inserts text without Editor action/Enter. On secure field, keyboard hide and restart, verify the floating control disappears. If an OEM rejects the token-attached popup, the ordinary keyboard strip is the fallback; report that separately rather than accepting a missing floating control as a pass.
