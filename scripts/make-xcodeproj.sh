#!/bin/sh
# Makes ios/Noteket.xcodeproj and ios/Noteket/Info.plist anew from ios/project.yml. Needs XcodeGen (brew install xcodegen).
set -eu
cd "$(dirname "$0")/../ios"
xcodegen generate --quiet
