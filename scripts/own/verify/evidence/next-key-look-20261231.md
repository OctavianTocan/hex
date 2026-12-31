# Next-key appearance and motion · 31 December 2026

## Exact candidate

- Source `e539d698e5e4f3ec4898388bd4e0cd653048dc91`, based on signed own release 29979180, revision `960c93a3f0f89da2fd11642c7ed539114118d1ce`.
- Minified, non-debug own QA APK 29979228, built with the normal own flavor and disposable local fixture update endpoint: 333,429,451 bytes; SHA256 `4c6212bdec9b1c66eefa00a37142e6c7652f3dc3687807c006e384623e561447`. All 48 JNI functions and required callbacks present. No production signing material in QA.
- The comparison uses a dedicated authorized Android 13/API33 physical lab handset, same normal display geometry, with disposable synthetic editor and paced touch instrumentation only. No real user's app content or dictionary, no personal device. Screens and video retained privately; no serial, account or host details here.

## Production checks

- `HintCheck` calls compiled production `HintFrame`, `HintPalette`, `HintTally`, `SettingsSchema`: 2,560 motion/time/system-policy combinations, 217,728 composite edge/label contrast cases, 100,000 tally traces; exact allowed choices/range/default; zero broken. The finite palette model covers varied opaque/composited colors and alpha, not all possible photo pixels. Final edge contrast ≥3, label tint preserves min(4.5, initial contrast) within .02 on modeled surfaces.
- Independent continuation enumeration in `Words`: 9,240 prefixes, English 3,540/4,564 and Spanish 3,597/4,676 clearly predicted under the existing policy (not accuracy or an assertion of physical display). Original policy retained. Full Words, including 7,347,200 model-answer cases and 7,994,725 dictation timing positions, zero broken.
- `Slide`: 833,376 geometry/word-snap, 110 whole-field/alternate snapshot cases, 2,678,673 directional transitions, 23,617,968 positions, 678,632 text and 50,480 + 43,902 gesture cases, zero broken. `SelectionCheck` 524,288 +247,808; `UpdateCheck` 1,572,864; Typing 3,707, zero broken.
- Settings: 39,374 values written/read, 3,034 invalid files, 296 preset combinations, 3,520 interrupted persistence cases, 304,929 valid files, zero broken. Generated 212-row guide exact; separately enumerated actual Kotlin schema yielded 258 concrete paths, 258 expanded written paths, no missing/extra; dynamic model choices intentionally defer to runtime guide.
- Source bindings `next_key_contracts.py` and abstract SMT `next_key_visual.smt2`: 4 UNSAT prohibited cases and 3 reachable positive cases. These check scoped source and modeled obligations, not universal code refinement or correctness of arbitrary predictions; Rattle compiler unavailable.

## Real settings, persistence, rendering and privacy

- Initial visible existing switch off; enabled explicitly, new Next-key highlight page opens. Actual preview showed distinct Outline (quiet edge/fill), Tint (stronger interior marker), Underline, Corners (four segmented outline strokes). Warm color and 95% emphasis chosen, Pulse once selected. Actual 5s screen recording of replay captures repeated red marker widening and returning to rest; the key's own label/geometry remain stable. Only finite entrance, not a continuous animated ring. System-policy negative checks are in compiled production model; no lab accessibility setting changed.
- Cold force-stop and relaunch, reselecting the lab IME because Android returns to default after the stop: selected Corners/Warm/95%/Pulse still displayed in Settings. Actual physical typing of the synthetic prefix `Th` shows warm red segmented cue on E rather than the original teal outline; ordinary editor text unchanged by renderer. Secure no-personalized-learning version of the same editor, same actual prefix, same enabled look, shows no cue.
- Consent off: after Off, On/default and On/custom workloads, aggregate reader returned zero next-key records even with actual cues visible. Turned on only the independent performance/prediction consent via real Settings. Controlled 24×`the ` / 96 physical taps at 150ms cadence: two aggregate windows, 72 requests, 72 candidates, 72 drawn, 72 literal compared and matched, all 72 request-to-draw ≤32ms, zero unexpected fields; measured sums 918ms computation/1027ms to actual draw. This repeated synthetic string is a delivery/measurement positive control, **not an accuracy benchmark**.
- With consent still on, equivalent 96-tap workload in synthetic editor setting `IME_FLAG_NO_PERSONALIZED_LEARNING`: 96 accepted, no highlight, exact aggregate output byte-for-byte identical after field retirement and instrumentation process restart; no new window, count or unexpected field. No personal content or text saved in aggregate reader. Prior allowed aggregates remain until explicitly removed, as designed.
- Exact prior lab default/enabled IME/display size and density restored; only four disposable candidate/editor/bench/metric QA packages removed, no other app or system settings changed.

## Comparable paced input

Actual event-down → synthetic editor `TextWatcher` on 3 independent 192-touch runs (65ms cadence) per state. Every run accepted all 192 taps, zero misses. Same preceding baseline app source (PR85) and fixture. Cold/warm order, host and device background load, memory GC, Compose and Android frame counter variability prevent inferring a universal performance improvement.

| State | p95 input→commit ms | p99 ms | Janky frames, modern % |
|---|---|---|---|
| Previous Off | 28 / 27 / 27 | 29 / 29 / 32 | 10.67 / 7.39 / 6.92 |
| Previous On | 28 / 27 / 27 | 29 / 29 / 29 | 6.53 / 5.11 / 5.24 |
| Candidate Off | 28 / 27 / 27 | 36 / 30 / 30 | 11.37 / 8.24 / 6.79 |
| Candidate On, default | 27 / 27 / 27 | 28 / 28 / 28 | 8.73 / 7.76 / 5.47 |
| Candidate On, Warm Corners Pulse 95% | 28 / 28 / 28 | 31 / 29 / 30 | 9.59 / 6.49 / 5.17 |

Default On event p95 stays 27ms, same as the prior warmed baseline; customized cue remains within 1ms. Candidate default Java heap observed about 31–32MB, PSS144–145MB vs previous enabled ~52–55MB/149–164MB; custom warmed heap~55MB and PSS107–141MB, with different cold/warm state and graphics cache; not a controlled memory-saving claim. No claim about the owner's actual Fold or sustained battery drain. Stale traversal cancellation is policy-preserving; measurements are not proof of speedup under every prefix.
