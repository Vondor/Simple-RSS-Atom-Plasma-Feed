#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
"""Fails when an APK or bundle holds Google's encrypted list of its libraries.

Only Google can read that list, and F-Droid refuses an APK with it. The build
leaves it out (dependenciesInfo in app/build.gradle.kts). In an APK it would be
a part of the signature block, so an unsigned APK never has one; in a bundle it
would be a file of its own.

Usage:  python3 android/tools/dependency-block.py <file.apk|file.aab>
"""

import struct
import sys
import zipfile

BLOCK_ID = 0x504B4453
BUNDLE_FILE = "BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb"


def signature_block_ids(path):
    """The numbers of the parts between the APK's files and its table of contents."""
    with open(path, "rb") as f:
        data = f.read()
    end = data.rfind(b"PK\x05\x06")
    if end < 0:
        sys.exit("::error::%s is no APK or bundle" % path)
    contents = struct.unpack_from("<I", data, end + 16)[0]
    if data[contents - 16:contents] != b"APK Sig Block 42":
        return []
    size = struct.unpack_from("<Q", data, contents - 24)[0]
    at, stop, ids = contents - size, contents - 24, []
    while at < stop:
        length, number = struct.unpack_from("<QI", data, at)
        ids.append(number)
        at += 8 + length
    return ids


path = sys.argv[1]
with zipfile.ZipFile(path) as archive:
    found = BUNDLE_FILE in archive.namelist()
if found or BLOCK_ID in signature_block_ids(path):
    sys.exit("::error::%s holds Google's encrypted dependency list" % path)
print("[ok] no encrypted dependency list")
