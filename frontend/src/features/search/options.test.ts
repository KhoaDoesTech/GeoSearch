import { expect, it } from 'vitest'
import {
  DEFAULT_OPTIONS,
  DISPLAY_TYPES,
  isFiltered,
  LIMIT_CHOICES,
  NO_FILTERS,
  ORDERS,
  orderChange,
  orderOf,
  PROVINCE_CHOICES,
} from './options'

it('finds the order that the options stand for', () => {
  expect(orderOf(DEFAULT_OPTIONS)).toBe(ORDERS[0])
  expect(orderOf({ ...DEFAULT_OPTIONS, priority: 'dataset', priorityMode: 'tie' }).value).toBe('dataset-tie')
  for (const order of ORDERS) expect(orderOf({ ...DEFAULT_OPTIONS, ...orderChange(order.value) })).toBe(order)
})

it('offers every choice under a value of its own', () => {
  for (const choices of [ORDERS, DISPLAY_TYPES, PROVINCE_CHOICES, LIMIT_CHOICES]) {
    expect(new Set(choices.map(({ value }) => value)).size).toBe(choices.length)
  }
})

it('has the choices of the start in every list', () => {
  expect(DISPLAY_TYPES.some(({ value }) => value === DEFAULT_OPTIONS.displayType)).toBe(true)
  expect(PROVINCE_CHOICES.some(({ value }) => value === DEFAULT_OPTIONS.province)).toBe(true)
  expect(LIMIT_CHOICES.some(({ value }) => value === DEFAULT_OPTIONS.limit)).toBe(true)
})

it('has no filter after taking all back', () => {
  const filtered = { ...DEFAULT_OPTIONS, focus: '10,106', limit: 50 }
  expect(isFiltered(filtered)).toBe(true)
  expect(isFiltered({ ...filtered, ...NO_FILTERS })).toBe(false)
})
