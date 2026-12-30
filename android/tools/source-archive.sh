#!/bin/sh
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
# Packs the source of the committed state as a .tar.gz that builds the app with
# the right number: without git history the number comes from version.properties,
# so the archive gets that file filled in. The repository itself never changes it.
#
# Usage:  sh android/tools/source-archive.sh <file.tar.gz>
# Needs:  git with full history, gzip.

set -eu
[ $# -eq 1 ] || { echo "Usage: sh android/tools/source-archive.sh <file.tar.gz>" >&2; exit 1; }
out=$(realpath -m "$1")
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "${work}"' EXIT
trap 'exit 1' HUP INT TERM

git show HEAD:android/version.properties | grep '^#' > "${work}/version.properties" || true
sh android/tools/build-version.sh --properties >> "${work}/version.properties"
blob=$(git hash-object -w "${work}/version.properties")
export GIT_INDEX_FILE="${work}/index"
git read-tree HEAD
git update-index --cacheinfo "100644,${blob},android/version.properties"
name=$(basename "${out}" .tar.gz)
git archive --format=tar.gz --prefix="${name}/" -o "${out}" "$(git write-tree)"
