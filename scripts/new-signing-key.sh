#!/bin/sh
# Makes the key all releases are signed with, once. Android installs an update only if it is signed with the same key
# as the app that is there, so keep a copy of the directory somewhere safe: a lost key cannot be replaced.
#
#   sh scripts/new-signing-key.sh DIRECTORY      (needs docker)
set -eu
dir=${1:?usage: new-signing-key.sh DIRECTORY}
umask 077
mkdir -p "$dir"
dir=$(cd "$dir" && pwd)
[ ! -e "$dir/noteket.p12" ] || { echo "$dir/noteket.p12 exists already" >&2; exit 1; }
head -c 24 /dev/urandom | base64 | tr -d '\n/+=' >"$dir/password"
docker run --rm --user "$(id -u):$(id -g)" -v "$dir:/key" eclipse-temurin:21-jdk keytool -genkeypair \
	-keystore /key/noteket.p12 -storetype PKCS12 -storepass:file /key/password \
	-alias noteket -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=noteket"
echo "The key is in $dir. Keep a copy of it." >&2
