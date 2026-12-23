import { memo, useEffect, useId, useMemo, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import type { SearchOptions } from '../../shared/api/search'
import type { Place } from '../../shared/api/types'
import { formatDistance } from '../../shared/lib/format'
import { titleOf } from '../../shared/lib/place'
import { highlighterFor } from '../../shared/lib/text'
import { Highlight } from '../../shared/ui/Highlight'
import { Icon } from '../../shared/ui/Icon'
import { SourceMark } from '../../shared/ui/SourceMark'
import { useSuggestions } from './useSuggestions'

/** The server rejects longer queries. */
const MAX_QUERY_LENGTH = 200

interface Props {
  /** The text of the search that is shown. */
  searched: string
  options: SearchOptions
  /** @param place the suggestion that was chosen, to be selected in the results */
  onSubmit: (text: string, place?: Place) => void
  /** Whether the submitted search is still running. */
  busy: boolean
}

/** The search field with its suggestions. It keeps the typed text itself, so that typing does not redraw the results. */
export const SearchBox = memo(function SearchBox({ searched, options, onSubmit, busy }: Props) {
  const [text, setText] = useState(searched)
  // What to suggest for. Empty after a submit or when the field loses the focus, so that the list stays closed.
  const [typed, setTyped] = useState('')
  const [open, setOpen] = useState(false)
  const { items, active, text: suggestedFor, waiting, setActive } = useSuggestions(typed, options)
  const input = useRef<HTMLInputElement>(null)
  const listId = useId()
  const optionId = (index: number) => `${listId}-${index}`
  const expanded = open && typed.trim() !== '' && suggestedFor !== ''
  const highlighter = useMemo(() => highlighterFor(text), [text])

  // A search can also start elsewhere, for example with an example.
  useEffect(() => setText(searched), [searched])

  // The chosen suggestion can be outside of the part of the list that is visible.
  useEffect(() => {
    if (active >= 0) document.getElementById(`${listId}-${active}`)?.scrollIntoView({ block: 'nearest' })
  }, [active, listId])

  function close() {
    setTyped('')
    setOpen(false)
  }

  function submit(value: string, place?: Place) {
    close()
    setText(value)
    onSubmit(value, place)
  }

  function choose(place: Place) {
    // Cut where the server would, without leaving half of a character that takes two code units.
    const value = (place.display || titleOf(place)).slice(0, MAX_QUERY_LENGTH)
    submit(value.replace(/[\uD800-\uDBFF]$/, ''), place)
  }

  function onFormSubmit(event: FormEvent) {
    event.preventDefault()
    if (text.trim()) submit(text)
    else input.current?.focus()
  }

  function onKeyDown(event: KeyboardEvent) {
    // While Vietnamese input is being composed, these keys belong to the input method.
    if (event.nativeEvent.isComposing) return
    if (event.key === 'Escape' && expanded) {
      event.preventDefault()
      setOpen(false)
      setActive(-1)
    } else if (event.key === 'Enter' && expanded && active >= 0) {
      event.preventDefault()
      choose(items[active])
    } else if ((event.key === 'ArrowDown' || event.key === 'ArrowUp') && items.length > 0) {
      event.preventDefault()
      setOpen(true)
      // -1 is the field itself, so the cycle has one extra step.
      const size = items.length + 1
      const step = event.key === 'ArrowDown' ? 1 : -1
      setActive(((active + 1 + step + size) % size) - 1)
    }
  }

  return (
    <form className="search-box" role="search" onSubmit={onFormSubmit} onBlur={close}>
      <div className="search-field">
        {waiting || busy ? <span className="spinner" aria-hidden="true" /> : <Icon name="search" />}
        <input
          ref={input}
          type="text"
          role="combobox"
          aria-label="Tìm tên hoặc địa chỉ"
          aria-expanded={expanded}
          aria-controls={expanded ? listId : undefined}
          aria-autocomplete="list"
          aria-activedescendant={expanded && active >= 0 ? optionId(active) : undefined}
          placeholder="Tên địa điểm hoặc địa chỉ"
          autoComplete="off"
          enterKeyHint="search"
          // On a touch screen the focus would open the keyboard over the page.
          autoFocus={matchMedia('(pointer: fine)').matches}
          maxLength={MAX_QUERY_LENGTH}
          value={text}
          onChange={(event) => {
            setText(event.target.value)
            setTyped(event.target.value)
            setOpen(true)
            setActive(-1)
          }}
          onKeyDown={onKeyDown}
        />
        {text && (
          <button
            type="button"
            className="button plain square"
            aria-label="Xoá câu tìm"
            // The focus stays in the field, otherwise the blur would close the list before the click.
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => {
              setText('')
              close()
              input.current?.focus()
            }}
          >
            <Icon name="close" />
          </button>
        )}
        <button type="submit" className="button primary">
          Tìm
        </button>
      </div>

      <span className="visually-hidden" role="status">
        {expanded && !waiting && (items.length ? `${items.length} gợi ý` : 'Không có gợi ý')}
      </span>
      {expanded && (
        // Keeps the focus in the field so that a click runs before the list closes.
        <div className="suggestions" onMouseDown={(event) => event.preventDefault()}>
          <ul id={listId} role="listbox" aria-label="Gợi ý">
            {items.map((place, index) => (
              <li
                key={index}
                id={optionId(index)}
                className={`card ${place.source}`}
                role="option"
                aria-selected={index === active}
                onClick={() => choose(place)}
              >
                <span className="place-text">
                  <strong>
                    <Highlight text={titleOf(place)} whole={place.display} highlighter={highlighter} />
                  </strong>
                  {place.name && place.address && (
                    <span>
                      <Highlight text={place.address} whole={place.display} highlighter={highlighter} />
                    </span>
                  )}
                </span>
                {place.distance !== null && <span className="distance">{formatDistance(place.distance)}</span>}
                <SourceMark source={place.source} />
              </li>
            ))}
          </ul>
          {items.length === 0 && <p>Chưa có gợi ý. Nhấn Enter để tìm.</p>}
          {items.length > 0 && <p className="keys">Phím ↑ ↓ để chọn, Enter để tìm, Esc để đóng</p>}
        </div>
      )}
    </form>
  )
})
