#!/bin/sh
# Looks at a finished app for iOS. There is no permission for the network that could be missing, so this looks at what the
# program calls: nothing that opens a connection.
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
[ "$(plutil -extract CFBundleIdentifier raw "$app/Info.plist")" = at.linuxio.noteket ] || { echo "this is another app" >&2; exit 1; }
