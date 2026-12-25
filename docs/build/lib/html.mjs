// The page that the browser prints: title page, contents and the text of the document.
import { readFileSync } from 'node:fs'
import { buildFolder, readText } from './sources.mjs'
import { escapeHtml } from './markdown.mjs'

const FONTS = { 'be-vietnam-pro': ['400', '400-italic', '500', '600', '700'], 'jetbrains-mono': ['400', '600'] }

/** What comes before the first chapter and has a bookmark. */
export const FRONT = [{ id: 'contents', title: 'Contents' }]

export function renderPage(document, { html, headings }) {
  const running = JSON.stringify(`GeoSearch ${document.values.version}  ·  ${document.title}`)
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
${contentsPage(headings)}
<main>
${html}
</main>
</body>
</html>`
}

function titlePage(document) {
  const facts = [
    ['Version', `GeoSearch ${document.values.version}`],
    ['Date', document.date],
    ['For', document.audience],
    ['License', 'Apache License 2.0'],
    ['Source code', document.values.repository],
    ['Publisher', 'VIETMAP Application Joint Stock Company'],
    ['Contact', document.values.support],
  ]
  return `<section class="cover">
<header>
<p class="product">GeoSearch</p>
<p class="title">${escapeHtml(document.title)}</p>
<p class="subtitle">${escapeHtml(document.subtitle)}</p>
</header>
<div>
<p class="label">About this document</p>
<table class="facts control"><tbody>${facts.map(([name, value]) => `<tr><th scope="row">${name}</th><td>${escapeHtml(value)}</td></tr>`).join('')}</tbody></table>
</div>
</section>`
}

function contentsPage(headings) {
  const entries = headings
    .filter(({ depth }) => depth <= 2)
    .map(({ depth, id, number, html }) => `<li class="level${depth}"><a href="#${id}"><span class="number">${number}</span><span class="name">${html}</span><span class="dots"></span><span class="page" data-target="${id}"></span></a></li>`)
  return `<nav class="front contents">
<h1 id="contents">${FRONT[0].title}</h1>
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
