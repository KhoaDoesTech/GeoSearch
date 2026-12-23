// Fails when the document has a problem or its PDF was not built from the current sources: npm run check
import { existsSync, readFileSync } from 'node:fs'
import { openBrowser } from './lib/browser.mjs'
import { buildDocument } from './lib/document.mjs'
import { readSourceHash } from './lib/pdf.mjs'
import { outputFolder, readSources } from './lib/sources.mjs'

const MAX_BYTES = 4 * 1024 * 1024
const document = readSources()

const browser = await openBrowser()
try {
  const { problems } = await buildDocument(browser, document)
  problems.push(...(await checkFile(document)))
  console.log(`${document.file}: ${problems.length ? '' : 'ok'}`)
  for (const problem of problems) console.error(`  ${problem}`)
  process.exitCode = problems.length ? 1 : 0
} finally {
  await browser.close()
}

async function checkFile({ file, hash }) {
  const path = `${outputFolder}${file}`
  if (!existsSync(path)) return [`${file} is missing, run npm run build`]
  const bytes = readFileSync(path)
  const problems = []
  if ((await readSourceHash(bytes)) !== hash) problems.push(`${file} is older than its sources, run npm run build`)
  if (bytes.length > MAX_BYTES) problems.push(`${file} is larger than 4 MB`)
  return problems
}
