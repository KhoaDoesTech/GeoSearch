import { memo, useMemo, type KeyboardEvent } from 'react'
import type { Place } from '../../shared/api/types'
import { formatDistance, formatNumber } from '../../shared/lib/format'
import { titleOf } from '../../shared/lib/place'
import { highlighterFor, type Highlighter } from '../../shared/lib/text'
import { Highlight } from '../../shared/ui/Highlight'
import { SourceMark } from '../../shared/ui/SourceMark'
import { isFiltered, LIMITS, NO_FILTERS } from './options'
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
            <button type="button" className="button" onClick={() => onChoose(NO_FILTERS)}>
              Bỏ lọc và tìm lại
            </button>
          )}
        </div>
      )}
      {results.length > 0 && (
        <ol className="results" onKeyDown={moveFocus}>
          {results.map((place, index) => (
            <li key={index}>
              <ResultRow place={place} highlighter={highlighter} selected={place === selected} onSelect={onSelect} />
            </li>
          ))}
        </ol>
      )}
      {found > results.length && (
        <div className="list-foot">
          {nextLimit ? (
            <button type="button" className="button wide" onClick={() => onChoose({ limit: nextLimit })}>
              Xem thêm, còn {formatNumber(found - results.length)} kết quả
            </button>
          ) : (
            <p className="hint">
              Đang hiện {formatNumber(results.length)} kết quả đầu. Gõ thêm chữ hoặc chọn tỉnh, thành để thu hẹp.
            </p>
          )}
        </div>
      )}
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
      <span className="place-text">
        <strong>
          <Highlight text={titleOf(place)} whole={place.display} highlighter={highlighter} />
        </strong>
        {place.name && place.address && (
          <span>
            <Highlight text={place.address} whole={place.display} highlighter={highlighter} />
          </span>
        )}
        {place.data_old?.address && <span>Cũ: {place.data_old.address}</span>}
        {place.data_new?.address && <span>Mới: {place.data_new.address}</span>}
      </span>
      {place.distance !== null && <span className="distance">{formatDistance(place.distance)}</span>}
      <SourceMark source={place.source} />
    </button>
  )
})
