import type { Problem } from '../../shared/api/errors'
import type { SearchOptions } from '../../shared/api/search'
import type { DatasetStatus, Place, PlaceResponse } from '../../shared/api/types'

/** What an older server says for a missing key, which a newer one tells with /api/v1/info. */
const VIETMAP_NOT_SET_UP = 'VietMap is not configured on the server.'

/** The reasons of the server why VietMap did not answer. */
const VIETMAP_PROBLEMS: [reason: RegExp, message: string][] = [
  [/cannot reach/i, 'Chưa kết nối được với VietMap.'],
  [/rejected the api key/i, 'VietMap không nhận khoá của máy chủ. Nhờ người quản trị kiểm tra lại khoá VietMap.'],
  [/quota|blocked/i, 'Khoá VietMap đã hết lượt dùng, hoặc chưa được bật dịch vụ tìm kiếm.'],
  [/too many requests/i, 'VietMap đang nhận quá nhiều yêu cầu. Thử lại sau vài phút.'],
]

/**
 * Whether results of VietMap can be expected.
 *
 * @param enabled what the server tells, undefined when it does not
 */
export const usesVietmap = (enabled: boolean | undefined, response: PlaceResponse | undefined) =>
  enabled ?? response?.vietmap_error !== VIETMAP_NOT_SET_UP

/** @param own whether the list has the user's own places instead */
export function vietmapProblem(reason: string, own: boolean): Problem {
  const [, message = 'VietMap chưa trả lời được.'] = VIETMAP_PROBLEMS.find(([pattern]) => pattern.test(reason)) ?? []
  return { message: own ? `${message} Danh sách chỉ có dữ liệu riêng.` : message, detail: reason }
}

/** Whether there are no places yet and none on their way, so that the user has to add some. */
export const needsData = (status: DatasetStatus | null) =>
  status !== null && status.places === 0 && !status.sync_error && !(status.has_source && !status.synced_at)

/** What to know about the user's own data before reading the results, empty when nothing. */
export function datasetNote(status: DatasetStatus | null): string {
  if (!status) return ''
  const { places, sync_error: syncError } = status
  if (syncError) {
    return places === 0
      ? 'Máy chủ chưa đọc được dữ liệu riêng, nên không tìm trong đó được.'
      : 'Máy chủ chưa đọc được dữ liệu mới. Kết quả đang lấy từ dữ liệu cũ.'
  }
  if (places > 0) return ''
  return needsData(status)
    ? 'Chưa có địa điểm nào của riêng bạn. Mở mục Dữ liệu để thêm.'
    : 'Máy chủ đang đọc dữ liệu riêng. Hãy tìm lại sau giây lát.'
}

/** Nothing says that these are outside of the wanted province, so the server keeps them with a lower score. */
export const hasPlacesWithoutProvince = (results: Place[], { province }: SearchOptions) =>
  province !== '' && results.some((place) => place.source === 'dataset' && place.boundaries.length === 0)
