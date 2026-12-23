import { Dropdown } from '../../shared/ui/Dropdown'
import { Icon } from '../../shared/ui/Icon'
import { Segmented } from '../../shared/ui/Segmented'
import { LocationFilter } from './LocationFilter'
import {
  DEFAULT_OPTIONS,
  DISPLAY_TYPES,
  isFiltered,
  LIMIT_CHOICES,
  NO_FILTERS,
  orderChange,
  ORDERS,
  orderOf,
  PROVINCE_CHOICES,
  SOURCES,
} from './options'
import type { Search } from './useSearch'

interface Props {
  search: Search
  /** Without VietMap there is only one source, so nothing to choose or to put first. */
  vietmap: boolean
}

/** What narrows the results and how they are shown. Every choice is one press away and works at once. */
export function FilterBar({ search: { options, choose }, vietmap }: Props) {
  const { source, province, focus, displayType, limit } = options
  const order = orderOf(options)
  return (
    <div className="filter-bar" role="group" aria-label="Lọc kết quả">
      <div className="filter-group">
        {vietmap && (
          <Segmented legend="Nguồn" choices={SOURCES} value={source} onChoose={(next) => choose({ source: next })} />
        )}
        <Dropdown
          title="Tỉnh, thành"
          searchLabel="Gõ tên tỉnh, thành"
          options={PROVINCE_CHOICES}
          value={province}
          active={province !== ''}
          onChoose={(next) => choose({ province: next })}
        />
        <LocationFilter focus={focus} onChoose={(next) => choose({ focus: next })} />
      </div>
      <div className="filter-group">
        {vietmap && (
          <Dropdown
            title="Thứ tự"
            options={ORDERS}
            value={order.value}
            active={order !== ORDERS[0] && source === ''}
            // With a single source there is nothing to put first.
            disabled={source !== ''}
            onChoose={(next) => choose(orderChange(next))}
          />
        )}
        <Dropdown
          title="Cách ghi địa chỉ"
          options={DISPLAY_TYPES}
          value={displayType}
          active={displayType !== DEFAULT_OPTIONS.displayType}
          onChoose={(next) => choose({ displayType: next })}
        />
        <Dropdown
          title="Số kết quả tối đa"
          options={LIMIT_CHOICES}
          value={limit}
          onChoose={(next) => choose({ limit: next })}
        />
        {/* Always there, so that the other buttons keep their place when a filter is chosen. */}
        <button
          type="button"
          className="button plain"
          // Not disabled, which would lose the focus.
          aria-disabled={!isFiltered(options)}
          onClick={() => isFiltered(options) && choose(NO_FILTERS)}
        >
          <Icon name="close" />
          Bỏ lọc
        </button>
      </div>
    </div>
  )
}
