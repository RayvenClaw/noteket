#!/bin/sh
# Runs something in the toolchain image with this repository in it, e.g.
#   sh scripts/run.sh ./gradlew test
# The image is built the first time. Nothing has to be installed but docker.
set -eu
cd "$(dirname "$0")/.."
docker image inspect noteket-dev >/dev/null 2>&1 || docker build -t noteket-dev docker
exec docker run --rm --init --cpus "${CPUS:-5}" --cpu-shares 256 -v "$PWD:/src" -v noteket-gradle:/gradle -v noteket-m2:/root/.m2 -v noteket-konan:/root/.konan \
	${NOTEKET_KEYSTORE:+-v "$NOTEKET_KEYSTORE:/key.p12:ro" -e NOTEKET_KEYSTORE=/key.p12 -e NOTEKET_KEYSTORE_PASSWORD} \
	noteket-dev "$@"
