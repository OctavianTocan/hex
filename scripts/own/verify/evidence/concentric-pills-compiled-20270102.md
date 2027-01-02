# Concentric pills: measured geometry on the actual compiled Android helper

## Exact candidate

`1dca864990b550afb1b69ff3528b7b0693b044ca`, ordinary unsigned QA29980989 / `0.2.4-2027.01.02-0309`, predecessor live29980964 at `5e2708c0f8aff171242cdcaedd5bace225b4fe0c`. Owner request: inspect and apply [olioDwan's actual concentric-pill example](https://x.com/olioDwan/status/2139149717774758112) and [the author's formula](https://x.com/olioDwan/status/2139149718936580165). [Apple's WWDC25 session356](https://developer.apple.com/videos/play/wwdc2025/356/) describes concentric corners; the author's 0.21 radius text-side optical factor is a distinct recommendation, not an Apple requirement. The shared `ConcentricPill` derives geometry from the painted height and actual mark bounds: (height − glyph size) / 2 on the icon side, existing normal text padding + 0.21 × radius on the text side, mirrored by logical layout direction. A constrained or enlarged-text label gives up optional text padding then its ideal inset only if the available width cannot satisfy both the mark and minimum text space. Text-only and icon-only designs remain centred, and independent larger touch areas and existing shape variants stay intact.

## Production checks

- Exact cached normal unsigned `assembleOwn` passed Kotlin/Java, resources, R8, lintVital, packaging, 48 JNI/callback obligations and ZIP16KB alignment. Exact APK 335,435,845 bytes SHA256 `0c3959976395e4d482abb7f62aff8b9c8fcd61df86ccf9a31ae17a16f256a796`, actual package com.octaviantocan.hex, min29 target36. Original ten tracked inputs, one previously absent helper path, prior unsigned artifact/changelog and permanent canonical signer link restored/read back. Minimum remote available1010.250GiB. Unsigned QA is not signed production. Earlier4d0a25a6 ordinary QA also passed; cc0d8bc3 superseded by timer readable-room correction and its own unfinished Gradle group stopped before R8, with exact source/output/signer restoration. No predecessor or release gate bypass.
- Actual candidate class jar `940deb19aff7ab88f9f62dc5959349a9b3aa6bc53b6d61f658f7cf38a95be0c5`. Independent binary constant-pool readback demonstrates real compiled helper references in 12 actual class groups: MainActivity, StripView, VoicePill, PictureChip, EmojiSearchView, EmojiSearchBar, AnywhereWindow (including backdrop), RecorderDock, MeetingBar, ExpressiveButton, ExpressiveShape and FloatingSurface. Receipt SHA `2df14aaf7fd2d40338d69e9f52ed38e154a107bea6338c1059189764d10a3149`. The initial disposable binary scanner used the filename EmojiSearchPanel rather than its real class EmojiSearchView; the exact candidate jar and Android code did not change.
- Actual compiled helper, called via pinned Kotlin2.1.20/JRE21 friend-path host geometry replay, nine densities .75–4, 504 normal logical leading/trailing and RTL, 2,268 dynamic heights/marks, 13,608 constrained label cases, 117 actual allowed floating rail heights with unchanged 48dp touch envelopes and all endpoint face boxes contained within them. Maximum end-centre error **0.5 pixel**, consistent with integer pixel rounding; narrower impossible label geometries preserve non-negative padding and reserve the actual minimum text room when it fits. Actual compiled geometry replay SHA `af0f2cc7f26b2efa36217a7df0afe0668e215675a29c36d0c7659d9c4d8836b7`; before/after/RTL Java2D glyph-bounds graphic SHA `2d72fc957383755dab6d83eac75ee9891c186607fb16806d8ad4861f1745dd53`, directly inspected. It is a geometry diagram, **not an Android UI screenshot**, real font/glyph rendering or motion recording. The examples below report old source-derived centre offset at density1 versus actual compiled new algorithm, not photographed pixels. Meeting is the example 38dp painted height; the grammar action had centred inline text/mark rather than a fixed old leading inset.

  | Applicable example | Old offset dp | New offset dp |
  | --- | ---: | ---: |
  | Setup lock badge | +4.5 | +0.5 |
  | Toolbar Undo, intrinsic24 | +9 | 0 |
  | Copy chip | +4 | 0 |
  | Small voice Undo | +5 | 0 |
  | Picture thumbnail chip | 0 | 0 |
  | Emoji search | +4 | 0 |
  | Emoji search editable leading mark | +2 | 0 |
  | Anywhere Dial | −9.5 | +0.5 |
  | Anywhere Dial scroll row | −11.5 | +0.5 |
  | Compact recorder timer | −5 | 0 |
  | Signal timer | −1 | 0 |
  | Expanded recorder timer | −12 | 0 |
  | Meeting status example | −3 | 0 |
  | Grammar action | not a fixed inset | 0 |

- 28 source paths /77 exact production, preview and exclusion bindings; eight source/adjacent checks pass (shared compact/floaty appearance, stable Anywhere target ownership/three negative controls, motion choices, recording/permissions, floating body/recorder controls, idle retention); actual recorded output SHA `7e2165b99effd532b884d71fb0d076415d4c16774951a99eb306f881bfe66153`. The existing independent rail SMT solver is not installed on this runner; did not acquire or run it. `DotScopeView` already maps real face transform matrices to its actual clipping; the floating Capsule shifts drawn artwork only while other shapes restore zero shift; Tide/Radiance remain the separately approved scene exceptions.
- Exact compiled settings inventory remains312 concrete paths and266 guide rows, one retired mapping, ten manual exclusions,230 supported themes and58 speech selector choices including Automatic (supported, not downloaded). Exact same inventory SHA `5771205877d4942b660cdbe41ba308f1d0e6b44f87e5cb971fbd35f90cefe80e`, check `6213d46b942fa1f5422569e9ce925a05b18c8bcc224ff9a04d699b1938c4614b`. No settings schema, defaults, provider, privacy, access, model/asset, installer or updater behavior changes.

## Actual inventory and scope

Examined Android main/own Compose and view/drawable implementations for rounded shapes, pills/tags/chips, toolbar, settings, overlays and shared previews. Geometry was adapted in the actual owners below, not by global radius replacement.

| Existing surface(s) | Disposition |
| --- | --- |
| `MainActivity.OnDevice` | Actual lock+text capsule measures its children, can grow with system text size, lays out relative to RTL. This is informational, not a new control. |
| `StripView` undo and copy; `VoicePill` Undo; `PictureChip` | Exact painted chip measures, relative compound glyph or thumbnail; icon-only Undo keeps previous centred width; thumbnail already near concentric, now tokenized. Copy input/paste handlers, labels and strip ownership unchanged. |
| `EmojiSearchView` and `EmojiSearchBar` | End-centred search and opposite padded label; the editable search's separate 40dp Close target stays 40dp, its existing glyph centred at the opposite round end; logical margins replace physical text-side assumptions. |
| `ExpressiveButton`, GrammarReview | Actual filled/tonal icon-and-label buttons use a relative compound glyph and measured painted height. 48/56dp minima, text-only centre, existing pressed squaring and button actions unchanged. |
| `AnywhereWindow` | Dial's horizontal rows and true capsule scroll fallback; same logical inset on decorative moving glyph and production live action face; original 142×50dp Dial target, 54dp scroll row, selection/hover, touch windows and anchor unchanged. Stacked Bloom/Arc shapes unrelated; Bloom's non-capsule scroll row retains shape. `AnywherePreviewHost` and `AnywhereService` literally construct the same window renderer. |
| `RecorderDock`, `MeetingBar` | Real leading status glyph/wave lane aligned to painted height, minimum readable timer room takes precedence in narrow or enlarged displays. Independent 48dp recorder actions, 50dp meeting actions, pause, Stop, Cancel and capture lifecycle unchanged. The shared dock serves annotation/audio/meeting overlay, keyboard audio attachment and `RecorderPreviewHost`. |
| `FloatingSurface` Capsule | 32–44dp painted rail / unchanged 48dp control bands; Cancel and Finish artwork move to round-end centres entirely inside those same targets, including the Finish buddy; Hide keys stays centred, Soft/Rounded restore their prior positions. Same native FloatingDictation, AnywhereSpeechWindow, FloatingGesturePreviewHost and MotionPage preview, existing transcript/state/action ownership and waveform masks. |
| `VoicePill` whole bar, `VoiceBarView`, native strip scenes | Existing ends already line up with their icon-only controls; width/height/shape/glyph identity and independent rail boundaries preserved, rounded whole VoicePill radius now follows actual pixel height. |
| Model settings, `ModelRanking.Badges`, font and voice picker samples | Actual 8dp rounded text-only tags (not a horizontal capsule with a side mark), centred circular visual samples and connected value cards; no conversion. Measure/progress tracks are not buttons. |
| `SettingsSurface` and legacy controls | Switch 26/20 and 23/17 tracks/thumbs already use the correct equal concentric 3dp inset; radio circles, 18dp rounded cards, row disclosures, setup/update native text-only buttons, Feedback categories and panel actions remain their own appropriate symmetric or intentional noncapsule geometry. |
| Editing/toolbar tile keys, KeyFace and optional phone appearance, language/grammar count badges, read-aloud icons, Annotation expanded multirow controls/caption, update progress | Centred text-only/icon-only controls or distinct selected shapes/scallops/soft-square/radii; not a side icon+text capsule. Kept their chosen styles, meanings, targets and motion. Appearance's synthetic sample editor does not fabricate Undo/copy or private text just to show a chip. |
| Android IME inline Autofill, system Quick Settings/permissions/IME chooser | Provider/system-owned actual child content; H4X's 30dp external autofill wrapper already has 15dp radius. No access, reading, permission or platform visual override. |

These are compiled source and host geometry results, not an all-platform runtime visual claim. Actual Android frame rendering/typography/hit testing, physical Fold, personal phone, live capture/audio and system large-text rendering were not exercised (no device scope). Normal exact source-bound canonical full packaging/signing/feed verification remains required. No compact descriptor or cloud endpoint activation.
