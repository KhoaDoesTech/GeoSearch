import { expect, it } from 'vitest'
import { isOpenToOthers } from './OpenServerNote'

it('warns only when others can change the data', () => {
  expect(isOpenToOthers({ admin_key_required: false }, '192.168.1.5')).toBe(true)
  expect(isOpenToOthers({ admin_key_required: false }, 'localhost')).toBe(false)
  expect(isOpenToOthers({ admin_key_required: true }, '192.168.1.5')).toBe(false)
  expect(isOpenToOthers({}, '192.168.1.5')).toBe(false)
})
