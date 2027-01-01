# Measured meeting, annotation and dictation audio-path improvements

## Exact candidate

- Source `8d471a41115a55263d8003aec99bb1d7b2c31e11`, ordinary build29979743, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333970072 bytes, SHA256 `75930cce80ab7b0d8d99fd43e0c2cc88379a15f48679e05cc7193d61186698ad`. Six independent measured same-domain audio-path improvements combined; final changed production source hashes match measured iterations below, no unrelated changes.

## Production checks

Measured audio-path optimizations on actual production Kotlin components on mini-001 AMD Ryzen 7 7735HS, Kotlin JVM2.4.21 using app language2.1 / JRE21.0.12, processor cap2 and lower process priority. Three warmups, nine alternating timed rounds, ThreadMXBean current-thread allocation. All transferred source hashes verified. Inputs are deterministic artificial numeric PCM only; no real user recording, microphone, playback, speech model, personal data or network transfer of content. No claim to end-to-end ASR quality, speech-model latency, battery performance or physical keyboard timing. Real ordinary Android package gates separate.

### Cycle 10: bounded meeting/annotation PCM segment reads

- Actual previous `MeetingSound` renamed source SHA256 `4ef0fa4eacf91205aba88352c70110d2f7ff0528b119442b0be40dc1f72fb697`, actual final source `122e6b5f1c17f290192f0f2a49d12fa6cb204341cdaa4bed78e273675a3f5ac0`, replay log `42ecdaf68bd857910db9dc4585309d576727918c717778486b8e876fe6ffcf1d`. Actual source compiles with real Android SDK jar; only file read invoked. Synthetic 65s deterministic numeric PCM WAV generated in explicit SSD-backed fixture and removed after replay. No microphone/audio output.
- 1,583 exact little-endian PCM slices, expected every sample, identical old/new file positions and four matching EOF/invalid exception classes. Preserve original segment seek and exact readFully behavior, use max64KiB scratch rather than whole second byte array. Four bounded chunk coverage/file-position obligations UNSAT, one wrong-byte-count negative SAT (`meeting_pcm_chunks.smt2`).

| Workload | Previous ns/slice | Candidate ns/slice | Previous/candidate allocated bytes/slice |
| --- | ---: | ---: | ---: |
| 30s piece,75 calls/round | 251,814 | 176,060 | 1,920,207 / 1,025,743 |
| 12s live piece,100 calls/round | 85,039 | 70,346 | 768,208 / 449,744 |
| 100ms piece,1,500 calls/round | 2,323 | 2,304 | 6,608 / 6,608 |

30s host warm file-read component latency down30.1%, allocation down46.6%; small path unchanged. Reproduce `scripts/own/verify/meeting-pcm.sh d3aef234d32c3a2cf1dd0ff334f7bf84322a8171 <fresh-SSD-output>`.

### Cycle 11: overlapping meeting/annotation quiet-window scan

- Former exact nested loop extracted from actual `MeetingWords.quietest`, minus file read and constant initial offset to isolate the scan. Actual extracted source SHA256 `435fd9c38e8cc64cf1d8cd1712e68514a8d553b1845abe84ae8737c7c9ccda49`, intermediate production MeetingRules helper SHA256 `e88a782708ee4f3f89d338187eb9fe4f103f85da5c0cb51088280f8114395f89`, log `4585ff52206789e593905e81f5913174b4882e4c56cba139ed057b5839c19c66`. 1,566 exact synthetic arrays incl short/exact/partial step, silence/ties, full signed range, deterministic random. Preserve original 200ms absolute-energy window, 20ms jump and first strict tie; 90% overlapping windows update exact Long sum by departing/entering terms. Caller still reads same PCM and adds exact file offset. Three integer/earliest-tie obligations UNSAT, two negative controls SAT (`meeting_quietest.smt2`).
- Actual 192 calls/round: 10s last-third scan754,949→129,619ns (5.82×), 4s304,326→52,571ns (5.79×); allocations unchanged17 bytes/scan. Independent measured source helper, not full meeting transcription. Reproduce above script with optional `quietest`.

### Cycle 12: avoid duplicate speech segment trim/padding

- Former actual expression `pcm.copyOfRange(span.first, span.last + 1).let { if (it.size < RATE) it.copyOf(RATE) else it }` paired with real production MeetingRules.speechSamples, actual SpeechEdges.speechSpan. Final MeetingRules.kt SHA256 `bcf4a82f140b82a6e314d258b5000cfbff1416c5010f60cdb4a5e3d775c8b9ab`, replay log `bdeb380f2a8a819425d1894e9bd799701c2958907d522e8ba1ac34e35df915a3`. 1,105 valid exact range/padding/actual speechSpan probes, same contents/zero-padding, reuse only complete locally-owned >=1s segment. Actual sole caller MeetingWords.write no longer uses original PCM after handing result to decoder; no preview/in-flight capture alias. Three scoped valid-span/padding/reuse obligations UNSAT, one unsafe-partial-reuse negative SAT (`meeting_speech_segment.smt2`).

| Workload | Previous ns/slice | Candidate ns/slice | Previous/candidate allocated bytes/slice |
| --- | ---: | ---: | ---: |
| Full selected30s,96 calls/round | 190,119 | 405 | 960,034 / 18 |
| Trimmed10s of30s,96 | 32,660 | 32,819 | 320,034 / 320,034 |
| Short padded,480 | 5,394 | 3,451 | 48,049 / 32,033 |

Full alias speed is a conditional skipped allocation path, **not an ASR speed ratio**. Trimmed comparable CPU/allocation; padded component1.56× faster. Reproduce above script with optional `segment`.

### Cycle 13: reuse/clear quiet-input centered scratch

- Actual former SpeechEdges.kt renamed source SHA256 `cbbd20a72b340e0ac0eba766e824592c5fd2e56e825d42f914773053dd1912ea`, candidate source at this iteration `a9c8250eda496eb791294deccc167bf03ca88b11924b6ada54e90779544e5e97`, log `b0b41c939d88da1951a1af363bc77bca562725f88e5420ba744dc1bdf01c31b2`. Actual private period comparison via paired reflection (same overhead), 1,036 exact periods and 16,000 observed bit-exact RMS/voiced/stretch boundary comparisons on artificial samples, zero scratch verified after each call/observation. Same mean, decimation, lag, multiplication and floating summation order; short-lived scratch is cleared in finally, no added retained audio content. Three abstract decimated-index obligations UNSAT, one wrong-lag negative SAT (`voice_period_index.smt2`).
- 11,999 calls/round: median21,064→7,695ns (2.74×), allocations unchanged17 bytes/frame including reflection. Pure synthetic pitch component, not model speed/accuracy. Reproduce `scripts/own/verify/voice-period.sh d3aef234d32c3a2cf1dd0ff334f7bf84322a8171 <fresh-SSD-output>`.

### Cycle 14: exact short-frame integer energy

- Actual previous (cycle13) renamed SpeechEdges source SHA256 `0943a5216dbf8a63ec9b8578e011c178ba7ecb353b5076a0a92bac423d0eff`, final SpeechEdges.kt `6a9102bbcb65b97e18291b01e160a4366a9b43f68cf2e605a0a92bac423d0eff`, replay `4119f1e79b20f42a13b98c150aab5df8f71c3ae32a7aeb5f21f533d36da061a9`. 4,108 exact actual RMS bits, tone decision/voiced and stretch boundaries incl max/min signed samples, artificial frames and 1,000,001-sample original fallback. Short frames' integer products and partial sums precisely fit binary64; convert exact sums to Double before original residual comparison. Longer input uses unchanged previous accumulation. Two symbolic product/partial-sum bounds UNSAT, one unsafe32-bit accumulator control SAT (`voice_energy_bound.smt2`).
- 20,000 calls/round: regular voiced-level artificial frame1102→930ns (15.6% lower), below-gate416→126ns (3.31×), allocations effectively unchanged. Exact measured full VoiceTrack.observe component outputs, not physical capture. Run voice-period script with optional `energy` and before state `0c759bd9`/`7c8d5794` after rebase to isolate this iteration. No new audio retention.

### Cycle 15: overlapping dictation squared-energy cut

- Actual previous RecordingSilence.kt renamed source SHA256 `1e8f72d75d8f72033b74c0efb7376e2a7920be3cfdd4196b503ff79fc34c2f90`, final source `d22f5b5809f5f2a94221a8e288d0225103360a4b4f8e78e75eca945e8acf773f`, replay log `71e6e8a7722811530e832cfab0115ea4e90290c19c59f7b3e87eaeb874a2fa0b`. 2,040 exact actual squared-energy cut windows including nonzero offsets/no complete window/partial step/silence/ties/signed extremes. Same 3,200-sample squared-energy score, 800-sample jump and first strict tie; 75% overlap update exact Long sum and preserve prior no-full-window return. Three scoped rolling integer/earliest-tie obligations UNSAT, two negative controls SAT (`dictation_cut_energy.smt2`).
- Actual 192 calls/round: 10s scan414,327→68,318ns (6.06×), 4s162,946→25,942ns (6.28×), allocations unchanged33 bytes/scan. This is dictation segmentation CPU only, not actual speech-model latency or content accuracy. Reproduce `scripts/own/verify/dictation-cut.sh d3aef234d32c3a2cf1dd0ff334f7bf84322a8171 <fresh-SSD-output>`.
