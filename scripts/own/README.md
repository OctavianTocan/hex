# h4x for Android

The `own` branch builds h4x from the newest [Hex](https://github.com/anomalyco/hex). It is installed as
`com.octaviantocan.hex`, beside Hex itself, and gets new versions from our server.

| | |
|---|---|
| `update.sh` | takes over the newest Hex, builds, publishes, pushes |
| `ears.sh` | compiles Blood STT (`cpp/ears`) on this computer, which has its compiler, `~/.blood/bin/blood` 0.0.25. `build.sh` calls it and sends the result along |
| `build.sh`, `publish.sh` | build and publish our Android changes. Lines beginning with "- " in Android commit bodies are the user-facing notes |
| `changelog.py` | group new notes by the actual build, then bundle them with previous releases for Settings → Changelog |
| `status.sh` | whether phones are offered the newest |
| `push.sh` | pushes the branch to the fork, the remote `fork` |
| `themes.mjs`, `models.mjs` | write the lists of OpenCode's themes and of the Mac app's models |
| `settings-reference.py` | writes `skills/h4x-settings/references/settings.md` from `SettingsSchema.kt`; run it after changing a setting |
| `nets.py` | turns FUTO Swipe's models into `assets/nets`; run by hand, only for new models |

## App name

The Android name is **h4x**. The own build generates localized string overrides in `KeyboardLabels`
from upstream resources. The launcher, keyboard picker and speech services use the same label.
Keep the application ID, signing identity, update path, existing preference keys, backup format,
word file extension and upstream attribution unchanged across renames.

## Release history

Before a normal signed `own` build, the authorized signer prepares the private exact-source receipt described in [Android AGENTS](../../android/AGENTS.md). Use the actual tested revision and tracked scoped QA report, not a plan. `build.sh` checks the current source, binds the receipt to the signed APK and its actual package/SDK/version; `publish.sh` checks the same receipt and signed artifact before writing the feed. A stale or missing receipt identifies the repair. Ordinary Gradle development builds are unaffected. The private receipt remains on the signer and is not included in the APK or published manifest.

The release build includes `assets/h4x-changelog.json`. Its first entry uses the same version
name and epoch-minute code as the APK. Each new release collects Android notes since the
last published revision. The builder reads the previous update manifest, falling back to
the local copy if the host is offline. The first migration uses verified release commits
because earlier manifests dated the individual change, sometimes minutes before the build.

Publishing takes the newest 20 releases from the signed APK and keeps the existing
`news[].code` and `news[].notes` fields for installed clients. The release name and
revision let subsequent builds continue the history without editing a second list.
Settings reads the bundled file offline and marks the installed build using its own metadata.

## Settings

Show saved choices and mark the defaults used on a fresh install. Check the preference
reader and reset action together when a default changes. Keep disabled values intact
and name the setting that enables them. Second language lists Automatic, None and
the other supported languages. Automatic shows which language it resolves to.

## What is ours

The Android fork shares the Hex app module. Feature folders below
`android/app/src/main/java/ly/anoma/hex/own` keep the existing Kotlin package
for callers, generated resources, model workers and JNI. The folder names describe
source ownership. They do not create extra Gradle variants.

| Owner | Boundary |
|---|---|
| `bootstrap`, `diagnostics` | Startup, reset and portable preferences. Statistics keep their existing consent and storage rules. |
| `settings`, `appearance`, `motion`, `feedback` | Settings pages, visual choices, animation and sounds. Shared page names and controls live in `SettingsPages` and `SettingsControls`. |
| `keyboard`, `fit` | Typing choices, profiles, fitting evidence and the voluntary exercise. `FitCheckPage` presents the session. `KeyPlaneView` supplies live controls to `FittedTargets` and routes exercise gestures separately. |
| `meeting` | Meeting recording, in the `:meeting` process. `MeetingRules` decides without Android, `MeetingService` listens and writes, `MeetingStore` owns the files, and `MeetingLink` tells the keyboard. The release's permission check has to expect the foreground service, its microphone type and notifications. |
| `annotate` | Screen pictures, a pen and the voice, made into the package of `docs/hex-annotation.md`. `AnnotateActivity` asks, `AnnotateService` records in the keyboard's process, `AnnotatePen` lies over the apps, `AnnotateKeyboard` carries the drawing over h4x's own keys, `AnnotateStore` owns the folders. The package is written by the desktop's own files: `android/annotate` links to them in `crates/capture/src` and `crates/router/src`, so whichever computer builds the app needs those two folders too (`build.sh` sends them). The release's permission check has to expect the screen type of the foreground service and drawing over other apps. |
| `prediction`, `writing` | Local models, prefix scoring, grammar and rewrite. The corpus tools compile the same prediction sources. |
| Release notes | `scripts/own/release-notes.md`, by hand, for the next build only: its first line names the build before. Without it the `- ` lines of the commits are used, and a build without any stops. After an update the app shows every version since the last one opened, then the earlier ones, from its own package. |
| Vocabulary packs | `scripts/own/packs/*.txt` are the sources, written for h4x. `python3 -I scripts/own/packs.py` checks every entry against the word models and writes `assets/packs/packs.tsv`. The lists are our own work and hold no outside data. With `--try SENTENCES LANG` it shows what all packs at once change in real text: run it after every edit, on many ordinary sentences, as those find what the word models can't ("fig jam" became "FigJam"). The 106 packs were tried on 590,000 sentences from Tatoeba, English and Spanish, until nearly every change was right; of 60,000 new ones in each language they changed 34 and 37. `VocabularyPacks` applies them after dictation. |
| `speech` | Language and model selection, local recognition and spoken addresses. Retain the native bindings in `cpp/own.cpp` and `cpp/words.cpp`. Freya's engine is Rust: whichever computer builds the app needs cargo and `rustup target add aarch64-linux-android`. `Ears` (Blood STT, `cpp/ears/VENDORED.md`) runs Hex’s own models and the downloaded ones unless its switch is off, and TinyASR’s always. whisper.cpp and transcribe.cpp step in for now where it fails (`Instead`), until nothing needs them. |

Shared Hex classes own Android lifecycle and editor access. `PredictionSession`
uses `PredictionEditor` to validate and accept a candidate. `SpellingSearch` owns
delays and cancellation. The editor checks the connection, field, selection and
word before accepting a result. `KanaEdits` tracks expected callbacks and
`HoneyRange` bounds scrub deletion. `SuggestionLayout` fits the displayed text.

`HexKeyboard` owns the input session. `TypingEngineFactory` wires its callbacks.
`HardwareKeyHandler`, `KeyboardClipboard`, `KeyboardDictionary`, `KeyboardHints`
and `AutofillChips` handle their respective input and suggestion lifecycles.
`KeyPlaneView` shares `PlaneMetrics` with row builders, special layouts and
the emoji panel. `PlaneTouch` tracks gestures and `EditingKeyPress` handles
held Space and Delete.

`MicCapture` owns the recorder and delivery queue. `CaptureDecoder` schedules
previews and decodes the final audio for short and long takes. `CaptureTicket`
holds one take, `RecordingSilence` handles sample windows, `DictationTimes`
computes durations and `SpeechRecovery` retains interrupted text only in memory.
The updater stays in `src/own`. Keep release automation separate from source
integration. Running `update.sh` includes publication.

- **Themes**: `Themes` changes the colours of what is open in place, without restarting a page; `KeyColors`, `KeyPlaneView`, `HexKeyboard`, `MainActivity`, `QuickDictation`, `FeedbackForm`, `WordsSheet`
- **Appearance**: `AppearancePage` keeps `KeyPicture` in view while editing keys, letters, icons and backgrounds.
  Tap a key to edit it, replay a word or hold to compare with the start of the session. `KeyLook` remembers
  each shape and finish independently. Templates save the chosen appearance together with typing preferences.
  `GoogleThemes` builds the phone palette. The theme list includes `assets/themes/google.txt` and
  `assets/themes/games.txt`. `Silhouette` supplies the contours and hint clearance without changing hit areas.
- **Animations**: `MotionPage` previews key pops, press feedback and swipe trails. `Moves` stores the controls.
  `ScenePage` shows one recording preview that updates when the recording view changes.
  Standard puts the animation above the sample text. Compact keeps the language, newest
  words and animation on one line. Expanded puts the animation below the transcript.
  The preview follows the live words toggle and uses sample text without opening the microphone.
- **Honeycomb** follows the English [Typewise QARG layout](https://www.typewise.app/blog/qwerty-killer-typewise-hexagon-keyboard-app).
  Two spaces sit beside F and H. Flick a letter up for a capital, left to delete, or right
  to restore a recent deletion in the same field. Numbers and symbols use hexagonal keys too.
  The layout preview and keyboard share the same row map in `HoneyGrid`.
- **Settings file**: `own/config` reads a small TOML file that changes only what it names. `Toml` reads it, `SettingsSchema`
  lists every setting with its preference key, range and default, `SettingsFile` checks, applies and undoes, and
  `SettingsFileActivity` takes files and text from other apps. The [h4x-settings skill](../../skills/h4x-settings/SKILL.md)
  teaches agents to write one.
- **Key press presets**: `PressPreset` holds whole sets of values for the controls in `MotionPage`. Custom is what matches none.
- **Waiting suggestions**: `Settling` decides when a held change shows, for the strip and for the preview in settings.
- **Smart fonts**: `SmartFonts` draws them on its own page and, when chosen, for dictations on Home. `smart-fonts.py` makes the files
  from their makers' own and checks that every sample line still shapes the same.
- **Vocabulary and replacements**: `VocabularyPage`, first on the settings home, holds every word somebody gives h4x or lets it learn.
  `DictionaryPage` and `WordsSettings` are its subpages.
- **Typing settings**: `TypingPages` holds Corrections and punctuation, Tap accuracy, Reset learning, Suggestions and the swipe rows of
  Gestures. Thumb fitting is `ThumbPage`. `KeyboardPage` keeps layout, languages, height, side keys and one-handed mode.
- **Personal layouts**. Thumb fitting shows Fit keys to your thumbs, the profile chooser and Start practice.
  Off is Standard and is the default. Turning fitting off remembers the last named profile.
  The first switch opens a choice. Starting practice while off creates a profile only on Apply.
  A selected profile can be inactive on another layout or with Honeycomb. Off and profile
  selection stay available there. Practice needs English QWERTY and the regular key grid.
  Tap the blank area by feel for four lines of letters and a fifth line of numbers and punctuation.
  Review your taps, apply the result and try typing. Cancelling leaves the saved profile alone.
  Practice adjusts invisible touch targets. The keys stay in place, including when you switch profiles
  that differ only in training. Taps near an edge can reach a neighboring letter, number, symbol or
  Space. Practice never extends Delete, Enter, the microphone or a layout switch into a nearby key.
  Profiles and input modes lets you select a layout and manage profiles. In Adjust keys, drag a letter to move it
  or tap it to adjust its width and height. Undo reverses the last adjustment.
  Hold the globe or emoji key to cycle profiles. If neither is shown, hold ?123.
  In ABC flick, tap for the first letter or flick left, up or right for the next letters.
  Kana flick and romaji have local kana conversion and a small set of common kanji readings.
  Profiles keep aggregate training data on this phone, outside portable backups and analytics.
  [Nolu](https://nolu.yunio-llc.com/en/) inspired the practice flow. Its
  [typing demonstration](https://x.com/ta1yo1022/status/2137371064221213072) shows how the word
  so far can disambiguate a near miss. With spatial autocorrection on, the popup shows the
  predicted letter on its own key. The word decoder still sees where you actually tapped.
  **Improve fit as I type** compares saved practice against the standard layout and a proposed
  letter adjustment. **Adaptive touch** learns personal letter centers for the word decoder.
  Both preferences default to on. An existing Adaptive touch opt-out initially applies to both.
  They can then change independently. Either can work alone. With both off, saved practice
  still applies. With both on, a tap redirected by the fit uses its raw point on the drawn grid
  in both language decoders, including fast and shifted readings. It cannot teach its inferred
  letter to the center model. Ordinary taps can still use personal centers.
  Both paths require autocorrection, spatial autocorrection, a typing model and a field that
  permits learning. Private typing is excluded. Refinement also requires a trained profile.
  A known word can contribute a weak estimate. Only independent confirmations can promote
  a proposal. It must outperform both alternatives in two later rounds across sessions.
  The adjustment starts at a quarter step and retreats on confirmed mistakes. Numbers and
  punctuation keep their practice calibration. Only bounded aggregates persist.
  Reset refinements restores the profile’s practice across keyboard sizes. Reset Adaptive touch
  clears personal centers across layouts. Erasing or replacing practice discards that profile’s
  refinements. Delete what h4x learned clears both kinds of touch learning and all practice,
  retaining profile names and manual layouts.
  Profile IDs survive sorting and are never reused after deletion. Named refinement records
  migrate by owner. Standard and fixed built-in decoder slots migrate once on a matching legacy
  keyboard. Old custom slots used a changing sort position and cannot safely be assigned.
  New decoder contexts distinguish layout, profile, mode, size, orientation and manual geometry.
- **Live text**: `TextMotionPage` adjusts `WordMotion` and `LiveWords`. The optional compact voice bar stays in `StripView`.
- **Ghost text** uses h4x Context for English, Spanish, French, German and Portuguese.
  It reads up to 2,048 characters of the current draft. The recurrent network uses up to 128
  recent words. The phrase tables match up to 24 exact words. Draft recall checks up to 384
  earlier words for matching terms and repeated phrases. These are maximums. Android may
  return less and the tables require enough independent examples. A small decision tree
  ensemble uses agreement, frequency, competing continuations, spelling and the neural
  scores for each word in the suggestion. Each keyboard language loads its own assets on demand.
  Classic English, LFM2.5 230M and Gemini Nano retain their existing selection IDs.
  Android refuses Gemini Nano (`BACKGROUND_USE_BLOCKED`) while another app is in front, which is
  where a keyboard types. `PhoneWriter` then rests it for ten minutes, or until someone types in
  h4x itself, and LFM2.5 answers if it is downloaded. Local analytics records the reason as a Refusal.
  The three strip suggestions have their own ranking. For ghost text, a confident local
  fallback may win if a selected model is slow. An answer never
  replaces a suggestion already on screen.
- **Inline display** keeps the three suggestions and keyboard height unchanged. A Space
  accepts only a visible suggestion after rechecking the same editor draft. When typing
  through a phrase, a quick space between completed words remains a normal space.
  The optional Space hint lives in a touch-through window, never in the message.
  Android 13 and later can report the bounds for that window. In compatible multiline
  fields EditorPreview can also lend the editor a temporary composing suffix.
  The receiving app can see or save this suffix. Turn off the grow option for an
  overlay that never inserts temporary text. Cursors, selections, private fields,
  and edits that no longer belong to the same draft must never accept an old suggestion.
- **Finishing speech** signals the recorder on release. `CaptureSignal` wakes a waiting reader
  and keeps the partial block already read. It starts no further reads once it sees Stop.
  Accept freezes the microphone display and transforms the selected scene into a loading
  animation. Reduced motion uses a static indicator. Insertion never waits for the animation.
  Cancel discards the take, including while transcription is running. Keep speech
  detection at 40 ms intervals. VoiceTrack only uses its quiet-speaker fallback for
  keyboard dictation with no regular speech. Never use that fallback for commands.
  The ordinary detector takes precedence. A preview is reusable only on the same
  recording with the same final audio window. For long takes, retain completed ranges only
  across quiet breaks. A late speech block requires decoding the remaining audio. An unstable
  boundary means more work at Accept. A slow or failed preview must allow later words to
  appear. The rolling on-screen excerpt must never replace the full transcript. Keep the
  last provisional text visible while finishing. Expanded clears the audio scene at
  Stop and shows processing in the strip. Deliver each take once, in order.
- **Field feedback**: opening or reopening a message checks Shift independently of autocorrect. An empty
  message starts uppercase with auto-capitalisation enabled. A manual Shift tap cancels the startup retries.
  Autocorrect briefly marks the replacement in the editor and Backspace undoes it. Neither corrections nor
  ghost text take over the suggestion slots. Grammar marks and previews share the Android cursor subscription.
  Discard stale bounds while scrolling and show marks again only for visible glyphs in the unchanged draft.
- **Voices for other apps**: `TtsService` offers the downloaded voices as an Android speech engine. Word places are estimated
  from each word's share of the letters. Only Kokoro, Kitten, Supertonic, Tiny Voca and sanoTTS follow the asked speed.
- **Backgrounds**: `Backdrop`, behind `KeyboardView`
- **Key pops**: `PopMotion`, called by `LetterFeedback`
- **Top bar**: `BarTools` has its tools and the menu's tiles, `BarPage` their order, `StripView` shows them. The optional `EditingRow` uses the same order controls and shares actions with `EditPage`
- **Text editing and clipboard**: `EditPage` in `SpeechMenu`; Hex's own `ClipboardPage`, in two columns
- **One-handed**: `HandColumn`, beside the keys in `KeyboardView`
- **On from the start, off in Hex**: keyboard tools, clipboard history, offering what was just copied, emoji search and
  suggestions (`TypingPreferences`)
- **Dictation models**. Each recording keeps the selected engine from preparation through final
  recognition. Only Automatic may switch engines. A missing download, load failure, memory
  shortage or incompatible speech request leaves an explicit choice intact. The keyboard,
  app and Android recognition service share this rule. `CMakeLists.txt` leaves out Hex's patch
  that keeps only Parakeet in transcribe.cpp.
- **Learning**: `Habits` counts words and word pairs, `Sentence` asks the sentence model. `TypingModel.languageCost` asks both,
  so corrections, completions, next words and swipes follow them; `KeyboardEngine.wordEnded` and `listen` tell them the text
- **Swipes**: `SwipeNet` in `Nets.kt` reads the path, `SwipeDecoder` weighs its words with it. FUTO's model license wants
  "Powered by FUTO Swipe" to stay in the settings
- **Rewrite**: `RewritePage` takes every change, tapped, typed (`AskBar`), said or held on ✓. `SpokenEdit` makes exact
  word and emoji changes by rule before `Rewriter` asks a model. `MyVoice` keeps the messages for Like me.
- **Writing models**: `PhoneWriter` checks Android's on-device Gemini Nano service. Rewrite and deeper grammar checks
  have separate choices. `Writer` lists the local alternatives for `Language` and llama.cpp (`cpp/words.cpp`).
  Android reporting Nano as available only means the model is installed. On a
  [supported phone](https://developers.google.com/ml-kit/genai#device-support), Test Gemini Nano
  makes a fixed request with no fallback. The last provider shown for each writing task can still
  be a local model. No prompt, response or exception text is stored in this status.
  Only `WritingPage` offers downloads. Keep each revision, byte count, SHA-256 and prompt format together.
  LFM2.5 230M shares one download between word ranking and phrase prediction. Each has its own switch or choice.
- **Grammar**: `Grammar` and `EnglishForms` check English on the phone without downloading anything.
  `GrammarReview` schedules checks while typing and validates the field and selection before each edit, including undo. `GrammarEdits`
  converts a deeper check into individual suggestions. The model never applies its own output.
- **Picture names**: `PictureNames` in `Nearby.kt` reads a fresh screenshot or clipboard image on request using
  the Play services text recognizer. Names expire after two minutes or a field change. No assistant role is used.
- **Copied things, dictionary, private typing**: `Copied` in `JustCopied`, `DictionaryPage`, `Typing`
- **When something breaks**. `Crashes` records failures for Settings › Crash reports.
  `Backup` transfers portable preferences, learned words and the dictionary. Export and restore
  both exclude thumb profiles, Adaptive touch centers and fast tap tuning. Restoring an older file
  leaves these device-local records intact. Clipboard items, photos and downloaded models stay local.
- **Two languages**. Both typing models compete for the same suggestion slots. The middle
  slot favors a completion that matches the prefix and sentence. A matching suggestion
  remains a candidate as the prefix grows. Pressing a word holds that choice through a refresh.
  Space and Backspace keep their own correction and undo rules.
  Automatic dictation can consider the second typing language. A selected model narrows
  recognition to languages it supports. Choosing a speech model never changes the typing languages.
- **Spelling choices**. After a pause, the keyboard can suggest nearby spellings from both
  dictionaries even when no original taps remain. Moving the caret into an earlier word,
  reopening a draft or pressing Backspace must refresh the choices. New spelling candidates
  require a tap. They never change automatic Space corrections. Before applying one, check the
  same editor, selection, word and surrounding text. Replace only the word, preserve adjacent
  punctuation and whitespace, and drop stale results. A request to disable learning must
  prevent learning. A request to disable suggestions must prevent spelling offers.
- **Key sounds and vibration**: `KeySounds` plays the files `sounds/make.py` makes, through Hex's `KeyClick`;
  `KeyboardView.dispatchTouchEvent` has everything outside the keys felt and heard
- **Spaces and capitals**: `SpaceRules` and `KeyboardEngine.type`: a space after a mark, a mark against the word past a space
- **Settings pages**: `HexSettings` keeps the back button above scrolling content. Put visual options in
  Appearance, motion in Animations, audio in Sounds and touch feedback in Haptics. Keyboard and Dictation
  hold typing and speech behavior. Labs keeps optional experiments.
  Section headers collapse and expand the options below them. Search reveals the section
  containing a match. When a parent turns off, preserve the saved child values and explain
  how to enable them again. A disabled control must also disable its reset and other actions.
  Tapping a sound again should replay it. Browsing an individual sample must leave assignments
  intact until the user chooses to apply it.
- **Updates**: `src/own` puts its page over the whole app by itself (`Updates.appOpened`), and `Rescue` stands in when a version
  dies at its start. `UpdateLook` has the parts it shares with our other apps: the turning cookie and the button that becomes a wave
- **Build type `own`**: `build.gradle.kts`

## Never an accessibility service

Play Protect refuses an app from outside Google Play that declares one, or that asks for SMS or notification access.
Permission to install apps is fine: the same build passed its scan with it, and updates need it.
`build.sh` stops when one of them comes in. Vocabulary and word replacements move from the original with Hex's own words file:
export it there, open it here (Vocabulary and replacements, Words file).

## When the update stops

Two sides changed the same lines: run `git merge origin/HEAD` by hand, keep Hex's change and ours, move our call to
where the code went, then `update.sh --again`. Never drop one of our features. If Hex now has the same one, keep ours and
say so.

The signing key is in `~/.config/hex-own/signing`. Never make a new one, move, print or commit it: phones refuse a version
signed with another key. The server that phones ask is in `~/.config/hex-own/server.env`,
with `builder`, the computer that builds, if it isn't this one. No GitHub Actions, no pull requests to Hex.

### Rebuilding h4x Context

Run only when changing the model. In a separate data directory put the
[Tatoeba exports](https://downloads.tatoeba.org/exports/per_language/) from 2026-12-26.
Use the detailed files, e.g. `eng/eng_sentences_detailed.tsv.bz2`, named
`eng.bz2`, `spa.bz2`, `fra.bz2`, `deu.bz2` and `por.bz2`. Add the
[OASST2 reviewed messages](https://huggingface.co/datasets/OpenAssistant/oasst2/resolve/179dd21fc55192153d94adb0e0ce8f69e222bf75/2023-11-05_oasst2_ready.messages.jsonl.gz)
as `oasst2.gz`. Source digests are in `scripts/own/phrases.sha256`. Keep source and split files out of the APK.

Run `python3 scripts/own/phrases.py DATA --prepare` to normalise and split by a stable digest
of each distinct clause. Keep the dev and held-out sets separate. Then run
`python3 scripts/own/phrases.py DATA` with a C++17 compiler to produce the language tables and
attribution. Each UTF-8 row contains the context, discounted pair confidence in thousandths,
and continuation, separated by tabs.

The dialog tables score competing phrases for up to nine typed letters. After compiling
the own variant, run `bash scripts/own/dialog/train.sh DATA` for the short-context
rankers and initial-word tables. Then run `bash scripts/own/dialog/context.sh DATA`.
The latter takes longer and writes the training and replay intermediates under DATA/context.
Use JDK 21, the Kotlin compiler matching the app, ANDROID_HOME, C++17 and Python 3.12 with
NumPy, CPU PyTorch 2.9.1 and scikit-learn 1.9.0. Training needs several GB of temporary space.
No private text or analytics are used. Training document links never cross a held-out clause.
In the long-draft replay, score only the held-out target and supply earlier normalized clauses
from the same reviewed public message, preserving their order.

The four tables per language (dialog, rank, context and wide), memory weights and
start table must ship together. Keep .bin assets uncompressed to support openFd.
Do not include raw training text, speech recordings or benchmark activities in the keyboard.
The first word is excluded from the main replay. Score initial-word completions separately.
The full, short and clause modes compare the same model with all available context,
only the previous three words and only the current clause. Base uses the prior dialog model.
The replay's first offer for each word counts, including misses. One tap is charged per
correct acceptance and overlapping suggestions receive no extra credit.

### Local analytics

Performance and spacing have separate switches and separate delete actions. Stopping either
keeps its history. `LocalHistory` remembers both switches in `consent` and `consent-spacing`,
replaced through AtomicFile, and turns them on again when the process starts. The page reads
`LocalHistory.since`, never a copy. A correction event holds a reason, a `Slip` (the kind of
difference, worked out in memory), the language, the settings and the time to the minute.
Both histories live in the no-backup directory. On upgrade, import both old logs once without
example text or IDs. Offer identity stays in memory. A pick records its original source and settings.
Refresh captures a review boundary. Page summaries cover the displayed records only. Manual
JSON Lines export streams everything up to that boundary, oldest first. Share local analytics
puts both files and a README in one zip in `cache/analytics-out`, after saying what is in it. Deleting the local history
does not remove an exported document. Keep these records out of backups, crash reports,
templates and updates. A dismissal or a backspace alone does not establish a mistake.

### Sound libraries

The [Tonette library](https://tonette.maybepratik.com/library) by Pratik ships offline under the MIT license in
`android/app/src/main/assets/licenses/tonette.txt`. From the repository root, run
`python3 scripts/own/sounds/tonette.py /path/to/tonette-all.zip` with mutagen 1.47.0 to reproduce the bank and index.
The packer checks the original archive and keeps all 4,571 MP3s byte for byte. Only chosen sounds load into SoundPool.
The preview plays the full effect. During dictation the start cue is limited to 160 ms so speech can begin promptly.
The separate arcade effects come from `scripts/own/sounds/arcade.py`.

### Android typing and dictation acceptance

- For changes to contextual vocabulary completions, use the focused host replay
  `scripts/own/verify/pack-prefix.sh BASE_COMMIT SSD_BACKED_OUTPUT`. It compiles
  the actual old and new ranking code with the bundled pack catalogue, synthetic
  contexts, and no Android editor or personal words. Preserve ordered results,
  contextual eligibility, stable ties and the 96-eligible cap. Its timing and
  allocated bytes are host microbenchmarks, not phone typing latency. The
  companion `pack_prefix_top2.smt2` checks the abstract streaming rank update.
  Neither adds a scheduled or upstream release gate.

- Words in the field is disabled initially and independent of typing and screen
  hints. With a populated typing cache, confirm that only a current, eligible
  take with permission can use nearby field terms. Revoke and re-enable while
  the editor is slow. An older response must stay invalid. A backup or template
  must never grant consent. Exclude private and protected editors, exercises,
  commands and translation.
- Split is off by default. Check the 600 dp smallest-width boundary with both
  hands, Standard, Honeycomb off. Check the inert gap, duplicated center keys,
  independent Space gestures and right-side swipe trail. Join on incompatible
  layouts and exercises. Switch back and verify the saved layout and learning.
- Compare the same typed prefix before different following words. At a gap,
  only a labelled + action may insert a bridge. With the caret inside a word,
  require both fragments to match a completion or use the existing spelling
  action. Keep the end-of-field ghost guard. Test one tap, Undo, next key,
  ordinary Space, stale suffix, selection, foreign composition, slow reads and
  loss of focus. Verify text **and** caret. A queued write is never retried.

- A strip correction in ordinary prose owns a complete word, the two neighboring
  fragments, the editor session, connection, generation and collapsed selection.
  At field end the same edit supplies a space. Step across one existing ASCII
  space or retain an existing post-word offset. Preserve punctuation, tabs,
  nonbreaking spaces and line breaks. Only a confirmed inserted space belongs to
  the keyboard. Never repeat a rejected batch or teach an unconfirmed replacement.
  Check the resulting draft, caret, manual Space, punctuation and next key in
  native, Compose and web editors on both sides of API 34. Space accepting a typed
  ghost and Space after punctuation remain independent.
- Resolve speech previews at Opening. Expanded uses the panel and Compact the bar.
  Standard requires explicit cursor opt-in, with a second opt-in for temporary
  editor composition. Live words off suppresses all partials. Test for zero host
  preview writes and overlays from the first frame in panel-only and disabled
  modes. While recording in Expanded, check the 48 dp Show keyboard icon and
  Show transcript return action. Neither ends the take. On Stop, clear the audio
  scene and hiding controls on the first frame, even on a late level callback.
  Keep the outer panel size. The transcript gets the space back. Transcribing
  has one small status arc, static with motion off. Check both scale extremes.
  Cancel, a field change or an old callback must never replace a newer draft.
  Retain partials in memory only. Never delay insertion to show a frame.
- Quiet-window preparation may coalesce work after the previous decode. Keep
  detector cadence, trailing margin, exact range equality, resolved model, ordered
  delivery, cancellation and full-decode fallback. A final result is eligible only
  once the recorder confirms coverage. An editor callback is not a displayed
  frame. In a separately authorized disposable editor compare build 1907 with the
  same model, audio and device. Separate exact-ready, tail, full and queued paths,
  warm and cold starts. Record missing acknowledgments as unknown. Require at
  least 50 comparable observations per group for p95, and no lost endings,
  duplicates or cross-field writes. No timing improvement is established here.
- Check my fit is a prompted Settings exercise only. Use its empty editor on the
  English QWERTY plane, separately for English and Spanish prompts. Standard uses
  actual Standard geometry. A manual profile's drawn keys are a separate baseline.
  Compare practice and promoted refinements with and without frozen Adaptive
  touch. Mark unavailable models and unsupported layouts instead of counting
  them as enabled. Separate first choices, words before and after Space, rescues,
  regressions, actual Backspaces, skips and retries. Extra reaches are separate.
  No everyday collection, coordinates, histories, learning, profile changes or
  automatic recommendations. Closing discards the exercise. Preview only
  anonymous aggregates before choosing a document destination. Suppress counts
  below 20 and complementary totals. Never export a profile, per-key map or
  precise geometry. A user-saved copy is outside local deletion.
- Do not infer a better setting from one session. A future recommendation needs
  paired held-out gains in at least three independent sessions, 30 or more
  disagreements per comparison, a session-grouped 95% interval excluding zero,
  and no material regional, repair-rate or coverage regression. Check speed and
  language mix separately. Keep the existing stricter promotion gates.

### Peel Listen 1 compatibility decision

Evaluation only. No catalog entry, runtime, weights, selection change or MLX path.
The Android catalog in `own/speech/Models.kt` creates one GGUF `speech/ModelStore` per
choice. `OwnSpeech.open` passes one verified path to `hexenglish` and estimates
memory using file size plus a fixed reserve. `SpeechModel.prepareOwn` in
`speech/Whisper.kt` unloads competing engines under its lock. None of those
interfaces loads a multi-file ONNX Zipformer package. The current automatic
language narrowing in `Model.forSpeech` would also be inappropriate here.

1. For a separately approved evaluation use BananaPeelLabs/peel-listen-1 revision
   `e0b0d515b74bdc63f7ca8dd63a95493038d35392`. Evaluate the 71 MB 8-bit CPU
   package first and the 46 MB 4-bit variant separately. Verify actual operators,
   kernels and memory expansion independently of filenames. Audit Apache 2.0
   weights, runtime, optional detector and distribution notices separately.
2. Require a versioned manifest covering encoder, decoder, joiner, tokens, BPE
   vocabulary and low-memory configuration. Check each hash, combined installed
   size and free space before atomic activation. Preserve the previous working
   package. Download and selection require separate user actions. Honor metering
   and disclose the download request. No audio, hints, text or diagnostics leave
   the phone. No additional permission, account or remote fallback.
3. Prove sherpa-onnx compatibility on Android 12+ arm64 CPU, native packaging,
   16 kHz mono features and four-path beam parity. Measure runtime footprint and
   peak process memory before defining refusal thresholds. Require one resident
   engine, cancellation, unload, removal and airplane-mode operation. Require
   explicit English. Reject automatic multilingual, Spanish and translation
   requests with an explicit switch choice. Never change a pin, replay a failed
   take automatically or affect keyboard dictionaries, predictions or fitting.
4. Preserve MicCapture windows and ordered final insertion. Validate resumed
   speech, long clips, vocabulary, numbers, casing, punctuation and corrections
   once. Provisional offline decodes never authorize a host write. Test the same
   scripted or public audio against the current English choice and Parakeet on
   lower-memory and faster phones. Include accents, noise, names, short commands
   and silence. Measure raw word error rate and final text separately, first
   partial, exact readiness, cold and warm OK-to-visible timing, keyboard frame
   delays, peak memory, energy per dictated minute and sustained heat.
5. Offer an opt-in experiment only after repeatable warm p95 improvement of at
   least 20% with word error rate at most 0.5 percentage points worse, or error
   rate at least one percentage point lower with no slower p95. Require no lost
   endings, duplicate insertions, crashes or material cold-start, accent, energy
   or thermal regression. Keep explicit rollback and separate broader review.
   Neither package has passed these Android gates.
