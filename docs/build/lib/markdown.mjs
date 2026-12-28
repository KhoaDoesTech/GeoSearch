// Turns the Markdown of the chapters into HTML. docs/README.md describes the syntax.
import { Marked } from 'marked'
import { highlightedLines, isLanguage } from './highlight.mjs'

const CALLOUTS = { NOTE: 'Note', TIP: 'Tip', IMPORTANT: 'Important', WARNING: 'Warning' }
const SHORT_CODE_LINES = 30
/** Code up to this length stays on one line. */
const SHORT_CODE = 34
const SHORT_TABLE_ROWS = 6
/** A name such as places-10000.csv, which a browser would break after the hyphen. Not the "<wbr>" around it. */
const HYPHENATED = /[\w.]+(?:-[\w.]+)+/g

export const escapeHtml = (text) =>
  text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;')

/** Returns the HTML, the headings and the problems, such as links that lead nowhere. */
export function renderMarkdown({ chapters }) {
  const headings = []
  const links = []
  const problems = []
  const anchors = new Set()
  let chapter
  const numbers = [0, 0, 0]
  let figures = 0
  let columns = null

  const renderer = {
    heading({ tokens, depth }) {
      const html = this.parser.parseInline(tokens)
      const title = plainText(html)
      // A chapter is found by the name of its file, everything in it by that name and the anchor of GitHub.
      const id = depth === 1 ? chapter.name : uniqueAnchor(`${chapter.name}--${anchorOf(title)}`, anchors)
      let number = ''
      if (depth <= numbers.length) {
        numbers[depth - 1]++
        numbers.fill(0, depth)
        number = numbers.slice(0, depth).join('.')
      }
      headings.push({ depth, id, number, html, title: [number, title].filter(Boolean).join('  '), chapter: chapter.name })
      const label = number && `<span class="number">${number}</span>`
      return `<h${depth} id="${id}">${label}<span>${html}</span></h${depth}>\n`
    },

    blockquote({ tokens, text }) {
      const [, kind] = text.match(/^\[!(\w+)\]/) ?? []
      if (!CALLOUTS[kind]) return `<blockquote>${this.parser.parse(tokens)}</blockquote>\n`
      const body = this.parser.parse(tokens).replace(`[!${kind}]`, '').replace(/<p>\s*<\/p>/, '')
      return `<aside class="callout ${kind.toLowerCase()}"><strong>${CALLOUTS[kind]}</strong><div>${body}</div></aside>\n`
    },

    code({ text, lang }) {
      const [, language, title] = (lang ?? '').match(/^(\S*)(?:\s+title="([^"]+)")?/)
      if (!isLanguage(language)) problems.push(`${chapter.name}.md: "${language}" is no language of lib/highlight.mjs`)
      if (!title) problems.push(`${chapter.name}.md: the code "${text.slice(0, 40)}" has no title`)
      const lines = isLanguage(language) ? highlightedLines(text, language, escapeHtml) : [escapeHtml(text)]
      // Only the text between the tags may break.
      const html = lines
        .map((line) => `<div>${line.split(/(<[^>]+>)/).map((part) => (part.startsWith('<') ? part : breakable(part))).join('') || '<br>'}</div>`)
        .join('')
      const caption = title ? `<figcaption>${escapeHtml(title)}</figcaption>` : ''
      const size = lines.length <= SHORT_CODE_LINES ? 'short' : 'long'
      return `<figure class="code ${size}">${caption}<pre>${html}</pre></figure>\n`
    },

    codespan({ text }) {
      if (text.length <= SHORT_CODE) return `<code class="word">${escapeHtml(text)}</code>`
      return `<code>${breakable(escapeHtml(text)).replace(HYPHENATED, '<span class="word">$&</span>')}</code>`
    },

    table({ header, rows, align }) {
      const widths = columns
      columns = null
      if (widths && widths.length !== header.length) problems.push(`"cols" does not fit the table "${header[0].text}"`)
      const cell = (tag, { tokens }, index) => {
        const style = align[index] ? ` style="text-align: ${align[index]}"` : ''
        return `<${tag}${style}>${this.parser.parseInline(tokens)}</${tag}>`
      }
      const row = (tag, cells) => `<tr>${cells.map((each, index) => cell(tag, each, index)).join('')}</tr>`
      const named = header.some(({ text }) => text)
      const head = named ? `<thead>${row('th', header)}</thead>` : ''
      const group = widths ? `<colgroup>${widths.map((width) => `<col style="width: ${width}%">`).join('')}</colgroup>` : ''
      const classes = [widths && 'fixed', !named && 'facts', rows.length <= SHORT_TABLE_ROWS && 'short'].filter(Boolean).join(' ')
      return `<table class="${classes}">${group}${head}<tbody>${rows.map((cells) => row('td', cells)).join('')}</tbody></table>\n`
    },

    image({ href, text }) {
      const image = chapter.images.find(({ path }) => path === href)
      if (!image?.content) {
        problems.push(`the image ${href} is missing`)
        return ''
      }
      const picture = href.endsWith('.png')
        ? `<img src="${image.content}" alt="${escapeHtml(text)}">`
        : image.content.replace(/<\?xml[^>]*\?>/, '').replace('<svg', `<svg role="img" aria-label="${escapeHtml(text)}"`)
      return `<figure class="image">${picture}<figcaption>Figure ${++figures}. ${escapeHtml(text)}</figcaption></figure>`
    },

    // An image alone in a paragraph is a figure, which cannot be inside <p>.
    paragraph({ tokens }) {
      const html = this.parser.parseInline(tokens)
      return html.startsWith('<figure') ? `${html}\n` : `<p>${html}</p>\n`
    },

    link({ href, tokens }) {
      const html = this.parser.parseInline(tokens)
      if (/^(https?|mailto):/.test(href)) return `<a href="${escapeHtml(href)}">${html}</a>`
      const [, name, anchor] = href.match(/^(?:([\w-]+)\.md)?(?:#(.+))?$/) ?? []
      if (!name && !anchor) {
        problems.push(`the link ${href} is neither a web address nor a heading`)
        return html
      }
      const target = [name ?? chapter.name, anchor].filter(Boolean).join('--')
      links.push({ target, href, from: chapter.name })
      return `<a href="#${target}">${html}</a>`
    },

    html({ text }) {
      const [, command, value] = text.match(/^<!--\s*(\w+)(?::\s*(.*?))?\s*-->\s*$/) ?? []
      if (command === 'pagebreak') return '<div class="pagebreak"></div>\n'
      if (command === 'cols') {
        columns = value.split(/\s+/).map(Number)
        return ''
      }
      return text.startsWith('<!--') ? '' : text
    },

    text(token) {
      const html = token.tokens ? this.parser.parseInline(token.tokens) : token.escaped ? token.text : escapeHtml(token.text)
      return html.replaceAll('☐', '<span class="checkbox" role="img" aria-label="empty check box"></span>')
    },
  }

  const marked = new Marked({ renderer })
  const html = chapters
    .map((each) => {
      chapter = each
      return marked.parse(each.body)
    })
    .join('')
  const targets = new Set(headings.map(({ id }) => id))
  for (const { target, href, from } of links) {
    if (!targets.has(target)) problems.push(`${from}.md: the link ${href} leads nowhere`)
  }
  problems.push(...findLonelyParts(headings))
  return { html, headings, problems }
}

/** Long names and addresses may break after a separator, never in the middle of a word. */
function breakable(html) {
  return html.replace(/([/?,]|&amp;|:\/\/)(?=[\w$<%.])/g, '$1<wbr>')
}

const plainText = (html) =>
  html.replace(/<[^>]+>/g, '').replaceAll('&lt;', '<').replaceAll('&gt;', '>').replaceAll('&quot;', '"')
    .replaceAll('&#39;', "'").replaceAll('&amp;', '&')

/** The same anchors as GitHub, so that links also work there. */
const anchorOf = (title) => title.toLowerCase().replace(/[^\p{L}\p{N}\s_-]/gu, '').trim().replace(/\s/g, '-')

function uniqueAnchor(base, anchors) {
  let anchor = base
  for (let count = 1; anchors.has(anchor); count++) anchor = `${base}-${count}`
  anchors.add(anchor)
  return anchor
}

/** A section that is divided has at least two parts: 2.8.1 without 2.8.2 divides nothing. */
function findLonelyParts(headings) {
  const parts = Object.groupBy(headings.filter(({ depth }) => depth > 1 && depth <= 3), ({ number }) => number.replace(/\.\d+$/, ''))
  return Object.values(parts)
    .filter(({ length }) => length === 1)
    .map(([{ number, title }]) => `${title} is the only part of its section, ${number.replace(/\.\d+$/, '')}`)
}
