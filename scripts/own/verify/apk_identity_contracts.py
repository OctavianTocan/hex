#!/usr/bin/env python3
"""Actual shared parser, old and new SDK tools, fail-closed malformed/ambiguous inputs."""
from pathlib import Path
import subprocess
import sys

script=Path(__file__).with_name('apk_identity.py')
head="package: name='com.octaviantocan.hex' versionCode='29979242' versionName='0.2.4-fixture'\n"
other="targetSdkVersion:'36'\n"
cases=[(True, head+"sdkVersion:'31'\n"+other, 'com.octaviantocan.hex 31'),
       (True, head+"minSdkVersion:'31'\n"+other, 'com.octaviantocan.hex 31'),
       (True, head+"minSdkVersion:'29'\n"+other, 'com.octaviantocan.hex 29'),
       (False, head+other, ''), (False, "minSdkVersion:'31'\n"+other, ''),
       (False, head+"sdkVersion:'31'\nminSdkVersion:'29'\n", ''),
       (False, head+"sdkVersion:'31'\nsdkVersion:'31'\n", ''),
       (False, head+head+"minSdkVersion:'31'\n", ''),
       (False, head+"minSdkVersion:'abc'\n", ''),
       (False, head+"minSdkVersion:'28'\n", ''),
       (False, head+"minSdkVersion:'37'\n", ''),
       (False, head+"compileSdkVersion:'36'\n"+other, '')]
for succeed, text, expected in cases:
    answer=subprocess.run([sys.executable,'-I',str(script)],input=text,text=True,capture_output=True)
    assert (answer.returncode==0)==succeed and answer.stdout.strip()==expected,(text,answer.stdout,answer.stderr)
root=script.resolve().parents[3]
for path, gate in [('build.sh','attest'),('publish.sh','check-artifact')]:
    text=(root/'scripts/own'/path).read_text()
    assert 'verify/apk_identity.py' in text and 'read -r package minimum <<< "$identity"' in text
    assert text.index('verify/apk_identity.py') < text.index('release_receipt.py" '+gate)
    assert '--min-sdk "$minimum"' in text and '--package "$package"' in text
    if gate=='attest': assert text.index('verify/apk_identity.py') < text.index('> "$out/version"')
print(f'{len(cases)} actual APK identity parser controls, old/new spellings and missing/duplicate/target-only/refused SDK, both signer and publisher bound; 0 broken.')
