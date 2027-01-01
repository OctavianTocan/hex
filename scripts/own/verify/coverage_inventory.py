#!/usr/bin/env python3
"""List the downstream diff and the strongest named evidence for each path.

Reports scope, not a percent proved. A row is never evidence for a whole file.
Pass a different upstream base and head after updating the fork.
"""
import argparse
import csv
from pathlib import PurePosixPath as Path
import subprocess
import sys

BASE = "fe45b4cf317186929beb11438b438f412b7a0112"
JAVA = "android/app/src/main/java/ly/anoma/hex/"
CHECK = "scripts/own/verify/"
EVIDENCE = {}


def register(names, kind, evidence):
    for name in names.split():
        EVIDENCE.setdefault(JAVA + name, []).append((kind, CHECK + evidence))


register("keyboard/EditingKeyPress.kt keyboard/KeyboardEngine.kt keyboard/WholeFieldSwipe.kt keyboard/KeyboardTextTarget.kt keyboard/DeleteTrack.kt keyboard/DeleteSlide.kt keyboard/DeleteDrag.kt",
         "compiled direction/snapshot/selection and source guard obligations", "app/Slide.kt; gesture_contracts.py; delete_direction.smt2")
register("keyboard/AudioAttachmentBar.kt keyboard/AudioDelivery.kt own/audio/AudioAttachmentLink.kt own/audio/AudioAttachmentService.kt own/audio/AudioAttachmentFiles.kt own/audio/AudioAttachmentActivity.kt keyboard/FloatingDictation.kt keyboard/KeyboardView.kt keyboard/HexKeyboard.kt",
         "source guards + bounded transition model", "attachment_lifecycle.py")
register("keyboard/AudioDelivery.kt", "compiled exact-once attachment/fallback route", "app/AudioDelivery.kt; audio_delivery.smt2")
register("keyboard/FloatingPlacement.kt keyboard/FloatingDictation.kt keyboard/FloatingSurface.kt keyboard/StripView.kt keyboard/KeyboardView.kt keyboard/DotScopeView.kt keyboard/VoicePill.kt keyboard/MovingPill.kt own/motion/Moves.kt own/motion/MotionPage.kt",
         "compiled safe-display/legacy normalized geometry, held-body tap/move/cancellation and matching one-surface phase; source-bound IME/visibility/animation, compact sizing and opacity obligations",
         "app/FloatingCheck.kt; floating_control_contracts.py; floating_control.smt2")
register("keyboard/HintLook.kt keyboard/NextKeyRenderer.kt keyboard/NextKey.kt keyboard/KeyboardEngine.kt typing/TypingWord.kt typing/TypingPreferences.kt own/settings/NextKeyPage.kt own/diagnostics/KeyboardStats.kt",
         "compiled visual/tally constraints, independent prediction enumeration, current field and shared renderer source binding", "app/HintCheck.kt; app/Words.kt; next_key_contracts.py; next_key_visual.smt2")
register("own/config/SettingsSchema.kt own/config/SettingsFile.kt", "compiled concrete settings inventory versus independent generated guide, exact APK catalogs, typed import and failure transitions", "app/SchemaInventory.kt; settings_inventory_contracts.py; app/Settings.kt")
register("own/speech/PlaybackRules.kt own/speech/PlaybackService.kt own/speech/ReadAloud.kt own/speech/Voicing.kt keyboard/ReadBar.kt own/settings/VoicesPage.kt",
         "compiled foreground-ticket and bounded real PCM progress clocks; source-bound focus, privacy and actual progress obligations", "app/PlaybackCheck.kt; playback_contracts.py; read_playback.smt2")
register("own/recording/CaptureClock.kt own/recording/RecordingLease.kt own/annotate/AnnotateLook.kt",
         "compiled production recording clock, ink fade and exclusive lease cases", "app/Recording.kt")
register("own/meeting/MeetingReasons.kt own/meeting/MeetingRules.kt own/meeting/MeetingStore.kt own/meeting/MeetingService.kt own/meeting/MeetingActivity.kt own/meeting/MeetingBar.kt own/recording/RecorderDock.kt",
         "compiled source-bound independent pause-reason/epoch/file codec cases plus explicit status and manual control obligations", "app/Recording.kt; recording_contracts.py; meeting_boundaries.smt2")
register("own/annotate/AnnotateService.kt own/annotate/AnnotateStills.kt own/annotate/StillChange.kt own/annotate/AnnotatePen.kt own/annotate/AnnotateInk.kt own/annotate/AnnotateMicActivity.kt own/annotate/AnnotateLink.kt own/annotate/AnnotateStore.kt own/recording/RecorderLaunchActivity.kt own/recording/RecordingOverlay.kt own/recording/RecorderDock.kt own/meeting/MeetingService.kt",
         "recording lifecycle, separate projection consent and mic-only permission, explicit resumed unmute, current-epoch PCM commitment and span-only recognition, scoped adaptive stills, time/byte budgets and actual event witness source bindings and visibility model", "recording_contracts.py; recording_visibility.smt2")
register("PlatformCompat.kt keyboard/PillPlacement.kt keyboard/MovingPill.kt keyboard/HexKeyboard.kt keyboard/VoiceSubtype.kt",
         "source bindings + integer geometry obligations", "floating_geometry.py")
register("own/motion/Scene.kt keyboard/DotScopeView.kt keyboard/StripView.kt keyboard/VoiceBarView.kt keyboard/VoicePill.kt own/motion/MotionPage.kt",
         "source bindings + rail geometry obligations", "dictation_rails.py")
register("speech/Recovery.kt speech/ModelStore.kt own/speech/Ears.kt",
         "compiled policy, file and exception exercises", "app/Recovery.kt")
register("speech/Recovery.kt", "decision formulas only", "recovery.smt2")
register("typing/TypingWord.kt", "compiled prediction rules over EN/ES prefixes", "app/Words.kt")
register("keyboard/KeyboardEngine.kt", "bounded production kernel replay", "app/Slide.kt")

register("own/speech/Ears.kt speech/SpeechRouting.kt", "production metadata parser + bounded language routing", "app/Recovery.kt; blood_report.smt2")

register("own/appearance/BackgroundScenes.kt own/appearance/BackgroundTouch.kt own/appearance/SceneRecordingCache.kt own/appearance/Backdrop.kt keyboard/KeyboardView.kt keyboard/VoiceBarView.kt",
         "compiled sample/cache/interaction transitions; source bindings and integer obligations",
         "app/Scenes.kt; scene_motion_contracts.py; background_scene.smt2")

register("own/keyboard/SelectionMotion.kt own/keyboard/EditingRow.kt own/settings/EditPage.kt keyboard/KeyboardView.kt",
         "compiled oriented-range transition oracle and source-bound ownership/mode obligations",
         "app/SelectionCheck.kt; selection_toolbar_contracts.py; selection_toolbar.smt2")


for filename in ("UpdateChoice.kt", "Updates.kt", "UpdatePage.kt", "Server.kt"):
    EVIDENCE["android/app/src/own/java/ly/anoma/hex/updates/" + filename] = [(
        "compiled offer-choice transitions + source-bound visibility and existing install guards",
        CHECK + "app/UpdateCheck.kt; update_choice_contracts.py; update_choice.smt2")]


def evidence_for(path):
    if path in EVIDENCE:
        rows = EVIDENCE[path]
        return "; ".join(k for k, _ in rows), "; ".join(e for _, e in rows)
    suffix = Path(path).suffix.lower()
    if path.startswith(CHECK) or "/src/test/" in path or "/src/androidTest/" in path:
        return "verification artifact, not proof of itself", ""
    if path.startswith(("design/", "skills/")) or suffix == ".md":
        return "documentation", ""
    if "/assets/" in path or "/res/" in path:
        return "data/resource, no per-file behavior proof", ""
    return "no direct file-specific proof indexed", ""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", nargs="?", default=BASE)
    parser.add_argument("head", nargs="?", default="HEAD")
    args = parser.parse_args()
    # Resolve exact commits. Do not treat paths as options.
    def commit(rev):
        return subprocess.check_output(["git", "rev-parse", "--verify", "--end-of-options",
                                        rev + "^{commit}"], text=True).strip()
    raw = subprocess.check_output(["git", "diff", "--name-status", "-z", "--no-renames",
                                   commit(args.base), commit(args.head), "--"])
    fields = raw.decode("utf-8", errors="surrogateescape").split("\0")[:-1]
    writer = csv.writer(sys.stdout, delimiter="\t", lineterminator="\n")
    writer.writerow(("status", "path", "evidence boundary", "related artifact"))
    for status, path in zip(fields[::2], fields[1::2]):
        kind, refs = evidence_for(path) if status != "D" else ("removed downstream", "")
        writer.writerow((status, path, kind, refs))


if __name__ == "__main__":
    main()
