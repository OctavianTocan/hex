# Combined analytics and real shipped-model QA, January 2 CET

Exact source `2a5af3962b944d8125df08884bafca67cd8afbe0`, ordinary unsigned APK 29980767 / 0.2.4-2027.01.01-2327, 335,364,077 bytes SHA256 `ac00d98248d4ec6e1902843537c0a80c2b0cb58ab73694a4e1160865fa8295a9`. Normal cached authorized `assembleOwn` PASS in 2m28s, actual Kotlin/Java, R8, lintVital, 48 JNI, Android min29, 16K alignment. Prior exact ordinary APK and all 94 modified/26 previously absent source inputs restored. No signing or device or release.

Baseline actual c81c8f3a compiled runtime jar SHA256 `88eca60650126f7812a02db2f0098d98909ca359dfd1f62b6a3f77c2796e4573`. Candidate actual normal compiled Kotlin class snapshot SHA256 `2acefb1925e6bb3960f70b6fd412950175a8e9eb8d868c08c13ff7688eea6acc` (ordinary build does not regenerate stale unit-test runtime jar). Identical public shipped model assets and fixed independently authored 30 EN and 30 ES synthetic sentences, actual `TypingWord.nextKey`, `ConversationRank.alternatives/suggest`, `ContextModel.suggest`, actual model confidence/gates across levels 0/1/2, not isolated substitute code. All complete output hashes identical baseline/candidate, including exact cue character and confidence bits and exact context output. No user text or audio involved.

| Actual component | Cases / candidates / expected next | Baseline p50/p95/p99 µs | Candidate p50/p95/p99 µs |
| --- | --- | --- | --- |
| EN cue | 410 / 244 / 222 | 3.945 / 43.085 / 69.876 | 3.285 / 31.427 / 46.961 |
| ES cue | 433 / 234 / 202 | 2.894 / 47.070 / 62.725 | 2.754 / 47.270 / 59.400 |
| EN context | 720 / 38 / 35 | 36.765 / 308.625 / 468.305 | 34.412 / 279.602 / 428.777 |
| ES context | 606 / 3 / 3 | 6.589 / 162.314 / 263.767 | 6.349 / 148.193 / 218.909 |

Same 1,230/1,299 cue and 2,160/1,818 context timing samples each run. Candidate 60 forced obsolete context requests per language returned no stale suggestion, median 5.018/2.754µs (EN/ES). Different JVM processes, host timings illustrative not causal or phone latency. Simulated next-token matches are not general typing accuracy. Real device draw, model ASR/audio, grammar scheduling/UI and actual Fold speed not tested; unchanged audio equality and protected cases source-bound. Source checks: next-key bindings, next-word 24 bindings/301 deadline/3125 terminal, grammar 128 policy cases, phrase actual source bindings, dictation actual source and seven continuity negative controls.

Earlier exact c81 ordinary 29980750, 335,331,309B SHA `b288f92253ecad68dea99aad81a6e2f31a001cbc273dc3c888533da1c5020591`: EN+ES each144 matched contextual fixtures all/subset 144 visible, none0, 288 exact correction parity; actual en/es Habit persistence verifies legacy/malformed, revision29 readback+restart, revision30, failed write retained dirty and retry revision1. No live change. Full live compatibility remains 29980602.
