#!/usr/bin/env bash
# Boot the backend with all local dev credentials.
# Run from the hr-agent directory: bash start-backend.sh

set -a
source "$(dirname "$0")/.env.local"
set +a

export JAVA_HOME="$HOME/.jdks/jdk-21.0.10+7"
export PATH="$JAVA_HOME/bin:$PATH"

echo "Java: $(java -version 2>&1 | head -1)"
echo "Starting ArshezAI backend..."

mvn spring-boot:run -pl . 2>&1
