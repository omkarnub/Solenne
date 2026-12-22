#!/usr/bin/env bash
cd "$(dirname "$0")"
echo "Starting Solenne Face Maker on http://localhost:8765 ..."
(sleep 1 && xdg-open "http://localhost:8765/index.html" 2>/dev/null || true) &
if command -v python3 >/dev/null 2>&1; then
  python3 -m http.server 8765
elif command -v npx >/dev/null 2>&1; then
  npx --yes serve -l 8765 .
else
  echo "Please install Python 3 or Node.js."
fi
