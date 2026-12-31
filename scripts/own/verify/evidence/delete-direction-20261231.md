# Reversible Delete axes and complete live draft · 2026-12-31

## Reproduced on the signed release

On live29979144 (source merge `9177e2fad32995214b180a60c8e5f57ccedfe056`), with Slide to delete and Swipe up to clear enabled, a true Android EditText at caret8 cleared on a straight upward pull. An otherwise equivalent editor providing a complete, absolutely located surrounding window but omitting optional ExtractedText showed “Can’t clear this field” and did nothing. Moving Up→Side left the vertical ruler visible; Side→Up left the horizontal ruler visible; neither followed the finger’s present direction. This reproduces a concrete class of failure, not a claim that the owner’s Fold had the identical host limitation.

## Exact checked candidate

- Source `59cf59e02840f27d9054b7dafc79f48a10ed123e`, unsigned lab APK29979227 bytes333403239 SHA-256 `cca21d8e73e40dba11a53de2ef01e6891049d2f3b2ecb414e60cac03bd860fd6`. Actual production own classes, 48 JNI names, locally signed only with the disposable lab certificate. Transfer matched 321,597,696 bytes from the prior lab APK (11,805,543 bytes literal, 27.77× less transferred than a whole file) and complete SHA verified.
- Compiled `Slide`: 110 whole-draft release/alternative-snapshot/restored-anchor/stale-owner/protected/duplicate-range cases, 2,678,673 direction/neutral/visible-endpoint geometry cases, 23,617,968 finger positions, 678,632 text cases, 50,480 + 43,902 gesture sequences; zero broken. 524,288 owner-selection and 247,808 selection range cases; 1,572,864 update choice cases; 3,707 Typing orders; Settings file value, invalid, interrupted and correct cases all zero broken. `gesture_contracts.py` binds the real source and 2,048 guard combinations/11 omitted-guard negative controls. `delete_direction.smt2`: 4 UNSAT guard-counterexample queries and 3 SAT witnesses. These are bounded contract checks, not a Rattle-kernel or whole-app refinement proof.

## Actual dedicated S20/API33, synthetic Android editor

The fixture reports oriented selection and UTF-16 length. Both gestures enabled; word-snap on except for the explicit precise test. Real Android touch events, actual UI and editor readbacks, not mocked UI. Length remains 16 until the deliberate release except the Unicode/password fixtures as marked.

| Sequence | Actual editor result |
|---|---|
| No ExtractedText, full located surrounding window, caret8; Up held | `8:8 len16`, red “Release to clear the field”; only UP → `0:0 len0` |
| Ordinary editor, fast straight up (240ms) from caret16 | `16:16 len16 → 0:0 len0` |
| Up→Side→neutral→release | `16:16 len16 → 6:16 len16 → 16:16 len16 → 16:16 len16`; horizontal ruler visible at Side |
| Side→Up→release | `16:16 len16 → 6:16 len16 → 16:16 len16`; vertical red ruler visible with original anchor restored; final Up → `0:0 len0` |
| Side→Up→neutral→release | original `16:16 len16` throughout final neutral and release |
| Up→Side→release | selected `6:16 len16`; release deletes the exact 10 marked UTF-16 units, `6:6 len6` |
| Actual ACTION_CANCEL from marked Side | `6:16 len16 → 16:16 len16` |
| Ordinary single Delete tap | `16:16 len16 → 15:15 len15` |
| Unknown absolute offset and no ExtractedText | `8:8 len16` held and after release, gray “Can't clear this field” |
| Existing nonempty selection | `6:10 len16` held and after release, gray unavailable |
| No personalized learning / protected | `8:8 len16` held and after release, gray unavailable |
| Synthetic password | `2:2 len4` held and after release, gray unavailable |
| Precise mode, `a😀éb` len6 | Side `3:6 len6` marks the entire combining grapheme and b; neutral/release `6:6 len6`; same Side commit `3:3 len3` preserves a and the whole emoji |

Inspected physical screenshots: the previously unavailable no-extract editor is now armed; the horizontal marks replace the vertical ruler at the new axis, and the vertical ruler replaces it after selection restoration; unavailable cases show muted instead of armed red. Actual neutral and canceled touch retained the original draft. Original Samsung default/enabled IMEs and display size/density verified restored; both isolated QA packages removed. No personal device used.

The fixture covers a representative actual Android host and a wrapper omitting location information. Arbitrary host misreporting/partial writes, physical multi-finger delivery and real Fold layout are not claimed from this device. The bounded production source gates and same-owner/readback checks remain, and a rejected or unknown destructive edit is never retried. The exact current visual ruler endpoint is bound to the initial contact, not a fixed assumed key center.
