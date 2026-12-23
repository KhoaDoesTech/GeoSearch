/** What to tell the user about a failure: a message in Vietnamese and, when there is one, the reason of the server. */
export interface Problem {
  message: string
  detail?: string
}

/** What a message can tell about a failed request besides its code. */
export interface Facts {
  /** 0 when the server could not be reached. */
  status: number
  /** The query parameter that the server rejected. */
  parameter?: string
  requestId?: string
  /** Seconds, from the header Retry-After. */
  retryAfter?: string
  /** Whether the request carried the admin key. */
  keySent?: boolean
}

/** The names on the page of the query parameters that the server can reject. */
const PARAMETER_LABELS: Record<string, string> = {
  text: 'Câu tìm',
  focus: 'Vị trí',
  cityId: 'Tỉnh, thành',
  limit: 'Số kết quả',
}

/**
 * The one place that puts a failed request into words for the user, by the stable `code` of the Problem Details of the
 * server. The last five codes are the page's own, for failures that come without such a body.
 */
const MESSAGES = {
  INVALID_PARAMETER: ({ parameter }: Facts) =>
    `${parameter ? (PARAMETER_LABELS[parameter] ?? `Tham số ${parameter}`) : 'Một tham số'} không hợp lệ.`,
  INVALID_REQUEST: 'Máy chủ không nhận yêu cầu này.',
  UNSUPPORTED_API_VERSION: 'Trang này và máy chủ khác phiên bản. Hãy cập nhật để hai bên cùng một bản.',
  INVALID_FILE: 'File không đọc được. Hãy dùng file .xlsx, .json, hoặc .csv lưu dạng UTF-8.',
  INVALID_DATA: 'File thiếu cột bắt buộc, không có dòng nào dùng được, hoặc có quá nhiều dòng hay cột.',
  DATA_TOO_LARGE: 'Dữ liệu quá lớn so với bộ nhớ của máy chủ. Hãy chia nhỏ, hoặc chạy trên máy có nhiều RAM hơn.',
  UNAUTHORIZED: ({ keySent }: Facts) =>
    keySent ? 'Khoá quản trị không đúng. Hãy nhập lại.' : 'Cần khoá quản trị để thay đổi dữ liệu.',
  FORBIDDEN: 'Máy chủ không cho phép thay đổi dữ liệu từ địa chỉ web này. Hãy mở trang bằng địa chỉ của máy chủ.',
  NOT_FOUND: 'Máy chủ không có chức năng này. Có thể máy chủ đang chạy bản cũ.',
  METHOD_NOT_ALLOWED: 'Máy chủ không nhận thao tác này. Có thể máy chủ đang chạy bản cũ.',
  NOT_ACCEPTABLE: 'Máy chủ không trả lời theo định dạng mà trang cần.',
  PAYLOAD_TOO_LARGE: 'Dữ liệu gửi lên lớn hơn mức máy chủ nhận.',
  UNSUPPORTED_MEDIA_TYPE: 'Máy chủ không nhận kiểu dữ liệu này.',
  DATASET_READ_ONLY:
    'Địa điểm này đến từ file trên máy chủ, hoặc database chỉ cho đọc. Hãy sửa ở nơi gốc, rồi bấm Đọc lại dữ liệu ở mục Dữ liệu.',
  DELETIONS_NOT_CONFIRMED: 'Database có những địa điểm không nằm trong file này. Thay toàn bộ sẽ xoá chúng.',
  NO_DATA_SOURCE: 'Máy chủ không có thư mục file hay database nào để đọc lại.',
  SOURCE_UNAVAILABLE: 'Máy chủ không đọc được file hoặc database. Dữ liệu cũ vẫn được giữ.',
  TIMEOUT: 'Máy chủ trả lời quá chậm. Hãy thử lại.',
  RATE_LIMITED: ({ retryAfter }: Facts) =>
    `Bạn thao tác nhanh quá mức máy chủ cho phép. ${retryAfter ? `Thử lại sau ${retryAfter} giây.` : 'Đợi một lát rồi thử lại.'}`,
  INTERNAL_ERROR: ({ requestId }: Facts) =>
    requestId ? `Máy chủ gặp lỗi. Mã để báo người quản trị: ${requestId}.` : 'Máy chủ gặp lỗi.',
  NETWORK_ERROR: 'Không kết nối được với máy chủ. Kiểm tra mạng rồi thử lại.',
  SERVER_UNAVAILABLE: 'Máy chủ GeoSearch chưa chạy hoặc đang khởi động lại. Thử lại sau ít phút.',
  FILE_CHANGED: 'File đã bị sửa hoặc chuyển đi từ lúc chọn. Hãy chọn lại file.',
  INVALID_RESPONSE: 'Máy chủ trả về dữ liệu mà trang không đọc được. Có thể máy chủ đang chạy bản cũ.',
  UNEXPECTED_STATUS: ({ status }: Facts) => `Máy chủ trả về lỗi ${status}.`,
} satisfies Record<string, string | ((facts: Facts) => string)>

type ErrorCode = keyof typeof MESSAGES

/** The code of an error whose body has none, as a proxy in front of the server answers. */
const CODES_BY_STATUS: Partial<Record<number, ErrorCode>> = {
  400: 'INVALID_REQUEST',
  401: 'UNAUTHORIZED',
  403: 'FORBIDDEN',
  404: 'NOT_FOUND',
  405: 'METHOD_NOT_ALLOWED',
  406: 'NOT_ACCEPTABLE',
  413: 'PAYLOAD_TOO_LARGE',
  415: 'UNSUPPORTED_MEDIA_TYPE',
  422: 'INVALID_DATA',
  429: 'RATE_LIMITED',
}

/**
 * @param sent the code in the body, when there is one
 * @param answeredByServer whether the server itself answered, and not a proxy in front of it
 */
export function errorCodeOf(sent: string | undefined, status: number, answeredByServer: boolean): ErrorCode {
  if (sent && Object.hasOwn(MESSAGES, sent)) return sent as ErrorCode
  if (status >= 500) return answeredByServer ? 'INTERNAL_ERROR' : 'SERVER_UNAVAILABLE'
  return CODES_BY_STATUS[status] ?? 'UNEXPECTED_STATUS'
}

/** A request that did not succeed, with the message for its code. */
export class ApiError extends Error implements Problem {
  readonly code: ErrorCode
  /** The detail of the Problem Details body, in English. */
  readonly detail: string | undefined

  constructor(code: ErrorCode, facts: Facts, detail?: string) {
    const message = MESSAGES[code]
    super(typeof message === 'function' ? message(facts) : message)
    this.name = 'ApiError'
    this.code = code
    this.detail = detail
  }
}

export const hasCode = (cause: unknown, ...codes: ErrorCode[]) => cause instanceof ApiError && codes.includes(cause.code)

/** Any failure as a problem. What is not an ApiError is a bug of the page. */
export function problemOf(cause: unknown): Problem {
  if (cause instanceof ApiError) return { message: cause.message, detail: cause.detail }
  return { message: 'Trang gặp lỗi không lường trước.', detail: String(cause) }
}
