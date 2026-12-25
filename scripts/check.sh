#!/bin/sh
# Everything that must be fine before a commit: Android's lint, all tests, and that the app cannot use the network.
#   sh scripts/check.sh
set -eu
cd "$(dirname "$0")/.."
sh scripts/run.sh ./gradlew --no-daemon --console=plain :app:lintDebug :app:testDebugUnitTest "$@"
echo "noteket: OK" >&2
