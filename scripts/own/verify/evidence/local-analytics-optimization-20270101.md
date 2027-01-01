# Measured local analytics batching and report aggregation

## Exact candidate

- Source `be0c749c5c3f6f109427902150c1ca6c977710ea`, ordinary build29979733, actual `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333969948 bytes, SHA256 `d9972d18e4d0d0abe3d65ee4a8f417d4567a0d5fae033abe3cd04fe196662d27`. Actual final `TypingStats.kt` and `CorrectionTrace.kt` SHA256 identical to measured source below. No new telemetry or privacy changes.

## Production checks

Two measured improvements to existing opt-in local analytics: atomic in-memory successful-key tally and exact correction report aggregation. No new telemetry, raw text, words, real analytics export, real editor, physical phone, microphone, disk history writes or external requests. Mini-001 AMD Ryzen 7 7735HS host, Kotlin JVM2.4.21 using app's language level2.1 (actual Gradle plugin2.1.20), JRE21.0.12, processor count2/low priority, current-thread ThreadMXBean, three warmups/nine alternating timed rounds. Exact extracted actual source/asset hashes verified. Scope is host component time, not end-to-end keyboard latency.

### Cycle 8: successful-key stats batch

- Actual source from #103 ancestor `688bb3886`/merge `3f6fd1e2359a4135d4728499b313360aa4115af0` renamed object only, previous SHA256 `41b415edf8f5e9bad135767c90e2b6b25408f0a8faca0b6cbea4ca7ecab12ec4`, new actual TypingStats.kt SHA256 `eb589072ecc6499860eacdf488f3acd59974df91c73c4936187d89732b5a460f`, replay log SHA256 `2d8c140ec3a5b9d0962574706fd3b23b89c44468c7916b16f5db99a7ae06e9cd`. Existing Android API jar/coroutines library compiled actual classes; unused reason declaration supplied from app; synthetic fixture sets only own process' in-memory consent/pending/scheduled states by reflection, never attaches Context or opens a database. The positive key path runs the actual production tally; worker scheduling intentionally suppressed to isolate local computation, not a production change or a test of SQLite.
- 128 synthetic combinations incl language valid/blank/invalid, active-duration limits and committed-letter flag exactly identical numerical daily/hour/language/duration/letter tallies. Retired and disabled consent tokens produce no counters; 4,096-cell cap retains same aggregate counters while dropping optional synthetic word entries as needed. Actual `KeyboardEngine.noteTypingKey` still validates `measureField()` before passing the token, no new private editor routes. Existing source vocabulary/learning privacy contracts pass. The new key batch takes one LocalDateTime snapshot under one consent lock, so the component cannot split individual counters over midnight or reset; preserves numerical metric names, bounds and order. Three abstract consent/aggregate/day obligations UNSAT, two negative controls SAT (`stats_key_batch.smt2`).
- Actual 29,952 calls/round, nine alternating warmed rounds: median589→255ns (2.31×), allocations716→453 bytes per successful-key tally. Raw rounds show JIT/clock variation; this is a measured component median, not a promise of physical input latency. Reproduce with `scripts/own/verify/stats-key.sh 3f6fd1e2359a4135d4728499b313360aa4115af0 <fresh-SSD-output>` and existing SDK36 / Kotlin coroutine jar.

### Cycle 9: correction report aggregation

- Actual production CorrectionTrace object old renamed source SHA256 `6cdda73f517ad668902f65848a98053af6e3e21f731fd3ee6599302fe31b4a0d`, final source SHA256 `bc704aae4140aac5afd3c55626baa1cc163e0f6a2021f268bcaf43b879a9fd88`. Android's existing SDK37.0 `org/json` Java port compiled locally with the repository's existing annotation/import-only adaptation; unused history/logging routes throw if called. Exact final replay log SHA256 `cf6d9fde233bc4bac9ebbddd6597e1d466cd543453cf945af513006d0cb9fdb9`. Only synthetic JSON rows, no real exports or raw user content.
- 700 full textual report comparisons, 66,800 deterministic synthetic rows, reverse order, missing/unknown fields, duplicate and out-of-order episode links. Exact string outputs; explicit positive duplicate/out-of-order correction and manual-pick links and foreign undo exclusion. Preserves stable display group order, earliest encountered tied counts, last-seven report day order, settings pack count fallback, same labels and observed-not-accuracy note, distinct accepted/undo/manual links. Four scoped distinct/link obligations UNSAT and two unlinked-count negative controls SAT (`correction_report_counts.smt2`).
- First iteration one scan halved large allocation but slightly regressed 10k-row latency (12.78→13.10ms); it was **not retained alone**. Refined with local formatting/settings caches and eliminating repeated unused getter/count work. No cache escapes the report. Final paired measurement:

| Workload | Previous ns/report | Final ns/report | Previous/final allocated bytes per report |
| --- | ---: | ---: | ---: |
| 300 synthetic rows, 40 calls/round | 537,747 | 358,950 | 620,000 / 303,464 |
| 10,000 synthetic rows, 8 calls/round | 12,350,864 | 6,943,211 | 16,700,008 / 1,922,032 |

Small report1.50× faster; large1.78×, allocation ~88.5% lower. This is report generation only, not typing correction quality. Reproduce `scripts/own/verify/correction-report.sh 3f6fd1e2359a4135d4728499b313360aa4115af0 <fresh-SSD-output>` with existing SDK Android JSON sources. Exact actual synthetic comparisons and limited abstract properties, not universal Android/DB refinement.
