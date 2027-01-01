# Measured immutable lexicon rank and next-key frequency improvement

## Exact candidate

- Source `bdef3e2c66e156a17d4e105430004951275a1f12`, ordinary build29979711, actual package `com.octaviantocan.hex`, minimum SDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333969884 bytes, SHA256 `f678488b37bb63e433c8550c11d02e5a5876d70500920ea76c8d86476c1299b7`. Actual final `TypingModel.kt` SHA256 `3cd0346fed65062d333265fd7860be8729ba0122468461b6534e779ef7a31c3a` identical to measured final source.

## Production checks

Two independently measured improvements in the real immutable built-in language model (dictionary completion ranking and next-key frequency mass) retain existing output, correction policy, caches and optional personalization. Scope is the built-in model with sentence/habits unset, because those runtime predictors are outside the changed functions. No user text, real typing history, microphone, physical phone, model downloads or external analytics. The paired source replay ran on existing mini-001 AMD Ryzen 7 7735HS, Kotlin JVM2.4.21/JRE21.0.12, JVM thread cap2 and lower process priority; actual former and current production `TypingModel`, `NeverSuggest`, `Capitals` and bundled mapped EN/ES assets. Previous type names were changed only to allow loading both actual implementations in one process. Minimal unused predictor adapter methods throw if accidentally invoked; no mock of actual lexicon, restriction or ranking. All source/asset transfer checks passed. Model hashes English `98c8da8ff0ead84ff926254b2022f65ccf17a2a8071418f99d485920d2673e08`, Spanish `02ffcac185eb832d766b300a7454ba069d0b26251469ea7cdc6eda36926ad5ad`; real restriction source `6eb0b0d727fe5dacffd6d921d1681bccde7c04966314ea272c7ae24e56945862`. These timings are host component benchmarks, not end-to-end keyboard latency or Android battery/frame evidence.

### Built-in prefix rank

- Exact previous model source from `1c687d15879c8f0ec361f8c23af50b064f6f0d7d`, renamed source SHA256 `a2720b75036c4fa88902e1d1994bb2e0b1dc820ab4854afbdf43f40485fbb3de`; exact first candidate source (after rebasing, `58348e435`/`a69817004aaad2eb5d1e7f80d0448ee9108f20ff`) SHA256 `f9037331c2f74970418ef675d0cf04a6011203e7df707ba4c6bea5743e6c0f47`, replay log SHA256 `5203368eb0795cd11d511b7f30ac31bdb5d08a32d92f80d7be196a1cc9b5ffc2`.
- 100,357 English lexicon words /16,014 distinct public or synthetic prefixes, 57,564 exact ordered output comparisons; 110,000 Spanish words /15,281 prefixes, 40,826 comparisons. Includes swears on/off, curated contextual restrictions, public output-exclusion mutation and actual cache clearing, unknown/short/empty prefixes. No protected word appears after explicit exclusion. Stability follows strict ranking with prior encounter order; only already-worse candidates bypass the actual output restriction lookup, retained candidates still pass all restrictions.
- Three warmups, nine alternating timed rounds, actual non-retained prefix cache route. Median current-thread allocation measured through ThreadMXBean:

| Workload | Previous ns/call | Candidate ns/call | Previous/candidate allocated bytes per call |
| --- | ---: | ---: | ---: |
| EN uncached broad (29 probes; 2,900 calls/round) | 48,068 | 9,938 | 74 / 71 |
| ES uncached broad (35; 2,975) | 44,328 | 8,980 | 61 / 59 |
| EN uncached mixed (2,284; 29,692) | 845 | 585 | 536 / 167 |
| ES uncached mixed (2,178; 28,314) | 678 | 563 | 72 / 64 |

Broad scan 4.84×/4.94×, mixed latency down30.8%/17.0%. Stable top-three abstract total rank and eligibility/cost sentinel obligations four UNSAT, deliberately wrong tie replacement control SAT (`builtin_prefix_top3.smt2`). Source preserves exact filtered stable order and same cache keys/invalidations.

### Next-key continuation frequency mass

- Second before state is the first optimized prefix-rank source above; previous renamed source SHA256 `fc74846da925ea9a3df31af06eb928037dab2147f392a243fb6eb66826709238`, actual final source SHA256 `3cd0346fed65062d333265fd7860be8729ba0122468461b6534e779ef7a31c3a`. Actual binary array replay log SHA256 `24a25bdd3bf3033a00645a3da8d27f25f3dad3cc114edf084edf9804c638caa1`.
- 32,028 EN +30,562 ES exact bit-equal DoubleArray/null comparisons with actual mapped assets, repeated cache reads, full sampled prefixes and invalid/empty input. The changed scan shares neighboring offsets rather than re-reading and looks up immutable apostrophe code once. Same word order, frequency byte, floating-point addition order, output/null handling and existing cache behavior; no new typed-prefix retention. Two abstract adjacent offset invariants UNSAT and wrong-offset negative control SAT (`continuation_offsets.smt2`); replay binds actual Kotlin data/algorithm.
- Independently measured warmed nine alternating-round median, unique alternating queries avoid last-prefix cache hits:

| Workload | Previous ns/call | Candidate ns/call | Previous/candidate allocated bytes per call |
| --- | ---: | ---: | ---: |
| EN broad next-letter mass (28; 2,800) | 23,053 | 10,544 | 249 / 249 |
| ES broad (34; 2,992) | 18,781 | 9,234 | 299 / 299 |
| EN mixed (2,284; 29,692) | 496 | 422 | 264 / 264 |
| ES mixed (2,178; 28,314) | 562 | 475 | 314 / 314 |

Broad scans 2.19×/2.03×, mixed latency ~14.9%/15.5% lower, allocation unchanged. No claim that these component speed ratios multiply or quantify end-to-end user performance. Reproduce final source against original baseline with `scripts/own/verify/builtin-prefix.sh 1c687d15879c8f0ec361f8c23af50b064f6f0d7d <fresh-SSD-output> continuation`; isolate rank iteration by checking out `a69817004aaad2eb5d1e7f80d0448ee9108f20ff`, and the continuation-only before by selecting that revision as baseline in final checkout. These are scoped invariants and paired source results, not universal formal refinement of Android.
