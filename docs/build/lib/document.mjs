// Lays out the document: which headings start a new page, and on which page each of them is.
import { fillPageNumbers, findOverflow, measureHeights, openPage, print, startOnNewPage } from './browser.mjs'
import { FRONT, renderPage } from './html.mjs'
import { renderMarkdown } from './markdown.mjs'
import { findForeignFonts, finish, readPositions } from './pdf.mjs'

// What belongs to a heading is not divided when it fits on one page: then it starts on a new one, unless that left more
// than 40% of the page above empty. What is longer than a page starts on a new one when little room is left.
const USED_PAGE = 0.6
const FILLED_PAGE = 0.72
const LOWEST_HEADING = 0.93

export async function buildDocument(browser, document) {
  const content = renderMarkdown(document)
  const page = await openPage(browser, renderPage(document, content))
  try {
    const problems = [...content.problems, ...(await findOverflow(page)).map((text) => `too wide: ${text}`)]
    const positions = await layOut(page, content.headings)
    for (const { id } of content.headings) {
      if (positions[id].used > LOWEST_HEADING) problems.push(`the heading "${id}" is at the end of a page`)
    }
    await fillPageNumbers(page, Object.fromEntries(Object.entries(positions).map(([id, position]) => [id, position.page])))
    const printed = await print(page)
    problems.push(...(await findForeignFonts(printed)).map((font) => `characters that our fonts lack, taken from ${font}`))
    return { ...(await finish(printed, document, [...FRONT, ...content.headings].map(({ title }) => title))), problems }
  } finally {
    await page.close()
  }
}

/**
 * Each new page moves the headings after it, so those of a chapter are decided one after the other. A chapter starts on a
 * page of its own and does not depend on the one before, which allows one step in every chapter at a time.
 */
async function layOut(page, headings) {
  const heights = await measureHeights(page)
  const ids = [...FRONT.map(({ id }) => id), ...headings.map(({ id }) => id)]
  let chapters = Object.values(Object.groupBy(headings.filter(({ depth }) => depth > 1), ({ chapter }) => chapter))
  for (;;) {
    const positions = await readPositions(await print(page), ids)
    const needsNewPage = ({ id }) => {
      const { used } = positions[id]
      const height = heights[id]
      return used + height > 1 && used >= (height <= 1 ? USED_PAGE : FILLED_PAGE)
    }
    const moved = []
    chapters = chapters.map((rest) => {
      const next = rest.findIndex(needsNewPage)
      if (next < 0) return []
      moved.push(rest[next].id)
      return rest.slice(next + 1)
    })
    if (!moved.length) return positions
    for (const id of moved) await startOnNewPage(page, id)
  }
}
