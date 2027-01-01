# Measured learned and custom word replacement store improvements

## Exact candidate

- Source `3248494c7e1d1c2f60839464866c2b2efc1952f9`, ordinary build29979827, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333969996 bytes, SHA256 `248508c6fcbf72f1a8e3e9119f1b180f122f7ff5ac0a0e01d319e5f120e2219e`. Candidate passed normal mandatory Android gate and includes four measured cycles below.

## Production checks

Targeted actual pure dictation store and custom-vocabulary code, mini-001 AMD Ryzen 7 7735HS, Kotlin 2.4.21 JRE21.0.12, processor cap2/lowered priority, ThreadMXBean current-thread allocation, eight warmups/nine alternating timed rounds. Deterministic synthetic inputs only; no preference access, personal dictionary, actual user text, capture, device or model. Actual host component timing, not typing or speech accuracy.

### Cycle 40: exact one-buffer learned-fix serialization

- Actual intermediate production pure extraction `c33a539f16e8930ee61ae72e5da8d2be3e602f7466bf8a18e9fa5db9b2b6065c`, previous renamed source `6445cd86cef2283956bb5a0c1a5c5f61f05c00541eb04fff415dd3dcbe06376d`, actual scanner `ba1aa4b6493906aae37bf3707f296763777aac378f0623425c25c0bfb47c0c34`, VocabularySpelling dependency `6a620e3d373971cd142b75c28b365549b79cd89ff3a49efd5f7d4a49dfd5d30e`, replay `5ed462527a3a5b0f1ba0c855e44de72df6806b35c12b5f2f0a8bfb51d7cead32`, full production file intermediate SHA `b592e55aa927b675bba00fc5bc31fd8477e8518aebff889d34561d3dcd2e0f92`. Direct same field order and separators, escapes append to one builder; numeric fields remain decimal exact. Literal unescape returns original if no consumed escape; unknown escapes/trailing slash remain old behavior. Public escape modification discarded after a small literal-case CPU regression: actual shared escape stays identical original. 218,638 escape/unescape/roundtrip comparisons across all UTF16, invalid escapes and long strings,2,193,056 encoded units;1,820 exact full encoded/decode batches (55,090 records), invalid/empty/numeric-limit and escaped fixtures. Two scoped per-code-unit escaping/delimiter obligations UNSAT +1 bare slash negative SAT (`dictation_store_codec.smt2`).

| Workload | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 8-unit literal unescape | 71 | 35 | 112 / 16 |
| 8-unit escaped unescape | 64 | 58 | 112 / 80 |
| 24-unit literal unescape | 128 | 40 | 144 / 16 |
| 24-unit escaped unescape | 111 | 92 | 129 / 96 |
| 128-unit literal unescape | 438 | 27 | 339 / 3 |
| 128-unit escaped unescape | 394 | 288 | 309 / 197 |
| 1024-unit literal unescape | 2,973 | 26 | 2,128 / 0 |
| 1024-unit escaped unescape | 2,695 | 2,021 | 1,905 / 1,192 |
| 10 records, literal encode | 3,168 | 743 | 5,054 / 942 |
| 10 records, escaped encode | 4,809 | 1,146 | 11,510 / 1,654 |
| 100 records, literal encode | 28,561 | 7,286 | 52,709 / 11,877 |
| 100 records, escaped encode | 47,313 | 11,956 | 120,565 / 13,077 |
| 1000 records, literal encode | 281,553 | 73,706 | 516,055 / 100,823 |
| 1000 records, escaped encode | 486,663 | 129,052 | 1,274,692 / 186,567 |

Unescape 6,000 calls/round (1,000 for 1024 units); encode 2,000/400/36 calls/round for 10/100/1000 records. Actual encode3.77–4.26×, strong literal no-copy unescape gain, unchanged public escape. Reproduce isolated cycle40 source `544361e7` with `scripts/own/verify/dictation-store-codec.sh 7115d935 <fresh-SSD-output>`.

### Cycle 41: line-local persisted record decode

- Actual pure production extraction at cycle41 `c27408d3d58b53e536913a771e3ac97e2b0ef1ec31ac1073473638f1704c36be`, previous renamed `f8d2b22632b5035ae418f0c3329927b440c377f1774474bccd135cd8c06efb2a`, replay `82c1d535291a1c08368b6303990a2ddb650c66fac08a1216b45818da59a40c70`, full production file `c6e055d38141692979187f6a52a8f1229249f7d5aba2129e6068050f38513953`. Earlier direct character scan regressed small workloads and was refined to line-local intrinsic delimiter searches, avoiding outer and per-line split lists; numeric fields and unescape semantics unchanged. Malformed lines never scan subsequent lines; only exactly four tabs, same count/contradiction/blank/numeric policy. 350,464 decoded and re-encoded record sets (152,487 accepted), all UTF16 units in all five fields, malformed delimiters, escaping, numeric bounds/wide Unicode, empty/trailing lines. Three local 8-slot delimiter-mask obligations UNSAT +1 fifth-tab negative SAT (`dictation_store_decode.smt2`); arbitrary Unicode and larger behavior from actual replay, not theorem of VM.

| Workload | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 records, literal | 2,930 | 2,245 | 5,337 / 3,633 |
| 10, escaped | 2,768 | 2,305 | 7,441 / 5,977 |
| 10, mixed malformed | 2,447 | 1,958 | 4,783 / 2,631 |
| 100, literal | 16,626 | 13,430 | 50,881 / 36,577 |
| 100, escaped | 26,752 | 22,932 | 76,753 / 62,449 |
| 100, mixed | 14,608 | 10,436 | 45,959 / 28,022 |
| 1000, literal | 163,772 | 130,073 | 538,189 / 395,061 |
| 1000, escaped | 274,064 | 233,575 | 793,549 / 650,421 |
| 1000, mixed | 147,167 | 104,890 | 481,016 / 302,464 |

2,000/400/36 calls/round. Retained 1.17–1.40× and 18–45% fewer allocations. Reproduce `scripts/own/verify/dictation-store-decode.sh 544361e7 <fresh-SSD-output>`.

### Cycle 42: one-pass first-valid custom word replacement load

- Actual intermediate production `WordReplacements.kt` SHA256 `e471235d5d855006ffaa04ea8e32200b779ebc6fc130f06a2042a5989d4d4e58`, previous renamed source `4d28e6cde43d09d97303450229241f13a8cf82d370888530140883a2f852b0e5`, replay `ab8f65e27f72bd49eeb416bbe2140995aba84bb45edc8d411aff523d711ba407`. Actual dependencies `WordsText.kt` 9ada5e71fb79ee6597abe38976d900b88ada839913b3fa43903eae46d3c9110d, `WordsReader.kt` 08a4fec2b74f601f7241a44571bd76b4fb553bd468271df656231662ee035a7a, `StrictJson.kt` 5403159404a964ffd96bedece49ac21d86ba319f6800bb1d8fbfb3b1a1bdf622, scanner and fix codec hashes above. Same intrinsic validation, cleaning and duplicate key normalization; accepts first valid occurrence, not first rejected row; stops at existing cap1000 with identical order; individual editing diagnostic precedence unchanged. No storage/model/access. 2,247 exact validated/encoded/decoded record sets (21,651 retained entries) plus25,014 exact individual problem/edit-index diagnostic comparisons, cap, first-valid, Unicode and invalid. Three scoped first-key induction/cap obligations UNSAT +1 rejected-entry key negative SAT (`custom_replacement_validation.smt2`).

| Load | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 records unique | 2,642 | 2,440 | 5,937 / 6,417 |
| 10 mixed | 2,352 | 2,264 | 7,313 / 6,673 |
| 100 unique | 65,991 | 23,637 | 59,818 / 65,162 |
| 100 mixed | 53,922 | 23,307 | 166,162 / 66,386 |
| 1000 unique | 5,181,621 | 274,524 | 599,045 / 647,573 |
| 1000 mixed | 5,088,286 | 279,313 | 11,091,933 / 658,733 |

1,000/60/6 calls per round. Small CPU near-flat, large 2.31–18.87×; unique-input local lookup set costs ~8–9% more allocation (48.5KB at1000), mixed reduces up to94%; not retained beyond call. Reproduce isolated cycle42 source `c4841bb6` vs `a07eb4b6` using final `scripts/own/verify/custom-replacement-validation.sh`.

### Cycle 43: symbol-aware custom replacement windows

- Actual final production `WordReplacements.kt` SHA256 `2d83442ae4aea86a9f368bca073d4727f7d53f39361be74ad160320840249e96`, previous renamed source `62398a2d8541d46abd4b77381624de05f017786aa6bd5bf93c03a3ec1353ff86`, replay `a5a88b0016ae70b72f19abd3913007e2ef602cab65eaefbece54d9ce78fdec73`, actual shared dependencies identical cycle42. Reuse local already normalized symbol keys and valid gap prefixes, exact longest window; dotted lookup temporarily modifies/reverts last key, dotted entry outranks plain, only a dotted match consumes period; same mark/boundary/symbol/case rules and lazy no-hit return. No stored transcript or metadata. 17,134 exact custom replacement output comparisons,2,791,002 UTF16 output units, C++/C#/next.js/Dr., longest/dotted, case/mark and malformed Unicode/punctuation/gaps. Two scoped bounded longest/dotted precedence/restoration obligations UNSAT +1 reversed dotted-order negative SAT (`custom_replacement_apply.smt2`).

| Words / hit | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 / no | 12,593 | 10,836 | 32,191 / 25,515 |
| 10 / yes | 14,052 | 12,270 | 35,599 / 30,359 |
| 40 / no | 23,081 | 16,082 | 60,652 / 33,683 |
| 40 / yes | 24,338 | 18,170 | 64,021 / 42,088 |
| 100 / no | 46,961 | 28,084 | 117,402 / 49,822 |
| 100 / yes | 46,122 | 30,599 | 120,666 / 65,336 |
| 400 / no | 152,070 | 79,164 | 402,647 / 132,040 |
| 400 / yes | 153,133 | 90,819 | 405,368 / 183,067 |

3,000/2,000/1,000/400 calls/round. 1.15–1.92× actual component speed and 15–67% fewer allocations. Reproduce isolated cycle43 source `975102b3` vs `c4841bb6` with final `scripts/own/verify/custom-replacement-apply.sh`.

Final complete production source hashes: `DictationFixes.kt` c6e055d38141692979187f6a52a8f1229249f7d5aba2129e6068050f38513953; `WordReplacements.kt` 2d83442ae4aea86a9f368bca073d4727f7d53f39361be74ad160320840249e96. Same normal mandatory Android package gate applies.
