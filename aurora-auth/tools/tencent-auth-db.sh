#!/usr/bin/env bash
# Run on the Tencent host with a verified Spring Boot JAR.
set -euo pipefail
umask 077
jar=${1:-auth.jar}
test -s "$(dirname "$0")/schema.sql"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
unzip -p "$jar" 'BOOT-INF/lib/spring-security-oauth2-authorization-server-*.jar' > "$tmp/server.jar"
unzip -p "$tmp/server.jar" '*oauth2-authorization-schema.sql' > "$tmp/authorization.sql"
grep -q '^CREATE TABLE oauth2_authorization (' "$tmp/authorization.sql"
{
  cat <<'SQL'
CREATE DATABASE aurora_auth CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
USE aurora_auth;
SQL
  cat "$(dirname "$0")/schema.sql"
  cat "$tmp/authorization.sql"
} | docker exec -i mysql sh -ec 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot'
