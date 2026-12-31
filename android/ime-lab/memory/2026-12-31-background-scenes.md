# Independent animated backgrounds (2026-12-31)

Owner reference: https://x.com/0xJ1n_/status/2138551944176394283 (author describes KliKey's swimming Koi keyboard scene). The public text was checked through X's official oEmbed; the original clip was not accessible. These are original, independent procedural scenes, not a reconstruction of another app's artwork.

## Implementation

15 motion styles plus Off. The existing background and theme are not replaced. Speed, intensity, pause and visibility through key caps are independent settings; their stable IDs can be imported/exported. Static gallery thumbnails and the live keyboard use the same scene painter. No bitmap assets, background recording or external dependencies. The scene painter reuses its Paint and Path objects. Visible animation is capped at roughly 29 fps, stops when detached/hidden, paused, reduced motion or battery saver applies. The existing base and photo stay unchanged when intensity is zero. When displayed through translucent caps, scene colors are jointly limited by the actual foreground and conservative composite endpoint range.

## Measured iterations

- Initial functional candidate `3e2d30a6`: actual Kotlin/Android unsigned APK build; 256 motion gate cases, 80,352 compositing checks, 288 host geometry/raster frames across 16 scenes, light/dark and three dimensions/times; 16 distinct images, at most 90 draw calls/frame, 697 ms total host raster time, zero broken. Host raster contact-sheet review identified linear seed clumping and washed-out light colors.
- Revised source `444f11d9`: independent hash-based particle trajectories, deeper pale-theme pigments and compositing proof. 256 motion gate cases, 610,416 contrast checks, 288 host raster frames; 16 distinct dark scenes, at most 90 draw calls/frame, 690 ms total host raster time, zero broken. Reviewed revised light/dark contact sheets: distinguishable motifs and more dispersed koi, rain and petals, with intentionally restrained intensity behind readable keys.
- Follow-up `5d981b4e`: preserve original photo/plain behavior at zero intensity and share exact through-key cap rules between live and preview. Additional 192 finite cap combinations, and repeat of the app compile, settings, dictation and host scene checks is the exact candidate release gate.

SMT contract checks in `scripts/own/verify/background_scene.smt2` establish the bounded motion and cap model safety properties, with a satisfiable control against vacuous success. These do not prove Android rendering or device performance. Raster evidence uses actual production Kotlin painter with host Java2D Canvas stubs; it is not a device screenshot. Device-side animation, frame pacing, energy and visual QA remain pending because the available personal phone and active M5 benchmark emulator were not authorized for this lane. No claim of device frame rate is made.
