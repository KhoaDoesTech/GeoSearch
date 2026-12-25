// Reads the chapters of docs/src and everything the PDF is made of.
import { createHash } from 'node:crypto'
import { existsSync, readFileSync, readdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import * as yaml from 'js-yaml'

const build = new URL('../', import.meta.url)
export const sourceFolder = fileURLToPath(new URL('../src/', build))
export const outputFolder = fileURLToPath(new URL('../', build))
export const buildFolder = fileURLToPath(build)

// Git may change the line endings, which must not make a PDF look outdated.
export const readText = (path) => readFileSync(path, 'utf8').replaceAll('\r\n', '\n')

/** The document: what docs/src/document.yml says about it, and its chapters in order. */
export function readSources() {
  const values = readValues()
  const text = readText(`${sourceFolder}document.yml`)
  // Everything as text, so that the version 1.0 does not become the number 1.
  const document = yaml.load(text, { schema: yaml.FAILSAFE_SCHEMA })
  const files = readdirSync(sourceFolder).filter((name) => name.endsWith('.md')).map((name) => name.slice(0, -3))
  const missing = document.chapters.filter((name) => !files.includes(name))
  const unlisted = files.filter((name) => !document.chapters.includes(name))
  if (missing.length || unlisted.length) throw new Error(`document.yml and the files differ: ${[...missing, ...unlisted].join(', ')}`)
  const chapters = document.chapters.map((name) => readChapter(name, values))
  return { ...document, chapters, values, hash: hashOf(text, chapters, values) }
}

function readValues() {
  const pom = readText(`${outputFolder}../backend/pom.xml`)
  const [, version] = pom.match(/<revision>([^<]+?)(?:-SNAPSHOT)?<\/revision>/)
  return { version, ...JSON.parse(readText(`${sourceFolder}values.json`)) }
}

function readChapter(name, values) {
  const text = readText(`${sourceFolder}${name}.md`)
  const images = [...text.matchAll(/!\[[^\]]*\]\(([^)\s]+)/g)].map(([, path]) => readImage(path))
  return { name, body: fillValues(text, values, name), images }
}

/** An SVG file is read as text and a PNG file as a data address, because the page has no folder to load it from. */
function readImage(path) {
  const file = `${sourceFolder}${path}`
  if (!existsSync(file)) return { path, content: null }
  const content = path.endsWith('.png') ? `data:image/png;base64,${readFileSync(file).toString('base64')}` : readText(file)
  return { path, content }
}

function fillValues(text, values, name) {
  return text.replace(/\{\{(\w+)\}\}/g, (_, key) => {
    if (!(key in values)) throw new Error(`${name}.md: there is no value "${key}" in values.json`)
    return values[key]
  })
}

/** Everything that changes the PDF: the generator, its libraries, the letterhead, the texts and the images. */
function hashOf(text, chapters, values) {
  const files = ['lib/browser.mjs', 'lib/document.mjs', 'lib/html.mjs', 'lib/markdown.mjs', 'lib/pdf.mjs', 'lib/style.css', 'package-lock.json']
  return hash(
    ...files.map((file) => readText(`${buildFolder}${file}`)),
    ...['header', 'footer'].map((part) => readFileSync(`${buildFolder}assets/letterhead-${part}.png`)),
    text,
    values.version,
    values.support,
    values.repository,
    ...chapters.flatMap(({ body, images }) => [body, ...images.map(({ content }) => content ?? '')]),
  )
}

function hash(...parts) {
  const sum = createHash('sha256')
  for (const part of parts) sum.update(part).update('\0')
  return sum.digest('hex')
}
