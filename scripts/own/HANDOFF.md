# h4x Android lab handoff · 27 December 2026

This branch preserves an unfinished experiment based on `ac13bd05dcab748060747b186b2f6572bf8b5e2b` on `own`. Keep it separate from installed copies of h4x. No app release accompanies this checkpoint.

## Start here

Use the lab branch in a separate checkout. The trained assets are already present. Check them before changing the model.

```sh
sha256sum --check scripts/own/dialog/checkpoint.sha256
cd android
./gradlew --no-daemon -PhexFeedbackKey= -PownBuild=1 -PownName=lab -PownServer=https://localhost/ :app:assembleOwn
```

Use JDK 21, Android SDK 36, NDK 27.2.12479018 and CMake 3.22.1. A clean native build needs network access to the pinned sources and Whisper model. The lab variant uses the Android debug signature, application ID `com.octaviantocan.h4x.lab` and a placeholder update address. The original lab used precompiled JNI libraries. This checkout keeps the release branch's CMake targets so it can build from source. A complete clean native build from this checkpoint remains to be verified.

Do **not** run the release scripts here. Before integrating any changes, keep the production package ID, release signing and shrinker configuration from `own`. Retain the native targets and uncompressed binary assets. A real update cannot be tested with the placeholder feed.

## What to pick up

1. **Gemini Nano availability.** Start in `own/PhoneWriter.kt`, `own/WritingPage.kt` and `own/Sentence.kt` under `android/app/src/main/java/ly/anoma/hex`. Check current ML Kit Prompt API and AICore requirements. Reproduce the unavailable state on a supported physical phone. Trace the status, user-requested download, retry after completion and an actual result in each enabled path. Distinguish an unsupported device, a pending download, transient failures and timeouts. A fallback completion cannot prove that Nano answered. Keep prompts and private text out of diagnostics.
2. **Settings explanations.** Audit every control, starting with suggestion animations and the different Strength settings. Explain the visible result and what turning each slider down or up does. Trace the saved value to the renderer. Check `SettingsIndex.kt`, `own/MotionPage.kt`, `own/TextMotionPage.kt` and `own/Moves.kt`. Preserve the five collapsible groups, highlighted search matches, single home for each setting and tap-to-confirm deletion.
3. **Ghost text.** `keyboard/InlinePredictions.kt`, `KeyboardEngine.kt`, `EditorPreview.kt` and the Space hint classes own presentation and acceptance. Verify stationary cursors, sentence starts, typing through the suggestion, fast Space, deliberate acceptance, moving the cursor and changing focus. Check wrapping and the thin outlined “Space to use” hint in a multiline editor. The hint must stay out of the message. The optional grow mode uses composing text that the receiving app can see. Check private fields, blocked words and stale drafts.
4. **Stop dictation.** Trace release, first visible feedback, final buffered sample, recognition and editor insertion separately. Look at `speech/MicCapture.kt`, `CaptureSignal.kt`, `SpeechEdges.kt`, `FinishWindow.kt` and the keyboard voice bar. Verify “Finishing…” without losing the visible preview. Test quiet speech, a pause followed by more speech and stopping mid-word. Reuse prepared text only for matching final audio.
5. **Updates and analytics.** Confirm the movable update dot leaves typing available and never changes the layout. Exercise the update dialog with a controlled compatible build. Keep timing logs and optional examples separately opt-in, local and manually copied. Verify keep, erase and late callbacks. See [the implementation guide](README.md) for the other entry points.

## Prediction experiment

The bundled model reads up to 2,048 characters from the current draft. The phrase lookup can match up to 24 preceding words and the recurrent model reads up to 128. Editors can return less. The [asset digests](dialog/checkpoint.sha256) identify the exact models used for the completed runs. The [replay results](dialog/checkpoint.tsv) contain aggregate rows only.

The main replay used 202,151 held-out clauses in English, Spanish, French, German and Portuguese. It scores the first offer per word after the first word, requires an exact match, charges one tap for acceptance and excludes overlap. The earlier dialog model is `base`. It differs from the release. `short` restricts the context model to three preceding words. `full` uses the available history. Sentence openings have their own rows.

| Replay | Simulated taps saved | Correct multiword offers | Wrong multiword offers |
| --- | ---: | ---: | ---: |
| Clauses, base | 195,423 | 30,672 | 32,083 |
| Clauses, full | 408,986 | 30,437 | 24,826 |
| Longer drafts, short | 65,428 | 3,745 | 2,501 |
| Longer drafts, full | 87,777 | 4,394 | 2,470 |

Most of the broad gain came from word endings. The full model still got 235 fewer whole phrases right than base. The 16,553 longer drafts have earlier clauses from the same public messages. Portuguese had no eligible linked drafts. Keep this subset separate from the main totals. These are host simulations. Real acceptance, phone latency and a 100× improvement remain unproven.

**Interrupted experiment.** Only the English full replay finished for the [alternative cutoffs](dialog/proposal.tsv). It saved 195,814 taps versus 192,958 for the bundled English full model, with 1,364 more wrong first offers. Evaluate the remaining languages and wrong offers before adopting any changes. The new calibration code in `fit_context.py` may select different cutoffs when retrained. Preserve the checked-in assets for comparison.

To reconstruct the candidate without training, run this from the repository root. It writes five files outside the app. Each differs from the bundled file only in its first four big-endian integers.

```sh
python3 - <<'PY'
import csv, hashlib, pathlib, struct, tempfile
root = pathlib.Path('android/app/src/main/assets/nets')
out = pathlib.Path(tempfile.mkdtemp(prefix='h4x-proposal-'))
with open('scripts/own/dialog/proposal.tsv') as f:
    for row in csv.DictReader(f, delimiter='\t'):
        name = 'wide-' + row['lang'] + '.bin'
        keys = ['word_floor', 'draft_floor', 'draft_word_floor', 'clause_floor']
        data = struct.pack('>iiii', *(int(row[k]) for k in keys)) + (root / name).read_bytes()[16:]
        assert hashlib.sha256(data).hexdigest() == row['proposal_sha256']
        (out / name).write_bytes(data)
print(out)
PY
```

For replay, use a copy of the assets with only those five files replaced. Follow [the corpus instructions](README.md#rebuilding-h4x-context). The compilation and Java classpath are in `dialog/context.sh`. That script retrains and writes assets, so use a separate checkout for it. To score existing weights, run just the replay commands with `ReplayContextKt LANG INPUT ASSETS MODE 3 1`. Recreate longer inputs with `long_drafts.py DATA DEST held`. Keep development data separate from held-out targets.

## Verification boundary

The lab's Kotlin compilation and a separate instrumented emulator APK build succeeded before the handoff. The emulator harness substitutes input audio and must stay outside the app. Host replays matched 11 prepared transcripts to fresh Whisper decodes and rejected the earlier audio on all five resumed-speech cases. The median 60 microseconds measured only a simulated recorder wake-up. Device rendering, real microphone shutdown, final insertion latency, Nano inference and a live keyboard update still need direct evidence.
