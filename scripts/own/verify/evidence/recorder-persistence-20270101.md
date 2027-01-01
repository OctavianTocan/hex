# Explicit recorder sessions, preserved drafts and recording controls

## Exact candidate

- Source: `e21d69a6cb4dce2ba0ab89ed40c83c5be5c93749`; ordinary isolated `assembleOwn` build29979371, unsigned private loopback artifact SHA256 `4847537b53a9ec2ad6de82ceafd3f0f40fbcbcc2f6afcd6120c6d950b8b9dbcf`, 333,526,022 bytes.

## Production checks

- Normal Android package compilation completed with the existing Android 31 minimum. The actual APK parser confirmed `com.octaviantocan.hex`, minSdk 31; native-name/package gate confirmed all 48 JNI functions and their callbacks. This is the ordinary candidate build, not a physical recording or Android permission/session trial.
- Source changes: annotation ink, fade, marker and explicit live subtitles; shared recorder controls; persisted meeting manual/dictation/both pause reasons; foreground attachment session retained after hiding the original editor with notification controls and explicit private review; same-editor advertised rich-content handoff precedes the native share chooser, and a lost editor cannot receive the draft; voice-only rail binds to actual controls, with the original Tide/Radiance exception. Existing verification sources have been updated to reflect changed production behavior, but not rerun.
- In accordance with the owner's explicit instruction to stop optional H4X checks, no new optional model, exhaustive proof, synthetic device, microphone, capture, or playback trials were run for this candidate. No personal or lab device changes. Android while-in-use microphone restrictions may require the visible Review activity's separate Start; there is no silent capture. This report does not establish real-device media-projection, audio-delivery or rendering parity, or a universal mathematical proof.
- The normal independent source-required checks and exact signed production publication remain the release workflow's own mandatory gates; this candidate artifact is not a distributable signed build.
