import { expect, it } from 'vitest'
import { DEFAULT_OPTIONS } from '../../features/search/options'
import { autocompletePath, parametersOf } from './search'

it('sends only what was chosen', () => {
  expect(parametersOf('kho', DEFAULT_OPTIONS)).toEqual({ text: 'kho', display_type: '3', limit: '20' })
})

it('sends a province as one of today', () => {
  expect(parametersOf('kho', { ...DEFAULT_OPTIONS, province: '11' })).toMatchObject({ cityId: '11', admin_new: 'true' })
})

it('puts no source first when there is only one', () => {
  const ordered = { ...DEFAULT_OPTIONS, priority: 'dataset', priorityMode: 'tie' } as const
  expect(parametersOf('kho', ordered)).toMatchObject({ priority: 'dataset', priority_mode: 'tie' })
  expect(parametersOf('kho', { ...ordered, source: 'dataset' })).not.toHaveProperty('priority')
})

it('encodes the text', () => {
  expect(autocompletePath('A&B "phố"', DEFAULT_OPTIONS)).toBe(
    '/api/v1/autocomplete?text=A%26B+%22ph%E1%BB%91%22&display_type=3&limit=20',
  )
})
