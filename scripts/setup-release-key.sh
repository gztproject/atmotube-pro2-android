#!/usr/bin/env bash
# Creates the release signing key and stores it as GitHub Actions secrets.
# Run it once, yourself. It asks for a password and never prints it.
#
# Back up the key file and its password: Android only installs updates signed with the same key.
set -euo pipefail

REPO="${REPO:-gztproject/atmotube-pro2-android}"
KEYSTORE="${KEYSTORE:-$HOME/.android/atmotube-air-release.jks}"
ALIAS="atmotube-air"

KEYTOOL="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"
command -v "$KEYTOOL" > /dev/null || { echo "keytool not found. Set JAVA_HOME to a JDK." >&2; exit 1; }
command -v gh > /dev/null || { echo "The GitHub CLI (gh) is not installed." >&2; exit 1; }

read -rsp "Key password (at least 6 characters): " KEY_PASSWORD; echo
export KEY_PASSWORD
if [ -f "$KEYSTORE" ]; then
  echo "Using the existing key $KEYSTORE"
else
  read -rsp "Repeat the password: " REPEATED; echo
  [ "$KEY_PASSWORD" = "$REPEATED" ] || { echo "The passwords differ." >&2; exit 1; }
  mkdir -p "$(dirname "$KEYSTORE")"
  (umask 077 && "$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -alias "$ALIAS" \
    -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=Atmotube Air" -storepass:env KEY_PASSWORD)
fi

# Stops here if the password is wrong.
"$KEYTOOL" -list -v -keystore "$KEYSTORE" -alias "$ALIAS" -storepass:env KEY_PASSWORD | grep "SHA256:"

read -rp "Store the key and its password as secrets in $REPO? [y/N] " ANSWER
if [[ "$ANSWER" =~ ^[Yy]$ ]]; then
  base64 -w0 "$KEYSTORE" | gh secret set ATMOTUBE_KEYSTORE_BASE64 --repo "$REPO"
  printf '%s' "$KEY_PASSWORD" | gh secret set ATMOTUBE_KEYSTORE_PASSWORD --repo "$REPO"
fi
echo "Done. Back up $KEYSTORE and its password now."
