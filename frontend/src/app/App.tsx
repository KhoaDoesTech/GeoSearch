import { useCallback, useEffect, useRef, useState } from 'react'
import { DatasetPage } from '../features/dataset/DatasetPage'
import { PlaceEditor } from '../features/dataset/PlaceEditor'
import { Toast } from '../features/dataset/Toast'
import { useDataset } from '../features/dataset/useDataset'
import { useFileDrop } from '../features/dataset/useFileDrop'
import { IntegratePage } from '../features/integrate/IntegratePage'
import { SearchPage } from '../features/search/SearchPage'
import { useSearch } from '../features/search/useSearch'
import { useServerInfo } from '../shared/api/info'
import type { Place } from '../shared/api/types'
import { DETAIL_VIEW, useRoute } from './routes'
import { Shell } from './Shell'

/** The three areas and what they share: the search, the data and the form to change a place. */
export default function App() {
  const { area, view } = useRoute()
  const knownInfo = useServerInfo()
  const info = knownInfo ?? {}
  const search = useSearch()
  const dataset = useDataset(search.repeat)
  /** The place that is being changed, null for a new one. */
  const [editing, setEditing] = useState<Place | null | undefined>()
  const closeEditor = useCallback(() => setEditing(undefined), [])
  const detail = useDetailRoute()
  const { notice, dismissOld } = dataset

  function edit(place: Place | null) {
    dismissOld()
    setEditing(place)
  }

  // The result of loading a file has nothing to say in the other areas.
  useEffect(() => {
    if (area === 'du-lieu') return dismissOld
  }, [area, dismissOld])

  const dragging = useFileDrop((file) => {
    if (dataset.changing || editing !== undefined) return
    // Elsewhere the user has not seen yet what the file would do to the places, so it waits for the button.
    if (area === 'du-lieu' || dataset.status?.places === 0) return dataset.receive(file)
    location.hash = 'du-lieu'
    dataset.chooseFile(file)
  })

  return (
    <Shell area={area} offline={dataset.offline} version={info.version} onHome={search.reset}>
      {area === 'tim-kiem' && (
        <SearchPage
          search={search}
          dataset={dataset}
          vietmap={info.vietmap_enabled ?? true}
          ready={dataset.offline || (knownInfo !== null && dataset.status !== null)}
          onEdit={edit}
          detailOpen={view === DETAIL_VIEW}
          onOpenDetail={detail.open}
          onCloseDetail={detail.close}
        />
      )}
      {area === 'du-lieu' && (
        <DatasetPage dataset={dataset} info={info} dragging={dragging} onAdd={() => edit(null)} />
      )}
      {area === 'tich-hop' && <IntegratePage search={search} info={info} view={view} />}
      {editing !== undefined && <PlaceEditor place={editing} dataset={dataset} onClose={closeEditor} />}
      {/* While the editor is open it shows the notice itself, because nothing behind a dialog can be used. */}
      {notice && editing === undefined && (
        <Toast key={notice.id} notice={notice} onDismiss={dataset.dismiss} brief={area !== 'du-lieu'} />
      )}
    </Shell>
  )
}

/** Gives the details an address of their own, so that the back button of a phone closes them. */
function useDetailRoute() {
  const opened = useRef(false)

  useEffect(() => {
    // After a reload nothing is chosen, so there are no details to show.
    if (location.hash.endsWith(DETAIL_VIEW)) location.replace('#tim-kiem')
    const onChange = () => {
      if (!location.hash.endsWith(DETAIL_VIEW)) opened.current = false
    }
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])

  const open = useCallback(() => {
    if (location.hash.endsWith(DETAIL_VIEW)) return
    opened.current = true
    location.hash = `tim-kiem/${DETAIL_VIEW}`
  }, [])
  const close = useCallback(() => {
    // Without an entry of its own in the history, going back would leave the page.
    if (opened.current) history.back()
    else location.replace('#tim-kiem')
  }, [])
  return { open, close }
}
