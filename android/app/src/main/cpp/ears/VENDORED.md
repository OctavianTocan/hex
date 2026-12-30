# Blood STT in h4x

From https://github.com/forktheseguys/blood-stt at `5c70afacc55d8e1ecfcc932de71646c5c40f0d4b`, Apache License 2.0 (`LICENSE`, `NOTICE`, `THIRD-PARTY.md`).
Left out: its command's tests, tools, examples and pictures. **Not part of the app yet**: nothing builds or calls it from Gradle.

Changed by h4x on 30 December 2026:

- `ears/stop.blood` is new, and every engine asks it between layers and between pieces of words: a decode can be left halfway.
- `ears/door.blood`, `app/`: new. One call holds an open model and asks the app for each recording. `app/bridge.cpp` is Android's side.
- `ears/whole.blood`: a voice without words is not heard a second time (`SKIPPED`). Meetings may want that back.
- `bench/h4x.blood`, `app/try.cpp`: new, for comparing and for trying the door on a computer.

Build for Android, in this folder, with Blood 0.0.25 and `ANDROID_NDK_HOME` set. Phones with the dot product instructions, then all others:

```
sed -i 's/SDOT: bool = .*/SDOT: bool = true/' ears/cpu.blood
BLOOD_CPU=cortex-a76 blood build ears.door --emit cdylib --target android-arm64 -o libears_dot.so
sed -i 's/SDOT: bool = .*/SDOT: bool = false/' ears/cpu.blood
BLOOD_CPU=generic blood build ears.door --emit cdylib --target android-arm64 -o libears.so
```
