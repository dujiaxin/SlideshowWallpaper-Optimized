#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail
# Run on the signing machine after fdroid update, before staging public files.
repo=$(cd "${1:?repository directory}" && pwd)
store=${2:?absolute path to repository keystore}
alias_name=${3:?repository key alias}
password_options=()
if [[ -n ${FDROID_KEY_STORE_PASS:-} ]]; then
    password_options+=(-storepass:env FDROID_KEY_STORE_PASS)
fi
if [[ -n ${FDROID_KEY_PASS:-} ]]; then
    password_options+=(-keypass:env FDROID_KEY_PASS)
fi
staging=$(mktemp -d)
trap 'rm -rf "$staging"' EXIT
for pair in 'index.jar index.xml' 'index-v1.jar index-v1.json'; do
    read -r archive payload <<< "$pair"
    if [[ ! -f "$repo/$archive" && "$archive" == index-v1.jar ]]; then
        continue
    fi
    (cd "$staging" && jar xf "$repo/$archive" "$payload")
    jar cf "$staging/$archive" -C "$staging" "$payload"
    jarsigner ${password_options[@]+"${password_options[@]}"} -keystore "$store" -digestalg SHA-256 "$staging/$archive" "$alias_name"
    mv "$staging/$archive" "$repo/$archive"
done
