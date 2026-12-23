import { expect, it } from 'vitest'
import prompt from './prompt.md?raw'
import { withServer } from './promptText'

/** Empty when only frontend/ was copied, as for the image. */
const [original] = Object.values(
  import.meta.glob<string>('../../../../docs/prompts/integrate-geosearch.md', {
    query: '?raw',
    import: 'default',
    eager: true,
  }),
)

const lines = (text: string) => text.replaceAll('\r\n', '\n')

it.skipIf(original === undefined)('is the prompt of the documents', () => {
  expect(lines(prompt)).toBe(lines(original))
})

it('fills in the address of the server', () => {
  const filled = withServer('https://geo.example.com/')
  expect(filled).toContain('`https://geo.example.com`')
  expect(filled).not.toContain('<BASE_URL')
})
