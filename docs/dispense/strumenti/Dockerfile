# Generatore delle dispense PDF: Markdown + estratti di codice dai branch + diagrammi Mermaid → HTML → PDF (Chromium).
# Tutto in un container: chi rigenera le dispense non deve installare niente oltre a Docker.
FROM node:22-alpine

RUN apk add --no-cache git chromium font-noto font-inter font-jetbrains-mono \
 && git config --global --add safe.directory '*'

ENV PUPPETEER_SKIP_DOWNLOAD=true \
    PUPPETEER_EXECUTABLE_PATH=/usr/bin/chromium-browser

WORKDIR /strumenti
COPY package.json ./
RUN npm install --omit=dev --no-audit --no-fund
COPY genera.mjs ./

ENTRYPOINT ["node", "/strumenti/genera.mjs"]
