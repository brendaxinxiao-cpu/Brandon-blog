#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
base=/opt/aurora-auth
name=aurora-auth
net=aurora-auth-net
image=eclipse-temurin:17-jre
cd "$(dirname "$0")"
exec 9>"$base/deploy.lock"
flock -n 9 || { echo 'Another Auth deployment is active' >&2; exit 1; }

# Only replace containers created by this script.
owned() {
  [[ $(docker inspect -f '{{index .Config.Labels "aurora.auth.managed"}}' "$1") == true ]]
}
healthy() {
  local status
  for ((i=0; i<60; i++)); do
    status=$(docker inspect -f '{{.State.Status}}' "$name") || return 1
    [[ $status == running ]] || return 1
    if curl -fsS --max-time 4 http://127.0.0.1:19000/.well-known/openid-configuration 2>/dev/null |
      python3 -c 'import sys,json; sys.exit(json.load(sys.stdin)["issuer"] != sys.argv[1])' "$issuer" 2>/dev/null &&
      curl -fsS --max-time 4 http://127.0.0.1:19000/login 2>/dev/null | grep -F 'name="username"' >/dev/null; then
      return 0
    fi
    sleep 2
  done
  return 1
}

case "${1:-}" in
  check|deploy) ;;
  *) echo 'Usage: bash tencent-auth.sh check|deploy' >&2; exit 2 ;;
esac
sha256sum -c SHA256SUMS
test -s "$base/signing.jwk"
test -s "$base/auth.env"
for var in AUTH_ISSUER BLOG_REDIRECT_URI ADMIN_REDIRECT_URI AUTH_DB_URL AUTH_DB_USER AUTH_DB_PASSWORD SPRING_DATA_REDIS_HOST; do
  grep -Eq "^${var}=.+" "$base/auth.env" || { echo "Missing $var" >&2; exit 1; }
done
issuer=$(sed -n 's/^AUTH_ISSUER=//p' "$base/auth.env")
secure=true
forward=framework
if [[ $issuer == http://127.0.0.1:19000 ]]; then
  grep -Fxq 'AUTH_SECURE_COOKIE=false' "$base/auth.env" || { echo 'Loopback requires AUTH_SECURE_COOKIE=false' >&2; exit 1; }
  secure=false
  forward=none
else
  [[ $issuer =~ ^https://[a-zA-Z0-9.-]+(:[0-9]+)?$ ]]
fi
services=(mysql redis)
if [[ $secure == true ]]; then services+=(nginx); fi
for service in "${services[@]}"; do
  docker network inspect "$net" -f '{{range .Containers}}{{println .Name}}{{end}}' | grep -Fx "$service" >/dev/null
done
chmod 0644 auth.jar
docker image inspect "$image" >/dev/null
docker run --rm --network none --user 10001:10001 \
  -v "$base/signing.jwk:/signing.jwk:ro" -v "$PWD/auth.jar:/auth.jar:ro" \
  "$image" sh -ec 'test -r /signing.jwk && test -s /auth.jar && test -r /auth.jar'
[[ $1 == deploy ]] || { echo 'Preflight OK'; exit 0; }

old=
if docker container inspect "$name" >/dev/null 2>&1; then
  owned "$name" || { echo 'Unmanaged Auth container' >&2; exit 1; }
  old="$name-old-$(date +%s)"
  docker rename "$name" "$old"
fi
restore() {
  trap - EXIT HUP INT TERM
  echo 'Activation failed, restoring previous state' >&2
  if owned "$name" 2>/dev/null; then docker rm -f "$name" >/dev/null; fi
  if [[ -n $old ]]; then
    docker rename "$old" "$name"
    docker start "$name"
    healthy || echo 'Check restored service manually' >&2
  fi
  exit 1
}
trap restore EXIT
trap 'exit 1' HUP INT TERM
if [[ -n $old ]]; then docker stop -t 30 "$old"; fi
docker run -d --name "$name" --label aurora.auth.managed=true \
  --network "$net" -p 127.0.0.1:19000:19000 --user 10001:10001 \
  --memory 640m --log-opt max-size=10m --log-opt max-file=3 \
  --env-file "$base/auth.env" -e AUTH_JWK_FILE=/signing.jwk \
  -e AUTH_SECURE_COOKIE="$secure" -e SERVER_FORWARD_HEADERS_STRATEGY="$forward" \
  -v "$base/signing.jwk:/signing.jwk:ro" -v "$PWD/auth.jar:/auth.jar:ro" \
  "$image" java -Xmx320m -jar /auth.jar
healthy
docker update --restart unless-stopped "$name"
trap - EXIT HUP INT TERM
echo "Auth ready, release $PWD, previous container: ${old:-none}"
