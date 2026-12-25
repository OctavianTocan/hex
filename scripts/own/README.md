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

## What is ours

Everything lies in `android/app/src/main/java/ly/anoma/hex/own`, `cpp/own.cpp`, `res/values/own.xml` and `src/own` (the
updater, for our build only). Hex's files only call it, so little can collide:

- **Themes**: `KeyColors`, `KeyPlaneView`, `HexKeyboard`, `MainActivity`, `QuickDictation`, `FeedbackForm`, `WordsSheet`
- **Text editing**: `HexKeyboard` and its tools
- **Dictation models**: `Whisper.kt` asks `Models` first; `ModelStore` can be created for them. `CMakeLists.txt` leaves out
  Hex's patch that keeps only Parakeet in transcribe.cpp
- **Settings pages**: `HexSettings`
- **Copy from Hex**: `HexSettings` (the row, its page and `Copy.Take` in `Toggle`). `CopyService` reads the original by the
  names its pages show, so a renamed or new list of choices also goes into `Copy.choices`
- **Build type `own`**: `build.gradle.kts`

## When the update stops

Two sides changed the same lines: run `git merge origin/HEAD` by hand, keep Hex's change and ours, move our call to
where the code went, then `update.sh --again`. Never drop one of our features. If Hex now has the same one, keep ours and
say so.

The signing key is in `~/.config/hex-own/signing`. Never make a new one, move, print or commit it: phones refuse a version
signed with another key. The server that phones ask is in `~/.config/hex-own/server.env`. No GitHub Actions, no pull requests to Hex.
