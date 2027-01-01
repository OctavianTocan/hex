# Optional v3 assets: exact external staging preparation

Owner approved the previously inventoried 226 new paths (230,405,022 bytes) on the existing isolated free static Worker. This checkpoint does not transfer or deploy them.

- Source ledger SHA-256 `d9e2cb95f955201298c794d26121c719087ea15a63cfc132192e81300b7661ca`; exact 204 originals, 206 distinct chunks, 19 notices, one public manifest `a4cb422b403ddba2b90723b00dc327492bd7460ab56ceef580eeb0a786ed3664`.
- `python3 scripts/own/assets/optional-host-stage.py ledger-check` verified the exact pinned ledger, all 206 chunk references, 226 public paths and 230,405,022 bytes; all 223 distinct repo-relative source/notice file paths are regular in this source tree.
- A direct source-to-existing-SSH receiver uses only the existing external Seagate target, no root-disk copy, max 2 MiB/s paced stream, exact allowlisted archive member identity/size/SHA/Cloudflare hash, private exclusive stage, verified prior 4,576 paths and full new readback, no-clobber atomic new v3 directory, combined 4,802 path receipt. No arbitrary extraction, deletion, old-path overwrite, credential read, Worker change or paid infrastructure.
- Receiver refuses initial full I/O avg10 ≥5% or avg60 ≥8%, checks during receive/readback <8%/<12%, demands actual external mount, writable separate device, ≥2 GiB external headroom and absent exact destinations. An interrupted attempt keeps only its own partial external stage; no automatic deletion/retry.
- Actual fresh mini I/O remained unsafe (full avg10 40.32/33.37%, avg60 34.62/39.58%) with root ~41 GiB and external ~1,031 GiB available; source Mac ~13.16 GiB. No transfer or external write occurred. An eventual successful external receipt is prerequisite for root review/deployment, followed by independent actual public HTTPS readback. The app still has no active v3 download provider or stripped APK.

When independently cleared, existing M5 SSH, from this repo, shell `set -o pipefail` and invoke the receiver source via remote inline Python, not writing a helper onto mini root:

```sh
receiver=$(python3 -c 'import pathlib,shlex; print("python3 -c " + shlex.quote(pathlib.Path("scripts/own/assets/optional-host-stage.py").read_text()) + " receive")')
python3 scripts/own/assets/optional-host-stage.py stream | ssh -o BatchMode=yes -o ConnectTimeout=5 mini-001 "$receiver"
```

This is an approved-scope staging operation only, not a deployment command.

Follow-up: two actual attempts stopped in the old-readback phase, before staging any v3 bytes. Initial safe resource pass rose to full PSI17.33/7.62; paced second attempt rose to10.82/3.34. In both retries the exact external stage, assets/v3 and final receipt were independently absent afterward; v1/v2 untouched. Owner-authorized private incremental old-path journal now keeps canonical SHA-chained atomic batches (up to64 exact path checks), retaining actual size/SHA/CF hash and device/inode/size/mtime/ctime/mode identity. Resume skips a prior full byte read only when that exact file identity is still stable; any change must rehash exact original. The final paced old-path enumeration and subsequent post-new-stage verification repeat the actual metadata guard and rehash changes. Full old path coverage plus exact v3 independent readback remains required. On pressure spike external I/O pauses for three consecutive 10-second strict quiet samples, or holds after 180s; no relaxation of the guard. Private receipts only on existing Seagate, no public data change or root copies. `optional-v3-incremental-stage-source.py`: 16 source bindings and eight in-memory malformed/stale journal negatives. Actual evidence journal/staging is still pending a fresh safe preflight; no claim that this source is an actual readback.
