# Actual Android living-background regression and interaction check

Candidate production source `e574b379565b32788b3a9257ad8216b019f466bd` (test-only follow-up `528458ba`). Unsigned own APK SHA-256 `5bb4c642921981c5d8f4a0c6a12791f3a8f3de72eb711f88da36fd10ca20b2c8`, 333,367,383 bytes; exact APK installed with a disposable test signature on dedicated Samsung SM-G780G/API33, fresh app state, animation scale 1, power saver off, isolated editor (`local.h4x.editor`). No real chat or text/recording data; restored original enabled/default IMEs and removed both test packages afterwards. Baseline verified signed build29979010, source `3e7dadaa`. No production credentials used for candidate install.

## Observed pixels on the real device

Settings fixed keyboard preview crop 972×577 at (54,310); editor keyboard crop 1080×1020 at (0,1310), 1.3-second-separated screenshots and per-pixel maximum-channel absolute delta ≥8 as a percentage of the region. All had visible scene motion in both surfaces, not just key feedback. New Koi visual resembles distinct tapered, spotted fish with independent swimming trajectories; actual touch event on the `y` key showed a cyan water ripple immediately below it. Rain shows different falling/splash motion, Ink blooms, Orbit has orbiting dots; the actual painter (not a mock animation) drives all 15 independent reactions. For touch comparisons the key plane excludes the editor text and main strip; time advances too, so differences alone are not a controlled causal test. The actual-production host painter supplies controlled equal-time with/without-pulse and expiration checks for all themes.

| scene/build | preview 1–2 / 1–3 | keyboard 1–2 / 1–3 |
| --- | --- | --- |
| old Koi | 9.78% / 12.24% | 13.16% / 15.68% |
| new Koi | 8.75% / 10.02% | 8.01% / 7.62% |
| new Rain | 3.35% / 3.31% | 2.28% / 2.33% |
| new Ink | 35.89% / 49.51% | 23.07% / 38.69% |
| new Orbit | 3.82% / 3.77% | 3.02% / 3.07% |
| Koi Still scene on | 0.00% / 0.00% | 0.00% / 0.00% |
| Koi Still scene off again | 10.47% / 10.47% | — |

Old baseline unexpectedly animated under these default conditions; cannot attribute the owner's precise stasis event to a reproduced cause. The new implementation has explicit frame invalidation of the real view and drawable, policy/visibility rearm, separate preview state tied immediately to selected preference, and actual verified stop/restart. Smaller more distinct koi lead to less raw moving pixel coverage than old oversized fish, not a claim of increased moving area. The new key plane confines art to actual keys; controls remain readable. Koi actual `gfxinfo` 4s: old/new 116 frames, p50/90/95 9/10/11 ms, p99 11→14 ms, missed vsync 0 both. Reported overall jank remains high (100→95.69%) at deliberate 29fps scene cadence; no universal smoothness/battery claim. Legacy jank 71.55→37.07%. Host raster max 90 idle draw calls/frame, no per-touch history beyond six ephemeral positions expiring at 1.6s. Exact compiled checks 49,152 ring transitions, 610,416 contrast cases, 288 raster frames, 96 controlled pulse/expiry/composited caps cases, 256 motion gate cases. 67 attachment route cases, 1,419,857 walkie turns, 11,232 dictations, settings regressions and 48 native bindings also pass. Distinct formal/host-model checks and real hardware evidence; not proof of every device, OS, theme or complete battery behavior.
