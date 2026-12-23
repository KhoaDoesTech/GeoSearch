import { describe, expect, it } from 'vitest'
import { ApiError, errorCodeOf, hasCode, problemOf } from './errors'

describe('errorCodeOf', () => {
  it('trusts a code that the page knows', () => expect(errorCodeOf('DATASET_READ_ONLY', 409, true)).toBe('DATASET_READ_ONLY'))

  it.each([
    ['SOMETHING_NEW', 429, true, 'RATE_LIMITED'],
    ['toString', 400, true, 'INVALID_REQUEST'],
    [undefined, 413, false, 'PAYLOAD_TOO_LARGE'],
    [undefined, 500, true, 'INTERNAL_ERROR'],
    [undefined, 502, false, 'SERVER_UNAVAILABLE'],
    [undefined, 418, true, 'UNEXPECTED_STATUS'],
  ])('reads code %s with status %d', (sent, status, answered, code) =>
    expect(errorCodeOf(sent, status, answered)).toBe(code),
  )
})

describe('the message of an error', () => {
  const messageOf = (...parameters: ConstructorParameters<typeof ApiError>) => new ApiError(...parameters).message

  it('names the field that was rejected', () => {
    expect(messageOf('INVALID_PARAMETER', { status: 400, parameter: 'focus' })).toBe('Vị trí không hợp lệ.')
    expect(messageOf('INVALID_PARAMETER', { status: 400, parameter: 'other' })).toBe('Tham số other không hợp lệ.')
  })

  it('tells how long to wait only when the server did', () => {
    expect(messageOf('RATE_LIMITED', { status: 429, retryAfter: '12' })).toContain('Thử lại sau 12 giây.')
    expect(messageOf('RATE_LIMITED', { status: 429 })).toContain('Đợi một lát')
  })

  it('tells a wrong admin key from a missing one', () => {
    expect(messageOf('UNAUTHORIZED', { status: 401, keySent: true })).toContain('không đúng')
    expect(messageOf('UNAUTHORIZED', { status: 401 })).toContain('Cần khoá quản trị')
  })
})

describe('problemOf', () => {
  it('keeps the reason of the server', () => {
    const cause = new ApiError('INVALID_FILE', { status: 422 }, 'Not a workbook')
    expect(problemOf(cause).detail).toBe('Not a workbook')
    expect(hasCode(cause, 'INVALID_DATA', 'INVALID_FILE')).toBe(true)
  })

  it('has a message for a bug of the page', () => {
    expect(problemOf(new TypeError('x')).message).toBe('Trang gặp lỗi không lường trước.')
  })
})
