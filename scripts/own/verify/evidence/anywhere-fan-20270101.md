# Stable Anywhere, floating controls and secondary icon coverage

## Exact candidate

- Source `403ca075e0ce6e19d3841d390974f4c6f911eb8f`, ordinary build29979924. Real package `com.octaviantocan.hex`, minimum SDK29, all 48 required native functions/callbacks present. Normal ordinary APK assembly passed. Unsigned333998085 bytes, SHA256 `92a8becb5b44c2ff10111818c0945edc2100ff9618f34a2da23f89d9604a220d`; identical APK with existing isolated lab certificate SHA256 `0b666ff16f6fa9b1df9eb0711b0010bee02b0381e5fb6f22b691c2624bd56441`. Canonical signing, source-bound private receipt and independent served-byte acceptance are separate required release gates.
- Final production render, not the failed earlier compositor candidates, was actually exercised in existing read-only isolated Android API36 emulator,1080×2400, no audio, airplane mode. No physical device/Fold, owner data or microphone access. Normal mic remained denied. Original setup sentinel only applied to fresh disposable package; ordinary Settings and consent UI retained.

## Production checks

Owner's actual reference showed five separate white oversized actions around a displaced X; the owner also reported missing optional Apple-style menu icons and hard-to-move floating microphone. Exact prior signed live29979876 baseline demonstrated displaced center (idle x972→open x662). The first two ordinary candidates af9c92fc and 0bd959b6 were not merged: first had a stale width and poor edge fallback; second had a real compositor transition moving the accent center x689.5–1066.5/y908–1280.5 and absent in 4 of 64 video frames. Final source preserves one real bubble WM window throughout, edge-aware bounded four-action cluster, visually connected separate non-touchable fan under the actual OS touch-obscuring threshold (.76 observed), true small action target windows, no giant transparent touch-intercepting rectangle. Opening reveals petals around actual origin; no Scratchpad on radial surface. Existing dictation-private scratchpad fallback remains independent. Tap outside uses outside-touch notification without consuming the background event. No system window override or permission bypass.

- Final actual transition34/34 source video frames contain one accent face, x973.0–973.5/y1153.5–1154.5: <1px movement across open/close, same actual root Window61249d2. Video SHA256 d8b68a8ae0b161b75db0016c0fe21b47d71fb29b0148448779f878e195271fc1. Actual steady state four action windows, one non-touch visual, one body; closed exactly one. A tap at (850,1145) in the visual fan's bounding rectangle but outside all target/body rectangles dismissed it, actually changed the underlying synthetic Settings slider135→185 exactly once and did not launch a tool or log Android untrusted-touch blocking. Reset restored135. Actual top-left and bottom-right 320ms drags produced compact constrained grid fallback with all four targets within the real `[0,128][1080,2337]` safe display; no clipping or center replacement. Dark center PNG e7deb5e934630646a6d653176ef2a35b32f23322f36e3c98148e41127a1de909; light bottom PNG6b73cdd4c357b4d376b1db2e13243055c225557326a7d3aba33ee0397085b794. Rotation while open removed petals/backdrop, retained same Window61249d2, then restored portrait and original free rotation. Animator scale zero yielded actual normal six windows/open→one/closed and restored prior null setting. Actual overlay permission revoke while all six open removed all of them. Not a claim of spoken TalkBack focus or actual Fold cover/inner parity.
- Previous exact second ordinary candidate0bd959b6 with final-identical production `PhoneIcons.kt` and `FloatingSurface.kt` blobs d69b60937fba4c7cddc469a5d9a33c90139a70be / f1670a4412191f6716ea9e66bbd57bda51197f3e: actual H4X (confirmed selected and current method `com.octaviantocan.hex/ly.anoma.hex.keyboard.HexKeyboard`) Tools menu and secondary editing, all twelve original semantic menu icons and original arrows/undo/redo/delete/disabled Copy/Paste. Actual Settings Tools/Suggestions and optional icon family switched independently. Live menu PNG20bee1ce95bb0c32e1cfde3fe5ab266047a5d6291cc5f4b65d57bbd3afdf7d55; editing PNGf24959ec89e920ad4176fb9756d5fb2f7af965d737804fec4c204d7c4fb8cc4b. Actual same-normal floating sample has Cancel scallop, Hide keys round, Finished square, transcript over animation, 48dp target widths; actual corrected240dp sample tree shows Cancel[225,1875][351,2001], Hide keys[351,1875][477,2001], words[477,1875][729,2001], Finish[729,1875][855,2001]. Normal compact and sample comparator PNGa7a3b444624ed94d4323c50fa1e6448de27ed85f05c9cab565dfa0e54c9762f1. Actual floating mic moved horizontally/over lower real keys then top (960,1145)→(540,2120)→(130,400), synthetic editable `a` unchanged, one microphone visible, no capture. Not actual live speech or physical latency evidence.
- Actual final ordinary package from non-editable Home: open Anywhere→Annotate→explicit disclosure Start→native microphone permission, denied; explicit microphone-needed guidance, actual projection null, no pen/capture service. Native direct Quick Settings Annotate tile initiated same fresh actual permission flow, denial no recording. No mic grant. Existing Android consent remains distinct from menu authorization.
- Separate test-only screen-only fixture, distinct `com.octaviantocan.hex.annotationfixture` package, exact final Anywhere source and real native projection/pen/service/UI except explicit removal of microphone permission and audio worker; no actual microphone or user audio. Fixture unsigned329541268 SHA2567df37ea4f2619da943ad8d92ed57b39fe8d8d5590ab0bb804db4751d62b23b24, isolated lab-signed SHA256799f721b2e0b2f3e25f3ed3d2667a1df82e1ffcc6b0d675b843688b7c795f875. Actual fixture from Home through Anywhere reached Android native projection chooser; cancel returned explicit nothing recorded, actual MediaProjection null. Direct QS retry reached fresh native consent; grant on disposable synthetic Home only, actual projection manager TYPE_SCREEN_CAPTURE; actual one compact timer and Stop pill, tap expands, choose pen then draw actual red stroke over blank Home, tap Stop:35s/1 picture review, native projection null and no annotate control/sheet, back to same Home. Fixture consent PNG08a48e61d4635331ffb220e8c2ad28e8e3ff30b015906b097bc262703689c666; active PNG5c3724a753ca4ac7067cc2e1bf97c24c4dfc9e1a9c60479678ceaafb139fd96b; stroke PNG13c12fc8d1f3495c79ad7e2376fcacfa784c4fa8d3ab67440a7d9f620399b00e; Stop PNG205b5f426844f1a51906164c57b837d00abb45519eb3fba4d55b3a7fea668aa4. This does not claim normal production microphone+projection capture verification; the fixture is not shipped and no permission path was modified in production. Both transient packages and exact test QS tiles removed, default Gboard confirmed, rotation free, animator scale null, projection null, original read-only AVD stopped and no saved snapshot, original config3834 bytes timestamp Dec29 intact. No personal data or physical devices touched.
- Scoped source `phone_icon_coverage.py`: 66 actual semantic identities,61 distinct original geometric assets,21 production files/55 route obligations,2 deliberate missing-icon negatives; no Apple/SF asset redistribution. `floating_control_contracts.py`, `anywhere_window_contracts.py`, `settings-reference --check` pass; geometry real helper 9,600 layouts (fan7,614, grid1,376, scroll390, too-small220),291 drag traces plus default edge3 densities. Scoped SMT geometry/floating obligations and deliberate negatives checked. Only owner-requested visual behavior and existing targeted optimization cycles below, not general optional quality gate.


Four targeted actual-source gesture helper cycles, mini-001 Ryzen 7 7735HS / Kotlin2.4.21 JRE21.0.12, same JVM processor cap2 and lowered priority, ThreadMXBean current-thread allocation, eight or twelve warmups/nine alternating timed rounds. Synthetic editor windows and swipe candidate text only, all 65,536 UTF16 units and malformed, emoji/CJK/combining and Latin boundaries, no actual device/real editor/audio/model/user data or new collection. Same java.text.BreakIterator API and motion/editor ownership transactions. Host component measurement, not physical gesture/frame/Android ICU latency claim.

### Cycle 60: bounded primitive gesture distance buffers

Actual `BoundaryLengths.kt` 1e3484458c529a3105cb9d95ddb7c6d100c39b22a2c7a9c74fce51ab99131499, intermediate actual complete `DeleteSlide.kt` 31032fe2b55fcd92fbe760f53e4b65be7ba8b46afad91099064cfd69bba97c96, actual `SpaceCursor.kt` 77b2bed35d318ecdb21b3aff1acb464527433194fdee7847b54f1df3e3d726c1. Exact pure excerpts DeleteSlide 2d6695e6d0ec205a3dc10b236ff013ae4f8c2ab8cdf500bd44cdb52d769cc5fa vs prior f9d5b03e5f37d0056bad2e86c4bbdc90d2289f4761f360f441ac30600f665faf, CursorSlide 22b7679a4c3a1931019fd3c0803e61c184f0b639e9ee70a68fea54ad096a21dd vs prior 16397d0f7bdf59c78fe77bd6807c3087c9c8dd332fc801d08c92f4957fd0b805, replay 699ab4815df2778e49a7c5a7d7b0b16b551e13fea351c35490922a52c88046d0. Growing primitive bounded ascending distances replace boxed Int collections for cursor/normal/word-snap deletion, same exact platform boundary offsets, clipped full-window start exclusion, no data change until existing deliberate release. 135,277 word arrays +541,108 slide/word-snap arrays +270,554 cursor arrays,3,346,839 exact boundary values and2,001 primitive buffer controls spanning capacities 0–2000. Two scoped capacity/terminal ordering obligations UNSAT +2 negatives SAT (`gesture_boundary_buffer.smt2`).

| Window / helper | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 8 word | 136 | 129 | 91 / 83 |
| 8 slide | 319 | 295 | 358 / 312 |
| 8 snap | 630 | 391 | 288 / 234 |
| 8 cursor | 184 | 177 | 277 / 239 |
| 32 word | 351 | 334 | 106 / 130 |
| 32 slide | 977 | 913 | 1061 / 931 |
| 32 snap | 1385 | 1406 | 754 / 612 |
| 32 cursor | 650 | 600 | 981 / 738 |
| 96 word | 989 | 945 | 270 / 235 |
| 96 slide | 2661 | 2587 | 2248 / 2108 |
| 96 snap | 4633 | 4690 | 2175 / 1963 |
| 96 cursor | 1764 | 1650 | 2918 / 2293 |
| 512 word | 5085 | 4862 | 2234 / 936 |
| 512 slide | 13314 | 13302 | 17195 / 14673 |
| 512 snap | 37282 | 37735 | 25324 / 20545 |
| 512 cursor | 9469 | 8678 | 25285 / 16191 |
| 2000 word | 20058 | 19209 | 9406 / 3970 |
| 2000 slide | 60791 | 61334 | 76829 / 66968 |
| 2000 snap | 160376 | 166825 | 116197 / 96087 |
| 2000 cursor | 39296 | 34741 | 116598 / 72130 |

5,000 calls/round. Most allocations materially reduced; 32-unit word +24B, larger normal slide near-flat CPU, larger cursor ~1.09–1.13× with ~36–38% fewer bytes. Word-snap buffer-only CPU slightly regressed (up to4% at2000), corrected by cycle61 below (no isolated buffer-only release). Reproduce isolated `fdb5d947` vs `0f7207dd` using `scripts/own/verify/gesture-boundaries.sh`.

### Cycle 61: sequential grapheme iteration for word-snap

Actual complete `DeleteSlide.kt` bb652de6be494b513b53f6a19abd9f83f6f70dc3942bd86400fd7f976e7bcaa2, pure excerpt cc7886bc499801e5a58be499abd2e9b31c6e0790317de2a3c1a38d87bda4a05a vs exact buffer-only f516d1ecdd390b82709c83ea1b4071c36b9695cc9a36e663ab3b81bf7ad81bad; replay 8415c21f9f5ec5a8bef805be2c560e3fb62e05ef24c3001340f4f0d371e76735. Reuse platform adjacent boundary iterator rather than repeatedly seeking prior offsets; restore one/two steps on rejected apostrophe lookahead, no change to Latin/CJK/emoji/precise word selection. 270,554 exact word-snap arrays,1,005,041 exact values; scoped ordered index transition UNSAT +missing restore negative SAT (`gesture_word_snap_iterator.smt2`).

| Word snap window | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 8 | 521 | 416 | 234 / 250 |
| 32 | 1493 | 975 | 610 / 621 |
| 96 | 4470 | 2749 | 1949 / 1965 |
| 512 | 37796 | 14039 | 20529 / 14290 |
| 2000 | 154572 | 53185 | 96071 / 65718 |

2,000 calls/round. 1.25–2.91× actual component, minor small allocation increases (≤16B), 30–32% fewer bytes at larger windows even versus primitive buffer baseline, original word association unchanged. Reproduce isolated `3e7e7068` vs `fdb5d947` with `scripts/own/verify/gesture-word-snap.sh`.

### Cycles 62–63: bounded swipe undo anchor and single-pass retry order

Actual complete final `SwipeTyping.kt` 402aeea34dfe0de5998a2fc3fcdffc46e5a6773991351a3a09b68c5343542001, pure excerpt ecc4d421d835330d7b46bc0e80d5bc6d1396fd4f5b1d5052af5512034a15e489 vs previous 498dc6802fbc7588d43ea201f84036219be17c61bdcdb085826c074452b9a34a. Actual shared EditorAnchors e6bc18da3f427571e943dc68e3bfa762ede9a90ee4affe71d15060316a7f5ba1 and actual SpaceRules19e116e4d35d618e6d0f28c58264a9a079af53083aa3f98f01afd9bcbaa187c3, replay 3e79af7b1ad365e855b8a06c9062ff2604fe68756a0c3dc5a6d6f47be0bc0012. Same swipe undo ownership 64-unit suffix, literal last word, letter-by-letter flag; refined short path after initial 13ns regression. Retry order stable partition, normalizes each candidate once with exact same lowercase+smart apostrophe mapping, same rejected list/reset/position semantics and output order incl duplicate candidates. 282,144 exact undo decisions +11,433 stateful ordering queries,165,894 candidate entries incl all UTF16 code units, whitespace/case/combining/stale-place/change/reset. Scoped stable partition count/index UNSAT +rejected-first negative SAT (`swipe_retry_partition.smt2`); same shared suffix bounds proved in earlier cycles.

| Window / helper | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 16 undo | 45 | 45 | 0 / 0 |
| 64 undo | 91 | 59 | 48 / 0 |
| 96 undo | 129 | 63 | 299 / 0 |
| 256 undo | 130 | 59 | 299 / 0 |
| 1000 undo | 57 | 27 | 299 / 0 |
| 3 retries | 281 | 162 | 520 / 326 |
| 8 retries | 643 | 323 | 1021 / 581 |
| 24 retries | 1612 | 832 | 2674 / 1471 |
| 64 retries | 4145 | 2099 | 7216 / 3912 |

30,000 calls/round. Long undo component1.55–2.21× and no substring allocations, short equal after refinement; retry order1.74–1.99×/37–46% lower allocation, exact unchanged order. No actual model/decode quality claim. Reproduce isolated `281afcb4` vs `0f7207dd` with `scripts/own/verify/swipe-retries.sh`.
