import { useId, useState } from 'react'
import type { DropdownOption } from '../../shared/ui/Dropdown'
import { Icon } from '../../shared/ui/Icon'
import { Segmented } from '../../shared/ui/Segmented'
import { Sheet } from '../../shared/ui/Sheet'
import { LocationForm } from './LocationFilter'
import {
  DEFAULT_OPTIONS,
  DISPLAY_TYPES,
  isFiltered,
  LIMIT_CHOICES,
  NO_FILTERS,
  orderChange,
  orderOf,
  ORDERS,
  PROVINCE_CHOICES,
  SOURCES,
} from './options'
import type { Search } from './useSearch'

interface Props {
  search: Search
  vietmap: boolean
}

/** The filters of a phone: the source is one press away, everything else is in a sheet behind one button. */
export function FilterSheet({ search: { options, choose }, vietmap }: Props) {
  const [open, setOpen] = useState(false)
  const { source, province, focus, displayType, limit } = options
  const order = orderOf(options)
  const ordered = vietmap && source === ''
  const set = [province, focus, ordered && order !== ORDERS[0], displayType !== DEFAULT_OPTIONS.displayType]
  const count = set.filter(Boolean).length
  const close = () => setOpen(false)

  return (
    <div className="filter-bar" role="group" aria-label="Lọc kết quả">
      {vietmap && (
        <Segmented legend="Nguồn" choices={SOURCES} value={source} onChoose={(next) => choose({ source: next })} />
      )}
      <button
        type="button"
        className={count > 0 ? 'button active' : 'button'}
        aria-haspopup="dialog"
        aria-label={count > 0 ? `Lọc, đang dùng ${count}` : 'Lọc'}
        onClick={() => setOpen(true)}
      >
        {/* As wide as the icon, so that nothing moves with the first filter. */}
        {count > 0 ? <strong className="filter-count">{count}</strong> : <Icon name="sliders" />}
        <span>Lọc</span>
      </button>
      {open && (
        <Sheet
          title="Lọc và cách hiện"
          onClose={close}
          footer={
            <>
              {isFiltered(options) && (
                <button type="button" className="button" onClick={() => choose(NO_FILTERS)}>
                  Bỏ lọc
                </button>
              )}
              <button type="button" className="button primary" onClick={close}>
                Xem kết quả
              </button>
            </>
          }
        >
          <Select
            label="Tỉnh, thành"
            options={PROVINCE_CHOICES}
            value={province}
            onChoose={(next) => choose({ province: next })}
          />
          <section aria-label="Gần vị trí">
            <h3>Gần vị trí</h3>
            <LocationForm key={focus} focus={focus} onChoose={(next) => choose({ focus: next })} />
          </section>
          {/* With a single source there is nothing to put first. */}
          {ordered && (
            <Select label="Thứ tự" options={ORDERS} value={order.value} onChoose={(next) => choose(orderChange(next))} />
          )}
          <Select
            label="Cách ghi địa chỉ"
            options={DISPLAY_TYPES}
            value={displayType}
            onChoose={(next) => choose({ displayType: next })}
          />
          <Select
            label="Số kết quả tối đa"
            options={LIMIT_CHOICES}
            value={limit}
            onChoose={(next) => choose({ limit: next })}
          />
        </Sheet>
      )}
    </div>
  )
}

interface SelectProps<T> {
  label: string
  options: DropdownOption<T>[]
  value: T
  onChoose: (value: T) => void
}

/** The list of the phone itself, which is easier to use there than any other. */
function Select<T extends string | number>({ label, options, value, onChoose }: SelectProps<T>) {
  const id = useId()
  const hint = options.find((option) => option.value === value)?.hint
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <select
        id={id}
        className="input"
        value={value}
        aria-describedby={hint && `${id}-hint`}
        onChange={(event) => onChoose(options[event.target.selectedIndex].value)}
      >
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
      {hint && (
        <p id={`${id}-hint`} className="hint">
          {hint}
        </p>
      )}
    </div>
  )
}
