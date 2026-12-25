// Prints the pages with the Chrome or Edge of this computer.
import { existsSync } from 'node:fs'
import puppeteer from 'puppeteer-core'

const PLACES = {
  win32: ['ProgramFiles', 'ProgramFiles(x86)', 'LocalAppData'].flatMap((folder) =>
    ['Google/Chrome/Application/chrome.exe', 'Microsoft/Edge/Application/msedge.exe'].map((path) => `${process.env[folder]}/${path}`)),
  darwin: ['Google Chrome', 'Microsoft Edge', 'Chromium'].map((name) => `/Applications/${name}.app/Contents/MacOS/${name}`),
  linux: ['google-chrome', 'google-chrome-stable', 'chromium', 'chromium-browser', 'microsoft-edge'].map((name) => `/usr/bin/${name}`),
}

export function openBrowser() {
  const executablePath = process.env.CHROME_PATH || PLACES[process.platform]?.find(existsSync)
  if (!executablePath) throw new Error('Chrome or Edge was not found. Set CHROME_PATH to its program file.')
  // CI runners and containers often do not allow the sandbox. Only our own pages are opened.
  return puppeteer.launch({ executablePath, args: process.env.CI ? ['--no-sandbox'] : [] })
}

export async function openPage(browser, html) {
  const page = await browser.newPage()
  await page.emulateMediaType('print')
  // The width between the margins of lib/style.css, so that measuring sees the same lines as the print.
  await page.setViewport({ width: 658, height: 900 })
  await page.setContent(html, { waitUntil: 'load' })
  await page.evaluate(() => document.fonts.ready.then(() => undefined))
  return page
}

/**
 * The height of what belongs to each heading, up to the next one, as a part of a page. After a few lines the next heading
 * counts too, so that an introduction stays with what it introduces.
 */
export const measureHeights = (page) =>
  page.evaluate(() => {
    const INTRODUCTION = 0.15
    const PAGE = ((297 - 26 - 35) / 25.4) * 96
    const headings = [...document.querySelectorAll('main :is(h1, h2, h3)')]
    const end = document.querySelector('main').getBoundingClientRect().bottom
    const tops = [...headings.map((heading) => heading.getBoundingClientRect().top), end, end]
    return Object.fromEntries(headings.map(({ id, tagName }, index) => {
      const height = (tops[index + 1] - tops[index]) / PAGE
      const introduces = height < INTRODUCTION && headings[index + 1]?.tagName > tagName
      return [id, introduces ? (tops[index + 2] - tops[index]) / PAGE : height]
    }))
  })

export const print = (page) => page.pdf({ preferCSSPageSize: true, printBackground: true, tagged: true, outline: true })

/** Takes the heading directly above along, which would otherwise be alone at the end of the page. */
export const startOnNewPage = (page, id) =>
  page.evaluate((target) => {
    const heading = document.getElementById(target)
    const above = heading.previousElementSibling
    const first = above?.matches('h2') ? above : heading
    first.classList.add('newpage')
  }, id)

export const fillPageNumbers = (page, numbers) =>
  page.evaluate((pages) => {
    for (const each of document.querySelectorAll('[data-target]')) each.textContent = pages[each.dataset.target]
  }, numbers)

/** Texts that are wider than their place. */
export const findOverflow = (page) =>
  page.evaluate(() => {
    const found = []
    const right = document.body.getBoundingClientRect().right
    const range = document.createRange()
    for (const element of document.querySelectorAll('td, th, pre, p, li, figcaption, h1, h2, h3, h4, table, .callout')) {
      range.selectNodeContents(element)
      const limit = Math.min(element.getBoundingClientRect().right, right)
      if (range.getBoundingClientRect().right > limit + 1 || element.scrollWidth > element.clientWidth + 1) {
        found.push(element.textContent.trim().slice(0, 80))
      }
    }
    for (const svg of document.querySelectorAll('svg')) {
      const area = svg.getBoundingClientRect()
      for (const text of svg.querySelectorAll('text')) {
        const box = text.getBoundingClientRect()
        if (box.left < area.left || box.right > area.right || box.top < area.top || box.bottom > area.bottom) {
          found.push(`${text.textContent} (image)`)
        }
      }
    }
    return found
  })
