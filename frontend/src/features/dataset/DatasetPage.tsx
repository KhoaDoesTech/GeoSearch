import type { ServerInfo } from '../../shared/api/types'
import { formatNumber } from '../../shared/lib/format'
import { Icon } from '../../shared/ui/Icon'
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
}

/** The user's own places: what is there, and every way to change it. */
export function DatasetPage({ dataset, info, dragging, onAdd }: Props) {
  const { status, changing, sync, clear } = dataset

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
        <button type="button" className="button" aria-disabled={changing} onClick={() => !changing && onAdd()}>
          <Icon name="add" />
          Thêm một địa điểm
        </button>
      </header>
      <OpenServerNote info={info} />
      <div className="dataset-columns">
        <UploadPanel dataset={dataset} dragging={dragging} />
        <StatusPanel status={status} changing={changing} onSync={sync} onClear={clear} />
        <ColumnGuide />
      </div>
    </div>
  )
}
