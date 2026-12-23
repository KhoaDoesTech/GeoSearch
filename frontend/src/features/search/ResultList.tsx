import { memo, useEffect, useMemo, useRef, type KeyboardEvent } from 'react'
import type { Place } from '../../shared/api/types'
import { focusMain } from '../../shared/lib/focus'
import { formatDistance, formatNumber } from '../../shared/lib/format'
import { highlighterFor, type Highlighter } from '../../shared/lib/text'
import { SourceMark } from '../../shared/ui/SourceMark'
import { hasPlacesWithoutProvince } from './notes'
import { isFiltered, LIMITS, NO_FILTERS } from './options'
import { PlaceText } from './PlaceText'
import type { Search, Shown } from './useSearch'

interface Props {
  shown: Shown
  selected: Place | undefined
  vietmap: boolean
  onSelect: (place: Place) => void
  onChoose: Search['choose']
}

/** How many results there are, and the ranked list. */
export const ResultList = memo(function ResultList({ shown, selected, vietmap, onSelect, onChoose }: Props) {
  const { response, options } = shown
  const { query, results, total } = response
  const highlighter = useMemo(() => highlighterFor(query), [query])
  const found = total.dataset + total.vietmap
  const nextLimit = LIMITS.find((limit) => limit > options.limit)

  const list = useRef<HTMLOListElement>(null)
  /** How many results there were before more were asked for. */
  const before = useRef<number | null>(null)
  // The button for more goes away or down, so the first new result takes the focus.
  useEffect(() => {
    if (before.current === null) return
    list.current?.children[before.current]?.querySelector('button')?.focus({ preventScroll: true })
    before.current = null
  }, [results])

  return (
    <>
      <div className="list-head" role="status">
        <h2>{found === 0 ? 'Không tìm thấy nơi nào' : `${formatNumber(found)} kết quả`}</h2>
        {vietmap ? (
          <p className="counts">
            <SourceMark source="dataset" count={total.dataset} />
            <SourceMark source="vietmap" count={total.vietmap} />
          </p>
        ) : (
          <p>Chỉ tìm trong dữ liệu riêng</p>
        )}
      </div>
      {results.length === 0 && (
        <div className="no-results">
          <p>Không có nơi nào khớp với “{query}”.</p>
          <ul>
            <li>Bớt vài chữ, chỉ giữ tên riêng hoặc tên đường.</li>
            <li>Kiểm tra lại số nhà và tên tỉnh, thành.</li>
          </ul>
          {isFiltered(options) && (
            <button
              type="button"
              className="button"
              onClick={() => {
                focusMain()
                onChoose(NO_FILTERS)
              }}
            >
              Bỏ lọc và tìm lại
            </button>
          )}
        </div>
      )}
      {results.length > 0 && (
        <ol ref={list} className="results" onKeyDown={moveFocus}>
          {results.map((place, index) => (
            <li key={index}>
              <ResultRow place={place} highlighter={highlighter} selected={place === selected} onSelect={onSelect} />
            </li>
          ))}
        </ol>
      )}
      <div className="list-foot">
        {hasPlacesWithoutProvince(results, options) && (
          <p className="hint">Vài nơi không ghi tỉnh, thành trong địa chỉ nên vẫn hiện, nhưng xếp thấp hơn.</p>
        )}
        {found > results.length &&
          (nextLimit ? (
            <button
              type="button"
              className="button wide"
              onClick={() => {
                before.current = results.length
                onChoose({ limit: nextLimit })
              }}
            >
              Xem thêm, còn {formatNumber(found - results.length)} kết quả
            </button>
          ) : (
            <p className="hint">
              Đang hiện {formatNumber(results.length)} kết quả đầu. Gõ thêm chữ hoặc chọn tỉnh, thành để thu hẹp.
            </p>
          ))}
      </div>
    </>
  )
})

/** The arrow keys go from one result to the next. */
function moveFocus(event: KeyboardEvent<HTMLOListElement>) {
  if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return
  const item = (event.target as Element).closest('li')
  const next = event.key === 'ArrowDown' ? item?.nextElementSibling : item?.previousElementSibling
  if (!next) return
  event.preventDefault()
  next.querySelector('button')?.focus()
}

interface RowProps {
  place: Place
  highlighter: Highlighter
  selected: boolean
  onSelect: (place: Place) => void
}

const ResultRow = memo(function ResultRow({ place, highlighter, selected, onSelect }: RowProps) {
  return (
    <button type="button" className={`result card ${place.source}`} aria-current={selected ? 'true' : undefined} onClick={() => onSelect(place)}>
      <PlaceText place={place} highlighter={highlighter}>
        {place.data_old?.address && <span>Cũ: {place.data_old.address}</span>}
        {place.data_new?.address && <span>Mới: {place.data_new.address}</span>}
      </PlaceText>
      {place.distance !== null && <span className="distance">{formatDistance(place.distance)}</span>}
      <SourceMark source={place.source} />
    </button>
  )
})
