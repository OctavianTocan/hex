# Measured dictation matching and correction analytics improvements

## Exact candidate

- Source `6e4ebe113590936245b335dbf80798f3e15a5a70`, ordinary build29979723, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333969880 bytes, SHA256 `576dbf166426d11c50a38fa2bf7081449119eb3c24706ba0cc35868a3bacc8d3`. Three independently measured improvements in the same correction lane; no unrelated changes.

## Production checks

Three measured same correction/diagnostic lane optimizations; actual old/new apps' Kotlin production components paired on mini-001 AMD Ryzen 7 7735HS, Kotlin JVM2.4.21/JRE21.0.12 (two active processors, lower process priority), no real user input, private dictionary, microphone, physical phone, model downloads or external analytics. No claim to end-to-end dictation time, ASR accuracy or Android latency. Actual public bundled `packs.tsv` SHA256 `93398a32334d33eb1c72f2cda215e80a486256fdccca30e298d80edae44f5ef8`; actual source versions compiled directly with minimal unused Android adapters. Every transferred input hash checked. Three warmups, nine alternating timed rounds, ThreadMXBean current-thread allocation.

### Cycle 5: dictation pack first-token rejection

- Actual baseline `5cbf4de89` (unchanged vocabulary source from #101 merged), renamed source SHA256 `9101affc1aa76d58d069c47d1a5f5fa22933dcb37098cd541c15ea6c03772cb2`; candidate source (after rebase `82ccbb6c3`/`0926b917f`) SHA256 `20f6ce398352bfd29534bf619e6f062d849e799dae1907ff45efcc873d85e836`, replay log SHA256 `2d5415501c5cd772a5a55b9b9bfc9a28ffb046280a1318df0b0154e746674a28`.
- 52,548 English +60,225 Spanish public rule/topic/possessive/own/address/gap rewrite probes exactly equal; synthetic adversarial owned longer phrase, possessive, chained replacement, punctuation and address cases pass. Cached language index adds only derived public rule-start keys; owned starts exist only inside the current call. A candidate is skipped only if no rule or own phrase can start there (single-token possessive stem included). The existing six-to-one longest eligibility traversal, own phrase consumption, language precedence, ambiguity and topic thresholds stay intact. Three abstract start/owned/possessive obligations UNSAT, two negative controls SAT (`dictation_pack_start.smt2`).

| Workload | Previous ns/call | Candidate ns/call | Previous/candidate allocated bytes per call |
| --- | ---: | ---: | ---: |
| EN ordinary synthetic 250–479-character transcript | 93,225 | 75,719 | 157,967 / 117,857 |
| ES ordinary synthetic | 91,469 | 63,761 | 129,985 / 69,440 |
| EN rule-rich transcript | 60,418 | 47,063 | 84,435 / 58,871 |
| ES rule-rich transcript | 53,354 | 39,197 | 65,820 / 37,671 |

Each group500 cases, 4,000 calls/round. Ordinary component latency falls18.8% EN/30.3% ES, rule-rich22.1%/26.5%; allocations25–47% lower.

### Cycle 6: contiguous joined gap and candidate phrase reuse

- Previous iteration renamed actual source SHA256 `8a0eabbf21f1cd9910162a3dbc20d9e9eb4f921b8b9fe68146094e364c0cddb6`, final actual `VocabularyPacks.kt` SHA256 `dcd27a019bd94ac1f285763f2d3cdb7f038927f1973ea2bfd8dd8ec67b1acc94`, replay log SHA256 `b2d4aceb696095b05fc0a3c751fcbae3e1158639d6138b1489d18e0b4aa21f68`. Same 112,773 actual public rewrite comparisons plus 1,296 added gap pairs (space/tab/hyphen/dot/linebreak/address/Unicode punctuation), owned phrase and repeated replacement/possessive controls. Exact equal. Uses original regex and raw match offsets, direct whitespace/hyphen check retaining exact special unpadded dot, one contiguous joining-run walk and one reusable space-joined key builder for each starting token. No change to six eligible lengths, order, original rewrite/token spans, addresses, word protection or language selection.
- Independently measured versus cycle5, same workload/timing setup:

| Workload | Cycle5 ns/call | Final ns/call | Cycle5/final allocated bytes per call |
| --- | ---: | ---: | ---: |
| EN ordinary synthetic | 74,036 | 45,813 | 117,857 / 20,704 |
| ES ordinary synthetic | 58,461 | 43,622 | 69,440 / 11,661 |
| EN rule-rich | 45,440 | 31,675 | 58,871 / 13,080 |
| ES rule-rich | 37,279 | 29,032 | 37,671 / 9,178 |

Ordinary component latency down38.1% EN/25.4% ES, rich30.3%/22.1%; allocations ~75–83% lower. Three abstract contiguous eligibility and key-prefix extraction obligations UNSAT, two deliberate wrong-join/delimiter controls SAT (`dictation_pack_phrase.smt2`, `dictation_pack_key.smt2`). Direct production replay checks actual Unicode/addresses and original behavior. Reproduce final source against #101 with `scripts/own/verify/pack-prefix.sh e0640fe90259908fc1398b02f633461da2899af4 <fresh-SSD-output> dictation`; isolate cycle6 against `0926b917f` as baseline. Independent before/after experiments, not multiplicative claims.

### Cycle 7: consent-gated correction analytics slip classification

- Actual `Slip` enum extracted from production `CorrectionTrace.kt` by exact boundary, previous enum renamed only. Previous extracted source SHA256 `09a3799ce83ab33543918a2853d23bb885e9be1b6d4d0be4d13e7a318745e4ea`, final `fb6c7d6ae6ad77c3e325bff011dad8051b8b69938ced1271bd5be43e3838f6f3`, replay `277588d9a1da68cd1d5196fdc9f6f3bc3dbcab0b3d14bebbd052247a527b1d70`. All enum names and output classifications exactly equal for 609,961 exhaustive synthetic pairs (five symbols, lengths0–4), 529 Unicode boundary pairs and 40,000 deterministic synthetic edits across lengths4–32. Normalization, accent/apostrophe/space precedence, semantic output categories, consent and allowed field gates not changed. The new comparison skips one possible UTF-16 unit and walks suffix once, records only first two unequal positions rather than allocating trial strings and mismatch lists. Actual correction decisions are not affected; this is the opt-in analytics classification.

| Workload | Previous ns/call | Candidate ns/call | Previous/candidate allocated bytes per call |
| --- | ---: | ---: | ---: |
| Single extra/missing letter (2,500 cases;30,000 calls/round) | 829 | 524 | 1,408 / 416 |
| Mixed edit categories (2,500;30,000) | 713 | 550 | 860 / 468 |

Single component latency down36.8%, mixed22.9%; allocation down70.5%/45.6%. `slip_classifier.py` checks 25 bounded symbolic lengths/classifications UNSAT (arbitrary symbolic code units, lengths through12), two deliberately incomplete rule controls SAT. This bounded proof and concrete JVM replay do not claim universal Android refinement. Run `scripts/own/verify/slip.sh 915c4b3f2bd9214bec8621a5ff0cad1673eeddaf <fresh-SSD-output>` on same Kotlin host.
