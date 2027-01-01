# Measured pack prefix ranking and shared token normalization

## Exact candidate

- Source `1c687d15879c8f0ec361f8c23af50b064f6f0d7d`, ordinary build29979702, actual package `com.octaviantocan.hex`, minimum SDK29, all 48 required native functions/callbacks present. Ordinary unsigned APK 333969888 bytes, SHA256 `779e8b1d5a13918b04eee17c815adb130195f5ad9cb070fe02d3932d390840fd`.
- Intermediate source `f608739071ecf780c91265e13b62777cd09a20ee` also completed the same ordinary package/native gates (29979699, 333969760 bytes, SHA256 `56238e2d32a64e59828e16c9d8bb777e1072614c8baa431b9ac9f0815f3d0ea5`); it was not signed or released separately. Both same-component measured improvements are combined in the exact final candidate above to avoid redundant large artifact transfers.

## Production checks

The existing required ordinary Android packaging gate is distinct from this focused optimization verification. Owner requested measured optimization iterations after completing the feature queue; no physical phone, microphone, personal input, model download or external analytics was used. The production `VocabularyPacks.TypingTerms` class compiled on the existing mini-001 Ryzen 7 7735HS host, Kotlin JVM2.4.21/JRE21.0.12, with the exact previous production source from live merge `24edabf7f37add07437fd66c3a1b02010e0aea4c` (renamed object only), actual current source from `6a9976c54`/candidate, public bundled `packs.tsv`, and minimal unused Android/typing adapters. All transferred source hashes matched. Current source SHA256 `e51238fabfe31bb10e6c7cda1149aca9567911dc1e5b929e1eb31e27fd2e07df`, historical renamed source `5345418c4e75eaab078d37230d4db0d31e2526dbf2c03cf2ea5914eb93d96763`, public asset `93398a32334d33eb1c72f2cda215e80a486256fdccca30e298d80edae44f5ef8`, replay log `8c97ab4a3cd5b2a27964c82878395fa28371b5a3adf314b485fe55893ad3f24d`. Reproduce with `scripts/own/verify/pack-prefix.sh 24edabf7f37add07437fd66c3a1b02010e0aea4c <fresh-SSD-output>` on equivalent Kotlin host. This is measured component-level JVM time, not physical editor latency, battery or Android ART performance.

### Exact semantic comparison and measured improvement

- EN 35,004 public prefix/context pairs, 85 enabled applicable packs, 4,511 indexed terms; ES 41,871 pairs, 104 packs, 5,310 terms. Exact ordered output equality for every pair. Another 3,000 per language with an immutable synthetic known-word exclusion filter. A synthetic 140 candidate fixture tested contextual ties, encounter order, the 96 eligible-result cap, invalid/short inputs and no-context behavior. No match workloads were checked against actual baseline results first. All comparisons passed.
- Three warmups, nine alternating timed rounds, 30,000 calls per round per case. Current-thread allocated bytes measured with JVM ThreadMXBean. Median results:

| Workload | Previous ns/call | Candidate ns/call | Previous/candidate allocated bytes per call |
| --- | ---: | ---: | ---: |
| No packs selected (empty index) | 9,904 | 6 | 36,648 / 0 |
| EN all packs, guaranteed misses | 10,562 | 339 | 36,752 / 1,152 |
| ES all packs, guaranteed misses | 10,913 | 389 | 36,728 / 1,176 |
| EN mixed real asset prefixes (2,500 stride sampled) | 6,387 | 5,616 | 19,448 / 16,809 |
| ES mixed real asset prefixes (2,500 stride sampled) | 6,276 | 5,668 | 18,766 / 15,996 |

Mixed workload latency falls 12.1% EN and 9.7% ES, allocation 13.6% and 14.8%; guaranteed-miss latency falls 31.1x/28.1x. The empty-index fast path is specifically an isolated component branch and must not be interpreted as a keyboard-level 1,600x gain. No text is cached or retained. The candidate computes context once and only when a proper indexed prefix match exists, scores each distinct written candidate once, and retains the former stable sort's best two without constructing/sorting the whole list. Rank, known-word filtering, applicable languages, personal dictionary ownership, context-only promotion of short prefixes, eligibility cap and learning are unchanged.

### Scoped proof

`z3 scripts/own/verify/pack_prefix_top2.smt2` produced five UNSAT invariant obligations and two SAT deliberately wrong-rank/wrong-cap controls. It models stable total rank insertion, the previous top-two invariant, and the 96 eligible-only count boundary; it is not a machine-checked proof of Android code execution. The real Kotlin paired replay above provides concrete implementation binding on public/synthetic input. Existing `vocabulary_learning_contracts.py` passes with the current exact CorrectionTrace-or-TypingStats consent boundary and required protected-editor guard, independent optional local word history and numerical export exclusion; no privacy scope expansion.

### Second measured iteration: direct normalized tokens and sets

The next source `c1162a627` (unchanged actual production vocabulary file in final ordinary candidate `1c687d158`) eliminates the ranges, sequence, intermediate list, joined string/split and redundant per-token objects only where they are not needed. `TOKEN` is the same compiled regex, `normalized` applies the same Locale.ROOT lowercase, NFC and curly-apostrophe conversion, and dictation rewrite still retains exact token ranges. The typing context's set preserves old empty-key membership and duplicates are ignored. No additional cache, retained context, dictionary change or permissions. Final production source SHA256 `08b755491d81f1c310b0c6024854d12289d7baccba87a21d00d55118157c96ad`, previous renamed source `1c9edbcaeeb783bafed2195cd3c054c87251c9e07f9f19d2205d2ae9e7a9b64f`. Normalization replay log SHA256 `726205b5a2d2862e980b9988c59dcdce69d9d1bbc660747dbf43b526216e24ea`, prefix replay log `b0699b618366c31188fb4702046efa7495ca20a1b47e6d6608308e12a6983252`. All exact transferred sources/asset hashes verified. Reproduce on same Kotlin host with `scripts/own/verify/pack-prefix.sh f608739071ecf780c91265e13b62777cd09a20ee <fresh-SSD-output> normalization`.

- 28,892 exact output comparisons on all public pack-key strings and synthetic Unicode/boundary combinations (accents, decomposed marks, apostrophes, Turkish/Greek case, supplementary letters, whitespace, punctuation, malformed surrogate halves, addresses). Actual `Index.apply` output parity on 765 English +936 Spanish public/synthetic topic, punctuation, possessive and protected-word cases. Another 76,875 real pack prefix/context pairs, 6,000 known-filter pairs, contextual ties and cap fixture all passed again on the final source. No private input.
- Same nine alternating warmed rounds, 30,000 calls each (except empty branch may be near timer noise), versus iteration1, not the original baseline:

| Workload | Iteration1 ns/call | Final ns/call | Iteration1/final allocated bytes per call |
| --- | ---: | ---: | ---: |
| Public/synthetic normalization keys | 592 | 271 | 1,496 / 593 |
| Synthetic 250-char context normalization | 6,886 | 4,691 | 20,451 / 3,667 |
| EN all packs, guaranteed misses | 339 | 209 | 1,120 / 552 |
| ES all packs, guaranteed misses | 381 | 231 | 1,176 / 608 |
| EN mixed real asset prefixes | 5,609 | 3,283 | 16,809 / 2,688 |
| ES mixed real asset prefixes | 5,575 | 3,362 | 15,996 / 2,613 |

Mixed improvement from iteration1: latency EN41.5%/ES39.7%, allocations EN84.0%/ES83.7%. Independently timed original→iteration1 and iteration1→final experiments should not be misrepresented as one simultaneous end-to-end benchmark. The actual component no-pack path allocates zero in both iterations. Four abstract normalized set membership obligations UNSAT and one wrong-empty-set negative control SAT in `pack_normalization.smt2`. This rules out direct-collection membership/order changes assuming the same token sequence; the actual text normalization/dictation parity checks bind the relevant Kotlin implementation. No universal formal refinement or physical-device performance claim.
