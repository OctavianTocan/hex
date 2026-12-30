# Annotate probe

A throwaway app that answers what Annotate for Android depends on, before any of it goes into h4x. It is a build of its own:
nothing in h4x refers to it, and it installs beside h4x as "Annotate probe". It has no internet permission. It keeps three
pictures and a report in its own storage and deletes them on Clear.

From `android/`: `./gradlew -p annotate-probe assembleDebug` (only when somebody asked for a build).

1. **Ink over other apps.** Can a keyboard draw over the whole screen, take the touches there while the pen is on, and give
   them back when it is off? Under the status and navigation bars too?
2. **One consent, many stills.** Does one screen-capture session give enough frames, with the keyboard and the ink in them, for
   the whole screen and for a single app? What does it do on rotation, on locking and when Android's chip stops it?
3. **Sound beside it.** Does the microphone go on in the same foreground service with the keyboard closed?
4. **Cost.** Frames, frames that changed, milliseconds for each and the battery's current.

Share the report from the app afterwards. It holds numbers and the phone's model, never what was on the screen.
