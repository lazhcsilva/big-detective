#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/frontend"
export PATH="$PWD/../.tools/node_modules/.bin:$PATH"
if ! node -e 'const [major,minor]=process.versions.node.split(".").map(Number); process.exit(major>22 || (major===22 && minor>=12) ? 0 : 1)'; then
    echo "Use Node 22.12+ conforme o README." >&2
    exit 1
fi
if [ ! -x node_modules/.bin/vite ]; then npm ci; fi
exec npm run dev
