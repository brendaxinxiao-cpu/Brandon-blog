#!/usr/bin/env bash
# Run with Git Bash. Default builds only. --publish switches the live application.
set -euo pipefail
cd "$(dirname "$0")"
mode=${1:---build}
case "$mode" in --build|--bundle|--publish) ;; *) echo 'Use --build, --bundle or --publish' >&2; exit 2;; esac
if [[ -d "$HOME/.jdks/azul-1.8.0_512" ]]; then
  export JAVA_HOME="$HOME/.jdks/azul-1.8.0_512"
fi
mvn -version 2>&1 | grep 'Java version: 1\.8\.' || { echo 'Set JAVA_HOME to JDK 8'; exit 1; }
id="$(date -u +%Y%m%d%H%M%S)-$RANDOM"
echo "Release ID: $id (UTC)"
stage=$(mktemp -d)
trap 'rm -rf -- "$stage"' EXIT
mkdir "$stage/out"
for app in blog admin; do
  (
    cd "aurora-vue/aurora-$app"
    if [[ ! -f node_modules/.bin/vue-cli-service || package-lock.json -nt node_modules/.package-lock.json ]]; then
      npm ci
    fi
    export AURORA_ADMIN_AT_ROOT=1
    npm run build -- --dest "$stage/out/$app"
    html="$stage/out/$app/index.html"
    test -s "$html"
    if grep -Eq '(src|href)="[A-Za-z]:' "$html" || ! grep -Eq 'src="/js/app[^"]*.js"' "$html"; then
      echo "Incorrect asset paths in $app/index.html" >&2
      exit 1
    fi
  )
done
if grep -q '="/admin/' "$stage/out/admin/index.html"; then echo 'Unexpected admin base'; exit 1; fi
(
  cd aurora-springboot
  mvn -B clean package -DskipTests "-Drelease.id=$id"
  tr -d '\r' < target/classes/META-INF/build-info.properties | grep -Fxq "build.releaseId=$id" || {
    echo 'Release metadata missing or incorrect' >&2
    exit 1
  }
  cp target/aurora-springboot-0.0.1.jar "$stage/out/blog.jar"
)
tar -czf "$stage/release.tar.gz" -C "$stage/out" blog admin blog.jar
echo "Release archive built. Expected releaseId: $id"
[[ "$mode" != --build ]] || exit 0
if [[ "$mode" == --bundle ]]; then
  bundle="target/tencent/$id"
  mkdir -p target/tencent
  mkdir "$bundle"
  cp "$stage/release.tar.gz" tencent-activate.sh "$bundle/"
  echo "Release bundle: $bundle"
  sha256sum "$bundle/release.tar.gz" "$bundle/tencent-activate.sh"
  exit 0
fi
target=${AURORA_SSH_TARGET:-root@43.139.138.244}
digest=$(sha256sum "$stage/release.tar.gz" | cut -d' ' -f1)
ssh "$target" "umask 077; mkdir -p /opt/aurora/releases && mkdir /opt/aurora/releases/$id"
scp "$stage/release.tar.gz" "$target:/opt/aurora/releases/$id/"
ssh "$target" "bash -s -- $id $digest" < tencent-activate.sh
