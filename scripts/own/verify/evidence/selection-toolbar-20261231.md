# Selection toolbar · 2026-12-31

The prior real synthetic Android editor showed the blue Select control but a Right press moved the collapsed range `8:8 → 9:9` instead of extending it. This candidate keeps the anchor when a selection crosses or collapses on it, obtains only a bounded editor snapshot, and applies the range to the same current editor. A fresh/secure editor retires Select mode. Ordinary navigation remains available and mixed-bidi or unsupported visual layouts retain the native fallback.

## Exact checked candidate

- Source `db490425f5553827f561a668e2ef8443dfc50803`, lab version 29979225, unsigned APK 333402459 bytes, SHA-256 `c62e57387157b59da569caa89f04c3de1e50a5fd57166ee8a5d345ab77e9f200`; signed only for lab installation with the disposable certificate.
- Compiled production range logic: 247,808 oriented/cluster/edge/hard-line/RTL/invalid-snapshot cases and 524,288 owner/mode lifecycle transitions. Existing broad typing-order, geometry, gesture, settings, dictation and scene checkers passed, including 23,617,968 actual finger-position checks and 48 native JNI checks. `selection_toolbar.smt2`: 3 UNSAT counterexample queries, 3 SAT witnesses. These are bounded contract checks, not a Rattle-kernel or whole-application proof.
- Actual dedicated Samsung SM-G780G Android 13 / API33, synthetic Android editor, normal 1080 × 2400 display; tapped the actual toolbar after enabling the Editing row in Settings and visually confirming its position. No personal content used. Exact captured editor anchor/focus, not just icon state:

| Scenario | Actual range sequence |
|---|---|
| Collapsed, Select on; wait 1 second, Right, Left, Left, Right, Right | `8:8 → 8:9 → 8:8 → 8:7 → 8:8 → 8:9` |
| Start, End, Select off, Right | `8:0 → 8:16 → 16:16` |
| Existing forward range; Right, Left | `6:10 → 6:11 → 6:10` |
| Existing reversed range; Left, Right | `10:6 → 10:5 → 10:6` |
| Hard lines `abcde\nxy\n123456`; Down, Down, Up, Up | `4:4 → 4:8 → 4:13 → 4:8 → 4:4` |
| Emoji and combining graphemes; Right, Right, Left, Left | `1:1 → 1:3 → 1:5 → 1:3 → 1:1` |
| New editor while Select active; Right | `3:3 → 4:4` |
| Empty editor, Right, Up | `0:0 → 0:0 → 0:0` |
| Secure editor then return to primary; Right | Secure `2:2`, editing row hidden; primary `8:8 → 9:9` |

Screenshot at the collapsed Unicode anchor shows the blue Select state remains active (`1:1`); secure field screenshot shows editing row absent. These screenshots are synthetic private lab evidence, not release assets. Original Samsung default/enabled IMEs and display size/density verified restored; both owned QA packages removed.

Native fallback behavior in every third-party editor, soft visual wrapping and mixed bidi are not claimed from this one physical test. The bounded production range checker covers pure RTL/invalid/partial cases; the fallback remains constrained to the same editor lease.
