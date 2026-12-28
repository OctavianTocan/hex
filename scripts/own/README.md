# h4x for Android

The `own` branch builds h4x from the newest [Hex](https://github.com/anomalyco/hex). It is installed as
`com.octaviantocan.hex`, beside Hex itself, and gets new versions from our server.

| | |
|---|---|
| `update.sh` | takes over the newest Hex, builds, publishes, pushes |
| `build.sh`, `publish.sh` | build and publish our Android changes. Lines beginning with "- " in Android commit bodies are the user-facing notes |
| `changelog.py` | group new notes by the actual build, then bundle them with previous releases for Settings → Changelog |
| `status.sh` | whether phones are offered the newest |
| `push.sh` | pushes the branch to the fork, the remote `fork` |
| `themes.mjs`, `models.mjs` | write the lists of OpenCode's themes and of the Mac app's models |
| `nets.py` | turns FUTO Swipe's models into `assets/nets`; run by hand, only for new models |

## App name

The Android name is **h4x**. The own build generates localized string overrides in `KeyboardLabels`
from upstream resources. The launcher, keyboard picker and speech services use the same label.
Keep the application ID, signing identity, update path, existing preference keys, backup format,
word file extension and upstream attribution unchanged across renames.

## Release history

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

Everything lies in `android/app/src/main/java/ly/anoma/hex/own`, `cpp/own.cpp`, `cpp/words.cpp`, `res/values/own.xml` and `src/own` (the
updater, for our build only). Hex's files only call it, so little can collide:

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
- **Personal layouts**. Keyboard shows Fit keys to your thumbs, the profile chooser and Start practice.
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
  last provisional text and selected scene visible while finishing. Deliver each take once, in order.
- **Field feedback**: opening or reopening a message checks Shift independently of autocorrect. An empty
  message starts uppercase with auto-capitalisation enabled. A manual Shift tap cancels the startup retries.
  Autocorrect briefly marks the replacement in the editor and Backspace undoes it. Neither corrections nor
  ghost text take over the suggestion slots. Grammar marks and previews share the Android cursor subscription.
  Discard stale bounds while scrolling and show marks again only for visible glyphs in the unchanged draft.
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
export it there, open it here (Dictation, Custom vocabulary, Words file).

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

Timing and prediction decisions are opt-in. Keeping short examples is a separate choice.
The no-backup directory holds two rotating 72 KiB logs. Match rows by ID to join the proposed
suffix and context with the decision. A matching next letter alone does not count as acceptance.
A disappearance without a choice is labelled dismissed. Neither is a reliable negative label
for training. Do not feed the logs to the updater, crash reporter, backups or templates.

### Sound libraries

The [Tonette library](https://tonette.maybepratik.com/library) by Pratik ships offline under the MIT license in
`android/app/src/main/assets/licenses/tonette.txt`. From the repository root, run
`python3 scripts/own/sounds/tonette.py /path/to/tonette-all.zip` with mutagen 1.47.0 to reproduce the bank and index.
The packer checks the original archive and keeps all 4,571 MP3s byte for byte. Only chosen sounds load into SoundPool.
The preview plays the full effect. During dictation the start cue is limited to 160 ms so speech can begin promptly.
The separate arcade effects come from `scripts/own/sounds/arcade.py`.
