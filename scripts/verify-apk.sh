#!/bin/sh
# Looks at a finished APK, because that is what counts: signed, and without any permission for the network.
# Runs in the toolchain image:  sh scripts/run.sh sh scripts/verify-apk.sh FILE.apk
set -eu
apk=${1:?usage: verify-apk.sh FILE.apk}
apksigner verify --min-sdk-version 29 "$apk"
permissions=$(aapt2 dump permissions "$apk")
printf '%s\n' "$permissions" | sed -n "s/^uses-permission: name=/  /p"
if printf '%s\n' "$permissions" | grep -qE "INTERNET|NETWORK|WIFI|AD_ID"; then echo "this APK could use the network" >&2; exit 1; fi
