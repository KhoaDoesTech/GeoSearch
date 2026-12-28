import { isDamaged, type DatasetMode } from '../../shared/api/dataset'
import { hasCode, problemOf, type Problem } from '../../shared/api/errors'
import type { DatasetChange, DatasetStatus } from '../../shared/api/types'
import type { SentFile } from '../../shared/api/upload'
import { formatFileSize, formatNumber } from '../../shared/lib/format'

export const MODES: { mode: DatasetMode; label: string; description: string }[] = [
  {
    mode: 'merge',
    label: 'Thêm và cập nhật',
    description: 'Thêm địa điểm mới. Địa điểm có cùng mã (Id) thì được thay bằng dòng trong file.',
  },
  {
    mode: 'replace',
    label: 'Thay toàn bộ',
    description: 'Xoá các địa điểm đã nạp hoặc thêm trước đây, chỉ giữ những dòng trong file.',
  },
]

const tooLarge = (file: SentFile, maxBytes: number) =>
  `${file.name} lớn hơn bộ nhớ của máy chủ${Number.isFinite(maxBytes) ? ` (${formatFileSize(maxBytes)})` : ''}.`

/** A reason not to send a file at all, or null. */
export function rejection(file: File, maxBytes: number): string | null {
  if (!/\.(xlsx|csv|json)$/i.test(file.name)) {
    return `Không dùng được ${file.name}. Hãy chọn file .xlsx, .csv hoặc .json.`
  }
  if (file.size === 0) return `${file.name} là file trống.`
  return file.size > maxBytes ? tooLarge(file, maxBytes) : null
}

function explainColumnTwice(reason: string): string | null {
  const twice = reason.match(/^There is more than one column named (.+)$/)
  return twice && `Có hai cột cùng tên ${twice[1]}. Hãy đổi tên hoặc bỏ một cột.`
}

/** Why the content of a file cannot be used, from the reason of the server, or null when that is a new one. */
function explainData(reason: string): string | null {
  const columns = reason.match(/^The columns Id, Name and Point are required.*The columns found are: (.+)$/)
  if (columns) return `File thiếu cột Id, Name hoặc Point. Các cột đọc được: ${columns[1] === 'none' ? 'không có' : columns[1]}.`
  const rows = reason.match(/^No row can be used\. Row (\d+): (.+)$/)
  if (rows) return `Không có dòng nào dùng được. Dòng ${rows[1]}: ${explainSkipped(rows[2])}`
  if (reason === 'There are no rows') return 'File chỉ có tên cột, chưa có dòng dữ liệu nào.'
  const twice = explainColumnTwice(reason)
  if (twice) return twice
  const quote = reason.match(/^Row (\d+) has (?:text after a closing quote|a value whose quote is never closed)/)
  return quote && `Dòng ${quote[1]} có dấu ngoặc kép chưa đúng. Ô chứa dấu " cần đặt trong ngoặc kép và viết "" thay cho ".`
}

const OTHER_SERVER =
  'Một GeoSearch khác đang dùng chung thư mục dữ liệu, nên chưa thay đổi gì. Hãy tắt bản kia rồi khởi động lại máy chủ này.'

/** Why a file could not be loaded. A size names the limit, in the words of the check before sending. */
export function describeUploadFailure(cause: unknown, file: SentFile, maxBytes: number): Problem {
  const { message, detail } = problemOf(cause)
  if (hasCode(cause, 'PAYLOAD_TOO_LARGE')) return { message: tooLarge(file, maxBytes), detail }
  if (hasCode(cause, 'TIMEOUT')) {
    return {
      message: `Máy chủ chưa trả lời. Dữ liệu có thể đã được nạp, hãy xem lại số địa điểm trước khi thử lại.`,
    }
  }
  if (hasCode(cause, 'INVALID_REQUEST')) {
    return { message: `Chưa nạp được ${file.name}. Nội dung file không đúng cú pháp.`, detail }
  }
  if (hasCode(cause, 'SOURCE_UNAVAILABLE') && /second GeoSearch/.test(detail ?? '')) return { message: OTHER_SERVER, detail }
  const reason = hasCode(cause, 'INVALID_DATA', 'INVALID_FILE') && detail ? explainData(detail) : null
  return { message: `Chưa nạp được ${file.name}. ${reason ?? message}`, detail }
}

/** Why a file was not loaded that was sent by a page which is closed now. Only that page had the file. */
export function describeResumedFailure(cause: unknown, file: SentFile): Problem {
  if (hasCode(cause, 'NETWORK_ERROR')) {
    return { message: `Việc nạp ${file.name} bị ngắt giữa chừng. Hãy nạp lại file, địa điểm đã có sẽ không bị trùng.` }
  }
  const problem = describeUploadFailure(cause, file, Infinity)
  if (!hasCode(cause, 'UNAUTHORIZED', 'DELETIONS_NOT_CONFIRMED')) return problem
  return { message: `${problem.message} Hãy chọn lại file để tiếp tục.` }
}

export function describeSaveFailure(cause: unknown): Problem {
  const { message, detail } = problemOf(cause)
  if (hasCode(cause, 'SOURCE_UNAVAILABLE') && /second GeoSearch/.test(detail ?? '')) return { message: OTHER_SERVER, detail }
  if (!hasCode(cause, 'INVALID_DATA') || !detail) return { message, detail }
  return { message: `Chưa lưu được địa điểm này. ${explainPlace(detail)}`.trim(), detail }
}

function explainPlace(reason: string): string {
  if (/^Id .+ is not a number/.test(reason)) return 'Mã (Id) phải là số, vì cột id trong database là cột số.'
  const missing = reason.match(/^The table .+ has no column (.+)\. Add them/)
  if (missing) return `Bảng trong database không có cột ${missing[1]}.`
  const row = reason.match(/^No row can be used\. Row \d+: (.+)$/)
  if (row) return explainSkipped(row[1])
  return explainColumnTwice(reason) ?? ''
}

/** What a change did, in one sentence. What did not happen is left out. */
export function describeChange({ places, added, replaced, removed }: DatasetChange): string {
  const counts = [
    ['thêm', added],
    ['cập nhật', replaced],
    ['xoá', removed],
  ] as const
  const done = counts.filter(([, count]) => count > 0).map(([what, count]) => `${what} ${formatNumber(count)}`)
  const total = `${formatNumber(places)} địa điểm`
  return done.length ? `Đã ${done.join(', ')}. Hiện có ${total}.` : `Dữ liệu không có gì thay đổi, vẫn là ${total}.`
}

/** What is left after all places were removed. Those of the files on the server cannot be removed from here. */
export function describeCleared({ places, removed }: DatasetChange): string {
  const done = removed > 0 ? `Đã xoá ${formatNumber(removed)} địa điểm. ` : ''
  return places === 0
    ? `${done}Không còn dữ liệu riêng nào.`
    : `${done}Còn ${formatNumber(places)} địa điểm lấy từ file trên máy chủ. Để bỏ chúng, chuyển file ra khỏi thư mục import rồi bấm Đọc lại dữ liệu.`
}

/** The reasons of the server for a skipped row, which can follow the name of the file. */
const SKIP_REASONS: [reason: RegExp, text: string][] = [
  [/Id is empty$/, 'Thiếu mã (Id).'],
  [/Name is empty$/, 'Thiếu tên (Name).'],
  [/Name is longer than/, 'Tên (Name) dài quá 500 ký tự.'],
  [/Lat must be a number/, 'Vĩ độ (Lat) hoặc kinh độ (Lng) không phải là số hợp lệ.'],
  [/Point is not "lat,lng"/, 'Toạ độ (Point) chưa đúng dạng vĩ độ,kinh độ. Ví dụ 10.7731,106.7031.'],
  [/more values than there are columns/, 'Dòng có nhiều ô hơn số cột. Ô có dấu phẩy hoặc chấm phẩy cần đặt trong ngoặc kép.'],
]

/** A reason in plain words, or as the server said it when it is a new one. */
export function explainSkipped(reason: string): string {
  for (const [pattern, text] of SKIP_REASONS) {
    const match = reason.match(pattern)
    if (match) return `${reason.slice(0, match.index)}${text}`
  }
  return reason
}

/** What it means that the server could not read places, from its reason. */
export function describeReadProblem({ places, sync_error: reason }: DatasetStatus): string {
  if (isDamaged(reason)) return 'Dữ liệu lưu trên máy chủ bị hỏng, một phần hoặc tất cả không tìm được. Hãy nạp lại file.'
  return `Lần đọc gần nhất không thành công.${places > 0 ? ' Dữ liệu cũ vẫn dùng được.' : ''}`
}

/** Where the server reads places from, besides the changes that are made here. */
export function describeSource({ storage, files }: DatasetStatus): string {
  return [files.length > 0 && 'thư mục file', storage === 'database' && 'database'].filter(Boolean).join(' và ')
}
