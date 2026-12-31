//! Makes the desktop's annotation package from what the phone kept: strokes, stills and words.

use std::ffi::{CStr, CString, c_char};
use std::path::Path;

use anyhow::{Context, Result, ensure};
use serde::Deserialize;

use model::{
    CaptureMode, DeviceInfo, Keyframe, Mark, MissingTranscript, RgbaFrame, ScrawlBundle, Stroke,
    TargetFrame, TargetInfo, TranscriptData, keyframe_budget,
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
    std::thread::scope(|scope| -> Result<()> {
        let saving: Vec<_> = pictures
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
    let no_screen = pictures
        .is_empty()
        .then(|| "Android gave no picture".to_owned());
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
        video: None,
        video_offset_ms: 0,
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
        extra: Default::default(),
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
