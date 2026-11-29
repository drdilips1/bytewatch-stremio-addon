#!/bin/bash
# Brings the old Android signing key (the one in GitHub's INKWELL_KEYSTORE_BASE64 secret, which
# phones on 1.0.264 and older have) to this Mac, so builds can carry both keys (key rotation)
# and every phone takes the update without reinstalling.
#   ./recover-old-key.sh lock               once: makes this Mac's lock; prints the PUBLIC half
#   ./recover-old-key.sh unlock <file.zip>  opens the file the GitHub workflow made
# The private half (~/AudiohubKeys/recover.pem) never leaves this Mac.
set -euo pipefail
K="$HOME/AudiohubKeys"; mkdir -p "$K"; chmod 700 "$K"
case "${1:-}" in
lock)
  [ -f "$K/recover.pem" ] || openssl genrsa -out "$K/recover.pem" 4096 2>/dev/null
  chmod 600 "$K/recover.pem"
  openssl rsa -in "$K/recover.pem" -pubout 2>/dev/null
  echo; echo "Send Claude the block above (BEGIN PUBLIC KEY … END PUBLIC KEY). It is safe to share."
  ;;
unlock)
  ZIP="${2:?Give the downloaded file, e.g. ~/Downloads/old-signing-key.zip}"
  T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
  unzip -q -o "$ZIP" -d "$T"
  openssl rsautl -decrypt -oaep -inkey "$K/recover.pem" -in "$T/key.enc" -out "$T/aesiv" 2>/dev/null
  KEY=$(head -c 32 "$T/aesiv" | od -An -tx1 | tr -d ' \n'); IV=$(tail -c 16 "$T/aesiv" | od -An -tx1 | tr -d ' \n')
  openssl enc -d -aes-256-cbc -K "$KEY" -iv "$IV" -in "$T/key.tar.enc" -out "$T/key.tar"
  tar -C "$T" -xf "$T/key.tar"
  ALIAS=$(cat "$T/alias")
  cp "$T/inkwell-old.jks" "$K/inkwell-old.jks"; chmod 600 "$K/inkwell-old.jks"
  printf '%s\n' "$ALIAS" > "$K/inkwell-old.alias"
  security delete-generic-password -s audiohub-keystore-old -a "$ALIAS" >/dev/null 2>&1 || true
  security delete-generic-password -s audiohub-keystore-old-key -a "$ALIAS" >/dev/null 2>&1 || true
  security add-generic-password -s audiohub-keystore-old -a "$ALIAS" -w "$(cat "$T/store-pass")"
  security add-generic-password -s audiohub-keystore-old-key -a "$ALIAS" -w "$(cat "$T/key-pass")"
  echo "Old key saved: $K/inkwell-old.jks (alias $ALIAS), its passwords in the Keychain."
  keytool -list -v -keystore "$K/inkwell-old.jks" -storepass "$(cat "$T/store-pass")" -alias "$ALIAS" | grep -E 'SHA256:' | head -1
  echo "Back it up next to inkwell.jks. Now delete $ZIP."
  ;;
*) sed -n 2,7p "$0"; exit 1 ;;
esac
