import { useEffect, useRef, useState } from 'react'
import type { Place } from '../../shared/api/types'
import { focusMain } from '../../shared/lib/focus'
import { formatNumber } from '../../shared/lib/format'
import { keyOf, ownIdOf, titleOf } from '../../shared/lib/place'
import { PHONE, useMediaQuery } from '../../shared/lib/useMediaQuery'
import { Message } from '../../shared/ui/Message'
import { Sheet } from '../../shared/ui/Sheet'
import type { Dataset } from '../dataset/useDataset'
import { FilterBar } from './FilterBar'
import { FilterSheet } from './FilterSheet'
import { datasetNote, needsData, vietmapProblem } from './notes'
import { PlaceDetail } from './PlaceDetail'
import { ResultList } from './ResultList'
import { SearchBox } from './SearchBox'
import { SourceCards } from './SourceCards'
import { StartPanel } from './StartPanel'
import type { Search, Shown } from './useSearch'
import './search.css'

const SKELETON_ROWS = 6
/** After this time without an answer the page says that it still waits. */
const SLOW_MS = 4000

interface Props {
  search: Search
  dataset: Dataset
  /** Whether results of VietMap can be expected. */
  vietmap: boolean
  /** Whether it is known what the server has to search in. */
  ready: boolean
  onEdit: (place: Place) => void
  /** Whether the details are open over the list, which they are on a phone. */
  detailOpen: boolean
  onOpenDetail: () => void
  onCloseDetail: () => void
}

/** The search field, and below it either how to start or the results with the details of one. */
export function SearchPage(props: Props) {
  const { search, dataset, vietmap, ready, onEdit, detailOpen, onOpenDetail, onCloseDetail } = props
  const { options, text, shown, error, loading, picked, type, submit, refine, repeat, setChosen } = search
  const phone = useMediaQuery(PHONE)
  const start = text === ''
  const nothingToSearch = !vietmap && needsData(dataset.status)
  // Beside the list the first result is shown until one is chosen. On a phone nothing opens until it is asked for.
  const selected = picked ?? (phone ? undefined : shown?.response.results[0])

  // A new list is read from its start. A longer version of the same list stays where it is.
  const listId = shown && JSON.stringify([shown.response.query, { ...shown.options, limit: null }])
  const lastList = useRef(listId)
  const list = useRef<HTMLElement>(null)
  useEffect(() => {
    if (lastList.current !== listId) {
      window.scrollTo(0, 0)
      list.current?.scrollTo(0, 0)
    }
    lastList.current = listId
  }, [listId])

  const detail = (place: Place) => (
    <PlaceDetail
      place={place}
      displayType={shown?.options.displayType ?? options.displayType}
      onDisplayType={(displayType) => {
        setChosen(place)
        refine({ displayType })
      }}
      changing={dataset.changing}
      onEdit={() => {
        // Stays selected when the change moves it in the list.
        setChosen(place)
        onEdit(place)
      }}
      onRemove={() => {
        const id = ownIdOf(place)
        if (id) dataset.remove(id, titleOf(place))
        // The message about it would be behind the details.
        if (phone) onCloseDetail()
      }}
    />
  )

  return (
    <>
      <div className={start ? 'search-band start-band' : 'search-band'}>
        <div className="wrap">
          <h1 className={start ? undefined : 'visually-hidden'}>Tìm địa điểm và địa chỉ</h1>
          <SearchBox searched={text} options={options} onType={type} onSubmit={submit} busy={loading} />
          {start && <p>{describeScope(dataset.status?.places, ready && vietmap)}</p>}
        </div>
      </div>

      {start && ready && <StartPanel dataset={dataset} vietmap={vietmap} onSearch={submit} />}
      {!start && nothingToSearch && (
        <div className="start wrap">
          <section aria-labelledby="nothing-to-search">
            <h2 id="nothing-to-search">Chưa có dữ liệu để tìm “{text}”</h2>
            <SourceCards dataset={dataset} vietmap={vietmap} />
          </section>
        </div>
      )}
      {!start && !nothingToSearch && (
        <div className="wrap results-page">
          {phone ? <FilterSheet search={search} vietmap={vietmap} /> : <FilterBar search={search} vietmap={vietmap} />}
          {error && (
            <Message tone="error" problem={error}>
              <button
                type="button"
                className="button"
                onClick={() => {
                  focusMain()
                  repeat()
                }}
              >
                Thử lại
              </button>
            </Message>
          )}
          {loading && !dataset.offline && <SlowNote />}
          {shown && <Notes shown={shown} dataset={dataset} vietmap={vietmap} />}
          {(shown || loading) && (
            <div className="columns-2">
              <section ref={list} className="panel list-panel" aria-label="Kết quả" aria-busy={loading}>
                {shown ? (
                  <ResultList
                    shown={shown}
                    selected={selected}
                    vietmap={vietmap}
                    onSelect={(place) => {
                      setChosen(place)
                      if (phone) onOpenDetail()
                    }}
                    onRefine={refine}
                  />
                ) : (
                  <Skeleton />
                )}
              </section>
              {!phone && selected && (
                <aside key={keyOf(selected)} className="panel detail-panel" aria-label="Chi tiết">
                  {detail(selected)}
                </aside>
              )}
            </div>
          )}
        </div>
      )}
      {phone && detailOpen && picked && (
        <Sheet title="Chi tiết" onClose={onCloseDetail}>
          {detail(picked)}
        </Sheet>
      )}
    </>
  )
}

function describeScope(places: number | undefined, vietmap: boolean): string {
  const own = places ? `${formatNumber(places)} địa điểm của bạn` : ''
  const where = [own, vietmap && 'VietMap'].filter(Boolean).join(' và ')
  return `Gõ có dấu hay không dấu đều được.${where && ` Tìm trong ${where}.`}`
}

/** What to know before reading the results. None of it keeps the list from being used. */
function Notes({ shown: { response, options }, dataset, vietmap }: { shown: Shown; dataset: Dataset; vietmap: boolean }) {
  const { dataset_error: datasetError, vietmap_error: vietmapError } = response
  // Without own places a search is one of VietMap, which is a way to use it and nothing to warn about.
  const vietmapOnly = options.source === 'vietmap' || (vietmap && !options.source && needsData(dataset.status))
  const own = vietmapOnly ? '' : datasetNote(dataset.status)
  return (
    <>
      {datasetError !== null && !own && (
        <Message tone="warning" problem={{ message: 'Chưa tìm được trong dữ liệu riêng.', detail: datasetError }} />
      )}
      {vietmap && vietmapError !== null && <Message tone="warning" problem={vietmapProblem(vietmapError, options.source !== 'vietmap' && (dataset.status?.places ?? 0) > 0)} />}
      {own && (
        <Message tone="info" problem={{ message: own }}>
          <a className="link" href="#du-lieu">Mở Dữ liệu</a>
        </Message>
      )}
    </>
  )
}

/** Says that the page still waits when the server is slow. Over the page, so that the list below keeps its place. */
function SlowNote() {
  const [slow, setSlow] = useState(false)
  useEffect(() => {
    const timer = setTimeout(() => setSlow(true), SLOW_MS)
    return () => clearTimeout(timer)
  }, [])
  return (
    <div className="page-note" role="status">
      {slow && <p>Máy chủ trả lời chậm, vẫn đang đợi kết quả.</p>}
    </div>
  )
}

function Skeleton() {
  return (
    <div className="skeleton" role="status" aria-label="Đang tìm">
      {Array.from({ length: SKELETON_ROWS }, (_, i) => (
        <span key={i} />
      ))}
    </div>
  )
}
