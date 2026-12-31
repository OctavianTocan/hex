#!/usr/bin/env python3
"""Read the exact package and minimum SDK from installed Android aapt2 badging output."""
import re
import sys


def identity(badging):
    packages = re.findall(r"^package: name='([A-Za-z0-9_.]+)'(?:\s|$)", badging, re.MULTILINE)
    minimums = re.findall(r"^(?:sdkVersion|minSdkVersion):'([0-9]+)'$", badging, re.MULTILINE)
    # 37.0.0 renamed sdkVersion; neither field is optional. Do not confuse target or compile SDK for minimum.
    if len(packages) != 1 or len(minimums) != 1 or not 29 <= int(minimums[0]) <= 36:
        raise ValueError('Missing, ambiguous or unsupported APK package/minimum SDK in aapt2 badging.')
    return packages[0], int(minimums[0])


if __name__ == '__main__':
    try:
        print(*identity(sys.stdin.read()))
    except ValueError as exc:
        sys.exit(f'APK identity refused: {exc}')
