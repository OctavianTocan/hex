#!/usr/bin/env python3
"""Stage the optional compact descriptor beside an exact ordinary full feed.
Never sign, install, perform network I/O, publish, or replace a live file.
The required private Android evidence is recorded operator evidence, not an
automatically generated proof of platform behavior.
"""
import argparse
import json
from pathlib import Path
import re
import subprocess
import sys

from stage_native_compat import GROUPS, output, sha

PACKAGE = "com.octaviantocan.hex"
HASH = re.compile(r"[a-f0-9]{64}")
REV = re.compile(r"[a-f0-9]{40}")
MAX_JSON = 100_000
RUNTIME_CHECKS = {
    "fresh-starter", "same-version-full-to-starter", "all-six-installed",
    "cancel-preserves-full", "missing-split-preserves-full",
    "torn-retention-retry", "enospc-preserves-full",
    "selected-offline-reopen", "delayed-legacy-full",
    "same-version-addition", "atomic-next-update",
}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def object_pairs(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, "Duplicate JSON field")
        result[key] = value
    return result


def read_json(path):
    require(path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= MAX_JSON,
            "Missing or oversized exact JSON")
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=object_pairs)


def checked_part(part, split, code):
    name = f"hex-{code}-{'starter' if split == 'base' else split}.apk"
    require(set(part) == {"split", "file", "size", "sha256"} and part["split"] == split
            and part["file"] == name and type(part["size"]) is int
            and 0 < part["size"] <= 64_000_000 and HASH.fullmatch(part["sha256"]),
            "Wrong package part descriptor")
    return part


def contract(feed, stage, manifest, receipt, runtime, manifest_bytes, manifest_hash):
    """Pure cross-receipt identity check. Actual APKs/signatures are checked below."""
    require("qaUnsigned" not in stage, "Unsigned QA native stage cannot advertise a production offer")
    code, name = stage["versionCode"], stage["versionName"]
    cert, revision, full_hash = stage["certificateSha256"], stage["revision"], stage["fullSha256"]
    require(stage["schema"] == 1 and stage["package"] == PACKAGE and stage["minSdk"] == 29
            and type(code) is int and code > 0 and isinstance(name, str) and 0 < len(name) <= 120
            and HASH.fullmatch(cert) and REV.fullmatch(revision) and HASH.fullmatch(full_hash)
            and set(stage["groups"]) == set(GROUPS), "Wrong native-stage identity")
    require(feed["versionCode"] == code and feed["versionName"] == name and feed["minSdk"] == 29
            and feed["revision"] == revision and feed["sha256"] == full_hash
            and feed["file"] == f"hex-{code}.apk" and type(feed["size"]) is int and feed["size"] > 0
            and isinstance(feed["news"], list), "Ordinary full feed does not match native stage")
    require(set(manifest) == {"schema", "package", "versionCode", "versionName", "minSdk",
                              "certificateSha256", "base", "features"}
            and (manifest["schema"], manifest["package"], manifest["versionCode"],
                 manifest["versionName"], manifest["minSdk"], manifest["certificateSha256"])
            == (1, PACKAGE, code, name, 29, cert), "Wrong compact version or signer")
    parts = {"base": checked_part(manifest["base"], "base", code)}
    require(isinstance(manifest["features"], list) and len(manifest["features"]) == len(GROUPS),
            "Incomplete compact set")
    for item in manifest["features"]:
        split = item["split"]
        require(split in GROUPS and split not in parts, "Unknown or duplicate feature")
        parts[split] = checked_part(item, split, code)
    total = sum(p["size"] for p in parts.values())
    require(set(parts) == {"base", *GROUPS} and len({p["sha256"] for p in parts.values()}) == 7
            and total <= 128_000_000, "Incomplete or excessive compact set")
    require(receipt == {"sourceRevision": revision, "fullApkSha256": full_hash,
                        "manifestSha256": manifest_hash, "artifacts": parts,
                        "totalBytes": total, "baseBytes": parts["base"]["size"]},
            "Stale verified-set receipt")
    require(type(manifest_bytes) is int and 0 < manifest_bytes <= MAX_JSON
            and HASH.fullmatch(manifest_hash), "Invalid manifest identity")
    require(runtime["schema"] == 1 and runtime["sourceRevision"] == revision
            and runtime["fullApkSha256"] == full_hash and runtime["manifestSha256"] == manifest_hash
            and isinstance(runtime["checks"], dict) and RUNTIME_CHECKS <= set(runtime["checks"]),
            "Matching private actual Android migration evidence is required")
    for check in RUNTIME_CHECKS:
        case = runtime["checks"][check]
        require(case.get("result") == "pass" and isinstance(case.get("evidence"), str)
                and case["evidence"].strip(), f"Missing or unsuccessful Android evidence: {check}")
    descriptor = {"file": f"hex-{code}-features.json", "size": manifest_bytes, "sha256": manifest_hash}
    require("starter" not in feed or feed["starter"] == descriptor,
            "A different compact offer is already present; do not overwrite")
    return {**feed, "starter": descriptor}, parts


def signer(tools, apk, expected):
    result = output([tools / "apksigner", "verify", "--min-sdk-version", "29", "--print-certs", apk])
    require(re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$", result, re.M)
            == [expected], "Wrong or ambiguous actual APK signer")


def identity(tools, apk, code, name, split):
    badging = output([tools / "aapt2", "dump", "badging", apk])
    matches = re.findall(r"^package: ([^\n]+)", badging, re.M)
    require(len(matches) == 1, "Actual APK package identity unavailable")
    fields = dict(re.findall(r"([A-Za-z]+)='([^']*)'", matches[0]))
    require(fields.get("name") == PACKAGE and fields.get("versionCode") == str(code)
            and fields.get("split", "base") == split, "Wrong actual package/version/split")
    require(fields.get("versionName") == name if split == "base"
            else fields.get("versionName", "") in ("", name), "Wrong actual version name")
    if split == "base":
        require(re.findall(r"^(?:sdkVersion|minSdkVersion):'([0-9]+)'$", badging, re.M) == ["29"],
                "Wrong actual base minimum SDK")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for parameter in ("full-feed", "full-apk", "native-stage", "verified-set", "runtime-evidence",
                      "prepared", "receipt", "version-file", "sdk-tools", "output"):
        parser.add_argument("--" + parameter, type=Path, required=True)
    args = parser.parse_args()
    require(args.output.is_absolute() and not args.output.exists() and not args.output.is_symlink(),
            "Choose a new private output file; never overwrite")
    feed = read_json(args.full_feed)
    stage = read_json(args.native_stage / "native-stage.json")
    code, name, cert = stage["versionCode"], stage["versionName"], stage["certificateSha256"]
    require(type(code) is int and code > 0, "Invalid version")
    manifest_path = args.verified_set / f"hex-{code}-features.json"
    manifest = read_json(manifest_path)
    manifest_hash = sha(manifest_path)
    staged_feed, parts = contract(feed, stage, manifest, read_json(args.verified_set / "verified-feature-set.json"),
                                  read_json(args.runtime_evidence), manifest_path.stat().st_size, manifest_hash)
    apk = args.full_apk
    require(apk.is_file() and not apk.is_symlink() and apk.stat().st_size == feed["size"]
            and sha(apk) == feed["sha256"], "Actual ordinary full APK differs from feed")
    verifier = Path(__file__).resolve().parents[1] / "verify" / "release_receipt.py"
    subprocess.check_call([sys.executable, "-I", str(verifier), "check-artifact", "--prepared", str(args.prepared),
                           "--receipt", str(args.receipt), "--apk", str(apk), "--version-file", str(args.version_file),
                           "--package", PACKAGE, "--min-sdk", "29"])
    signer(args.sdk_tools, apk, cert)
    identity(args.sdk_tools, apk, code, name, "base")
    for split, part in parts.items():
        path = args.verified_set / part["file"]
        require(path.is_file() and not path.is_symlink() and path.stat().st_size == part["size"]
                and sha(path) == part["sha256"], "Actual compact APK differs from manifest")
        signer(args.sdk_tools, path, cert)
        identity(args.sdk_tools, path, code, name, split)
        subprocess.check_call([str(args.sdk_tools / "zipalign"), "-c", "-P", "16", "4", str(path)])
    require(sha(manifest_path) == manifest_hash and sha(apk) == feed["sha256"]
            and read_json(args.full_feed) == feed, "Inputs changed while preparing metadata")
    body = (json.dumps(staged_feed, ensure_ascii=False) + "\n").encode()
    require(len(body) <= MAX_JSON, "Legacy updater cannot read oversized feed")
    with args.output.open("xb") as target:
        target.write(body)
    args.output.chmod(0o600)
    print("Private optional descriptor staged. Ordinary full file and fields unchanged; no publication.")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, TypeError, OSError, subprocess.SubprocessError) as error:
        sys.exit(f"Compact offer refused: {error}")
