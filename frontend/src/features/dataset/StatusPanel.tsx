import type { DatasetStatus } from '../../shared/api/types'
import { formatDateTime, formatNumber } from '../../shared/lib/format'
import { ConfirmButton } from '../../shared/ui/ConfirmButton'
import { Icon } from '../../shared/ui/Icon'
import { Message } from '../../shared/ui/Message'
import { describeSource } from './messages'

const STORAGE: Record<DatasetStatus['storage'], string> = {
  database: 'Database của bạn',
  server: 'Trên máy chủ GeoSearch',
  memory: 'Chỉ trong bộ nhớ, mất khi máy chủ tắt',
}

interface Props {
  status: DatasetStatus | null
  changing: boolean
  onSync: () => void
  onClear: () => void
}

/** Where the places are kept, what the server reads by itself and how that went. */
export function StatusPanel({ status, changing, onSync, onClear }: Props) {
  if (!status) {
    return (
      <section className="panel status" aria-labelledby="status-title" aria-busy="true">
        <h2 id="status-title">Tình trạng</h2>
        <p className="hint">Đang hỏi máy chủ…</p>
      </section>
    )
  }
  const { places, updated_at: updatedAt, storage, files, synced_at: syncedAt, sync_error: syncError } = status
  const { skipped_rows: skippedRows, has_source: hasSource } = status
  const source = describeSource(status)
  const rows: [string, string][] = [
    ['Số địa điểm', formatNumber(places)],
    ['Thay đổi lần cuối', formatDateTime(updatedAt) || 'Chưa có'],
    ['Nơi lưu thay đổi', STORAGE[storage]],
    ...(files.length > 0 ? [['File trên máy chủ', files.join(', ')] as [string, string]] : []),
    ...(syncedAt ? [['Đọc nguồn lần cuối', formatDateTime(syncedAt)] as [string, string]] : []),
  ]
  return (
    <section className="panel status" aria-labelledby="status-title">
      <h2 id="status-title">Tình trạng</h2>
      <dl>
        {rows.map(([label, value]) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
      {syncError && (
        <Message
          tone="warning"
          problem={{
            message: `Lần đọc gần nhất không thành công. ${places > 0 ? 'Dữ liệu cũ vẫn dùng được.' : ''}`,
            detail: syncError,
          }}
        />
      )}
      {skippedRows > 0 && (
        <Message
          tone="warning"
          problem={{
            message: `${formatNumber(skippedRows)} dòng ở nguồn không dùng được nên không tìm thấy. Bấm Đọc lại dữ liệu để xem từng dòng.`,
          }}
        />
      )}
      {hasSource && (
        <>
          <button type="button" className="button wide" disabled={changing} onClick={onSync}>
            <Icon name="refresh" />
            Đọc lại dữ liệu
          </button>
          <p className="hint">
            {source
              ? `Dùng khi ${source} trên máy chủ vừa thay đổi.`
              : 'Dùng sau khi chép file vào thư mục import trên máy chủ.'}
          </p>
        </>
      )}
      {places > 0 && (
        <ConfirmButton
          label="Xoá hết dữ liệu"
          question={`Xoá hết địa điểm ${storage === 'database' ? 'trong database' : 'đã nạp'}? Bạn sẽ không lấy lại được.`}
          confirm="Xoá hết"
          disabled={changing}
          onConfirm={onClear}
        />
      )}
    </section>
  )
}
