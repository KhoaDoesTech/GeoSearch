import { describe, expect, it } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import {
  describeChange,
  describeCleared,
  describeResumedFailure,
  describeSaveFailure,
  describeUploadFailure,
  explainSkipped,
  rejection,
} from './messages'

const MAX = 1024
const file = new File(['x'], 'kho.csv')

describe('rejection', () => {
  it('takes the three kinds of file', () => {
    for (const name of ['a.xlsx', 'a.CSV', 'a.json']) expect(rejection(new File(['x'], name), MAX)).toBeNull()
  })

  it('says why another file cannot be used', () => {
    expect(rejection(new File(['x'], 'anh.png'), MAX)).toMatch(/Hãy chọn file/)
    expect(rejection(new File([], 'a.csv'), MAX)).toBe('a.csv là file trống.')
    expect(rejection(new File(['x'.repeat(MAX + 1)], 'a.csv'), MAX)).toMatch(/lớn hơn bộ nhớ của máy chủ \(1 KB\)/)
  })
})

describe('describeSaveFailure', () => {
  it.each([
    ['Id CH-001 is not a number, as the id column of places needs', /Mã \(Id\) phải là số/],
    ['The table places has no column Phone, Fax. Add them, or a column payload of type jsonb', /không có cột Phone, Fax\.$/],
    ['There is more than one column named phone', /Có hai cột cùng tên phone\./],
    ['No row can be used. Row 1: Name is empty', /Thiếu tên \(Name\)\.$/],
    ['Something new', /^Chưa lưu được địa điểm này\.$/],
  ])('explains "%s" without speaking of a file', (reason, message) => {
    const problem = describeSaveFailure(new ApiError('INVALID_DATA', { status: 422 }, reason))
    expect(problem.message).toMatch(message)
    expect(problem.message).not.toMatch(/[Ff]ile/)
    expect(problem.detail).toBe(reason)
  })
})

describe('describeUploadFailure', () => {
  const failure = (code: 'INVALID_DATA' | 'INVALID_FILE' | 'INVALID_REQUEST' | 'TIMEOUT' | 'PAYLOAD_TOO_LARGE', detail?: string) =>
    describeUploadFailure(new ApiError(code, { status: 422 }, detail), file, MAX).message

  it.each([
    ['The columns Id, Name and Point are required. The columns found are: a, b', /Các cột đọc được: a, b\.$/],
    ['No row can be used. Row 2: Name is empty', /Dòng 2: Thiếu tên \(Name\)\.$/],
    ['There are no rows', /chưa có dòng dữ liệu nào\.$/],
    ['There is more than one column named Id', /Có hai cột cùng tên Id\./],
    ['Something new', /^Chưa nạp được kho\.csv\. File thiếu cột bắt buộc/],
  ])('explains "%s"', (detail, message) => expect(failure('INVALID_DATA', detail)).toMatch(message))

  it('names the row with a wrong quote', () => {
    expect(failure('INVALID_FILE', 'Row 7 has text after a closing quote. Write a quote')).toMatch(/Dòng 7 có dấu ngoặc kép/)
    expect(failure('INVALID_FILE', 'The CSV file is not UTF-8')).toMatch(/File không đọc được/)
  })

  it('does not claim that nothing happened after a timeout', () => {
    expect(failure('TIMEOUT')).toMatch(/có thể đã được nạp/)
  })

  it('says that the content is broken', () => {
    expect(failure('INVALID_REQUEST', 'Unexpected end')).toMatch(/không đúng cú pháp/)
  })

  it('names the limit', () => expect(failure('PAYLOAD_TOO_LARGE')).toMatch(/lớn hơn bộ nhớ của máy chủ \(1 KB\)/))
})

describe('describeResumedFailure', () => {
  const failure = (...[code, detail]: [ConstructorParameters<typeof ApiError>[0], string?]) =>
    describeResumedFailure(new ApiError(code, { status: 0 }, detail), file).message

  it('names the file and says to choose it again', () => {
    expect(failure('NETWORK_ERROR')).toMatch(/^Việc nạp kho\.csv bị ngắt giữa chừng\. Hãy nạp lại file/)
    expect(failure('UNAUTHORIZED')).toBe(
      'Chưa nạp được kho.csv. Cần khoá quản trị để thay đổi dữ liệu. Hãy chọn lại file để tiếp tục.',
    )
    expect(failure('DELETIONS_NOT_CONFIRMED')).toMatch(/kho\.csv.*Hãy chọn lại file để tiếp tục\.$/)
  })

  it('explains the content like any other upload', () => {
    expect(failure('INVALID_DATA', 'There are no rows')).toMatch(/chưa có dòng dữ liệu nào\.$/)
  })
})

describe('describeChange', () => {
  const change = { places: 1200, added: 0, replaced: 0, removed: 0, skipped: 0, skipped_rows: [] }

  it('leaves out what did not happen', () => {
    expect(describeChange({ ...change, added: 1000, removed: 2 })).toBe('Đã thêm 1.000, xoá 2. Hiện có 1.200 địa điểm.')
  })

  it('says when nothing changed', () => expect(describeChange(change)).toMatch(/không có gì thay đổi/))
})

describe('describeCleared', () => {
  const change = { places: 0, added: 0, replaced: 0, removed: 1200, skipped: 0, skipped_rows: [] }

  it('says that nothing is left', () => {
    expect(describeCleared(change)).toBe('Đã xoá 1.200 địa điểm. Không còn dữ liệu riêng nào.')
  })

  it('says how to get rid of the files on the server', () => {
    expect(describeCleared({ ...change, places: 3, removed: 0 })).toMatch(/^Còn 3 địa điểm lấy từ file .*thư mục import/)
  })
})

describe('explainSkipped', () => {
  it.each([
    ['Id is empty', 'Thiếu mã (Id).'],
    ['kho.xlsx: Name is empty', 'kho.xlsx: Thiếu tên (Name).'],
    ['Name is longer than 500 characters', 'Tên (Name) dài quá 500 ký tự.'],
    ['A new reason', 'A new reason'],
  ])('"%s"', (reason, text) => expect(explainSkipped(reason)).toBe(text))
})
