import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react'
import { matches } from '../lib/text'
import { Icon, type IconName } from './Icon'
import { Popover } from './Popover'

export interface DropdownOption<T> {
  value: T
  label: string
  /** What the choice means, below its name. */
  hint?: string
}

interface ListProps<T> {
  /** What is chosen. */
  title: string
  options: DropdownOption<T>[]
  value: T
  /** Shows a field to find an option in a long list, with this text in it. */
  searchLabel?: string
}

interface Props<T> extends ListProps<T> {
  icon?: IconName
  /** Whether the choice is another one than at the start. */
  active?: boolean
  disabled?: boolean
  onChoose: (value: T) => void
}

/** One choice out of a list, which looks and works the same in every browser. */
export function Dropdown<T extends string | number>({ icon, active, disabled, onChoose, ...list }: Props<T>) {
  const { title, options, value } = list
  const label = options.find((option) => option.value === value)?.label ?? title
  return (
    <Popover icon={icon} label={label} title={title} active={active} disabled={disabled} kind="listbox">
      {(close) => (
        <OptionList
          {...list}
          onChoose={(chosen) => {
            close()
            if (chosen !== value) onChoose(chosen)
          }}
        />
      )}
    </Popover>
  )
}

/** The focus stays in the field or on the list, and the arrow keys move the highlighted option. */
function OptionList<T extends string | number>({
  title,
  options,
  value,
  searchLabel,
  onChoose,
}: ListProps<T> & Pick<Props<T>, 'onChoose'>) {
  const [typed, setTyped] = useState('')
  const [current, setCurrent] = useState(() => options.findIndex((option) => option.value === value))
  const list = useRef<HTMLUListElement>(null)
  const id = useId()
  const found = options.filter(({ label }) => matches(label, typed))
  const currentId = found[current] && `${id}-${current}`

  // With a finger the focus would open the keyboard over the list.
  useEffect(() => {
    if (!searchLabel) list.current?.focus()
  }, [searchLabel])

  useEffect(() => {
    if (currentId) document.getElementById(currentId)?.scrollIntoView({ block: 'nearest' })
  }, [currentId])

  function onKeyDown(event: KeyboardEvent) {
    if (event.nativeEvent.isComposing) return
    const last = found.length - 1
    const steps: Record<string, number> = {
      ArrowDown: Math.min(current + 1, last),
      ArrowUp: Math.max(current - 1, 0),
      PageDown: last,
      PageUp: 0,
    }
    if (event.key in steps) {
      event.preventDefault()
      setCurrent(steps[event.key])
    } else if (event.key === 'Enter' && found[current]) {
      event.preventDefault()
      onChoose(found[current].value)
    }
  }

  return (
    <div className="options" onKeyDown={onKeyDown}>
      {searchLabel && (
        <input
          className="input"
          role="combobox"
          aria-label={searchLabel}
          aria-expanded="true"
          aria-controls={id}
          aria-activedescendant={currentId}
          placeholder={searchLabel}
          autoComplete="off"
          autoFocus={matchMedia('(pointer: fine)').matches}
          value={typed}
          onChange={(event) => {
            setTyped(event.target.value)
            setCurrent(0)
          }}
        />
      )}
      <ul
        ref={list}
        id={id}
        role="listbox"
        aria-label={title}
        tabIndex={searchLabel ? -1 : 0}
        aria-activedescendant={searchLabel ? undefined : currentId}
      >
        {found.map(({ value: option, label, hint }, i) => (
          <li
            key={option}
            id={`${id}-${i}`}
            role="option"
            aria-selected={option === value}
            className={i === current ? 'current' : undefined}
            onPointerMove={() => i !== current && setCurrent(i)}
            onClick={() => onChoose(option)}
          >
            <span>
              {label}
              {hint && <small>{hint}</small>}
            </span>
            {option === value && <Icon name="check" />}
          </li>
        ))}
      </ul>
      {found.length === 0 && <p className="hint">Không có mục nào khớp.</p>}
    </div>
  )
}
