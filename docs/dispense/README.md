# Dispense del Percorso Java & Spring Boot

Una dispensa PDF di teoria e pratica per ogni lezione, costruita sul codice del progetto DEMO **MiniBank**,
più il volume unico con tutte le lezioni.

| Cartella | Contenuto |
|---|---|
| `pdf/` | le dispense pronte: `NN-nome.pdf` per lezione e `Percorso-Java-Spring-Boot-dispense.pdf` (volume unico) |
| `lezioni/` | i sorgenti in Markdown, uno per lezione |
| `tema/` | stile grafico (colori TAS) e immagine di copertina |
| `strumenti/` | il generatore: Markdown + codice dai branch + diagrammi Mermaid → HTML → PDF (Chromium) |

## Rigenerare le dispense

Serve solo Docker. Dalla radice del repository, con tutti i branch delle lezioni in locale:

```bash
./scripts/genera-dispense.sh            # tutte le lezioni + volume unico
./scripts/genera-dispense.sh 09 17      # solo alcune lezioni
```

## Scrivere o modificare una dispensa

Il sorgente è Markdown con alcune estensioni:

| Sintassi | Effetto |
|---|---|
| `@codice src/.../File.java da="regex" a="regex"` | estratto di codice letto **dal branch della lezione** (mai copiato a mano) |
| `@codice 09-jpa-avanzato src/... righe="10-40"` | estratto da un altro branch, per righe |
| `@diff 08-configurazione 09-jpa-avanzato percorso` | cosa è cambiato in un file da una lezione all'altra |
| ```` ```mermaid titolo="..." ```` | diagramma (flowchart, sequenza, ER, classi, stati) |
| `:::idea` `:::nota` `:::attenzione` `:::errore` `:::esperti` `:::prova` `:::banca` … `:::` | riquadri colorati |

Gli estratti di codice sono letti con `git show <branch>:<file>`: se il codice cambia, basta rigenerare;
se un estratto non esiste più, la generazione si ferma con un errore che indica la dispensa e la riga.
