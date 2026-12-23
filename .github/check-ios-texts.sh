#!/usr/bin/env bash
# Fails when the built iPhone app misses a language (ADR 0010): without its texts it would crash on the first screen.
# Usage: check-ios-texts.sh <derived data folder>
set -euo pipefail

APP=$(find "$1" -name 'TheOneRing.app' -type d | head -1)
[ -n "$APP" ] || { echo "No TheOneRing.app in $1"; exit 1; }

for FOLDER in composeApp/src/commonMain/composeResources/values*; do
  NAME=$(basename "$FOLDER")
  FOUND=$(find "$APP/compose-resources" -path "*/$NAME/strings*" -type f | head -1)
  [ -n "$FOUND" ] || { echo "The app has no texts for '$NAME'"; exit 1; }
  echo "$NAME: ${FOUND#"$APP/"}"
done

for FOLDER in iosApp/iosApp/*.lproj; do
  FILE="$(basename "$FOLDER")/InfoPlist.strings"
  [ -f "$APP/$FILE" ] || { echo "The app has no $FILE (the Bluetooth question)"; exit 1; }
  echo "$FILE"
done
