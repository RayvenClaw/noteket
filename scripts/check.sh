#!/bin/sh
# Everything that must be fine before a commit: Android's lint, all tests, that the app cannot use the network, and that
# what is for iOS can be compiled. What needs a Mac is in check-ios.sh.
#   sh scripts/check.sh
set -eu
cd "$(dirname "$0")/.."
sh scripts/run.sh ./gradlew --no-daemon --console=plain :shared:lintAndroidMain :app:lintDebug :app:testDebugUnitTest :shared:compileKotlinIosArm64 :shared:compileTestKotlinIosSimulatorArm64 "$@"
echo "noteket: OK" >&2
