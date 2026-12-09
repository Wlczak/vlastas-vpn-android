#!/usr/bin/env bash
set -euo pipefail

# Sign a release-variant APK without exposing credentials to Gradle or command arguments.
for name in ANDROID_HOME RELEASE_TAG ANDROID_KEYSTORE_BASE64 ANDROID_KEYSTORE_PASSWORD ANDROID_KEY_ALIAS ANDROID_KEY_PASSWORD; do
  if [[ -z "${!name:-}" ]]; then
    echo "Missing required environment variable: $name" >&2
    exit 1
  fi
done
if [[ "$RELEASE_TAG" != v* ]]; then
  echo 'Release tags must start with v' >&2
  exit 1
fi

build_tools="$ANDROID_HOME/build-tools/36.0.0"
unsigned_apk='app/build/outputs/apk/release/app-release-unsigned.apk'
# Git tags may contain slashes or other characters unsuitable for an asset filename.
asset_tag="$(printf '%s' "$RELEASE_TAG" | LC_ALL=C tr -c 'A-Za-z0-9._-' '-')"
output_dir="$PWD/build/release"
mkdir -p "$output_dir"
apk="$output_dir/vlastas-vpn-$asset_tag.apk"

umask 077
keystore="$(mktemp "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/vvpn-release-XXXXXX.jks")"
trap 'rm -f "$keystore"' EXIT
printf '%s' "$ANDROID_KEYSTORE_BASE64" | base64 --decode > "$keystore"

# AGP aligns the unsigned APK; signing must preserve that alignment.
"$build_tools/zipalign" -c -P 16 4 "$unsigned_apk"
"$build_tools/apksigner" sign \
  --ks "$keystore" \
  --ks-key-alias "$ANDROID_KEY_ALIAS" \
  --ks-pass env:ANDROID_KEYSTORE_PASSWORD \
  --key-pass env:ANDROID_KEY_PASSWORD \
  --v4-signing-enabled false \
  --out "$apk" "$unsigned_apk"
"$build_tools/apksigner" verify --verbose "$apk"
"$build_tools/zipalign" -c -P 16 4 "$apk"
(
  cd "$output_dir"
  sha256sum "$(basename "$apk")" > "$(basename "$apk").sha256"
)
