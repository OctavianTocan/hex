# Own APK metadata spelling repair · 31 Dec 2026

## Exact candidate

- Exact source `feaaa84b780338f4af7dd2c71579b770cdcb044b`. Changes only `scripts/own/build.sh`, `publish.sh` and two small verification scripts versus merged floating-controls source. No changes whatsoever to Android application, resources or crates versus physically exercised source `ba4e86f77cd894dc0fadb8c0b939fe54c1f84da3`.
- Fresh exact own QA assembly with the same prior QA flags (build 29979229) returns **byte-identical** 333,450,735-byte APK, SHA256 `369776c14d69cc43df97e3d4e7663a0c7778b6b6dc33373de1c7cd3c31c32de6`. This is the exact unsigned payload already exercised under the disposable physical lab signature and documented in `floating-controls-20261231.md` (including device cleanup and no microphone capture). Thus no duplicate lab installation or new behavior claim.

## Production checks

- First normal signing of merged PR87 produced a signed APK with all 48 required native functions, but the new receipt gate correctly refused publication: Android build-tools 37 emits `minSdkVersion:'31'` rather than `sdkVersion:'31'`. No version marker or publication receipt remained; the previously served release was unchanged. No gate was bypassed.
- Both real signer and publisher now call the same strict `apk_identity.py` before `attest` or `check-artifact`, accepting the two known output spellings only. Actual installed build-tools 37 badging of failed-but-signed APK and fresh byte-identical QA payload both return exact package `com.octaviantocan.hex`, minSdk 31; native function check 48/48. The shared parser has 12 positive/negative controls (old/new format, supported 29, missing, duplicate/conflicting, target-only/compile-only, bad SDK and unexpected minimum); zero broken. `bash -n` succeeds. Existing private verification gate 15 independent synthetic source/evidence/artifact fixtures, zero broken, not signed proof.
- Previously compiled physical settings/geometry/privacy/interaction evidence remains exact, with the same APK bytes. Source receipt will be freshly prepared on the new exact merged source, not manually repaired for the failed artifact; normal signing and publication must reverify the actual signature and bind actual APK metadata/hash before serving it. No user data, credentials, or public proof metadata.
