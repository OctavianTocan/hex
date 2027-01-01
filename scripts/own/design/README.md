# Typing Buddies artwork studio

The companion artwork in these previews comes from the actual Android app's shared renderer. The keyboard, settings, captions and input sequences around it are deliberately synthetic design surfaces. These are not Android screenshots, editor tests, performance measurements or release receipts. No third-party character assets or recordings are bundled.

## What the real renderer owns

| Companion | Key action | Lasting mark |
| --- | --- | --- |
| Ripple | Glossy bead on a stretching watery tail; a small recoil and splash | Tiny concentric ring |
| Hops | One elastic tongue; it recoils before retargeting another key | Notched pond pad with pink bud |
| Coral | Overlapping tapered arms with suction cups and curved release; a normal held Delete has one attached arm and determined expression | Purple ink bloom |
| Nimbus | Short jagged golden flash with a little impact spark | Blue rain drops |
| Pollen | One flying body with wing/antenna motion, continuous retargeting, hover and return | Three honey-colored grains |
| Glimmer | Animated hand casts a soft lavender puff trail; the star forms at its landing | One purple star |

`BuddyArt` defines original vector portraits, gradients and articulated expressions. `BuddyEffects` defines transient actions and key marks. `BuddyMotion` owns the bounded, monotonic local animation timeline, physical contact coordinates, crossfades, and one-body retargeting. `BuddyHabitat` and `BuddyGalleryAwakenings` add the gallery's synthetic sample and sparse awake/sleep behavior. The Android adapter (`BuddyPainter`) caches paths/brushes; `BuddyAnimation` draws the reserved strip cell and real key area, retaining separate display lists for steady stamps and the active character. `KeyPicture` and `BuddyPreviewRun` use that same renderer at settings-preview coordinates. New layout geometry discards old physical marks rather than letting an arm or stamp drift to the wrong cap. The gallery holds its delighted expression for about 920 ms, then performs three miniature actions with the fuller holds and shorter physical spans of the reference. On selecting Off, the keyboard returns to its ordinary rail immediately, and the little habitat settles to sleep. In reduced motion, only quiet static portraits remain.

The preference remains optional. There is no editor text, key identity, microphone, history service or stored typing content in the stage. Protected or private editors, unsupported controls and explicit system power/reduced-motion policy retain priority. A normal message field can have the appearance without relaxing the analytics policy. The strip cell does not receive taps; actual key editing and gesture ownership never move into the decorative stage.

## Render a local design preview

Use JDK 17+ (the project uses 21) and FFmpeg for videos. Choose a new output directory outside this checkout, on the project's normal storage. Do not use a system temporary directory.

```sh
scripts/own/design/render.sh /absolute/path/to/new-design-output all
```

Modes: `portraits`, `gallery`, `keyboard`, `burst`, `materials`, `shapes`, `viewports`, `matched`, `films`, `all`. The matched commands recreate **our** card/key motion at the observed reference geometry and times; reference pixels are not present in the repository. The `matched/onset` subdirectory adds dense 30fps gallery samples across the first visible motion, contact, hold and return. The `films` mode produces silent MP4s for the six characters' ordinary/rapid/held-Delete actions, and the coordinated settings gallery+keyboard sample ending with the Off transition. It uses no audio or downloaded assets. The other modes produce still contact sheets for close visual editing.

The portrait and action timings were refined against the actual 30fps visual reference. The synthetic matching uses estimated touch times, so a colored-region comparison can guide proportions and motion, but cannot establish pixel-identical rendering or physical-device performance. The shipped code is the sole source of character vectors and animation timing; there is no parallel illustration mock to maintain.
