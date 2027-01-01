#!/usr/bin/env python3
"""Source and finite synthetic contract checks, not signed APK or Android execution."""
import copy
import hashlib
import importlib.util
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[3]
tools = root / "scripts" / "own" / "starter"
sys.path.insert(0, str(tools))
spec = importlib.util.spec_from_file_location("prepare_feed", tools / "prepare-feed.py")
impl = importlib.util.module_from_spec(spec)
spec.loader.exec_module(impl)
code = 12345678
hash_of = lambda name: hashlib.sha256(name.encode()).hexdigest()
rev = "a" * 40
cert = hash_of("fictional signer fixture")
full = hash_of("fictional full")
manifest_hash = hash_of("fictional manifest")
stage = dict(schema=1, package=impl.PACKAGE, versionCode=code, versionName="fixture", minSdk=29,
             certificateSha256=cert, revision=rev, fullSha256=full, groups={g: [] for g in impl.GROUPS})
feed = dict(versionCode=code, versionName="fixture", minSdk=29, revision=rev, sha256=full,
            file=f"hex-{code}.apk", size=300_000_000, news=[{"code": code, "notes": ["fixture"]}],
            futureLegacyField={"preserve": [1, 2, 3]})
parts = {split: dict(split=split, file=f"hex-{code}-{'starter' if split == 'base' else split}.apk",
                     size=1_000_000, sha256=hash_of(split)) for split in ("base", *impl.GROUPS)}
manifest = dict(schema=1, package=impl.PACKAGE, versionCode=code, versionName="fixture", minSdk=29,
                certificateSha256=cert, base=parts["base"], features=[parts[g] for g in impl.GROUPS])
receipt = dict(sourceRevision=rev, fullApkSha256=full, manifestSha256=manifest_hash,
               artifacts=parts, totalBytes=7_000_000, baseBytes=1_000_000)
runtime = dict(schema=1, sourceRevision=rev, fullApkSha256=full, manifestSha256=manifest_hash,
               checks={check: {"result": "pass", "evidence": "synthetic validator test only"} for check in impl.RUNTIME_CHECKS})

def call(inputs=None):
    f, s, m, r, a = inputs or copy.deepcopy((feed, stage, manifest, receipt, runtime))
    return impl.contract(f, s, m, r, a, 3000, manifest_hash)[0]

expected = call()
assert expected == {**feed, "starter": {"file": f"hex-{code}-features.json", "size": 3000, "sha256": manifest_hash}}
assert all(expected[k] == v for k, v in feed.items()) and "starter" not in feed
inputs = list(copy.deepcopy((feed, stage, manifest, receipt, runtime)))
inputs[0]["starter"] = expected["starter"]
assert call(inputs) == expected
negatives = [
    (0, "file", f"hex-{code}-starter.apk"), (0, "versionCode", code + 1),
    (0, "sha256", hash_of("wrong full")), (0, "revision", "b" * 40),
    (0, "starter", {"file": "different.json"}), (1, "qaUnsigned", True),
    (1, "certificateSha256", "invalid"), (1, "minSdk", 30), (1, "groups", {}),
    (2, "certificateSha256", hash_of("wrong cert")), (2, "versionCode", code - 1),
    (2, "features", manifest["features"][:5]), (2, "features", [manifest["features"][0]] * 6),
    (2, "base", {**manifest["base"], "file": "../escape.apk"}),
    (2, "base", {**manifest["base"], "size": 64_000_001}),
    (3, "manifestSha256", hash_of("wrong manifest")), (3, "artifacts", {}),
    (3, "sourceRevision", "b" * 40), (4, "fullApkSha256", hash_of("wrong old app")),
    (4, "manifestSha256", hash_of("wrong package set")), (4, "checks", {}),
]
for check in sorted(impl.RUNTIME_CHECKS):
    changed = copy.deepcopy(runtime["checks"])
    changed[check] = {"result": "fail", "evidence": "negative fixture"}
    negatives.append((4, "checks", changed))
for index, field, value in negatives:
    inputs = list(copy.deepcopy((feed, stage, manifest, receipt, runtime)))
    inputs[index][field] = value
    try:
        call(inputs)
    except (ValueError, KeyError, TypeError):
        continue
    raise AssertionError((index, field, "invalid staged offer accepted"))

publisher = (root / "scripts" / "own" / "publish.sh").read_text()
assert "ls -t hex-*.apk | grep -E '^hex-[0-9]+\\.apk$' | tail -n +4" in publisher
ordered = [f"hex-{n}.apk" for n in (104, 103, 102, 101, 100, 99)]
ordered[1:1] = ["hex-104-starter.apk", "hex-103-annotation.apk", "hex-99-speech_core.apk"]
assert [n for n in ordered if re.fullmatch(r"hex-[0-9]+\.apk", n)][3:] == ["hex-101.apk", "hex-100.apk", "hex-99.apk"]
gradle = (root / "android" / "app" / "build.gradle.kts").read_text()
unsigned = (tools / "stage-unsigned-qa.py").read_text()
signed = (tools / "verify-set.py").read_text()
assert 'ownFeatureQaUnsigned' in gradle and 'json["qaUnsigned"]==true && json["certificateSha256"]==null' in gradle
assert 'json["qaUnsigned"]==null' in gradle and '"Unsigned feature QA is valid only for the explicit starter bundle."' in gradle
assert '"qaUnsigned": True' in unsigned and 'APK Sig Block 42' in unsigned and 'verified.returncode != 0' in unsigned
assert "'qaUnsigned' not in stage" in signed and '"qaUnsigned" not in stage' in (tools / "prepare-feed.py").read_text()
print(f"Two staged-feed positives, {len(negatives)} fail-closed synthetic cases and numeric-full-only prune/unsigned-QA exclusion source checks. No real signed/device/publication claim.")
