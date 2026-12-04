#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
APP="$SCRIPT_DIR/target/CsCommander/bin/CsCommander"
if [[ ! -x "$APP" ]]; then
  echo "CsCommander runtime not found. Build it first with: mvn clean verify javafx:jlink" >&2
  exit 1
fi
exec "$APP"
