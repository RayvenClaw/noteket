#!/bin/sh
# The tests that need a Mac with Xcode: Kotlin's own in the simulator, and those of the finished app.
#   sh scripts/check-ios.sh
set -eu
cd "$(dirname "$0")/.."
./gradlew --console=plain :shared:iosSimulatorArm64Test
phone=$(xcrun simctl list devices available | sed -n 's/^ *iPhone.*(\([0-9A-F-]\{36\}\)).*/\1/p' | head -n 1)
[ -n "$phone" ] || { echo "Xcode has no iPhone to simulate: xcodebuild -downloadPlatform iOS" >&2; exit 1; }
xcodebuild test -project ios/Noteket.xcodeproj -scheme Noteket -destination "id=$phone" -derivedDataPath build/ios -quiet CODE_SIGNING_ALLOWED=NO
echo "noteket for iOS: OK" >&2
