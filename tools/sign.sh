#!/bin/bash
# Signs the phone app with the dealership's private key. Runs on GitHub, where the key is a repository secret:
#   DEALER_SIGNING_KEY = <password>:<base64 of a PKCS12 key store, alias "dealer">
# Usage: tools/sign.sh app.apk [more.apk ...]   (signs in place)
#
# The first versions were signed with a key that was public in this repository. app/signing.lineage is that old
# key's signed statement that the new key replaces it, so phones with an old version can update without losing
# anything, and then refuse whatever the old key signs. It holds no secret.
# Without the secret this makes a one-time key, for tests only (REQUIRE_KEY=1 stops instead).
# OLD_KEY=1 signs with the old public key, as versions up to 4.0 were. The owner chose that for 4.1 (Dec 30, 2026), until
# the private key is in GitHub. Then take OLD_KEY out of the workflows: the hand-over below works from 4.1 just the same.
set -euo pipefail
cd "$(dirname "$0")/.."
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; umask 077
signer=$(ls -d "${ANDROID_HOME:?}"/build-tools/*/ | sort -V | tail -1)apksigner
lineage=app/signing.lineage
old_key() { # the retired public key, from the history of this repository
  [ -f "$T/old.jks" ] && return
  local c=aefc7c07c92cbff605e8990ddd2d909e5032f715
  git cat-file -e $c 2>/dev/null || git fetch -q --depth 1 origin $c
  git show $c:app/dealer-release.jks > "$T/old.jks"
}
if [ "${OLD_KEY:-}" = 1 ]; then
  echo "KEY: old public key"; old_key
  for apk in "$@"; do
    "$signer" sign --ks "$T/old.jks" --ks-key-alias dealer --ks-pass pass:dealerapp --v4-signing-enabled false "$apk"
    echo "== $apk"; "$signer" verify --verbose --print-certs "$apk" > "$T/out"; grep -iE 'verif|certificate (DN|SHA-256)' "$T/out"
  done
  exit 0
fi
if [ -n "${DEALER_SIGNING_KEY:-}" ]; then
  export NEW_PASS="${DEALER_SIGNING_KEY%%:*}"
  [ -z "${GITHUB_ACTIONS:-}" ] || echo "::add-mask::$NEW_PASS"
  printf %s "${DEALER_SIGNING_KEY#*:}" | tr -d ' \r\n' | base64 -d > "$T/new.p12"
  echo "KEY: private key"
elif [ "${REQUIRE_KEY:-}" = 1 ]; then
  echo "DEALER_SIGNING_KEY isn't set, so nothing was signed."; exit 1
else
  export NEW_PASS=one-time-test; lineage="$T/none"
  keytool -genkeypair -storetype PKCS12 -keystore "$T/new.p12" -storepass "$NEW_PASS" -alias dealer -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Dealer Desk one-time test" 2>/dev/null
  echo "KEY: one-time test key"
fi
new=(--ks "$T/new.p12" --ks-type PKCS12 --ks-key-alias dealer --ks-pass env:NEW_PASS)
if [ ! -f "$lineage" ]; then
  # Needed once for a new key: the old key hands over to it. The app's data carries over.
  # Android needs the permission right for the update, because the app defines a permission of its own (androidx.core).
  # Without the rollback right the old key can't sign updates any more.
  old_key; lineage="$T/signing.lineage"
  "$signer" rotate --out "$lineage" --old-signer --ks "$T/old.jks" --ks-key-alias dealer --ks-pass pass:dealerapp \
    --set-installed-data true --set-shared-uid false --set-permission true --set-rollback false --set-auth false --new-signer "${new[@]}"
  echo "LINEAGE: $(base64 -w0 "$lineage")"
fi
if [ -n "${FAKE_OUT:-}" ]; then # for the test that phones refuse the old key
  old_key; "$signer" sign --ks "$T/old.jks" --ks-key-alias dealer --ks-pass pass:dealerapp --v4-signing-enabled false --out "$FAKE_OUT" "$1"
fi
for apk in "$@"; do
  "$signer" sign "${new[@]}" --lineage "$lineage" --rotation-min-sdk-version 28 --min-sdk-version 28 \
    --v1-signing-enabled false --v2-signing-enabled false --v3-signing-enabled true --v4-signing-enabled false "$apk"
  echo "== $apk"; "$signer" verify --min-sdk-version 28 --verbose --print-certs "$apk" > "$T/out"; grep -iE 'verif|certificate (DN|SHA-256)' "$T/out"
  # app/signing.sha256 is the private key's fingerprint, so a wrong or cut-off secret can't slip through.
  [ -z "${DEALER_SIGNING_KEY:-}" ] || grep -qi "$(cat app/signing.sha256)" "$T/out" || { echo "That isn't Dealer Desk's key."; exit 1; }
done
