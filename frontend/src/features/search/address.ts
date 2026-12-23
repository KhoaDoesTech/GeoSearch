import type { Boundary, Place } from '../../shared/api/types'

const DISTRICT = 1

/** The addresses of a place with what each is. Both the new and the old one only when the search asked for them. */
export function addressLines({ address, data_old: old, data_new: current }: Place): { label: string; address: string }[] {
  const lines = old
    ? [
        { label: 'Địa chỉ mới', address },
        { label: 'Địa chỉ cũ', address: old.address },
      ]
    : current
      ? [
          { label: 'Địa chỉ mới', address: current.address },
          { label: 'Địa chỉ cũ', address },
        ]
      : [{ label: 'Địa chỉ', address }]
  return lines.filter((line) => line.address)
}

const names = (boundaries: Boundary[]) => boundaries.map(({ full_name: name }) => name).join(', ')

/**
 * Which administrative units the address names, in plain words.
 *
 * @param both whether the search asked for the new and the old address
 */
export function areaNote({ boundaries, data_old: old, data_new: current }: Place, both: boolean): string {
  if (boundaries.length === 0) return 'Địa chỉ không ghi rõ phường, xã hay tỉnh, thành.'
  if (old || current) {
    return 'Từ 01/07/2025 không còn cấp quận, huyện, nhiều phường, xã và tỉnh được sáp nhập. Hai địa chỉ trên là cùng một nơi.'
  }
  const units = names(boundaries)
  if (both) return `${units}. Chưa tra được địa chỉ còn lại của nơi này.`
  return boundaries.some(({ type }) => type === DISTRICT)
    ? `${units}. Đây là cách ghi trước 01/07/2025, khi còn cấp quận, huyện.`
    : `${units}.`
}
