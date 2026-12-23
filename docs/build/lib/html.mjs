// The page that the browser prints: title page, contents and the text of the document.
import { readFileSync } from 'node:fs'
import { buildFolder, readText } from './sources.mjs'
import { escapeHtml } from './markdown.mjs'

const FONTS = { 'be-vietnam-pro': ['400', '400-italic', '500', '600', '700'], 'jetbrains-mono': ['400', '600'] }

/** The pages before the first chapter that have a bookmark. */
export const FRONT = [
  { id: 'approval', title: 'Document approval' },
  { id: 'contents', title: 'Contents' },
]

export function renderPage(document, { html, headings }) {
  const running = JSON.stringify(`GeoSearch ${document.title}  ·  Document version ${document.version}`)
  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>${escapeHtml(`GeoSearch ${document.title}`)}</title>
<style>${fontFaces()}${readText(`${buildFolder}lib/style.css`)}
@page { @bottom-left { content: ${running} } }</style>
</head>
<body>
${titlePage(document)}
${approvalPage(document)}
${contentsPage(headings)}
<main>
${html}
</main>
</body>
</html>`
}

function titlePage(document) {
  const control = [
    ['Document', `GeoSearch ${document.title}`],
    ['Document version', document.version],
    ['Product version', `GeoSearch ${document.values.version}`],
    ['Date', document.date],
    ['Status', document.status],
    ['Audience', document.audience],
    ['Owner', 'VIETMAP Application Joint Stock Company'],
    ['Contact', document.values.support],
  ]
  return `<section class="cover">
<header>
<p class="product">GeoSearch</p>
<p class="title">${escapeHtml(document.title)}</p>
<p class="subtitle">${escapeHtml(document.subtitle)}</p>
</header>
<div>
<p class="label">Document control</p>
<table class="facts control"><tbody>${control.map(([name, value]) => `<tr><th scope="row">${name}</th><td>${escapeHtml(value)}</td></tr>`).join('')}</tbody></table>
</div>
</section>`
}

/** The page to sign: the document itself, and the delivery to a customer. */
function approvalPage(document) {
  const row = (name) => `<tr><th scope="row">${name}</th><td></td><td></td><td></td><td></td></tr>`
  return `<section class="front">
<h1 id="approval">${FRONT[0].title}</h1>
<p>Prepared, reviewed and approved for GeoSearch ${document.values.version}. For a delivery, the customer signs after the acceptance checklist at the end of this document was completed.</p>
<table class="signatures"><thead><tr><th></th><th>Name</th><th>Position</th><th>Signature</th><th>Date</th></tr></thead>
<tbody>${['Prepared by', 'Reviewed by', 'Approved by', 'Accepted by the customer'].map(row).join('')}</tbody></table>
<p class="label">Delivery</p>
<table class="facts control blank"><tbody>${['Customer', 'Project or contract', 'Delivery date'].map((name) => `<tr><th scope="row">${name}</th><td></td></tr>`).join('')}</tbody></table>
<p class="label">Revision history</p>
<table class="revisions"><thead><tr><th>Version</th><th>Date</th><th>Change</th></tr></thead>
<tbody>${document.revisions.map(({ version, date, change }) => `<tr><td>${version}</td><td>${date}</td><td>${escapeHtml(change)}</td></tr>`).join('')}</tbody></table>
</section>`
}

function contentsPage(headings) {
  const entries = headings
    .filter(({ depth }) => depth <= 2)
    .map(({ depth, id, number, html }) => `<li class="level${depth}"><a href="#${id}"><span class="number">${number}</span><span class="name">${html}</span><span class="dots"></span><span class="page" data-target="${id}"></span></a></li>`)
  return `<nav class="front contents">
<h1 id="contents">${FRONT[1].title}</h1>
<ol>${entries.join('')}</ol>
</nav>`
}

function fontFaces() {
  return Object.entries(FONTS)
    .flatMap(([family, styles]) => {
      const folder = `${buildFolder}node_modules/@fontsource/${family}/`
      return styles.flatMap((style) => readText(`${folder}${style}.css`).match(/@font-face \{[^}]+\}/g))
        .filter((face) => /-(latin|latin-ext|vietnamese)-\d+-/.test(face) && !/cyrillic|greek/.test(face))
        .map((face) => face.replace(/src: url\(\.\/(files\/[^)]+\.woff2)\)[^;]*;/, (_, file) =>
          `src: url(data:font/woff2;base64,${readFileSync(`${folder}${file}`).toString('base64')}) format('woff2');`))
    })
    .join('\n')
}
