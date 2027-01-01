#!/usr/bin/env python3
"""Stage actual ten native binaries from an exact UNSIGNED full QA APK.
Deliberately incompatible with the normal signed package-set/publication gates.
No signing, model download, network, install, or publication.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import zipfile

from stage_native_compat import BASE, GROUPS, output, sha


def require(ok, message):
    if not ok:
        raise ValueError(message)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for parameter in ("apk", "sdk-tools", "output"):
        parser.add_argument("--" + parameter, type=Path, required=True)
    parser.add_argument("--expected-sha256", required=True)
    args = parser.parse_args()
    require(args.output.is_absolute() and not args.output.exists() and not args.output.is_symlink(),
            "Choose a new private QA output directory")
    root = Path(__file__).resolve().parents[3]
    revision = output(["git", "-C", root, "rev-parse", "HEAD"]).strip()
    require(not output(["git", "-C", root, "status", "--porcelain", "--untracked-files=no"]).strip(),
            "Check exact clean QA source")
    code = int(output(["git", "-C", root, "show", "-s", "--format=%ct", revision])) // 60
    apk = args.apk
    require(apk.is_file() and not apk.is_symlink() and re.fullmatch(r"[a-f0-9]{64}", args.expected_sha256)
            and sha(apk) == args.expected_sha256, "Actual unsigned full QA artifact changed")
    badging = output([args.sdk_tools / "aapt2", "dump", "badging", apk])
    package = re.findall(r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging, re.M)
    require(len(package) == 1 and package[0][:2] == ("com.octaviantocan.hex", str(code)),
            "Actual QA package/code differs from exact source")
    name = package[0][2]
    require(re.findall(r"^(?:sdkVersion|minSdkVersion):'([0-9]+)'$", badging, re.M) == ["29"],
            "Wrong minimum SDK")
    verified = subprocess.run([str(args.sdk_tools / "apksigner"), "verify", "--min-sdk-version", "29", str(apk)],
                              capture_output=True, text=True)
    require(verified.returncode != 0, "Signed package does not belong in unsigned QA stage")
    subprocess.check_call([str(args.sdk_tools / "zipalign"), "-c", "-P", "16", "4", str(apk)])
    with zipfile.ZipFile(apk) as archive, apk.open("rb") as raw:
        names = archive.namelist()
        require(len(names) == len(set(names)) and not any(re.fullmatch(r"META-INF/.+\.(?:RSA|DSA|EC|SF)", n, re.I) for n in names),
                "Duplicate entry or signature material in unsigned QA input")
        raw.seek(archive.start_dir - 16)
        require(raw.read(16) != b"APK Sig Block 42", "Signing block present in unsigned QA input")
        expected = {f"lib/arm64-v8a/{lib}" for libs in GROUPS.values() for lib in libs} | {f"lib/arm64-v8a/{BASE}"}
        require({n for n in names if n.startswith("lib/") and n.endswith(".so")} == expected,
                "Unsigned full QA native coverage differs")
        changelog = archive.read("assets/h4x-changelog.json")
        current = json.loads(changelog)["releases"][0]
        require((current["versionCode"], current["versionName"]) == (code, name), "Wrong QA changelog")
        args.output.mkdir(mode=0o700)
        groups = {}
        for group, libs in GROUPS.items():
            directory = args.output / group / "arm64-v8a"
            directory.mkdir(mode=0o700, parents=True)
            rows = []
            for lib in libs:
                path = directory / lib
                info = archive.getinfo(f"lib/arm64-v8a/{lib}")
                require(0 < info.file_size <= 16_000_000, "Native size limit")
                digest = hashlib.sha256()
                count = 0
                with archive.open(info) as inp, path.open("xb") as out:
                    while chunk := inp.read(262144):
                        digest.update(chunk)
                        count += len(chunk)
                        out.write(chunk)
                require(count == info.file_size and sha(path) == digest.hexdigest(), "Native copy mismatch")
                rows.append({"name": lib, "size": count, "sha256": digest.hexdigest()})
            groups[group] = rows
    require(sha(apk) == args.expected_sha256, "QA input changed while staging")
    marker = {"schema": 1, "qaUnsigned": True, "package": "com.octaviantocan.hex", "versionCode": code,
              "versionName": name, "minSdk": 29, "revision": revision, "fullSha256": args.expected_sha256,
              "changelogSha256": hashlib.sha256(changelog).hexdigest(), "groups": groups}
    (args.output / "native-stage.json").write_text(json.dumps(marker, sort_keys=True, indent=2) + "\n")
    print("Exact unsigned QA native stage created; production signed-set gates must refuse it.")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, subprocess.SubprocessError, zipfile.BadZipFile) as error:
        sys.exit(f"Unsigned QA stage refused: {error}")
