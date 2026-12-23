import type { DisplayType, SearchOptions } from '../../shared/api/search'
import type { Source } from '../../shared/api/types'
import { SOURCE_LABELS } from '../../shared/lib/place'
import type { DropdownOption } from '../../shared/ui/Dropdown'
import type { Choice } from '../../shared/ui/Segmented'
import { PROVINCES } from './provinces'

/** The steps of the limit. The last one is the most that the server allows. */
export const LIMITS = [10, 20, 50, 100]

export const DEFAULT_OPTIONS: SearchOptions = {
  focus: '',
  province: '',
  source: '',
  priority: '',
  priorityMode: 'top',
  displayType: '3',
  limit: 20,
}

export const SOURCES: Choice<Source | ''>[] = [
  { value: '', label: 'Tất cả' },
  { value: 'dataset', label: SOURCE_LABELS.dataset },
  { value: 'vietmap', label: SOURCE_LABELS.vietmap },
]

interface Order extends DropdownOption<string>, Pick<SearchOptions, 'priority' | 'priorityMode'> {}

/** The parameters priority and priority_mode as one choice. */
export const ORDERS: Order[] = [
  { value: 'match', priority: '', priorityMode: 'top', label: 'Khớp nhất trước', hint: 'Không ưu tiên nguồn nào' },
  {
    value: 'dataset',
    priority: 'dataset',
    priorityMode: 'top',
    label: 'Dữ liệu riêng trước',
    hint: 'Nơi của bạn luôn đứng trên VietMap',
  },
  {
    value: 'dataset-tie',
    priority: 'dataset',
    priorityMode: 'tie',
    label: 'Ngang nhau thì dữ liệu riêng',
    hint: 'Chỉ ưu tiên nơi của bạn khi khớp ngang nhau',
  },
  {
    value: 'vietmap',
    priority: 'vietmap',
    priorityMode: 'top',
    label: 'VietMap trước',
    hint: 'Nơi của VietMap luôn đứng trên',
  },
  {
    value: 'vietmap-tie',
    priority: 'vietmap',
    priorityMode: 'tie',
    label: 'Ngang nhau thì VietMap',
    hint: 'Chỉ ưu tiên VietMap khi khớp ngang nhau',
  },
]

export const orderOf = ({ priority, priorityMode }: SearchOptions): Order =>
  ORDERS.find((order) => order.priority === priority && order.priorityMode === priorityMode) ?? ORDERS[0]

export function orderChange(value: string): Pick<SearchOptions, 'priority' | 'priorityMode'> {
  const { priority, priorityMode } = ORDERS.find((order) => order.value === value)!
  return { priority, priorityMode }
}

/** The values of display_type, with what an address looks like. VietMap has no 4. */
export const DISPLAY_TYPES: DropdownOption<DisplayType>[] = [
  { value: '3', label: 'Địa chỉ gốc', hint: 'Như trong dữ liệu của bạn, VietMap theo câu tìm' },
  { value: '1', label: 'Địa chỉ mới', hint: '1 Lê Lợi, Phường Sài Gòn, Thành phố Hồ Chí Minh' },
  { value: '2', label: 'Địa chỉ cũ', hint: '1 Lê Lợi, Phường Bến Nghé, Quận 1, Thành phố Hồ Chí Minh' },
  { value: '5', label: 'Mới, kèm cũ', hint: 'Địa chỉ mới, bên dưới là địa chỉ trước 01/07/2025' },
  { value: '6', label: 'Cũ, kèm mới', hint: 'Địa chỉ cũ, bên dưới là địa chỉ từ 01/07/2025' },
]

export const PROVINCE_CHOICES: DropdownOption<string>[] = [
  { value: '', label: 'Cả nước' },
  ...PROVINCES.map(([value, label]) => ({ value, label })),
]

export const LIMIT_CHOICES: DropdownOption<number>[] = LIMITS.map((value) => ({ value, label: `${value} kết quả` }))

/** What the button to take the filters back resets. The way results are shown is not a filter. */
export const NO_FILTERS = { source: '', province: '', focus: '' } satisfies Partial<SearchOptions>

export const isFiltered = ({ source, province, focus }: SearchOptions) => Boolean(source || province || focus)
