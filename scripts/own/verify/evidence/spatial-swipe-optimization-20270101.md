# Measured touch scoring, immutable alphabet mapping and swipe decoding improvements

## Exact candidate

- Source `2245ca474687a7991fb4104526b21a9c09d316df`, ordinary build29979768, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333970112 bytes, SHA256 `3bc6d37eee9c26225fb950b990fc17ef2959c42b7462e2b2087835aea208cbf3`. Four same-domain measured improvements; exact final production source hashes match measured iterations (tap, alphabet, final swipe). Candidate package passed the normal mandatory Android gate.

## Production checks

Measured actual Kotlin keyboard components on mini-001 AMD Ryzen 7 7735HS, app Kotlin language2.1 / JRE21.0.12, processor cap2/lowered priority, ThreadMXBean current-thread allocation, three warmups/nine alternating timed rounds. All exact source transfer checks passed. Bundled public assets or deterministic synthetic geometry and spellings only; no physical phone, personal keyboard history, private input, actual touch recording, external model downloads or new retained input. These are component timings, not end-to-end physical keyboard latency, battery or quality claims.

### Cycle 20: primitive stable accepted tap choice order

- Actual prior `SpatialDecoder` class renamed with unchanged shared geometry declarations SHA256 `1936701a76999e9546d5eb3b96f2616d6ff647d9229a74b7ca07bce7f6af8109`, candidate full source `9862d0dd2d34e54a95ba9dc343e2c87c1ed797782c539f8d8c8bd4b05f90c1d0`, replay `dd3747de6e70a5c079281edac23a1c9775eeba13cd64f3c94aed7ce2aab59c65`. Reuses identical cost calculations, same filter and exact stable Double total order. Primitive accepted-count array and insertion avoids boxed list/comparator sort, first equal-cost code remains first. All 7,100 EN and 7,100 ES full score results bit-exact (costs, accepted choices, geometry and space signals), including deliberate ties, nonfinite inputs, four layouts and broad loosening. Actual complete `decide` results 95 EN/77 ES exactly matched costs, replacements, ranking and frequency using deterministic public-word touch fixtures. Six bounded mapping/tie obligations UNSAT + one wrong-equal-tie negative SAT (`spatial_choice_rank.smt2`).

| Workload (30,000 calls/round) | Old ns/tap | New ns/tap | Old/new bytes/tap |
| --- | ---: | ---: | ---: |
| EN ordinary/mixed geometry | 583 | 537 | 775 / 586 |
| ES ordinary/mixed geometry | 625 | 527 | 898 / 698 |
| EN broad loosening | 1,113 | 637 | 1,141 / 652 |
| ES broad loosening | 1,620 | 771 | 1,396 / 781 |

Broad-loosening component 1.75×/2.10×; normal geometry median modest improvement with 22–24% less allocation. Initial EN baseline timed rounds had JIT noise, median of alternating rounds reported. Reproduce `scripts/own/verify/spatial-choice.sh 7cd0f8c7fd7071570f3ccda740240c1cf8102fab <fresh-SSD-output>` on the isolated cycle20 revision (before subsequent code table).

### Cycle 21: fixed immutable common Latin code map

- Prior actual renamed TypingModel SHA256 `4bd6f852468d725683473f54816aff0ef8b98066c31f6bfdd9699e68421f1f05`, actual new `4b5d2574fda71e294314f7c79bc67fb12f0e1a342b3e217fe4896c7851bf83d7`, replay `7e0e755e2b1049751de3be73f40ccd28a20157fcec66e0028db84fc1e75d3395`. Constant 256-int table (1KiB per loaded model) directly stores existing immutable Latin code IDs; sparse map remains for UTF16 units above 255. Same missing value 0 and last-write behavior. Every UTF16 code unit across all seven actual language models exactly matched (458,752 queries), 245 declared character entries including zero, 15,519 public known-word indices. Two array partition/init invariants UNSAT, one wrong-boundary exclusion SAT (`latin_code_partition.smt2`).

| Workload | Old ns/op | New ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| EN public character mix,1M calls/round | 2.26 | 0.52 | 0 / 0 |
| ES public character mix,1M | 2.40 | 0.54 | 0.41 / 0 |
| EN Unicode mix,1M | 3.31 | 1.04 | 5.32 / 5.31 |
| ES Unicode mix,1M | 3.79 | 0.94 | 5.60 / 5.31 |
| EN actual word indices,33,465 | 463 | 450 | 0 / 0 |
| ES actual word indices,33,000 | 533 | 505 | 3.40 / 0 |

Common character lookup microcomponent 4.3×/4.4×; actual word indices modest3%/6% faster, Spanish index allocation eliminated. Numbers below a nanosecond are throughput over a hot inlined host loop, not a standalone timed phone call. Reproduce `scripts/own/verify/latin-code.sh 3bf04c41 <fresh-SSD-output>`.

### Cycle 22: one fully overwritten shape-frame scratch per swipe

- Actual entire `SwipeDecoder` class extracted from prior source (separate unrelated `SwipeReader` wrapper excluded) and renamed SHA256 `6762f5012002d2c02bccbff5436e031d9638471eb7deeb3ca492332ac7d19cef`, candidate class `e4c870e4d32c5d607c0cedeecf6d90f3d52c7651f3873af6a36c430792fd7222`, full production candidate file `ab713657b15f3130646a7e4e186f36a804d6d878f018f07d3f69449b03c37ff3`, replay `08c64f358ab98f0f834d2af054e181126bef31c36982fb09afdf4f5afeb53465`. All three frame values overwritten before each use, identical floating arithmetic order, scratch local to one swipe. Actual separate shape-only decoder path (optional neural providers null; unrelated unavailable provider interfaces throw if used), 64 EN +64 ES exact full outputs from public words and deterministic timed/untimed geometry, 779,539 initial candidate counts, 576 bit-exact returned text/cost pairs. One abstract complete-overwrite obligation UNSAT, one stale-slot negative SAT (`swipe_frame_scratch.smt2`).

| Workload (16 actual reads/round) | Old ns/swipe | New ns/swipe | Old/new bytes/swipe |
| --- | ---: | ---: | ---: |
| EN timed and untimed swipes | 2,643,883 | 2,480,898 | 1,211,678 / 1,162,566 |
| ES timed and untimed swipes | 4,150,903 | 3,911,969 | 2,231,540 / 2,170,793 |

Host shape-only decoder 6–7% faster, allocated ~49/61KB less per read. No extra retained path. No inference-model or physical-device claim. Reproduce isolated cycle22 revision `c71e888e` with `scripts/own/verify/swipe-shape.sh 99c0d3e6 <fresh-SSD-output>`.

### Cycle 23: stable primitive swipe prefilter and quick shortlist

- Prior actual shape decoder class renamed SHA256 `a061aafb5a6b2a2c8bd1136b7dc75443e3c65fd49767dc5fddf9ace1eab8591b`, actual candidate class `69a3ff271e6f730d4656116b0db52d6747572a74d43f1f112b04a529395198f8`, full production candidate file `ba56d439a04e5d94f63d1d59fa3208ddfdfc2222c1e811dcde5c13ee9bf9cc3a`. Actual Kotlin primitive stable merge retained exact previous ascending Double order and first-seen ties, same rough and quick costs, limits, context and final selection. Direct 1,720 exact ranked prefixes (497,632 returned indices) across size0..8,193, exceptional Double values, repeated scores, sorted/reverse/random, zero/invalid limit and complete vs partial rank. Another128 exact full shape-only decoder outputs, 779,539 initial candidate counts, 576 candidate/cost pairs bit-exact (real public assets and deterministic timed/untimed geometry). Four bounded merge cursor/tie obligations UNSAT, one wrong-tie negative SAT (`swipe_rank_merge.smt2`). Initial replay `99f1f6407ff25c41585cb7df6790218b5fb909370e2894b00690f34f17a63a01` revealed baseline EN tier transition, so increased warmups to eight and report stable second exact replay `96b41303dd646d307b82e4b506438d43a146ff6e04874f4223be828b596d640f` rather than overstated first result.

| Workload (16 actual reads/round, eight warmups) | Cycle22 ns/swipe | Candidate ns/swipe | Old/new bytes/swipe |
| --- | ---: | ---: | ---: |
| EN timed and untimed swipes | 2,564,895 | 2,111,466 | 1,162,442 / 1,056,128 |
| ES timed and untimed swipes | 4,010,628 | 3,112,618 | 2,171,741 / 1,944,576 |

Shape-only full actual decoder 1.21×/1.29× faster, 106/227KB less allocated per read. No change to quality, neural ranking policy or candidate selection asserted beyond exact scoped outputs, no actual neural provider or physical device timing. Reproduce `scripts/own/verify/swipe-shape.sh c71e888e <fresh-SSD-output> rank`.
