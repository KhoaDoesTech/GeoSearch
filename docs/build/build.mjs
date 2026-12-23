// Builds docs/GeoSearch-Documentation.pdf when its sources changed: npm run build, npm run build -- --force
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { openBrowser } from './lib/browser.mjs'
import { buildDocument } from './lib/document.mjs'
import { readSourceHash } from './lib/pdf.mjs'
import { outputFolder, readSources } from './lib/sources.mjs'

const document = readSources()
const path = `${outputFolder}${document.file}`
const current = existsSync(path) && (await readSourceHash(readFileSync(path))) === document.hash
if (current && !process.argv.includes('--force')) {
  console.log(`${document.file}: up to date`)
} else {
  const browser = await openBrowser()
  try {
    const { bytes, pages, problems } = await buildDocument(browser, document)
    writeFileSync(path, bytes)
    console.log(`${document.file}: ${pages} pages, ${Math.round(bytes.length / 1024)} KB`)
    for (const problem of problems) console.warn(`  ${problem}`)
  } finally {
    await browser.close()
  }
}
