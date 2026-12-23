import type { DatasetStatus } from '../../shared/api/types'
import { formatDateTime, formatNumber } from '../../shared/lib/format'
import { VIETMAP_SIGN_UP } from '../../shared/lib/links'
import { Icon } from '../../shared/ui/Icon'
import { SourcePin } from '../../shared/ui/SourceMark'
import { FileButton } from '../dataset/FileButton'
import { downloadSample } from '../dataset/sample'
import type { Dataset } from '../dataset/useDataset'
import { datasetNote, needsData } from './notes'

interface Props {
  dataset: Dataset
  vietmap: boolean
}

/** The two sources in the colours of their results. One that is not set up yet says how to do that. */
export function SourceCards({ dataset: { status, changing, receive }, vietmap }: Props) {
  return (
    <div className="sources">
      <div className="card dataset">
        <h3>
          <SourcePin source="dataset" />
          Dữ liệu riêng
        </h3>
        <p>{describeDataset(status)}</p>
        {needsData(status) ? (
          <div className="source-actions">
            <FileButton label="Nạp file" disabled={changing} onFile={receive} />
            <button type="button" className="button" onClick={downloadSample}>
              <Icon name="download" />
              Tải file mẫu
            </button>
          </div>
        ) : (
          <a className="link" href="#du-lieu">Xem và cập nhật dữ liệu</a>
        )}
      </div>
      <div className="card vietmap">
        <h3>
          <SourcePin source="vietmap" />
          VietMap
        </h3>
        {vietmap ? (
          <p>Địa điểm và địa chỉ của VietMap, xếp chung một danh sách với dữ liệu riêng.</p>
        ) : (
          <>
            <p>
              Chưa bật. Đăng ký khoá, ghi vào <code>VIETMAP_API_KEY</code> trong file <code>.env</code> của máy chủ rồi
              khởi động lại.
            </p>
            <div className="source-actions">
              <a className="button" href={VIETMAP_SIGN_UP} target="_blank" rel="noopener noreferrer">
                <Icon name="external" />
                Đăng ký khoá VietMap
              </a>
            </div>
          </>
        )}
      </div>
    </div>
  )
}

function describeDataset(status: DatasetStatus | null): string {
  if (!status) return 'Địa điểm của bạn, với đủ các cột trong file.'
  if (needsData(status)) return 'Chưa có địa điểm nào. Nạp file Excel, CSV hoặc JSON có các cột Id, Name, Address, Point.'
  if (status.places === 0) return datasetNote(status)
  const changed = formatDateTime(status.updated_at)
  return `${formatNumber(status.places)} địa điểm của bạn${changed && `, thay đổi lần cuối ${changed}`}.`
}
