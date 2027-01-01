# Measured private Stats aggregation and report improvements

## Exact candidate

- Source `c713bec17b27f6f6f294adf87ef64f8c26af8fae`, ordinary build29979864, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333969200 bytes, SHA256 `155f9f683812e7e7816ff24b343ef95c403233bcb3d72d927a3c7391c7fa6925`. Candidate passed normal mandatory Android gate and includes four measured cycles below.

## Production checks

Targeted actual pure Stats snapshot/activity chart and performance report components, mini-001 AMD Ryzen 7 7735HS, Kotlin 2.4.21 / JRE21.0.12, language-version2.1, processor cap2/lowered priority, ThreadMXBean current-thread allocation, eight warmups/nine alternating timed rounds. Existing Android SDK org/json Java source (annotation-only stripping as existing report replay), no new dependencies. Deterministic synthetic aggregate rows only. No real stats/history/words/editor data, no additional collection or sink, no model/audio/device. Actual host component timing, not physical UI, accuracy or rendering claim.

### Cycle 52: metric totals without repeated filtering

- Actual pure snapshot excerpt `9beab787c3be9ce6233e2b112b4297972216dcbac62fda1cfca7097e5b3452e7`, previous `a8cc94964ddaefe570d524a935a138f3da7831a789740134e6c35f58bc4c2ce7`, replay `4573faa4cc0875bcae47cbd6ef4fde9ceeffb0ecd6d61a5f721da21689fb3478`; intermediate complete TypingStats.kt `bff5810974e1c49c2990f24a630aa473fd231f6ffee1d1d44b3b05451ca1bfb3`. Lazy snapshot-local numeric metric-count map, mutable primitive count accumulator, no raw names or new collection; exact modular Long sums. Existing rank implementation retained after two alternate direct loops regressed CPU; unchanged export. Actual pure snapshot source and existing Android JSON Java compiled. 2,202 exact old/new recap/export sets,99,090 exact numeric and stable ranking queries including negative/malformed/overflow/ties, explicit synthetic word name export exclusion. Two scoped modular total obligations UNSAT +1 wrong-kind negative SAT (`stats_snapshot_totals.smt2`).

| 17 total queries | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 100 rows, cold | 3,842 | 3,247 | 969 / 2,097 |
| 100 rows, warm | 3,812 | 493 | 913 / 41 |
| 5,000 rows, cold | 161,669 | 54,301 | 48,691 / 2,075 |
| 5,000 rows, warm | 201,470 | 114 | 48,659 / 19 |
| 30,000 rows, cold | 1,297,978 | 410,266 | 240,053 / 2,077 |
| 30,000 rows, warm | 1,173,233 | 210 | 240,021 / 21 |

1,000/60/6 calls per round. Small cold map adds~1.1KB once, cold1.18–3.16× and large allocation 96–99% lower; warm constant-key access microbenchmarks (not equivalent to full screen or device speed). Existing ranking source and behavior unchanged. Reproduce isolated cycle52 `60ac02c6` vs `e0b8e6dd` with `scripts/own/verify/stats-snapshot.sh`.

### Cycle 53: single-pass activity chart buckets and active-day counts

- Actual current pure excerpt `0199fedf8953432880af5b3340ffe89c674781a2248a7fd5c31e227100d314f8`, previous `de1d6d188887028aa004bc12cf61d8f46161d1417efd93fc1be440bae0b63bb6`, exact previous Compose chart and distinct-day expression excerpt `1d4d871f59704601ab8a46c241976e085ce78a99a6ff2543b5ba6ba4619602d5`, replay `ae7fe50f6e94ed371173ea202ea8caa8300a7cb99aa163cfcbb2b0dbcf0ff710`, intermediate complete TypingStats.kt `74fa1c2dd61461e38a6aada36a495b2c1784870febab3acf21cfa58c9457c677`, actual TypingStatsPage.kt `0454ddd399b8f7b29e50b394aa33e5447e4e2c00c621aa3d15f3a36757dda4f7` (see complete source hash in final section). Existing actual ActivityRecap now calls pure helper; exact day/hour canonical labels, week/month daily buckets, year full final 31-day bucket, active positive distinct dates, fallback original comparisons for impossible epoch overflow. No new collection. 8,808 exact bucket lists (160,746 bucket values) +2,202 exact active-day counts for all periods, malformed labels, negative/overflow counts and boundaries. Three scoped bucket arithmetic UNSAT +1 last-bucket clipping negative SAT (`stats_chart_buckets.smt2`).

| Rows / chart | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 100 Day | 11,170 | 766 | 10,841 / 897 |
| 100 Week | 1,250 | 337 | 409 / 177 |
| 100 Month | 4,419 | 303 | 1,476 / 460 |
| 100 Year | 1,966 | 280 | 815 / 327 |
| 100 active days | 2,852 | 686 | 1,865 / 1,137 |
| 5000 Day | 562,175 | 34,090 | 493,371 / 20,507 |
| 5000 Week | 55,879 | 15,089 | 872 / 360 |
| 5000 Month | 230,423 | 11,088 | 3,600 / 1,184 |
| 5000 Year | 96,395 | 11,216 | 11,840 / 536 |
| 5000 active days | 46,006 | 27,639 | 62,656 / 34,336 |
| 30000 Day | 4,452,222 | 347,988 | 2,970,520 / 120,488 |
| 30000 Week | 490,664 | 141,671 | 1,432 / 360 |
| 30000 Month | 1,789,936 | 190,805 | 6,000 / 1,184 |
| 30000 Year | 829,991 | 199,850 | 79,416 / 536 |
| 30000 active days | 277,647 | 195,006 | 256,368 / 126,592 |

1,000/60/6 calls per round. Actual pure chart and active-day component1.42–20.78×, reduced allocations; not a claim about actual user row count or physical rendering speed. Reproduce `scripts/own/verify/stats-chart.sh 60ac02c6 <fresh-SSD-output>` at isolated cycle53 `c54a3a0f`.

### Cycle 54: bounded active days and snapshot-local numeric count

- Actual final snapshot excerpt `2084819acf1bce0745322ad23bdca45a6679f49f82f0a09aa90ee8cf30fb3364`, previous `65c852925daee9ff54dd4c024d0d31a7e36abd7c80fb77abdaa44b3d25576fd1`, previous helper wrapper `d8d1fbc2ad161107bb7716785f6ea5e51d8af199a456b4ab4cd582b36a56ae4d`, replay `c520ce55e54d334669a6f1d7c66e179d47fe6e49287e41f85e870afb8b674011`. Real snapshot range ≤365 days, dense in-range positives use BooleanArray and numeric distinct count; sparse/malformed ranges keep original set, out-of-range days kept in disjoint set. Lazy cache retains numeric cardinality only. Alternate hour parser showed variable timing and was reverted; final hour parsing is exactly original cycle53. 8,808 exact bucket lists (160,746 values) +2,202 active-day counts;327,680 canonical-hour-label checks as unchanged regression guard. Two scoped bounded injective/disjoint index obligations UNSAT +1 discarded-outside-day negative SAT (`stats_chart_index.smt2`).

| Active days | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 100 rows cold | 502 | 589 | 1,185 / 1,257 |
| 100 warm | 443 | 27 | 1,105 / 1 |
| 5,000 cold | 33,697 | 15,821 | 34,387 / 539 |
| 5,000 warm | 41,506 | 43 | 34,307 / 19 |
| 30,000 cold | 138,693 | 89,726 | 126,645 / 541 |
| 30,000 warm | 118,741 | 33 | 126,565 / 21 |

1,000/60/6 calls per round, twenty warmups. Small cold adds87ns and72B once, repeated UI snapshot access avoids recomputation; larger cold1.55–2.13× with ~98–99% fewer allocations. Warm access is a component microbenchmark, not physical UI speed. No hour-parser speed claim. Reproduce isolated retained source `c1615d27` vs `c54a3a0f` with final `scripts/own/verify/stats-chart-index.sh`.

### Cycle 55: fixed learning report predicates without per-record constant collections

- Actual final pure KeyboardStats.report excerpt `79475d35e0e89c2869f44db3d0ce8ca7b5b1a83772205f87f31758a8981d6cdd`, previous `64adc029f417c5a747871fafec407a201a0653e0037bbdb4a6918592172efc4f`, replay `c74eba9f98bcaf1470e6dc6dfcda159e96b1755b2601556b7c9f0b546e2712ed`. Existing learning task labels and field order hoisted once per report, same group/setup, percentiles, hint sums, latest-row order and omission. Larger report rewrites showed small workload CPU regression and were reverted. 2,204 exact full report strings (6,683,136 UTF16 units) on actual Android SDK JSON source, latest-row suppression/malformed/overflow. One scoped exact task membership UNSAT +1 omitted-task negative SAT (`keyboard_stats_report.smt2`). No changes to data producers, identifiers, retained data or exports.

| Report | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 100 records | 196,541 | 202,842 | 232,288 / 200,248 |
| 5000 | 3,684,618 | 3,236,196 | 4,436,361 / 2,836,321 |
| 10000 | 7,327,833 | 7,657,489 | 6,905,774 / 3,705,734 |

400/36/40 calls per round, twenty warmups. 100 and10k CPU 3–4.5% slower/near-flat, no speed claim for them; 5k1.14×. Retained because same report logic with transient allocation down14–46%, meaningful memory improvement. Reproduce `scripts/own/verify/keyboard-stats-report.sh b4bc0848 <fresh-SSD-output>`; earlier larger rewrites not part of final source.

Final full production source hashes: `TypingStats.kt` b0712303e6e261e0e6bb87d37805ed27868f2eb0bbb21694970b3dfbc76ae4b2; `TypingStatsPage.kt` 0454ddd399b8f7b29e50b394aa33e5447e4e2c00c621aa3d15f3a36757dda4f7; `KeyboardStats.kt` f3b0eb77c07bcf0809004bb112859a398652be7595cf95d7d8c81b03fcdfb179. Same normal mandatory Android package gate applies.
