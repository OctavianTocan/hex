# Measured suggestion strip and suggestion-only spelling search improvements

## Exact candidate

- Source `4ad52b9d8c54858a39bb3e8f7c568e015a5e9745`, ordinary build29979795, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333970108 bytes, SHA256 `26f5904b3cb344067f2034c5a1b73679a06536e8fb4db16d38b6ea610836e4dd`. Three retained measured components; final JointStrip and SpellingChoices source match measured cycle28/30. Speculative cycle31 reverted after CPU regression, not part of package. Candidate passed normal mandatory Android gate.

## Production checks

Measured actual Kotlin suggestion-strip and spelling-only components on mini-001 AMD Ryzen 7 7735HS, app Kotlin language2.1 / JRE21.0.12, processor cap2/lowered priority, ThreadMXBean current-thread allocation, eight warmups/nine alternating timed rounds. All exact source transfer checks passed. Bundled public assets or deterministic synthetic slot/token fixtures only; no real user input, personal dictionary, model history, device, mic or download. Host component timings, not physical typing latency or prediction accuracy claims.

### Cycle 28: bounded stable distinct visible suggestion strip

- Actual entire production pure merge function extracted from prior source SHA256 `ffe6d0d6df46dae59bfde2bca3080883d0da9bb8583b46b30d8de37c96af19fa`, current extraction `0420cce676b60634ec80dacc31fc30df73f1a4ff948427370e5a0a169006c8fc`, full production file `2bcbf195aa3e97a48791538a22a74d18039b89908a22e638c17b198437ccc0a6`, actual shared Suggestion/Ranked/lookup declaration extraction `b51c4fc6bc656ed35e6972979dff88399504bc1e5fb3462083de40f764c19257`, replay `00f3065e317c971c533d2a20e241ec5484cbfa3b25ba523aac79d63de491a1a5`. Keep only actual two/three visible distinct ranked entries; same cost total order/stable encounter ties, same lower/smart-apostrophe key normalization, first explicit Space fix still independent of visible shortlist, final correction/completion/typed slot reordering unchanged. Skip worse candidates before allocating normalized keys. 77,042 exact full final suggestion lists including62,781 explicit fix cases (exhaustive small lists and deterministic random larger lists, all kinds, flags, Unicode/case/apostrophe, repeated keys, NaN and signed zero). 51 scoped local distinct-rank/coverage induction obligations UNSAT + one worse-duplicate negative SAT (`distinct_strip_rank.py`).

| Workload (~19,500–19,800 calls/round) | Old ns/merge | Candidate ns/merge | Old/new bytes/merge |
| --- | ---: | ---: | ---: |
| Mixed small strips (1,500 cases) | 1,254 | 519 | 1,301 / 294 |
| Larger candidate strips (300 cases) | 9,285 | 1,224 | 5,324 / 433 |

Same final output 2.42×/7.59× faster, allocation down77%/92%. Reproduce `scripts/own/verify/joint-strip.sh 579848c8 <fresh-SSD-output>`.

### Cycle 29: read-local spelling substitution row reuse

- Exact previous model-specific suggestion-only `SpellingChoices` class renamed SHA256 `8d742da567c07cc1e553b4b462569f4ee892799830dd432ca6afe5f9c6fb2b43`, actual intermediate production source `7a2524c1a2eb2a1d461fe15e1798aafb79565b6af64aa443ac22aa1f33c91db2`, replay `0456817f00f1db75e78cc2bb05832951fd254891c04968b79d200b95a0add2e9`. Local row for each character computes the same substitution weights once for fixed token; used in trie and rare mapped suffix search. Same DP recurrence, budgets, policy and actual cancellation call order, no new text retention beyond one search. 197 EN +197 ES exact real public-model synthetic mistype searches, 1,396 bit-exact results,143,243 exact current callback counts,224 cancellation/output/callback pairs. One abstract DP recurrence obligation UNSAT and one wrong substitute-index negative SAT (`spelling_substitution_row.smt2`).

| Workload (32 actual searches/round) | Old ns/search | Candidate ns/search | Old/new bytes/search |
| --- | ---: | ---: | ---: |
| EN short spelling | 443,770 | 325,540 | 161,037 / 163,518 |
| EN long incl rare suffix | 622,197 | 398,880 | 232,186 / 235,018 |
| ES short spelling | 455,696 | 335,287 | 165,297 / 146,888 |
| ES long incl rare suffix | 573,821 | 385,713 | 276,331 / 244,840 |

Host suggestion-only component 1.36–1.56× faster. Explicit tradeoff: EN adds ~2.5–2.8KB read-local table allocation (<1.6%); ES saves18–31KB due fewer lookups. No new retained text, no actual correction policy change. Reproduce isolated cycle29 `e450cef7` with `scripts/own/verify/spelling-rows.sh b9cd0d5a <fresh-SSD-output>`.

### Cycle 30: stable integer beam cutoff without full sorting

- Exact prior `SpellingChoices` class renamed SHA256 `afd9c4a12f3ebf773a1df440a13b4e4ac01f20d327aa276458254541e9cde591`, actual intermediate production source `2dbbf51db07f49a98d5883a5872be89f05a572fde13e46931e266eb8459eedd5`, replay `bb815ae70a2d1a282853fb509862a9b0dd691c5c7129b92764f676a1a19d5f24`. Small beam sorts its own list in-place; larger nonnegative integer ranks use bounded reusable 512-slot counts and original-order cutoff, with old stable sort fallback for any unexpected rank. Same top64 ranks/ties, trie budget/current checks, no additional retained state past search. 1,008 exact helper rankings/46,608 returned indices including fallback and repeated scratch reuse. Another394 exact actual EN/ES public/synthetic searches,1,396 bit-exact results,143,243 exact callback counts,224 cancellation/output/callback pairs. Four bounded bucket/order/cutoff obligations UNSAT + one reversed-tie negative SAT (`spelling_beam_buckets.smt2`).

| Workload (32 actual searches/round) | Cycle29 ns/search | Candidate ns/search | Old/new bytes/search |
| --- | ---: | ---: | ---: |
| EN short spelling | 307,770 | 260,032 | 163,518 / 157,729 |
| EN long incl rare suffix | 396,302 | 390,534 | 235,018 / 223,262 |
| ES short spelling | 283,029 | 192,974 | 146,890 / 142,436 |
| ES long incl rare suffix | 462,805 | 278,067 | 245,086 / 230,734 |

Actual host component reduces all measured allocations, EN long CPU near-flat, others faster; no changed suggestion policy. Reproduce isolated cycle30 `852aafdc` with `scripts/own/verify/spelling-rows.sh b33b62c4 <fresh-SSD-output> beam`.

### Cycle 31: rejected prefix/final-rank experiment (not shipped)

The full concrete spelling outputs still matched, but no-copy prefix count plus bounded final six did not reliably improve all measured cases. Extended warmups exposed Spanish long-search regression, and a refined small-result fallback then regressed English long-search throughput. Initial/warm/refined logs `bcc2ebf20845edf29716ac55ce15ab7d20cedc1f644e5fd2878abe5aa020c37e`, `503bdeb6677903e5efe25c714008910d90563c827078e63dec4bd4f9b83dfe44`, `311aba96a6f3318e5b86d7d3ec6c200237dba1d89d7a4b0b292b90ef8e697fd2`. Both speculative production changes and the unused prefix proof were reverted. Final `SpellingChoices.kt` SHA256 exactly equals the measured cycle30 candidate `2dbbf51db07f49a98d5883a5872be89f05a572fde13e46931e266eb8459eedd5`. No cycle31 speedup is claimed or published.
