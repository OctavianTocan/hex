# Our own Hex for Android

The branch `own` of this fork: our changes on top of the newest [Hex](https://github.com/anomalyco/hex). It is installed as
`com.octaviantocan.hex`, beside Hex itself, and gets new versions from our server.

| | |
|---|---|
| `update.sh` | takes over the newest Hex, builds, publishes, pushes |
| `build.sh`, `publish.sh` | only our own changes, after a commit. "- " lines in its body are what phones show as new |
| `status.sh` | whether phones are offered the newest |
| `push.sh` | pushes the branch to the fork, the remote `fork` |
| `themes.mjs`, `models.mjs` | write the lists of OpenCode's themes and of the Mac app's models |
| `nets.py` | turns FUTO Swipe's models into `assets/nets`; run by hand, only for new models |

## What is ours

Everything lies in `android/app/src/main/java/ly/anoma/hex/own`, `cpp/own.cpp`, `cpp/words.cpp`, `res/values/own.xml` and `src/own` (the
updater, for our build only). Hex's files only call it, so little can collide:

- **Themes**: `Themes` changes the colours of what is open in place, without restarting a page; `KeyColors`, `KeyPlaneView`, `HexKeyboard`, `MainActivity`, `QuickDictation`, `FeedbackForm`, `WordsSheet`
- **Looks**: `KeyLook` keeps them, `AppearancePage` sets them, and `KeyPaints`, `KeyCap` and `KeyPlaneView` draw them. "Gboard"
  there is one step that sets several. `GoogleThemes` makes the phone's colours; `assets/themes/google.txt` holds Gboard's others.
  `assets/themes/games.txt` pairs original light and dark palettes with a searchable game name.
  `Silhouette` supplies the contours for the keyboard and appearance preview without changing hit areas.
- **Live text**: `TextMotionPage` adjusts `WordMotion` and `LiveWords`. The optional compact voice bar stays in `StripView`.
- **Phrase predictions**: after a pause, `Sentence.continuation` runs the bundled English network for up to five words.
  `PhraseRow` accepts a tap only after checking the field again. `DraftPreview` draws a noninteractive IME window
  at the cursor when Android 13+ reports visible editor bounds. It never writes provisional text to the editor.
- **Backgrounds**: `Backdrop`, behind `KeyboardView`
- **Key pops**: `PopMotion`, called by `LetterFeedback`
- **Top bar**: `BarTools` has its tools and the menu's tiles, `BarPage` their order, `StripView` shows them. The optional `EditingRow` uses the same order controls and shares actions with `EditPage`
- **Text editing and clipboard**: `EditPage` in `SpeechMenu`; Hex's own `ClipboardPage`, in two columns
- **One-handed**: `HandColumn`, beside the keys in `KeyboardView`
- **On from the start, off in Hex**: keyboard tools, clipboard history, offering what was just copied, emoji search and
  suggestions (`TypingPreferences`)
- **Dictation models**: `Whisper.kt` asks `Models` first; `ModelStore` can be created for them. `CMakeLists.txt` leaves out
  Hex's patch that keeps only Parakeet in transcribe.cpp
- **Learning**: `Habits` counts words and word pairs, `Sentence` asks the sentence model. `TypingModel.languageCost` asks both,
  so corrections, completions, next words and swipes follow them; `KeyboardEngine.wordEnded` and `listen` tell them the text
- **Swipes**: `SwipeNet` in `Nets.kt` reads the path, `SwipeDecoder` weighs its words with it. FUTO's model license wants
  "Powered by FUTO Swipe" to stay in the settings
- **Language models**: `Language` runs them through llama.cpp (`words.cpp`, the library `hexwords`), fetched in Settings ›
  Keyboard (`WritingPage`) and never by the keyboard. One makes `Sentence` better, the other rewrites: `Rewriter`, and
  `RewritePage` in `SpeechMenu`
- **Copied things, dictionary, private typing**: `Copied` in `JustCopied`, `DictionaryPage`, `Typing`
- **When something breaks**: `Crashes` notes it for Settings › Crash reports; `Backup` writes and reads one file with everything
  but the models
- **Two languages**: `TwoLanguages`. `TypingWord.twin` reads each word in the other language too; `KeyboardEngine.strip` and `corrector`
  choose between them. Dictation listens for the second one as well (`SpeechPreferences.secondTyped`), and `TwoLanguages.heard` tells
  which was spoken where a model doesn't say
- **Key sounds and vibration**: `KeySounds` plays the files `sounds/make.py` makes, through Hex's `KeyClick`;
  `KeyboardView.dispatchTouchEvent` has everything outside the keys felt and heard
- **Spaces and capitals**: `SpaceRules` and `KeyboardEngine.type`: a space after a mark, a mark against the word past a space
- **Settings pages**: `HexSettings` opens them. Each switch has one place: what the keyboard looks like is in Appearance, what it
  does in Keyboard (`KeyboardPage`), the dictation model in Dictation. What is on from the start moved there out of Labs, which
  keeps Hex's trials that are off. When Hex adds or moves a switch, sort it the same way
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
