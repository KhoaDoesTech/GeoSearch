// Colours the code blocks. lib/style.css has the colours.
import highlighter from 'highlight.js/lib/core'
import http from 'highlight.js/lib/languages/http'
import ini from 'highlight.js/lib/languages/ini'
import json from 'highlight.js/lib/languages/json'
import powershell from 'highlight.js/lib/languages/powershell'
import sql from 'highlight.js/lib/languages/pgsql'
import xml from 'highlight.js/lib/languages/xml'
import yaml from 'highlight.js/lib/languages/yaml'

for (const [name, language] of Object.entries({ http, ini, json, powershell, sql, xml, yaml })) {
  highlighter.registerLanguage(name, language)
}

/** Commands as people type them: the program, its options and its texts. The usual definitions only know a few programs. */
const COMMENT = { scope: 'comment', begin: /(?<!\S)(?:#|rem ).*$/ }
const TEXT = [{ scope: 'string', begin: '"', end: '"' }, { scope: 'string', begin: "'", end: "'" }]
highlighter.registerLanguage('bash', () => ({
  aliases: ['bat'],
  contains: [
    COMMENT,
    ...TEXT,
    { scope: 'attr', begin: /(?<!\S)[A-Z_]+(?==)/ },
    { scope: 'variable', begin: /\$\w+/ },
    { scope: 'option', begin: /(?<=\s)--?[A-Za-z][\w-]*/ },
    { scope: 'command', begin: /^(?:sh )?(?:\.[/\\])?[\w./\\:-]+(?=\s|$)/ },
  ],
}))

/** A command after "$ " and what it prints. */
highlighter.registerLanguage('console', () => ({
  contains: [
    { scope: 'command', begin: /^\$ .*$/ },
    { scope: 'good', begin: /^OK\b/ },
    { scope: 'doubt', begin: /^WARNING\b|^ +Row \d+:/ },
    { scope: 'bad', begin: /^PROBLEM\b/ },
  ],
}))

export const isLanguage = (language) => language === 'text' || Boolean(highlighter.getLanguage(language))

/** Returns the HTML of each line. A colour that goes over several lines begins again in each of them. */
export function highlightedLines(text, language, escapeHtml) {
  if (language === 'text') return text.split('\n').map(escapeHtml)
  const open = []
  return highlighter.highlight(text, { language }).value.split('\n').map((line) => {
    const start = open.join('')
    for (const [tag] of line.matchAll(/<span[^>]*>|<\/span>/g)) {
      if (tag === '</span>') open.pop()
      else open.push(tag)
    }
    return start + line + '</span>'.repeat(open.length)
  })
}
