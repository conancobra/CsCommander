#!/usr/bin/env bash
set -euo pipefail
echo "Starting CsCommander pilot..."
java -version
mvn -version
exec mvn --batch-mode javafx:run
