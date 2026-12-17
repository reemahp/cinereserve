#!/usr/bin/env bash
# Builds the React app, then packs it into ONE runnable JAR together with the Spring Boot API.
# Result: backend/target/cinereserve-0.1.0.jar        run it with:  java -jar backend/target/cinereserve-0.1.0.jar
set -euo pipefail
cd "$(dirname "$0")"

echo "==> 1/2  Building frontend"
(cd frontend && npm install && npm run build)

echo "==> 2/2  Building backend JAR (with the UI inside)"
(cd backend && mvn -B -Pwith-frontend clean package)

echo
echo "Done. Start it with:"
echo "  java -jar backend/target/cinereserve-0.1.0.jar"
echo "then open http://localhost:8080"
