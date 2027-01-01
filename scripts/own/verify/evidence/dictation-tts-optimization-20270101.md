# Measured local dictation eligibility, read-aloud segmentation and learning preparation

## Exact candidate

- Source `393d662e37263e2501c01009d89c5a3fc212f434`, ordinary build29979807, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333970088 bytes, SHA256 `dd599d4448da280395b172b7249eccca524df382684ddc4a1c75b22e2354319e`. Candidate passed normal mandatory Android gate and includes four retained measured cycles below.

## Production checks

Measured actual Kotlin local dictation eligibility, TTS text preparation and dictation edit components on mini-001 AMD Ryzen 7 7735HS, app Kotlin language2.1 / JRE21.0.12, processor cap2/lowered priority, ThreadMXBean current-thread allocation, eight warmups/nine alternating timed rounds. All exact source transfer checks passed. Deterministic synthetic strings and edits only; no real user transcript, selected text, personal learning store, actual speech/LLM model, audio synthesis/playback, recorder, microphone, phone or network transmission of content. Host component timings, not end-to-end dictation/LLM/TTS speed or user accuracy claims.

### Cycle 32: exact no-regex dictation plan eligibility

- Exact original production `DictationPlan`/`DictationStep` class extraction with old names SHA256 `cbe3eb30096f461e5a6b08ceeb61fb68e5585298b1b2521368f737da5eee3515`, candidate extraction `15b560462750c1314128802c2f65d55bfc07c1dc0f435b87167201d5d77d17d0`, replay `eb8b4792c68889830fc233c69fbe9a81ba1979070d90504068f03aa1b50cf265`. Actual source `DictationProcess.kt` retains same active-step predicate, length bound, letter presence, and exact old `trim().split(Regex("\\s+"))` minimum segment semantics (Unicode trim, default ASCII regex separators). No regex/full transcript split; min≤1 immediately meets threshold after letter guard; larger counts stop at threshold. 894,900 exact old/new eligibility and active-step predicates, all UTF16 units, whitespace classes, malformed/Unicode/random strings, disabled steps, empty, long and threshold boundaries. 24 bounded separator-run/minimum obligations UNSAT +1 doubled-delimiter negative SAT (`dictation_word_segments.py`). No writer model invocation.

| Workload | Old ns/eligibility | Candidate ns/eligibility | Old/new bytes/eligibility |
| --- | ---: | ---: | ---: |
| Default min0,64-char | 799 | 31 | 1,627 / 24 |
| Default min0,512-char | 4,884 | 14 | 7,424 / 24 |
| Default min0,4000-char | 37,591 | 16 | 52,330 / 24 |
| Min20,64-char | 752 | 57 | 1,627 / 24 |
| Min20,512-char | 4,892 | 130 | 7,424 / 24 |
| Min20,4000-char | 37,250 | 526 | 52,330 / 24 |
| Min100,64-char | 740 | 60 | 1,627 / 24 |
| Min100,512-char | 4,828 | 292 | 7,424 / 24 |
| Min100,4000-char | 39,332 | 766 | 52,330 / 24 |

12,000/3,000/1,000 calls per respective length per round. Very large speedup reflects eliminating unnecessary eligibility regex/temporary token allocations; not a model inference speedup. Reproduce `scripts/own/verify/dictation-accept.sh 8dabc74d <fresh-SSD-output>`.

### Cycle 33: direct unread-window and sentence-range TTS text preparation

- Actual old pure production `ReadAloud.pieces`/`VoiceModel.parts` helper extraction SHA256 `f47a3bb55afd3b6652062591461aba2825ec1286d679bbf9ee07bdca59f83501`, actual candidate extraction `09423fa8fea26d124f3fbfa5f003f3d8d78ed6ab8d5b4a277502a02c121898ba`, replay `0b84d863d5044859045fa0ebeee09123ca3992e3d1f577b02f1291e4e83261f2`. Same punctuation/space breath boundaries, trim, empty parts, streaming behavior and surrogate boundary policy. Direct source-window indexing instead of repeatedly copying unread suffix; sentence range letter/digit check directly reads same text, same BreakIterator. 14,978 exact old/new part lists (one-go and stream),7,489 exact sentence range lists incl coverage/order, random Unicode and malformed units, long and boundary fixtures. Four abstract window/index obligations UNSAT + one wrong cut SAT (`read_aloud_window.smt2`). No synthesis or audio playback.

| Workload | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| One-go voice parts,400 chars (6000 calls/round) | 1,110 | 817 | 3,662 / 842 |
| One-go voice parts,4000 chars (600) | 35,296 | 8,615 | 251,599 / 8,491 |
| Sentence ranges,400 chars (3000) | 18,515 | 18,488 | 668 / 388 |
| Sentence ranges,4000 chars (600) | 1,842,703 | 1,851,990 | 10,151 / 2,341 |

Actual host breath prep 1.36×/4.10×, 77–97% fewer allocations. Sentence ranges CPU effectively flat (no speed claim), allocation down42–77%, actual sentence coverage preserved. Reproduce `scripts/own/verify/read-aloud-parts.sh 8dabc74d <fresh-SSD-output>`.

### Cycle 34: no-list dictation word count and existence checks

- Actual intermediate production scanner/classifier `DictationEdits.kt` SHA256 `85aa5b35eb2627f0054fc901ecd1c106f34ed3da1d0d7f2782f95fee8dc306e5`, exact original renamed class `9050cd5ae70965982744a46a94d54110056fb9c43afd5b66c9277437d8f41517`. Actual pure fixes extraction `da46d374faaa13a4461020c43141ae3fb1c04bfc730f411bf5baa3ebc5b13587`, previous renamed `94003bf5af131b7b7c21a830aef689a80dfc9df0b35dbc749555156e927e2896`, replay `a3ae01b336dcd12c11ac56eeba98806c13bd01edae351b25eb0ccff1ec4935d5`. Shared actual scanner retains same substring boundaries, adds count/capped-count and existence without constructing token strings. All count-only production callsites use exact bounded helper where appropriate; KeyboardEngine now delays count until existing learning eligibility guards succeed, never reads or retains extra private text. 206,658 exact full token span lists (312,696 words), exact counts/existence and619,974 capped counts, all UTF16 and malformed/mark/apostrophe/long cases. Additional600 exact actual classifier outcomes/pairs/kept runs,600 redictation outcomes and500 exact synthetic fix merge/learned/apply triplets. Actual existing VocabularySpelling sanitizer compiled as dependency; no preference/provider access. Three abstract word-start/count saturation obligations UNSAT + one standalone-mark negative SAT (`dictation_word_count.smt2`).

| Workload | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 64-char count | 485 | 119 | 1,109 / 0 |
| 64-char has words | 464 | 17 | 1,109 / 0 |
| 64-char bounded four | 442 | 46 | 1,109 / 0 |
| 512-char count | 3,422 | 687 | 8,850 / 10 |
| 512-char has words | 3,356 | 88 | 8,840 / 0 |
| 512-char bounded four | 3,326 | 159 | 8,840 / 0 |
| 4000-char count | 25,445 | 5,372 | 68,114 / 13 |
| 4000-char has words | 25,353 | 627 | 68,101 / 0 |
| 4000-char bounded four | 25,200 | 1,058 | 68,101 / 0 |

6,000/6,000/1,200 calls/round for respective lengths. Host component removes almost all unnecessary word-list allocation and short circuits bounded cases. No new stored data or user-accuracy claim. Reproduce isolated cycle34 source (before subsequent distance change) `245e0b2a` with `scripts/own/verify/dictation-word-count.sh 8dabc74d <fresh-SSD-output>`; if source's original harness lacks sanitizer dependency, use final harness with isolated measured source. Exact production Android package gate applies to all callers.

### Cycle 35: two edit-distance rows with carried exact neighbors

- Exact previous scanner/classifier with old class names SHA256 `f91d20a3e1143d29b07c908ec030f507b4f1a1e6a316cf699af866969631f7fa`, final production `DictationEdits.kt` source SHA256 `2071e94d1dcfb781ebf46ce2573ddda0f81974b7a5781cb5ab352829f630832e`, replay `650b7c69c0027915040219ec4173fafa6697254809a8609341a96e511ad5824c`. Same UTF16 edit-distance recurrence, two rows fully overwritten and swap, direct carried left/diagonal neighbors, no retained data past call. 12,121 exact old/new distances incl empty/unequal/malformed/random, additional600 exact actual classifier +600 redictation outcomes/pairs/kept runs. Two abstract recurrence/carried-neighbor obligations UNSAT + one stale-cell negative SAT (`dictation_distance_rows.smt2`). Initial row-reuse-only replay `7ccd3aae9988c47fe451ba8b7b356065713193c90545dafcdb5b12708e6c24ec` had 128-unit CPU regression. Refined carried-neighbor loop and retained final measured improvement rather than accepting regression.

| Workload | Old ns/distance | Candidate ns/distance | Old/new bytes/distance |
| --- | ---: | ---: | ---: |
| 6-unit (20,000 calls/round) | 189 | 118 | 435 / 109 |
| 32-unit (6,000) | 2,576 | 1,560 | 5,385 / 317 |
| 128-unit (1,000) | 33,426 | 22,607 | 70,509 / 1,085 |
| 512-unit (80) | 554,893 | 343,919 | 1,068,246 / 4,157 |

Actual host component 1.48–1.65× speedup and 75–99.6% lower allocation, same exact edit distance and sampled learning classifier output. Reproduce `scripts/own/verify/dictation-distance.sh 245e0b2a <fresh-SSD-output>`.

Final measured caller/source hashes (full production files): `DictationProcess.kt` 7a32292c2343a9f184d4f2e01e12c88b9329141d3970a9088eca058da733a88a; `ReadAloud.kt` f83de789ce838ce40ec307af86ff8a4545d8a6af220d9241b98d5c892102dc12; `Voices.kt` 3bccc2cb66cab592dfbdc334d62f4c3255aaf8c051c29fa3d1a9863785dc823d; `DictationEdits.kt` 2071e94d1dcfb781ebf46ce2573ddda0f81974b7a5781cb5ab352829f630832e; `DictationFixes.kt` 75ae87f242ee324c2317d47b6c6cd945af2e014105f35ea021b50fc2442a3285; `DictationTracker.kt` b45084d963334526a62ec0eadd205cc1e5388b0da35c6ab3630cda9a6e7c2d30; `KeyboardEngine.kt` 89092bf5f4dbae4c2f3cf2f4365ce7364a55dfefbaadee3cf0ee48d069611469.
