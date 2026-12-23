// Finishes the printed PDF: letterhead and information about the document.
import { readFileSync } from 'node:fs'
import { PDFArray, PDFDict, PDFDocument, PDFHexString, PDFName, PDFNumber, PDFOperator, PDFString } from 'pdf-lib'
import { buildFolder } from './sources.mjs'

const MM = 72 / 25.4
const SOURCE = PDFName.of('GeoSearchSource')
const name = (text) => PDFName.of(text)

/** Where each heading is: its page, from 1, and how much of the page is above it, from 0 to 1. `ids` has all in order. */
export async function readPositions(bytes, ids) {
  const pdf = await PDFDocument.load(bytes, { updateMetadata: false })
  const pages = pdf.getPages()
  const positions = {}
  bookmarks(pdf).forEach((bookmark, index) => {
    const target = bookmark.lookup(name('Dest'), PDFArray)
    const page = pages.findIndex(({ ref }) => ref === target.get(0))
    const top = pages[page].getHeight() - 26 * MM
    const bottom = 35 * MM
    positions[ids[index]] = { page: page + 1, used: (top - target.lookup(3, PDFNumber).asNumber()) / (top - bottom) }
  })
  return positions
}

/** The bookmarks beside the pages, one for each heading, in the order of the document. */
function bookmarks(pdf) {
  const found = []
  const visit = (reference) => {
    for (let next = reference; next; next = pdf.context.lookup(next, PDFDict).get(name('Next'))) {
      const bookmark = pdf.context.lookup(next, PDFDict)
      found.push(bookmark)
      visit(bookmark.get(name('First')))
    }
  }
  visit(pdf.catalog.lookup(name('Outlines'), PDFDict).get(name('First')))
  return found
}

/** `titles` are the texts of all headings in their order, for the bookmarks beside the pages. */
export async function finish(bytes, document, titles) {
  const pdf = await PDFDocument.load(bytes, { updateMetadata: false })
  nameBookmarks(pdf, titles)
  await drawLetterhead(pdf)

  const date = new Date(`${document.date}T00:00:00Z`)
  pdf.setTitle(`GeoSearch ${document.title}`, { showInWindowTitleBar: true })
  pdf.setSubject(document.subtitle)
  pdf.setAuthor('VIETMAP')
  pdf.setKeywords([`Document version ${document.version}`, `GeoSearch ${document.values.version}`])
  pdf.setCreator('GeoSearch docs/build')
  // The date of the document, so that building it again gives the same file.
  pdf.setCreationDate(date)
  pdf.setModificationDate(date)
  pdf.catalog.set(name('PageMode'), name('UseOutlines'))
  information(pdf).set(SOURCE, PDFString.of(document.hash))
  return { bytes: await pdf.save(), pages: pdf.getPageCount() }
}

/** The hash of the source that a PDF was made of. */
export async function readSourceHash(bytes) {
  const pdf = await PDFDocument.load(bytes, { updateMetadata: false })
  return information(pdf).lookupMaybe(SOURCE, PDFString)?.asString()
}

/** Fonts that are not ours: a character is missing in them and the PDF would differ on every computer. */
export async function findForeignFonts(bytes) {
  const pdf = await PDFDocument.load(bytes, { updateMetadata: false })
  const fonts = pdf.context.enumerateIndirectObjects()
    .filter(([, object]) => object instanceof PDFDict && object.get(name('Type')) === name('FontDescriptor'))
    .map(([, object]) => object.lookup(name('FontName'), PDFName).decodeText())
  return [...new Set(fonts)].filter((font) => !/BeVietnamPro|JetBrainsMono/.test(font))
}

const information = (pdf) => pdf.context.lookup(pdf.context.trailerInfo.Info, PDFDict)

/** The browser joins number and text of a heading and sometimes writes them twice. The chapters are closed at first. */
function nameBookmarks(pdf, titles) {
  const all = bookmarks(pdf)
  if (all.length !== titles.length) throw new Error(`The PDF has ${all.length} bookmarks for ${titles.length} headings`)
  all.forEach((bookmark, index) => {
    bookmark.set(name('Title'), PDFHexString.fromText(titles[index]))
    const inside = bookmark.lookupMaybe(name('Count'), PDFNumber)
    if (inside) bookmark.set(name('Count'), PDFNumber.of(-Math.abs(inside.asNumber())))
  })
  const outlines = pdf.catalog.lookup(name('Outlines'), PDFDict)
  outlines.set(name('Count'), PDFNumber.of(all.filter((bookmark) => bookmark.lookup(name('Parent')) === outlines).length))
}

/** Both images are cut to the text width of the page, x is where their content starts in the full image. */
async function drawLetterhead(pdf) {
  const header = await pdf.embedPng(readFileSync(`${buildFolder}assets/letterhead-header.png`))
  const footer = await pdf.embedPng(readFileSync(`${buildFolder}assets/letterhead-footer.png`))
  const width = 196 * MM
  for (const page of pdf.getPages()) {
    const x = (page.getWidth() - width) / 2
    // Decoration, which screen readers skip.
    page.pushOperators(PDFOperator.of('BMC', [name('Artifact')]))
    const headerHeight = (width * header.height) / header.width
    page.drawImage(header, { x, y: page.getHeight() - headerHeight, width, height: headerHeight })
    page.drawImage(footer, { x, y: 0, width, height: (width * footer.height) / footer.width })
    page.pushOperators(PDFOperator.of('EMC'))
  }
}
