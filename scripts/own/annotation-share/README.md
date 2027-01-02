# Temporary annotation links

The reviewed production route is the dedicated Cloudflare Worker
`https://h4x-annotation-share.octa-i.workers.dev/`, with its sole private
R2 bucket `h4x-annotation-share`. No shared downloads/assets worker, DNS or
Netcup proxy change. The earlier `server.mjs` / Mini002 endpoint is superseded,
never deployed, and is retained only as historical source.

The completed local annotation stays on the phone. Its organized ZIP has the
actual transcript/summary, chronological screenshots and metadata, ink,
existing audio and real optional continuous video/audio. The explicit local
Share ZIP remains independent. After the user's one-time invitation enrolls
a particular device, the visible automatic upload option makes links for newly
finished recordings. No upload starts just from enrollment and no previous
recordings are queued by enrollment. Copy prepares a brief message with
the actual link; the user decides whom to send it to. No automatic recipient
communication or upload to analytics.

## Protocol and deployment

Deploy **only `worker.mjs`** as an ES module, compatibility date
2026-11-11 (actual local runtime tested), bindings `ANNOTATIONS` to the dedicated
private Standard R2 bucket and `PUBLIC_ORIGIN` to the exact HTTPS origin without
a trailing slash. Dedicated subdomain enabled, previews disabled, no public
r2.dev bucket or custom domain, no invocation logs containing link tokens.
The isolated fixture entrypoints are never deployed. Schedule `*/5 * * * *`
for physical deletion. Preserve default multipart-abort policy; R2 lifecycle
deletes invitations after seven days and expired public pointers after two
days as redundant cleanup. **Do not age-delete live chunks**: an active
long-running upload remains valid irrespective of its total size or age.
The cron marks expired sessions before scoped chunk deletion, additionally
scans old orphan chunks and keeps active chunks. No app-imposed archive or
aggregate storage cap. An unfinished **idle** upload can expire after 24 hours;
local retry starts a new session from the unchanged archive.

Owner issues a random 32-byte base64url invitation privately and provisions
`invites/<SHA256(invitation)>` with JSON `expiresAt` (milliseconds).
The phone creates its own independent 32-byte random bearer, stores it
AES-GCM encrypted in Android no-backup storage with Android Keystore;
the invitation is never persisted. Enrollment CAS consumes the invitation
for the exact bearer digest, supports retry by that holder only, and stores
`credentials/<SHA256(bearer)>` privately. Public downloads require no login.
No shared secret, invitation or bearer in source, build, analytics or logs.
Revocation removes the exact private credential marker if needed, not any
other account or project setting.

- POST `v1/enroll` invitation + bearer digest.
- POST `v1/uploads` bearer + 32-hex idempotency key + exact byte count and local
  SHA256. Acknowledges immutable session and verified offset.
- PUT `v1/uploads/<id>/parts/<index>` bearer + exact length and SHA256,
  64MiB maximum per network part, **no limit on part count imposed by H4X**.
  R2 checks actual part digest and byte count; CAS advances verified offset
  and chained ordered checksum. Already accepted parts are not overwritten.
  Android independently verifies the resumed prefix against its local exact
  archive; only incomplete parts are retransmitted.
- POST `v1/uploads/<id>/complete` exact committed length, local whole SHA
  label and ordered checksum chain/count. Fixed availability starts on
  completion and is exactly 24h; retries cannot extend it. R2 verifies each
  chunk and chain, not a second server-side streaming SHA of the entire ZIP.
- Public GET/HEAD `a/<192-bit-random-token>` returns ZIP attachment,
  no-cache/no-referrer/no-index; single Range supported across chunks.
  Expiry is enforced before GET/HEAD/Range and while streaming. Returned
  `X-H4X-Expected-Sha256` enables receiving whole-file verification.
  Already downloaded bytes cannot be revoked. Physical R2 deletion is
  background, not the same instant as logical access expiry.

Provider limits still apply (request body, subrequests, runtime, network,
storage and actual phone disk); large downloads may require repeated Range
requests, not a size rejection. R2 is metered on the existing account:
standard storage and operation charges, direct egress free, no new
subscription. Current billing-read scope does not reveal the account's
actual remaining free allowance. See [R2 limits](https://developers.cloudflare.com/r2/platform/limits/),
[pricing](https://developers.cloudflare.com/r2/pricing/),
[Workers limits](https://developers.cloudflare.com/workers/platform/limits/),
and [lifecycle](https://developers.cloudflare.com/r2/buckets/object-lifecycles/).

## Evidence

Actual local Workerd/R2 isolated fixture (two-part 67,109,315-byte synthetic
ZIP): consent enrollment isolation, restart and resume, incorrect checksum,
idempotency, exact GET/HEAD/Range, hard simulated 24h cutoff and physical
cleanup/receiving ZIP CRC. Orphan cleanup preserved an equally old chunk
belonging to a live session. Fixture clock and provisioning routes exist
only in `fixture-worker.mjs`. Real public HTTPS deployment version
6267403c-5604-4f10-a205-ac8c83644b63, deployment
41380a8e-a13f-4edc-88a3-af0eb53a4bfc, source
SHA256 2be3b9f9117a3b9d10a685c0e7856a7d4f1ea3e4f03f19b724dc5bf7e0745295.
Actual public `public-replay.py` uploaded only a 181-byte synthetic ZIP,
SHA256 12cde9dd66354161126065fd916d0437da569a492cfb4a42dd96165ada8ae9d8.
One-use enrollment, actual checksum rejection/idempotency/resume,
exact GET/HEAD/Range, 24h receipt and pre-expired GET/HEAD/Range denial,
receiving CRC passed. All six exact task-owned test R2 objects deleted
and independently returned 404. No personal recording or actual handset
enrollment in either proof.
