#!/usr/bin/env bash
# Lezione 24 - Esegue tutta la collection Bruno contro l'applicazione in docker compose.
# Usato sia in locale sia nella pipeline CI (stessi comandi ovunque).
#
#   docker compose up -d --build --wait
#   ./scripts/test-api.sh
#
# Senza Node.js installato, lo stesso con un container (Linux; su Windows/Mac vedi docs/lezioni/24-cicd.md):
#   docker run --rm --network host -v "$PWD:/progetto" -w /progetto node:22-alpine sh scripts/test-api.sh
set -euo pipefail

cd "$(dirname "$0")/.."
mkdir -p target

# Le credenziali degli utenti DEMO: dal file .env della collection, o dal modello se manca (pipeline)
if [ ! -f .bruno/.env ]; then
  cp .bruno/.env.example .bruno/.env
fi

cd .bruno
npx --yes @usebruno/cli@2 run --env docker --reporter-html ../target/bruno-report.html "$@"
