#!/bin/sh
# Looks at a finished app for iOS. There is no permission for the network that could be missing, so this looks at what the
# program calls: nothing that opens a connection. And nothing of Adobe is in it.
#   sh scripts/verify-app.sh Noteket.app
set -eu
app=${1:?usage: verify-app.sh Noteket.app}
program=$app/Noteket
[ -f "$program" ] || { echo "there is no program in $app" >&2; exit 1; }
# into files: a tool that fails must not look like one that has found nothing
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
nm -u "$program" >"$work/calls"
otool -L "$program" >"$work/libraries"
[ -s "$work/calls" ] || { echo "the calls of $program cannot be read" >&2; exit 1; }
if grep -E '_OBJC_CLASS_\$_(NSURLSession|NSURLConnection|NSURLDownload|WKWebView|SFSafariViewController|CKContainer)|_nw_(connection|listener|browser)_|_CFHTTP|_CFStreamCreatePairWithSocket|_CFSocket|_getaddrinfo$|_connect$' "$work/calls" ||
	grep -E '/(CFNetwork|Network|WebKit|CloudKit|MultipeerConnectivity)\.framework/' "$work/libraries"; then
	echo "this app could use the network" >&2
	exit 1
fi
# Adobe's DNG SDK, and piex, which belongs to it: ios/Noteket/NoRaw.cpp keeps them out. Names of types stay in a program
if LC_ALL=C grep -aoE '[0-9]+dng_[a-z_0-9]+|SkRawCodec|SkDngImage|N4piex[0-9A-Za-z_]+' "$program" | sort -u | head -n 5 | grep .; then
	echo "this app has the DNG SDK in it, see ios/Noteket/NoRaw.cpp" >&2
	exit 1
fi
[ "$(plutil -extract CFBundleIdentifier raw "$app/Info.plist")" = at.linuxio.noteket ] || { echo "this is another app" >&2; exit 1; }
