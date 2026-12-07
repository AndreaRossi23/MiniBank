// Generatore delle dispense del Percorso Java & Spring Boot.
//
//   docs/dispense/lezioni/NN-nome.md  ──▶  HTML (marked + highlight.js + Mermaid)  ──▶  PDF (Chromium)
//
// Il codice nelle dispense NON si copia a mano: la direttiva @codice lo legge dal branch della lezione con git,
// così la dispensa è sempre allineata al codice del DEMO.
//
// Uso (dal container, con il repository montato in /progetto):
//   genera                 tutte le dispense + il volume unico
//   genera 09 17           solo le lezioni indicate (niente volume)

import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { Marked } from 'marked';
import hljs from 'highlight.js';
import puppeteer from 'puppeteer-core';
import { PDFDocument } from 'pdf-lib';

const PROGETTO = '/progetto';
const BASE = path.join(PROGETTO, 'docs/dispense');
const SORGENTI = path.join(BASE, 'lezioni');
const BUILD = path.join(BASE, 'build');
const USCITA = path.join(BASE, 'pdf');
const TITOLO_PERCORSO = 'Percorso Java & Spring Boot';

// ---------------------------------------------------------------------------------------------------------------
// 1. Lettura del sorgente: intestazione (front matter) e corpo
// ---------------------------------------------------------------------------------------------------------------

function leggiDispensa(file) {
  const testo = fs.readFileSync(file, 'utf8').replace(/\r\n/g, '\n');
  const m = testo.match(/^---\n([\s\S]*?)\n---\n([\s\S]*)$/);
  if (!m) throw new Error(`${file}: manca l'intestazione --- ... ---`);
  const meta = {};
  for (const riga of m[1].split('\n')) {
    const kv = riga.match(/^(\w+):\s*(.*)$/);
    if (kv) meta[kv[1]] = kv[2].trim();
  }
  for (const k of ['numero', 'titolo', 'branch']) {
    if (!meta[k]) throw new Error(`${file}: manca "${k}" nell'intestazione`);
  }
  return { meta, corpo: m[2], file };
}

// ---------------------------------------------------------------------------------------------------------------
// 2. Direttive: @codice, @diff e i riquadri :::tipo Titolo ... :::
// ---------------------------------------------------------------------------------------------------------------

const LINGUAGGI = { java: 'java', yml: 'yaml', yaml: 'yaml', xml: 'xml', sql: 'sql', json: 'json', ts: 'typescript',
  html: 'html', properties: 'properties', sh: 'bash', bru: 'javascript', avsc: 'json', xsd: 'xml', md: 'markdown',
  csv: 'plaintext', conf: 'nginx', env: 'bash' };

function opzioni(testo) {
  const o = {};
  for (const m of testo.matchAll(/(\w+)="((?:[^"\\]|\\.)*)"/g)) o[m[1]] = m[2].replace(/\\"/g, '"');
  return o;
}

function git(...argomenti) {
  return execFileSync('git', ['-C', PROGETTO, ...argomenti], { encoding: 'utf8', maxBuffer: 50 * 1024 * 1024 });
}

/** Estrae le righe tra la prima che corrisponde a "da" e la prima successiva che corrisponde ad "a" (incluse). */
function estrai(contenuto, o, dove) {
  let righe = contenuto.replace(/\r\n/g, '\n').split('\n');
  if (o.righe) {
    const [i, f] = o.righe.split('-').map(Number);
    righe = righe.slice(i - 1, f);
  } else if (o.da) {
    const inizio = righe.findIndex(r => new RegExp(o.da).test(r));
    if (inizio < 0) throw new Error(`${dove}: nessuna riga corrisponde a da="${o.da}"`);
    let fine = righe.length - 1;
    if (o.a) {
      const rel = righe.slice(inizio + 1).findIndex(r => new RegExp(o.a).test(r));
      if (rel < 0) throw new Error(`${dove}: nessuna riga corrisponde ad a="${o.a}"`);
      fine = Math.min(inizio + 1 + rel + Number(o.oltre || 0), righe.length - 1);
    }
    righe = righe.slice(inizio, fine + 1);
  }
  // Tabulazioni → 4 spazi (es. pom.xml), DOPO la ricerca: le regex vedono il file com'è
  righe = righe.map(r => r.replace(/\t/g, '    '));
  // Toglie il rientro comune, così un metodo estratto da una classe parte dal margine
  const rientro = Math.min(...righe.filter(r => r.trim()).map(r => r.match(/^ */)[0].length));
  if (Number.isFinite(rientro) && rientro > 0) righe = righe.map(r => r.slice(rientro));
  while (righe.length && !righe.at(-1).trim()) righe.pop();
  return righe.join('\n');
}

function espandiDirettive(corpo, meta, fileSorgente) {
  const uscita = [];
  for (const riga of corpo.split('\n')) {
    // @codice [branch] percorso opzioni...   (branch facoltativo: di default quello della lezione)
    let m = riga.match(/^@codice\s+(\S+)(?:\s+(\S+))?(.*)$/);
    if (m) {
      let [branch, percorso, resto] = [m[1], m[2], m[3] || ''];
      if (!percorso || percorso.includes('=')) { resto = (percorso ? ' ' + percorso : '') + resto; percorso = branch; branch = meta.branch; }
      const o = opzioni(resto);
      const dove = `${path.basename(fileSorgente)} → ${branch}:${percorso}`;
      let contenuto;
      try { contenuto = git('show', `${branch}:${percorso}`); }
      catch { throw new Error(`${dove}: file non trovato nel branch`); }
      const codice = estrai(contenuto, o, dove);
      const est = percorso.split('.').pop().toLowerCase();
      const lingua = o.lingua || LINGUAGGI[est] || (percorso.endsWith('Dockerfile') ? 'dockerfile' : 'plaintext');
      const titolo = o.titolo || percorso;
      uscita.push('', `\`\`\`${lingua} titolo="${titolo.replace(/"/g, "'")}"`, codice, '```', '');
      continue;
    }
    // @diff branchPrima branchDopo percorso   → cosa è cambiato in un file da una lezione all'altra
    m = riga.match(/^@diff\s+(\S+)\s+(\S+)\s+(\S+)(.*)$/);
    if (m) {
      const [, prima, dopo, percorso, resto] = m;
      const o = opzioni(resto);
      let diff = git('diff', '--unified=' + (o.contesto || '3'), `${prima}..${dopo}`, '--', percorso);
      diff = diff.split('\n').filter(r => !/^(diff --git|index |--- |\+\+\+ )/.test(r)).join('\n').trim();
      if (!diff) throw new Error(`${path.basename(fileSorgente)}: nessuna differenza in ${percorso} tra ${prima} e ${dopo}`);
      uscita.push('', `\`\`\`diff titolo="${(o.titolo || percorso + ' — da ' + prima + ' a ' + dopo).replace(/"/g, "'")}"`, diff, '```', '');
      continue;
    }
    // :::tipo Titolo facoltativo   …   :::
    m = riga.match(/^:::(\w+)\s*(.*)$/);
    if (m) {
      const TITOLI = { nota: 'Nota', attenzione: 'Attenzione', esperti: 'Per chi ha già esperienza', prova: 'Provalo tu',
        errore: 'Errore frequente', idea: 'L\'idea in una frase', banca: 'Nel mondo bancario' };
      const tipo = m[1];
      uscita.push('', `<div class="box box-${tipo}"><div class="box-titolo">${m[2] || TITOLI[tipo] || tipo}</div>`, '');
      continue;
    }
    if (riga.trim() === ':::') { uscita.push('', '</div>', ''); continue; }
    uscita.push(riga);
  }
  return uscita.join('\n');
}

// ---------------------------------------------------------------------------------------------------------------
// 3. Markdown → HTML
// ---------------------------------------------------------------------------------------------------------------

function escape(s) {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function slug(testo) {
  return testo.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/<[^>]+>/g, '')
    .replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
}

function creaMarked(indice) {
  const marked = new Marked();
  marked.use({
    renderer: {
      code({ text, lang }) {
        const [lingua, ...resto] = (lang || '').split(/\s+/);
        const titolo = opzioni(resto.join(' ')).titolo;
        if (lingua === 'mermaid') {
          return `<figure class="diagramma"><pre class="mermaid">${escape(text)}</pre>${titolo ? `<figcaption>${escape(titolo)}</figcaption>` : ''}</figure>`;
        }
        const evidenziato = lingua && hljs.getLanguage(lingua)
          ? hljs.highlight(text, { language: lingua }).value : escape(text);
        const breve = text.split('\n').length <= 30 ? ' breve' : '';
        return `<figure class="codice${breve}">${titolo ? `<figcaption>${escape(titolo)}</figcaption>` : ''}`
          + `<pre><code class="hljs lang-${lingua || 'testo'}">${evidenziato}</code></pre></figure>`;
      },
      heading({ tokens, depth }) {
        const testo = this.parser.parseInline(tokens);
        const id = slug(testo);
        if (depth === 2 || depth === 3) indice.push({ livello: depth, testo, id });
        return `<h${depth} id="${id}">${testo}</h${depth}>`;
      },
      table(token) {
        // tabella standard di marked, avvolta per lo stile
        const intestazione = token.header.map(c => `<th${c.align ? ` style="text-align:${c.align}"` : ''}>${this.parser.parseInline(c.tokens)}</th>`).join('');
        const righe = token.rows.map(r => `<tr>${r.map(c => `<td${c.align ? ` style="text-align:${c.align}"` : ''}>${this.parser.parseInline(c.tokens)}</td>`).join('')}</tr>`).join('');
        return `<table><thead><tr>${intestazione}</tr></thead><tbody>${righe}</tbody></table>`;
      },
    },
  });
  return marked;
}

function paginaHtml({ meta, corpoHtml, indice }) {
  const voci = indice.map(v => `<li class="livello-${v.livello}"><a href="#${v.id}">${v.testo}</a></li>`).join('');
  return `<!DOCTYPE html>
<html lang="it"><head><meta charset="utf-8">
<title>Lezione ${meta.numero} - ${escape(meta.titolo)}</title>
<link rel="stylesheet" href="../tema/stile.css">
</head><body>
<section class="indice">
  <div class="indice-intestazione"><span class="indice-numero">Lezione ${meta.numero}</span><h1>${escape(meta.titolo)}</h1>
  ${meta.sottotitolo ? `<p class="sottotitolo">${escape(meta.sottotitolo)}</p>` : ''}</div>
  <div class="scheda">
    <div><span>Branch</span><code>${escape(meta.branch)}</code></div>
    ${meta.durata ? `<div><span>Durata indicativa</span>${escape(meta.durata)}</div>` : ''}
    ${meta.prerequisiti ? `<div><span>Prerequisiti</span>${escape(meta.prerequisiti)}</div>` : ''}
  </div>
  <h2 class="no-indice">In questa dispensa</h2>
  <ol class="voci">${voci}</ol>
</section>
<main>${corpoHtml}</main>
<script src="mermaid.min.js"></script>
<script>
  mermaid.initialize({ startOnLoad: false, theme: 'base', fontFamily: 'Inter, sans-serif', securityLevel: 'loose',
    flowchart: { htmlLabels: true, curve: 'basis' }, sequence: { mirrorActors: false, showSequenceNumbers: true },
    themeVariables: { primaryColor: '#F3ECFF', primaryBorderColor: '#A21CF0', primaryTextColor: '#0B1530',
      lineColor: '#5B4A8B', secondaryColor: '#FFF1E0', secondaryBorderColor: '#FF8A00', tertiaryColor: '#FDE8F3',
      tertiaryBorderColor: '#E5399A', noteBkgColor: '#FFF6D9', noteBorderColor: '#E0A800', actorBkg: '#0B1530',
      actorTextColor: '#FFFFFF', actorBorder: '#0B1530', signalColor: '#0B1530', fontSize: '14px' } });
  mermaid.run({ querySelector: '.mermaid' }).then(() => { window.__pronto = true; })
    .catch(e => { window.__errore = String(e); window.__pronto = true; });
</script>
</body></html>`;
}

function copertinaHtml({ etichetta, titolo, sottotitolo, dettaglio }) {
  return `<!DOCTYPE html><html lang="it"><head><meta charset="utf-8"><link rel="stylesheet" href="../tema/stile.css"></head>
<body class="pagina-copertina"><div class="copertina">
  <div class="copertina-testo">
    <div class="copertina-percorso">${TITOLO_PERCORSO}</div>
    <div class="copertina-etichetta">${escape(etichetta)}</div>
    <h1>${escape(titolo)}</h1>
    ${sottotitolo ? `<p>${escape(sottotitolo)}</p>` : ''}
  </div>
  <div class="copertina-piede">${dettaglio}</div>
</div></body></html>`;
}

// ---------------------------------------------------------------------------------------------------------------
// 4. HTML → PDF
// ---------------------------------------------------------------------------------------------------------------

async function stampa(browser, fileHtml, opzioniPdf) {
  const pagina = await browser.newPage();
  const errori = [];
  pagina.on('pageerror', e => errori.push(String(e)));
  await pagina.goto('file://' + fileHtml, { waitUntil: 'load' });
  await pagina.waitForFunction('window.__pronto === true || !document.querySelector(".mermaid")', { timeout: 60000 });
  const erroreMermaid = await pagina.evaluate('window.__errore');
  if (erroreMermaid) throw new Error(`${path.basename(fileHtml)}: diagramma Mermaid non valido: ${erroreMermaid}`);
  if (errori.length) throw new Error(`${path.basename(fileHtml)}: ${errori.join('; ')}`);
  await pagina.evaluate('document.fonts.ready');
  const pdf = await pagina.pdf({ format: 'A4', printBackground: true, ...opzioniPdf });
  await pagina.close();
  return pdf;
}

const STILE_PIEDE = 'font-family:Inter,sans-serif;font-size:8px;color:#5C6478;width:100%;padding:0 18mm;display:flex;justify-content:space-between';

function intestazione(testo) {
  return `<div style="font-family:Inter,sans-serif;font-size:8px;width:100%;padding:0 18mm;color:#5C6478;display:flex;justify-content:space-between;align-items:center">
    <span><b style="color:#0B1530">tas</b> · ${escape(TITOLO_PERCORSO)}</span><span>${escape(testo)}</span></div>`;
}

function piede(testo) {
  return `<div style="${STILE_PIEDE}"><span>${escape(testo)}</span>
    <span>Pagina <span class="pageNumber"></span> di <span class="totalPages"></span></span></div>`;
}

async function unisci(pdfs) {
  const documento = await PDFDocument.create();
  for (const byte of pdfs) {
    const sorgente = await PDFDocument.load(byte);
    const pagine = await documento.copyPages(sorgente, sorgente.getPageIndices());
    pagine.forEach(p => documento.addPage(p));
  }
  return documento;
}

async function generaDispensa(browser, dispensa) {
  const { meta } = dispensa;
  const indice = [];
  const marked = creaMarked(indice);
  const corpoHtml = marked.parse(espandiDirettive(dispensa.corpo, meta, dispensa.file));
  const nome = path.basename(dispensa.file, '.md');

  const fileContenuto = path.join(BUILD, `${nome}.html`);
  fs.writeFileSync(fileContenuto, paginaHtml({ meta, corpoHtml, indice }));
  const fileCopertina = path.join(BUILD, `${nome}-copertina.html`);
  fs.writeFileSync(fileCopertina, copertinaHtml({
    etichetta: `Lezione ${meta.numero}`, titolo: meta.titolo, sottotitolo: meta.sottotitolo,
    dettaglio: `Dispensa di teoria e pratica · progetto DEMO <b>MiniBank</b> · branch <code>${escape(meta.branch)}</code>`,
  }));

  const copertina = await stampa(browser, fileCopertina, { margin: { top: 0, bottom: 0, left: 0, right: 0 } });
  const contenuto = await stampa(browser, fileContenuto, {
    displayHeaderFooter: true,
    headerTemplate: intestazione(`Lezione ${meta.numero} · ${meta.titolo}`),
    footerTemplate: piede('MiniBank · progetto DEMO del corso'),
    margin: { top: '20mm', bottom: '18mm', left: '18mm', right: '18mm' },
  });
  const documento = await unisci([copertina, contenuto]);
  documento.setTitle(`Lezione ${meta.numero} - ${meta.titolo}`);
  documento.setAuthor('TAS Group - ' + TITOLO_PERCORSO);
  documento.setSubject(meta.sottotitolo || meta.titolo);
  const byte = await documento.save();
  fs.writeFileSync(path.join(USCITA, `${nome}.pdf`), byte);
  console.log(`✓ ${nome}.pdf (${documento.getPageCount()} pagine)`);
  return { meta, byte };
}

async function generaVolume(browser, generate) {
  const elenco = generate.map(g => `<li><span>${g.meta.numero}</span>${escape(g.meta.titolo)}<em>${escape(g.meta.sottotitolo || '')}</em></li>`).join('');
  const fileCopertina = path.join(BUILD, 'volume-copertina.html');
  fs.writeFileSync(fileCopertina, copertinaHtml({
    etichetta: 'Volume unico', titolo: 'Le dispense del percorso',
    sottotitolo: 'Da un record Java a un home banking completo: MiniBank, lezione per lezione',
    dettaglio: `${generate.length} lezioni · teoria, codice e pratica sul progetto DEMO <b>MiniBank</b>`,
  }));
  const fileIndice = path.join(BUILD, 'volume-indice.html');
  fs.writeFileSync(fileIndice, `<!DOCTYPE html><html lang="it"><head><meta charset="utf-8"><link rel="stylesheet" href="../tema/stile.css"></head>
<body><section class="indice volume"><h1>Le lezioni</h1><ol class="elenco-lezioni">${elenco}</ol>
<p class="nota-volume">Ogni lezione corrisponde a un branch del repository: la dispensa spiega il codice di quel branch.
Le lezioni si leggono in ordine: ognuna parte da ciò che MiniBank sa già fare.</p></section></body></html>`);
  const copertina = await stampa(browser, fileCopertina, { margin: { top: 0, bottom: 0, left: 0, right: 0 } });
  const indice = await stampa(browser, fileIndice, { margin: { top: '20mm', bottom: '18mm', left: '18mm', right: '18mm' } });
  const documento = await unisci([copertina, indice, ...generate.map(g => g.byte)]);
  documento.setTitle(`${TITOLO_PERCORSO} - Dispense`);
  documento.setAuthor('TAS Group - ' + TITOLO_PERCORSO);
  fs.writeFileSync(path.join(USCITA, 'Percorso-Java-Spring-Boot-dispense.pdf'), await documento.save());
  console.log(`✓ volume unico (${documento.getPageCount()} pagine)`);
}

// ---------------------------------------------------------------------------------------------------------------

async function main() {
  const filtro = process.argv.slice(2);
  fs.mkdirSync(BUILD, { recursive: true });
  fs.mkdirSync(USCITA, { recursive: true });
  fs.copyFileSync('/strumenti/node_modules/mermaid/dist/mermaid.min.js', path.join(BUILD, 'mermaid.min.js'));

  const file = fs.readdirSync(SORGENTI).filter(f => /^\d\d-.*\.md$/.test(f)).sort()
    .filter(f => !filtro.length || filtro.some(n => f.startsWith(n)));
  if (!file.length) throw new Error('Nessuna dispensa da generare');

  const browser = await puppeteer.launch({ executablePath: process.env.PUPPETEER_EXECUTABLE_PATH || '/usr/bin/chromium-browser', args: ['--no-sandbox', '--disable-dev-shm-usage', '--allow-file-access-from-files'] });
  try {
    const generate = [];
    for (const f of file) generate.push(await generaDispensa(browser, leggiDispensa(path.join(SORGENTI, f))));
    if (!filtro.length) await generaVolume(browser, generate);
  } finally {
    await browser.close();
  }
}

main().catch(e => { console.error('✗ ' + e.message); process.exit(1); });
