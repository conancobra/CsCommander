#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
exec java -jar "$SCRIPT_DIR/target/cscommander-0.2.1-beta.jar"
