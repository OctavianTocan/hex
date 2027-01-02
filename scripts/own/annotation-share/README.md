# Temporary annotation links (proposal and isolated endpoint source)

The Android recording remains local. The app should finish the existing complete Hex annotation package first, then make one organized ZIP containing `annotation.json`, `summary.md`/transcript and segment times, the chronological keyframe files and contact sheet, the actual `audio.wav` when present, and `recording.mp4` only if a real optional video capture has completed. Never present a slideshow as a recording. Existing capture, explicit stop/cancel and local retention remain independent of successful network upload. The one normal Copy action becomes a clear, ready-to-send short text plus the verified unexpired public ZIP link; if upload is pending or failed, show the state, Retry and a local native Share ZIP fallback rather than silently copying a partial transcript. The user must explicitly send the message to an agent. The content is not sent to analytics.

## Existing-host proposal (not deployed)

The proposal uses an existing authorized HTTPS host and a separate loopback-only service, with a private task-specific data root, separate from the current update content. The actual host, storage and route constraints must be reviewed privately before deployment. No new subscription, DNS, bucket or paid service. Do not write to the downloads directory or immutable public asset content.

After exact owner-reviewed deployment approval, stage only this service source in a dedicated directory and use a separate user-owned service unit with Node, explicit private root and loopback port. Service user owns the data root, blob/metadata directories mode 0700, files mode 0600. A new exact path handler within the existing direct TLS site (before its catch-all, not a new domain) is the smallest proxy change. Conceptual Caddy snippet, to adapt/validate against the actual installed version privately first:

```caddyfile
handle_path /annotation-share/* {
    # Never include opaque share URLs, upload request headers or payloads in logs.
    log_skip
    request_body {
        max_size 1073741824
    }
    reverse_proxy 127.0.0.1:<reviewed-loopback-port> {
        header_up X-H4X-Client-Address {remote_host}
    }
}
```

Check Caddy's existing route precedence, logging options, installed version support for `log_skip`, body streaming and trusted direct client address. No changes to existing routes/service/credentials, no public activation until the isolated synthetic upload/download/expiry/error cases pass and rollback to the unchanged config is prepared. [Caddy log_skip](https://caddyserver.com/docs/caddyfile/directives/log_skip), [request_body](https://caddyserver.com/docs/caddyfile/directives/request_body), [handle_path](https://caddyserver.com/docs/caddyfile/directives/handle_path), [reverse_proxy](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy).

Proposed service origin `https://<existing-owned-direct-host>/annotation-share/`. Start with explicit `H4X_SHARE_ROOT`, `H4X_SHARE_ORIGIN`, and `H4X_SHARE_PORT=<reviewed-loopback-port>` only after review. No credential bundled into the application; service accepts anonymous uploads with global/per-client/concurrent limits and persistent hard disk capacity. This is intentionally a bounded tradeoff for a no-login link flow: a public endpoint can be abused to consume its small quota and may refuse new uploads, so the app must preserve local ZIP and explain retry. No account-wide access changes.

- POST `v1/annotations` with `Content-Type: application/zip`, exact Content-Length, `X-H4X-Sha256`, random per-export `Idempotency-Key`, chosen `X-H4X-Expiry-Seconds` (1h, 6h, 24h default, 72h, 7d). Stream to exclusive temporary file, verify actual size/SHA/ZIP signature, atomically commit opaque blob and private metadata, return only `url`, exact `expiresAt`, `size`, `sha256`. A successful retry returns the same link only when identity matches. Failed/oversized requests never truncate the locally completed annotation.
- Public GET/HEAD `a/<192-bit-random-token>` returns ZIP attachment with no cache/index/referrer, supports bounded single range, verifies expiry at each response; after expiration no new request is served. A transfer started before expiry cannot revoke bytes already sent. No listing, file unpacking, path traversal, access to other host files or user transcription logs. Expired and stale dedicated partial files cleaned every minute and on service recovery; no removal outside this private root.
- Initial maximum 1 GiB per upload, 10 GiB dedicated payload storage (including incomplete/orphan blobs), max 4,096 metadata rows (each at most 4 KiB), four concurrent uploads, eight concurrent downloads, ten uploads per client/hour, fifty total/hour. These are upload capacity limits only, **not recording duration limits**. Server does not load whole archive into memory, and rejects rather than overcommits. A user can still keep/share larger local recordings. Existing account R2 free-tier consumption was not known; this proposal creates no R2 bucket or new subscription.

## App and video acceptance

Use the versioned endpoint only when the exact owner-reviewed production route is ready. Keep automatic upload after completed annotation explicitly visible/controllable, default TTL 24h, user-editable durations, local draft/ZIP and retry state persisted, no login or secret key in APK. Check exact returned origin/path/size/SHA/expiry before Copy. No automatic external agent send. Attach files based on real manifest paths, not recursively zip unrelated local files. Run synthetic integration for torn/failed/retried/no-network upload, expiry, consent/offline, correct ZIP manifest/audio/keyframes and disabled uploader. Do not test with actual user's recordings.

Current Android native packer sets `video: None` and captures explicit/representative stills with an ImageReader, not a full movie. Optional actual video requires a real encoded frame flow under the **same** explicit Android MediaProjection grant; on modern APIs a fresh consent per session and one virtual display. Implement a shared surface/GPU fanout to encoder and still sampling (or equivalent actual platform-supported single-display path); no second unauthorized projection, no frame fabrication, no protected-window bypass. Preserve actual pause/rotation/timestamps/ink associations and local file cutoff recovery, include actual MP4 and correct metadata only on success, retain actual WAV and captions where authorized. Default off, clearly visible option, failure saves the screen/audio annotation and reports video loss without silent arbitrary recording cap. Actual performance/permission/runtime tests on explicitly authorized disposable fixture before shipping this optional mode.

## Local synthetic endpoint evidence

Run with a dedicated explicit SSD-backed fixture parent: `H4X_SHARE_TEST_PARENT=<existing-task-parent> node --test scripts/own/annotation-share/server.test.mjs`. The current synthetic tests cover real loopback POST/GET/HEAD/range, byte/hash validation, duplicate idempotency, invalid payload/expiry/path, per-archive and total capacity limits, restart recovery, exact expiry and actual directory cleanup. No payload from the owner's device, no external service, route or public deployment.

Primary Android contracts for the video extension: [Media projection session and resize](https://developer.android.com/media/grow/media-projection), [Android 14 one-display/fresh-consent behavior](https://developer.android.com/about/versions/14/behavior-changes-14), [MediaCodec input surface](https://developer.android.com/reference/android/media/MediaCodec), [SurfaceTexture frame callbacks/transform/timestamps](https://developer.android.com/reference/android/graphics/SurfaceTexture). A shared GL thread should sample the actual texture transform and capture clock, asynchronously feed the encoder surface and bounded still readbacks, drain codec output without blocking interaction, and preserve complete short MP4 segments before final merge so a process interruption does not discard an otherwise finished portion. Segments are a recovery/storage implementation detail, never a recording-duration cap. On codec failure switch the same valid display back to the existing still capture with clear evidence of video interruption; never create another virtual display from retired consent.
