# Measured contextual next-key, small suggestion rank and mapped vocabulary validation

## Exact candidate

- Source `44cafca113af1c03deec37842b54221cc133504b`, ordinary build29979756, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333970156 bytes, SHA256 `1ce5ac5cb8e86a3fd2484589f7b30bf31fd6f17483669974105c828a2caf3940`. Four measured same-domain optimizations; current candidate compiled unchanged measured implementation.

## Production checks

Measured contextual next-key and suggestion component improvements on mini-001 AMD Ryzen 7 7735HS, Kotlin JVM2.4.21 using app language2.1 / JRE21.0.12, processor cap2/lower priority, current-thread ThreadMXBean, three warmups/nine alternating timed rounds. Exact production TypingModel and NeverSuggest previous/current classes compiled with only type names changed for old class, real bundled mmap English100,357 / Spanish110,000 word assets. All source/asset transfer checks passed. EN asset SHA256 `98c8da8ff0ead84ff926254b2022f65ccf17a2a8071418f99d485920d2673e08`, ES `02ffcac185eb832d766b300a7454ba069d0b26251469ea7cdc6eda36926ad5ad`. Synthetic score adapters are explicitly designated below; no personal dictionary/history, real context, real editor, physical phone, model downloads, network request or new text retention. Host measured component performance, not physical typing latency or predictive quality claims.

### Cycle 16: ordered CSR context row traversal for next-key mass

- Exact prior production model renamed SHA256 `176b4d4d99214248f8d8efaab8cae07ec6e269f6122ca08fba0135cecb10d67a`. Actual candidate source `92ff956b2ea8b274ec562e98e9152dac0edbd205313749e6eae252e9761e40b3`, replay `50efd57ac74346d7025cba09d64a8672468845a28d72d0206709018f5cb1670d`.
- Actual old TypingWord worker's mass loop reproduced exactly on actual old TypingModel, compared with actual new method. 18,186 EN +18,189 ES bit-exact real contextual masses; 980 EN +980 ES exact cancellation result and callback-count comparisons. Same old first equal bigram value, immutable backoff, actual told() score order, same summation order and 64-word cooperative cancellation cadence. Same prefix offset progression, handles an adjacent duplicate row ID without stranding cursor. Existing confidence/rank/visible-cue logic unchanged. Four sorted cursor invariants UNSAT, two negative controls SAT (`next_key_context_cursor.smt2`).

| Workload | Previous ns/mass | Candidate ns/mass | Previous/candidate allocated bytes/mass |
| --- | ---: | ---: | ---: |
| EN broad context (224 cases;1,792 calls/round) | 67,644 | 35,238 | 241 / 241 |
| ES broad (272;1,904) | 64,898 | 31,582 | 292 / 292 |
| EN mixed (2,011;18,099) | 1,038 | 765 | 240 / 240 |
| ES mixed (2,010;18,090) | 1,294 | 890 | 290 / 290 |

Broad actual component1.92×/2.05×; mixed1.36×/1.45×; allocation unchanged. No personalized score source loaded in real public baseline. Reproduce using `scripts/own/verify/builtin-prefix.sh 2c56b3224459e1ce647fcd2ba36354e5e7a0c91e <fresh-SSD-output> context`.

### Cycle 17: immutable byte-cost exponential reuse

- Previous iteration renamed actual model `d4ca366bfc6f5b52e26c2123e78f17fee8c40bad811725f3d72ac06e7b0a60e2`, candidate actual source `954e3b41330161c7b513766e86d30281b82f7351b265f4fffa29544eda36fa80`, replay log `c9671708de6dc14a28db989388872a61df9c39c1e33198db28b0543638664337`. Uses fixed exponent tables only when actual told() returns original selected byte-weighted cost; altered scores still evaluate the exponential with the actual updated value. No extra typed-prefix or contextual data cache; fixed backoff table of 256 double entries (2048 bytes shared), reuses existing fixed pair mass table.
- Another36,375 bit-exact public contextual masses, 2,100 exact cancellation results/callback counts. Synthetic deterministic sentence and habits callbacks explicitly alter cost for some public IDs; compared outputs and exact callback counts (429,874 EN/535,864 ES during parity), no real personalization or inference. Three abstract fixed/adjusted cost selection obligations UNSAT, one deliberately stale-cost negative SAT (`next_key_cached_cost.smt2`). Actual concrete Kotlin Double output equality binds arithmetic from same input, not a generic floating architecture equivalence proof.

| Workload | Cycle16 ns/mass | Candidate ns/mass | Previous/candidate allocated bytes/mass |
| --- | ---: | ---: | ---: |
| EN fixed-cost broad,1,792 calls/round | 35,769 | 19,974 | 241 / 241 |
| ES fixed-cost broad,1,904 | 33,011 | 20,697 | 292 / 292 |
| EN fixed-cost mixed,18,099 | 756 | 633 | 240 / 240 |
| ES fixed-cost mixed,18,090 | 928 | 769 | 290 / 290 |
| EN synthetic adjusted broad,896 | 55,893 | 51,621 | 186,472 / 186,472 |
| ES synthetic adjusted broad,816 | 49,537 | 46,045 | 181,348 / 181,348 |

Fixed broad1.79×/1.59×; synthetic adjusted broad~1.08×, allocation unchanged. Adapter allocation numbers reflect synthetic callbacks, not actual learned predictor. Baseline is cycle16 before exponent reuse, after rebase `428e38a2`; run script with optional `cached`.

### Cycle 18: bounded stable small suggestion rank

- Previous actual renamed TypingModel SHA256 `5b68f8769e21def5c4594fdf2b198b1d8585be4e5b4431fba517c7f1f56a8aa1`, candidate source `d86e79a5c1eb16af529b53e34323a1ed4e25c0941c6ff191a975a79a38a957c3`, replay log `50b21636270b57b20ce031157da482a948cafc141dcdab6ce92bdc536d8d35e5`. Retains previous stable sorted prefix for most1–8 with bounded primitive arrays; larger, zero and invalid most fall back to original path. All distinct candidates still scored once in same encounter order, including ones not retained; exact total Double.compare ordering (NaN, signed-zero, infinities) and first-seen ties. No policy/context change.
- 2,000 real asset candidate lists +2,000 synthetic adjusted-score twins per language; exact stable outputs and synthetic callback sequence (401,312/401,310 each language), invalid most exception same. 44 bounded symbolic stable capacity/induction obligations UNSAT and one wrong-tie negative SAT (`small_suggestion_rank.py`). Actual public and synthetic callbacks bind production ranking.

| Workload | Previous ns/rank | Candidate ns/rank | Previous/candidate allocated bytes/rank |
| --- | ---: | ---: | ---: |
| EN short lists,30,000 calls/round | 628 | 275 | 1,326 / 578 |
| ES short lists,30,000 | 450 | 215 | 1,326 / 578 |
| EN larger candidate lists,12,000 | 10,938 | 5,044 | 13,139 / 6,129 |
| ES larger candidate lists,12,000 | 10,589 | 4,677 | 13,142 / 6,130 |

Short component2.29×/2.10×, larger2.17×/2.26×, allocation down56%/53%. Run prior cycle17 before rank optimization with optional `likeliest`; no ground-truth correction accuracy or physical latency claim.

### Cycle 19: mapped validation dictionary key scan

- Exact previous model renamed SHA256 `5cc7b6edaee437c25504fdbe2d071619d23700d7c63cc641c23324fddb471106`, actual candidate `e78f6087e6ba65b58902208f2296c5a6e0e4f970118e7e59603e8486751357fa`, replay `cef2a1631c0418278dea0bc85e783a318b9d630c47b15af766d59c71f7ee671e`. All 31,416 EN and 99,228 ES public validation spellings (including Unicode). 38,291 EN/106,103 ES exact mapped validity/cost pairs and 7,442 EN/10,025 ES exact known-word queries including synthetic misses and Unicode. Compares immutable ASCII spelling directly, uses the same UTF8 byte fallback for non-ASCII, and stops scanning the mapped key at the first differing byte or delimiter. No new retained spelling or dictionary data; same costs and capital fallback. Five abstract lexical/delimiter sign obligations UNSAT, one deliberately wrong shorter-key comparator SAT (`valid_key_compare.smt2`).

| Workload (30,000 calls/round) | Previous ns/lookup | Candidate ns/lookup | Previous/candidate allocated bytes/lookup |
| --- | ---: | ---: | ---: |
| EN ASCII public hits | 396 | 358 | 29 / 0 |
| EN synthetic ASCII misses | 247 | 214 | 24 / 0 |
| ES ASCII public hits | 489 | 474 | 27 / 0 |
| ES UTF8 public hits | 510 | 445 | 67 / 67 |
| ES synthetic ASCII misses | 282 | 270 | 24 / 0 |

ASCII allocation eliminated; CPU improvements modest 1.03–1.15× on this host. Non-ASCII fallback allocations unchanged. Previous cycle18 model before validation optimization (`47eb26de`), run script with optional `valid`.
