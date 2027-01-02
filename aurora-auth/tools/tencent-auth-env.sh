#!/usr/bin/env bash
# Tencent host only. Accept the current plain scalar format, fail closed on YAML changes.
set -euo pipefail
umask 077
cd /opt/aurora-auth
python3 - <<'PY'
from pathlib import Path
import re

fields = {}
section = None
for line in Path('/etc/aurora/application-prod.yml').read_text().splitlines():
    if line.strip() and not line.lstrip().startswith('#') and not line.startswith('    '):
        section = line.strip() if line in ('  datasource:', '  redis:') else None
    if section:
        match = re.fullmatch(r'    (username|password|database|port): +([a-zA-Z0-9_@.-]+) *', line)
        if match:
            fields[section, match[1]] = match[2]
values = {
    'AUTH_DB_USER': fields['datasource:', 'username'],
    'AUTH_DB_PASSWORD': fields['datasource:', 'password'],
    'SPRING_DATA_REDIS_PORT': fields['redis:', 'port'],
    'SPRING_DATA_REDIS_DATABASE': fields['redis:', 'database'],
    'SPRING_DATA_REDIS_PASSWORD': fields['redis:', 'password'],
}
lines = []
for line in Path('auth.env.example').read_text().splitlines():
    key = line.partition('=')[0]
    lines.append(key + '=' + values[key] if key in values else line)
with open('auth.env', 'x') as output:
    output.write('\n'.join(lines) + '\n')
PY
