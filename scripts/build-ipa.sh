#!/bin/sh
# Builds the app for iPhones and iPads on a Mac with Xcode, and looks at what came out. It is NOT signed: whoever installs
# it signs it with an Apple ID of their own (README.md, "Installing on an iPhone").
#
#   sh scripts/build-ipa.sh 0.6.0 [OUT.ipa]
set -eu
version=${1:?usage: build-ipa.sh VERSION [OUT.ipa]}
cd "$(dirname "$0")/.."
out=${2:-noteket-v$version-unsigned.ipa}
# 1.2.3-beta -> 1.2.3 and 1002003: Apple takes nothing but numbers
short=${version%%-*}
number=$(echo "$short" | awk -F. '{ print $1 * 1000000 + $2 * 1000 + $3 }')
rm -rf build/ios-release
xcodebuild build -project ios/Noteket.xcodeproj -scheme Noteket -configuration Release -sdk iphoneos -destination generic/platform=iOS \
	-derivedDataPath build/ios-release -quiet CODE_SIGNING_ALLOWED=NO "MARKETING_VERSION=$short" "CURRENT_PROJECT_VERSION=$number"
app=build/ios-release/Build/Products/Release-iphoneos/Noteket.app
sh scripts/verify-app.sh "$app"
rm -rf build/ipa "$out"
mkdir -p build/ipa/Payload
cp -R "$app" build/ipa/Payload/
(cd build/ipa && zip -qry ../noteket.ipa Payload)
mv build/noteket.ipa "$out"
echo "$out: noteket $version, $(du -h "$out" | cut -f1)" >&2
