# Measured learning, privacy, editor suffix and contextual correction improvements

## Exact candidate

- Source `969df44519c99b4f41ccf8b18cd7998eb5199b8d`, ordinary build29979780, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333970124 bytes, SHA256 `e69ffdb45563d8c577ca87637be2987cc5ad8808d641c93a2a3e8da1e8d3982e`. Four same-domain measured improvements; final production LearnedWords, TypingWord and ContextWords source hashes match recorded candidate implementations. Candidate passed normal mandatory Android gate.

## Production checks

Measured actual Kotlin learning eligibility and editor-suffix components on mini-001 AMD Ryzen 7 7735HS, app Kotlin language2.1 / JRE21.0.12, processor cap2/lowered priority, ThreadMXBean current-thread allocation, alternating timed rounds. All exact source transfer checks passed. Bundled public language models and deterministic synthetic tokens/editor strings only. No private input, actual Android dictionary reads/writes, personal learning store, phones, microphone or model downloads. These are host component timings, not physical-device performance or actual user correction accuracy.

### Cycle 24: single canonical learning normalization, prompt anchor disposal

- Exact previous learning source with old type names changed SHA256 `6e5bfbb30fc85f4570950fc91e39fdc12cbde3de4540ac750d14635a36b9da03`, refined actual production source `58b3bab1eaac6c93291caa1c9a072b8930b30722fe43e0336ef82fe743bd063e`, exact shared previous TypingWord.startSentence/MAX_LENGTH extraction fixture `8b97360132f2df5b58d23872230fb50adc139690f7841aef0d9348000e64d88c`. Lowercase normalization reused instead of twice; direct tail-uppercase scan replaces substring. Same shape checks, exact spell/blocked/known callback arguments and sequence. Actual old/new 21,442 EN +21,354 ES exact eligibility decisions, reasons and callback traces for public and synthetic Unicode/edge tokens, 64 permission/eligibility combinations. PendingKeep now clears unused editor anchor as well as word on drop, combined undo or any ending; 3,000 exact old/new returned state transitions plus 7,030 candidate empty-state checks (reflection only on own synthetic instance). No provider calls. Three relational transition/active-anchor invariant obligations UNSAT, one stale-anchor negative SAT (`learning_keep_anchor.smt2`). Initial replay `c453082bf5114ac9da6a24e14ac5e0dd578ad5ca441284e878e0c8add08679b8` had EN synthetic regression; refined direct scan, final replay `004a4edcd7ad702bf393a185c76374f71a303ad3191afc54c5e1bbc53a90441e` retained allocation savings without meaningful EN CPU regression.

| Workload (30,000 calls/round) | Old ns/decision | Candidate ns/decision | Old/new bytes/decision |
| --- | ---: | ---: | ---: |
| EN public/synthetic mixed | 748 | 736 | 189 / 139 |
| EN synthetic title-case novel | 457 | 459 | 305 / 209 |
| ES public/synthetic mixed | 825 | 777 | 204 / 154 |
| ES synthetic title-case novel | 462 | 422 | 305 / 209 |

Mixed allocation down ~24–26%, title-case down31.5%; EN title-case CPU effectively flat, Spanish modest5.8%/8.7% faster. Privacy improvement removes stale local reference after undo resolves, not a claim that all editor buffers are cleared. Reproduce with `scripts/own/verify/learning-hotpath.sh 2c206fe4 <fresh-SSD-output> 2c206fe4`; third argument selects the old exact startsSentence body to isolate the learning change from the subsequent suffix optimization. Actual fixture is in recorded hashes.

### Cycle 25: direct sentence-ending suffix scan

- Exact original production helper extracted SHA256 `f3f64e3daf4606c3a9dca971f867881779b331838477dc420a39c3bfbca15cf8`, exact candidate helper `93965fdb38babfc6cd046721d2445302a4f7f8b72f6651c9ab74261b4e8050ef`. Scans backwards over whitespace except newline, then closing quotes/brackets, preserving exact punctuation, empty and unfinished cases without allocating editor-window copies. 254,554 exact old/new outcomes over exhaustive suffix category combinations, all UTF16 units and deterministic synthetic long/malformed contexts. 17 bounded suffix outcome obligations UNSAT + one wrong quote-trim negative SAT (`sentence_boundary_suffix.py`). Initial replay `f782f7eb3c4073b9a223e60d5daae41587348539fe978f60e4de41578ba4f108` showed 64-char JVM tier transition; increased to15 warmups and report stable second exact replay `fff60d9c27a110d6688ae872253612f228b76a4e1b58bc65958127e25db3248b`.

| Workload (30,000 calls/round) | Old ns/boundary | Candidate ns/boundary | Old/new bytes/boundary |
| --- | ---: | ---: | ---: |
| 64-char synthetic editor window | 39 | 24 | 180 / 2 |
| 512-char synthetic editor window | 102 | 17 | 852 / 2 |
| 2048-char synthetic editor window | 410 | 17 | 3156 / 2 |
| Short/unfinished words | 18 | 14 | 30 / 2 |

Large suffix scan remains bounded to trailing characters rather than copying all editor text. No physical input claim. Reproduce `scripts/own/verify/sentence-boundary.sh 2c206fe4 <fresh-SSD-output>`.

### Cycle 26: directly read previous word and compare editor anchor suffix

- Exact original extracted helpers SHA256 `cd23b4cb583ec92615e615783b8750aaf36671cc3df126eec58ff10541042632`, actual candidate helper extraction `8509418096680cc225c4da3913aab462b9bfb99ba66d12c7442852c373530771`, full production TypingWord source including cycle25 `0d9274543424ea3f356eac08d384e9b367cbedb1beeec5e65ad815a0c02517d3`, replay `94ff9dedfa32c0e4062ce6724aa77693506efb2c21e0b91260a70e7290f4f0c7`. Backwards whitespace and letter/apostrophe scan yields previous exact token, same lowercase Locale.ROOT, smart apostrophe and trailing-apostrophe normalization. Existing 64-unit anchor equality compares same suffix in-place, exact case-sensitive code-unit order, still compares whole shorter windows. 233,814 exact previous-word strings, 191,072 exact anchor matches including all UTF16 units, malformed surrogate sequences, different prefixes, boundary length and synthetic text. 18 bounded substring index/offset obligations UNSAT + one wrong absolute-offset SAT (`editor_suffix_bounds.py`).

| Workload (30,000 calls/round) | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 64-char previous word | 122 | 101 | 238 / 125 |
| 512-char previous word | 201 | 134 | 732 / 171 |
| 2048-char previous word | 720 | 334 | 2422 / 324 |
| 64-char anchor compare | 67 | 65 | 214 / 0 |
| 512-char anchor compare | 29 | 12 | 214 / 0 |
| 2048-char anchor compare | 30 | 13 | 214 / 0 |

No new retained editor text; removes unnecessary intermediate copies. Reproduce `scripts/own/verify/editor-suffix.sh 2c206fe4 <fresh-SSD-output>`.

### Cycle 27: contextual candidate scoring reuses immutable surrounding word IDs

- Exact original contextual choice class renamed SHA256 `8532c2c378054fc517aa53348c4da3a1f02916b0e8d989a6282d32bd952a1aee`, actual final source `794664fbc54d789e95c48d31b847acc79f87a1a3b5ab30331ddc0c243746ef20`, replay `0c35c8a949813b73f65ca341721615a3df73ee71e7c63f219da339a583c9ee4b`. Previous and next IDs read once from the same immutable model after actual group/verb guard instead of repeated lookup for each candidate. Same scoring call order, exact unknown/backoff/missing-rich-follower penalty, contraction expansion, sentence-start discount, margins, case and selection. Avoids nested allocation for nonexpanded singleton. 11,803 exact actual public contextual choices and bit-exact private cost helper outputs (called by reflection on own fixture) across139 built-in EN/FR/IT/PT group spellings. Additional2,363 synthetic adjusted-cost cases with27,180 exact provider callback order/value comparisons, including exceptional cost values; no personalized input/history. Three abstract ID/pair score obligations UNSAT + one unknown-next negative SAT (`context_choice_ids.smt2`).

| Workload (~19,400–19,800 calls/round) | Old ns/choice | Candidate ns/choice | Old/new bytes/choice |
| --- | ---: | ---: | ---: |
| EN contextual group | 2,965 | 1,503 | 606 / 343 |
| FR contextual group | 1,655 | 966 | 738 / 487 |
| IT contextual group | 1,658 | 979 | 733 / 483 |
| PT contextual group | 1,969 | 1,249 | 783 / 535 |

Actual host component 1.58–1.97× faster and 248–263B less allocation per eligible group choice, preserving sampled concrete score values. Not a real-world bilingual accuracy or phone latency claim. Reproduce `scripts/own/verify/context-choice.sh 2c206fe4 <fresh-SSD-output>`.
