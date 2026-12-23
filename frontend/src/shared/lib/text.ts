/** Lower-cases and removes accents and apostrophes, like the server does. */
export function fold(text: string): string {
  return text
    .normalize('NFD')
    .replace(/[\p{Mn}'\u2018\u2019\u02BC]/gu, '')
    .replace(/đ/gi, 'd')
    .toLowerCase()
}

/** Whether a name has the typed text, also without accents, or starts with it as initials: "hcm" for Hồ Chí Minh. */
export function matches(name: string, typed: string): boolean {
  const wanted = fold(typed.trim())
  const words = fold(name)
  return words.includes(wanted) || words.replace(/(\p{L})\p{L}*\s*/gu, '$1').startsWith(wanted)
}

/** @param whole all texts of the place together, when the text is only a part of them */
export type Highlighter = (text: string, whole?: string) => { part: string; marked: boolean }[]

const WORDS = /([\p{L}\p{N}]+(?:['\u2018\u2019\u02BC][\p{L}\p{N}]+)*)/u

/**
 * Returns a function that splits a text so that joining the parts gives it back. A part is marked when it is a word of
 * the query. The last word may be unfinished, so when the place does not have it, the words that start with it are
 * marked. The query is only read once, however many texts are split.
 */
export function highlighterFor(query: string): Highlighter {
  const typed: string[] = fold(query).match(/[\p{L}\p{N}]+/gu) ?? []
  const last = typed.at(-1)
  return (text, whole = text) => {
    const parts = text.normalize('NFC').split(WORDS)
    const words = parts.map(fold)
    const unfinished = last !== undefined && !fold(whole).split(WORDS).includes(last)
    return parts.map((part, i) => ({
      part,
      marked: typed.includes(words[i]) || (unfinished && words[i].startsWith(last)),
    }))
  }
}
