#!/usr/bin/env bash
# Invoked via ssh by tencent.sh. No database migrations or infrastructure restarts.
set -euo pipefail
activate() {
  [[ $1 =~ ^[0-9]{14}-[0-9]+$ && $2 =~ ^[a-f0-9]{64}$ ]] || exit 2
  id=$1
  dir=/opt/aurora/releases/$id
  web=/usr/local/aurora-vue
  app=aurora-springboot
  old=$app-old-$id
  config=/etc/aurora/application-prod.yml
  cd "$dir"
  exec 9>/opt/aurora/release.lock
  flock -n 9 || exit 1
  echo "$2  release.tar.gz" | sha256sum -c -
  tar --no-same-owner -xzf release.tar.gz
  chmod -R u=rwX,go=rX blog admin
  for f in blog/index.html admin/index.html blog.jar; do test -s "$f"; done
  unzip -tq blog.jar >/dev/null
  test -d "$web/blog" && test -d "$web/admin" || exit 1
  test "$(stat -c %d "$dir")" = "$(stat -c %d "$web")"
  test "$(docker inspect -f '{{.State.Running}} {{.HostConfig.NetworkMode}}' "$app")" = 'true bridge'
  image=$(docker inspect -f '{{.Image}}' "$app")
  test "$(docker port "$app" 8080/tcp | head -1)" = '0.0.0.0:8080'
  docker exec nginx nginx -t
  if [[ ! -e $config ]]; then
    mkdir -p /etc/aurora
    (umask 077
     docker exec "$app" unzip -p /blog.jar BOOT-INF/classes/application-prod.yml > "$dir/config.tmp"
     test -s "$dir/config.tmp"
     install -m 600 "$dir/config.tmp" "$config"
     rm "$dir/config.tmp")
  fi
  test -s "$config"
  test "$(stat -c %a "$config")" = 600
  if grep -q CHANGE_ME_ "$config"; then echo 'Incomplete production configuration'; exit 1; fi
  oidc_args=()
  if [[ -f /etc/aurora/oidc.env ]]; then
    test "$(stat -c %a /etc/aurora/oidc.env)" = 600
    oidc_args=(--env-file /etc/aurora/oidc.env)
  fi
  # Keep a distinct name until the existing container has stopped.
  candidate=$(docker create "${oidc_args[@]}" --name "$app-next-$id" --network bridge -p 8080:8080 \
    -v "$dir/blog.jar:/blog.jar:ro" -v "$config:/config/application-prod.yml:ro" \
    --entrypoint java "$image" -Duser.timezone=Asia/Shanghai -jar /blog.jar \
    --spring.config.location=file:/config/application-prod.yml)
  trap rollback EXIT
  trap 'exit 1' HUP INT TERM
  docker update --restart=no "$app" >/dev/null
  docker stop -t 30 "$app"
  docker rename "$app" "$old"
  docker rename "$candidate" "$app"
  docker start "$app"
  ready=false
  for i in {1..60}; do
    if check_api http://127.0.0.1:8080/; then ready=true; break; fi
    sleep 2
  done
  "$ready" || exit 1
  check_version http://127.0.0.1:8080/deploy/version
  for site in blog admin; do
    mv "$web/$site" "$dir/old-$site"
    mv "$dir/$site" "$web/$site"
  done
  for port in 80 90; do
    curl -fsS --max-time 6 "http://127.0.0.1:$port/" -o "$dir/check-$port"
    if [[ $port == 80 ]]; then site=blog; else site=admin; fi
    cmp "$dir/check-$port" "$web/$site/index.html"
    assets=$(grep -oE '(src|href)="/[^"]+\.(js|css)"' "$dir/check-$port" | cut -d'"' -f2 | sort -u)
    grep -Eq '^/js/app[^/]*\.js$' <<< "$assets"
    while IFS= read -r asset; do
      curl -fsS --max-time 10 "http://127.0.0.1:$port$asset" -o "$dir/check-asset"
      cmp "$dir/check-asset" "$web/$site$asset"
    done <<< "$assets"
    echo "Verified $site assets"
    check_api "http://127.0.0.1:$port/api/"
    check_version "http://127.0.0.1:$port/api/deploy/version"
  done
  docker update --restart=always "$app" >/dev/null
  trap - EXIT HUP INT TERM
  echo "Published $id. Previous container: $old. Previous web roots: $dir/old-*"
}
check_version() {
  if ! curl -fsS --max-time 6 "$1" | grep -Eq '"releaseId"[[:space:]]*:[[:space:]]*"'"$id"'"'; then
    echo "Release mismatch at $1. Expected $id" >&2
    return 1
  fi
  echo "Verified $id at $1"
}
check_api() {
  curl -fs --max-time 5 "$1" | grep -E '"flag"[[:space:]]*:[[:space:]]*true' >/dev/null
}
rollback() {
  trap - EXIT HUP INT TERM
  set +e
  echo "Release failed. Attempting rollback: $id" >&2
  for site in admin blog; do
    if [[ -d "$dir/old-$site" ]]; then
      if [[ -d "$web/$site" ]]; then mv "$web/$site" "$dir/failed-$site" || continue; fi
      mv "$dir/old-$site" "$web/$site"
    fi
  done
  docker rm -f "$candidate"
  if docker inspect "$old" >/dev/null 2>&1; then docker rename "$old" "$app"; fi
  docker update --restart=always "$app"
  docker start "$app"
  exit 1
}
activate "$@"
