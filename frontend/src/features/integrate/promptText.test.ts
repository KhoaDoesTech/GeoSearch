import { expect, it } from 'vitest'
import { withServer } from './promptText'

it('fills in the address of the server', () => {
  const filled = withServer('https://geo.example.com/')
  expect(filled).toContain('`https://geo.example.com`')
  expect(filled).not.toContain('<BASE_URL')
})
