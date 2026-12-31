# What is checked about h4x's rules, and what isn't

[android/CONTRACTS](../android/CONTRACTS) holds the 51 rules h4x adds to Hex. This page says for each how far it is checked.

- **Tried**: the classes that go into the app ran through every case up to a limit, and each outcome was compared with the rule, written down a
  second time by hand. Within the limit nothing is left out. Beyond it nothing is proven.
- **Read**: somebody compared the code with the rule line by line (31 December 2026, five readings of the whole code). That finds mistakes, and it can miss some.
- **Phone**: only a phone shows it: how something looks, sounds or feels, what Android and other apps do. The original replay did not use a phone. Dated emulator and physical checks below are separate.

Run it with `scripts/own/verify/app/run.sh`: three minutes, or fifteen with `4` for the limits below. It needs no phone and no emulator. The
keyboard's engine, the settings, the speech decoder's bookkeeping and the word lists are the app's own. Written for the checks are the text field, the
clock, the preference files that can fail, and a speech model whose words are known.

| Rule | Tried, and how far | Only read | Phone |
| --- | --- | --- | --- |
| punctuation-boundary | every order of up to 4 of 24 things one can do at the keys (letters, marks, Space, Delete, undo, picks, a dictation, moving the cursor, the app changing its text), from an empty and a filled field, with prompt and late cursor reports, before and since Android 14, in one and two languages | | |
| anchored-correction | the same runs, and 7.5 million replacements in fields that take all, part or nothing of a text | | an app's own oddities |
| typing-continuity | the same runs for capitals, picks and undo; 24,000 misspelled words: Space, comma and full stop correct them alike, never into mostly other letters, never again after an undo | completions after deleting back, the grammar count | |
| digit-slip | 193,000 words with one, two or three digits at every place, in ordinary, address and password fields and from the symbols page. "Beside" means the keys around the top row's key that holds the digit | | |
| slide-to-delete | every order of up to 5 steps (hold, slide, lift, second finger, late reports, another field, the app writing), 679,000 texts, 23.6 million places of the finger | that nothing is logged | the feel, the red ruler |
| cursor-ruler | | all of it | the look |
| next-key | 7,964 eligible English/Spanish prefix cases in the December 31 run: at least .78 confidence for one letter or .58 thereafter, and 1.8× the runner-up; cleared at a boundary; ring does not alter text. Coverage is not prediction accuracy | that no touch area moves | the look |
| middle-apostrophe-lookup | 18,000 places inside words, with both apostrophes | | |
| prediction-strip | 34,000 pairs of strips: nothing twice, nothing nobody offered, words stay in place. A tap on an old suggestion does nothing (the runs at the keys) | which predictor answers, late answers of a downloaded one | |
| suggestions-wait | 56,000 ways to type with pauses, for how long suggestions wait | what never waits | the movement |
| spelling-suggestions-only | when h4x asks to make a fix by itself: 98,000 orders of yes, no, taken back and forgotten. The runs at the keys change no text by themselves | the switches | |
| spelling-one-engine | 56,000 sentences: marks are in the right place, never on a word a list has, on one's own words, an address, code or the word being typed; every fix is a word | that all three ask `Spelling.check` | |
| spelling-reversible | 279,000 sentences: finds don't overlap, going in and out again gives the same text, and fixing comes to an end. 7.3 million answers of a writing model as single changes. Replacing text that isn't there is refused | the review page itself | |
| spelling-private | passwords and addresses stay as typed (digit-slip) | what is stored and sent | the other spell checker |
| vocabulary-packs | every rule of every pack: alone, in its subject, with every other pack, twice, with one's own word (236,000 texts from 106 packs). In Python the same rules over 590,000 ordinary sentences, whose changes were read one by one | switching off leaves nothing | |
| rewrite-one-path | 310,000 dictations of sentences that ask for a change and ones that don't: exact changes, and what counts as only leaving words out | the Rewrite page, Undo, models | the voice |
| spanish-dictation-boundary | 8 million places for a dictation: marks, letters, Chinese, Spanish on and off | | |
| settings-file | every setting with every value and in pairs, 2,900 wrong files, each save failing or the app dying at it, then again while putting back, and undo. TOML against Python's reader: 347,000 texts | the confirmation screen | |
| key-press-presets | every preset, alone and with each other value | the timings against Android's | the feel |
| offline-model-comparison | all models in every language, also with one missing and two alone: only figures of one test are compared, others follow, none come last | the words on the page | |
| meeting-recording | 222,000 meetings: who may open the microphone, the file's own time, pieces that follow without a hole, a file cut off at any byte, who speaks when, names for voices (123,000 more) | starting only from a tap, the notification, deleting, the summary | that one press in the keyboard starts it (Android's source says that it may), calls, other apps' microphones, the limit, battery |
| compact-dictation-status, dictation-finish-handoff | a dictation's words: 135,000 recordings with models that are fast, slow or fail: every word once, in order, never cut. A text goes only into the field it was spoken in (87,000 orders of fields) | the handover of the two pictures | the look |
| tinyasr-packs, speech-load-errors | | all of it; the order of loading, cancelling and freeing in a hand-written model (`speech_lifecycle.py`), which proves the plan and not the code | real memory pressure |
| own-converted-models | the server's files at each publish (`publish.sh`) | credits and figures | |
| one-model | 218,000 changes: choosing, a download that comes in, giving up, deleting by hand, a settings file, meetings, from phones with none, one or all of them. That is every state there is for three dictation models, the three writing ones and three voices in two languages | what the pages say | a download that breaks off |
| installed-model-removal, writing-memory, nano-behind-apps | | all of it | Gemini Nano, memory |
| private-correction-trace, prediction-settings | | all of it. Reasons, kinds of slip and settings are fixed names in the code, so no text can get in that way | that the history outlives an update |
| password-row, tools-toggle, arrange-in-keyboard | | all of it | password managers, TalkBack |
| thumb-retake-review, typing-settings-map, vocabulary-first | that no setting changes its key or value (settings-file) | the rest | |
| audio-attachment | finite lifecycle: 1,696 states, 23,780 edges, seven witnesses and five deliberately failing controls; see `attachment_lifecycle.py` | source guard bindings, not a Kotlin-to-model equivalence proof | signed API 36 emulator: playable audio, one grant, refusals, private fields, explicit share |
| read-aloud | | all of it | the voices |
| radiance-dictation, scene-choreography, small-voice-bar, dictation-controls, pixel-bar, voice-bar-feel, rounded-top-corners, draft-one-opacity, one-window-format, letter-weight, smart-fonts | the fonts' files (`smart-fonts.py`) | the rest | all of it is look and feel |

`voice.cpp`, `voiceprint.cpp` and `freya.cpp` beside it check the native voices, voice prints and Freya on real recordings, and `native_names.py` checks at every
build that each native function the app calls is in its library. Hex's own unit tests run on h4x too, all 636 of them.

## Downstream scope and remaining gaps

The [scope index](../scripts/own/verify/coverage_inventory.py) lists every changed path against the last merged upstream Hex commit, excluding untouched upstream files. Run it at the repo root, or pass an explicit upstream base and fork head. At release 29978908 (`2f2889e2`), this is 1,081 paths (966 added, 115 modified), not 1,081 proved files. Assets, generated data, source with no direct indexed proof, and audit/verification material are labelled separately. The table above maps behavioral requirements; the index maps changed paths and names the exact evidence where available. Neither establishes whole-app correctness or complete Android/host coverage.

For the compact dictation bar, only Tide and Radiance may draw behind the controls. The other 24 scenes remain between them. Bounded geometry, actual drag/width-only pinch, word/character delete reversal, and a real audio attachment host are documented in the [interaction run](../android/ime-lab/interaction-2026-12-31.md). This does not certify every scene's appearance on every screen. For real-device speech, [the dedicated Samsung measurements](../android/ime-lab/memory/2026-12-31.md) reports repeated load/unload memory and recognized text; it did not test every voice or establish a cause on another device.

## Release follow-up: model recovery

The 31 December release [interaction pass](../android/ime-lab/interaction-2026-12-31.md) and [physical memory pass](../android/ime-lab/memory/2026-12-31.md) add actual Android evidence to the historical table. The keyboard's native fallback is not the final goal of a single recognizer. Until every required architecture works through Blood, keep downloads after a native refusal, count actual process interruptions, not caught load errors, and say which decoder actually ran. Its existing build-number key already limits quarantine to the affected version.

`scripts/own/verify/app/Recovery.kt` runs the production policy for the crash marker and warm retry, exercises the actual caught-exception path and the existing versioned crash key, plus three filesystem paths through the production model store: unreadable bytes must survive; restored access must verify; a complete checksum mismatch must fail and remove the known-bad bytes. `scripts/own/verify/recovery.smt2` checks the same decision formulas on arbitrary integer versions and paths. These do not prove language accuracy, availability of memory, or correctness of an inference engine.
