#!/usr/bin/env bash
# Genera le dispense PDF da docs/dispense/lezioni/*.md (serve solo Docker).
#
#   ./scripts/genera-dispense.sh            tutte le lezioni + il volume unico
#   ./scripts/genera-dispense.sh 09 17      solo le lezioni indicate
#
# I PDF finiscono in docs/dispense/pdf/. Gli estratti di codice sono letti dai branch delle lezioni:
# servono quindi tutti i branch in locale (git fetch --all).
set -euo pipefail
cd "$(dirname "$0")/.."

docker build -q -t minibank-dispense docs/dispense/strumenti > /dev/null

# Su Windows (Git Bash) il percorso va passato a Docker in formato Windows
progetto="$(pwd)"
if command -v cygpath > /dev/null; then progetto="$(cygpath -w "$progetto")"; fi

MSYS_NO_PATHCONV=1 docker run --rm -v "$progetto:/progetto" minibank-dispense "$@"
