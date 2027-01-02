//! Makes the desktop's annotation package from what the phone kept: strokes, stills and words.

use std::ffi::{CStr, CString, c_char};
use std::path::Path;

use anyhow::{Context, Result, ensure};
use serde::Deserialize;

use model::{
    CaptureMode, DeviceInfo, Keyframe, KeyframeReason, Mark, MissingTranscript, RgbaFrame,
    ScrawlBundle, Stroke, TargetFrame, TargetInfo, TranscriptData, keyframe_budget,
};

// autocrop.rs asks for the model by its crate's name.
extern crate self as scrawl_router;

#[allow(dead_code)]
mod agent_context;
#[allow(dead_code)]
mod autocrop;
#[allow(dead_code)]
mod contact_sheet;
mod handoff;
#[allow(dead_code)]
mod keyframes;
#[allow(dead_code)]
mod model;
#[allow(dead_code)]
mod render;
mod routing;
#[allow(dead_code)]
mod sketch;
#[allow(dead_code)]
mod transcribe;
mod windows {
    pub use crate::model::{CursorSample, WindowSnapshot};
}

/// Stills are only this large while they are compared; the chosen ones are read again whole.
const SMALL: u32 = 360;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Kept {
    created_at_ms: u64,
    duration_ms: u64,
    device: DeviceInfo,
    frame: TargetFrame,
    /// The name of the speech model.
    model: Option<String>,
    pieces: Vec<Piece>,
    missing: Option<String>,
    audio_stopped_at_ms: Option<u64>,
    #[serde(default)]
    video: Option<String>,
    #[serde(default)]
    video_offset_ms: u64,
    #[serde(default)]
    video_end_ms: Option<u64>,
    #[serde(default)]
    video_has_audio: Option<bool>,
    #[serde(default)]
    video_incomplete: bool,
    #[serde(default)]
    video_parts: Vec<serde_json::Value>,
    #[serde(default)]
    context: std::collections::BTreeMap<String, String>,
    strokes: Vec<Stroke>,
    /// When the pen was taken up.
    pens: Vec<u64>,
    stills: Vec<Still>,
}

/// What was said without a pause between.
#[derive(Deserialize)]
struct Piece {
    t0: u64,
    t1: u64,
    text: String,
}

#[derive(Deserialize)]
struct Still {
    t: u64,
    /// WebP, relative to the package.
    file: String,
    #[serde(default)]
    reason: Option<String>,
    #[serde(default, rename = "eventAt")]
    event_at: Option<u64>,
    #[serde(default)]
    events: Vec<StillEvent>,
}

/// The exact prior capture can be associated with an explicit marker on the
/// same unchanged screen. `at` is the event time, never an invented capture time.
#[derive(Deserialize)]
struct StillEvent {
    reason: String,
    at: u64,
}

/// Writes the package around the stills in `folder` and returns its summary as it reads in a copy that is unpacked
/// anywhere. The manifest comes last, as on the desktop: a folder that has one is whole.
pub fn pack(folder: &Path, kept: &str) -> Result<String> {
    let kept: Kept = serde_json::from_str(kept).context("what was kept")?;
    let mut strokes = kept.strokes;
    strokes.sort_by_key(|stroke| stroke.t0);
    let transcript = transcript(kept.pieces, kept.model, kept.missing);
    let small = small(folder, &kept.stills);
    ensure!(
        !small.is_empty() || kept.stills.is_empty(),
        "none of the stills can be read"
    );
    let mut marks = sketch::marks_of(&strokes);
    let chosen = keyframes::select_keyframes(
        &small,
        &strokes,
        &mut marks,
        &[],
        &transcript,
        keyframe_budget(kept.duration_ms),
    );
    // The desktop selector sees luma and real marks. Android also recorded
    // actual RGB/local changes and short-lived visual state pairs; retain a
    // bounded set the older scene selector may otherwise miss, without
    // fabricating taps, coordinates, app identity or transcript timing.
    let chosen = android_visual_witnesses(chosen, &small, &kept.stills);
    let chosen = apart(chosen, &mut marks, &small, &kept.pens, &transcript);
    drop(small);
    let chosen = chosen
        .into_iter()
        .map(|(keyframe, fallback)| {
            let whole = kept
                .stills
                .iter()
                .find(|still| still.t == keyframe.t)
                .and_then(|still| read(folder, still).ok());
            (keyframe, whole.unwrap_or(fallback))
        })
        .collect();
    let target = TargetInfo {
        mode: CaptureMode::Device,
        app: None,
        bundle_id: None,
        window_title: None,
        window_id: None,
        display_id: 0,
        frame: kept.frame,
    };
    let (mut pictures, _) = autocrop::annotate_and_crop(
        chosen,
        None,
        None,
        &target,
        kept.duration_ms,
        &strokes,
        &marks,
        &[],
        &[],
        &[],
    );
    let sheet = render::render_contact_sheet_for_duration(kept.duration_ms, &pictures);
    render::stamp_keyframe_badges(&mut pictures);

    std::fs::create_dir_all(folder.join("frames"))?;
    // Extra meaningful keyframes must not also create a thread/full PNG
    // encoder for every image at once on a phone.
    for batch in pictures.chunks(3) {
        std::thread::scope(|scope| -> Result<()> {
            let saving: Vec<_> = batch
                .iter()
                .map(|(keyframe, frame)| {
                    scope.spawn(|| render::save_png(frame, &folder.join(&keyframe.file)))
                })
                .collect();
            for one in saving {
                one.join().map_err(|_| anyhow::anyhow!("a picture"))??;
            }
            Ok(())
        })?;
    }
    let no_screen = pictures
        .is_empty()
        .then(|| "Android gave no picture".to_owned());
    let video = kept
        .video
        .filter(|name| name == "recording.mp4" && folder.join(name).is_file());
    let mut extra = std::collections::BTreeMap::new();
    if let Some(end) = kept.video_end_ms {
        extra.insert("videoEndMs".into(), serde_json::json!(end));
    }
    if let Some(audio) = kept.video_has_audio {
        extra.insert("videoHasAudio".into(), serde_json::json!(audio));
    }
    if kept.video_incomplete {
        extra.insert("videoIncomplete".into(), serde_json::json!(true));
    }
    if !kept.video_parts.is_empty() {
        extra.insert("videoParts".into(), serde_json::json!(kept.video_parts));
    }
    let bundle = ScrawlBundle {
        version: 1,
        id: folder
            .file_stem()
            .and_then(|name| name.to_str())
            .context("the folder has no name")?
            .to_owned(),
        created_at_ms: kept.created_at_ms,
        duration_ms: kept.duration_ms,
        target,
        transcript,
        note: None,
        strokes,
        marks,
        events: Vec::new(),
        keyframes: pictures.into_iter().map(|(keyframe, _)| keyframe).collect(),
        contact_sheet: "contact-sheet.webp".into(),
        video,
        video_offset_ms: kept.video_offset_ms,
        audio: folder
            .join("audio.wav")
            .exists()
            .then(|| "audio.wav".into()),
        audio_stopped_at_ms: kept.audio_stopped_at_ms,
        source: Some("android".into()),
        device: Some(kept.device),
        context: kept.context,
        context_changes: Vec::new(),
        screens: Vec::new(),
        windows: Vec::new(),
        cursor: Vec::new(),
        autocrop: None,
        clean_frames: None,
        destination: None,
        no_screen,
        extra,
    };
    if !bundle.keyframes.is_empty() {
        contact_sheet::save(&sheet, &folder.join(&bundle.contact_sheet))?;
    }
    // The folder's own name says nothing outside the app, so the summary is written as it reads in the copy.
    let summary = sketch::summary_markdown(&bundle, Path::new("."));
    routing::undo::write_private(&folder.join("summary.md"), summary.as_bytes())?;
    let whole = serde_json::json!({ "formatVersion": 1, "annotation": bundle });
    let part = folder.join(".annotation.json.tmp");
    routing::undo::write_private(&part, &serde_json::to_vec_pretty(&whole)?)?;
    std::fs::rename(part, folder.join("annotation.json"))?;
    Ok(summary)
}

/// Android-only evidence hints from actual sampled screen frames; legacy
/// stills have none and the existing desktop selection is returned unchanged.
/// Keep existing marks/transcript selections, then at most six extra visual
/// witnesses (favor explicit markers and time coverage, preserve transient
/// before/after pairs when possible). No invented user interactions.
fn android_visual_witnesses(
    mut chosen: Vec<(Keyframe, RgbaFrame)>,
    frames: &[RgbaFrame],
    stills: &[Still],
) -> Vec<(Keyframe, RgbaFrame)> {
    const EXTRA: usize = 6;
    fn priority(reason: &str) -> u8 {
        match reason {
            "marker" => 100,
            "stroke" | "pen" => 90,
            "transient" | "restored" => 85,
            "rotation" => 80,
            "local" => 75,
            "undo" => 70,
            "final" => 60,
            "settled" | "motion" => 50,
            _ => 0,
        }
    }
    fn tag(still: &Still) -> (&str, Option<u64>) {
        let mut selected = (still.reason.as_deref().unwrap_or(""), still.event_at);
        for event in &still.events {
            if priority(&event.reason) > priority(selected.0) {
                selected = (&event.reason, Some(event.at));
            }
        }
        selected
    }
    let mut hints: Vec<(&Still, &RgbaFrame, &str, Option<u64>)> = stills
        .iter()
        .filter_map(|still| {
            let (reason, at) = tag(still);
            if priority(reason) == 0 {
                return None;
            }
            let frame = frames.iter().find(|frame| frame.t_ms == still.t)?;
            Some((still, frame, reason, at))
        })
        .collect();
    hints.sort_by_key(|(still, ..)| still.t);
    // Avoid adding all similar early changes. A real time-separated state
    // wins ties; existing selected frames are never removed.
    let mut remaining = EXTRA;
    while remaining > 0 {
        let best = hints
            .iter()
            .filter(|(still, frame, reason, _)| {
                !chosen.iter().any(|(key, selected)| {
                    key.t == still.t
                        || (matches!(*reason, "stroke" | "pen" | "marker")
                            && matches!(key.reason, KeyframeReason::Mark | KeyframeReason::Laser)
                            && key.t.abs_diff(still.t) <= 250
                            && selected.width == frame.width
                            && selected.height == frame.height
                            && selected.rgba == frame.rgba)
                })
            })
            .max_by_key(|(still, _, reason, _)| {
                let distance = chosen
                    .iter()
                    .map(|(key, _)| key.t.abs_diff(still.t))
                    .min()
                    .unwrap_or(u64::MAX);
                (priority(reason), distance)
            })
            .copied();
        let Some((still, frame, reason, event_at)) = best else {
            break;
        };
        let pair = if reason == "transient" || reason == "restored" {
            let other = if reason == "transient" {
                "restored"
            } else {
                "transient"
            };
            hints
                .iter()
                .filter(|(next, _, kind, _)| {
                    *kind == other
                        && next.t.abs_diff(still.t) <= 1_500
                        && ((reason == "transient" && next.t > still.t)
                            || (reason == "restored" && next.t < still.t))
                })
                .min_by_key(|(next, ..)| next.t.abs_diff(still.t))
                .copied()
        } else {
            None
        };
        let add = |chosen: &mut Vec<(Keyframe, RgbaFrame)>,
                   item: (&Still, &RgbaFrame, &str, Option<u64>)| {
            let (still, frame, reason, at) = item;
            if chosen.iter().any(|(key, _)| key.t == still.t) {
                return false;
            }
            let description = match reason {
                "marker" => "screen used at explicit annotation marker",
                "stroke" => "screen after annotation stroke",
                "pen" => "screen when annotation pen opened",
                "local" => "small or color-only visual change",
                "transient" => "brief visible state",
                "restored" => "screen returned after brief visible state",
                "rotation" => "screen layout changed",
                "undo" => "screen after undo",
                "motion" => "screen during sustained visual motion",
                "final" => "last observed screen before annotation stopped",
                _ => "screen after a visual change settled",
            };
            let description = at.map_or_else(
                || description.to_owned(),
                |t| format!("{description} (event at {})", model::format_clock(t)),
            );
            chosen.push((
                Keyframe {
                    index: 0,
                    t: still.t,
                    reason: KeyframeReason::SceneChange,
                    file: format!("android-witness-{}", still.t),
                    event: description,
                    said: None,
                    mark_id: None,
                    cursor: None,
                },
                frame.clone(),
            ));
            true
        };
        if add(&mut chosen, (still, frame, reason, event_at)) {
            remaining -= 1;
        }
        if remaining > 0 {
            if let Some(other) = pair {
                if add(&mut chosen, other) {
                    remaining -= 1;
                }
            }
        }
    }
    chosen.sort_by_key(|(keyframe, _)| keyframe.t);
    chosen
}

/// The desktop puts marks on one picture as long as the screen looks alike and nothing was clicked between them. Here it is
/// the pen that says it: whoever puts it down and takes it up again went somewhere else, and two lists can look alike.
fn apart(
    chosen: Vec<(Keyframe, RgbaFrame)>,
    marks: &mut [Mark],
    stills: &[RgbaFrame],
    pens: &[u64],
    transcript: &TranscriptData,
) -> Vec<(Keyframe, RgbaFrame)> {
    let turn = |mark: &Mark| pens.partition_point(|&t| t <= mark.t0);
    // Each picture with the marks it is to show.
    let mut pictures: Vec<(Keyframe, RgbaFrame, Vec<usize>)> = Vec::new();
    for (keyframe, frame) in chosen {
        let on: Vec<usize> = (0..marks.len())
            .filter(|&i| marks[i].frame.as_ref() == Some(&keyframe.file))
            .collect();
        let turns: Vec<&[usize]> = on
            .chunk_by(|&a, &b| turn(&marks[a]) == turn(&marks[b]))
            .collect();
        if turns.len() < 2 {
            pictures.push((keyframe, frame, on));
            continue;
        }
        for some in turns {
            let last = marks[*some.last().unwrap()].t1;
            let Some(frame) = stills.iter().min_by_key(|still| still.t_ms.abs_diff(last)) else {
                continue;
            };
            let event = some
                .iter()
                .map(|&i| sketch::describe_mark(&marks[i]))
                .collect::<Vec<_>>()
                .join("; ");
            let keyframe = Keyframe {
                t: frame.t_ms,
                event,
                mark_id: Some(marks[some[0]].id.clone()),
                ..keyframe.clone()
            };
            pictures.push((keyframe, frame.clone(), some.to_vec()));
        }
    }
    pictures.sort_by_key(|(keyframe, ..)| keyframe.t);
    let times: Vec<u64> = pictures.iter().map(|(keyframe, ..)| keyframe.t).collect();
    let began: Vec<u64> = pictures
        .iter()
        .map(|(keyframe, _, on)| {
            on.first()
                .map_or(keyframe.t, |&i| marks[i].t0.min(keyframe.t))
        })
        .collect();
    let said = keyframes::said_per_keyframe(&times, &began, transcript);
    pictures
        .into_iter()
        .zip(said)
        .enumerate()
        .map(|(i, ((mut keyframe, frame, on), said))| {
            keyframe.index = i + 1;
            keyframe.file = format!("frames/frame-{:02}.png", i + 1);
            keyframe.said = said;
            for i in on {
                marks[i].frame = Some(keyframe.file.clone());
            }
            (keyframe, frame)
        })
        .collect()
}

fn transcript(
    pieces: Vec<Piece>,
    model: Option<String>,
    missing: Option<String>,
) -> TranscriptData {
    let mut said = TranscriptData {
        source: "local".into(),
        model,
        // Only where each piece begins and ends was measured.
        estimated: true,
        ..Default::default()
    };
    for piece in pieces {
        let (segments, words) = transcribe::spread_words(&piece.text, piece.t0, piece.t1);
        said.segments.extend(segments);
        said.words.extend(words);
    }
    said.text = said
        .segments
        .iter()
        .map(|segment| segment.text.as_str())
        .collect::<Vec<_>>()
        .join(" ");
    said.missing = missing.map(|reason| MissingTranscript {
        reason,
        retry: false,
    });
    said
}

fn read(folder: &Path, still: &Still) -> Result<RgbaFrame> {
    let bytes = std::fs::read(folder.join(&still.file))?;
    let picture = webp::Decoder::new(&bytes)
        .decode()
        .context("not a picture")?;
    let (width, height) = (picture.width(), picture.height());
    let rgba = if picture.is_alpha() {
        picture.to_vec()
    } else {
        picture
            .chunks_exact(3)
            .flat_map(|p| [p[0], p[1], p[2], 255])
            .collect()
    };
    Ok(RgbaFrame::new(still.t, width, height, rgba))
}

/// Every still, small, in the order of time. One that can't be read is left out.
fn small(folder: &Path, stills: &[Still]) -> Vec<RgbaFrame> {
    let each = stills.len().div_ceil(4).max(1);
    let mut all: Vec<RgbaFrame> = std::thread::scope(|scope| {
        let reading: Vec<_> = stills
            .chunks(each)
            .map(|some| {
                scope.spawn(move || {
                    some.iter()
                        .filter_map(|still| read(folder, still).ok())
                        .map(|frame| render::downscale(&frame, SMALL))
                        .collect::<Vec<_>>()
                })
            })
            .collect();
        reading
            .into_iter()
            .flat_map(|one| one.join().unwrap_or_default())
            .collect()
    });
    all.sort_by_key(|frame| frame.t_ms);
    all
}

/// `pack` for C++. Gives the summary, or null and the reason in `why`. Both are given back with [`hexannotate_free`].
///
/// # Safety
/// `folder` and `kept` are C strings and `why` points to a place for one.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn hexannotate_pack(
    folder: *const c_char,
    kept: *const c_char,
    why: *mut *mut c_char,
) -> *mut c_char {
    let done = std::panic::catch_unwind(|| {
        let (folder, kept) = unsafe { (CStr::from_ptr(folder), CStr::from_ptr(kept)) };
        pack(Path::new(folder.to_str()?), kept.to_str()?)
    })
    .unwrap_or_else(|_| Err(anyhow::anyhow!("a fault")));
    let text = |text: String| {
        CString::new(text.replace('\0', "")).map_or(std::ptr::null_mut(), CString::into_raw)
    };
    match done {
        Ok(summary) => text(summary),
        Err(error) => {
            unsafe { *why = text(format!("{error:#}")) };
            std::ptr::null_mut()
        }
    }
}

/// # Safety
/// `text` came from [`hexannotate_pack`] or is null.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn hexannotate_free(text: *mut c_char) {
    if !text.is_null() {
        drop(unsafe { CString::from_raw(text) });
    }
}

#[cfg(test)]
mod android_visual_witness_tests {
    use super::*;

    fn still(t: u64, reason: Option<&str>) -> Still {
        Still {
            t,
            file: format!("stills/{t}.webp"),
            reason: reason.map(str::to_owned),
            event_at: None,
            events: Vec::new(),
        }
    }
    fn frame(t: u64) -> RgbaFrame {
        RgbaFrame::new(t, 1, 1, vec![1, 2, 3, 255])
    }
    fn selected(t: u64) -> (Keyframe, RgbaFrame) {
        (
            Keyframe {
                index: 1,
                t,
                reason: KeyframeReason::Mark,
                file: "existing".into(),
                event: "actual mark".into(),
                said: Some("previous words".into()),
                mark_id: Some("mark1".into()),
                cursor: None,
            },
            frame(t),
        )
    }
    #[test]
    fn real_transient_pair_and_local_change_survive_with_existing_mark() {
        let stills = vec![
            still(0, None),
            still(100, Some("transient")),
            still(180, Some("restored")),
            still(600, Some("local")),
        ];
        let frames = stills.iter().map(|one| frame(one.t)).collect::<Vec<_>>();
        let out = android_visual_witnesses(vec![selected(0)], &frames, &stills);
        assert_eq!(
            out.iter().map(|(key, _)| key.t).collect::<Vec<_>>(),
            vec![0, 100, 180, 600]
        );
        assert_eq!(out[0].0.mark_id.as_deref(), Some("mark1"));
        assert!(out[1..].iter().all(|(key, _)| key.cursor.is_none()));
    }
    #[test]
    fn marker_uses_actual_prior_time_and_extra_budget_is_bounded() {
        let mut stills = (1..=15)
            .map(|t| still(t * 1000, Some("settled")))
            .collect::<Vec<_>>();
        stills[14].events.push(StillEvent {
            reason: "marker".into(),
            at: 15_350,
        });
        let frames = stills.iter().map(|one| frame(one.t)).collect::<Vec<_>>();
        let out = android_visual_witnesses(vec![selected(0)], &frames, &stills);
        assert_eq!(out.len(), 7);
        let mark = out.iter().find(|(key, _)| key.t == 15_000).unwrap();
        assert!(mark.0.event.contains("explicit annotation marker"));
        assert_eq!(mark.1.t_ms, 15_000);
    }
    #[test]
    fn legacy_or_missing_image_never_invents_a_frame() {
        let stills = vec![still(0, None), still(100, Some("marker"))];
        let out = android_visual_witnesses(vec![selected(0)], &[frame(0)], &stills);
        assert_eq!(out.len(), 1);
        assert_eq!(out[0].0.file, "existing");
    }
}
