#!/usr/bin/env bash
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
git clone --depth 1 https://github.com/More-Than-Solitaire/Tabs-Lite.git "$tmp/upstream"
test ! -e app || { echo "Source already present; refusing overwrite"; exit 1; }
git -C "$tmp/upstream" rev-parse HEAD > UPSTREAM_REVISION
rsync -a --exclude=.git --exclude=.github --exclude=.firebaserc --exclude=.claude --exclude=.mcp.json "$tmp/upstream/" ./
git add .
echo "Review upstream credentials, licenses and changes before committing."
