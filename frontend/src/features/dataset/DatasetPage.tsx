import { useEffect, useRef } from 'react'
import type { ServerInfo } from '../../shared/api/types'
import { formatNumber } from '../../shared/lib/format'
import { Icon } from '../../shared/ui/Icon'
import { ChangeNotice } from './ChangeNotice'
import { ColumnGuide } from './ColumnGuide'
import { OpenServerNote } from './OpenServerNote'
import { StatusPanel } from './StatusPanel'
import { UploadPanel } from './UploadPanel'
import type { Dataset } from './useDataset'
import './dataset.css'

interface Props {
  dataset: Dataset
  info: Partial<ServerInfo>
  dragging: boolean
  onAdd: () => void
  /** Whether the notice of a change is shown elsewhere, by the open editor. */
  noticeHidden: boolean
}

/** The user's own places: what is there, and every way to change it. */
export function DatasetPage({ dataset, info, dragging, onAdd, noticeHidden }: Props) {
  const { status, changing, notice, sync, dismiss } = dataset
  const noticeArea = useRef<HTMLDivElement>(null)

  // What happened is said at the top, which can be above the visible part on a phone.
  const noticeId = notice?.id
  useEffect(() => {
    if (noticeId) noticeArea.current?.scrollIntoView({ block: 'nearest' })
  }, [noticeId])

  return (
    <div className="wrap page">
      <header className="page-head">
        <div>
          <h1 tabIndex={-1}>Dữ liệu riêng</h1>
          <p>
            {status?.places
              ? `${formatNumber(status.places)} địa điểm, tìm được ở mục Tìm kiếm và qua API.`
              : 'Địa điểm của bạn, tìm được ngay sau khi nạp.'}
          </p>
        </div>
        <button type="button" className="button" disabled={changing} onClick={onAdd}>
          <Icon name="add" />
          Thêm một địa điểm
        </button>
      </header>
      <div ref={noticeArea} className="notice-area">
        {notice && !noticeHidden && <ChangeNotice key={notice.id} notice={notice} onDismiss={dismiss} />}
      </div>
      <OpenServerNote info={info} />
      <div className="dataset-columns">
        <UploadPanel dataset={dataset} dragging={dragging} />
        <StatusPanel status={status} changing={changing} onSync={sync} />
        <ColumnGuide />
      </div>
    </div>
  )
}
